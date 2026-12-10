package com.cqupt.triage.agent;

import java.util.List;

/**
 * 一次 Agent 运行的完整结果。
 *
 * <p>{@code stopReason} 是给评测用的：{@code decided} 和 {@code max_steps} 的
 * 平均步数、工具调用成功率完全不同，混在一起算就把两种失败抹平了。</p>
 */
public record AgentRun(
        AgentDecision decision,
        List<AgentStep> steps,
        String stopReason,
        int toolCalls,
        long elapsedMs
) {

    public static final String DECIDED = "decided";
    public static final String MAX_STEPS = "max_steps";
    public static final String NO_TOOL_CALL = "no_tool_call";
    public static final String DEGRADED = "degraded";

    public AgentRun {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    /** 成功的工具调用数（失败的只留痕，不算数）。 */
    public long okToolCalls() {
        return steps.stream().filter(s -> !s.error()).count();
    }
}
