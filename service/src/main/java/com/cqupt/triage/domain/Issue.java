package com.cqupt.triage.domain;

import java.util.List;

/** 一条 issue。字段名与 Python 侧 data/*.jsonl 保持一致。 */
public record Issue(
        long number,
        String title,
        String body,
        String createdAt,
        List<String> labels
) {
    public Issue {
        title = title == null ? "" : title;
        body = body == null ? "" : body;
        createdAt = createdAt == null ? "" : createdAt;
        labels = labels == null ? List.of() : List.copyOf(labels);
    }

    public boolean hasLabels() {
        return !labels.isEmpty();
    }

    public String text() {
        return title + "\n" + (body.length() > 2000 ? body.substring(0, 2000) : body);
    }
}
