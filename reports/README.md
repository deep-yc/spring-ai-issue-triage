# 评测报告索引

所有数字都在这个目录里，每份都可以用 `scripts/` 下的脚本复现。
建议按下面的顺序读——它跟开发顺序一致。

---

## 1. 数据摸底

| 文件 | 内容 |
| --- | --- |
| `labels.md` | spring-ai 3027 条的 label 分布，按类型/模块/供应商/状态/结局/元信息六轴拆分 |
| `labels_lc4j.md` | langchain4j 同口径分布（类型覆盖 74.6%，远高于 spring-ai 的 17.2%） |
| `dataset_type_temporal.md` | T1 切分：聚类 + 时间窗，池 344 / 测试 170，污染率 0 |
| `dataset_module_cv.md` | T2 切分：5 折分组 CV，623 条 |

## 2. 分类指标

| 文件 | 内容 |
| --- | --- |
| `score_type_majority.md` | **多数类基线**：acc 0.6118 / macro-F1 0.1898（必须打败的底线） |
| `score_type_baseline.md` | T1 全量 170 条：acc 0.8412 / macro-F1 0.8036 |
| `score_type_nonempty.md` | T1 剔除 24 条无正文后 146 条：acc **0.9041** / macro-F1 **0.8874** |
| `cv_module.md` | T2 v1 prompt：5 折 acc 0.6500 / macro-F1 0.6239 |
| `cv_module_v2.md` | T2 v2 prompt：5 折 acc **0.6917** / macro-F1 **0.6525** |
| `score_lc4j_0shot.md` | **跨仓库泛化**：langchain4j 零样本 acc 0.9100 / F1 0.9382 |
| `score_lc4j_12shot.md` | 同上，带 spring-ai 的 12 条示例：acc 0.9050 |
| `java_retrieval.md` | **Java 服务侧复现检索指标**：BM25 0.8983（与 Python 一致）/ 稠密 0.8644 / 混合 0.9492 |
| `aug_prompt.md` | **检索增强 few-shot 三臂实验**：静态 12-shot 0.9110 / 检索 3-shot 0.9041 / 两者拼接 0.9110 —— 配对检验分不出高下，默认保持静态 |
| `aug_prompt_v2.md` | 同上实验的**修正版**：有标签示例池 + 类平衡 + 每臂 3 次，覆盖 85/146 → 144/146，结论仍为「分不出高下」 |
| `rerank.md` | **融合策略与重排对照**：线性融合 α=0.5 把 R@1 0.7966→0.8729、MRR 0.8609→0.9155；LLM 重排 R@1 略高但每条 +188 ms，不进默认链路 |
| `java_module_cv.md` | **Java 侧 5 折 CV 复现模块分类**：acc 0.7046±0.0323 / macro-F1 0.6597±0.0282（Python 0.6917 / 0.6525） |
| `improvement-plan.md` | 现状与缺口：本轮做了什么、三个静默 bug、下一步 P0–P3 |

## 3. 配对比较（判定「改动到底有没有用」）

| 文件 | 内容 |
| --- | --- |
| `compare_test_v1_vs_v2.md` | prompt v1 vs v2 在测试集上：9:0 站在 v1，p=0.0039 |
| `compare_dev_v1_vs_v2.md` | 同一改动在 dev 上：4:0 站在 v2 —— **方向相反，说明是时期效应** |
| `compare_module_v1_vs_v2.md` | T2 两版 prompt：26:4 站在 v2，p=0.0001 |
| `compare_module_fold5.md` | held-out fold5：7:3 方向一致但样本不足（p=0.34） |
| `compare_dev_zero_vs_12.md` | 零样本 vs 12 样本：1:2，p=1.0 —— 示例几乎没起作用 |

## 4. 金标质量审计

| 文件 | 内容 |
| --- | --- |
| `adjudication_random.md` | 随机 60 条无偏抽样：金标噪声 **6.7%**，校正准确率 **0.883–0.933** |
| `adjudication_errors.md` | 14 条判错的金标审计：6 条金标错 / 3 条模型错 / 5 条边界模糊 |
| `adjudication_springai.md` | 早期单模型初判（已被上面的双模型结果取代，保留作对照） |
| `conflicts_springai.md` / `conflicts_lc4j.md` | 判错清单，每条带正文供人工裁定 |

## 5. 近重复检索（T3）

| 文件 | 内容 |
| --- | --- |
| `retrieval.md` | BM25 / 稠密向量 / RRF 三法对比：混合 Recall@5 **0.9407** / MRR 0.8531，随机基线 127× |

## 6. 真实积压应用（L3）

| 文件 | 内容 |
| --- | --- |
| `backlog_report.md` | 1089 条待分诊 issue：检出 20 组近重复、分诊清单、分布一致性 |
| `../data/backlog_triage.csv` | 1089 行分诊清单（交付物，已入库） |

## 7. Java 服务评测

| 文件 | 内容 |
| --- | --- |
| `java_eval.json` | Java 侧跑 146 条的结果（acc 0.8973，与 Python 145/146 一致） |
| `java_pred.jsonl` | Java 侧逐条预测，用于和 Python diff |

## 8. 可贡献 issue 选题（附加能力）

| 文件 | 内容 |
| --- | --- |
| `contrib_candidates.md` | spring-ai 全量候选（open 1035 → 无人认领 977 → 无 PR 提及 924） |
| `contrib_mcp.md` | 只看 mcp 模块：30 → 20 |
| `contrib_recent.md` | 2026-06 之后 + 关键词过滤，排除被 open PR 提及的 **75** 条 |
| `contrib_lc4j.md` | langchain4j：669 无人认领 → **381** 条候选（比 spring-ai 的 22 条宽得多） |

## 9. 贡献预研

| 文件 | 内容 |
| --- | --- |
| `issue_2512_analysis.md` | 根因定位到 SSE autoconfiguration，但该路径已 `@Deprecated(forRemoval)` → 放弃 |
| `issue_6723_fix.md` | 补丁 + 回归测试 + PR 描述写好了，但发现 **open PR #6743 在做同一件事** → 放弃 |

> 这两份的价值不在「做成了」，而在**记录了什么情况下不该做**。
> spring-ai 上抽查 7 条候选，0 条可用——核心仓库的新人窗口极窄。

## 10. Agent 链路（2026-12）

| 文件 | 内容 |
| --- | --- |
| `agent_eval.md` | **三臂评测 v4**：标签四版无提升、可用结论 145/146、动作分布与停止原因 |
| `action_eval.md` | **动作级代理金标**：真重复基率 2.7%，`close_duplicate` precision 6.9% → 3.8% → 移除 |
| `agent_eval.json` | 机器可读的汇总（acc / F1 / 延迟分位 / 动作分布） |
| `agent_eval_items.jsonl` | 逐条三臂结果（动作、停止原因、工具调用数、耗时） |
| `agent_eval_v1.md` + `agent_eval_v1.json` + `agent_eval_items_v1.jsonl` | 第一版存档，保留用于口径对比 |

---

## 复现

```bash
python scripts/run_all.py          # 数据集 + 检索评测
python scripts/score.py --help     # 任意一份报告都能单独重跑
```
