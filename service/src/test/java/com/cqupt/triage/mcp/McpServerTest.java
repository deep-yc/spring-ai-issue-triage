package com.cqupt.triage.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** stdio 环路：一行进、一行出，且 stdout 上不能混入别的东西。 */
class McpServerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private String run(String input) {
        McpTools tools = mock(McpTools.class);
        given(tools.descriptors()).willReturn(List.of(
                Map.of("name", "search_issues", "description", "s", "inputSchema", Map.of("type", "object"))));

        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        McpServer server = new McpServer(new McpProtocol(tools, mapper), mapper,
                new PrintStream(captured, true, StandardCharsets.UTF_8),
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        server.serve();
        return captured.toString(StandardCharsets.UTF_8);
    }

    @Test
    void answersEachRequestOnItsOwnLine() throws Exception {
        String out = run("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                """);

        String[] lines = out.strip().split("\n");
        assertEquals(2, lines.length, "通知不该产生响应行：\n" + out);

        JsonNode first = mapper.readTree(lines[0]);
        assertEquals(1, first.get("id").asInt());
        assertTrue(first.get("result").has("protocolVersion"));

        JsonNode second = mapper.readTree(lines[1]);
        assertEquals(2, second.get("id").asInt());
        assertEquals("search_issues", second.get("result").get("tools").get(0).get("name").asText());
    }

    @Test
    void utf8BomOnFirstLineIsTolerated() throws Exception {
        String out = run("\uFEFF{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"ping\"}\n");

        JsonNode resp = mapper.readTree(out.strip());
        assertEquals(9, resp.get("id").asInt(), "BOM 不该把第一条消息变成 parse error");
    }

    @Test
    void badJsonYieldsParseError() throws Exception {
        String out = run("{not json\n");

        JsonNode resp = mapper.readTree(out.strip());
        assertEquals(-32700, resp.get("error").get("code").asInt());
        assertTrue(resp.get("id").isNull());
    }

    @Test
    void blankLinesAreIgnored() throws Exception {
        String out = run("\n\n{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"ping\"}\n\n");

        String[] lines = out.strip().split("\n");
        assertEquals(1, lines.length, out);
        assertEquals(7, mapper.readTree(lines[0]).get("id").asInt());
    }
}
