# 评测报告

- 金标条数：**170**
- 有预测：**170**
- **missing：0** ✅

## 主指标

| 指标 | 值 | 95% CI（bootstrap） |
| --- | --- | --- |
| accuracy | **0.7882** | [0.7235, 0.8471] |
| macro-F1 | **0.7496** | [0.6492, 0.8306] |

## 分类别

| 类别 | support | precision | recall | F1 | 备注 |
| --- | --- | --- | --- | --- | --- |
| `bug` | 104 | 0.910 | 0.779 | 0.839 |  |
| `enhancement` | 44 | 0.632 | 0.818 | 0.713 |  |
| `documentation` | 15 | 1.000 | 0.733 | 0.846 |  |
| `question` | 7 | 0.462 | 0.857 | 0.600 | support<10，F1 不可信 |

## 混淆矩阵（行=金标，列=预测）

| 金标 \ 预测 | `bug` | `enhancement` | `documentation` | `question` |
| --- | --- | --- | --- | --- |
| `bug` | 81 | 17 | 0 | 6 |
| `enhancement` | 8 | 36 | 0 | 0 |
| `documentation` | 0 | 3 | 11 | 1 |
| `question` | 0 | 1 | 0 | 6 |

## 怎么读这份报告

- `support < 10` 的类别，不报单独 F1，只报 macro-F1 并注明 support
- 若 accuracy 高于 macro-F1 很多 → 模型偏向大类，别只报 accuracy
- CI 宽度反映样本量：170 条时 CI 大约 ±6 个点，写简历要带上
- missing 不为 0 → 指标不可比，先补齐再比