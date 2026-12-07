package com.cqupt.triage.llm;

import com.cqupt.triage.config.LlmProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** 调用任意 OpenAI 兼容的 /chat/completions 端点。 */
@Component
public class LlmClient {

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
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new IllegalStateException("Missing API key: set TRIAGE_LLM_API_KEY");
        }
        Map<String, Object> body = Map.of(
                "model", props.model(),
                "messages", messages,
                "temperature", 0,
                "max_tokens", maxTokens
        );

        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                Map<?, ?> resp = client.post()
                        .uri("/chat/completions")
                        .header("Authorization", "Bearer " + props.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(Map.class);
                return extractContent(resp);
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

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
