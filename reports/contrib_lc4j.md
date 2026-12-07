# 可贡献 issue 候选清单

- 仓库：`langchain4j/langchain4j`
- 候选池：open **769** → 无人认领 **669** → 无提交/PR 引用 **381**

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

## 排名前 25

| # | 分数 | 创建 | 标签 | 标题 |
| --- | --- | --- | --- | --- |
| [2890](https://github.com/langchain4j/langchain4j/issues/2890) | 6.0 | 2025-04-18 | `Gemini,Tools` | [BUG] Tool calling with Persistent Chat Memory - Google Gemini API |
| [4232](https://github.com/langchain4j/langchain4j/issues/4232) | 6.0 | 2025-12-16 | `Tools,MCP` | [BUG] AiServices.builder().toolProvider(ToolProvider)不生效 |
| [7348](https://github.com/langchain4j/langchain4j/issues/7348) | 6.0 | 2026-11-29 | `-` | [BUG] |
| [2292](https://github.com/langchain4j/langchain4j/issues/2292) | 5.0 | 2024-12-18 | `Elasticsearch` | [BUG]  co.elastic.clients.elasticsearch._types.ElasticsearchException: [es/sea |
| [2297](https://github.com/langchain4j/langchain4j/issues/2297) | 5.0 | 2024-12-18 | `Streaming,Android` | [BUG] Andorid OllamaStreamingChatModel Exception |
| [2510](https://github.com/langchain4j/langchain4j/issues/2510) | 5.0 | 2025-02-05 | `Gemini` | [BUG] Unable to provide Google Cloud Storage URI containing space character |
| [2570](https://github.com/langchain4j/langchain4j/issues/2570) | 5.0 | 2025-02-18 | `Gemini,Streaming` | [BUG] Gemini streaming using Flux<String> is not working |
| [2608](https://github.com/langchain4j/langchain4j/issues/2608) | 5.0 | 2025-02-26 | `Memory` | [BUG] ChatMessage,AiMessage and  the other data package should implements Seri |
| [2836](https://github.com/langchain4j/langchain4j/issues/2836) | 5.0 | 2025-04-10 | `Android,HTTP` | [BUG] The 1.0.0-beta2 version crashes when running on the Android platform. |
| [2857](https://github.com/langchain4j/langchain4j/issues/2857) | 5.0 | 2025-04-13 | `RAG,Dependencies` | [BUG] Can't run testing suite on mac since ai.djl.hugginface.tokenizers 0.30.0 |
| [2950](https://github.com/langchain4j/langchain4j/issues/2950) | 5.0 | 2025-05-02 | `P1,Observability` | [BUG] Unable to create nested traces / spans for Evals |
| [2968](https://github.com/langchain4j/langchain4j/issues/2968) | 5.0 | 2025-05-07 | `Memory,AI Services` | [BUG] How to stop the AIService request? |
| [3022](https://github.com/langchain4j/langchain4j/issues/3022) | 5.0 | 2025-05-15 | `Tools` | [BUG] The AI returned an empty result in the next round after the function cal |
| [3104](https://github.com/langchain4j/langchain4j/issues/3104) | 5.0 | 2025-05-26 | `-` | [BUG] Chinese userMessage model response exception |
| [3119](https://github.com/langchain4j/langchain4j/issues/3119) | 5.0 | 2025-05-28 | `Streaming` | [BUG] Unable to send ollama message in streaming way by use sseEmitter |
| [3190](https://github.com/langchain4j/langchain4j/issues/3190) | 5.0 | 2025-06-10 | `MCP` | [BUG] Exception encountered when calling MCP SERVER |
| [3322](https://github.com/langchain4j/langchain4j/issues/3322) | 5.0 | 2025-07-08 | `MCP` | [BUG] McpClient init timeout? |
| [3382](https://github.com/langchain4j/langchain4j/issues/3382) | 5.0 | 2025-07-18 | `-` | [FEATURE] Support Custom HTTP Clients |
| [3540](https://github.com/langchain4j/langchain4j/issues/3540) | 5.0 | 2025-08-13 | `Spring Boot` | [BUG] openAI model - proxy is not supported in 1.2.0-beta8 |
| [3558](https://github.com/langchain4j/langchain4j/issues/3558) | 5.0 | 2025-08-18 | `Streaming,AI Services` | [BUG] ConcurrentModificationException when starting multiple AiServiceTokenStr |
| [3854](https://github.com/langchain4j/langchain4j/issues/3854) | 5.0 | 2025-10-10 | `AWS Bedrock` | [BUG] Unknown stop reason: content_filtered |
| [3887](https://github.com/langchain4j/langchain4j/issues/3887) | 5.0 | 2025-10-15 | `Gemini` | [BUG] VertexAiGeminiChatModel With Search Grounding and Response Schema Fails |
| [3925](https://github.com/langchain4j/langchain4j/issues/3925) | 5.0 | 2025-10-21 | `HTTP` | [BUG] OpenAiChatModel.builder().timeout(Duration.ofSeconds(1))  第一不生效 |
| [4039](https://github.com/langchain4j/langchain4j/issues/4039) | 5.0 | 2025-11-13 | `Multimodality` | [BUG] multimodal use openai chatmodel to invoke alibaba dashscope multimodal m |
| [4267](https://github.com/langchain4j/langchain4j/issues/4267) | 5.0 | 2025-12-21 | `-` | [FEATURE] Automatic Prompt Optimization for LangChain4j |

## 动手之前，逐条确认这四件事

1. **点进去看最新评论** —— 有没有人说「我在做」，工具看不到这个
2. **搜一下是否已有 PR** —— 这里用的是 commit/PR 引用信号，可能漏判
3. **读 CONTRIBUTING.md** —— 分支、commit 规范、DCO/CLA
4. **先在 issue 下留言** 说明你要做，避免撞车

> 🟢 = good first issue　🟡 = help wanted