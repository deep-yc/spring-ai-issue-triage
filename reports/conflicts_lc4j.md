# 模型判错清单（18 条）

按「金标 → 预测」分组，逐条裁定。

| 方向 | 条数 |
| --- | --- |
| `bug` → `enhancement` | 4 |
| `enhancement` → `question` | 4 |
| `bug` → `question` | 3 |
| `enhancement` → `documentation` | 3 |
| `bug` → `documentation` | 2 |
| `enhancement` → `bug` | 2 |

> 裁定：`M`=模型对金标错 / `G`=金标对模型错 / `B`=边界模糊 / `?`=弃权


## `bug` → `documentation`

### #4320 [BUG]  Typo method naming on AiServiceTokenStreamParameters

- 金标 `bug` ｜ 预测 `documentation` ｜ 现有全部 label：bug
- 创建：2025-12-31 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4320
- 正文：<!-- Please provide as many details as possible, this will help us to deliver a fix as soon as possible. Thank you! -->  **Describe the bug** <!-- A clear and concise description of what the bug is. -->  Typo: https://github.com/langchain4j/langchain4j/blob/main/langchain4j/src/main/java/dev/langchain4j/service/AiServiceTokenStreamParameters.java#L93  **Log and Stack trace** <!-- Please provide a log and a stack trace (with exception), if applicable. -->  **To Reproduce** <!-- Please provide a r …
- **裁定：** 

### #5472 [BUG] Declarative agentic annotations' Javadoc uses removed @SubAgent (examples won't compile)

- 金标 `bug` ｜ 预测 `documentation` ｜ 现有全部 label：bug
- 创建：2026-06-17 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/5472
- 正文：<!-- Please provide as many details as possible, this will help us to deliver a fix as soon as possible. Thank you! -->  **Describe the bug** Nine annotation types in `langchain4j-agentic` (`src/main/java/dev/langchain4j/agentic/declarative/`) have class Javadoc `{@code}` examples that nest `@SubAgent(type = X.class, outputKey = "...")` inside `@SequenceAgent`/`@ParallelAgent`. `@SubAgent` was removed in PR #4081 (commit `e5fde130f`), so copying any of these examples now fails to compile.  **To  …
- **裁定：** 


## `bug` → `enhancement`

### #4166 [BUG]  AgenticServices ，agentic AgentBuilder supports streaming

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug
- 创建：2025-12-02 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4166
- 正文：The current version 1.9.0-beta16 does not support AgenticServices streaming. I hope to address this issue as soon as possible, so that the big model can think and output at the same time. Otherwise, it's meaningless.
- **裁定：** 

### #4282 [FEATURE] MCP Client: allow customizing JSON ser/deser

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, MCP
- 创建：2025-12-24 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4282
- 正文：The current implementation of `langchain4j-mcp` fails on deserialization, when a MCP Server is already implementing the latest 2025-11-25 specification. For instance, the static ObjectMapper instances fail to deserialize due to failing on unknown properties (i.e. Resource Template `icons` attribute).  **Describe the bug** The static ObjectMapper of the DefaultMcpClient Implementation seems to be configured in the default settings, not allowing unknown fields to be present in the response json.   …
- **裁定：** 

### #4407 [BUG]lc4j  Embedding jar AbstractInProcessEmbeddingModel   need support  more  Encoder interface not only OnnxBertBiEncoder

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, RAG
- 创建：2026-01-11 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4407
- 正文：<!-- Please provide as many details as possible, this will help us to deliver a fix as soon as possible. Thank you! -->  These past few days, I've been trying to load the local Alibaba Qwen/Qwen3-Embedding-0.6B vector model using ONNX. This model is a local offline file, and when I tried to use it in a similar way to AllMiniLmL6V2QuantizedEmbeddingModel, I encountered significant issues. The Qwen3-Embedding model structure is very different, and its tokenizer is a BPE type. If you only use OnnxB …
- **裁定：** 

### #4551 [BUG] Protocol for submitting images to models doesn't match what some agents do

- 金标 `bug` ｜ 预测 `enhancement` ｜ 现有全部 label：bug, Multimodality
- 创建：2026-02-06 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4551
- 正文：This is arguably not quite a bug, but here goes: langchain4j submits images in the following manner:  ```json {   "model" : "...",   "messages" : [ {     "role" : "system",     "content" : "Describe the image"   }, {     "role" : "user",     "content" : [ {       "type" : "image_url",       "image_url" : {         "url" : "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD.....",         "detail": "low"        }     } ... ```  On some servers this yields a 500 Internal Server Error. Yeah, I know …
- **裁定：** 


## `bug` → `question`

### #4459 [question] Why is the agent definition designed in the form of "@Agent + Interface"?

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug, Agentic
- 创建：2026-01-22 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4459
- 正文：Why is the agent definition designed in the form of "@Agent + Interface"? Is it difficult to create agents dynamically in this way? For example, the metadata information related to my agent is stored in the database, and then the agent is dynamically created based on the metadata information in the database. What solutions are there for this? **Describe the bug** <!-- A clear and concise description of what the bug is. -->  **Log and Stack trace** <!-- Please provide a log and a stack trace (wit …
- **裁定：** 

### #5393 java.util.Map dev.langchain4j.data.document.Metadata.asMap()

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug, RAG, Dependencies
- 创建：2026-06-09 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/5393
- 正文：# use redis store  ## 1.1.  pom.xml ```xml      <dependencies>         <dependency>             <groupId>dev.langchain4j</groupId>             <artifactId>langchain4j-open-ai</artifactId>             <version>1.16.1</version>         </dependency>          <dependency>             <groupId>dev.langchain4j</groupId>             <artifactId>langchain4j</artifactId>             <version>1.16.1</version>         </dependency>         <dependency>             <groupId>dev.langchain4j</groupId>        …
- **裁定：** 

### #5696 Non-AI agents  Bug??

- 金标 `bug` ｜ 预测 `question` ｜ 现有全部 label：bug, Agentic
- 创建：2026-07-02 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/5696
- 正文：## 1. document  <img width="1019" height="542" alt="Image" src="https://github.com/user-attachments/assets/a3846460-52b9-4001-a1c5-0d7dafc5e14a" />  ## 2 . Simplified project setup  ### 2.1. HotelAgent ```java public class HotelAgent {     @Agent(outputKey = "hotelList")     List<String> recommendHotel(@V("city") String city, @V("date") String date, @V("amount") String amount){         return List.of("aaaaa","bbbb","cccccccc");     } } ```  ### 2.2. FoodAgent ```java public class FoodAgent {     …
- **裁定：** 


## `enhancement` → `bug`

### #4567 The instruction processing utilizes the JSON results from the context to make function calls, resulting in the absence of actual function calls, which in turn leads to poor model performance

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement
- 创建：2026-02-10 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4567
- 正文：The instruction processing utilizes the JSON results from the context to make function calls, resulting in the absence of actual function calls, which in turn leads to poor model performance
- **裁定：** 

### #4743 [FEATURE] Ollama should send thinking back to the LLM

- 金标 `enhancement` ｜ 预测 `bug` ｜ 现有全部 label：enhancement, Thinking/Reasoning
- 创建：2026-03-19 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4743
- 正文：<!-- Please provide as many details as possible, this will help us to deliver a fix as soon as possible. Thank you! -->  **Describe the bug** <!-- A clear and concise description of what the bug is. --> The fields 'thinking' and 'attributes' are not sent back to Ollama. This is due to missing handling of those fields in InternalOllamaHelper.otherMessages(ChatMessage). **Log and Stack trace** <!-- Please provide a log and a stack trace (with exception), if applicable. --> The example shows that t …
- **裁定：** 


## `enhancement` → `documentation`

### #4162 [FEATURE] Add documentation for the jvector embedding store integration added in langchain4j-community

- 金标 `enhancement` ｜ 预测 `documentation` ｜ 现有全部 label：enhancement
- 创建：2025-12-01 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4162
- 正文：Add documentation for the jvector embedding store integration that was added in langchain4j-community.
- **裁定：** 

### #4317 Improve Declarative Agent Example in LangChain4j Documentation

- 金标 `enhancement` ｜ 预测 `documentation` ｜ 现有全部 label：enhancement, Documentation, Agentic
- 创建：2025-12-31 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4317
- 正文：The documentation for Declarative Agents in LangChain4j is quite sparse and lacks complete usage examples. Please add comprehensive examples.
- **裁定：** 

### #4358 [FEATURE] Add OceanBase embedding store documentation

- 金标 `enhancement` ｜ 预测 `documentation` ｜ 现有全部 label：enhancement
- 创建：2026-01-04 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4358
- 正文：**Is your feature request related to a problem? Please describe.** <!-- A clear and concise description of what the problem is. Ex. I'm always frustrated when [...] --> Oceanbase's vector storage adaptation PR has been merged,The documentation should be supplemented in the langchain4j main repo:https://github.com/langchain4j/langchain4j-community/pull/509 **Describe the solution you'd like** <!-- A clear and concise description of what you want to happen. --> The documentation should be suppleme …
- **裁定：** 


## `enhancement` → `question`

### #3829 [FEATURE] Applying Chat Request Transformers Across Different Model Providers

- 金标 `enhancement` ｜ 预测 `question` ｜ 现有全部 label：enhancement, Low-level API, Customization
- 创建：2025-10-07 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/3829
- 正文：The latest release introduces the concept of a *transformer*, which allows message transformation to add context or perform text manipulation. Below is the documented example:  ```java Assistant assistant = AiServices.builder(Assistant.class)     .chatModel(model)     .chatRequestTransformer(transformingFunction)  // Configures the transformation function to be applied to the ChatRequest     .build(); ```  Is it possible to achieve the same behaviour with a setup like the following?  ```java pri …
- **裁定：** 

### #4309 [FEATURE] mcp server

- 金标 `enhancement` ｜ 预测 `question` ｜ 现有全部 label：enhancement, MCP
- 创建：2025-12-30 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4309
- 正文：Hi there, does the community have a roadmap for supporting MCP server? When can we expect this feature?
- **裁定：** 

### #4714 How to provide context in the tool call without storing it in the memory

- 金标 `enhancement` ｜ 预测 `question` ｜ 现有全部 label：enhancement
- 创建：2026-03-14 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/4714
- 正文：We have a RAG system, where we don't want to store the retrieved context in the memory, but this means that the context is also not provided after tool calling. In the example,  ```Java public class ToolCalling {      static class Calculator {         @Tool("Calculates the sum of two numbers")         int add(int a, int b) {             System.out.println("Called add with a=" + a + ", b=" + b);             return a + b;         }     }      interface Assistant {         String chat(String userMe …
- **裁定：** 

### #5599 I followed the development process to integrate the skills, but I couldn't achieve it

- 金标 `enhancement` ｜ 预测 `question` ｜ 现有全部 label：enhancement, Skills
- 创建：2026-06-26 ｜ 链接：https://github.com/langchain4j/langchain4j/issues/5599
- 正文：1. The bean of the assistant that I defined:     @Bean     public Assistant assistant(ChatModel largeChatModel,@Qualifier("chatMemoryProvider") ChatMemoryProvider chatMemoryProvider     ) {         List<FileSystemSkill> loadedSkills =FileSystemSkillLoader.loadSkills(Path.of("D:\\project\\langchain4j\\src\\main\\resources\\skills"));         List<Skill> configuredSkills = loadedSkills.stream()                 .map(fsSkill -> {                     if ("code-check".equals(fsSkill.name())) {         …
- **裁定：** 
