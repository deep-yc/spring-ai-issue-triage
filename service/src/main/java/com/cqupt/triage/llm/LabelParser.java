package com.cqupt.triage.llm;

import com.cqupt.triage.domain.Label;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从模型输出里抽出 label。
 *
 * <p>模型有时会返回 markdown 包裹的 JSON，所以先找 JSON 片段，再退化为正则。</p>
 */
public final class LabelParser {

    private static final Pattern JSON_OBJ = Pattern.compile("\\{.*\\}", Pattern.DOTALL);
    private static final Pattern LABEL_FIELD =
            Pattern.compile("\"label\"\\s*:\\s*\"([a-zA-Z]+)\"");
    private static final Pattern ANY_LABEL =
            Pattern.compile("\\b(bug|enhancement|documentation|question)\\b", Pattern.CASE_INSENSITIVE);

    private LabelParser() {
    }

    public static Label parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Label.UNKNOWN;
        }
        Matcher obj = JSON_OBJ.matcher(raw);
        String candidate = obj.find() ? obj.group() : raw;

        Matcher f = LABEL_FIELD.matcher(candidate);
        if (f.find()) {
            Label l = Label.fromText(f.group(1));
            if (l != Label.UNKNOWN) {
                return l;
            }
        }
        Matcher any = ANY_LABEL.matcher(raw);
        if (any.find()) {
            return Label.fromText(any.group(1));
        }
        return Label.UNKNOWN;
    }
}
