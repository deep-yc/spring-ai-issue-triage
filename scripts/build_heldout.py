#!/usr/bin/env python3
"""
生成 held-out 语料：把评测集样本从语料里剔除。

为什么必须剔除
    T1/T2 的测试样本本身就在 data/issues.jsonl 里。不剔除的话检索 top-1 永远是它自己
    （标题 Jaccard 1.00、分数最高），闸门会 100% 升级、Agent 会判「自己重复自己」——
    这就是 ADR-0001 说的语义泄漏，只是从切分阶段挪到了检索阶段。
    实测：不剔除时 146 条里 114 条判了自己，剔除后归零。

用法
    python scripts/build_heldout.py
    python scripts/build_heldout.py --issues data/issues.jsonl \
        --eval data/split_type_test_nonempty.jsonl --out data/issues_heldout.jsonl

产物
    data/issues_heldout.jsonl   给评测用：TRIAGE_ISSUES=../data/issues_heldout.jsonl
"""

import argparse
import json
import sys


def load_numbers(path, key="number"):
    nums = set()
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line:
                continue
            row = json.loads(line)
            if key in row:
                nums.add(int(row[key]))
    return nums


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--issues", default="data/issues.jsonl", help="全量语料")
    ap.add_argument("--eval", default="data/split_type_test_nonempty.jsonl",
                    help="评测集（其中的 number 会被剔除）")
    ap.add_argument("--out", default="data/issues_heldout.jsonl", help="输出路径")
    args = ap.parse_args()

    try:
        drop = load_numbers(args.eval)
    except FileNotFoundError as e:
        sys.exit(f"评测集不存在：{e.filename}（先跑 scripts/build_dataset.py）")

    total = 0
    kept = []
    with open(args.issues, "r", encoding="utf-8") as fh:
        for line in fh:
            if not line.strip():
                continue
            total += 1
            if int(json.loads(line)["number"]) not in drop:
                kept.append(line if line.endswith("\n") else line + "\n")

    if not kept:
        sys.exit("剔除后语料为空 —— 检查 --issues 与 --eval 是不是同一批 issue")

    with open(args.out, "w", encoding="utf-8") as fh:
        fh.writelines(kept)

    print(f"[heldout] corpus={total}  test={len(drop)}  kept={len(kept)}  -> {args.out}")
    if len(kept) != total - len(drop):
        print("[heldout] 注意：kept 与 corpus-test 不等，可能评测集里有不在语料中的编号")


if __name__ == "__main__":
    main()
