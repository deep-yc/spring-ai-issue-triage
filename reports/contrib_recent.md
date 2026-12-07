# 可贡献 issue 候选清单

- 仓库：`spring-projects/spring-ai`
- 候选池：open **1035** → 无人认领 **102** → 无提交/PR 引用 **74**
- 关键词：`streamable,tool call,toolcalling,tool callback,mcp`
- 创建时间 ≥ `2026-06-01`

## 评判标准

| 信号 | 权重 | 说明 |
| --- | --- | --- |
| `good first issue` | +5 | 维护者明示欢迎新手 |
| `help wanted` | +4 | 维护者想要外部帮助 |
| 类型标签 | +1~2 | bug / documentation 优先 |
| 新鲜度 | −2~+3 | 半年内 +3；超过两年 −2 |
| 有复现信息 | +1 | 正文含代码块 / 复现步骤 / 堆栈 |
| 有讨论 | +0~2 | 评论 ≥3 / ≥10 各 +1 |
| 已被认领 | 排除 | assignee 非空 |
| 已有提交/PR 引用 | 排除 | timeline 里有 referenced / connected / cross-referenced 事件 |

## 排名前 25

| # | 分数 | 创建 | 标签 | 标题 |
| --- | --- | --- | --- | --- |
| [6435](https://github.com/spring-projects/spring-ai/issues/6435) | 5.0 | 2026-06-16 | `-` | Provide a Tool Execution Callback API After `streamToolCallResponses` Removal |
| [6683](https://github.com/spring-projects/spring-ai/issues/6683) | 5.0 | 2026-07-24 | `-` | [Feature Request] Governance Advisor for tool-call authorization, PII scanning |
| [6740](https://github.com/spring-projects/spring-ai/issues/6740) | 5.0 | 2026-08-05 | `-` | MCP server - Support OAuth scopes |
| [6950](https://github.com/spring-projects/spring-ai/issues/6950) | 5.0 | 2026-09-09 | `-` | MCP generateOutputSchema produces an unsatisfiable schema for optional/nullabl |
| [6996](https://github.com/spring-projects/spring-ai/issues/6996) | 5.0 | 2026-09-15 | `-` | Streaming + tool calling: per-round Usage is lost on 2.0.1 (OpenAI and Anthrop |
| [7105](https://github.com/spring-projects/spring-ai/issues/7105) | 5.0 | 2026-10-06 | `-` | OpenAI: tool call with null id from an OpenAI-compatible gateway NPEs when bui |
| [7239](https://github.com/spring-projects/spring-ai/issues/7239) | 5.0 | 2026-10-28 | `-` | Expose MCP tool annotations from SyncMcpToolCallback and AsyncMcpToolCallback |
| [7277](https://github.com/spring-projects/spring-ai/issues/7277) | 5.0 | 2026-10-30 | `-` | Support persisting ToolCallingChatOptions and ChatResponse for cross-JVM tool- |
| [7321](https://github.com/spring-projects/spring-ai/issues/7321) | 5.0 | 2026-11-04 | `-` | Feature Request: Add lightweight LangGraph-style state graph orchestration (no |
| [7360](https://github.com/spring-projects/spring-ai/issues/7360) | 5.0 | 2026-11-10 | `-` | `ToolCallingAdvisor` executes tool calls from a response truncated by the toke |
| [7414](https://github.com/spring-projects/spring-ai/issues/7414) | 5.0 | 2026-11-17 | `-` | GoogleGenAI streaming: tool calls are lost when an empty text generation prece |
| [6274](https://github.com/spring-projects/spring-ai/issues/6274) | 4.0 | 2026-06-03 | `-` | NPE when using MCP streamable transport: ServerSentEvent.id(null) with Spring  |
| [6436](https://github.com/spring-projects/spring-ai/issues/6436) | 4.0 | 2026-06-16 | `-` | spring ai 2.0 Tool call arguments are null or empty for tool: list_databases.  |
| [6486](https://github.com/spring-projects/spring-ai/issues/6486) | 4.0 | 2026-06-22 | `-` | Feature request: provider-agnostic Model Capabilities registry (context window |
| [6505](https://github.com/spring-projects/spring-ai/issues/6505) | 4.0 | 2026-06-24 | `-` | MCP Client Streamable HTTP Transport Does Not Support URL Query Parameters |
| [6544](https://github.com/spring-projects/spring-ai/issues/6544) | 4.0 | 2026-07-02 | `-` | Add `name` attribute to `@McpToolParam` for custom MCP tool argument names |
| [6579](https://github.com/spring-projects/spring-ai/issues/6579) | 4.0 | 2026-07-08 | `-` | Title: GoogleGenAiChatModel: enabling thinkingBudget/includeThoughts causes to |
| [6617](https://github.com/spring-projects/spring-ai/issues/6617) | 4.0 | 2026-07-14 | `-` | [Feature request] Support non-String params for resources |
| [6723](https://github.com/spring-projects/spring-ai/issues/6723) | 4.0 | 2026-08-02 | `-` | MethodToolCallback: a missing primitive tool parameter throws a raw IllegalArg |
| [6730](https://github.com/spring-projects/spring-ai/issues/6730) | 4.0 | 2026-08-03 | `-` | "$schema" is removed from elicitation requests, despite being supported since  |
| [6749](https://github.com/spring-projects/spring-ai/issues/6749) | 4.0 | 2026-08-06 | `-` | [Bug - MCP server] `McpResource.annotations` is ignored/does nothing |
| [6762](https://github.com/spring-projects/spring-ai/issues/6762) | 4.0 | 2026-08-07 | `-` | Streaming tool calls fail with No value present in OpenAiChatModel$ChunkMerger |
| [6786](https://github.com/spring-projects/spring-ai/issues/6786) | 4.0 | 2026-08-12 | `-` | [Bug - MCP server] `@McpResource(title = ...)` is dropped by the resource prov |
| [6842](https://github.com/spring-projects/spring-ai/issues/6842) | 4.0 | 2026-08-24 | `-` | ToolCallingAdvisor loses advisor-injected messages after a subsequent tool cal |
| [6855](https://github.com/spring-projects/spring-ai/issues/6855) | 4.0 | 2026-08-25 | `-` | MCP server transports serialize `McpError` instead of JSON-RPC error responses |

## 动手之前，逐条确认这四件事

1. **点进去看最新评论** —— 有没有人说「我在做」，工具看不到这个
2. **搜一下是否已有 PR** —— 这里用的是 commit/PR 引用信号，可能漏判
3. **读 CONTRIBUTING.md** —— 分支、commit 规范、DCO/CLA
4. **先在 issue 下留言** 说明你要做，避免撞车

> 🟢 = good first issue　🟡 = help wanted