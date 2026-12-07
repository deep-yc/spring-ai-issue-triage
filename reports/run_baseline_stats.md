# 基线运行统计

- 端点：`https://api.deepseek.com/v1`  模型：`deepseek-chat`
- few-shot 示例：**12** 条（类别分布 {'bug': 3, 'documentation': 3, 'enhancement': 3, 'question': 3}）
- 测试条数：**1089**  成功 **1089**  失败 **0**  解析失败 **0**
- token：输入 **2354215** / 输出 **7298**，平均 **2169** token/条

## 下一步

```bash
python scripts/score.py --gold data\backlog.jsonl --pred reports\pred_backlog.jsonl --out reports/score_type_baseline.md
```

> 把这份 score 报告和 majority 基线（acc 0.6118 / macro-F1 0.1898）放在一起看。
> **只有 macro-F1 明显超过 0.19 才算模型真的学到了东西。**