package com.cqupt.triage.llm;

import com.cqupt.triage.config.LlmProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 调用任意 OpenAI 兼容的 /chat/completions 端点。
 *
 * <p>两个入口共用同一套重试与鉴权：{@link #chat} 只取 content（分类用），
 * {@link #chatWithTools} 把整条 message 交出去（Agent 用，要拿 tool_calls）。
 * 重试放在 {@code post()} 里，两条路径的超时/退避行为因此不会漂移。</p>
 */
@Component
public class LlmClient {

    private static final int MAX_ATTEMPTS = 3;

    private final RestClient client;
    private final LlmProperties props;

    public LlmClient(LlmProperties props) {
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(props.timeoutSeconds()));
        this.client = RestClient.builder()
                .baseUrl(props.baseUrl())
                .requestFactory(factory)
                .build();
    }

    public String chat(List<Map<String, String>> messages) {
        return chat(messages, props.maxTokens());
    }

    /**
     * 指定输出上限的调用。重排这类「要吐一个列表」的用途需要比标签分类更大的预算，
     * 但整体默认值不该跟着它涨（分类调用每多一个 token 都是白花的钱）。
     */
    public String chat(List<Map<String, String>> messages, int maxTokens) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", props.model());
        body.put("messages", messages);
        body.put("temperature", 0);
        body.put("max_tokens", maxTokens);
        return extractContent(post(body));
    }

    /**
     * 带工具的一次调用。
     *
     * <p>{@code forcedTool} 为空时 {@code tool_choice=auto}：让模型自己决定是继续查还是收口。
     * 非空时锁定到该函数 —— 这是 Agent 循环的刹车，不是提示词里的「请尽快决定」。
     * 传空工具列表等同于普通调用，便于同一条链路在「没有工具」时降级成纯对话。</p>
     */
    public ChatTurn chatWithTools(List<Map<String, Object>> messages,
                                  List<Map<String, Object>> tools, int maxTokens,
                                  String forcedTool) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", props.model());
        body.put("messages", messages);
        body.put("temperature", 0);
        body.put("max_tokens", maxTokens);
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", forcedTool == null || forcedTool.isBlank()
                    ? "auto"
                    : Map.of("type", "function", "function", Map.of("name", forcedTool)));
        }
        return toTurn(post(body));
    }

    private Map<?, ?> post(Map<String, Object> body) {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new IllegalStateException("Missing API key: set TRIAGE_LLM_API_KEY");
        }
        RuntimeException last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                return client.post()
                        .uri("/chat/completions")
                        .header("Authorization", "Bearer " + props.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(Map.class);
            } catch (RuntimeException e) {
                last = e;
                sleep(500L * (attempt + 1));
            }
        }
        throw new IllegalStateException("LLM call failed: "
                + (last == null ? "unknown" : last.getMessage()), last);
    }

    @SuppressWarnings("unchecked")
    private String extractContent(Map<?, ?> resp) {
        if (resp == null) {
            throw new IllegalStateException("Empty response");
        }
        List<Map<String, Object>> choices = (List<Map<String, Object>>) resp.get("choices");
        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("No choices in response");
        }
        Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
        return String.valueOf(message.get("content"));
    }

    @SuppressWarnings("unchecked")
    private ChatTurn toTurn(Map<?, ?> resp) {
        if (resp == null) {
            throw new IllegalStateException("Empty response");
        }
        List<Map<String, Object>> choices = (List<Map<String, Object>>) resp.get("choices");
        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("No choices in response");
        }
        Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
        Object finish = choices.get(0).get("finish_reason");
        return new ChatTurn(message, finish == null ? "" : String.valueOf(finish));
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
