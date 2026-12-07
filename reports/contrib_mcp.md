# 可贡献 issue 候选清单

- 仓库：`spring-projects/spring-ai`
- 候选池：open **1035** → 无人认领 **30** → 无提交/PR 引用 **20**
- 模块过滤：`mcp`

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

## 排名前 8

| # | 分数 | 创建 | 标签 | 标题 |
| --- | --- | --- | --- | --- |
| [2512](https://github.com/spring-projects/spring-ai/issues/2512) | 4.0 | 2025-03-18 | `mcp` | server.servlet.context-path not properly factoring into SSE MCP server path |
| [2758](https://github.com/spring-projects/spring-ai/issues/2758) | 4.0 | 2025-04-16 | `mcp` | SSE方式接入高德MCP报错 |
| [2818](https://github.com/spring-projects/spring-ai/issues/2818) | 4.0 | 2025-04-21 | `mcp` | 当需要调用MCP Server的多个tool时，MCP Client在调用第二个tool时出现反序列化错误（When multiple tools of t |
| [2740](https://github.com/spring-projects/spring-ai/issues/2740) | 3.0 | 2025-04-15 | `mcp` | After restarting the mcp server, the previous client will not automatically re |
| [2785](https://github.com/spring-projects/spring-ai/issues/2785) | 3.0 | 2025-04-17 | `mcp` | MCPServer Redeployment causes this behavior "Error sending message: 404" in  M |
| [3299](https://github.com/spring-projects/spring-ai/issues/3299) | 3.0 | 2025-05-23 | `mcp` | Can multiple MCP servers with different endpoints be published in one service? |
| [2650](https://github.com/spring-projects/spring-ai/issues/2650) | 2.0 | 2025-04-05 | `mcp` | MCP Multiple tools with same name |
| [2801](https://github.com/spring-projects/spring-ai/issues/2801) | 2.0 | 2025-04-18 | `mcp` | There is an error in the address conversion of the SSE connection method. |

## 动手之前，逐条确认这四件事

1. **点进去看最新评论** —— 有没有人说「我在做」，工具看不到这个
2. **搜一下是否已有 PR** —— 这里用的是 commit/PR 引用信号，可能漏判
3. **读 CONTRIBUTING.md** —— 分支、commit 规范、DCO/CLA
4. **先在 issue 下留言** 说明你要做，避免撞车

> 🟢 = good first issue　🟡 = help wanted