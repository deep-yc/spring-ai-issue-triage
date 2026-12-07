# 评测报告

- 金标条数：**499**
- 有预测：**499**
- **missing：0** ✅

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.7054** | [0.6633, 0.7455] |
| macro-F1 | **0.6709** | [0.6213, 0.7110] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `other` | 135 | 0.918 | 0.415 | 0.571 |  |
| `mcp` | 81 | 0.961 | 0.914 | 0.937 |  |
| `tool calling` | 76 | 0.824 | 0.737 | 0.778 |  |
| `vector store` | 74 | 0.714 | 0.878 | 0.788 |  |
| `chat memory` | 23 | 0.697 | 1.000 | 0.821 |  |
| `model client` | 22 | 0.263 | 0.682 | 0.380 |  |
| `configuration` | 22 | 0.615 | 0.727 | 0.667 |  |
| `embedding` | 21 | 0.789 | 0.714 | 0.750 |  |
| `observability` | 18 | 0.708 | 0.944 | 0.810 |  |
| `chat client` | 16 | 0.273 | 0.375 | 0.316 |  |
| `options` | 11 | 0.429 | 0.818 | 0.562 |  |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `other` | `mcp` | `tool calling` | `vector store` | `chat memory` | `model client` | `configuration` | `embedding` | `observability` | `chat client` | `options` |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `other` | 56 | 1 | 2 | 21 | 9 | 21 | 4 | 1 | 1 | 13 | 6 |
| `mcp` | 0 | 74 | 7 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| `tool calling` | 1 | 1 | 56 | 0 | 1 | 10 | 1 | 0 | 2 | 3 | 1 |
| `vector store` | 2 | 0 | 0 | 65 | 0 | 0 | 3 | 2 | 2 | 0 | 0 |
| `chat memory` | 0 | 0 | 0 | 0 | 23 | 0 | 0 | 0 | 0 | 0 | 0 |
| `model client` | 1 | 0 | 2 | 0 | 0 | 15 | 0 | 1 | 2 | 0 | 1 |
| `configuration` | 1 | 1 | 0 | 0 | 0 | 2 | 16 | 0 | 0 | 0 | 2 |
| `embedding` | 0 | 0 | 0 | 5 | 0 | 0 | 0 | 15 | 0 | 0 | 1 |
| `observability` | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 17 | 0 | 1 |
| `chat client` | 0 | 0 | 1 | 0 | 0 | 7 | 2 | 0 | 0 | 6 | 0 |
| `options` | 0 | 0 | 0 | 0 | 0 | 2 | 0 | 0 | 0 | 0 | 9 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比