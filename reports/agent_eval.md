# Agent 三臂评测（off / cascade / always）

> 生成时间：2026-12-10T15:38:03.421176200Z　样本：146 条（`split_type_test_nonempty.jsonl`）

## 结果

| 臂 | accuracy | macro-F1 | p50 (ms) | p95 (ms) |
| --- | --- | --- | --- | --- |
| off（one-shot） | 0.9041 | 0.8780 | 507 | 848 |
| cascade（默认） | 0.9041 | 0.8780 | 544 | 6716 |
| always（全量 Agent） | 0.8904 | 0.8702 | 5624 | 11109 |

- 升级比例（cascade）：18/146（12.3%）
- 决策可用（always 臂给出合法动作）：145/146
- `close_duplicate` 判决：0 条
- 标签被 Agent 改变：6 条
- 自判重复（`duplicate_of` 等于自身）：0 条（不为 0 说明评测集样本还在候选里，结果不可用）
- 平均工具调用（always）：4.60
- 动作分布：`{ask_reporter=15, assign_module=1, triage_now=129, unknown=1}`
- 停止原因：`{decided=145, max_steps=1}`

## 口径与限制

1. **动作没有金标。** 历史 issue 有最终标签，但没有「当时该 assign 还是 ask_reporter」的 ground truth，所以这里只报标签指标、决策可用率与动作分布，**不报动作准确率**。
2. **臂间差异的解释要保守。** 146 条样本、单次运行，macro-F1 的 95% CI 约 ±5 点；小于 2 点的差异不应被解读为改进（与 `reports/` 其他评测同一条规矩）。
3. **三条臂共用同一次 one-shot**，差异只来自「要不要查证」，不含 one-shot 的模型波动。
4. 延迟是单条串行耗时，不含并发收益；`always` 臂的成本约为 one-shot 的 2-4 倍（按调用次数估）。

## 结论（v4）

四轮下来，结论已经稳定：

| 版本 | 改动 | 可用结论 | `close_duplicate` | `triage_now` 占比 |
| --- | --- | --- | --- | --- |
| v1 | 初版 | 124/146 | 29 | 59% |
| v2 | 提示词加严 + 目标必须看过 | 116/146 | 26 | 67% |
| v3 | 移除关单动作 | 119/146 | 0 | 91% |
| v4 | 收口失败后再补两次「只准交卷」 | **145/146（99.3%）** | 0 | 89% |

- **标签指标四版一致：没有提升。** cascade 与 one-shot 完全持平，always 低 0.8–3.4 点。这是定论，不必再调。
- **可用率是编排问题、不是模型问题。** v1–v3 的 15–20% 无结论全部来自「收口回合被判非法、无回合可自纠」；
  加两次「只准交卷」的补交回合就修好了（每条多 1–2 次调用）。
- **动作仍然没有区分度。** 145 条有结论的样本里 129 条是 `triage_now`，`assign_module` 只有 1 条。
  去掉「关单」之后，模型只剩最安全的一个答案。
- **定位**：这套 Agent 能稳定提供的是「候选 + 一条可粘贴的回复 + 可回放的 trace」，
  不是一个会做决策的分类器。要以「更准」写简历，四版数据都不支持。

## 逐条明细

见 `reports/agent_eval_items.jsonl`；下表只列前 20 条。

| # | gold | one-shot | cascade | always | action | tools | stop |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 4542 | bug | bug | bug | bug | triage_now | 6 | decided |
| 4556 | bug | bug | bug | bug | triage_now | 6 | decided |
| 4559 | enhancement | enhancement | enhancement | enhancement | ask_reporter | 5 | decided |
| 4567 | bug | bug | bug | bug | triage_now | 5 | decided |
| 4586 | bug | bug | bug | bug | triage_now | 4 | decided |
| 4596 | bug | bug | bug | bug | triage_now | 4 | decided |
| 4612 | question | question | question | question | triage_now | 2 | decided |
| 4617 | bug | bug | bug | bug | triage_now | 3 | decided |
| 4618 | bug | bug | bug | bug | triage_now | 4 | decided |
| 4620 | question | question | question | question | triage_now | 6 | decided |
| 4629 | bug | bug | bug | bug | triage_now | 4 | decided |
| 4631 | question | question | question | question | ask_reporter | 4 | decided |
| 4643 | bug | enhancement | enhancement | enhancement | triage_now | 4 | decided |
| 4650 | bug | bug | bug | bug | triage_now | 6 | decided |
| 4670 | bug | bug | bug | bug | triage_now | 5 | decided |
| 4684 | question | question | question | question | assign_module | 4 | decided |
| 4700 | bug | bug | bug | bug | triage_now | 4 | decided |
| 4705 | bug | bug | bug | bug | triage_now | 3 | decided |
| 4715 | bug | bug | bug | bug | triage_now | 6 | decided |
| 4740 | enhancement | enhancement | enhancement | enhancement | triage_now | 4 | decided |
