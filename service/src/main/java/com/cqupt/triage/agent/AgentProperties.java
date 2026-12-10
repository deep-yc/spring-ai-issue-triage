package com.cqupt.triage.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 相关配置。
 *
 * <p>{@code mode} 只有三种取值，默认 {@code cascade}：</p>
 * <ul>
 *   <li>{@code cascade} —— 先跑一次 one-shot，只有「拿不准」的样本才升级到 Agent
 *       （见 {@link EscalationPolicy}）。这是线上默认，成本可控；</li>
 *   <li>{@code always} —— 全部走 Agent，用于 A/B 对照；</li>
 *   <li>{@code off} —— 完全不进 Agent，退化成改造之前的行为。</li>
 * </ul>
 *
 * <p>{@code maxSteps} 与 {@code maxToolCalls} 是硬预算：模型不能靠自己「想停」来省钱，
 * 上限必须由服务端执行 —— 生产环境里 agent 失控最常见的原因不是模型笨，是没有刹车。</p>
 */
@ConfigurationProperties(prefix = "triage.agent")
public record AgentProperties(
        boolean enabled,
        String mode,
        int maxSteps,
        int maxToolCalls,
        int searchTopK,
        double duplicateTitleOverlap,
        String repo,
        String githubToken,
        int maxTokens
) {

    public static final String MODE_CASCADE = "cascade";
    public static final String MODE_ALWAYS = "always";
    public static final String MODE_OFF = "off";

    public AgentProperties {
        mode = (mode == null || mode.isBlank()) ? MODE_CASCADE : mode.trim().toLowerCase();
        maxSteps = maxSteps <= 0 ? 4 : maxSteps;
        maxToolCalls = maxToolCalls <= 0 ? 6 : maxToolCalls;
        searchTopK = searchTopK <= 0 ? 5 : searchTopK;
        // 0.45 是「标题词汇过半重合」的近似：再低会把同模块的不同 bug 也当重复
        duplicateTitleOverlap = duplicateTitleOverlap <= 0 ? 0.45 : duplicateTitleOverlap;
        repo = (repo == null || repo.isBlank()) ? "spring-projects/spring-ai" : repo.trim();
        githubToken = githubToken == null ? "" : githubToken.trim();
        maxTokens = maxTokens <= 0 ? 512 : maxTokens;
    }

    public boolean agentEnabled() {
        return enabled && !MODE_OFF.equals(mode);
    }

    public boolean alwaysEscalate() {
        return MODE_ALWAYS.equals(mode);
    }

    public boolean githubEnabled() {
        return !githubToken.isEmpty();
    }
}
