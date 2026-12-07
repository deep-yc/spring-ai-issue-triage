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
 *
 * <p>示例从哪来是可插拔的：静态文件（{@code fewshot_v1.jsonl}）或检索出来的近邻。
 * 两条路径共用同一个渲染函数，保证「示例变了」是唯一的变量 ——
 * 否则 A/B 比较里混进了格式差异，结论就没法要。</p>
 */
@Component
public class PromptBuilder {

    /** 单个示例的正文上限：和 Python 侧一致，避免把上下文撑爆。 */
    private static final int SHOT_BODY_CHARS = 600;

    /** 待分类 issue 的正文上限。 */
    private static final int TARGET_BODY_CHARS = 1500;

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

    /**
     * 模块分类（11 类）的提示词，与 Python 侧 run_baseline.py 的 SYSTEM_MODULE_V2 一致。
     *
     * <p>v2 的关键改动是「先找具体模块信号，找不到就答 other」——
     * 模块任务有一大半错误来自「凭感觉归属」，加一个显式的 no-signal 出口能压掉一部分。</p>
     */
    public static final String SYSTEM_MODULE_V2 = """
            You are triaging issues in the spring-projects/spring-ai repository.
            Assign each issue to exactly ONE functional module.

            Step 1 — look for a concrete module signal.
              Does the title or body NAME something specific that belongs to one of the
              modules below? Examples of a concrete signal: a class name, a package path,
              a configuration property, a provider SDK, a database product, an API method.
              If there is NO such concrete signal, the answer is "other". Do not guess.

            Step 2 — only if Step 1 found a concrete signal, pick the module:
            - mcp: Model Context Protocol (MCP client/server, transports, MCP annotations)
            - tool calling: function / tool calling support (ToolCallback, tool execution)
            - vector store: vector database integrations (pgvector, redis, milvus, qdrant, weaviate)
            - chat memory: conversation memory and history (ChatMemory, sessions)
            - model client: provider-specific chat model clients (OpenAiChatModel, BedrockChatModel, ...)
            - configuration: auto-configuration, properties, starters
            - embedding: embedding model support
            - observability: metrics, tracing, actuator
            - chat client: the ChatClient fluent API and its advisors
            - options: per-provider options / configuration classes (ChatOptions, ...)

            Rules:
            - "other" is a valid and COMMON answer: roughly a quarter of issues are "other".
            - If two modules both look plausible and neither is named explicitly, answer "other".
            - Do not infer the module from the reporter's tone, or from where the feature
              "ought to" live. Only from what is explicitly named.

            Reply with JSON only: {"label": "<one of the list above>"}""";

    /** 模块任务的类别集合（顺序与 Python 侧 MODULE_LABELS 一致）。 */
    public static final List<String> MODULE_LABELS = List.of(
            "other", "mcp", "tool calling", "vector store", "chat memory",
            "model client", "configuration", "embedding", "observability",
            "chat client", "options");

    static String clip(String text, int n) {
        String t = text == null ? "" : text.strip();
        return t.length() <= n ? t : t.substring(0, n) + "\n...[truncated]";
    }

    public List<Map<String, String>> build(List<Issue> fewShot, Issue target) {
        return build(SYSTEM_V1, fewShot, target);
    }

    /** 用指定 system prompt 与任意示例列表构造消息。 */
    public List<Map<String, String>> build(String system, List<Issue> examples, Issue target) {
        List<Map<String, String>> messages = new ArrayList<>(2);
        messages.add(Map.of("role", "system", "content", system));

        StringBuilder sb = new StringBuilder("Here are labelled examples:\n\n");
        List<String> shots = new ArrayList<>();
        for (Issue ex : examples) {
            shots.add("### Issue #" + ex.number() + "\nTitle: " + ex.title() + "\nBody: "
                    + clip(ex.body(), SHOT_BODY_CHARS) + "\nAnswer: {\"label\": \"" + goldLabel(ex) + "\"}");
        }
        sb.append(String.join("\n\n", shots));
        sb.append("\n\n### Issue #").append(target.number())
          .append(" (classify this one)\nTitle: ").append(target.title())
          .append("\nBody: ").append(clip(target.body(), TARGET_BODY_CHARS))
          .append("\n\nReply with JSON only.");

        Map<String, String> user = new LinkedHashMap<>();
        user.put("role", "user");
        user.put("content", sb.toString());
        messages.add(user);
        return messages;
    }

    /**
     * 示例必须是「带标签的」—— 渲染成 {@code {"label": "unknown"}} 的示例不但没用，
     * 还会教模型忽略标签。这个坑本项目真实踩过（见 ADR 与 reports/improvement-plan.md）。
     */
    private String goldLabel(Issue ex) {
        String l = ex.goldLabel();
        return l.isEmpty() ? "unknown" : l;
    }
}
