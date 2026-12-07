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
        int maxTokens
) {
    public LlmProperties {
        baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "https://api.deepseek.com/v1" : baseUrl;
        model = (model == null || model.isBlank()) ? "deepseek-chat" : model;
        timeoutSeconds = timeoutSeconds <= 0 ? 60 : timeoutSeconds;
        maxTokens = maxTokens <= 0 ? 64 : maxTokens;
    }
}
