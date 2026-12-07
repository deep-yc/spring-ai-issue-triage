package com.cqupt.triage.eval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 统计口径被测过，报告里的数字才不是黑箱。 */
class AugEvalRunnerTest {

    @Test
    void macroF1IsOneForPerfectPrediction() {
        List<String> gold = List.of("bug", "bug", "question", "documentation");
        assertEquals(1.0, AugEvalRunner.macroF1(gold, gold), 1e-9);
        assertEquals(1.0, AugEvalRunner.accuracy(gold, gold), 1e-9);
    }

    @Test
    void macroF1PenalisesTheRareClass() {
        // 4 条里错 1 条 rare 类：accuracy 0.75，但 macro-F1 明显更低 —— 这正是要报 macro 的原因
        List<String> gold = List.of("bug", "bug", "bug", "question");
        List<String> pred = List.of("bug", "bug", "bug", "bug");
        assertEquals(0.75, AugEvalRunner.accuracy(gold, pred), 1e-9);
        assertTrue(AugEvalRunner.macroF1(gold, pred) < 0.75);
    }

    @Test
    void mcnemarMatchesKnownExample() {
        // 9:0 的完全一边倒：2 * 2^-9 = 0.00390625，与 reports/compare_test_v1_vs_v2.md 的 p 值一致
        assertEquals(0.00390625, AugEvalRunner.mcnemarExact(9, 0), 1e-9);
        assertEquals(1.0, AugEvalRunner.mcnemarExact(0, 0), 1e-9);
        // 对称性
        assertEquals(AugEvalRunner.mcnemarExact(3, 7), AugEvalRunner.mcnemarExact(7, 3), 1e-12);
    }

    @Test
    void mcnemarIsNotSignificantForBalancedDisagreement() {
        assertTrue(AugEvalRunner.mcnemarExact(5, 5) > 0.05);
    }
}
