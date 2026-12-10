package com.cqupt.triage.retrieval;

import com.cqupt.triage.config.RetrievalProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 融合与降级。检索是这套系统里最该被测的一段，而它最容易因为依赖外部接口没人测 ——
 * 所以向量化被抽成 {@link QueryEmbedder}，测试里给假实现，不联网。
 */
class HybridRetrieverTest {

    private List<Issue> corpus() {
        return List.of(
                new Issue(1, "Ollama chat model read timeout",
                        "when calling ollama the request times out", "2025-01-01", List.of("bug")),
                new Issue(2, "PgVectorStore throws NPE on empty filter",
                        "vector store similarity search fails", "2025-02-01", List.of("bug")),
                new Issue(3, "Add support for Mistral moderation",
                        "please add moderation api support for mistral", "2025-03-01", List.of("enhancement"))
        );
    }

    private RetrievalProperties props() {
        return new RetrievalProperties(null, null, "test-key", null, 50, 60, 5, true, null, 0);
    }

    /** 固定返回 e2 方向：稠密那一路偏爱 2 号文档（{0,1,0}）。 */
    private QueryEmbedder fixedEmbedder(boolean available) {
        return new QueryEmbedder() {
            @Override
            public boolean available() {
                return available;
            }

            @Override
            public float[] embed(String text) {
                if (!available) {
                    throw new IllegalStateException("no key");
                }
                return new float[]{0f, 1f, 0f};
            }

            @Override
            public String model() {
                return "fake";
            }
        };
    }

    private HybridRetriever retriever(boolean embedAvailable) {
        Bm25Index bm25 = new Bm25Index(corpus());
        DenseIndex dense = new DenseIndex(new float[][]{
                {1f, 0f, 0f},
                {0f, 1f, 0f},
                {0f, 0f, 1f}
        });
        return new HybridRetriever(bm25, dense, fixedEmbedder(embedAvailable), props());
    }

    @Test
    void searchExcludingDropsTheTargetItself() {
        HybridRetriever r = retriever(false);
        List<SimilarIssue> all = r.search("Ollama chat model read timeout", "Ollama chat model read timeout", 3, -1);
        assertEquals(1, all.get(0).number(), "不排除时 top-1 就是它自己 —— 评测集不做排除就会这样");

        // 这个 query 同时命中 1 号和 2 号，排除 1 号后应该还有命中
        List<SimilarIssue> excluding = r.searchExcluding(
                "ollama timeout vector store", "ollama timeout vector store", 3, java.util.Set.of(1L));
        assertFalse(excluding.stream().anyMatch(s -> s.number() == 1), "自己必须被排除");
        assertFalse(excluding.isEmpty(), "还有其他匹配文档时不该返回空");
    }

    @Test
    void reportsModeHonestly() {
        assertEquals(HybridRetriever.Mode.HYBRID, retriever(true).mode());
        assertEquals(HybridRetriever.Mode.BM25, retriever(false).mode());
    }

    @Test
    void degradationKeepsBm25OrderWhenEmbeddingFails() {
        HybridRetriever r = retriever(false);
        List<SimilarIssue> hits = r.search("ollama timeout", 3);
        assertEquals(1L, hits.get(0).number());
    }

    @Test
    void hybridCanSurfaceADocThatLexicalMisses() {
        // query 里没有任何词面命中 2 号文档，但稠密那一路会把它排上来
        HybridRetriever r = retriever(true);
        List<SimilarIssue> hits = r.search("zzzz unknown words", 3);
        assertFalse(hits.isEmpty());
        assertTrue(hits.stream().anyMatch(h -> h.number() == 2L),
                "融合后应至少包含稠密给出的候选：" + hits);
    }

    @Test
    void fusionStrategyIsConfigurable() {
        // α=0.1 ≈ 只听词法，α=0.9 ≈ 只听语义。假向量固定指向 2 号文档的方向
        List<Issue> docs = corpus();
        Bm25Index bm25 = new Bm25Index(docs);
        DenseIndex dense = new DenseIndex(new float[][]{
                {1f, 0f, 0f}, {0f, 1f, 0f}, {0f, 0f, 1f}});
        QueryEmbedder towardSecond = new QueryEmbedder() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public float[] embed(String text) {
                return new float[]{0f, 1f, 0f};
            }

            @Override
            public String model() {
                return "fake";
            }
        };
        HybridRetriever lexicalish = new HybridRetriever(bm25, dense, towardSecond,
                new RetrievalProperties(null, null, "k", null, 50, 60, 5, true, "linear", 0.1));
        HybridRetriever semanticish = new HybridRetriever(bm25, dense, towardSecond,
                new RetrievalProperties(null, null, "k", null, 50, 60, 5, true, "linear", 0.9));

        assertEquals(1L, lexicalish.search("ollama timeout", 1).get(0).number());
        assertEquals(2L, semanticish.search("ollama timeout", 1).get(0).number());
    }

    @Test
    void rrfRemainsAvailableAsAnOption() {
        HybridRetriever r = new HybridRetriever(new Bm25Index(corpus()),
                new DenseIndex(new float[][]{{1f, 0f, 0f}, {0f, 1f, 0f}, {0f, 0f, 1f}}),
                fixedEmbedder(true),
                new RetrievalProperties(null, null, "k", null, 50, 60, 5, true, "rrf", 0.5));
        assertFalse(r.rank("ollama timeout", 3, -1).isEmpty());
    }

    @Test
    void rrfOrdersByReciprocalRankSum() {
        List<Hit> a = List.of(new Hit(0, 9.0), new Hit(1, 8.0), new Hit(2, 7.0));
        List<Hit> b = List.of(new Hit(2, 0.9), new Hit(1, 0.8), new Hit(3, 0.7));
        List<Hit> fused = HybridRetriever.rrf(a, b, 4, 60);
        assertEquals(List.of(2, 1, 0, 3),
                fused.stream().map(Hit::docId).toList());
    }

    @Test
    void rrfIgnoresScoreMagnitudes() {
        // 把 BM25 的分数放大 1000 倍，融合顺序不该变 —— 只用名次，不用分数
        List<Hit> a = List.of(new Hit(0, 9000.0), new Hit(1, 8000.0));
        List<Hit> b = List.of(new Hit(1, 0.8), new Hit(0, 0.7));
        List<Hit> big = HybridRetriever.rrf(a, b, 3, 60);
        List<Hit> small = HybridRetriever.rrf(
                List.of(new Hit(0, 9.0), new Hit(1, 8.0)), b, 3, 60);
        assertEquals(big.stream().map(Hit::docId).toList(),
                small.stream().map(Hit::docId).toList());
    }
}
