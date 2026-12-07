package com.cqupt.triage.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 重排最容易出错的不是打分，是「解析模型输出」和「失败时别把检索搞挂」。
 * 这里只测这两件事，网络调用交给评测 runner。
 */
class LlmRerankerTest {

    @Test
    void parsesNumbersFromOrderArray() {
        List<Long> order = LlmReranker.parseOrder(
                "{\"order\": [6169, 6930, 42]}", Set.of(6169L, 6930L, 42L, 7L));
        assertEquals(List.of(6169L, 6930L, 42L), order);
    }

    @Test
    void toleratesMarkdownFenceAndProse() {
        List<Long> order = LlmReranker.parseOrder(
                "Sure! ```json\n{\"order\": [\"#6930\", 6169]}\n```", Set.of(6169L, 6930L));
        assertEquals(List.of(6930L, 6169L), order);
    }

    @Test
    void dropsNumbersThatAreNotCandidates() {
        // 模型常见的毛病：把「spring-ai 1.x」里的 1 也吐出来
        List<Long> order = LlmReranker.parseOrder("{\"order\": [6169, 1, 2024]}", Set.of(6169L));
        assertEquals(List.of(6169L), order);
    }

    @Test
    void deduplicates() {
        List<Long> order = LlmReranker.parseOrder("{\"order\": [7, 7, 8]}", Set.of(7L, 8L));
        assertEquals(List.of(7L, 8L), order);
    }

    @Test
    void emptyOrGarbageOutputYieldsNoOrder() {
        assertTrue(LlmReranker.parseOrder("", Set.of(1L)).isEmpty());
        assertTrue(LlmReranker.parseOrder(null, Set.of(1L)).isEmpty());
        assertTrue(LlmReranker.parseOrder("I cannot help with that.", Set.of(1L)).isEmpty());
    }

    @Test
    void fallsBackToWholeTextWhenNoOrderKey() {
        List<Long> order = LlmReranker.parseOrder("[42, 6169]", Set.of(42L, 6169L));
        assertEquals(List.of(42L, 6169L), order);
    }
}
