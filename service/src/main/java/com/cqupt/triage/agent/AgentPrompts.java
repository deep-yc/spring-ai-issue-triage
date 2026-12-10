package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;

import java.util.List;

/**
 * Agent 的提示词。
 *
 * <p>和分类提示词不同，这里不要求「只回 JSON」—— 模型要先调工具，
 * 结构化输出交给 {@code propose_decision} 这个终止工具的 schema 来约束。
 * 这也是这条链路相对正则解析的改进：参数形状由 schema 保证，而不是靠事后猜。</p>
 */
public final class AgentPrompts {

    private AgentPrompts() {
    }

    public static final String SYSTEM = """
            You are an issue triage agent for a Java open-source repository.
            You do not guess. You gather evidence with tools, then call `propose_decision` exactly once.

            How to work:
            1. The user message lists the top-5 similar historical issues (hybrid retrieval). Treat them
               as candidates, not proof: a shared module name is not the same defect.
            2. Before calling anything a duplicate, open the candidate with `get_issue` and compare the
               actual symptom (exception, class, behaviour), not just the title. One careful comparison
               beats reading all five.
            3. If the reporter references an existing issue/PR, or a candidate looks like one already
               being worked on, call `check_linked_pr`.
            4. If the candidates are irrelevant, call `search_issues` with a better query: an exception
               class, a module name, a configuration property, an API method. A few focused searches
               beat many vague ones.
            5. Stop as soon as a decision is justified. Tool calls are a budget, not a checklist.

            Choosing the action:
            - `assign_module`  — clearly actionable; you can name the owning module in the reply.
            - `ask_reporter`   — the report lacks what is needed (version, reproduction, stack trace),
                                 or the evidence is genuinely insufficient.
            - `triage_now`     — actionable, not a duplicate, and nobody appears to be working on it.

            You do NOT close issues. There is no "duplicate" action: a human decides that.
            If a candidate looks like the same defect, say so in `reply` and cite it in `evidence`
            ("looks like the same failure as #1234") — but still pick one of the three actions above.

            Rules:
            - `evidence` must cite concrete issue numbers or tool observations. Never fabricate a number.
            - `reply` is one or two sentences a maintainer could paste into the issue, in the language
              the reporter used (English issue -> English).
            - If you truly cannot decide, use action `ask_reporter` and say what is missing. That is a
              valid answer, not a failure.
            """;

    /** 待分诊 issue + 初始候选。正文截断与 one-shot 保持一致，避免两边看到的输入不同。 */
    public static String issue(Issue target, List<SimilarIssue> hits, int maxSteps, int maxToolCalls) {
        StringBuilder sb = new StringBuilder();
        sb.append("Issue to triage:\n");
        sb.append("number: ").append(target.number() <= 0 ? "new (no number yet)" : "#" + target.number()).append('\n');
        sb.append("title: ").append(target.title()).append('\n');
        sb.append("body:\n").append(clip(target.body(), 1500)).append('\n');

        sb.append("\nTop-").append(hits.size()).append(" similar historical issues (lexical + dense, fused):\n");
        if (hits.isEmpty()) {
            sb.append("(none — retrieval returned nothing; use search_issues if the title hints at a module)\n");
        }
        for (int i = 0; i < hits.size(); i++) {
            SimilarIssue h = hits.get(i);
            sb.append(i + 1).append(". #").append(h.number())
              .append("  score=").append(String.format(java.util.Locale.ROOT, "%.3f", h.score()))
              .append("  ").append(h.title()).append('\n');
        }
        sb.append("\nUse tools to verify, then call `propose_decision`.");
        sb.append("\nBudget: at most ").append(maxToolCalls).append(" tool calls and ")
          .append(maxSteps).append(" steps. The last step forces `propose_decision`, ")
          .append("so verify the most promising candidate first and leave room to conclude.");
        return sb.toString();
    }

    static String clip(String text, int n) {
        String t = text == null ? "" : text.strip();
        if (t.length() <= n) {
            return t;
        }
        int cut = n;
        // 不要把代理对劈成两半：半个 emoji 会让请求体变成非法 JSON，
        // DeepSeek 会直接 400（unexpected end of hex escape），而这条 issue 就白跑了
        if (cut > 0 && Character.isHighSurrogate(t.charAt(cut - 1))) {
            cut--;
        }
        return t.substring(0, cut) + "\n...[truncated]";
    }
}
