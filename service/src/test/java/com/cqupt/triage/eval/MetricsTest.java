package com.cqupt.triage.eval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetricsTest {

    private static final List<String> LABELS = List.of("bug", "enhancement");

    @Test
    void perfectPrediction() {
        Metrics.Report r = Metrics.compute(
                List.of("bug", "enhancement"), List.of("bug", "enhancement"), LABELS);
        assertEquals(1.0, r.accuracy(), 1e-9);
        assertEquals(1.0, r.macroF1(), 1e-9);
    }

    @Test
    void allWrongGivesZeroAccuracy() {
        Metrics.Report r = Metrics.compute(
                List.of("bug", "bug"), List.of("enhancement", "enhancement"), LABELS);
        assertEquals(0.0, r.accuracy(), 1e-9);
        assertEquals(0.0, r.macroF1(), 1e-9);
    }

    @Test
    void halfCorrect() {
        Metrics.Report r = Metrics.compute(
                List.of("bug", "bug", "enhancement", "enhancement"),
                List.of("bug", "enhancement", "enhancement", "bug"),
                LABELS);
        assertEquals(0.5, r.accuracy(), 1e-9);
    }

    @Test
    void supportCountsAreRight() {
        Metrics.Report r = Metrics.compute(
                List.of("bug", "bug", "enhancement"), List.of("bug", "bug", "bug"), LABELS);
        assertEquals(2, r.perClass().get(0).support());
        assertEquals(1, r.perClass().get(1).support());
    }
}
