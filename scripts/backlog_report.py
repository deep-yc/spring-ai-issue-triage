#!/usr/bin/env python3
"""
L3 Backlog 实战评估：在 1089 条「待分诊」issue 上做不看金标的评估。

为什么 L3 不同于 L1/L2
    L1/L2 都在有金标的 30% 语料上评测。剩下 70% 挂着 status: waiting-for-triage，
    没有标签、也就没有金标。但它们恰恰是真实待办 —— L3 就是评估「在这些真问题上，
    系统能产出什么」。

三个不需要金标的代理指标
    1. backlog 内去重：在积压里找近重复，直接可交付给维护者
    2. 预测分布一致性：backlog 上的预测分布 vs 已分诊子集的真实分布
    3. 建议可用率：抽样让审计员判断「这个建议能不能直接用」

用法
    python scripts/backlog_report.py                        # 只做免费的去重部分
    python scripts/backlog_report.py --pred reports/pred_backlog.jsonl
"""

import argparse
import collections
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from retrieval_eval import build_clusters  # noqa: E402

WAIT = "status: waiting-for-triage"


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
    ap.add_argument("--issues", default="data/issues.jsonl")
    ap.add_argument("--pred", default="", help="backlog 的预测文件（可选）")
    ap.add_argument("--out", default="reports/backlog_report.md")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

    rows = [r for r in load_jsonl(args.issues) if r.get("created_at")]
    backlog = [r for r in rows if WAIT in r.get("labels", [])]
    labeled = [r for r in rows if r not in backlog]
    backlog.sort(key=lambda r: r["created_at"])
    print(f"[info] 全部 {len(rows)}，backlog {len(backlog)}，其余 {len(labeled)}")

    titles = [r.get("title", "") for r in backlog]
    bodies = [r.get("body", "") for r in backlog]
    clusters = build_clusters(titles, bodies)
    multi = [c for c in clusters if len(c) >= 2]
    sizes = sorted((len(c) for c in multi), reverse=True)
    print(f"[info] backlog 内簇 {len(clusters)}，含 ≥2 条 {len(multi)}")

    out = []
    out.append("# L3 Backlog 评估（不看金标）\n")
    out.append(f"- 语料总量：**{len(rows)}**")
    out.append(f"- **待分诊 backlog：{len(backlog)}**（{len(backlog)/len(rows):.1%}）")
    out.append(f"- 已分诊：{len(labeled)}")
    out.append("")

    out.append("## 代理指标 1：backlog 内部近重复\n")
    out.append(f"- 近重复簇：**{len(clusters)}**")
    out.append(f"- 含 ≥2 条的簇：**{len(multi)}**")
    covered = sum(len(c) for c in multi)
    out.append(f"- 涉及 issue：**{covered}** 条（占 backlog {covered/max(len(backlog),1):.1%}）")
    out.append(f"- **可合并/关闭的重复条目估计：{covered - len(multi)} 条**")
    out.append("")
    if sizes:
        out.append(f"最大的 5 组：{sizes[:5]}")
        out.append("")

    out.append("### 最大的重复组（前 5 组）\n")
    multi_sorted = sorted(multi, key=len, reverse=True)[:5]
    for gi, cl in enumerate(multi_sorted, 1):
        out.append(f"**组 {gi}（{len(cl)} 条）**")
        for i in sorted(cl, key=lambda k: backlog[k]["created_at"]):
            r = backlog[i]
            out.append(
                f"- #{r['number']} `{r['created_at'][:10]}` {r['title'][:90]}"
            )
        out.append("")

    # 代理指标 2：分布一致性
    def dist(rs, key="label"):
        return collections.Counter(key(r) for r in rs)

    if args.pred and os.path.exists(args.pred):
        pred = {r["number"]: r["pred"] for r in load_jsonl(args.pred)}
        got = [(r, pred[r["number"]]) for r in backlog if r["number"] in pred]
        out.append("## 代理指标 2：预测分布一致性\n")
        out.append(f"- 已预测：**{len(got)}** / {len(backlog)}")
        pd_ = collections.Counter(p for _, p in got)

        # 已分诊子集的真实类型分布（只取有 type 标签的）
        TYPES = {"bug", "enhancement", "documentation", "question"}
        gold = collections.Counter(
            next((lb for lb in r["labels"] if lb in TYPES), None) for r in labeled
        )
        gold.pop(None, None)

        out.append("")
        out.append("| 类别 | backlog 预测占比 | 已分诊真实占比 | 差值 |")
        out.append("| --- | --- | --- | --- |")
        for lab in sorted(set(pd_) | set(gold)):
            a = pd_[lab] / max(len(got), 1)
            b = gold[lab] / max(sum(gold.values()), 1)
            out.append(f"| `{lab}` | {a:.1%} | {b:.1%} | {a-b:+.1%} |")
        out.append("")
        out.append(
            "> 差值大说明存在**协变量漂移**：积压里的问题类型和已分诊的不一样。"
            "这本身是个发现，也解释了为什么模型在 backlog 上可能更差。\n"
        )

        # 输出分诊清单
        csv_path = "data/backlog_triage.csv"
        with open(csv_path, "w", encoding="utf-8") as fh:
            fh.write("issue_number,created_at,title,suggested_label,url\n")
            for r, p in got:
                t = r.get("title", "").replace('"', "'").replace(",", " ")
                fh.write(
                    f"{r['number']},{r['created_at'][:10]},\"{t}\",{p},"
                    f"https://github.com/spring-projects/spring-ai/issues/{r['number']}\n"
                )
        out.append(f"分诊清单已写入 `{csv_path}`（{len(got)} 行）。\n")
    else:
        out.append("## 代理指标 2：预测分布一致性\n")
        out.append("（未提供 `--pred`，跳过）\n")

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print("\n".join(out[:40]))


if __name__ == "__main__":
    main()
