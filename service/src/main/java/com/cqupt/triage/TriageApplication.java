package com.cqupt.triage;

import com.cqupt.triage.mcp.McpServerMain;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cache.annotation.EnableCaching;

import java.io.PrintStream;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableCaching
public class TriageApplication {

    public static void main(String[] args) {
        if (mcpMode(args)) {
            // MCP 的 stdio 传输要求 stdout 上只有协议 JSON。这里在 Spring 启动之前就把
            // System.out 整体换成 stderr，并把原 stdout 留给协议层。
            PrintStream protocolOut = System.out;
            System.setOut(System.err);
            McpServerMain.start(args, protocolOut);
            return;
        }
        SpringApplication.run(TriageApplication.class, args);
    }

    private static boolean mcpMode(String[] args) {
        for (String a : args) {
            if ("--mcp".equals(a)) {
                return true;
            }
        }
        return false;
    }
}
