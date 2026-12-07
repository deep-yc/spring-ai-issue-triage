package com.cqupt.triage.retrieval;

import com.cqupt.triage.config.RetrievalProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 查 query 侧向量：任意 OpenAI 兼容的 {@code /embeddings} 端点（默认 DashScope 的 text-embedding-v4）。
 *
 * <p>文档侧向量是离线算好的，服务启动时直接读缓存 —— 每次检索只为这一条 query 花钱。
 * 返回值做 L2 归一化，之后点积即余弦。</p>
 *
 * <p>没有配 key 时 {@link #available()} 返回 false，上层自动退回纯 BM25，不抛异常。</p>
 */
@Component
public class EmbeddingClient implements QueryEmbedder {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingClient.class);

    /** 与 Python 侧一致：单条文本最多送 6000 字符。 */
    private static final int MAX_INPUT_CHARS = 6000;

    private final RestClient client;
    private final RetrievalProperties props;
    private final Cache<String, float[]> cache = Caffeine.newBuilder()
            .maximumSize(20_000)
            .expireAfterWrite(Duration.ofHours(12))
            .build();

    public EmbeddingClient(RetrievalProperties props) {
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(props.timeoutSeconds()));
        this.client = RestClient.builder()
                .baseUrl(props.embBaseUrl())
                .requestFactory(factory)
                .build();
    }

    @Override
    public boolean available() {
        return props.semanticReady();
    }

    @Override
    public String model() {
        return props.embModel();
    }

    /** 取一条文本的向量；调用失败抛 {@link IllegalStateException}，由上层决定降级。 */
    @Override
    public float[] embed(String text) {
        if (!available()) {
            throw new IllegalStateException("未配置 embedding key（triage.retrieval.emb-api-key）");
        }
        String input = clip(text);
        String key = props.embModel() + "\u0000" + input;
        float[] cached = cache.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        float[] vec = normalize(request(input));
        cache.put(key, vec);
        return vec;
    }

    private float[] request(String input) {
        Map<String, Object> body = Map.of("model", props.embModel(), "input", List.of(input));
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                Map<?, ?> resp = client.post()
                        .uri("/embeddings")
                        .header("Authorization", "Bearer " + props.embApiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(Map.class);
                return extract(resp);
            } catch (RuntimeException e) {
                last = e;
                sleep(400L * (attempt + 1));
            }
        }
        throw new IllegalStateException("embedding 调用失败: "
                + (last == null ? "unknown" : last.getMessage()), last);
    }

    @SuppressWarnings("unchecked")
    private float[] extract(Map<?, ?> resp) {
        if (resp == null) {
            throw new IllegalStateException("embedding 响应为空");
        }
        List<Map<String, Object>> data = (List<Map<String, Object>>) resp.get("data");
        if (data == null || data.isEmpty()) {
            throw new IllegalStateException("embedding 响应没有 data");
        }
        List<Number> vec = (List<Number>) data.get(0).get("embedding");
        if (vec == null || vec.isEmpty()) {
            throw new IllegalStateException("embedding 响应没有问题向量");
        }
        float[] out = new float[vec.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = vec.get(i).floatValue();
        }
        return out;
    }

    private String clip(String text) {
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) {
            return "(empty)";
        }
        return t.length() <= MAX_INPUT_CHARS ? t : t.substring(0, MAX_INPUT_CHARS);
    }

    static float[] normalize(float[] v) {
        double sum = 0;
        for (float x : v) {
            sum += (double) x * x;
        }
        double norm = Math.sqrt(sum);
        if (norm == 0) {
            return v.clone();
        }
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = (float) (v[i] / norm);
        }
        return out;
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log.debug("embedding 重试前等待 {} ms", millis);
    }
}
