package com.cqupt.triage.mcp;

import com.cqupt.triage.agent.TriageTools;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MCP 暴露的两个只读工具。
 *
 * <p>刻意只做「查」不做「改」：一个能关 issue 的 MCP server 等于把自动误关的风险
 * 交给任何接入它的客户端（这正是本项目砍掉 close_duplicate 的原因，见 reports/action_eval.md）。
 * 只读工具最坏结果是给出一个可疑候选，不会改变仓库状态。</p>
 */
public class McpTools {

    private static final int MAX_RESULTS = 10;

    private final HybridRetriever retriever;
    private final IssueStore store;

    public McpTools(HybridRetriever retriever, IssueStore store) {
        this.retriever = retriever;
        this.store = store;
    }

    /** tools/list 的返回值。schema 与 agent 侧的工具保持一致，避免两套描述漂移。 */
    public List<Map<String, Object>> descriptors() {
        return List.of(
                Map.of(
                        "name", "search_issues",
                        "description", "Full-text + semantic search over the historical issue corpus.",
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "query", Map.of("type", "string", "description", "search query"),
                                        "k", Map.of("type", "integer", "description", "how many hits, 1-10")),
                                "required", List.of("query"))),
                Map.of(
                        "name", "get_issue",
                        "description", "Read one historical issue: title, labels, and body.",
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "number", Map.of("type", "integer", "description", "issue number")),
                                "required", List.of("number"))));
    }

    /** 执行一次工具调用，返回纯文本（MCP 的 content[0].text）。 */
    public String call(String name, JsonNode args) {
        return switch (name) {
            case "search_issues" -> search(args);
            case "get_issue" -> getIssue(args);
            default -> throw new IllegalArgumentException("unknown tool: " + name);
        };
    }

    String search(JsonNode args) {
        String query = args.path("query").asText("");
        if (query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        int k = Math.min(Math.max(args.path("k").asInt(5), 1), MAX_RESULTS);
        List<SimilarIssue> hits = retriever.search(query, k);
        if (hits.isEmpty()) {
            return "no matches for: " + query;
        }
        StringBuilder sb = new StringBuilder("matches for \"").append(query).append("\":\n");
        for (SimilarIssue h : hits) {
            String label = store.byNumber(h.number()).map(TriageTools::typeLabel).orElse("");
            sb.append("#").append(h.number())
              .append("  score=").append(String.format(Locale.ROOT, "%.3f", h.score()))
              .append(label.isEmpty() ? "" : "  [" + label + "]")
              .append("  ").append(h.title()).append('\n');
        }
        return sb.toString();
    }

    String getIssue(JsonNode args) {
        long number = args.path("number").asLong(0);
        if (number <= 0) {
            throw new IllegalArgumentException("number must be a positive integer");
        }
        Issue issue = store.byNumber(number)
                .orElseThrow(() -> new IllegalArgumentException("issue #" + number + " not in corpus"));
        StringBuilder sb = new StringBuilder("#").append(issue.number());
        String label = TriageTools.typeLabel(issue);
        if (!label.isEmpty()) {
            sb.append("  [").append(label).append(']');
        }
        if (!issue.createdAt().isEmpty()) {
            sb.append("  created=").append(issue.createdAt());
        }
        sb.append("\ntitle: ").append(issue.title())
          .append("\nbody:\n").append(clip(issue.body(), 1500));
        return sb.toString();
    }

    private static String clip(String text, int n) {
        String t = text == null ? "" : text.strip();
        if (t.length() <= n) {
            return t;
        }
        int cut = (Character.isHighSurrogate(t.charAt(n - 1))) ? n - 1 : n;
        return t.substring(0, cut) + "\n...[truncated]";
    }
}
