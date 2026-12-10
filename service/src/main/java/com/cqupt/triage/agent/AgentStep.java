package com.cqupt.triage.agent;

/**
 * 一次工具调用留下的痕迹。
 *
 * <p>落库、回放、评测都靠它：模型说「我查过了」不算，trace 里得有一条。
 * {@code error=true} 的步骤不计入「有效工具调用」，避免用失败调用把步数刷上去。</p>
 */
public record AgentStep(
        int step,
        String tool,
        String args,
        String result,
        long latencyMs,
        boolean error
) {
}
