# Label 分布报告（v2：按轴拆分）

- issue 总数：**2846**
- 无 label：**581**（20.4%）
- 平均每条 label 数：**1.56**
- 同时带多个 type 的：**12**（0.42%） —— 低于 0.5%，任务定义没有歧义

## 可用样本量（决定任务能不能做）

| 组合 | 条数 | 说明 |
| --- | --- | --- |
| 有 type | **2124** | T1 类型分类的可用样本 |
| 有功能模块 | **1228** | T2 模块归属的可用样本 |
| 两者都有 | **1095** | 能做联合预测 |
| 都没有 | **589** | 只能做检索/去重 |

## type（覆盖 2124 条 / 74.6%）

| label | 条数 |
| --- | --- |
| `enhancement` | 1155 |
| `bug` | 966 |
| `Documentation` | 15 |

## resolution（覆盖 2 条 / 0.1%）

- 不同 label 数：**1**，只出现 1 次的：**0**

| label | 条数 |
| --- | --- |
| `duplicate` | 2 |

## module（覆盖 1228 条 / 43.1%）

- 不同 label 数：**40**，只出现 1 次的：**3**

| label | 条数 |
| --- | --- |
| `P2` | 306 |
| `P3` | 225 |
| `RAG` | 218 |
| `Tools` | 187 |
| `Agentic` | 117 |
| `MCP` | 105 |
| `AI Services` | 98 |
| `Streaming` | 81 |
| `Structured Outputs` | 80 |
| `P1` | 53 |
| `Observability` | 53 |
| `Spring Boot` | 53 |
| `HTTP` | 43 |
| `Multimodality` | 41 |
| `Memory` | 38 |
| `AWS Bedrock` | 36 |
| `Error Handling` | 28 |
| `DX` | 24 |
| `Customization` | 24 |
| `API` | 22 |

## provider（覆盖 211 条 / 7.4%）

- 不同 label 数：**4**，只出现 1 次的：**0**

| label | 条数 |
| --- | --- |
| `Gemini` | 100 |
| `Azure` | 98 |
| `Vertex` | 9 |
| `Mistral` | 6 |

## meta（覆盖 75 条 / 2.6%）

- 不同 label 数：**1**，只出现 1 次的：**0**

| label | 条数 |
| --- | --- |
| `good first issue` | 75 |

## 定任务的三条判据

1. `type` 覆盖 < 50% → 主任务样本少，测试集必须对小类**过采样**（`question` 全留出）
2. `module` 的不同 label > 40 → 只保留 top-10，其余归 `other`，否则 macro-F1 无意义
3. `resolution` 覆盖 < 5% → 去重任务不要做二分类，改用「近重复簇生成 query + Recall@3」

> **注意**：provider 轴要单独看，不要并进 module。
> `mcp` / `tool calling` / `vector store` 是功能模块，`openai` / `bedrock` 是供应商。