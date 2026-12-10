package com.cqupt.triage.mcp;

import com.cqupt.triage.TriageApplication;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.PrintStream;

/**
 * MCP 模式的启动入口：`java -jar triage-service-0.1.0.jar --mcp`。
 *
 * <p>为什么不能直接复用 Web 模式的 main：MCP 的 stdio 传输要求 stdout 上<b>只有</b>协议 JSON，
 * 而 Spring Boot 的 banner、启动日志、Tomcat 日志默认都走 stdout。所以进入这里之前，
 * {@link TriageApplication#main} 已经把 {@code System.out} 整个换成了 stderr，
 * 并把原来的 stdout 作为参数传进来专门写协议。</p>
 *
 * <p>Web 类型设为 NONE：不启 Tomcat，但仍然初始化数据源与检索索引（工具要用）。</p>
 */
public final class McpServerMain {

    private McpServerMain() {
    }

    public static void start(String[] args, PrintStream protocolOut) {
        ConfigurableApplicationContext ctx = new SpringApplicationBuilder(TriageApplication.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .logStartupInfo(false)
                // MCP 客户端的工作目录是它自己的，不是项目根目录：默认用内存库，
                // 否则会在客户端的 CWD 下凭空建一个 db/triage.mv.db。命令行/环境变量仍可覆盖。
                .properties("spring.datasource.url=jdbc:h2:mem:mcp;DB_CLOSE_DELAY=-1")
                .run(args);

        IssueStore store = ctx.getBean(IssueStore.class);
        HybridRetriever retriever = ctx.getBean(HybridRetriever.class);
        ObjectMapper mapper = new ObjectMapper();

        McpServer server = new McpServer(
                new McpProtocol(new McpTools(retriever, store), mapper), mapper,
                protocolOut, System.in);
        try {
            server.serve();
        } finally {
            ctx.close();
        }
        System.exit(0);
    }
}
