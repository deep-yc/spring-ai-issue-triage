# Agent 三臂评测（off / cascade / always）

> 生成时间：2026-12-10T15:11:03.094126600Z　样本：146 条（`split_type_test_nonempty.jsonl`）

## 结果

| 臂 | accuracy | macro-F1 | p50 (ms) | p95 (ms) |
| --- | --- | --- | --- | --- |
| off（one-shot） | 0.9041 | 0.8806 | 535 | 1047 |
| cascade（默认） | 0.9041 | 0.8806 | 580 | 5409 |
| always（全量 Agent） | 0.8767 | 0.8537 | 5152 | 13001 |

- 升级比例（cascade）：18/146（12.3%）
- 决策可用（always 臂给出合法动作）：122/146
- `close_duplicate` 判决：29 条
- 标签被 Agent 改变：7 条
- 自判重复（`duplicate_of` 等于自身）：0 条（不为 0 说明评测集样本还在候选里，结果不可用）
- 平均工具调用（always）：4.35
- 动作分布：`{ask_reporter=7, assign_module=13, close_duplicate=29, none=1, triage_now=73, unknown=23}`
- 停止原因：`{decided=122, degraded=1, max_steps=22, none=1}`

## 口径与限制

1. **动作没有金标。** 历史 issue 有最终标签，但没有「当时该 assign 还是 ask_reporter」的 ground truth，所以这里只报标签指标、决策可用率与动作分布，**不报动作准确率**。
2. **臂间差异的解释要保守。** 146 条样本、单次运行，macro-F1 的 95% CI 约 ±5 点；小于 2 点的差异不应被解读为改进（与 `reports/` 其他评测同一条规矩）。
3. **三条臂共用同一次 one-shot**，差异只来自「要不要查证」，不含 one-shot 的模型波动。
4. 延迟是单条串行耗时，不含并发收益；`always` 臂的成本约为 one-shot 的 2-4 倍（按调用次数估）。
5. 本次运行有 1 条样本因上游 429 降级（评测并发 6，账号并发上限 5）；22 条（15%）在 4 步内没有得出结论，
   集中在候选之间高度相似、模型反复 `get_issue` 的样本上。

## 结论

- **标签指标没有提升。** cascade 与 one-shot 完全持平，always 更差（-2.7pt）且慢 10 倍 ——
  也就是说，「让模型自己去查证」在这条任务上并没有换来更准的分类。
- **能站住的是工程部分**：12.3% 的升级率把成本压在少数样本上；决策带证据；trace 可回放；失败退回 one-shot。
- **动作没有金标，所以「值不值得做」这个问题这次没回答。** 候选做法：用「该 issue 后续是否被
  关闭为 duplicate / 是否真有 PR 修它」当代理金标，评 `close_duplicate` 的 precision；或把定位改成
  「省人工的初筛」而不是「更准的分类器」。

## 逐条明细

见 `reports/agent_eval_items.jsonl`；下表只列前 20 条。

| # | gold | one-shot | cascade | always | action | tools | stop |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 4542 | bug | bug | bug | bug | unknown | 6 | max_steps |
| 4556 | bug | bug | bug | bug | triage_now | 5 | decided |
| 4559 | enhancement | enhancement | enhancement | enhancement | triage_now | 4 | decided |
| 4567 | bug | bug | bug | bug | triage_now | 4 | decided |
| 4586 | bug | bug | bug | bug | unknown | 6 | max_steps |
| 4596 | bug | bug | bug | bug | unknown | 5 | max_steps |
| 4612 | question | question | question | question | triage_now | 2 | decided |
| 4617 | bug | bug | bug | bug | close_duplicate | 3 | decided |
| 4618 | bug | bug | bug | bug | close_duplicate | 4 | decided |
| 4620 | question | question | question | question | unknown | 6 | max_steps |
| 4629 | bug | bug | bug | bug | close_duplicate | 4 | decided |
| 4631 | question | question | question | question | close_duplicate | 4 | decided |
| 4643 | bug | enhancement | enhancement | enhancement | assign_module | 5 | decided |
| 4650 | bug | bug | bug | bug | assign_module | 6 | decided |
| 4670 | bug | bug | bug | bug | triage_now | 5 | decided |
| 4684 | question | question | question | question | ask_reporter | 6 | decided |
| 4700 | bug | bug | bug | bug | triage_now | 2 | decided |
| 4705 | bug | bug | bug | bug | close_duplicate | 3 | decided |
| 4715 | bug | bug | bug | bug | assign_module | 4 | decided |
| 4740 | enhancement | enhancement | enhancement | enhancement | triage_now | 4 | decided |
