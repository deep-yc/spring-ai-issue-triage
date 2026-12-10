package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 暴露给模型的四个工具。
 *
 * <p>三个查询工具 + 一个终止工具。终止工具也做成 tool，而不是「最后一条消息里回 JSON」，
 * 原因是：schema 能约束字段和枚举，模型少给一个 {@code duplicate_of} 会当场报错并被要求重试，
 * 而不是让正则在事后猜 —— 这个项目历史上最贵的三个 bug 都出在事后猜上。</p>
 */
@Component
public class TriageTools {

    public static final String SEARCH_ISSUES = "search_issues";
    public static final String GET_ISSUE = "get_issue";
    public static final String CHECK_LINKED_PR = "check_linked_pr";
    public static final String PROPOSE_DECISION = "propose_decision";

    /**
     * 语料里的 {@code labels[0]} 经常是流程标签（{@code status: waiting-for-triage}），
     * 不是类型标签。直接显示会诱导模型把它当类别 —— 实测第一次跑 Agent 时，
     * 五个候选的标签全是 {@code status: ...}，看起来像「已经有人分诊过了」。
     */
    private static final java.util.Set<String> TYPE_LABELS = java.util.Set.of(
            "bug", "enhancement", "documentation", "question");

    private final HybridRetriever retriever;
    private final IssueStore store;
    private final GithubPrLookup github;
    private final AgentProperties props;

    public TriageTools(HybridRetriever retriever, IssueStore store, GithubPrLookup github,
                       AgentProperties props) {
        this.retriever = retriever;
        this.store = store;
        this.github = github;
        this.props = props;
    }

    public List<TriageTool> all() {
        return List.of(new SearchIssues(), new GetIssue(), new CheckLinkedPr(), new ProposeDecision());
    }

    private final class SearchIssues implements TriageTool {

        @Override
        public String name() {
            return SEARCH_ISSUES;
        }

        @Override
        public String description() {
            return "Full-text + semantic search over the historical issue corpus. "
                    + "Use a specific query (exception class, module name, configuration property, API method).";
        }

        @Override
        public Map<String, Object> inputSchema() {
            return Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "query", Map.of("type", "string", "description", "search query"),
                            "k", Map.of("type", "integer", "description", "how many hits, 1-10")),
                    "required", List.of("query"));
        }

        @Override
        public String execute(Map<String, Object> args) {
            String query = str(args, "query");
            if (query.isBlank()) {
                throw new IllegalArgumentException("query must not be blank");
            }
            int k = Math.min(Math.max(intArg(args, "k", props.searchTopK()), 1), 10);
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
    }

    private final class GetIssue implements TriageTool {

        @Override
        public String name() {
            return GET_ISSUE;
        }

        @Override
        public String description() {
            return "Read one historical issue: title, labels, and body. "
                    + "Use it to compare the actual symptom before calling something a duplicate.";
        }

        @Override
        public Map<String, Object> inputSchema() {
            return Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "number", Map.of("type", "integer", "description", "issue number")),
                    "required", List.of("number"));
        }

        @Override
        public String execute(Map<String, Object> args) {
            long number = longArg(args, "number");
            Issue issue = store.byNumber(number)
                    .orElseThrow(() -> new IllegalArgumentException("issue #" + number + " not in corpus"));
            StringBuilder sb = new StringBuilder();
            sb.append('#').append(issue.number());
            String label = typeLabel(issue);
            if (!label.isEmpty()) {
                sb.append("  [").append(label).append(']');
            }
            if (!issue.createdAt().isEmpty()) {
                sb.append("  created=").append(issue.createdAt());
            }
            sb.append("\ntitle: ").append(issue.title()).append("\nbody:\n")
              .append(AgentPrompts.clip(issue.body(), 1200));
            return sb.toString();
        }
    }

    private final class CheckLinkedPr implements TriageTool {

        @Override
        public String name() {
            return CHECK_LINKED_PR;
        }

        @Override
        public String description() {
            return "Check whether a pull request already references this issue (someone is working on it). "
                    + "Requires GITHUB_TOKEN; without it the tool answers 'unavailable'.";
        }

        @Override
        public Map<String, Object> inputSchema() {
            return Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "number", Map.of("type", "integer", "description", "issue number")),
                    "required", List.of("number"));
        }

        @Override
        public String execute(Map<String, Object> args) {
            return github.lookup(longArg(args, "number"));
        }
    }

    private final class ProposeDecision implements TriageTool {

        @Override
        public String name() {
            return PROPOSE_DECISION;
        }

        @Override
        public String description() {
            return "Submit the final triage decision. Call this exactly once, when you are done investigating. "
                    + "You cannot close issues: duplicate claims are not an available action.";
        }

        @Override
        public Map<String, Object> inputSchema() {
            return Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "label", Map.of("type", "string",
                                    "enum", List.of("bug", "enhancement", "documentation", "question")),
                            // close_duplicate 已移除：真重复基率 2.7%，模型判 20%、precision 3.8%
                            // （reports/action_eval.md）。关不关由人决定。
                            "action", Map.of("type", "string",
                                    "enum", List.of("assign_module", "ask_reporter", "triage_now")),
                            "evidence", Map.of("type", "array",
                                    "items", Map.of("type", "string"),
                                    "description", "concrete issue numbers or tool observations; "
                                            + "name a suspected duplicate here instead of acting on it"),
                            "reply", Map.of("type", "string",
                                    "description", "one or two sentences a maintainer could paste")),
                    "required", List.of("label", "action", "evidence", "reply"));
        }

        @Override
        public String execute(Map<String, Object> args) {
            // 终止工具由循环拦截并解析，不走这里；留个明确的异常比返回假成功好
            throw new UnsupportedOperationException("propose_decision is terminal and handled by the loop");
        }
    }

    /** 只取四类业务标签；没有就返回空串，不拿流程标签冒充类型。MCP 侧复用同一套规则。 */
    public static String typeLabel(Issue issue) {
        for (String l : issue.labels()) {
            if (TYPE_LABELS.contains(l)) {
                return l;
            }
        }
        return TYPE_LABELS.contains(issue.label()) ? issue.label() : "";
    }

    private static String str(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    private static int intArg(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    private static long longArg(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(key + " must be an integer, got: " + s);
            }
        }
        throw new IllegalArgumentException("missing required argument: " + key);
    }
}
