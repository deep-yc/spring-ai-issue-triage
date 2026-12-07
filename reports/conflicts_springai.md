# 模型判错清单（27 条）

按「金标 → 预测」分组，逐条裁定。

| 方向 | 条数 |
| --- | --- |
| `bug` → `enhancement` | 11 |
| `enhancement` → `bug` | 8 |
| `bug` → `question` | 5 |
| `documentation` → `enhancement` | 1 |
| `documentation` → `question` | 1 |
| `question` → `enhancement` | 1 |

> 裁定：`M`=模型对金标错 / `G`=金标对模型错 / `B`=边界模糊 / `?`=弃权


## `bug` → `enhancement`

### #4643 Can @ConditionalOnMissingBean be added in McpServerStreamableHttpWebMvcAutoConfiguration ？

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, mcp
- 创建：2025-10-16 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/4643
- 正文：# Issue Description  ## Problem Statement  Currently, the `RouterFunction<?> webMvcStreamableServerRouterFunction` bean in `McpServerStreamableHttpWebMvcAutoConfiguration` and `McpServerStreamableHttpWebFluxAutoConfiguration` lacks the `@ConditionalOnMissingBean` annotation. This prevents me from cleanly customizing my own `WebMvcStreamableServerTransportProvider` and `RouterFunction` implementations without encountering bean definition conflicts.  ## Current Behavior  When attempting to define  …
- **裁定：** 

### #5076 OpenAI support for GraalVM

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, for: backport-to-1.1.x
- 创建：2025-12-10 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5076
- 正文：（空）
- **裁定：** 

### #5106 CitationDocument does not support cache_control for PDF prompt caching

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, anthropic
- 创建：2025-12-16 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5106
- 正文：## Problem  `CitationDocument.toContentBlock()` hardcodes `cacheControl` to `null`, making it impossible to use Anthropic's prompt caching with PDF documents:  ```java // CitationDocument.java line ~85 public AnthropicApi.ContentBlock toContentBlock() {     AnthropicApi.ContentBlock.Source source = createSource();     return new AnthropicApi.ContentBlock(source, this.title,          this.context, this.citationsEnabled, null);  // <-- null = no cache control } ```  This means `AnthropicChatOption …
- **裁定：** 

### #5455 toolContext: cleanup TOOL_CALL_HISTORY from McpMeta context

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, mcp
- 创建：2026-02-13 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5455
- 正文：Spring AI Tool support provide nice opportunity to transfer custom metadata from chatClient into tool method using `toolContext`: ```         var chatResponse = chatClient                 .prompt()                 .user(promptRequest.prompt())                 .toolContext(Map.of("my-context-key", "my-context-value"))                 .call().chatResponse(); ``` On the server (tool) side, it is possible to read these values using special McpMeta type: ```     @McpTool(description = "Get a list of  …
- **裁定：** 

### #6130 When using only Google Gen AI chat, configuring the embeddings shouldn't be required

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, configuration, google genai
- 创建：2026-05-22 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6130
- 正文：I want to use just the Googe GenAI chat, not the embeddings. Though when including `org.springframework.ai:spring-ai-starter-model-google-genai` I am force to configure the embeddings (at least the project ID). There is no property to disable the embeddings support.  So I need to resort to ```java @SpringBootApplication(exclude = {         GoogleGenAiEmbeddingConnectionAutoConfiguration.class,         GoogleGenAiTextEmbeddingAutoConfiguration.class }) ```  Please remove the need to configure the …
- **裁定：** 

### #6746 Use full length hash

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2026-08-06 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6746
- 正文：（空）
- **裁定：** 

### #6751 Make tool resolution fallback configurable

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2026-08-06 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6751
- 正文：（空）
- **裁定：** 

### #6754 Use temporary directory for cache

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2026-08-06 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6754
- 正文：（空）
- **裁定：** 

### #6760 Introduce maxSessions and sessionIdleTimeout

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2026-08-07 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6760
- 正文：（空）
- **裁定：** 

### #6764 Validate resolved resource path

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2026-08-07 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6764
- 正文：（空）
- **裁定：** 

### #7167 Fix Logical Grouping

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2026-10-15 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/7167
- 正文：（空）
- **裁定：** 


## `bug` → `question`

### #6852 Full prompt logged

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug
- 创建：2026-08-25 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6852
- 正文：（空）
- **裁定：** 

### #6874 Regex recursion

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug
- 创建：2026-08-28 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6874
- 正文：（空）
- **裁定：** 

### #6881 Query Injection

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug
- 创建：2026-08-31 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6881
- 正文：（空）
- **裁定：** 

### #6882 Metadata filtering

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug
- 创建：2026-08-31 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6882
- 正文：（空）
- **裁定：** 

### #6891 Vector Store Filter

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug
- 创建：2026-09-01 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6891
- 正文：（空）
- **裁定：** 


## `documentation` → `enhancement`

### #5021 Remove default temperature option from the models

- 金标 `documentation` ｜ 预测 `enhancement` ｜ 现有全部 label：documentation, improvement, status: waiting-for-triage
- 创建：2025-12-03 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5021
- 正文：Way back in the start of Spring AI I set the default temperature to 0.7, this was a mistake.  The value should not be set explicitly and the default value of the vendor used.  This only surfaced as an issue when some models did not accept a temperature value of 0.7.     Update the docs on 'upgrading to 2.0.0.M1' so users are aware that this may change their program's behavior.
- **裁定：** 


## `documentation` → `question`

### #5991 OpenHuskyAgent — Enterprise-Grade Agent Runtime Platform Built with Spring AI

- 金标 `documentation` ｜ 预测 `question` ｜ 现有全部 label：documentation
- 创建：2026-05-09 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5991
- 正文：Hi Spring AI Team,  I'm the author of OpenHuskyAgent, an open-source Agent runtime platform built with **Spring Boot + Spring AI**.  **Project Link:** https://github.com/HandleCoding/OpenHuskyAgent  ## Why Spring AI  We chose Spring AI as our AI integration layer because: - Out-of-the-box OpenAI-compatible API support - Seamless integration with the Spring ecosystem (configuration, Actuator, security) - Flexible auxiliary model configuration (we use different models for summarization, compressio …
- **裁定：** 


## `enhancement` → `bug`

### #4609 The token usage of Zhipu AI in version 1.0.3 is 0

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement
- 创建：2025-10-11 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/4609
- 正文：（空）
- **裁定：** 

### #5108 Confusing WARN log while AWS region resolving

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement, bedrock
- 创建：2025-12-16 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5108
- 正文：**Bug description** [Current documentation](https://docs.spring.io/spring-ai/reference/api/bedrock.html#_connect_to_aws_bedrock) states:  > AWS region is resolved in the following order: > - Spring-AI Bedrock spring.ai.bedrock.aws.region property. > - Java System Properties - aws.region. > - Environment Variables - AWS_REGION. > - Credential profiles file at the default location (~/.aws/credentials) shared by all AWS SDKs and the AWS CLI. > - Instance profile region delivered through the Amazon  …
- **裁定：** 

### #5530 Zhipu Model returns "network_error"/"sensitive" finish_reason which is not supported by ChatCompletionFinishReason in Spring AI 1.1.2

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement
- 创建：2026-03-03 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5530
- 正文：### Description I encountered an issue when using the Zhipu (GLM) model with Spring AI 1.1.2.   The Zhipu API returns a response containing finish_reason values like "network_error" (or "sensitive") which are not defined in the `ChatCompletionFinishReason` enum of Spring AI 1.1.2.   #### Example Response from Zhipu API: {   "id":"202603031103252ba2e084c0074fc3",   "created":1772507037,   "model":"GLM-5",   "choices":[     {       "index":0,       "finish_reason":"network_error",       "delta":{" …
- **裁定：** 

### #6043 Ollama doesnt work in a graalvm native image

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement, aot, ollama, status: backported
- 创建：2026-05-15 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6043
- 正文：for my trivial example, I had to register a RuntimeHintsRegistrar with the following types:  ```java  // ollama             for (var c : new Class[]{ThinkOption.ThinkOptionDeserializer.class,                     ThinkOption.ThinkOptionSerializer.class}) {                 hints.reflection().registerType(c, MemberCategory.values());             } ```
- **裁定：** 

### #6090 Exclude `jackson-dataformat-yaml` from `json-schema-validator`

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement
- 创建：2026-05-20 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6090
- 正文：**Bug description** The `org.springframework.ai:spring-ai-client-chat` uses `com.networknt:json-schema-validator` for the `StructuredOutputValidationAdvisor` to perform schema validation. This was done in https://github.com/spring-projects/spring-ai/pull/5773 to remove the `mcp-json-jackson3` dependency.  **Environment** Spring AI 2.0.0-M6  **Steps to reproduce**  Add the `org.springframework.ai:spring-ai-client-chat` dependency to an empty Spring Boot project. And among the dependency tree ther …
- **裁定：** 

### #6148 Deprecate Pixtral models

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement, mistral
- 创建：2026-05-25 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6148
- 正文：Mistral AI integration tests are failing for 1.0.x branch:  ``` Error:    Run 3: MistralAiChatClientIT.validateCallResponseMetadata:306  Expecting actual:   "ministral-14b-2512" to contain:   "pixtral-12b-2409"  (ignoring case) ```  Pixtral model family is deprecated. Pixtral 12B has been removed in #5736 but this PR has not been backported to 1.0.x branch.
- **裁定：** 

### #6334 Restore compatibility with Spring Framework < 7.0.4

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement, ollama
- 创建：2026-06-08 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6334
- 正文：Replace `ResponseSpec#requiredBody` by `Objects#requireNonNull` + `ResponseSpec#body` to restore compatibility with Spring Framework < 7.0.4.
- **裁定：** 

### #6427 GraalVM for mcp annotations doesn't work in Spring AI 2.0.0

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement, aot, mcp
- 创建：2026-06-16 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/6427
- 正文：graalvm for mcp annotations doesnt work in spring ai 2.0 ga  see `scheduler` in this example   https://github.com/joshlong-attic/2026-06-16-bootiful-spring  it compiles but on startup:  ```  	at java.base@25.0.2/java.util.stream.SortedOps$RefSortingSink.end(SortedOps.java:395) 	at java.base@25.0.2/java.util.stream.Sink$ChainedReference.end(Sink.java:261) 	at java.base@25.0.2/java.util.stream.Sink$ChainedReference.end(Sink.java:261) 	at java.base@25.0.2/java.util.stream.AbstractPipeline.copyInto( …
- **裁定：** 


## `question` → `enhancement`

### #5727 Support for Google ADK for Java 1.0.0

- 金标 `question` ｜ 预测 `enhancement` ｜ 现有全部 label：question
- 创建：2026-03-31 ｜ 链接：https://github.com/spring-projects/spring-ai/issues/5727
- 正文：Google has just released ADK for Java 1.0.0 yesterday as per the given blog post: https://developers.googleblog.com/announcing-adk-for-java-100-building-the-future-of-ai-agents-in-java/   Can we have a Spring AI support for the same. Thanks!
- **裁定：** 
