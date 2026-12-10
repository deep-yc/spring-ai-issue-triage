package com.cqupt.triage.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * 协议分发：不打 IO、不启 Spring。
 *
 * <p>重点钉三件事：通知不能回响应（回了客户端会错位）、工具执行失败要放进 result 且
 * {@code isError=true}（不是 JSON-RPC error）、未知方法要回 -32601。</p>
 */
class McpProtocolTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private McpProtocol protocol(McpTools tools) {
        return new McpProtocol(tools, mapper);
    }

    private ObjectNode req(int id, String method, String paramsJson) throws Exception {
        ObjectNode node = mapper.createObjectNode();
        node.put("jsonrpc", "2.0");
        node.put("id", id);
        node.put("method", method);
        if (paramsJson != null) {
            node.set("params", mapper.readTree(paramsJson));
        }
        return node;
    }

    @Test
    void initializeAdvertisesVersionAndToolsCapability() throws Exception {
        ObjectNode resp = protocol(mock(McpTools.class)).handle(req(1, "initialize", "{}"));

        JsonNode result = resp.get("result");
        assertEquals("2.0", resp.get("jsonrpc").asText());
        assertEquals(McpProtocol.PROTOCOL_VERSION, result.get("protocolVersion").asText());
        assertTrue(result.get("capabilities").has("tools"));
        assertEquals("issue-triage", result.get("serverInfo").get("name").asText());
    }

    @Test
    void toolsListReturnsBothTools() throws Exception {
        McpTools tools = mock(McpTools.class);
        given(tools.descriptors()).willReturn(List.of(
                Map.of("name", "search_issues", "description", "s", "inputSchema", Map.of("type", "object")),
                Map.of("name", "get_issue", "description", "g", "inputSchema", Map.of("type", "object"))));

        ObjectNode resp = protocol(tools).handle(req(2, "tools/list", "{}"));

        JsonNode arr = resp.get("result").get("tools");
        assertEquals(2, arr.size());
        assertEquals("search_issues", arr.get(0).get("name").asText());
        assertEquals("get_issue", arr.get(1).get("name").asText());
    }

    @Test
    void toolCallWrapsTextInContent() throws Exception {
        McpTools tools = mock(McpTools.class);
        given(tools.call(eq("search_issues"), any())).willReturn("#6132  [bug]  MCP client hangs");

        ObjectNode resp = protocol(tools).handle(req(3, "tools/call",
                "{\"name\":\"search_issues\",\"arguments\":{\"query\":\"mcp\"}}"));

        JsonNode result = resp.get("result");
        assertEquals("#6132  [bug]  MCP client hangs", result.get("content").get(0).get("text").asText());
        assertEquals("text", result.get("content").get(0).get("type").asText());
        assertFalse(result.get("isError").asBoolean());
    }

    @Test
    void toolFailureBecomesIsErrorResultNotProtocolError() throws Exception {
        McpTools tools = mock(McpTools.class);
        given(tools.call(eq("get_issue"), any())).willThrow(new IllegalArgumentException("issue #9 not in corpus"));

        ObjectNode resp = protocol(tools).handle(req(4, "tools/call",
                "{\"name\":\"get_issue\",\"arguments\":{\"number\":9}}"));

        assertFalse(resp.has("error"), "工具失败不是协议故障");
        assertTrue(resp.get("result").get("isError").asBoolean());
        assertTrue(resp.get("result").get("content").get(0).get("text").asText()
                .contains("not in corpus"));
    }

    @Test
    void unknownMethodReturnsMethodNotFound() throws Exception {
        ObjectNode resp = protocol(mock(McpTools.class)).handle(req(5, "resources/list", "{}"));

        assertEquals(-32601, resp.get("error").get("code").asInt());
    }

    @Test
    void notificationsGetNoResponse() throws Exception {
        McpProtocol p = protocol(mock(McpTools.class));

        ObjectNode noId = mapper.createObjectNode();
        noId.put("jsonrpc", "2.0");
        noId.put("method", "notifications/initialized");
        assertNull(p.handle(noId), "通知不能回响应");

        ObjectNode unknownNotification = mapper.createObjectNode();
        unknownNotification.put("jsonrpc", "2.0");
        unknownNotification.put("method", "whatever");
        assertNull(p.handle(unknownNotification));
    }
}
