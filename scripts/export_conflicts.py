#!/usr/bin/env python3
"""
导出「模型判错」的条目，附足够上下文供人工裁定：是模型错了，还是金标有问题？

这一步的价值
    accuracy 0.85 有两种可能：(a) 模型错 15%，(b) 金标错 15%，(c) 各错一半。
    只有人读一遍才能分开。分开之后才知道下一步该改模型还是改评测口径。

用法
    python scripts/export_conflicts.py \
        --issues data/issues.jsonl \
        --gold data/split_type_temporal_temporal.jsonl \
        --pred reports/pred_type_baseline.jsonl \
        --out reports/conflicts_springai.md \
        --body-chars 500

裁定方式
    在每条的 `裁定：` 后面写一个字母：
      M = 模型对，金标错
      G = 金标对，模型错
      B = 两边都说得通（边界模糊）
      ? = 看不懂，弃权（不计入）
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


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--issues", required=True, help="原始 issue 数据（含 body）")
    ap.add_argument("--gold", required=True)
    ap.add_argument("--pred", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--body-chars", type=int, default=500)
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    meta = {r["number"]: r for r in load_jsonl(args.issues)}
    gold = {r["number"]: r["label"] for r in load_jsonl(args.gold)}
    pred = {r["number"]: r["pred"] for r in load_jsonl(args.pred)}

    conflicts = []
    for n, g in gold.items():
        p = pred.get(n)
        if p is None or p == g:
            continue
        conflicts.append((g, p, n, meta.get(n, {})))
    conflicts.sort(key=lambda x: (x[0], x[1], x[2]))

    by_dir = collections.Counter((g, p) for g, p, _, _ in conflicts)

    out = []
    out.append(f"# 模型判错清单（{len(conflicts)} 条）\n")
    out.append("按「金标 → 预测」分组，逐条裁定。\n")
    out.append("| 方向 | 条数 |")
    out.append("| --- | --- |")
    for (g, p), c in by_dir.most_common():
        out.append(f"| `{g}` → `{p}` | {c} |")
    out.append("")
    out.append("> 裁定：`M`=模型对金标错 / `G`=金标对模型错 / `B`=边界模糊 / `?`=弃权\n")

    cur = None
    for g, p, n, r in conflicts:
        if (g, p) != cur:
            cur = (g, p)
            out.append(f"\n## `{g}` → `{p}`\n")
        body = (r.get("body") or "").strip().replace("\n", " ")
        if len(body) > args.body_chars:
            body = body[: args.body_chars] + " …"
        labels = ", ".join(r.get("labels", [])) or "（无）"
        out.append(f"### #{n} {r.get('title','')}\n")
        out.append(f"- 金标 `{g}` ｜ 预测 `{p}` ｜ 现有全部 label：{labels}")
        out.append(f"- 创建：{r.get('created_at','')[:10]} ｜ 链接：{r.get('html_url','')}")
        out.append(f"- 正文：{body or '（空）'}")
        out.append("- **裁定：** ")
        out.append("")

    text = "\n".join(out)
    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as fh:
        fh.write(text)
    print(f"写入 {args.out}，共 {len(conflicts)} 条")
    for (g, p), c in by_dir.most_common():
        print(f"  {g} -> {p}: {c}")


if __name__ == "__main__":
    main()
