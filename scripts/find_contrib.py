#!/usr/bin/env python3
"""
可贡献 issue 选题器：从无人认领、无关联 PR 的 open issue 里挑出适合动手的。

为什么需要它
    分诊系统只能回答「这条是什么」，回答不了「这条还值不值得做」。
    真去提 PR 之前必须确认三件事：还有人认领吗？已经有 PR 修了吗？维护者还想要吗？

三个信号
    1. assignee  —— 已从 issues.jsonl 拿到（被认领的直接排除）
    2. 关联 PR   —— 调 timeline 拿 cross-referenced 事件（有 PR 的排除）
    3. 贡献标签  —— `good first issue` / `help wanted`，维护者自己发的邀请

用法
    # 快速看（不调 API，只看标签和新鲜度）
    python scripts/find_contrib.py --skip-enrich

    # 完整（会对候选调 timeline，默认 100 条）
    python scripts/find_contrib.py --enrich 100 --top 40

    # 只看某个模块
    python scripts/find_contrib.py --module mcp
"""

import argparse
import collections
import json
import os
import sys
from datetime import datetime, timezone

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fetch_issues import get_json  # noqa: E402

TYPE_LABELS = {"bug", "enhancement", "documentation", "question"}
META_PREFIX = ("status:", "type:", "for:")


def load_jsonl(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def parse_time(s):
    try:
        return datetime.fromisoformat(s.replace("Z", "+00:00"))
    except Exception:
        return datetime(2000, 1, 1, tzinfo=timezone.utc)


def module_labels(r):
    out = []
    for lb in r.get("labels", []):
        low = lb.lower()
        if low in TYPE_LABELS or low.startswith(META_PREFIX):
            continue
        out.append(lb)
    return out


def base_score(r, now):
    s = 0.0
    labels = [lb.lower() for lb in r.get("labels", [])]
    if "good first issue" in labels:
        s += 5
    if "help wanted" in labels:
        s += 4
    if "bug" in labels:
        s += 2
    elif "documentation" in labels:
        s += 1.5
    elif "enhancement" in labels:
        s += 1

    age_days = (now - parse_time(r["created_at"])).days
    if age_days <= 180:
        s += 3
    elif age_days <= 365:
        s += 2
    elif age_days <= 730:
        s += 1
    else:
        s -= 2  # 挂了两年还没人做，通常不简单或者早该关了

    body = (r.get("body") or "").lower()
    if "```" in body or "steps to reproduce" in body or "stack trace" in body:
        s += 1
    c = r.get("comments") or 0
    if c >= 3:
        s += 1
    if c >= 10:
        s += 1
    return s


def extract_signals(events):
    """
    从 timeline 抽出两个信号。

    为什么不是只看 PR
        REST 的 issue timeline 对「同仓库 PR 关联」覆盖不全：
        实测已关闭 issue 的 timeline 里几乎没有 connected / cross-referenced，
        但一定有 referenced（引用它的 commit）。
        所以用「有没有任何提交或 PR 引用过它」作为「有人在动」的代理信号，
        这个信号在已关闭 issue 上可验证（实测命中率高）。

    返回 {"prs": [...], "refs": int}
    """
    prs = []
    refs = 0
    for ev in events:
        kind = ev.get("event")
        if kind in ("referenced", "cross-referenced", "connected"):
            refs += 1
        if kind == "cross-referenced":
            src = (ev.get("source") or {}).get("issue") or {}
            if "pull_request" in src:
                prs.append({
                    "number": src.get("number"),
                    "title": src.get("title"),
                    "via": "cross-referenced",
                })
        elif kind == "connected":
            subj = ev.get("subject") or {}
            if subj.get("type") == "PullRequest":
                prs.append({
                    "number": subj.get("number"),
                    "title": subj.get("title"),
                    "via": "connected",
                })
    return {"prs": prs, "refs": refs}


CACHE_PATH = "data/timeline_signals.json"


def load_cache():
    if os.path.exists(CACHE_PATH):
        try:
            with open(CACHE_PATH, encoding="utf-8") as fh:
                return json.load(fh)
        except Exception:
            return {}
    return {}


def save_cache(cache):
    os.makedirs(os.path.dirname(CACHE_PATH) or ".", exist_ok=True)
    with open(CACHE_PATH, "w", encoding="utf-8") as fh:
        json.dump(cache, fh, ensure_ascii=False)


def fetch_open_pr_mentions(repo, token):
    """
    扫所有 open PR 的标题+正文，抽出出现的 #数字，返回被提及的 issue 号集合。

    为什么需要它
        timeline 的 cross-referenced 只在 PR 用 closing keyword 或 @提及 时产生；
        PR 里写「6723」（不带 #）、或只在 commit message 里提到，都不会有事件。
        实测 #6723 的 timeline 只有 3 个事件，但已有两个 open PR 在修它。
        只靠 timeline 会漏掉「已经被认领」的情况。
    """
    import re as _re

    mentioned = set()
    page = 1
    while page <= 20:
        url = f"https://api.github.com/repos/{repo}/pulls?state=open&per_page=100&page={page}"
        try:
            prs, _, _ = get_json(url, token)
        except Exception as e:  # noqa: BLE001
            print(f"  [warn] 拉 open PR 失败: {e}", file=sys.stderr)
            break
        if not prs:
            break
        for pr in prs:
            blob = (pr.get("title") or "") + " " + (pr.get("body") or "")
            for m in _re.finditer(r"#?(\d{2,5})\b", blob):
                mentioned.add(int(m.group(1)))
        if len(prs) < 100:
            break
        page += 1
    return mentioned


def fetch_signals(repo, numbers, token):
    """对每条 issue 拉 timeline，返回 {number: {"prs": [...], "refs": int} 或 None}。"""
    cache = load_cache()
    out = {}
    fetched = 0
    for i, n in enumerate(numbers, 1):
        key = f"{repo}#{n}"
        if key in cache:
            out[n] = cache[key]
            continue
        url = f"https://api.github.com/repos/{repo}/issues/{n}/timeline?per_page=100"
        try:
            events, _, _ = get_json(url, token)
        except Exception as e:  # noqa: BLE001
            print(f"  [warn] #{n} timeline 失败: {e}", file=sys.stderr)
            out[n] = None
            continue
        out[n] = extract_signals(events)
        cache[key] = out[n]
        fetched += 1
        if fetched % 20 == 0:
            print(f"  [timeline {fetched} 条新拉取 / {len(numbers)}]", file=sys.stderr)
    save_cache(cache)
    if fetched < len(numbers):
        print(f"  [timeline] 缓存命中 {len(numbers) - fetched} 条", file=sys.stderr)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", default="spring-projects/spring-ai")
    ap.add_argument("--issues", default="data/issues.jsonl")
    ap.add_argument("--module", default="", help="只看某个模块标签，如 mcp")
    ap.add_argument("--keyword", default="",
                    help="逗号分隔，按标题+正文匹配。label 不可靠时（最近的 issue 还没打标）用它")
    ap.add_argument("--since", default="", help="只保留该日期之后创建的，如 2026-06-01")
    ap.add_argument("--enrich", type=int, default=100, help="对前 N 条拉 timeline")
    ap.add_argument("--top", type=int, default=40)
    ap.add_argument("--skip-enrich", action="store_true")
    ap.add_argument("--out", default="reports/contrib_candidates.md")
    ap.add_argument("--validate", type=int, default=0,
                    help="抽查 N 条已关闭 issue，验证 timeline 提取是否正确，然后退出")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    token = os.environ.get("GITHUB_TOKEN")
    now = datetime.now(timezone.utc)
    rows = load_jsonl(args.issues)

    if args.validate:
        if not token:
            print("需要 GITHUB_TOKEN", file=sys.stderr)
            return
        closed = [r for r in rows if r.get("state") == "closed"][: args.validate]
        total = 0
        print(f"抽查 {len(closed)} 条已关闭 issue，验证 cross-referenced PR 提取：")
        for r in closed:
            url = f"https://api.github.com/repos/{args.repo}/issues/{r['number']}/timeline?per_page=100"
            try:
                ev, _, _ = get_json(url, token)
            except Exception as e:  # noqa: BLE001
                print(f"  #{r['number']} 失败: {e}")
                continue
            sig = extract_signals(ev)
            total += sig["refs"]
            kinds = collections.Counter(e2.get("event") for e2 in ev)
            mark = "OK " if sig["refs"] > 0 else "!! "
            print(f"  {mark}#{r['number']:<6} refs={sig['refs']:<2} {r['title'][:50]}")
            print(f"            事件类型: {dict(kinds)}")
        print(f"合计引用次数：{total}（已关闭 issue 大多应 > 0，为 0 说明该信号不可靠）")
        return

    # ---- 1. 硬过滤 ----
    open_ = [r for r in rows if r.get("state") == "open"]
    unassigned = [r for r in open_ if not r.get("assignees")]
    if args.module:
        m = args.module.lower()
        unassigned = [r for r in unassigned
                      if any(m == lb.lower() for lb in module_labels(r))]

    if args.since:
        unassigned = [r for r in unassigned if r["created_at"][:10] >= args.since]

    if args.keyword:
        kws = [k.strip().lower() for k in args.keyword.split(",") if k.strip()]
        def _hit(r):
            blob = ((r.get("title") or "") + " " + (r.get("body") or "")).lower()
            return any(k in blob for k in kws)
        unassigned = [r for r in unassigned if _hit(r)]

    print(f"[info] 全部 {len(rows)} → open {len(open_)} → 无人认领 {len(unassigned)}"
          + (f" → 模块 {args.module}" if args.module else ""))

    # ---- 2. 初步打分，取前 N 拉 timeline ----
    for r in unassigned:
        r["_score"] = base_score(r, now)
    unassigned.sort(key=lambda r: -r["_score"])

    signals = {}
    pr_mentions = set()
    if not args.skip_enrich and token:
        shortlist = [r["number"] for r in unassigned[: args.enrich]]
        print(f"[info] 拉 timeline：{len(shortlist)} 条（需要 GITHUB_TOKEN）")
        signals = fetch_signals(args.repo, shortlist, token)
        print("[info] 扫 open PR 的提及（防漏「已被认领」）")
        pr_mentions = fetch_open_pr_mentions(args.repo, token)
        print(f"[info] open PR 提及了 {len(pr_mentions)} 个编号")
    elif not args.skip_enrich and not token:
        print("[warn] 没有 GITHUB_TOKEN，跳过 timeline（用 --skip-enrich 可消除此提示）",
              file=sys.stderr)

    # ---- 3. 排除「已经有人动过」的 ----
    final = []
    dropped_ref = dropped_err = dropped_pr = 0
    for r in unassigned:
        n = r["number"]
        if n in pr_mentions:
            dropped_pr += 1
            continue
        sig = signals.get(n)
        if sig is None and n in signals:
            dropped_err += 1
            continue
        if sig and sig["refs"] > 0:
            dropped_ref += 1
            continue
        r["_sig"] = sig or {"refs": 0, "prs": []}
        final.append(r)

    print(f"[info] 已有提交引用被排除：{dropped_ref}；"
          f"被 open PR 提及排除：{dropped_pr}；timeline 失败排除：{dropped_err}")

    # ---- 4. 输出 ----
    top = final[: args.top]
    out = []
    out.append("# 可贡献 issue 候选清单\n")
    out.append(f"- 仓库：`{args.repo}`")
    out.append(f"- 候选池：open **{len(open_)}** → 无人认领 **{len(unassigned)}** → "
               f"无提交/PR 引用 **{len(final)}**")
    if args.module:
        out.append(f"- 模块过滤：`{args.module}`")
    if args.keyword:
        out.append(f"- 关键词：`{args.keyword}`")
    if args.since:
        out.append(f"- 创建时间 ≥ `{args.since}`")
    out.append("")
    out.append("## 评判标准\n")
    out.append("| 信号 | 权重 | 说明 |")
    out.append("| --- | --- | --- |")
    out.append("| `good first issue` | +5 | 维护者明示欢迎新手 |")
    out.append("| `help wanted` | +4 | 维护者想要外部帮助 |")
    out.append("| 类型标签 | +1~2 | bug / documentation 优先 |")
    out.append("| 新鲜度 | −2~+3 | 半年内 +3；超过两年 −2 |")
    out.append("| 有复现信息 | +1 | 正文含代码块 / 复现步骤 / 堆栈 |")
    out.append("| 有讨论 | +0~2 | 评论 ≥3 / ≥10 各 +1 |")
    out.append("| 已被认领 | 排除 | assignee 非空 |")
    out.append("| 已有提交/PR 引用 | 排除 | timeline 里有 referenced / connected / cross-referenced 事件 |")
    out.append("| 被 open PR 提及 | 排除 | 扫所有 open PR 正文里的编号（timeline 抓不到的情况）|")
    out.append("")
    out.append(f"## 排名前 {len(top)}\n")
    out.append("| # | 分数 | 创建 | 标签 | 标题 |")
    out.append("| --- | --- | --- | --- | --- |")
    for r in top:
        labs = ",".join(module_labels(r)[:2]) or "-"
        flag = ""
        if "good first issue" in [x.lower() for x in r["labels"]]:
            flag = "🟢 "
        elif "help wanted" in [x.lower() for x in r["labels"]]:
            flag = "🟡 "
        out.append(
            f"| [{r['number']}](https://github.com/{args.repo}/issues/{r['number']}) "
            f"| {r['_score']:.1f} | {r['created_at'][:10]} | `{labs}` "
            f"| {flag}{r['title'][:78]} |"
        )
    out.append("")
    out.append("## 动手之前，逐条确认这四件事\n")
    out.append("1. **点进去看最新评论** —— 有没有人说「我在做」，工具看不到这个")
    out.append("2. **搜一下是否已有 PR** —— 这里用的是 commit/PR 引用信号，可能漏判")
    out.append("3. **读 CONTRIBUTING.md** —— 分支、commit 规范、DCO/CLA")
    out.append("4. **先在 issue 下留言** 说明你要做，避免撞车")
    out.append("")
    out.append("> 🟢 = good first issue　🟡 = help wanted")

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))

    csv_path = args.out.replace(".md", ".csv")
    with open(csv_path, "w", encoding="utf-8") as fh:
        fh.write("number,score,created_at,labels,title,url\n")
        for r in top:
            t = r["title"].replace('"', "'").replace(",", " ")
            labs = "|".join(module_labels(r))
            fh.write(f"{r['number']},{r['_score']:.2f},{r['created_at'][:10]},"
                     f"\"{labs}\",\"{t}\",https://github.com/{args.repo}/issues/{r['number']}\n")

    print()
    print("\n".join(out[:40]))
    print(f"\n写入 {args.out} 和 {csv_path}")


if __name__ == "__main__":
    main()
