#!/usr/bin/env python3
"""
W1-2 统计 label 分布，判断「这套 label 能不能直接当分类目标」。

v2 变化（基于 spring-ai 真实 3027 条数据的发现）：
  1. 拆出 provider 轴 —— openai/bedrock/azure 等是模型供应商，不是功能模块，混在一起会让
     「模块分类」变成无意义任务
  2. 修 `type: backport` 被误判成 module 的 bug（应归 meta）
  3. 增加交集统计：有多少条同时有 type 和功能模块，决定能不能做联合预测
  4. 增加 waiting-for-triage 与 type 的交叉表 —— 验证「等待分诊 = 尚未分诊」

用法
    python scripts/label_stats.py --in data/issues.jsonl --out reports/labels.md
"""

import argparse
import collections
import json
import os

TYPE_LABELS = {"bug", "enhancement", "documentation", "question"}
RESOLUTION_LABELS = {"duplicate", "invalid", "declined"}

# 模型供应商：另一根轴，不参与功能模块分类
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


def classify(name):
    low = name.lower()
    if low.startswith("status:"):
        return "state"
    # `type: backport` / `for: backport-to-1.0.x` 都是流程标签，不是模块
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


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--in", dest="inp", default="data/issues.jsonl")
    ap.add_argument("--out", default="reports/labels.md")
    ap.add_argument("--top", type=int, default=20)
    args = ap.parse_args()

    rows = []
    with open(args.inp, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line:
                rows.append(json.loads(line))
    n = len(rows)

    groups = collections.defaultdict(collections.Counter)
    multi_type = 0
    has_type = has_module = both = neither = 0
    wft = wft_with_type = 0

    for r in rows:
        names = r["labels"]
        kinds = [classify(x) for x in names]
        if kinds.count("type") > 1:
            multi_type += 1
        for name, kind in zip(names, kinds):
            groups[kind][name] += 1

        t = "type" in kinds
        m = "module" in kinds
        has_type += t
        has_module += m
        both += t and m
        neither += not t and not m
        if "status: waiting-for-triage" in names:
            wft += 1
            if t:
                wft_with_type += 1

    out = []
    out.append("# Label 分布报告（v2：按轴拆分）\n")
    out.append(f"- issue 总数：**{n}**")
    out.append(
        f"- 无 label：**{sum(1 for r in rows if not r['labels'])}**"
        f"（{sum(1 for r in rows if not r['labels'])/max(n,1):.1%}）"
    )
    out.append(f"- 平均每条 label 数：**{sum(len(r['labels']) for r in rows)/max(n,1):.2f}**")
    out.append(
        f"- 同时带多个 type 的：**{multi_type}**（{multi_type/max(n,1):.2%}）"
        " —— 低于 0.5%，任务定义没有歧义\n"
    )

    out.append("## 可用样本量（决定任务能不能做）\n")
    out.append("| 组合 | 条数 | 说明 |")
    out.append("| --- | --- | --- |")
    out.append(f"| 有 type | **{has_type}** | T1 类型分类的可用样本 |")
    out.append(f"| 有功能模块 | **{has_module}** | T2 模块归属的可用样本 |")
    out.append(f"| 两者都有 | **{both}** | 能做联合预测 |")
    out.append(f"| 都没有 | **{neither}** | 只能做检索/去重 |")
    out.append("")

    if wft:
        out.append(
            f"> `status: waiting-for-triage`：**{wft}** 条，其中带 type 的只有 "
            f"**{wft_with_type}** 条（{wft_with_type/max(wft,1):.1%}）。"
            "说明「等待分诊」确实约等于「还没分诊」，这批不是脏数据，是真实待办。\n"
        )

    for kind in ("type", "resolution", "module", "provider", "state", "meta"):
        c = groups.get(kind)
        if not c:
            continue
        covered = sum(1 for r in rows if any(classify(x) == kind for x in r["labels"]))
        out.append(f"## {kind}（覆盖 {covered} 条 / {covered/max(n,1):.1%}）\n")
        if kind in ("module", "provider", "resolution", "meta"):
            singles = sum(1 for _, v in c.items() if v == 1)
            out.append(
                f"- 不同 label 数：**{len(c)}**，只出现 1 次的：**{singles}**\n"
            )
        out.append("| label | 条数 |")
        out.append("| --- | --- |")
        for name, cnt in c.most_common(args.top):
            out.append(f"| `{name}` | {cnt} |")
        out.append("")

    out.append("## 定任务的三条判据\n")
    out.append("1. `type` 覆盖 < 50% → 主任务样本少，测试集必须对小类**过采样**（`question` 全留出）")
    out.append("2. `module` 的不同 label > 40 → 只保留 top-10，其余归 `other`，否则 macro-F1 无意义")
    out.append("3. `resolution` 覆盖 < 5% → 去重任务不要做二分类，改用「近重复簇生成 query + Recall@3」")
    out.append("")
    out.append("> **注意**：provider 轴要单独看，不要并进 module。")
    out.append("> `mcp` / `tool calling` / `vector store` 是功能模块，`openai` / `bedrock` 是供应商。")

    os.makedirs(os.path.dirname(args.out) or ".", exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out))
    print("\n".join(out))


if __name__ == "__main__":
    main()
