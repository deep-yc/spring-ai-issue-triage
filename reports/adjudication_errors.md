# 多模型裁定（select=errors，14 条）

**问题**：这条 issue 的**金标本身**对不对？ `Y` 对 / `N` 错 / `?` 信息不足

审计员：`qwen`(qwen-plus)、`glm`(glm-4-plus)

## 各审计员的判定分布

| 审计员 | Y 金标对 | N 金标错 | ? 信息不足 |
| --- | --- | --- | --- |
| `qwen` | 8 | 6 | 0 |
| `glm` | 3 | 11 | 0 |

## 两两一致性

| 审计员对 | 一致率 | Cohen's kappa | PABAK |
| --- | --- | --- | --- |
| qwen vs glm | 0.643 | 0.340 | **0.286** |

> **卡帕悖论**：判定高度集中在一个类别时 kappa 会退化到 0。以 **PABAK = 2×一致率−1** 判读：≥0.8 强一致，0.6–0.8 中等，<0.4 不可用。

## 金标噪声估计

- 多数票判 `Y`（金标对）：**8**
- 多数票判 `N`（金标错）：**6**
- 无法判定 `?`：**0**
- **金标噪声率 ≈ 42.9%**（在可判定的 14 条里）

## 需要你看的：11 条

### #4643 Can @ConditionalOnMissingBean be added in McpServerStreamableHttpWebMvcAutoConfiguration ？

- 金标 `bug` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue reports a missing @ConditionalOnMissingBean annotation causing bean definition conflicts and preventing clean customization, which is a concrete, observable wrong behavior in auto-configuration logic.
  - `glm` → **N**（建议 `enhancement`） The issue is requesting the addition of @ConditionalOnMissingBean annotation to allow customization, which is an enhancement request rather than reporting a bug in existing functionality.
- **我的裁定：** 

### #5021 Remove default temperature option from the models

- 金标 `documentation` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `enhancement`） The issue requests removing a hardcoded default temperature (a behavioral change in the code), not just updating documentation; the doc update is secondary to the core code change.
  - `glm` → **N**（建议 `enhancement`） This issue requests a change to remove a default temperature option, which is an enhancement to the system's behavior, not just documentation.
- **我的裁定：** 

### #5108 Confusing WARN log while AWS region resolving

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue reports misleading WARN logs despite correct behavior (region is properly used from spring.ai.bedrock.aws.region), and requests avoiding the confusing log — i.e., improving logging clarity or region resolution logic, which is an enhancement, not a functional bug.
  - `glm` → **N**（建议 `bug`） The issue describes a concrete, observable wrong behavior where a warning log appears despite proper configuration via spring.ai.bedrock.aws.region property.
- **我的裁定：** 

### #5455 toolContext: cleanup TOOL_CALL_HISTORY from McpMeta context

- 金标 `bug` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue reports an unintended, expensive inclusion of TOOL_CALL_HISTORY in McpMeta—causing performance concerns without clear benefit—which constitutes a concrete, observable wrong behavior.
  - `glm` → **N**（建议 `enhancement`） This issue is requesting a capability change (removing TOOL_CALL_HISTORY from McpMeta) rather than reporting a concrete wrong behavior.
- **我的裁定：** 

### #5530 Zhipu Model returns "network_error"/"sensitive" finish_reason which is not supported by ChatCompletionFinishReason in Spring AI 1.1.2

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue requests graceful handling of unsupported finish_reason values (e.g., mapping to 'UNKNOWN') rather than throwing an exception — this is a new capability not currently implemented, fitting the 'enhancement' definition.
  - `glm` → **N**（建议 `bug`） This is a bug because it describes an existing error (exception thrown) when the Zhipu API returns unsupported finish_reason values.
- **我的裁定：** 

### #5727 Support for Google ADK for Java 1.0.0

- 金标 `question` ｜ 预测 `enhancement` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `enhancement`） The issue requests new support for Google ADK for Java 1.0.0 in Spring AI, which is a feature addition—not a question about usage or existing functionality.
  - `glm` → **N**（建议 `enhancement`） The issue is requesting support for a new technology (Google ADK for Java), which is an enhancement request rather than a question.
- **我的裁定：** 

### #5991 OpenHuskyAgent — Enterprise-Grade Agent Runtime Platform Built with Spring AI

- 金标 `documentation` ｜ 预测 `question` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `enhancement`） The issue requests adding a project to the Spring AI Showcase or documentation as a 'production-grade application example', which is a feature addition—not a doc fix—so it's an enhancement, not documentation.
  - `glm` → **N**（建议 `enhancement`） The issue is requesting to add the project to the Spring AI Showcase or documentation as an example, which is an enhancement request rather than a documentation issue.
- **我的裁定：** 

### #6043 Ollama doesnt work in a graalvm native image

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **Y** The issue describes a missing capability—Ollama not working in GraalVM native images—and proposes a workaround involving manual registration of reflection hints, indicating a need for built-in support or automation, which is an enhancement.
  - `glm` → **N**（建议 `bug`） The issue describes a concrete problem with Ollama not working in a GraalVM native image, which is a specific functional defect rather than a request for new functionality.
- **我的裁定：** 

### #6148 Deprecate Pixtral models

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `bug`） The issue reports a test failure due to a deprecated model being missing in the 1.0.x branch, causing an observable regression (test expectation failing), which is a concrete bug—not a request for new functionality.
  - `glm` → **N**（建议 `bug`） This is a bug because it reports a concrete, observable wrong behavior where deprecated models are still being referenced in tests.
- **我的裁定：** 

### #6334 Restore compatibility with Spring Framework < 7.0.4

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `bug`） This issue reports a compatibility regression (broken functionality with older Spring versions) and proposes a concrete fix, indicating an existing wrong behavior rather than requesting new capability.
  - `glm` → **N**（建议 `bug`） This issue reports a compatibility problem with existing versions of Spring Framework, which is a regression in behavior.
- **我的裁定：** 

### #6427 GraalVM for mcp annotations doesn't work in Spring AI 2.0.0

- 金标 `enhancement` ｜ 预测 `bug` ｜ 模型**不匹配**
  - `qwen` → **N**（建议 `bug`） The issue reports a concrete runtime failure (stack trace on startup) with GraalVM native image support for MCP annotations in Spring AI 2.0.0, indicating a defect rather than a request for new functionality.
  - `glm` → **N**（建议 `bug`） The issue describes a concrete error (stack trace) when using GraalVM for MCP annotations in Spring AI 2.0.0, which indicates a bug rather than a feature request.
- **我的裁定：** 
