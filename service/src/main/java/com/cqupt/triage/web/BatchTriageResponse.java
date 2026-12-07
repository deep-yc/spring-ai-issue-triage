package com.cqupt.triage.web;

import java.util.List;

/** 批量分诊结果。单条失败不影响其它条，失败信息放在 error 里。 */
public record BatchTriageResponse(
        int total,
        int ok,
        int failed,
        long elapsedMs,
        List<Item> results
) {
    public record Item(
            String title,
            String label,
            long latencyMs,
            boolean cacheHit,
            String error
    ) {
    }
}
