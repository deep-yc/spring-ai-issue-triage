# 可贡献 issue 候选清单

- 仓库：`spring-projects/spring-ai`
- 候选池：open **1035** → 无人认领 **977** → 无提交/PR 引用 **924**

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
| [1165](https://github.com/spring-projects/spring-ai/issues/1165) | 5.0 | 2024-08-05 | `help wanted,azure` | 🟡 Support for Azure Cognitive Services Speech SDK |
| [4405](https://github.com/spring-projects/spring-ai/issues/4405) | 5.0 | 2025-09-16 | `-` | MCP and AOP cannot be used simultaneously. |
| [6052](https://github.com/spring-projects/spring-ai/issues/6052) | 5.0 | 2026-05-16 | `-` | Data Minimization: deterministic redaction for ETL, RAG, and ChatClient (no ex |
| [6372](https://github.com/spring-projects/spring-ai/issues/6372) | 5.0 | 2026-06-10 | `-` | Unhandled event type: CONTENT_BLOCK_STOP |
| [6435](https://github.com/spring-projects/spring-ai/issues/6435) | 5.0 | 2026-06-16 | `-` | Provide a Tool Execution Callback API After `streamToolCallResponses` Removal |
| [6620](https://github.com/spring-projects/spring-ai/issues/6620) | 5.0 | 2026-07-15 | `-` | [openai] ChatClient.mutate() do not override the default values from applicati |
| [6633](https://github.com/spring-projects/spring-ai/issues/6633) | 5.0 | 2026-07-16 | `-` | Invalid tool JSON Schema: $defs nested under a parameter property, $ref points |
| [6683](https://github.com/spring-projects/spring-ai/issues/6683) | 5.0 | 2026-07-24 | `-` | [Feature Request] Governance Advisor for tool-call authorization, PII scanning |
| [6740](https://github.com/spring-projects/spring-ai/issues/6740) | 5.0 | 2026-08-05 | `-` | MCP server - Support OAuth scopes |
| [6915](https://github.com/spring-projects/spring-ai/issues/6915) | 5.0 | 2026-09-03 | `-` | Since 2.0.1, OpenAI per-request timeout silently drops to 60s for any Prompt c |
| [6950](https://github.com/spring-projects/spring-ai/issues/6950) | 5.0 | 2026-09-09 | `-` | MCP generateOutputSchema produces an unsatisfiable schema for optional/nullabl |
| [6996](https://github.com/spring-projects/spring-ai/issues/6996) | 5.0 | 2026-09-15 | `-` | Streaming + tool calling: per-round Usage is lost on 2.0.1 (OpenAI and Anthrop |
| [7018](https://github.com/spring-projects/spring-ai/issues/7018) | 5.0 | 2026-09-21 | `-` | Feature Request: Add Support for System One (JEV) for Routing, Orchestration,  |
| [7105](https://github.com/spring-projects/spring-ai/issues/7105) | 5.0 | 2026-10-06 | `-` | OpenAI: tool call with null id from an OpenAI-compatible gateway NPEs when bui |
| [7239](https://github.com/spring-projects/spring-ai/issues/7239) | 5.0 | 2026-10-28 | `-` | Expose MCP tool annotations from SyncMcpToolCallback and AsyncMcpToolCallback |
| [7277](https://github.com/spring-projects/spring-ai/issues/7277) | 5.0 | 2026-10-30 | `-` | Support persisting ToolCallingChatOptions and ChatResponse for cross-JVM tool- |
| [7321](https://github.com/spring-projects/spring-ai/issues/7321) | 5.0 | 2026-11-04 | `-` | Feature Request: Add lightweight LangGraph-style state graph orchestration (no |
| [7323](https://github.com/spring-projects/spring-ai/issues/7323) | 5.0 | 2026-11-04 | `-` | StructuredOutputValidationAdvisor: allow custom validators in addition to JSON |
| [7360](https://github.com/spring-projects/spring-ai/issues/7360) | 5.0 | 2026-11-10 | `-` | `ToolCallingAdvisor` executes tool calls from a response truncated by the toke |
| [7414](https://github.com/spring-projects/spring-ai/issues/7414) | 5.0 | 2026-11-17 | `-` | GoogleGenAI streaming: tool calls are lost when an empty text generation prece |
| [2441](https://github.com/spring-projects/spring-ai/issues/2441) | 4.0 | 2025-03-11 | `-` | Unable to use spring ai with LMStudio using spring-ai openai module |
| [2512](https://github.com/spring-projects/spring-ai/issues/2512) | 4.0 | 2025-03-18 | `mcp` | server.servlet.context-path not properly factoring into SSE MCP server path |
| [2758](https://github.com/spring-projects/spring-ai/issues/2758) | 4.0 | 2025-04-16 | `mcp` | SSE方式接入高德MCP报错 |
| [2818](https://github.com/spring-projects/spring-ai/issues/2818) | 4.0 | 2025-04-21 | `mcp` | 当需要调用MCP Server的多个tool时，MCP Client在调用第二个tool时出现反序列化错误（When multiple tools of t |
| [3566](https://github.com/spring-projects/spring-ai/issues/3566) | 4.0 | 2025-06-17 | `-` | Feature Request: Add a Property to Disable All AI Models at Once |

## 动手之前，逐条确认这四件事

1. **点进去看最新评论** —— 有没有人说「我在做」，工具看不到这个
2. **搜一下是否已有 PR** —— 这里用的是 commit/PR 引用信号，可能漏判
3. **读 CONTRIBUTING.md** —— 分支、commit 规范、DCO/CLA
4. **先在 issue 下留言** 说明你要做，避免撞车

> 🟢 = good first issue　🟡 = help wanted