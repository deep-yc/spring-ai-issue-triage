package com.cqupt.triage.eval;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 评测集的一行。split_type_test_nonempty.jsonl 里带了单数列 label 和 created_at。 */
public record EvalItem(
        long number,
        String title,
        String body,
        String label,
        @JsonProperty("created_at") String createdAt
) {
    public EvalItem {
        title = title == null ? "" : title;
        body = body == null ? "" : body;
        label = label == null ? "" : label;
        createdAt = createdAt == null ? "" : createdAt;
    }

    public EvalItem(long number, String title, String body, String label) {
        this(number, title, body, label, "");
    }
}
