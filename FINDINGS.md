# 一页结论（FINDINGS）

> 两分钟版本：这个项目最该被记住的不是 0.887，而是**每个数字都有对照、有置信区间、有反例**。
> 84 份报告太长，这页只留 10 条结论；每条都给出证据文件与置信度。

## 数字一览

| # | 结论 | 数字 | 证据 | 置信度 |
| --- | --- | --- | --- | --- |
| 1 | 类型分类显著优于多数类基线 | macro-F1 **0.887**（基线 0.190） | [score_type_nonempty.md](reports/score_type_nonempty.md) | 高（146 条，CI ±5） |
| 2 | 模块归属可用但偏弱 | acc 0.692 / macro-F1 0.653（5 折 CV） | [cv_module_v2.md](reports/cv_module_v2.md) | 中（held-out 折 0.637） |
| 3 | 近重复检索是最硬的指标 | Recall@5 **0.941** / MRR 0.853（随机基线 127×） | [retrieval.md](reports/retrieval.md) | 高（118 条 query） |
| 4 | 换仓库不降反升 → 难度在标签一致性 | langchain4j 0-shot acc **0.910** > spring-ai 同口径 0.847 | [score_lc4j_0shot.md](reports/score_lc4j_0shot.md) | 中（单次运行） |
| 5 | 金标本身有噪声 | 双模型审计：一致率 0.95 / PABAK 0.90 / 噪声 **6.7%** | [adjudication_random.md](reports/adjudication_random.md) | 中（模型代人工） |
| 6 | 检索增强 few-shot 两轮都没赢 | 静态 0.9110 / 检索 0.8995 / 拼接 0.9132，CI 全跨 0 | [aug_prompt_v2.md](reports/aug_prompt_v2.md) | 高（配对检验） |
| 7 | 融合方式比换模型更值得先做 | R@1 0.797→0.873、MRR 0.861→0.916 | [rerank.md](reports/rerank.md) | 高（CI 不跨 0） |
| 8 | 级联 Agent 对标签无提升 | 四版一致：cascade 与 one-shot 持平，always 低 0.8–3.4 点 | [agent_eval.md](reports/agent_eval.md) | 高（四轮复现） |
| 9 | 自动判重复会误伤 | 真实基率 2.7%，模型判 20%，precision 6.9% → 3.8% → 移除 | [action_eval.md](reports/action_eval.md) | 中（代理金标有下界偏差） |
| 10 | 无结论是编排问题，不是模型问题 | 可用率 81.5% → **99.3%**（只补「只准交卷」回合） | [agent_eval.md](reports/agent_eval.md) | 高（同模型同数据） |

## 三条教训

1. **数字对不上时，先怀疑口径，再怀疑精度。** Java 与 Python 的 R@1 差出 0.75，最后发现是
   `createdAt` 漏了 `@JsonProperty("created_at")`，时间窗整个静默失效。
2. **静默失败比报错更贵。** 解析层三次「服务照常跑、分数悄悄归零」，其中一次把一次无效实验
   伪装成了「few-shot 无用」的科学结论。
3. **能杀掉自己功能的数据，比能证明自己功能的数据更难拿到。** `close_duplicate`
   从上线到移除只用两轮评测：代理金标 → 发现 precision 6.9% → 删掉动作 → 验证归零。

## 还没回答的问题

- 动作（`assign_module` / `ask_reporter` / `triage_now`）没有金标，只有「关不关」能用真实结局代理；
- 无人工标注（6.7% 噪声由双模型估算）、无线上流量、146 条单次运行；
- `triage_now` 占有结论样本的 89%，动作缺乏区分度 —— 这是产品形态问题，不是调参问题。

## 怎么读这个仓库

1. 本页 → 2. [README](README.md) 的「核心指标」与「诚实的局限」→ 3. [reports/README.md](reports/README.md) 按开发顺序的索引 →
4. [docs/adr/](docs/adr/) 六份决策记录（含一次被否决的 Agent 方案）。
