#!/usr/bin/env python3
"""聚合 K 折交叉验证结果：每折指标 + 均值 ± 标准差。

用法
    python scripts/aggregate_cv.py --task module --folds 5

读 data/split_<task>_cv_fold{i}.jsonl 和 reports/pred_<task>_fold{i}.jsonl
"""

import argparse
import collections
import json
import os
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


def mean_std(xs):
    n = len(xs)
    m = sum(xs) / n
    if n < 2:
        return m, 0.0
    var = sum((x - m) ** 2 for x in xs) / (n - 1)
    return m, var ** 0.5


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--task", default="module")
    ap.add_argument("--folds", type=int, default=5)
    ap.add_argument("--suffix", default="", help="预测文件名后缀，如 _v2")
    ap.add_argument("--out", default="")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    rows_out = []
    all_pairs = []
    labels = set()

    for f in range(1, args.folds + 1):
        gold_path = f"data/split_{args.task}_cv_fold{f}.jsonl"
        pred_path = f"reports/pred_{args.task}{args.suffix}_fold{f}.jsonl"
        if not (os.path.exists(gold_path) and os.path.exists(pred_path)):
            print(f"[skip] fold{f}: 缺文件")
            continue
        gold = {r["number"]: r["label"] for r in load_jsonl(gold_path)}
        pred = {r["number"]: r["pred"] for r in load_jsonl(pred_path)}
        pairs = [(g, pred[n]) for n, g in gold.items() if n in pred]
        missing = len(gold) - len(pairs)
        labs = sorted({g for g, _ in pairs} | {p for _, p in pairs})
        acc = sum(1 for g, p in pairs if g == p) / max(len(pairs), 1)
        f1 = macro_f1(pairs, labs)
        rows_out.append((f, len(pairs), missing, acc, f1))
        all_pairs.extend(pairs)
        labels |= set(labs)

    labels = sorted(labels)
    accs = [r[3] for r in rows_out]
    f1s = [r[4] for r in rows_out]
    acc_m, acc_s = mean_std(accs)
    f1_m, f1_s = mean_std(f1s)
    pooled_acc = sum(1 for g, p in all_pairs if g == p) / max(len(all_pairs), 1)
    pooled_f1 = macro_f1(all_pairs, labels)

    out = []
    out.append(f"# {args.task} 交叉验证结果\n")
    out.append("| fold | n | missing | accuracy | macro-F1 |")
    out.append("| --- | --- | --- | --- | --- |")
    for f, n, miss, acc, f1 in rows_out:
        out.append(f"| {f} | {n} | {miss} | {acc:.4f} | {f1:.4f} |")
    out.append("")
    out.append("## 汇总\n")
    out.append("| 口径 | accuracy | macro-F1 |")
    out.append("| --- | --- | --- |")
    out.append(
        f"| 各折均值 ± 标准差 | **{acc_m:.4f} ± {acc_s:.4f}** | "
        f"**{f1_m:.4f} ± {f1_s:.4f}** |"
    )
    out.append(f"| 合并全部样本 | {pooled_acc:.4f} | {pooled_f1:.4f} |")
    out.append("")
    out.append("## 分类别（合并）\n")
    out.append("| 类别 | support | precision | recall | F1 |")
    out.append("| --- | --- | --- | --- | --- |")
    for lab in labels:
        tp = sum(1 for g, p in all_pairs if g == lab and p == lab)
        fp = sum(1 for g, p in all_pairs if g != lab and p == lab)
        fn = sum(1 for g, p in all_pairs if g == lab and p != lab)
        sup = sum(1 for g, _ in all_pairs if g == lab)
        prec = tp / (tp + fp) if (tp + fp) else 0.0
        rec = tp / (tp + fn) if (tp + fn) else 0.0
        f1 = 2 * prec * rec / (prec + rec) if (prec + rec) else 0.0
        out.append(
            f"| `{lab}` | {sup} | {prec:.3f} | {rec:.3f} | {f1:.3f} |"
        )
    out.append("")
    out.append(
        "> 标准差大说明折间不稳定，通常是样本少的类别导致的，报告时要说明。"
    )

    path = args.out or f"reports/cv_{args.task}.md"
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print("\n".join(out))


if __name__ == "__main__":
    main()
