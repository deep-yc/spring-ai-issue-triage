package com.cqupt.triage.agent;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * 分诊的「动作」，而不是「标签」。
 *
 * <p>一次 one-shot 分类只能回答「这条是什么」；维护者真正要的是「我该做什么」。
 * 动作是 Agent 的产出，标签只是它附带的信息。</p>
 */
public enum TriageAction {

    /**
     * 和历史 issue 是同一个缺陷 —— 必须给出 duplicateOf。
     *
     * <p><b>v3 起从工具 schema 里移除，只保留枚举值用于读旧 trace。</b>
     * 原因见 reports/action_eval.md：真重复基率 2.7%，模型判出 ~20%，
     * precision 3.8% —— 自动关单的误伤代价高于它省下的时间。</p>
     */
    CLOSE_DUPLICATE("close_duplicate"),

    /** 可执行，且能指出归属模块。 */
    ASSIGN_MODULE("assign_module"),

    /** 报告信息不足（缺版本 / 复现步骤 / 堆栈），先要补。 */
    ASK_REPORTER("ask_reporter"),

    /** 可执行、不重复、没人在做 —— 可以排进待办。 */
    TRIAGE_NOW("triage_now"),

    UNKNOWN("unknown");

    private final String text;

    TriageAction(String text) {
        this.text = text;
    }

    @JsonValue
    public String text() {
        return text;
    }

    public static TriageAction fromText(String raw) {
        if (raw == null) {
            return UNKNOWN;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        for (TriageAction a : values()) {
            if (a.text.equals(t)) {
                return a;
            }
        }
        return UNKNOWN;
    }
}
