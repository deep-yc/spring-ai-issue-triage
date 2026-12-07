# 评测报告

- 金标条数：**100**
- 有预测：**100**
- **missing：0** ✅

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.9200** | [0.8600, 0.9700] |
| macro-F1 | **0.9041** | [0.6942, 0.9711] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `bug` | 46 | 0.975 | 0.848 | 0.907 |  |
| `documentation` | 31 | 0.939 | 1.000 | 0.969 |  |
| `enhancement` | 20 | 0.826 | 0.950 | 0.884 |  |
| `question` | 3 | 0.750 | 1.000 | 0.857 | support<10，F1 不可信 |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `bug` | `documentation` | `enhancement` | `question` |
| --- | --- | --- | --- | --- |
| `bug` | 39 | 2 | 4 | 1 |
| `documentation` | 0 | 31 | 0 | 0 |
| `enhancement` | 1 | 0 | 19 | 0 |
| `question` | 0 | 0 | 0 | 3 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比