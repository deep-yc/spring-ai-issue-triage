# 评测报告

- 金标条数：**100**
- 有预测：**100**
- **missing：0** ✅

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.8700** | [0.8000, 0.9300] |
| macro-F1 | **0.8411** | [0.6557, 0.9305] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `bug` | 46 | 0.972 | 0.761 | 0.854 |  |
| `documentation` | 31 | 0.938 | 0.968 | 0.952 |  |
| `enhancement` | 20 | 0.704 | 0.950 | 0.809 |  |
| `question` | 3 | 0.600 | 1.000 | 0.750 | support<10，F1 不可信 |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `bug` | `documentation` | `enhancement` | `question` |
| --- | --- | --- | --- | --- |
| `bug` | 35 | 2 | 7 | 2 |
| `documentation` | 0 | 30 | 1 | 0 |
| `enhancement` | 1 | 0 | 19 | 0 |
| `question` | 0 | 0 | 0 | 3 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比