package com.cqupt.triage.retrieval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Bm25IndexTest {

    private List<Issue> corpus() {
        return List.of(
                new Issue(1, "Ollama chat model read timeout",
                        "When calling ollama the request times out after 60 seconds", "2025-01-01", List.of("bug")),
                new Issue(2, "PgVectorStore throws NPE on empty filter",
                        "vector store similarity search fails with NullPointerException", "2025-02-01", List.of("bug")),
                new Issue(3, "Add support for Mistral moderation",
                        "please add moderation api support for mistral", "2025-03-01", List.of("enhancement"))
        );
    }

    @Test
    void findsTheRelevantDocumentFirst() {
        Bm25Index index = new Bm25Index(corpus());
        List<SimilarIssue> hits = index.search("ollama request timeout", 3);
        assertFalse(hits.isEmpty());
        assertEquals(1L, hits.get(0).number());
    }

    @Test
    void respectsTopK() {
        Bm25Index index = new Bm25Index(corpus());
        assertTrue(index.search("vector store", 1).size() <= 1);
    }

    @Test
    void timeTruncatedSearchExcludesLaterDocs() {
        Bm25Index index = new Bm25Index(corpus());
        int before = index.countBefore("2025-02-15");
        assertEquals(2, before);
        List<SimilarIssue> hits = index.search("moderation", 3, before);
        // 3 号文档在 asOf 之后，不该被检索到
        assertTrue(hits.stream().noneMatch(h -> h.number() == 3L));
    }

    @Test
    void zeroWindowMeansNothingNotUnlimited() {
        Bm25Index index = new Bm25Index(corpus());
        assertTrue(index.rank("ollama", 3, 0).isEmpty());
        assertFalse(index.rank("ollama", 3, -1).isEmpty());
    }

    @Test
    void emptyQueryReturnsNothing() {
        Bm25Index index = new Bm25Index(corpus());
        assertTrue(index.search("", 5).isEmpty());
    }
}
