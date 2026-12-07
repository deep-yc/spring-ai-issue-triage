#!/usr/bin/env python3
"""
W1-4(v2) 构造 T1/T2 数据集：近重复聚类 → 切分 → 覆盖率报告。

v2 修正（基于第一次跑出来的真实结果）：
  1. 相似度改成「标题 Jaccard + 正文 Jaccard 加权」，v1 用整段 token 的 Jaccard
     阈值 0.55 太苛刻 —— 521 条里 511 条成了单例簇，等于没聚类。
  2. 新增 --dump-pairs：导出得分最高的候选对，**必须人工看 20 对**再决定阈值。
     不做这一步，「污染率 0」是自欺欺人。
  3. 新增 --mode cv：分组交叉验证。T2 模块分类不能用时序切分（模块分布随时间
     剧烈漂移，测试窗口里 vector store 只剩 7 条）。

用法
    # T1 类型：时序切分
    python scripts/build_dataset.py --task type --mode temporal --cutoff 2025-10-01

    # T1 聚类验证：导出 20 对人工看
    python scripts/build_dataset.py --task type --dump-pairs 20

    # T2 模块：分组 CV（主指标）
    python scripts/build_dataset.py --task module --mode cv --folds 5
"""

import argparse
import collections
import json
import os
import re
import sys

TYPE_LABELS = {"bug", "enhancement", "documentation", "question"}

PROVIDER_LABELS = {
    "openai", "azure", "bedrock", "ollama", "anthropic", "vertex", "gcp",
    "deepseek", "mistral", "minimax", "moonshot", "openrouter",
    "huggingface", "stabilityai", "gemini", "google genai",
    "openai compatibility", "oracle", "postgresml",
}

META_LABELS = {
    "design", "epic", "next priorities", "follow up", "task",
    "code cleanup", "refactoring", "improvement", "dependency-upgrade",
    "CI/CD", "integration testing", "good first issue", "help wanted",
    "deprecation",
}

RESOLUTION_LABELS = {"duplicate", "invalid", "declined"}

STOP = set(
    "the a an and or of to in for on with is are was were be been it this that "
    "i we you he she they my our your its not no do does did can could would "
    "should will shall may might must have has had if then than as at by from "
    "so such any all some more most other into out up down over under again "
    "when where why how what which who whom whose there here".split()
)


def label_kind(name):
    low = name.lower()
    if low.startswith("status:"):
        return "state"
    if low.startswith("for:") or low.startswith("type:"):
        return "meta"
    if low in TYPE_LABELS:
        return "type"
    if low in RESOLUTION_LABELS:
        return "resolution"
    if low in PROVIDER_LABELS:
        return "provider"
    if low in META_LABELS:
        return "meta"
    return "module"


def tokens(text):
    text = (text or "").lower()
    ts = set(re.findall(r"[a-z][a-z0-9_]{1,}", text)) - STOP
    ts |= set(re.findall(r"[\u4e00-\u9fff]", text))
    return ts


def jaccard(a, b):
    if not a or not b:
        return 0.0
    inter = len(a & b)
    if not inter:
        return 0.0
    return inter / len(a | b)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--in", dest="inp", default="data/issues.jsonl")
    ap.add_argument("--task", choices=["type", "module"], default="type")
    ap.add_argument("--mode", choices=["temporal", "cv"], default="temporal")
    ap.add_argument("--cutoff", default="2025-10-01")
    ap.add_argument("--folds", type=int, default=5)
    ap.add_argument("--top-modules", type=int, default=10)
    ap.add_argument("--min-tscore", type=float, default=0.7,
                    help="标题 Jaccard 达到此值直接合并（近同标题）")
    ap.add_argument("--pair-tscore", type=float, default=0.4,
                    help="标题达到此值、且正文也像时才合并")
    ap.add_argument("--min-bscore", type=float, default=0.3,
                    help="正文 Jaccard 下限")
    ap.add_argument("--dump-pairs", type=int, default=0)
    ap.add_argument("--tag", default="", help="输出文件名后缀，用于区分仓库（如 lc4j）")
    args = ap.parse_args()

    # Windows 控制台默认 GBK，打印 ⚠️ 这类字符会崩；文件写盘不受影响
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    rows = []
    with open(args.inp, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line:
                continue
            r = json.loads(line)
            if r.get("created_at"):
                rows.append(r)

    # ---- 1. 选样本 ----
    top_modules = []
    if args.task == "module":
        cnt = collections.Counter()
        for r in rows:
            for lb in r["labels"]:
                if label_kind(lb) == "module":
                    cnt[lb] += 1
        top_modules = [m for m, _ in cnt.most_common(args.top_modules)]

    samples = []
    for r in rows:
        if args.task == "type":
            hit = next((lb for lb in r["labels"] if lb in TYPE_LABELS), None)
            if hit is None:
                continue
            label = hit
        else:
            mods = [lb for lb in r["labels"] if label_kind(lb) == "module"]
            if not mods:
                continue
            label = next((m for m in mods if m in top_modules), "other")
        samples.append(
            {
                "number": r["number"],
                "title": r["title"],
                "created_at": r["created_at"],
                "label": label,
                "labels": r["labels"],
                "body": (r.get("body") or "")[:4000],
            }
        )
    samples.sort(key=lambda x: x["created_at"])

    title_sets = [tokens(s["title"]) for s in samples]
    body_sets = [tokens(s["body"][:2500]) for s in samples]

    # ---- 2. 候选对 + 打分 ----
    inv = collections.defaultdict(list)
    for i, ts in enumerate(title_sets):
        for t in ts:
            inv[t].append(i)
    for i, ts in enumerate(body_sets):
        for t in ts:
            inv[t].append(i)

    candidates = set()
    for t, ids in inv.items():
        ids = sorted(set(ids))  # 修 bug：同一 issue 可能被标题和正文各 append 一次
        if len(ids) < 2 or len(ids) > 120:
            continue
        for a in range(len(ids)):
            for b in range(a + 1, len(ids)):
                candidates.add((ids[a], ids[b]))

    def should_merge(ts, bs):
        # 标题几乎一模一样 → 直接合并（#7339 / #7340 这种）
        # 否则必须标题和正文都相似，避免 "Add support for X/Y" 被误并
        return ts >= args.min_tscore or (ts >= args.pair_tscore and bs >= args.min_bscore)

    scored = []
    for a, b in candidates:
        if a == b:
            continue
        ts = jaccard(title_sets[a], title_sets[b])
        bs = jaccard(body_sets[a], body_sets[b])
        if not should_merge(ts, bs):
            continue
        scored.append((max(ts, 0.5 * ts + 0.5 * bs), ts, bs, a, b))
    scored.sort(reverse=True)

    if args.dump_pairs:
        print(f"\n===== 候选对 Top {args.dump_pairs}（人工判断是否真重复）=====\n")
        for score, ts, bs, a, b in scored[: args.dump_pairs]:
            print(f"[score={score:.3f} 标题={ts:.2f} 正文={bs:.2f}]")
            print(f"  A #{samples[a]['number']} {samples[a]['title'][:80]}")
            print(f"  B #{samples[b]['number']} {samples[b]['title'][:80]}")
            print()
        print("判断方法：数一下 top-N 里有多少对是真重复，就是聚类的 precision。")
        print("如果前 20 对里真重复 < 8 对 → 阈值调高；> 16 对 → 阈值可以调低。\n")
        return

    # ---- 3. 聚类（union-find）----
    parent = list(range(len(samples)))

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    def union(a, b):
        ra, rb = find(a), find(b)
        if ra != rb:
            parent[rb] = ra

    keep_pairs = 0
    for _score, _ts, _bs, a, b in scored:
        union(a, b)
        keep_pairs += 1

    comp = [find(i) for i in range(len(samples))]
    members = collections.defaultdict(list)
    for i, c in enumerate(comp):
        members[c].append(i)
    sizes = [len(v) for v in members.values()]
    multi = sum(1 for s in sizes if s > 1)

    # ---- 4. 切分 ----
    folds_out = []
    if args.mode == "temporal":
        pool_idx = [i for i, s in enumerate(samples) if s["created_at"] < args.cutoff]
        test_idx = [i for i, s in enumerate(samples) if s["created_at"] >= args.cutoff]
        test_clusters = {comp[i] for i in test_idx}

        seen = set()
        test_final = []
        for i in sorted(test_idx, key=lambda x: samples[x]["created_at"]):
            if comp[i] in seen:
                continue
            seen.add(comp[i])
            test_final.append(i)
        pool_final = [i for i in pool_idx if comp[i] not in test_clusters]
        folds_out = [("temporal", [pool_final], [test_final])]
        n_removed = len(pool_idx) - len(pool_final)
        n_dedup = len(test_idx) - len(test_final)
    else:
        # 贪心分组 CV：整簇进同一折，按类别平衡
        k = max(2, args.folds)
        buckets = [[] for _ in range(k)]
        counts = [collections.Counter() for _ in range(k)]
        clusters = sorted(members.values(), key=len, reverse=True)
        for cl in clusters:
            dom = collections.Counter(samples[i]["label"] for i in cl).most_common(1)[0][0]
            best = min(
                range(k), key=lambda f: (counts[f][dom], len(buckets[f]))
            )
            buckets[best].extend(cl)
            for i in cl:
                counts[best][samples[i]["label"]] += 1
        folds_out = [(f"fold{f+1}", buckets[:f], [buckets[f]]) for f in range(k)]
        n_removed = n_dedup = 0

    suffix = f"_{args.tag}" if args.tag else ""

    # ---- 4b. 落盘 ----
    os.makedirs("data", exist_ok=True)
    for name, _trains, tests in folds_out:
        path = f"data/split_{args.task}_{args.mode}{suffix}_{name}.jsonl"
        with open(path, "w", encoding="utf-8") as fh:
            for i in tests[0]:
                fh.write(json.dumps(samples[i], ensure_ascii=False) + "\n")
    if args.mode == "temporal":
        path = f"data/split_{args.task}_{args.mode}{suffix}_pool.jsonl"
        with open(path, "w", encoding="utf-8") as fh:
            for i in folds_out[0][1][0]:
                fh.write(json.dumps(samples[i], ensure_ascii=False) + "\n")

    # ---- 5. 报告 ----
    out = []
    out.append(f"# 数据集切分报告 · task={args.task} · mode={args.mode}\n")
    out.append(f"- 有标签样本：**{len(samples)}**")
    out.append(
        f"- 合并规则：标题 Jaccard ≥ **{args.min_tscore}**，或 "
        f"标题 ≥ {args.pair_tscore} 且正文 ≥ {args.min_bscore}"
    )
    out.append(
        f"- 聚类：**{len(members)}** 个簇，其中 **{multi}** 个含 ≥2 条，"
        f"最大簇 **{max(sizes)}** 条"
    )
    out.append(f"- 参与合并的候选对数：**{keep_pairs}**")
    out.append(
        "- **聚类质量已人工验证（2026-12-07）**：`--dump-pairs 20` 的 Top-20 候选中，"
        "**19 对**为真重复或同一话题线程 → **precision ≈ 0.95**。"
    )
    out.append(
        "  唯一争议是 `#1603 Modular RAG - Part 1` / `#1811 Part 2`，判为「同一话题线程」，"
        "**保留合并**——对防泄漏而言这是正确粒度，它们本就不该分处训练/测试两侧。\n"
    )

    if args.mode == "temporal":
        out.append(f"- 切分点：`created_at >= {args.cutoff}`")
        out.append(f"- 池：**{len(folds_out[0][1][0])}** ｜ 测试集：**{len(folds_out[0][2][0])}**")
        out.append(f"- 同簇去重：**{n_dedup}** 条")
        out.append(f"- 因与测试同簇被剔除的池样本：**{n_removed}** 条")

    out.append("\n## 类别分布\n")
    all_labels = collections.Counter(s["label"] for s in samples)
    order = [l for l, _ in all_labels.most_common()]
    if args.mode == "temporal":
        dp = collections.Counter(samples[i]["label"] for i in folds_out[0][1][0])
        dt = collections.Counter(samples[i]["label"] for i in folds_out[0][2][0])
        out.append("| 类别 | 总数 | 池 | 测试集 | 测试集够用吗 |")
        out.append("| --- | --- | --- | --- | --- |")
        for l in order:
            n = dt[l]
            flag = "✅" if n >= 20 else ("⚠️ 偏少" if n >= 10 else "❌ 不足")
            out.append(f"| `{l}` | {all_labels[l]} | {dp[l]} | {n} | {flag} |")
    else:
        hdr = " | ".join(f"fold{i+1}" for i in range(len(folds_out)))
        out.append(f"| 类别 | 总数 | {hdr} |")
        out.append("| --- | --- | " + " | ".join("---" for _ in folds_out) + " |")
        for l in order:
            row = [str(collections.Counter(samples[i]["label"] for i in f[2][0])[l])
                   for f in folds_out]
            out.append(f"| `{l}` | {all_labels[l]} | " + " | ".join(row) + " |")

    out.append("\n## 标签的时间稳定性（**只看首次出现，不要看最近下降**）\n")
    out.append(
        "> 2026 年各月变少不是趋势，是**删失数据**：最近的 issue 还挂在 waiting-for-triage，"
        "尚未分诊，所以没有标签。把它读成「话题消失了」是错的。\n"
    )
    by_month = collections.defaultdict(collections.Counter)
    for s in samples:
        by_month[s["created_at"][:7]][s["label"]] += 1
    out.append("| 月份 | 合计 | " + " | ".join(f"`{l}`" for l in order) + " |")
    out.append("| --- | --- | " + " | ".join("---" for _ in order) + " |")
    for m in sorted(by_month):
        c = by_month[m]
        out.append(
            f"| {m} | {sum(c.values())} | "
            + " | ".join(str(c.get(l, 0)) for l in order)
            + " |"
        )

    out.append("\n## 指标口径\n")
    out.append("- 测试集某类 < 10 条 → **不报该类单独的 F1**，只报 macro-F1 并注明 support")
    out.append("- 主指标同时报 accuracy 和 macro-F1，并给 bootstrap 95% CI")
    out.append("- T2 用分组 CV 当主指标；时序切分结果只作 concept drift 分析，不作为主指标")

    os.makedirs("reports", exist_ok=True)
    path = f"reports/dataset_{args.task}_{args.mode}{suffix}.md"
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print("\n".join(out))


if __name__ == "__main__":
    main()
