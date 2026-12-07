# 评测集标注协议（W1-3）

## 先读这段：这份标注**不是**在造 ground truth

很多人的第一反应是「我不看 gold 怎么标答案」——这里有个误会，说清楚：

- **ground truth = issue 的真实结局**：维护者最终打的 label、close 的 `state_reason`、
  关联的 PR。这些**不是你标的，是已经发生的事实**。
- **你的人工标注测的是另一件事**：label 噪声。
  也就是「一个认真读了一遍的人，能不能得出和维护者一样的结论」。

所以不存在「我猜维护者会标什么」的循环——你和维护者是**两个独立观察者**，
比较你们的一致率，量的是这套 label 本身有多可靠。

## 三个指标必须分开报

| 指标 | 算的是 | 含义 | 怎么用 |
| --- | --- | --- | --- |
| `model vs gold` | 模型准确率 | 主指标 | 放简历 |
| `human vs gold` | 你的独立判断与维护者的一致率 | **label 噪声估计 / 人类上限** | 报告里必须写 |
| `model vs human` | 模型与你的判断的一致率 | 模型是否在拟合人 | 分析用 |

**如果 `model vs gold` 高于 `human vs gold`，不要庆祝。**
那说明模型学到的是「维护者的打标习惯」，而不是「更好的分诊判断」。
把这个现象写进报告，比多两个点的准确率值钱得多——这是面试官会追着问的地方。

## 流程

1. 从**测试窗口**（创建时间 ≥ 2026-07-01）随机抽 50 条
2. 只把 `number / title / html_url / created_at` 写进 `eval_set_v1.csv`，`L2_*` 列留空
3. 在浏览器里读 issue 正文，**不要滚到评论区、不要看 label 区**
4. 独立填写 `L1_*` 列（你的判断）
5. 全部标完，用 `issue_number` 回连 `issues.jsonl`，把结局填进 `L2_*` 列
6. 统计三个指标 + 分歧条目归档

## 列定义

| 列 | 层 | 说明 |
| --- | --- | --- |
| `L1_type` | 你的判断 | `bug` / `enhancement` / `question` / `documentation` / `invalid`，只选一个 |
| `L1_module` | 你的判断 | 模块名，选一个；拿不准写 `unknown` |
| `L1_is_dup` | 你的判断 | 是否与历史 issue 重复 |
| `L1_dup_of` | 你的判断 | 若是重复，填最相似的历史 issue 号 |
| `L1_disposition` | 你的判断 | `need-repro` / `already-fixed` / `should-ask-stackoverflow` / `wontfix` / `accept` |
| `L1_reply_draft` | 你的判断 | 你作为维护者会怎么回，2–3 句 |
| `L2_type` | 维护者真值 | 从 `issues.jsonl` 的 `labels` 取 |
| `L2_module` | 维护者真值 | 同上 |
| `L2_state_reason` | 维护者真值 | `completed` / `not_planned` / `duplicate` |
| `L2_linked_pr` | 维护者真值 | 来自 `timeline.jsonl`，是否有关联 PR |
| `delta` | 计算 | `agree` / `disagree` / `unclear` |
| `notes` | 随手记 | 拿不准的地方 → 这就是 badcase 素材 |

## 质检

- 每 10 条重标 1 条，检查自一致性
- 有第二个人：对 20 条独立标注算 Cohen's kappa，报数
- 没有第二个人：写明「单人标注 + 30 条重测一致性 xx%」，**不要装作有双人**

## 什么时候停下来改定义

- `L1_type` 有 >10% 的条目你标的时候犹豫 → 类型定义有问题，回去改，别硬标
- `L1_module` 有 >30% 标 `unknown` → 模块任务对你不成立，砍掉该子任务
- `human vs gold` 的分歧率 >30% → 这说明这套 label 噪声很大，
  **这是重大发现，不是失误**。写进报告：任务上限就在那儿，模型再高也是拟合。
- `model vs gold` > `human vs gold` → 同上，要在报告里解释，不是庆祝

## 一条硬规矩

**评测集只增不改。** 标完之后如果要调定义，新开一版 `eval_set_v2.csv`，旧的留着。
否则你无法解释「准确率为什么从 0.62 涨到 0.88」——
面试官会怀疑你改了尺子，而不是改了模型。
