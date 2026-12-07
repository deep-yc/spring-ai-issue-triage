# Issue 分诊 Agent —— 用公开语料做的 Java + Agent 工程实践

把 GitHub 上真实仓库的 issue 当作语料，做一个「自动分诊」系统：判断类型、归属模块、找出重复。
**没有编造场景，也没有编造指标** —— 每一条数据都有出处，每一个数字都带置信区间。

> 语料：`spring-projects/spring-ai`（3027 条 issue）+ `langchain4j/langchain4j`（2846 条，仅用于跨仓库验证）
> 模型：`deepseek-chat`（few-shot）｜ 审计：`qwen-plus` + `glm-4-plus`
> 仓库：<https://github.com/deep-yc/spring-ai-issue-triage>

---

## 结果

| 任务 | 指标 | 随机/多数类基线 | 提升 |
| --- | --- | --- | --- |
| **T1 类型分类**（4 类，时序切分） | macro-F1 **0.8874** | 0.1898 | **4.7×** |
| **T2 模块归属**（11 类，5 折 CV） | acc **0.6917** / macro-F1 **0.6525** | acc 0.2713 | **2.5×** |
| **T3 近重复检索**（118 组） | Recall@5 **0.9407** / MRR **0.8531** | 0.0074 | **127×** |
| **L3 Backlog 实战**（1089 条无标签积压） | 发现 **20 组近重复**；产出 1089 行分诊清单 | — | — |

T1 的补充口径（重要）：

| 口径 | n | accuracy |
| --- | --- | --- |
| 全部测试集 | 170 | 0.8412 |
| 剔除无正文样本 | 146 | **0.9041** `[0.856, 0.952]` |
| 双模型审计校正后 | 146 | **0.883 – 0.933**（区间） |

---

## 为什么是这个题目

没有真实业务场景，所以不问「去哪找一个场景」，而问 **「哪个公开语料天然带标签、带结局、带长尾」**。

答案是 GitHub Issue：

- 输入真实（真实用户提的真实问题，长尾极重）
- 标签现成（仓库自己的 label 体系）
- 结局可查（最终 label / 关联 PR / close 原因 / 维护者最后回复）
- 零成本、可复现

一句话：**场景不能搜，数据能搜。**

---

## 流水线

```mermaid
flowchart LR
    A[GitHub API<br/>3027 issues] --> B[(issues.jsonl)]
    B --> C[近重复聚类<br/>Jaccard + 倒排索引]
    C --> D[分组切分<br/>时间约束 + 整簇不跨边界]
    D --> E1[T1 类型<br/>521 条 → 池 344 / 测 170]
    D --> E2[T2 模块<br/>623 条 → 5 折 CV]
    C --> E3[T3 检索<br/>118 组近重复]
    E1 --> F[LLM few-shot 基线]
    E2 --> F
    E3 --> G[BM25 / 稠密向量 / RRF]
    F --> H[score.py<br/>bootstrap 95% CI]
    G --> I[Recall@K / MRR]
    H --> J[双模型审计<br/>PABAK 0.90]
```

## 目录

```
├── README.md
├── 项目蓝图.md              计划与进度（含全部决策记录）
├── data/                    抓下来的语料与切分产物
├── docs/adr/                5 份架构决策记录
├── eval/                    评测集模板与标注协议
├── reports/                 所有评测报告（数字都在这里）
└── scripts/
    ├── fetch_issues.py      拉 issue（分页 + 断点续跑 + 限流退避 + 过滤 PR）
    ├── label_stats.py       按 6 个轴统计 label 分布
    ├── build_dataset.py     聚类 + 分组切分 + 覆盖率报告
    ├── run_baseline.py      LLM few-shot 推理
    ├── score.py             accuracy / macro-F1 / CI / 混淆矩阵
    ├── compare.py           配对比较（Δ 的 CI + McNemar）
    ├── adjudicate.py        多模型独立裁定金标质量
    ├── retrieval_eval.py    BM25 / 稠密 / RRF 检索评测
    ├── aggregate_cv.py      K 折聚合
    └── export_conflicts.py  导出判错条目
```

---

## 快速开始

```bash
pip install numpy            # 仅 dense 检索需要；其余全是标准库

# 1. 拉数据（建议设 GITHUB_TOKEN，否则 60 次/小时）
export GITHUB_TOKEN=github_pat_xxx
python scripts/fetch_issues.py --repo spring-projects/spring-ai --out data/issues.jsonl

# 2. 看 label 分布
python scripts/label_stats.py --in data/issues.jsonl --out reports/labels.md

# 3. 构造 T1 数据集（时序切分）
python scripts/build_dataset.py --task type --mode temporal --cutoff 2025-10-01

# 4. 跑基线（需要 DEEPSEEK_API_KEY）
python scripts/run_baseline.py --fewshot 12 --prompt-version 1

# 5. 评分
python scripts/score.py \
  --gold data/split_type_temporal_temporal.jsonl \
  --pred reports/pred_type_baseline_v1.jsonl

# 6. 检索评测（--method bm25 无需 API key）
python scripts/retrieval_eval.py --method both --topk 5
```

一键复现（跳过已存在的产物）：

```bash
python scripts/run_all.py
```

---

## 方法要点

完整决策记录见 [`docs/adr/`](docs/adr/)。五个关键点：

### 1. 时间切分挡不住语义泄漏 → 按近重复簇分组切分

同一 bug 跨月反复上报，时间切分会把它拆到训练/测试两侧。
改为：先聚类，**整簇不跨边界**，再叠时间窗。污染率在构造上为 0。
`--dump-pairs` 导出候选对人工核查，Top-20 中 19 对真重复（precision ≈ 0.95）。

### 2. 70% 的语料没有分类标签 → 任务按数据重定

摸底发现只有 521 条有 type 标签，但 1089 条挂着 `status: waiting-for-triage`。
交叉表显示「等待分诊」=「尚未分诊」（1089 条里仅 4 条有 type）——**不是脏数据，是真实待办**。

### 3. Prompt 改动在 dev 有效、在 test 失效 → 标注惯例会漂移

v2 prompt 在 2025 年年中的样本上严格更优（4:0），在 2025-10 之后严格更差（0:9）。
两个方向都是单向的，不是噪声。推测与 2026-05 的一次批量分诊有关。
**结论：ground truth 本身在漂移，采用在 dev 上更差的 v1。**

### 4. 跨仓库不降反升 → 难度在标签一致性，不在任务

langchain4j 上零样本 acc **0.9100**，高于 spring-ai 同口径 **0.8472**。
若是记忆驱动，换仓库必然下降。实际上升，说明问题在 spring-ai 的标签更模糊。

### 5. 标注员不合格 → 放弃人工改双模型审计

作者没有该仓库的维护者上下文，自判比双模型审计宽松 3 条，方向还偏向自己的模型。
改用 `qwen-plus` + `glm-4-plus` 独立裁定，一致率 0.950 / **PABAK 0.900**，
金标噪声 **6.7%**（随机 60 条无偏抽样）。

---

## 诚实的局限

1. **没有人工验证。** 全部裁定来自两个 LLM，虽不同家族但同属当前一代。
2. **样本量小。** T1 测试集 146 条，CI 宽约 ±5 个点；T3 只有 118 条 query（占语料 3.9%）。
3. **T3 的 ground truth 是词法聚类产出的**，BM25 有主场优势。稠密向量拿 0.856 才算跨方法证据。
4. **T2 的 5 折里有一折被用于调 prompt**，0.6917 偏乐观，held-out 折是 0.6371。
5. **无线上部署。** 本项目止于离线评测，没有真实用户流量。
6. **L3 的分布对比是混淆的。** backlog 上 `documentation` 预测占比 3.1%，已分诊子集真实占比 16.6%。
   这个 13.5 点缺口既可能是协变量漂移，也可能是模型对 documentation 保守（测试集上它的
   precision 1.000 / recall 0.846，确认偏保守）。**没有 backlog 的金标，两者无法分离。**

---

## 可复现性

- 数据、切分、提示词、评测脚本全部在仓库里
- 所有指标用 bootstrap 报 95% CI，不报单点
- 所有 prompt 改动都用配对比较 + McNemar 判定，不靠均值差
- 所有 ADR 记录「备选方案与否决理由」，不只记结论
