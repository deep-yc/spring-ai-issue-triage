package com.cqupt.triage.agent;

import java.util.Map;

/**
 * 暴露给模型的一个工具。
 *
 * <p>{@link #inputSchema()} 直接作为 OpenAI function calling 的 parameters 下发，
 * 所以这里必须是合法 JSON Schema —— 参数写松了，模型就会漏字段，解析层再兜底就晚了。</p>
 */
public interface TriageTool {

    String name();

    String description();

    /** 完整的 JSON Schema 对象：type=object + properties + required。 */
    Map<String, Object> inputSchema();

    /** 执行并返回给模型看的纯文本结果。失败请抛异常，交给循环记成 error 步骤。 */
    String execute(Map<String, Object> args);

    default Map<String, Object> spec() {
        return Map.of("type", "function", "function", Map.of(
                "name", name(),
                "description", description(),
                "parameters", inputSchema()));
    }
}
