package com.cqupt.triage.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * stdio 传输：一行一条 JSON-RPC 消息，读 stdin、写 stdout。
 *
 * <p>两条硬约束：</p>
 * <ul>
 *   <li><b>stdout 只能是协议消息。</b>Spring 与 Logback 的日志在 {@link McpServerMain} 里
 *       已经被整体改道到 stderr —— 混进一行日志，客户端就会解析失败；</li>
 *   <li><b>每条响应立即 flush。</b>客户端是同步读的，缓冲会让它一直等。</li>
 * </ul>
 */
public class McpServer {

    private static final Logger log = LoggerFactory.getLogger(McpServer.class);

    private final McpProtocol protocol;
    private final ObjectMapper mapper;
    private final PrintStream out;
    private final InputStream in;

    public McpServer(McpProtocol protocol, ObjectMapper mapper, PrintStream out, InputStream in) {
        this.protocol = protocol;
        this.mapper = mapper;
        this.out = out;
        this.in = in;
    }

    /** 阻塞式主循环：读到 EOF 就退出（客户端关闭管道即结束）。 */
    public void serve() {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                handleLine(line);
            }
        } catch (IOException e) {
            log.warn("mcp stdio 读取结束：{}", e.toString());
        }
        log.info("mcp server 退出");
    }

    /** 单行处理；包级可见以便测试直接喂字符串。 */
    void handleLine(String rawLine) {
        // 少数客户端/脚本落文件时会带 UTF-8 BOM，它会让第一行 JSON 直接解析失败
        String line = (!rawLine.isEmpty() && rawLine.charAt(0) == '\uFEFF')
                ? rawLine.substring(1) : rawLine;
        JsonNode req;
        try {
            req = mapper.readTree(line);
        } catch (IOException e) {
            write(parseError());
            return;
        }
        if (req.isArray()) {
            for (JsonNode one : req) {
                dispatch(one);
            }
            return;
        }
        dispatch(req);
    }

    private void dispatch(JsonNode req) {
        ObjectNode resp = protocol.handle(req);
        if (resp != null) {
            write(resp);
        }
    }

    private ObjectNode parseError() {
        ObjectNode out = mapper.createObjectNode();
        out.put("jsonrpc", "2.0");
        out.putNull("id");
        ObjectNode err = out.putObject("error");
        err.put("code", -32700);
        err.put("message", "parse error");
        return out;
    }

    private void write(ObjectNode node) {
        try {
            out.println(mapper.writeValueAsString(node));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // 理论上写 response 不会失败（都是简单对象）；真失败了也不能吞掉这一行响应
            out.println(node.toString());
        }
        out.flush();
    }
}
