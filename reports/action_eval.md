# 动作级代理评测：`close_duplicate` 的 precision / recall

> 生成时间：2026-12-10　数据：146 条测试 issue 的真实结局（GitHub API 拉取，`data/action_gold.jsonl`、`data/action_gold_comments.jsonl`）
> 决策来源：`reports/agent_eval_items.jsonl`（v1，always 臂）

## 为什么做这个

标签指标（macro-F1）在 v1 三臂评测里**没有提升**：cascade 与 one-shot 持平，always 反而低 2.7 点。
但宏观指标回答不了维护者真正关心的问题：**「判成重复」这个动作能不能信？**

历史 issue 有最终标签，却没有「当时该 assign 还是 ask_reporter」的记录。
唯一有真实结局的动作是 `close_duplicate` —— GitHub 会把关闭原因记成 `state_reason=duplicate`，
评论里通常也会写「duplicate of #xxx」。这就是代理金标。

## 结果

| 指标 | 值 |
| --- | --- |
| 真实重复（`state_reason=duplicate`） | **4 / 146（2.7%）** |
| Agent 判 `close_duplicate` | **29 / 146（19.9%）** |
| 其中评论里也提到重复的 | 2 |
| **precision** | **2 / 29 = 6.9%** |
| **recall** | **2 / 4 = 50%** |
| 指向的目标号与评论里提到的目标一致 | 1 / 2 |

漏掉的两条：`#5780` 被判成 `triage_now`、`#5916` 被判成 `assign_module`。

## v2：加严提示词 + 强制「目标必须真的看过」，结果更差

v2 改了两处：提示词明确「重复是例外，只有候选自己的正文描述了同一个失败行为才算」；
代码里加了硬校验——`duplicate_of` 必须是本轮工具输出或初始候选里出现过的编号，
否则判决被拒、要求重来。

| 指标 | v1 | v2 |
| --- | --- | --- |
| 判 `close_duplicate` | 29 | 26 |
| 其中真有重复迹象 | 2 | 1 |
| **precision** | **6.9%** | **3.8%** |
| **recall** | **50%** | **25%** |
| 步数内没得出结论 | 22（15.1%） | 30（20.5%） |

v2 里 4 条真重复只有 `#6130` 被指出（而且目标号仍然错：指 6973，实际 6171），
`#5162` 直接掉进 `max_steps`，另外两条被判成 `triage_now`。

**为什么加约束反而更差**：校验在终止回合才执行，被拒之后已经没有回合可用于自纠，
于是一次「不合法的重复判决」直接吃掉整个样本 —— 这正是 max_steps 从 22 涨到 30 的原因。
换句话说，提示词并没有让模型更会判重复，只是让它更容易被判非法。

## v3：把这个动作删掉之后

按上面的结论，v3 把 `close_duplicate` 从工具 schema 里移除（文本兜底路径里出现也会被明确拒绝），
Agent 只剩 `assign_module / ask_reporter / triage_now` 三种动作。

| 指标 | v1 | v2 | v3 | v4 |
| --- | --- | --- | --- | --- |
| 判 `close_duplicate` | 29 | 26 | **0** | 0 |
| precision | 6.9% | 3.8% | — | — |
| 有结论的样本 | 124 | 116 | 119 | **145** |
| 其中 `triage_now` 占比 | 59% | 67% | 91% | 89% |

误关风险归零，但代价是**动作空间塌了**：119 条有结论的样本里 108 条都是 `triage_now`。
也就是说，去掉「关单」之后，模型给的动作几乎没有区分度 —— 它会选最安全的那个。

这不算失败，但说明了一件事：**这个任务上，模型能给维护者的信息不是「动作」，而是「候选 + 回复草稿」**。
下一版要么把动作合并成两个（`需要作者补充` / `可以处理`），要么干脆去掉动作、只输出回复草稿与引用。

## 结论

**这个动作现在不能上线，也不该继续靠调提示词来救。**

- 真重复的基率只有 2.7%，模型却稳定地把 18–20% 的 issue 判成重复；
- 它判的依据是「找到了相似的」，不是「同一个缺陷」——这两件事在提示词里只差一句话，
  在结果上差 25+ 条误关；
- 误关一个真 bug 的代价，远高于把一个 issue 路由错模块。

**下一版的动作集里应该去掉 `close_duplicate`**：Agent 只负责「把相似 issue 摆到维护者面前
+ 路由 / 要复现信息」，关不关由人决定。这样 precision 问题从「模型判断」变成「人判断」，
而「把候选找出来」这件事本来就有 0.941 的 Recall@5 兜底（见 README 的检索指标）。

## 口径与限制

1. `state_reason=duplicate` 在 spring-ai 里用得少（只有 4 条）：很多重复是被维护者
   用 `completed` / `not_planned` 关掉、只在评论里写「dup of #x」。所以 4 条是**下界**。
2. 评论信号用正则匹配 `duplicate` / `dupes`，会漏「dup of」、中文说法和只在 PR 里提到的重复；
   也会误收「这是不是重复？」这种提问。两个信号都不完美，但**两个信号都只找出 2 条**，
   与 29 条的量级差距不是噪声能解释的。
3. 只评了 `close_duplicate` 一个动作。`assign_module` / `ask_reporter` / `triage_now`
   仍然没有金标 —— 它们需要「后续谁修了它」这类信息，成本高得多。
4. 本文件是**评测报告**，不是改进后的结果：v2 在 `reports/agent_eval.md`，改了什么见 README 与 ADR-0006。

## 复现

```bash
python scripts/build_heldout.py        # 剔除测试样本，生成 held-out 语料
python scripts/fetch_action_gold.py    # 拉 state_reason 与评论（需要 GITHUB_TOKEN）
# 跑三臂评测得到 reports/agent_eval_items.jsonl（见 README「复现这份评测」）
python scripts/score_actions.py        # join 两份 jsonl，输出上面的表
python scripts/score_actions.py --items reports/agent_eval_items_v1.jsonl   # 复现 v1 的 6.9%
```

三个脚本都不依赖第三方库（只用标准库 `urllib`），产物在 `data/` 下且已被 `.gitignore` 忽略。
