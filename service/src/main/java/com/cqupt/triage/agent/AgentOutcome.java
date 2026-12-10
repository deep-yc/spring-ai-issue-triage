package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Label;

/**
 * 一次「闸门 + Agent」的判定结果，不含落库。
 *
 * <p>抽出来是为了让端点和评测走同一条链：`AgentTriageService.triage()` 负责落库，
 * 评测只关心判定本身。两边如果各写一份「怎么合并 one-shot 与 Agent 结论」的逻辑，
 * 迟早会出现「评测算的」和「线上跑的」不是一回事 —— 这个项目已经吃过一次口径对不上的亏。</p>
 */
public record AgentOutcome(
        boolean escalated,
        String reason,
        AgentDecision decision,
        AgentRun run,
        Label label
) {

    public AgentOutcome {
        reason = reason == null ? "" : reason;
        decision = decision == null ? AgentDecision.none() : decision;
    }

    /** 没升级时的空结果：标签沿用 one-shot。 */
    public static AgentOutcome notEscalated(String reason, Label oneShot) {
        return new AgentOutcome(false, reason, AgentDecision.none(), null, oneShot);
    }
}
