# 多模型裁定（select=random，60 条）

**问题**：这条 issue 的**金标本身**对不对？ `Y` 对 / `N` 错 / `?` 信息不足

审计员：`qwen`(qwen-plus)、`glm`(glm-4-plus)

## 各审计员的判定分布

| 审计员 | Y 金标对 | N 金标错 | ? 信息不足 |
| --- | --- | --- | --- |
| `qwen` | 56 | 4 | 0 |
| `glm` | 53 | 7 | 0 |

## 两两一致性

| 审计员对 | 一致率 | Cohen's kappa | PABAK |
| --- | --- | --- | --- |
| qwen vs glm | 0.950 | 0.702 | **0.900** |

> **卡帕悖论**：判定高度集中在一个类别时 kappa 会退化到 0。以 **PABAK = 2×一致率−1** 判读：≥0.8 强一致，0.6–0.8 中等，<0.4 不可用。

## 金标噪声估计

- 多数票判 `Y`（金标对）：**56**
- 多数票判 `N`（金标错）：**4**
- 无法判定 `?`：**0**
- **金标噪声率 ≈ 6.7%**（在可判定的 60 条里）

## 校正后的准确率（随机样本，无偏）

- 原始：模型匹配金标 **54/60** = 0.9000
- **下界**（只把「匹配且金标对」算对）：**53/60 = 0.8833**
- **上界**（再加「不匹配但金标错」）：**56/60 = 0.9333**

> 区间而不是点估计：因为「金标错」时无法确认模型的替代答案一定对。
> 报上界会被质疑，报下界偏保守 —— **报区间最诚实**。

## 需要你看的：7 条

### #4612 Missing 1.1.0-M3 Release on GitHub

- 金标 `question` ｜ 预测 `question` ｜ 模型匹配
  - `qwen` → **N**（建议 `enhancement`） The issue requests creation of a missing GitHub release, which is a missing capability (publishing a release artifact), not a question about how to do something.
  - `glm` → **N**（建议 `documentation`） The issue is about missing release documentation on GitHub, not a question about how to do something.
- **我的裁定：** 

### #5991 OpenHuskyAgent — Enterprise-Grade Agent Runtime Platform Built with Spring AI

- 金标 `documentation` ｜ 预测 `question` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `enhancement`） The issue requests adding a project to the Spring AI Showcase or documentation as a 'production-grade application example', which is a feature request for expanding existing documentation — not a problem with current documentation content.
  - `glm` → **N**（建议 `enhancement`） The issue is requesting to add the project to the Spring AI Showcase or documentation as an example, which is an enhancement request rather than a documentation issue.
- **我的裁定：** 

### #5455 toolContext: cleanup TOOL_CALL_HISTORY from McpMeta context

- 金标 `bug` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue reports an unintended, expensive inclusion of TOOL_CALL_HISTORY in McpMeta that wasn't requested by the user and harms performance — a concrete, observable wrong behavior.
  - `glm` → **N**（建议 `enhancement`） This issue is requesting a capability change (removing TOOL_CALL_HISTORY from McpMeta) rather than reporting a bug in existing behavior.
- **我的裁定：** 

### #4643 Can @ConditionalOnMissingBean be added in McpServerStreamableHttpWebMvcAutoConfiguration ？

- 金标 `bug` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue reports a missing @ConditionalOnMissingBean annotation causing bean definition conflicts, which is a concrete, observable wrong behavior in auto-configuration that prevents clean customization.
  - `glm` → **N**（建议 `enhancement`） The issue is requesting a new capability (adding @ConditionalOnMissingBean annotation) rather than reporting a defect in existing behavior.
- **我的裁定：** 

### #6003 Replace usage of `GEMINI_2_0_FLASH` by `GEMINI_2_5_FLASH`

- 金标 `enhancement` ｜ 预测 `enhancement` ｜ 模型匹配
  - `qwen` → **Y** The issue requests replacing one model constant with another to align with upcoming deprecation, which is a proactive improvement—not a bug fix, documentation update, or question—so 'enhancement' is correct.
  - `glm` → **N**（建议 `bug`） This is a bug report about an outdated model name that needs to be updated to prevent future issues.
- **我的裁定：** 

### #5021 Remove default temperature option from the models

- 金标 `documentation` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `enhancement`） The issue requests removing a hardcoded default temperature (a behavioral change in the code), not just updating documentation; the doc update is secondary to the core code change.
  - `glm` → **N**（建议 `enhancement`） This issue requests removing a default temperature option and updating documentation, which is an enhancement to the system's behavior.
- **我的裁定：** 

### #5108 Confusing WARN log while AWS region resolving

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `bug`） The issue reports a misleading WARN log caused by incorrect region resolution logic that contradicts documented behavior and produces confusing output despite correct configuration via spring.ai.bedrock.aws.region.
  - `glm` → **N**（建议 `bug`） The issue describes a concrete, observable wrong behavior where a WARN log appears despite proper configuration via spring.ai.bedrock.aws.region property.
- **我的裁定：** 
