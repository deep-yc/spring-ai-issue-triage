package com.cqupt.triage.service;

import com.cqupt.triage.config.LlmProperties;
import com.cqupt.triage.config.RetrievalProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.cqupt.triage.retrieval.Bm25Index;
import com.cqupt.triage.retrieval.DenseIndex;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
import com.cqupt.triage.retrieval.QueryEmbedder;
import com.cqupt.triage.repository.TriageRecordRepository;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 分诊编排的单元测试：不打网络、不碰数据库。
 *
 * <p>覆盖三件容易被 CI 漏掉的事：</p>
 * <ol>
 *   <li>few-shot 示例渲染出来的是真标签（不是 {@code unknown}）—— 这个 bug 真实发生过；</li>
 *   <li>{@code few-shot-mode} 开关真的改变示例来源；</li>
 *   <li>近邻不足时整段退回静态示例，而不是混着用。</li>
 * </ol>
 */
class TriageServiceTest {

    private LlmClient llm;
    private IssueStore store;
    private TriageRecordWriter writer;
    private TriageRecordRepository repository;
    private HybridRetriever retriever;
    private Cache<String, Label> cache;

    private final List<Issue> staticShots = List.of(
            new Issue(1, "Ollama read timeout", "request times out", "2025-01-01", List.of(), "bug"),
            new Issue(2, "Add Voyage embedding", "please support voyage", "2025-01-02", List.of(), "enhancement")
    );

    @BeforeEach
    void setUp() {
        llm = mock(LlmClient.class);
        store = mock(IssueStore.class);
        writer = mock(TriageRecordWriter.class);
        repository = mock(TriageRecordRepository.class);
        cache = Caffeine.newBuilder().maximumSize(100).build();

        given(store.fewShot()).willReturn(staticShots);
        given(llm.chat(any())).willReturn("{\"label\": \"bug\"}");

        List<Issue> corpus = List.of(
                new Issue(1, "Ollama read timeout", "request times out", "2025-01-01", List.of(), "bug"),
                new Issue(2, "Add Voyage embedding", "please support voyage", "2025-01-02", List.of(), "enhancement"),
                new Issue(3, "Ollama client hangs forever", "ollama request hangs", "2025-01-03", List.of(), "bug"),
                new Issue(4, "Ollama streaming timeout", "ollama stream times out", "2025-01-04", List.of(), "question"),
                new Issue(5, "Unlabelled ollama report", "ollama something", "2025-01-05", List.of())
        );
        DenseIndex dense = new DenseIndex(new float[][]{
                {1f, 0f, 0f}, {0f, 1f, 0f}, {1f, 0f, 0f}, {0.7f, 0f, 0.7f}, {1f, 0f, 0f}
        });
        QueryEmbedder embedder = new QueryEmbedder() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public float[] embed(String text) {
                return new float[]{1f, 0f, 0f};
            }

            @Override
            public String model() {
                return "fake";
            }
        };
        retriever = new HybridRetriever(new Bm25Index(corpus), dense, embedder,
                new RetrievalProperties(null, null, "k", null, 20, 60, 5, true, null, 0));
    }

    private TriageService service(String fewShotMode) {
        return service(fewShotMode, retriever);
    }

    private TriageService service(String fewShotMode, HybridRetriever r) {
        LlmProperties props = new LlmProperties(null, "k", null, 5, 64, fewShotMode, 2);
        return new TriageService(llm, new PromptBuilder(), r, store, cache, writer, repository, props);
    }

    /** 关掉语义那一路：此时只有词法能给出近邻，凑不齐就该退回静态示例。 */
    private HybridRetriever lexicalOnly() {
        QueryEmbedder off = new QueryEmbedder() {
            @Override
            public boolean available() {
                return false;
            }

            @Override
            public float[] embed(String text) {
                throw new IllegalStateException("no key");
            }

            @Override
            public String model() {
                return "off";
            }
        };
        DenseIndex dense = new DenseIndex(new float[][]{{1f, 0f, 0f}});
        return new HybridRetriever(new Bm25Index(List.of(
                new Issue(1, "Ollama read timeout", "request times out", "2025-01-01", List.of(), "bug"),
                new Issue(2, "Add Voyage embedding", "please support voyage", "2025-01-02", List.of(), "enhancement")
        )), dense, off, new RetrievalProperties(null, null, "k", null, 20, 60, 5, true, null, 0));
    }

    @SuppressWarnings("unchecked")
    private String promptSent() {
        ArgumentCaptor<List<Map<String, String>>> captor = ArgumentCaptor.forClass(List.class);
        verify(llm).chat(captor.capture());
        return captor.getValue().get(1).get("content");
    }

    @Test
    void staticModeRendersRealLabels() {
        service("static").triage(999, "Ollama timeout", "hang");
        String prompt = promptSent();
        assertTrue(prompt.contains("Answer: {\"label\": \"bug\"}"), prompt);
        assertTrue(prompt.contains("Answer: {\"label\": \"enhancement\"}"), prompt);
        assertFalse(prompt.contains("\"unknown\""), "示例不该再渲染成 unknown");
    }

    @Test
    void retrievedModePullsLabeledNeighbours() {
        TriageResult r = service("retrieved").triage(999, "Ollama request timeout", "hangs forever");
        String prompt = promptSent();
        // 近邻里应该有 3 号（Ollama client hangs）或 4 号（Ollama streaming timeout）
        assertTrue(prompt.contains("### Issue #3") || prompt.contains("### Issue #4"), prompt);
        assertFalse(prompt.contains("### Issue #5"), "无标签的近邻不能当示例");
        assertEquals(Label.BUG, r.label());
    }

    @Test
    void fallsBackToStaticWhenNeighboursAreInsufficient() {
        // 关掉语义那一路、query 又没有词面命中 → 近邻一条都没有 → 整段退回静态示例
        service("retrieved", lexicalOnly()).triage(999, "zzzz", "qqqq");
        String prompt = promptSent();
        assertTrue(prompt.contains("### Issue #1") && prompt.contains("### Issue #2"), prompt);
        assertFalse(prompt.contains("### Issue #3"), prompt);
    }

    @Test
    void hybridModeKeepsStaticShotsAndAppendsNeighbours() {
        service("hybrid").triage(999, "Ollama request timeout", "hangs forever");
        String prompt = promptSent();
        assertTrue(prompt.contains("### Issue #1"), prompt);
        assertTrue(prompt.contains("### Issue #3") || prompt.contains("### Issue #4"), prompt);
    }

    @Test
    void cacheHitSkipsTheModel() {
        TriageService s = service("static");
        TriageResult first = s.triage(1, "same title", "same body");
        TriageResult second = s.triage(1, "same title", "same body");
        assertFalse(first.cacheHit());
        assertTrue(second.cacheHit());
        verify(llm, times(1)).chat(any());
    }
}
