package com.cqupt.triage.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 一条 issue。字段名与 Python 侧 data/*.jsonl 保持一致。
 *
 * <p>两个字段名陷阱，都真实踩过：</p>
 * <ul>
 *   <li>{@code createdAt} 必须显式映射 {@code created_at} —— Jackson 默认不做 snake_case 转换。
 *       漏了的后果是所有文档时间变成空串、排序失效、{@code countBefore} 恒返回 0，
 *       检索评测的防泄漏窗口静默失效。</li>
 *   <li>语料里标签有两种写法：{@code labels}（数组，GitHub API 原始形状）和 {@code label}（单数，
 *       切分后的数据集和 few-shot 文件用这个）。只读前者会让 few-shot 示例全部渲染成
 *       {@code {"label": "unknown"}} —— 示例没起作用不是因为它没用，是因为它标错了。</li>
 * </ul>
 */
public record Issue(
        long number,
        String title,
        String body,
        @JsonProperty("created_at") String createdAt,
        List<String> labels,
        @JsonProperty("label") String label
) {

    public Issue {
        title = title == null ? "" : title;
        body = body == null ? "" : body;
        createdAt = createdAt == null ? "" : createdAt;
        labels = labels == null ? List.of() : List.copyOf(labels);
        label = label == null ? "" : label;
    }

    /** 只有语料里最常见的五字段、没有单数 label 时用。 */
    public Issue(long number, String title, String body, String createdAt, List<String> labels) {
        this(number, title, body, createdAt, labels, null);
    }

    public boolean hasLabels() {
        return !goldLabel().isEmpty();
    }

    /** 取这条 issue 的类别标签：优先数组的第一个，退化到单数 label，都没有则空串。 */
    public String goldLabel() {
        if (!labels.isEmpty()) {
            return labels.get(0);
        }
        return label;
    }

    /** 送 embedding 的文本，与 Python 侧 retrieval_eval.py 的 texts 完全一致。 */
    public String text() {
        return embedText(title, body);
    }

    public static String embedText(String title, String body) {
        String t = title == null ? "" : title;
        String b = body == null ? "" : body;
        return t + "\n" + (b.length() > 2000 ? b.substring(0, 2000) : b);
    }

    /**
     * 送 BM25 的文本，与 Python 侧 retrieval_eval.py 的 doc_tokens 一致：
     * 标题与正文之间是空格、正文截 3000 字符。
     *
     * <p>和 {@link #text()} 故意不同 —— 词法检索吃全文，语义检索吃前 2000 字，
     * 两边各自对齐自己的评测脚本，否则「Java 复现的指标」和「Python 算的指标」对不上。</p>
     */
    public String bm25Text() {
        return bm25Text(title, body);
    }

    public static String bm25Text(String title, String body) {
        String t = title == null ? "" : title;
        String b = body == null ? "" : body;
        return t + " " + (b.length() > 3000 ? b.substring(0, 3000) : b);
    }
}
