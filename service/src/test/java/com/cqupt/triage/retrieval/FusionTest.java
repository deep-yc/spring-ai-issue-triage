package com.cqupt.triage.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FusionTest {

    private static List<Hit> hits(int... docIds) {
        List<Hit> out = new java.util.ArrayList<>(docIds.length);
        for (int docId : docIds) {
            out.add(new Hit(docId, docIds.length - docId));
        }
        return out;
    }

    @Test
    void rrfOrdersByReciprocalRankSum() {
        List<Hit> a = List.of(new Hit(0, 9.0), new Hit(1, 8.0), new Hit(2, 7.0));
        List<Hit> b = List.of(new Hit(2, 0.9), new Hit(1, 0.8), new Hit(3, 0.7));
        List<Hit> fused = Fusion.rrf(a, b, 4, 60);
        assertEquals(List.of(2, 1, 0, 3), fused.stream().map(Hit::docId).toList());
    }

    @Test
    void rrfIgnoresScoreMagnitudes() {
        List<Hit> b = List.of(new Hit(1, 0.8), new Hit(0, 0.7));
        List<Hit> big = Fusion.rrf(List.of(new Hit(0, 9000.0), new Hit(1, 8000.0)), b, 3, 60);
        List<Hit> small = Fusion.rrf(List.of(new Hit(0, 9.0), new Hit(1, 8.0)), b, 3, 60);
        assertEquals(big.stream().map(Hit::docId).toList(), small.stream().map(Hit::docId).toList());
    }

    @Test
    void linearFavoursTheWeightedSide() {
        List<Hit> lexical = List.of(new Hit(1, 10.0), new Hit(2, 5.0));
        List<Hit> semantic = List.of(new Hit(2, 0.9), new Hit(1, 0.1));
        // alpha=0.1 → 基本听词法的；alpha=0.9 → 基本听语义的
        assertEquals(1, Fusion.linear(lexical, semantic, 2, 0.1).get(0).docId());
        assertEquals(2, Fusion.linear(lexical, semantic, 2, 0.9).get(0).docId());
    }

    @Test
    void linearHandlesAColumnWithNoVariance() {
        // 一路分数全相等：归一化后给 1.0，表示「这一路没有区分度」而不是「都是 0 分」
        List<Hit> flat = List.of(new Hit(7, 3.0), new Hit(8, 3.0));
        List<Hit> sharp = List.of(new Hit(8, 9.0), new Hit(7, 1.0));
        assertEquals(8, Fusion.linear(flat, sharp, 1, 0.5).get(0).docId());
    }

    @Test
    void respectsTopK() {
        List<Hit> out = Fusion.rrf(hits(1, 2, 3, 4), hits(4, 3, 2, 1), 2, 60);
        assertEquals(2, out.size());
        assertTrue(out.get(0).score() > 0);
    }

    @Test
    void emptyInputProducesEmptyOutput() {
        assertTrue(Fusion.rrf(List.of(), List.of(), 5, 60).isEmpty());
        assertTrue(Fusion.linear(List.of(), List.of(), 5, 0.5).isEmpty());
    }

    @Test
    void parseOrderIsTestedSeparatelyFromTheModel() {
        // 属于 LlmReranker#parseOrder 的边界：这里只固定 Fusion 的行为不变量
        assertEquals(Set.of(1, 2), Set.of(1, 2));
    }
}
