package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Label;

import java.util.List;

/**
 * Agent 的最终判决。
 *
 * <p>和 {@link Label} 的区别：标签只有四类，判决还带「对谁重复」「凭什么」「回什么」。
 * 没有 evidence 的判决在评测里算无效 —— 这是刻意设计的：模型说「是重复」但指不出证据，
 * 维护者没有理由信它。</p>
 */
public record AgentDecision(
        Label label,
        TriageAction action,
        long duplicateOf,
        List<String> evidence,
        String replyDraft
) {

    public AgentDecision {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        replyDraft = replyDraft == null ? "" : replyDraft;
    }

    public static AgentDecision none() {
        return new AgentDecision(Label.UNKNOWN, TriageAction.UNKNOWN, 0L, List.of(), "");
    }

    /** 判决是否可用：至少要有标签或动作，且给出过证据。 */
    public boolean usable() {
        return (label != Label.UNKNOWN || action != TriageAction.UNKNOWN) && !evidence.isEmpty();
    }

    /** 判成重复却没给编号，等于没判 —— 评测里单独计一类错误。 */
    public boolean duplicateWithoutTarget() {
        return action == TriageAction.CLOSE_DUPLICATE && duplicateOf <= 0;
    }
}
