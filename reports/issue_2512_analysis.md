# #2512 预研报告：server.servlet.context-path 未计入 SSE MCP 路径

- 结论：**不建议作为第一个 PR**
- 日期：2026-12-07
- 代码基线：`spring-projects/spring-ai` @ `2f4def0`

---

## 一、问题是什么

用 MCP Server Starter 起 SSE 传输时，如果设置 `server.servlet.context-path=/v1`：

- 实际端点变成 `/v1/sse`（servlet 容器会加前缀）
- 但 `/sse` 这个端点**返回给客户端的 message endpoint 仍然是 `/mcp/message`**，没有 `/v1`

客户端照着这个地址去 POST，必然 404，连接建立不起来。

## 二、根因定位

拼装发生在 `McpServerSseWebMvcAutoConfiguration`：

```java
// auto-configurations/mcp/spring-ai-autoconfigure-mcp-server-webmvc/.../McpServerSseWebMvcAutoConfiguration.java:87-92
WebMvcSseServerTransportProvider.Builder builder = WebMvcSseServerTransportProvider.builder()
    .jsonMapper(new JacksonMcpJsonMapper(jsonMapper))
    .baseUrl(serverProperties.getBaseUrl())              // ← 默认 ""
    .sseEndpoint(serverProperties.getSseEndpoint())
    .messageEndpoint(serverProperties.getSseMessageEndpoint())
    .keepAliveInterval(serverProperties.getKeepAliveInterval());
```

`McpServerSseProperties` 的默认值：

```java
private String baseUrl = "";                  // 空
private String sseEndpoint = "/sse";
private String sseMessageEndpoint = "/mcp/message";
```

**`server.servlet.context-path` 从未参与这条拼装链。** 所以返回给客户端的 endpoint
= `baseUrl` + `sseMessageEndpoint` = `"" + "/mcp/message"`。

## 三、修复方案（两个）

| 方案 | 做法 | 风险 |
| --- | --- | --- |
| A | 注 `ServletContext` / `ServerProperties`，`baseUrl` 为空时默认取 `server.servlet.context-path` | 改了默认值语义，可能影响已有显式配置 base-url 的用户 |
| B | 在 builder 前把 context path 拼到 `baseUrl` 上 | 同上，且 WebFlux 侧没有 servlet context |
| C | 只在文档里说明「使用 context-path 时必须显式设置 base-url」 | 最小，但用户仍会踩 |

## 四、为什么不建议做

### 1. 这条代码路径已经废弃

```java
// McpServerSseWebMvcAutoConfiguration.java:78
@Deprecated(since = "2.0.0", forRemoval = true)
```

`McpServerSseProperties` 同样标了 `@Deprecated(since = "2.0.0", forRemoval = true)`。

`McpServerProperties.protocol` 的四个取值里，**默认已经是 `STREAMABLE`**：

```java
private ServerProtocol protocol = ServerProtocol.STREAMABLE;
```

维护者的合理回应是：「SSE 已废弃，请用 streamable-http」。PR 很难被接受。

### 2. Streamable 路径没有这个问题

`McpServerStreamableHttpProperties` 只有一个 `mcpEndpoint`（默认 `/mcp`），
**没有 baseUrl 这个概念**，传输层不需要向外宣告一个拼出来的地址。
所以「拼错前缀」这个 bug 天然随 SSE 一起消失。

### 3. 已经有人验证过升级能解决

issue 最后一条评论（2025-12-04）说升级到 1.1.0 并用 `protocol=STATELESS` 就正常了。

### 4. 挂了 21 个月没动

2025-03 提出，13 条评论，多次有人贴 workaround（自己定义 `WebMvcSseServerTransport` bean），
维护者一直没修。这本身就是「优先级很低」的信号。

## 五、这条预研本身的收获

**选题的正确顺序不是「先找简单 issue」，而是：**

1. 这个问题**现在还存在吗**（issue 是否 open、最新评论说什么）
2. 涉及的代码路径**还活着吗**（有没有 `@Deprecated`、`forRemoval`）
3. 修复需要改**公共 API 语义**吗（改了默认值，就是 breaking change）
4. 维护者**最近有没有表态**

只做第 1 步（就像我一开始那样）会挑到一个「看着简单、实际上没人想要」的 issue。
