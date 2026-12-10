package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.llm.ChatTurn;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Agent 主循环：给模型工具，让它自己决定查什么，最多走 {@code maxSteps} 步。
 *
 * <p><b>这里的每条分支都有测试</b>，因为它们都是「服务照常返回、结论悄悄变错」的位置：</p>
 * <ul>
 *   <li>工具返回错误 → 记 error 步骤，把错误文本回给模型，让它自己改查询，而不是中断整个分诊；</li>
 *   <li>终止工具参数非法 → 回一条 {@code invalid decision}，模型有机会自纠；</li>
 *   <li>工具预算耗尽 → 仍然给每个 tool_call 回一条消息（否则下一轮请求不合法），并催它收敛；</li>
 *   <li>走到步数上限 → 返回 {@code max_steps}，由调用方决定要不要退回 one-shot。</li>
 * </ul>
 */
@Component
public class TriageAgentLoop {

    private static final Logger log = LoggerFactory.getLogger(TriageAgentLoop.class);

    /** 单条工具结果回灌给模型的上限：一次 get_issue 的正文就能吃掉大半上下文。 */
    private static final int MAX_TOOL_RESULT_CHARS = 2000;

    /**
     * 收口失败后最多再要几次「只准交卷」。
     *
     * <p>v1–v3 有 15–20% 的样本死在步数上限上：不是没想清楚，而是最后一回合的判决
     * 参数不合法，被拒之后已经没有回合可自纠。这几次请求不再执行任何工具，
     * 只把 {@code tool_choice} 锁在终止工具上 —— 成本是每条 1–2 次调用，换回可用率。</p>
     */
    private static final int MAX_HARVEST_ATTEMPTS = 2;

    private static final Pattern JSON_OBJ = Pattern.compile("\\{.*}", Pattern.DOTALL);

    private final ToolChatModel chat;
    private final TriageTools tools;
    private final AgentProperties props;
    private final ObjectMapper mapper;

    public TriageAgentLoop(ToolChatModel chat, TriageTools tools, AgentProperties props,
                           ObjectMapper mapper) {
        this.chat = chat;
        this.tools = tools;
        this.props = props;
        this.mapper = mapper;
    }

    public AgentRun run(Issue target, List<SimilarIssue> hits) {
        long start = System.nanoTime();
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", AgentPrompts.SYSTEM));
        messages.add(Map.of("role", "user",
                "content", AgentPrompts.issue(target, hits, props.maxSteps(), props.maxToolCalls())));
        List<Map<String, Object>> specs = tools.all().stream().map(TriageTool::spec).toList();

        List<AgentStep> steps = new ArrayList<>();
        int used = 0;

        for (int step = 1; step <= props.maxSteps(); step++) {
            // 最后一回合，或工具预算已经见底：把 tool_choice 锁到终止工具上。
            // 这不是提示词里的「请尽快决定」—— 模型此刻没有「继续查」这个选项。
            boolean mustDecide = step == props.maxSteps() || used >= props.maxToolCalls();
            ChatTurn turn = mustDecide
                    ? chat.call(List.copyOf(messages), specs, TriageTools.PROPOSE_DECISION)
                    : chat.call(List.copyOf(messages), specs);

            if (!turn.hasToolCalls()) {
                AgentDecision parsed = parseContent(turn.content());
                String reason = parsed.usable() ? AgentRun.DECIDED : AgentRun.NO_TOOL_CALL;
                return new AgentRun(parsed, steps, reason, used, msSince(start));
            }

            messages.add(assistantMessage(turn));

            for (Map<String, Object> raw : turn.toolCalls()) {
                ToolCall call;
                try {
                    call = ToolCall.from(raw);
                } catch (RuntimeException e) {
                    used++;
                    steps.add(new AgentStep(step, "?", "{}", e.getMessage(), 0, true));
                    messages.add(toolMessage("call_unknown", "malformed tool call: " + e.getMessage()));
                    continue;
                }

                if (TriageTools.PROPOSE_DECISION.equals(call.name())) {
                    try {
                        AgentDecision decision = parseDecision(call.arguments());
                        steps.add(new AgentStep(step, call.name(), call.arguments(), "terminal", 0, false));
                        return new AgentRun(decision, steps, AgentRun.DECIDED, used, msSince(start));
                    } catch (RuntimeException bad) {
                        // 参数不合法：不回滚、不中断，把原因回给模型让它改
                        steps.add(new AgentStep(step, call.name(), call.arguments(), bad.getMessage(), 0, true));
                        messages.add(toolMessage(call.id(), "invalid decision: " + bad.getMessage()
                                + ". Required: label, action, evidence[], reply. Call "
                                + TriageTools.PROPOSE_DECISION + " again."));
                        continue;
                    }
                }

                if (used >= props.maxToolCalls()) {
                    messages.add(toolMessage(call.id(),
                            "tool budget exhausted. Decide now with what you already know."));
                    continue;
                }

                long t0 = System.nanoTime();
                String result;
                boolean error = false;
                try {
                    result = execute(call);
                } catch (RuntimeException e) {
                    result = "error: " + e.getClass().getSimpleName() + ": " + e.getMessage();
                    error = true;
                }
                used++;
                steps.add(new AgentStep(step, call.name(), call.arguments(), clip(result), msSince(t0), error));
                messages.add(toolMessage(call.id(), result));
            }
        }

        log.warn("agent hit max steps ({}) without a decision for issue #{}",
                props.maxSteps(), target.number());

        // 收口回合失败后再要两次「只准交卷」：不再执行工具，只允许 propose_decision
        for (int attempt = 1; attempt <= MAX_HARVEST_ATTEMPTS; attempt++) {
            messages.add(Map.of("role", "user", "content",
                    "No more tools are available. Call `propose_decision` now with what you already know."));
            ChatTurn turn = chat.call(List.copyOf(messages), specs, TriageTools.PROPOSE_DECISION);
            if (!turn.hasToolCalls()) {
                continue;
            }
            messages.add(assistantMessage(turn));
            for (Map<String, Object> raw : turn.toolCalls()) {
                ToolCall call;
                try {
                    call = ToolCall.from(raw);
                } catch (RuntimeException e) {
                    messages.add(toolMessage("call_unknown", "malformed tool call: " + e.getMessage()));
                    continue;
                }
                if (!TriageTools.PROPOSE_DECISION.equals(call.name())) {
                    // 无视了 tool_choice：明确告诉它工具不可用，但仍要回一条 tool 消息保持请求合法
                    messages.add(toolMessage(call.id(), "tool unavailable — call propose_decision."));
                    continue;
                }
                try {
                    AgentDecision decision = parseDecision(call.arguments());
                    steps.add(new AgentStep(props.maxSteps() + attempt, call.name(), call.arguments(),
                            "terminal (harvest)", 0, false));
                    return new AgentRun(decision, steps, AgentRun.DECIDED, used, msSince(start));
                } catch (RuntimeException bad) {
                    steps.add(new AgentStep(props.maxSteps() + attempt, call.name(), call.arguments(),
                            bad.getMessage(), 0, true));
                    messages.add(toolMessage(call.id(), "invalid decision: " + bad.getMessage()
                            + ". Required: label, action, evidence[], reply."));
                }
            }
        }

        return new AgentRun(AgentDecision.none(), steps, AgentRun.MAX_STEPS, used, msSince(start));
    }

    private String execute(ToolCall call) {
        for (TriageTool tool : tools.all()) {
            if (tool.name().equals(call.name())) {
                return tool.execute(parseArgs(call.arguments()));
            }
        }
        throw new IllegalArgumentException("unknown tool: " + call.name() + " (available: "
                + tools.all().stream().map(TriageTool::name).toList() + ")");
    }

    private Map<String, Object> parseArgs(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            throw new IllegalArgumentException("arguments are not valid JSON: " + e.getMessage());
        }
    }

    /** 终止工具的参数 → 判决。缺字段一律抛异常，由循环回给模型重试。 */
    AgentDecision parseDecision(String json) {
        Map<String, Object> args = parseArgs(json);
        Label label = Label.fromText(str(args.get("label")));
        if (label == Label.UNKNOWN) {
            throw new IllegalArgumentException("label must be one of bug/enhancement/documentation/question");
        }
        TriageAction action = TriageAction.fromText(str(args.get("action")));
        if (action == TriageAction.UNKNOWN) {
            throw new IllegalArgumentException("action must be one of "
                    + "assign_module/ask_reporter/triage_now");
        }
        if (action == TriageAction.CLOSE_DUPLICATE) {
            // schema 里已经没有这个动作了；文本兜底路径还想用它时，明确拒绝并给出替代做法
            throw new IllegalArgumentException("close_duplicate is disabled — the agent does not close issues. "
                    + "Name the suspected duplicate in evidence and use triage_now / assign_module instead.");
        }
        List<String> evidence = new ArrayList<>();
        Object ev = args.get("evidence");
        if (ev instanceof List<?> list) {
            for (Object o : list) {
                if (o != null && !String.valueOf(o).isBlank()) {
                    evidence.add(String.valueOf(o));
                }
            }
        }
        long duplicateOf = 0L;
        Object dup = args.get("duplicate_of");
        if (dup instanceof Number n) {
            duplicateOf = n.longValue();
        } else if (dup instanceof String s && !s.isBlank()) {
            try {
                duplicateOf = Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                duplicateOf = 0L;
            }
        }
        return new AgentDecision(label, action, duplicateOf, evidence, str(args.get("reply")));
    }

    /**
     * 模型没走终止工具、直接回了一段文本时的兜底。
     *
     * <p>不算正常路径：只要能解析出 label 就当可用，但仍然会在评测里单独统计
     * {@code no_tool_call} —— 这条路径的比例高，说明提示词或 schema 有问题。</p>
     */
    AgentDecision parseContent(String content) {
        if (content == null || content.isBlank()) {
            return AgentDecision.none();
        }
        Matcher m = JSON_OBJ.matcher(content);
        if (!m.find()) {
            return AgentDecision.none();
        }
        try {
            return parseDecision(m.group());
        } catch (RuntimeException e) {
            return AgentDecision.none();
        }
    }

    private Map<String, Object> assistantMessage(ChatTurn turn) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", "assistant");
        msg.put("content", turn.message().get("content"));
        msg.put("tool_calls", turn.toolCalls());
        return msg;
    }

    private Map<String, Object> toolMessage(String id, String content) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", "tool");
        msg.put("tool_call_id", id);
        msg.put("content", clip(content));
        return msg;
    }

    private static String clip(String s) {        String t = s == null ? "" : s;
        return t.length() <= MAX_TOOL_RESULT_CHARS ? t : t.substring(0, MAX_TOOL_RESULT_CHARS) + "…";
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    private static long msSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
