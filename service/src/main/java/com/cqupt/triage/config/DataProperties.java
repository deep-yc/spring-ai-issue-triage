package com.cqupt.triage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 数据文件路径。默认假设从 service/ 目录启动。 */
@ConfigurationProperties(prefix = "triage.data")
public record DataProperties(
        String issuesPath,
        String fewshotPath,
        String evalPath
) {
    public DataProperties {
        issuesPath = (issuesPath == null || issuesPath.isBlank()) ? "../data/issues.jsonl" : issuesPath;
        fewshotPath = (fewshotPath == null || fewshotPath.isBlank()) ? "../data/fewshot_v1.jsonl" : fewshotPath;
        evalPath = (evalPath == null || evalPath.isBlank())
                ? "../data/split_type_test_nonempty.jsonl" : evalPath;
    }
}
