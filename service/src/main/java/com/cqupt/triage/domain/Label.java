package com.cqupt.triage.domain;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** 四种 issue 类型。与 Python 侧 prompt 的类别完全一致。 */
public enum Label {
    BUG("bug"),
    ENHANCEMENT("enhancement"),
    DOCUMENTATION("documentation"),
    QUESTION("question"),
    UNKNOWN("unknown");

    private final String text;

    Label(String text) {
        this.text = text;
    }

    /**
     * 序列化成小写文本（{@code bug}），不是枚举名（{@code BUG}）。
     *
     * <p>对外 JSON 的契约从第一版起就是小写，接口里混进 {@code ENHANCEMENT} 会让前端和
     * 评测脚本同时失效 —— 这类错误不会抛异常，只会让下游静默匹配不上。</p>
     */
    @JsonValue
    public String text() {
        return text;
    }

    public static Label fromText(String raw) {
        if (raw == null) {
            return UNKNOWN;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        for (Label l : values()) {
            if (l.text.equals(t)) {
                return l;
            }
        }
        return UNKNOWN;
    }
}
