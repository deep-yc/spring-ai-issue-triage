package com.cqupt.triage.llm;

import com.cqupt.triage.domain.Issue;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 构造 few-shot 提示词。
 *
 * <p><b>这里必须与 Python 侧 run_baseline.py 的 SYSTEM_V1 逐字节一致</b>，
 * 否则 Java 与 Python 的指标不可比。</p>
 */
@Component
public class PromptBuilder {

    public static final String SYSTEM_V1 = """
            You are triaging issues in the spring-projects/spring-ai repository.
            Classify each issue into exactly ONE of these four categories:

            - bug: Something is broken or behaves incorrectly. Has a defect, wrong behavior, exception, NPE.
            - enhancement: New feature or improvement request. 'Add support for X', 'Allow Y', 'Improve Z'.
            - documentation: Docs, Javadoc, typos, examples, migration guides are wrong or missing.
            - question: Asking how to use something. No defect claimed, no feature requested.

            Rules:
            - A user asking "how do I..." is question, NOT bug.
            - "It doesn't work" without a defect claim is question.
            - Add/allow/improve requests are enhancement, even if worded as a complaint.
            - Reply with JSON only: {"label": "<one of the four>"}""";

    static String clip(String text, int n) {
        String t = text == null ? "" : text.strip();
        return t.length() <= n ? t : t.substring(0, n) + "\n...[truncated]";
    }

    public List<Map<String, String>> build(List<Issue> fewShot, Issue target) {
        List<Map<String, String>> messages = new ArrayList<>(2);
        messages.add(Map.of("role", "system", "content", SYSTEM_V1));

        StringBuilder sb = new StringBuilder("Here are labelled examples:\n\n");
        List<String> shots = new ArrayList<>();
        for (Issue ex : fewShot) {
            shots.add("### Issue #" + ex.number() + "\nTitle: " + ex.title() + "\nBody: "
                    + clip(ex.body(), 600) + "\nAnswer: {\"label\": \"" + goldLabel(ex) + "\"}");
        }
        sb.append(String.join("\n\n", shots));
        sb.append("\n\n### Issue #").append(target.number())
          .append(" (classify this one)\nTitle: ").append(target.title())
          .append("\nBody: ").append(clip(target.body(), 1500))
          .append("\n\nReply with JSON only.");

        Map<String, String> user = new LinkedHashMap<>();
        user.put("role", "user");
        user.put("content", sb.toString());
        messages.add(user);
        return messages;
    }

    /** few-shot 文件里已经带了 label，放在 labels 的第一个位置。 */
    private String goldLabel(Issue ex) {
        return ex.labels().isEmpty() ? "unknown" : ex.labels().get(0);
    }
}
