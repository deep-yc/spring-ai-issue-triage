# 评测报告

- 金标条数：**146**
- 有预测：**146**
- **missing：0** ✅
- 多出来的预测（金标里没有）：24 条，已忽略

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.9041** | [0.8562, 0.9521] |
| macro-F1 | **0.8874** | [0.7854, 0.9517] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `bug` | 85 | 0.920 | 0.953 | 0.936 |  |
| `enhancement` | 41 | 0.850 | 0.829 | 0.840 |  |
| `documentation` | 13 | 1.000 | 0.846 | 0.917 |  |
| `question` | 7 | 0.857 | 0.857 | 0.857 | support<10，F1 不可信 |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `bug` | `enhancement` | `documentation` | `question` |
| --- | --- | --- | --- | --- |
| `bug` | 81 | 4 | 0 | 0 |
| `enhancement` | 7 | 34 | 0 | 0 |
| `documentation` | 0 | 1 | 11 | 1 |
| `question` | 0 | 1 | 0 | 6 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比