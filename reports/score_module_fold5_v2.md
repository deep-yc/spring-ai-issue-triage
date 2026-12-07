# 评测报告

- 金标条数：**124**
- 有预测：**124**
- **missing：0** ✅

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.6371** | [0.5565, 0.7177] |
| macro-F1 | **0.6144** | [0.4876, 0.6969] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `other` | 34 | 0.812 | 0.382 | 0.520 |  |
| `mcp` | 20 | 0.895 | 0.850 | 0.872 |  |
| `vector store` | 19 | 0.682 | 0.789 | 0.732 |  |
| `tool calling` | 18 | 0.857 | 0.667 | 0.750 |  |
| `model client` | 6 | 0.222 | 0.667 | 0.333 | support<10，F1 不可信 |
| `chat memory` | 6 | 0.556 | 0.833 | 0.667 | support<10，F1 不可信 |
| `embedding` | 5 | 0.667 | 0.400 | 0.500 | support<10，F1 不可信 |
| `configuration` | 5 | 0.333 | 0.400 | 0.364 | support<10，F1 不可信 |
| `chat client` | 4 | 0.286 | 0.500 | 0.364 | support<10，F1 不可信 |
| `observability` | 4 | 0.667 | 1.000 | 0.800 | support<10，F1 不可信 |
| `options` | 3 | 0.750 | 1.000 | 0.857 | support<10，F1 不可信 |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `other` | `mcp` | `vector store` | `tool calling` | `model client` | `chat memory` | `embedding` | `configuration` | `chat client` | `observability` | `options` |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `other` | 13 | 0 | 6 | 0 | 10 | 2 | 0 | 0 | 3 | 0 | 0 |
| `mcp` | 0 | 17 | 0 | 1 | 0 | 0 | 0 | 2 | 0 | 0 | 0 |
| `vector store` | 0 | 0 | 15 | 0 | 0 | 2 | 1 | 0 | 0 | 1 | 0 |
| `tool calling` | 0 | 2 | 0 | 12 | 2 | 0 | 0 | 0 | 1 | 0 | 1 |
| `model client` | 1 | 0 | 0 | 0 | 4 | 0 | 0 | 1 | 0 | 0 | 0 |
| `chat memory` | 0 | 0 | 0 | 0 | 0 | 5 | 0 | 0 | 1 | 0 | 0 |
| `embedding` | 1 | 0 | 0 | 0 | 0 | 0 | 2 | 1 | 0 | 1 | 0 |
| `configuration` | 0 | 0 | 1 | 1 | 1 | 0 | 0 | 2 | 0 | 0 | 0 |
| `chat client` | 1 | 0 | 0 | 0 | 1 | 0 | 0 | 0 | 2 | 0 | 0 |
| `observability` | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 4 | 0 |
| `options` | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 3 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比