package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;

import java.util.List;

/**
 * 级联分诊的最终结果：一次 one-shot 的结论 + （可能发生过的一次）Agent 运行。
 *
 * <p>{@code escalated=false} 时 {@code action/evidence/steps} 都为空，
 * 前端可以直接把它当老的 /api/triage 用；升级过则能看到整条 trace。</p>
 */
public record AgentTriageResult(
        boolean escalated,
        String escalationReason,
        Label oneShotLabel,
        Label label,
        TriageAction action,
        long duplicateOf,
        List<String> evidence,
        String replyDraft,
        String stopReason,
        List<AgentStep> steps,
        int toolCalls,
        long latencyMs,
        boolean cacheHit,
        List<SimilarIssue> similar
) {

    public AgentTriageResult {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        steps = steps == null ? List.of() : List.copyOf(steps);
        similar = similar == null ? List.of() : List.copyOf(similar);
        escalationReason = escalationReason == null ? "" : escalationReason;
        stopReason = stopReason == null ? "" : stopReason;
        replyDraft = replyDraft == null ? "" : replyDraft;
    }
}
