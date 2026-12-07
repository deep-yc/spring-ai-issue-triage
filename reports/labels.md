# Label 分布报告（v2：按轴拆分）

- issue 总数：**3027**
- 无 label：**708**（23.4%）
- 平均每条 label 数：**1.10**
- 同时带多个 type 的：**6**（0.20%） —— 低于 0.5%，任务定义没有歧义

## 可用样本量（决定任务能不能做）

| 组合 | 条数 | 说明 |
| --- | --- | --- |
| 有 type | **521** | T1 类型分类的可用样本 |
| 有功能模块 | **623** | T2 模块归属的可用样本 |
| 两者都有 | **229** | 能做联合预测 |
| 都没有 | **2112** | 只能做检索/去重 |

> `status: waiting-for-triage`：**1089** 条，其中带 type 的只有 **4** 条（0.4%）。说明「等待分诊」确实约等于「还没分诊」，这批不是脏数据，是真实待办。

## type（覆盖 521 条 / 17.2%）

| label | 条数 |
| --- | --- |
| `bug` | 243 |
| `enhancement` | 164 |
| `documentation` | 90 |
| `question` | 30 |

## resolution（覆盖 66 条 / 2.2%）

- 不同 label 数：**3**，只出现 1 次的：**0**

| label | 条数 |
| --- | --- |
| `duplicate` | 40 |
| `invalid` | 20 |
| `declined` | 7 |

## module（覆盖 623 条 / 20.6%）

- 不同 label 数：**63**，只出现 1 次的：**16**

| label | 条数 |
| --- | --- |
| `mcp` | 111 |
| `tool calling` | 97 |
| `vector store` | 94 |
| `configuration` | 38 |
| `chat memory` | 32 |
| `model client` | 29 |
| `observability` | 28 |
| `embedding` | 26 |
| `chat client` | 25 |
| `options` | 20 |
| `advisors` | 19 |
| `ETL` | 16 |
| `structured output` | 16 |
| `rag` | 14 |
| `streaming` | 14 |
| `testing` | 12 |
| `aot` | 11 |
| `redis` | 11 |
| `prompt management` | 11 |
| `kotlin` | 10 |

## provider（覆盖 328 条 / 10.8%）

- 不同 label 数：**16**，只出现 1 次的：**2**

| label | 条数 |
| --- | --- |
| `openai` | 90 |
| `bedrock` | 48 |
| `azure` | 38 |
| `ollama` | 34 |
| `anthropic` | 34 |
| `vertex` | 26 |
| `gcp` | 22 |
| `deepseek` | 20 |
| `google genai` | 14 |
| `gemini` | 10 |
| `mistral` | 10 |
| `openai compatibility` | 9 |
| `minimax` | 7 |
| `stabilityai` | 2 |
| `huggingface` | 1 |
| `openrouter` | 1 |

## state（覆盖 1193 条 / 39.4%）

| label | 条数 |
| --- | --- |
| `status: waiting-for-triage` | 1089 |
| `status: backported` | 41 |
| `status: to-discuss` | 34 |
| `status: waiting-for-feedback` | 33 |
| `status: feedback-provided` | 11 |

## meta（覆盖 336 条 / 11.1%）

- 不同 label 数：**16**，只出现 1 次的：**0**

| label | 条数 |
| --- | --- |
| `type: backport` | 129 |
| `design` | 67 |
| `dependency-upgrade` | 33 |
| `code cleanup` | 31 |
| `help wanted` | 28 |
| `follow up` | 18 |
| `for: backport-to-1.0.x` | 16 |
| `for: backport-to-1.1.x` | 16 |
| `improvement` | 14 |
| `epic` | 13 |
| `next priorities` | 8 |
| `good first issue` | 5 |
| `deprecation` | 5 |
| `integration testing` | 4 |
| `refactoring` | 3 |
| `task` | 3 |

## 定任务的三条判据

1. `type` 覆盖 < 50% → 主任务样本少，测试集必须对小类**过采样**（`question` 全留出）
2. `module` 的不同 label > 40 → 只保留 top-10，其余归 `other`，否则 macro-F1 无意义
3. `resolution` 覆盖 < 5% → 去重任务不要做二分类，改用「近重复簇生成 query + Recall@3」

> **注意**：provider 轴要单独看，不要并进 module。
> `mcp` / `tool calling` / `vector store` 是功能模块，`openai` / `bedrock` 是供应商。