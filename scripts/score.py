#!/usr/bin/env python3
"""
评测脚本：读预测 + 金标，算 accuracy / macro-F1 / per-class / 混淆矩阵 / bootstrap 置信区间。

零依赖，纯标准库。

用法
    python scripts/score.py --gold data/split_type_temporal_temporal.jsonl \
        --pred reports/pred_type_baseline.jsonl \
        --out reports/score_type_baseline.md

pred 文件的格式（一行一条）：
    {"number": 1234, "pred": "bug"}
    {"number": 1235, "pred": "enhancement", "raw": "...", "cost": 0.0001}

没有预测的 issue 记为 missing，单独统计，不计入准确率分母——但会显著影响结论，
所以报告里必须显示 missing 数量。
"""

import argparse
import collections
import json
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


def prf(tp, fp, fn):
    p = tp / (tp + fp) if (tp + fp) else 0.0
    r = tp / (tp + fn) if (tp + fn) else 0.0
    f = 2 * p * r / (p + r) if (p + r) else 0.0
    return p, r, f


def macro_f1(pairs, labels):
    f1s = []
    for lab in labels:
        tp = sum(1 for g, p in pairs if g == lab and p == lab)
        fp = sum(1 for g, p in pairs if g != lab and p == lab)
        fn = sum(1 for g, p in pairs if g == lab and p != lab)
        f1s.append(prf(tp, fp, fn)[2])
    return sum(f1s) / len(f1s) if f1s else 0.0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--gold", required=True)
    ap.add_argument("--pred", required=True)
    ap.add_argument("--out", default="")
    ap.add_argument("--boot", type=int, default=2000)
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument(
        "--only-labels", default="",
        help="逗号分隔；只评测这些金标类别，用于跨仓库可比口径（如 bug,enhancement）",
    )
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    gold = {r["number"]: r["label"] for r in load_jsonl(args.gold)}
    pred = {r["number"]: r["pred"] for r in load_jsonl(args.pred)}

    if args.only_labels:
        keep = {x.strip() for x in args.only_labels.split(",") if x.strip()}
        gold = {n: l for n, l in gold.items() if l in keep}

    labels = [l for l, _ in collections.Counter(gold.values()).most_common()]
    pairs = []
    missing = []
    extra = [n for n in pred if n not in gold]
    for n, g in gold.items():
        if n in pred:
            pairs.append((g, pred[n]))
        else:
            missing.append(n)

    n = len(pairs)
    correct = sum(1 for g, p in pairs if g == p)
    acc = correct / n if n else 0.0
    mf1 = macro_f1(pairs, labels)

    # bootstrap 95% CI
    rng = random.Random(args.seed)
    boot_acc, boot_f1 = [], []
    if n >= 5:
        for _ in range(args.boot):
            sample = [pairs[rng.randrange(n)] for _ in range(n)]
            boot_acc.append(sum(1 for g, p in sample if g == p) / n)
            boot_f1.append(macro_f1(sample, labels))
        boot_acc.sort()
        boot_f1.sort()
        lo, hi = int(0.025 * len(boot_acc)), int(0.975 * len(boot_acc)) - 1
        acc_ci = (boot_acc[lo], boot_acc[hi])
        f1_ci = (boot_f1[lo], boot_f1[hi])
    else:
        acc_ci = f1_ci = (float("nan"), float("nan"))

    out = []
    out.append("# 评测报告\n")
    out.append(f"- 金标条数：**{len(gold)}**")
    out.append(f"- 有预测：**{n}**")
    out.append(f"- **missing：{len(missing)}**" + ("（必须解释，否则指标不可信）" if missing else " ✅"))
    if extra:
        out.append(f"- 多出来的预测（金标里没有）：{len(extra)} 条，已忽略")
    out.append("")
    out.append("## 主指标\n")
    out.append("| 指标 | 值 | 95% CI（bootstrap） |")
    out.append("| --- | --- | --- |")
    out.append(f"| accuracy | **{acc:.4f}** | [{acc_ci[0]:.4f}, {acc_ci[1]:.4f}] |")
    out.append(f"| macro-F1 | **{mf1:.4f}** | [{f1_ci[0]:.4f}, {f1_ci[1]:.4f}] |")
    out.append("")

    out.append("## 分类别\n")
    out.append("| 类别 | support | precision | recall | F1 | 备注 |")
    out.append("| --- | --- | --- | --- | --- | --- |")
    for lab in labels:
        tp = sum(1 for g, p in pairs if g == lab and p == lab)
        fp = sum(1 for g, p in pairs if g != lab and p == lab)
        fn = sum(1 for g, p in pairs if g == lab and p != lab)
        prec, rec, f1 = prf(tp, fp, fn)
        sup = sum(1 for g, _ in pairs if g == lab)
        note = "support<10，F1 不可信" if sup < 10 else ""
        out.append(
            f"| `{lab}` | {sup} | {prec:.3f} | {rec:.3f} | {f1:.3f} | {note} |"
        )
    out.append("")

    out.append("## 混淆矩阵（行=金标，列=预测）\n")
    out.append("| 金标 \\ 预测 | " + " | ".join(f"`{l}`" for l in labels) + " |")
    out.append("| --- | " + " | ".join("---" for _ in labels) + " |")
    for g in labels:
        cells = []
        for p in labels:
            cells.append(str(sum(1 for gg, pp in pairs if gg == g and pp == p)))
        out.append(f"| `{g}` | " + " | ".join(cells) + " |")
    out.append("")

    out.append("## 怎么读这份报告\n")
    out.append("- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support")
    out.append("- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy")
    out.append("- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上")
    out.append("- missing 不为 0 → 指标不可比，先补齐再比")

    text = "\n".join(out)
    if args.out:
        os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
        with open(args.out, "w", encoding="utf-8") as fh:
            fh.write(text)
    print(text)


if __name__ == "__main__":
    main()
