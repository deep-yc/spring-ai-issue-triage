package com.cqupt.triage.web;

import com.cqupt.triage.domain.SimilarIssue;

import java.util.List;

public record TriageResponse(
        String label,
        List<SimilarIssue> similar,
        long latencyMs,
        boolean cacheHit
) {
}
