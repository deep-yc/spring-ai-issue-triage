#!/usr/bin/env python3
"""
多模型独立裁定：判断「维护者的金标」是不是对的。

v2 修正（v1 问错了问题）
    v1 问的是「模型预测和金标谁更有道理」。但对模型猜对的条目，这个问题没意义，
    审计员只能默认答「金标对」，导致 60 条随机样本里 59 条都是 G —— 没有信息量。
    v2 改问：「这条 issue 的金标本身对不对？」Y / N / ?

为什么必须随机抽样
    只在判错的条目上裁定，会系统性高估准确率。随机抽样才能给出无偏估计。

用法
    python scripts/adjudicate.py --select random --sample 60 --providers qwen,glm,kimi
    python scripts/adjudicate.py --select errors --providers qwen,glm,kimi
"""

import argparse
import collections
import itertools
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.request

PROVIDERS = {
    "qwen": {
        "key_env": "QWEN_API_KEY",
        "base": "https://dashscope.aliyuncs.com/compatible-mode/v1",
        "model": "qwen-plus",
        "temperature": 0,
    },
    "glm": {
        "key_env": "GLM_API_KEY",
        "base": "https://open.bigmodel.cn/api/paas/v4",
        "model": "glm-4-plus",
        "temperature": 0,
    },
    "kimi": {
        "key_env": "KIMI_API_KEY",
        "base": "https://api.moonshot.cn/v1",
        "model": "kimi-k3",
        # kimi-k3 是思考型模型，只接受 temperature=1，否则 400
        "temperature": 1,
    },
    "openai": {
        "key_env": "OPENAI_API_KEY",
        "base": "https://api.openai.com/v1",
        "model": "gpt-4o-mini",
        "temperature": 0,
    },
}

VERDICTS = {"Y", "N", "?"}
LABELS = {"bug", "enhancement", "documentation", "question"}

SYSTEM = """You are an independent auditor of GitHub issue triage labels.

You will see ONE issue and the single label that maintainers finally assigned (gold).
Your job: decide whether the GOLD label is correct for this issue.

Label definitions:
- bug: reports a concrete, observable wrong behaviour that already exists
  (exception, stack trace, wrong value, crash, regression tied to a version).
- enhancement: asks for a capability that does not exist yet
  (add support, make configurable, allow a usage, introduce a new option).
- documentation: the problem is in docs, Javadoc, examples, typos or migration notes.
- question: the author asks how to do something; no defect reported and no
  capability requested.

Important:
- Judge the gold label on its own merit. Do NOT try to guess what some other
  model predicted.
- If the issue text is empty or too short to decide, answer "?".

Reply with JSON only:
{"verdict": "Y|N|?", "suggested": "<label if verdict is N, else empty>", "reason": "<one short sentence>"}

Y = the gold label is correct
N = the gold label is wrong
? = insufficient information to judge"""


def load_jsonl(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def call(base, key, model, temperature, system, user, timeout=120):
    body = json.dumps(
        {
            "model": model,
            "messages": [
                {"role": "system", "content": system},
                {"role": "user", "content": user},
            ],
            "temperature": temperature,
            "max_tokens": 200,
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        base.rstrip("/") + "/chat/completions",
        data=body,
        headers={"Content-Type": "application/json", "Authorization": "Bearer " + key},
        method="POST",
    )
    backoff = 2
    last = None
    for _ in range(5):
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            last = e
            if e.code in (429, 500, 502, 503, 504):
                time.sleep(backoff)
                backoff = min(backoff * 2, 60)
                continue
            detail = ""
            try:
                detail = e.read().decode("utf-8")[:200]
            except Exception:
                pass
            raise RuntimeError(f"HTTP {e.code}: {detail}") from e
        except OSError as e:
            last = e
            time.sleep(backoff)
            backoff = min(backoff * 2, 60)
    raise RuntimeError(f"retry exhausted: {last}")


def parse_verdict(text):
    raw = (text or "").strip()
    fence = re.search(r"\{.*\}", raw, re.S)
    if fence:
        try:
            obj = json.loads(fence.group(0))
            v = str(obj.get("verdict", "")).strip().upper()
            if v in VERDICTS:
                sug = str(obj.get("suggested", "") or "").strip().lower()
                return v, sug if sug in LABELS else "", str(obj.get("reason", ""))
        except Exception:
            pass
    m = re.search(r'"verdict"\s*:\s*"(Y|N|\?)"', raw)
    if m:
        return m.group(1), "", ""
    return "?", "", "parse_error"


def pabak(a):
    return 2 * a - 1


def kappa(pairs):
    n = len(pairs)
    if n == 0:
        return float("nan")
    cats = sorted({x for p in pairs for x in p})
    po = sum(1 for x, y in pairs if x == y) / n
    pe = 0.0
    for c in cats:
        pa = sum(1 for x, _ in pairs if x == c) / n
        pb = sum(1 for _, y in pairs if y == c) / n
        pe += pa * pb
    if pe >= 1:
        return float("nan")
    return (po - pe) / (1 - pe)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--issues", default="data/issues.jsonl")
    ap.add_argument("--gold", default="data/split_type_test_nonempty.jsonl")
    ap.add_argument("--pred", default="reports/pred_type_baseline.jsonl")
    ap.add_argument("--select", choices=["random", "errors", "all"], default="random")
    ap.add_argument("--sample", type=int, default=60)
    ap.add_argument("--providers", default="qwen,glm,kimi")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--out", default="")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    active = []
    for name in [p.strip() for p in args.providers.split(",") if p.strip()]:
        cfg = PROVIDERS.get(name)
        if not cfg:
            print(f"[warn] 未知 provider: {name}", file=sys.stderr)
            continue
        key = os.environ.get(cfg["key_env"])
        if not key:
            print(f"[warn] {name}: 缺 {cfg['key_env']}", file=sys.stderr)
            continue
        active.append(
            {
                "name": name,
                "key": key,
                "base": os.environ.get(name.upper() + "_BASE_URL", cfg["base"]),
                "model": os.environ.get(name.upper() + "_MODEL", cfg["model"]),
                "temperature": cfg.get("temperature", 0),
            }
        )
    if not active:
        print("没有可用 provider", file=sys.stderr)
        sys.exit(2)

    print("[info] 审计员: " + ", ".join(f"{a['name']}({a['model']})" for a in active))

    meta = {r["number"]: r for r in load_jsonl(args.issues)}
    gold = {r["number"]: r["label"] for r in load_jsonl(args.gold)}
    pred = {r["number"]: r["pred"] for r in load_jsonl(args.pred)}

    items = [n for n in gold if n in pred]
    if args.select == "errors":
        items = [n for n in items if gold[n] != pred[n]]
    elif args.select == "random":
        rng = random.Random(args.seed)
        items.sort()
        items = rng.sample(items, min(args.sample, len(items)))

    print(f"[info] select={args.select} 条目数={len(items)}")

    rows = []
    for idx, n in enumerate(items, 1):
        r = meta.get(n, {})
        body = (r.get("body") or "").strip()
        user = (
            f"Issue #{n}\nTitle: {r.get('title','')}\n\n"
            f"Body:\n{body[:2500] if body else '(empty)'}\n\n"
            f"Gold label assigned by maintainers: {gold[n]}\n\n"
            "Is this gold label correct for this issue?"
        )
        verdicts = {}
        for a in active:
            try:
                resp = call(
                    a["base"], a["key"], a["model"], a["temperature"], SYSTEM, user
                )
                raw = resp["choices"][0]["message"]["content"]
                v, sug, reason = parse_verdict(raw)
            except Exception as e:  # noqa: BLE001
                v, sug, reason = "?", "", f"error: {e}"
            verdicts[a["name"]] = (v, sug, reason)
        rows.append(
            {
                "number": n,
                "title": r.get("title", ""),
                "gold": gold[n],
                "pred": pred[n],
                "match": gold[n] == pred[n],
                "empty_body": not body,
                "verdicts": verdicts,
            }
        )
        if idx % 10 == 0:
            print(f"  [{idx}/{len(items)}]")

    # 多数票
    def majority(row):
        votes = [row["verdicts"][a["name"]][0] for a in active]
        real = [v for v in votes if v != "?"]
        if not real:
            return "?"
        c = collections.Counter(real)
        return c.most_common(1)[0][0]

    for row in rows:
        row["majority"] = majority(row)

    out = []
    out.append(f"# 多模型裁定（select={args.select}，{len(rows)} 条）\n")
    out.append("**问题**：这条 issue 的**金标本身**对不对？ `Y` 对 / `N` 错 / `?` 信息不足\n")
    out.append("审计员：" + "、".join(f"`{a['name']}`({a['model']})" for a in active))
    out.append("")

    out.append("## 各审计员的判定分布\n")
    out.append("| 审计员 | Y 金标对 | N 金标错 | ? 信息不足 |")
    out.append("| --- | --- | --- | --- |")
    for a in active:
        c = collections.Counter(r["verdicts"][a["name"]][0] for r in rows)
        out.append(f"| `{a['name']}` | {c['Y']} | {c['N']} | {c['?']} |")
    out.append("")

    if len(active) >= 2:
        out.append("## 两两一致性\n")
        out.append("| 审计员对 | 一致率 | Cohen's kappa | PABAK |")
        out.append("| --- | --- | --- | --- |")
        for a, b in itertools.combinations([a["name"] for a in active], 2):
            pairs = [
                (r["verdicts"][a][0], r["verdicts"][b][0]) for r in rows
            ]
            agree = sum(1 for x, y in pairs if x == y) / max(len(pairs), 1)
            out.append(
                f"| {a} vs {b} | {agree:.3f} | {kappa(pairs):.3f} | "
                f"**{pabak(agree):.3f}** |"
            )
        out.append("")
        out.append(
            "> **卡帕悖论**：判定高度集中在一个类别时 kappa 会退化到 0。"
            "以 **PABAK = 2×一致率−1** 判读：≥0.8 强一致，0.6–0.8 中等，<0.4 不可用。\n"
        )

    # 金标噪声与校正准确率（仅 random 才有无偏意义）
    n = len(rows)
    maj_n = sum(1 for r in rows if r["majority"] == "N")
    maj_y = sum(1 for r in rows if r["majority"] == "Y")
    maj_q = sum(1 for r in rows if r["majority"] == "?")
    out.append("## 金标噪声估计\n")
    out.append(f"- 多数票判 `Y`（金标对）：**{maj_y}**")
    out.append(f"- 多数票判 `N`（金标错）：**{maj_n}**")
    out.append(f"- 无法判定 `?`：**{maj_q}**")
    if maj_y + maj_n:
        out.append(
            f"- **金标噪声率 ≈ {maj_n / (maj_y + maj_n):.1%}**"
            f"（在可判定的 {maj_y + maj_n} 条里）"
        )
    out.append("")

    if args.select == "random" and n:
        lower = sum(1 for r in rows if r["match"] and r["majority"] == "Y")
        upper = sum(
            1
            for r in rows
            if (r["match"] and r["majority"] == "Y")
            or (not r["match"] and r["majority"] == "N")
        )
        out.append("## 校正后的准确率（随机样本，无偏）\n")
        out.append(f"- 原始：模型匹配金标 **{sum(1 for r in rows if r['match'])}/{n}** = "
                   f"{sum(1 for r in rows if r['match'])/n:.4f}")
        out.append(
            f"- **下界**（只把「匹配且金标对」算对）：**{lower}/{n} = {lower/n:.4f}**"
        )
        out.append(
            f"- **上界**（再加「不匹配但金标错」）：**{upper}/{n} = {upper/n:.4f}**"
        )
        out.append("")
        out.append(
            "> 区间而不是点估计：因为「金标错」时无法确认模型的替代答案一定对。"
        )
        out.append(
            "> 报上界会被质疑，报下界偏保守 —— **报区间最诚实**。\n"
        )

    focus = [
        r
        for r in rows
        if len({r["verdicts"][a["name"]][0] for a in active}) > 1
        or r["majority"] == "N"
    ]
    out.append(f"## 需要你看的：{len(focus)} 条\n")
    for r in focus:
        tag = "匹配" if r["match"] else "**不匹配**"
        out.append(f"### #{r['number']} {r['title']}\n")
        out.append(
            f"- 金标 `{r['gold']}` ｜ 预测 `{r['pred']}` ｜ 模型{tag}"
            + (" ｜ 正文为空" if r["empty_body"] else "")
        )
        for a in active:
            v, sug, reason = r["verdicts"][a["name"]]
            extra = f"（建议 `{sug}`）" if sug else ""
            out.append(f"  - `{a['name']}` → **{v}**{extra} {reason}")
        out.append("- **我的裁定：** ")
        out.append("")

    path = args.out or f"reports/adjudication_{args.select}.md"
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print(f"\n写入 {path}")
    print(f"多数票: Y={maj_y} N={maj_n} ?={maj_q}")
    print(f"需人工看: {len(focus)} 条")


if __name__ == "__main__":
    main()
