package com.cqupt.triage.eval;

/** 评测集的一行。split_type_test_nonempty.jsonl 里带了单数列 label。 */
public record EvalItem(long number, String title, String body, String label) {
    public EvalItem {
        title = title == null ? "" : title;
        body = body == null ? "" : body;
        label = label == null ? "" : label;
    }
}
