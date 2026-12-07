package com.cqupt.triage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LLM 连接配置。默认指向 DeepSeek 的 OpenAI 兼容端点。
 *
 * <p>apiKey 从环境变量注入，不写进配置文件。</p>
 */
@ConfigurationProperties(prefix = "triage.llm")
public record LlmProperties(
        String baseUrl,
        String apiKey,
        String model,
        int timeoutSeconds,
        int maxTokens,
        String fewShotMode,
        int retrievedShots
) {
    public LlmProperties {
        baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "https://api.deepseek.com/v1" : baseUrl;
        model = (model == null || model.isBlank()) ? "deepseek-chat" : model;
        timeoutSeconds = timeoutSeconds <= 0 ? 60 : timeoutSeconds;
        maxTokens = maxTokens <= 0 ? 64 : maxTokens;
        // 默认 static：A/B 实验里检索示例没有打赢静态 12-shot（reports/aug_prompt.md），
        // 默认值跟着证据走，不跟着「听起来更先进」走
        fewShotMode = (fewShotMode == null || fewShotMode.isBlank()) ? "static" : fewShotMode;
        retrievedShots = retrievedShots <= 0 ? 3 : retrievedShots;
    }
}
