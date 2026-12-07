#!/usr/bin/env python3
"""
配对比较两个预测方案：Δaccuracy / Δmacro-F1 的 95% CI + McNemar 精确检验。

为什么不能用「两个独立 CI 有没有重叠」来判断
    那是常见错误。CI 会重叠 ≠ 没有差异；CI 不重叠也 ≠ 有差异。
    正确做法是在同一批样本上做配对 bootstrap，直接对差值取区间。

用法
    python scripts/compare.py \
        --gold data/split_type_dev.jsonl \
        --a reports/pred_dev_v1.jsonl --a-name prompt-v1 \
        --b reports/pred_dev_v2.jsonl --b-name prompt-v2 \
        --out reports/compare_dev_v1_vs_v2.md

判读
    Δ 的 95% CI 包含 0        → 两个方案分不出高下，别宣称谁更好
    Δ 的 CI 整段在 0 右侧      → B 显著更好
    McNemar p < 0.05          → 准确率的差异不太可能是偶然
"""

import argparse
import collections
import json
import math
import os
import random
import sys


def load_jsonl(path):
    rows = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    return rows


def macro_f1(pairs, labels):
    f1s = []
    for lab in labels:
        tp = sum(1 for g, p in pairs if g == lab and p == lab)
        fp = sum(1 for g, p in pairs if g != lab and p == lab)
        fn = sum(1 for g, p in pairs if g == lab and p != lab)
        prec = tp / (tp + fp) if (tp + fp) else 0.0
        rec = tp / (tp + fn) if (tp + fn) else 0.0
        f1s.append(2 * prec * rec / (prec + rec) if (prec + rec) else 0.0)
    return sum(f1s) / len(f1s) if f1s else 0.0


def mcnemar_exact(b, c):
    """双侧精确 McNemar：H0 下 b ~ Binomial(b+c, 0.5)。"""
    n = b + c
    if n == 0:
        return 1.0
    k = min(b, c)
    tail = sum(math.comb(n, i) for i in range(k + 1)) / (2 ** n)
    return min(1.0, 2 * tail)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--gold", required=True)
    ap.add_argument("--a", required=True)
    ap.add_argument("--b", required=True)
    ap.add_argument("--a-name", default="A")
    ap.add_argument("--b-name", default="B")
    ap.add_argument("--out", default="")
    ap.add_argument("--boot", type=int, default=4000)
    ap.add_argument("--seed", type=int, default=42)
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    gold = {r["number"]: r["label"] for r in load_jsonl(args.gold)}
    pa = {r["number"]: r["pred"] for r in load_jsonl(args.a)}
    pb = {r["number"]: r["pred"] for r in load_jsonl(args.b)}

    nums = [n for n in gold if n in pa and n in pb]
    labels = [l for l, _ in collections.Counter(gold.values()).most_common()]
    n = len(nums)

    ga = [(gold[n], pa[n]) for n in nums]
    gb = [(gold[n], pb[n]) for n in nums]
    acc_a = sum(1 for g, p in ga if g == p) / n
    acc_b = sum(1 for g, p in gb if g == p) / n
    f1_a, f1_b = macro_f1(ga, labels), macro_f1(gb, labels)

    a_right_b_wrong = sum(
        1
        for g, pa_, pb_ in ((gold[n], pa[n], pb[n]) for n in nums)
        if pa_ == g and pb_ != g
    )
    a_wrong_b_right = sum(
        1
        for g, pa_, pb_ in ((gold[n], pa[n], pb[n]) for n in nums)
        if pa_ != g and pb_ == g
    )

    rng = random.Random(args.seed)
    d_acc, d_f1 = [], []
    for _ in range(args.boot):
        idx = [rng.randrange(n) for _ in range(n)]
        sa = [ga[i] for i in idx]
        sb = [gb[i] for i in idx]
        d_acc.append(
            sum(1 for g, p in sb if g == p) / n - sum(1 for g, p in sa if g == p) / n
        )
        d_f1.append(macro_f1(sb, labels) - macro_f1(sa, labels))
    d_acc.sort()
    d_f1.sort()
    lo, hi = int(0.025 * args.boot), int(0.975 * args.boot) - 1
    acc_ci = (d_acc[lo], d_acc[hi])
    f1_ci = (d_f1[lo], d_f1[hi])
    p = mcnemar_exact(a_right_b_wrong, a_wrong_b_right)

    def verdict(ci):
        if ci[0] > 0:
            return "B 显著更好"
        if ci[1] < 0:
            return "A 显著更好"
        return "**分不出高下**（CI 跨 0）"

    out = []
    out.append(f"# 配对比较：{args.a_name} vs {args.b_name}\n")
    out.append(f"- 配对样本：**{n}** 条")
    out.append(f"- A（{args.a_name}）：acc **{acc_a:.4f}**，macro-F1 **{f1_a:.4f}**")
    out.append(f"- B（{args.b_name}）：acc **{acc_b:.4f}**，macro-F1 **{f1_b:.4f}**\n")

    out.append("## 差值（B − A）\n")
    out.append("| 指标 | 点估计 | 95% CI | 结论 |")
    out.append("| --- | --- | --- | --- |")
    out.append(
        f"| Δaccuracy | {acc_b - acc_a:+.4f} | "
        f"[{acc_ci[0]:+.4f}, {acc_ci[1]:+.4f}] | {verdict(acc_ci)} |"
    )
    out.append(
        f"| Δmacro-F1 | {f1_b - f1_a:+.4f} | "
        f"[{f1_ci[0]:+.4f}, {f1_ci[1]:+.4f}] | {verdict(f1_ci)} |"
    )
    out.append("")

    out.append("## 逐条配对（McNemar）\n")
    out.append("| | 条数 |")
    out.append("| --- | --- |")
    out.append(f"| A 对 / B 错 | {a_right_b_wrong} |")
    out.append(f"| A 错 / B 对 | {a_wrong_b_right} |")
    out.append(f"| 精确 McNemar p 值 | **{p:.4f}** |")
    out.append("")
    out.append(
        "> p ≥ 0.05 → 准确率差异可以用抛硬币解释，不要拿它当结论。"
    )

    text = "\n".join(out)
    if args.out:
        os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
        with open(args.out, "w", encoding="utf-8") as fh:
            fh.write(text)
    print(text)


if __name__ == "__main__":
    main()
