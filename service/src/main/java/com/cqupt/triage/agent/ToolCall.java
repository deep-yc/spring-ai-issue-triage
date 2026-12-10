package com.cqupt.triage.agent;

import java.util.Map;

/** 模型发起的一次函数调用。{@code arguments} 保留原始 JSON 字符串，解析放在循环里统一兜底。 */
public record ToolCall(String id, String name, String arguments) {

    public ToolCall {
        arguments = arguments == null || arguments.isBlank() ? "{}" : arguments;
    }

    @SuppressWarnings("unchecked")
    public static ToolCall from(Map<String, Object> raw) {
        Object fn = raw.get("function");
        if (!(fn instanceof Map<?, ?> f)) {
            throw new IllegalArgumentException("tool_call 缺少 function 字段");
        }
        Object name = f.get("name");
        if (name == null || String.valueOf(name).isBlank()) {
            throw new IllegalArgumentException("tool_call 缺少 name");
        }
        return new ToolCall(
                raw.get("id") == null ? "call_unknown" : String.valueOf(raw.get("id")),
                String.valueOf(name),
                f.get("arguments") == null ? "{}" : String.valueOf(f.get("arguments")));
    }
}
