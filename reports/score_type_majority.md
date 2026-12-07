# 评测报告

- 金标条数：**170**
- 有预测：**170**
- **missing：0** ✅

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.6118** | [0.5353, 0.6882] |
| macro-F1 | **0.1898** | [0.1743, 0.2038] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `bug` | 104 | 0.612 | 1.000 | 0.759 |  |
| `enhancement` | 44 | 0.000 | 0.000 | 0.000 |  |
| `documentation` | 15 | 0.000 | 0.000 | 0.000 |  |
| `question` | 7 | 0.000 | 0.000 | 0.000 | support<10，F1 不可信 |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `bug` | `enhancement` | `documentation` | `question` |
| --- | --- | --- | --- | --- |
| `bug` | 104 | 0 | 0 | 0 |
| `enhancement` | 44 | 0 | 0 | 0 |
| `documentation` | 15 | 0 | 0 | 0 |
| `question` | 7 | 0 | 0 | 0 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比