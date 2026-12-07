# L3 Backlog 评估（不看金标）

- 语料总量：**3027**
- **待分诊 backlog：1089**（36.0%）
- 已分诊：1938

## 代理指标 1：backlog 内部近重复

- 近重复簇：**1069**
- 含 ≥2 条的簇：**20**
- 涉及 issue：**40** 条（占 backlog 3.7%）
- **可合并/关闭的重复条目估计：20 条**

最大的 5 组：[2, 2, 2, 2, 2]

### 最大的重复组（前 5 组）

**组 1（2 条）**
- #2011 `2024-12-26` io.grpc.StatusRuntimeException: INTERNAL: Encountered end-of-stream mid-frame
- #2594 `2025-03-29` io.grpc.StatusRuntimeException: INTERNAL: Encountered end-of-stream mid-frame

**组 2（2 条）**
- #2932 `2025-04-29` Multiple tools with the same name
- #3854 `2025-07-20` Multiple tools with the same name

**组 3（2 条）**
- #3534 `2025-06-13` ToolCalling fail on vLLM server 0.9.1
- #3611 `2025-06-19` ToolCalling fail on vLLM server 0.9.1

**组 4（2 条）**
- #3572 `2025-06-17` When calling the Ollama chat model, Ollama responds slowly, causing a read timeout error.
- #3573 `2025-06-17` When calling the Ollama chat model, Ollama responds slowly, causing a read timeout error

**组 5（2 条）**
- #3702 `2025-06-28` spring ai doc is wrong
- #3715 `2025-07-01` spring ai doc is wrong

## 代理指标 2：预测分布一致性

- 已预测：**1089** / 1089

| 类别 | backlog 预测占比 | 已分诊真实占比 | 差值 |
| --- | --- | --- | --- |
| `bug` | 54.7% | 46.8% | +7.9% |
| `documentation` | 3.1% | 16.6% | -13.5% |
| `enhancement` | 33.5% | 30.9% | +2.6% |
| `question` | 8.6% | 5.6% | +3.0% |

> 差值大说明存在**协变量漂移**：积压里的问题类型和已分诊的不一样。这本身是个发现，也解释了为什么模型在 backlog 上可能更差。

分诊清单已写入 `data/backlog_triage.csv`（1089 行）。
