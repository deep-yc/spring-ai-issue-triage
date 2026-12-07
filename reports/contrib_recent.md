# 可贡献 issue 候选清单

- 仓库：`spring-projects/spring-ai`
- 候选池：open **1035** → 无人认领 **102** → 无提交/PR 引用 **24**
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
| 被 open PR 提及 | 排除 | 扫所有 open PR 正文里的编号（timeline 抓不到的情况）|

## 排名前 20

| # | 分数 | 创建 | 标签 | 标题 |
| --- | --- | --- | --- | --- |
| [6435](https://github.com/spring-projects/spring-ai/issues/6435) | 5.0 | 2026-06-16 | `-` | Provide a Tool Execution Callback API After `streamToolCallResponses` Removal |
| [6740](https://github.com/spring-projects/spring-ai/issues/6740) | 5.0 | 2026-08-05 | `-` | MCP server - Support OAuth scopes |
| [6950](https://github.com/spring-projects/spring-ai/issues/6950) | 5.0 | 2026-09-09 | `-` | MCP generateOutputSchema produces an unsatisfiable schema for optional/nullabl |
| [7277](https://github.com/spring-projects/spring-ai/issues/7277) | 5.0 | 2026-10-30 | `-` | Support persisting ToolCallingChatOptions and ChatResponse for cross-JVM tool- |
| [7321](https://github.com/spring-projects/spring-ai/issues/7321) | 5.0 | 2026-11-04 | `-` | Feature Request: Add lightweight LangGraph-style state graph orchestration (no |
| [6274](https://github.com/spring-projects/spring-ai/issues/6274) | 4.0 | 2026-06-03 | `-` | NPE when using MCP streamable transport: ServerSentEvent.id(null) with Spring  |
| [6436](https://github.com/spring-projects/spring-ai/issues/6436) | 4.0 | 2026-06-16 | `-` | spring ai 2.0 Tool call arguments are null or empty for tool: list_databases.  |
| [6544](https://github.com/spring-projects/spring-ai/issues/6544) | 4.0 | 2026-07-02 | `-` | Add `name` attribute to `@McpToolParam` for custom MCP tool argument names |
| [6579](https://github.com/spring-projects/spring-ai/issues/6579) | 4.0 | 2026-07-08 | `-` | Title: GoogleGenAiChatModel: enabling thinkingBudget/includeThoughts causes to |
| [6762](https://github.com/spring-projects/spring-ai/issues/6762) | 4.0 | 2026-08-07 | `-` | Streaming tool calls fail with No value present in OpenAiChatModel$ChunkMerger |
| [6898](https://github.com/spring-projects/spring-ai/issues/6898) | 4.0 | 2026-09-02 | `-` | Feature Request: Expose advisor context to tool functions for read and write a |
| [7257](https://github.com/spring-projects/spring-ai/issues/7257) | 4.0 | 2026-10-29 | `-` | Add prompt and completion content to observations |
| [7279](https://github.com/spring-projects/spring-ai/issues/7279) | 4.0 | 2026-10-30 | `-` | Support model-initiated user interactions in tool-calling workflows |
| [7398](https://github.com/spring-projects/spring-ai/issues/7398) | 4.0 | 2026-11-14 | `-` | Re-exposed modern MCP client tools lose the caller |
| [7399](https://github.com/spring-projects/spring-ai/issues/7399) | 4.0 | 2026-11-14 | `-` | Downstream MCP protocol errors are relayed as the server's own |
| [6511](https://github.com/spring-projects/spring-ai/issues/6511) | 3.0 | 2026-06-25 | `-` | Skills Support: Roadmap for integration of spring-ai-agent-utils SkillsTool in |
| [6650](https://github.com/spring-projects/spring-ai/issues/6650) | 3.0 | 2026-07-20 | `-` | Provide a supported extension point for JsonSchemaGenerator |
| [6960](https://github.com/spring-projects/spring-ai/issues/6960) | 3.0 | 2026-09-11 | `-` | No vuln-free 1.1.X release due to https://www.cve.org/CVERecord?id=CVE-2026-35 |
| [7069](https://github.com/spring-projects/spring-ai/issues/7069) | 3.0 | 2026-09-28 | `-` |  user-scoped long-term memory via Memcode MCP |
| [7166](https://github.com/spring-projects/spring-ai/issues/7166) | 3.0 | 2026-10-15 | `-` | How to use the built-in tools with mcp |

## 动手之前，逐条确认这四件事

1. **点进去看最新评论** —— 有没有人说「我在做」，工具看不到这个
2. **搜一下是否已有 PR** —— 这里用的是 commit/PR 引用信号，可能漏判
3. **读 CONTRIBUTING.md** —— 分支、commit 规范、DCO/CLA
4. **先在 issue 下留言** 说明你要做，避免撞车

> 🟢 = good first issue　🟡 = help wanted