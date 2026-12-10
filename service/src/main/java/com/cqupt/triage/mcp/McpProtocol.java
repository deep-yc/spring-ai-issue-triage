package com.cqupt.triage.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * MCP 的 JSON-RPC 2.0 分发层（与 IO 无关，方便单测）。
 *
 * <p>只实现 stdio 场景必需的方法：{@code initialize}、{@code tools/list}、{@code tools/call}、{@code ping}。
 * 通知（没有 {@code id} 的请求）返回 {@code null}，由调用方决定不写响应 ——
 * 给通知回一条响应在 JSON-RPC 里是违规的，客户端会错位。</p>
 */
public class McpProtocol {

    /** 2024-11-05 是目前客户端支持面最广的版本；不协商，直接声明。 */
    public static final String PROTOCOL_VERSION = "2024-11-05";

    public static final String SERVER_NAME = "issue-triage";
    public static final String SERVER_VERSION = "0.1.0";

    private final McpTools tools;
    private final ObjectMapper mapper;

    public McpProtocol(McpTools tools, ObjectMapper mapper) {
        this.tools = tools;
        this.mapper = mapper;
    }

    /** 处理一条请求；返回 null 表示这是通知，不需要响应。 */
    public ObjectNode handle(JsonNode req) {
        if (req == null || !req.isObject()) {
            return error(null, -32600, "invalid request");
        }
        JsonNode id = req.get("id");
        boolean notification = (id == null || id.isNull());
        String method = req.path("method").asText("");

        switch (method) {
            case "initialize":
                if (notification) {
                    return null;
                }
                return result(id, initializeResult());
            case "notifications/initialized":
                return null;
            case "ping":
                return notification ? null : result(id, mapper.createObjectNode());
            case "tools/list":
                if (notification) {
                    return null;
                }
                return result(id, toolsListResult());
            case "tools/call":
                if (notification) {
                    return null;
                }
                return toolCall(id, req.path("params"));
            default:
                return notification ? null : error(id, -32601, "method not found: " + method);
        }
    }

    private ObjectNode initializeResult() {
        ObjectNode caps = mapper.createObjectNode();
        caps.putObject("tools");
        ObjectNode info = mapper.createObjectNode();
        info.put("name", SERVER_NAME);
        info.put("version", SERVER_VERSION);
        ObjectNode out = mapper.createObjectNode();
        out.put("protocolVersion", PROTOCOL_VERSION);
        out.set("capabilities", caps);
        out.set("serverInfo", info);
        return out;
    }

    private ObjectNode toolsListResult() {
        ObjectNode out = mapper.createObjectNode();
        ArrayNode arr = out.putArray("tools");
        for (var d : tools.descriptors()) {
            arr.add(mapper.valueToTree(d));
        }
        return out;
    }

    /**
     * 工具执行失败按 MCP 规范放进 result（isError=true），而不是 JSON-RPC error ——
     * 这样客户端能把错误文本展示给用户，而不是当成协议故障。
     */
    private ObjectNode toolCall(JsonNode id, JsonNode params) {
        String name = params.path("name").asText("");
        JsonNode args = params.path("arguments");
        String text;
        boolean isError = false;
        try {
            text = tools.call(name, args);
        } catch (RuntimeException e) {
            text = e.getClass().getSimpleName() + ": " + e.getMessage();
            isError = true;
        }
        ObjectNode content = mapper.createObjectNode();
        content.put("type", "text");
        content.put("text", text);
        ArrayNode arr = mapper.createArrayNode();
        arr.add(content);
        ObjectNode out = mapper.createObjectNode();
        out.set("content", arr);
        out.put("isError", isError);
        return result(id, out);
    }

    private ObjectNode result(JsonNode id, JsonNode result) {
        ObjectNode out = mapper.createObjectNode();
        out.put("jsonrpc", "2.0");
        out.set("id", id);
        out.set("result", result);
        return out;
    }

    private ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode err = mapper.createObjectNode();
        err.put("code", code);
        err.put("message", message);
        ObjectNode out = mapper.createObjectNode();
        out.put("jsonrpc", "2.0");
        if (id == null) {
            out.putNull("id");
        } else {
            out.set("id", id);
        }
        out.set("error", err);
        return out;
    }
}
