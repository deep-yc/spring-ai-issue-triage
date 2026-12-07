# Label 分布报告

- issue 总数：**34**
- 无 label：**25**（73.5%）
- 平均每条 label 数：**0.47**
- 同时带多个「类型」label 的 issue：**0**（0.0%）—— 这类样本是天然歧义，评测时要么排除要么单列

## type（覆盖 6 条 / 17.6%）

| label | 条数 |
| --- | --- |
| `enhancement` | 4 |
| `bug` | 1 |
| `documentation` | 1 |

## module（覆盖 8 条 / 23.5%）

- 不同 label 数：**6**，只出现 1 次的：**4**（长尾，建议只保留 top-20）

| label | 条数 |
| --- | --- |
| `vector store` | 4 |
| `evaluation` | 2 |
| `embedding` | 1 |
| `rag` | 1 |
| `testing` | 1 |
| `ETL` | 1 |

## 结论怎么下

- `type` 覆盖率高且分布不过度倾斜 → 可以直接做四分类
- `module` 长尾严重 → 只保留 top-N，其余归 `other`，否则 macro-F1 没有意义
- `multi_type > 10%` → 说明任务定义有歧义，先改定义再标注，别急着写模型
- `state` 里若有 `waiting-for-triage` → 这就是你的任务目标本身
