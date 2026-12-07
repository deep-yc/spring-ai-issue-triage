package com.cqupt.triage.domain;

import java.util.List;

/** 一次分诊的结果。 */
public record TriageResult(
        Label label,
        List<SimilarIssue> similar,
        long latencyMs,
        boolean cacheHit
) {
}
