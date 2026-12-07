package com.cqupt.triage.config;

import com.cqupt.triage.domain.Label;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 分诊结果缓存。
 *
 * <p>按 (title, body) 做键，避免重复内容反复调模型。命中率是真实运维时最省钱的一项。</p>
 */
@Configuration
public class CacheConfig {

    @Bean
    public Cache<String, Label> labelCache() {
        return Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(Duration.ofHours(6))
                .recordStats()
                .build();
    }
}
