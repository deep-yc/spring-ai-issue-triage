package com.cqupt.triage.llm;

import java.util.List;
import java.util.Map;

/**
 * 一次 /chat/completions 调用的原始产物。
 *
 * <p>和 {@code chat()} 只取 content 不同：带工具的调用里，
 * 真正要交出去的是 {@code tool_calls} 和 {@code finish_reason}，
 * content 可能是 null（模型直接发起工具调用时）。这里一律规整成空串 / 空列表，
 * 免得调用方到处判空 —— 上一代解析器就是因为「某种形状没考虑到」静默归零的。</p>
 */
public record ChatTurn(Map<String, Object> message, String finishReason) {

    public ChatTurn {
        message = message == null ? Map.of() : message;
        finishReason = finishReason == null ? "" : finishReason;
    }

    public String content() {
        Object c = message.get("content");
        return c == null ? "" : String.valueOf(c);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> toolCalls() {
        Object tc = message.get("tool_calls");
        if (!(tc instanceof List<?> list) || list.isEmpty()) {
            return List.of();
        }
        return (List<Map<String, Object>>) list;
    }

    public boolean hasToolCalls() {
        return !toolCalls().isEmpty();
    }
}
