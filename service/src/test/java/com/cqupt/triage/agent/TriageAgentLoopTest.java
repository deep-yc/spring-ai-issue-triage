package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.llm.ChatTurn;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * 循环的每条分支都是「服务照样返回 200、结论悄悄变错」的位置，所以逐条钉住。
 *
 * <p>用假模型 + 假工具，不打网络：这里测的是编排语义（步数、预算、错误回灌、参数自纠），
 * 不是模型质量 —— 模型质量归评测集管。</p>
 */
class TriageAgentLoopTest {

    private static final Issue TARGET = new Issue(0, "MCP client hangs on startup",
            "blocks forever", "", List.of());
    private static final List<SimilarIssue> HITS = List.of(
            new SimilarIssue(6132, "MCP client hangs", 0.9));

    private static final String GOOD_DECISION = """
            {"label":"bug","action":"triage_now",
             "evidence":["#6132 same NPE in McpClient"],"reply":"Same failure as #6132; needs a fixed MCP client."}""";

    private TriageAgentLoop loop(ToolChatModel model, TriageTools tools, int maxSteps, int maxTools) {
        AgentProperties props = new AgentProperties(true, "cascade", maxSteps, maxTools, 5, 0.45, null, null, 0);
        return new TriageAgentLoop(model, tools, props, new ObjectMapper());
    }

    private TriageTools tools(TriageTool... tools) {
        TriageTools t = mock(TriageTools.class);
        given(t.all()).willReturn(List.of(tools));
        return t;
    }

    private static TriageTool echo(String name) {
        return new TriageTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "test tool";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of("type", "object", "properties", Map.of());
            }

            @Override
            public String execute(Map<String, Object> args) {
                return "ok:" + name;
            }
        };
    }

    private static TriageTool returning(String name, String result) {
        return new TriageTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "test tool";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of("type", "object", "properties", Map.of());
            }

            @Override
            public String execute(Map<String, Object> args) {
                return result;
            }
        };
    }

    @Test
    void closeDuplicateIsRejectedWithGuidance() {
        // v3 起把「自动关单」从动作集里删掉：真重复基率 2.7%，模型判 20%、precision 3.8%
        String dup = """
                {"label":"bug","action":"close_duplicate","duplicate_of":6132,
                 "evidence":["#6132 looks the same"],"reply":"dup"}""";
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.PROPOSE_DECISION, dup))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 4, 6).run(TARGET, HITS);

        assertTrue(run.steps().get(0).error(), "关单动作必须被拒");
        assertTrue(run.steps().get(0).result().contains("close_duplicate is disabled"));
        assertEquals(TriageAction.TRIAGE_NOW, run.decision().action(), "重试后应落到可用动作");
        assertEquals(0L, run.decision().duplicateOf());
    }

    @Test
    void decidesAfterOneToolCallAndKeepsTheTrace() {
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.SEARCH_ISSUES, "{\"query\":\"McpClient hangs\"}"))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(echo(TriageTools.SEARCH_ISSUES), echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 4, 6).run(TARGET, HITS);

        assertEquals(AgentRun.DECIDED, run.stopReason());
        assertEquals(Label.BUG, run.decision().label());
        assertEquals(TriageAction.TRIAGE_NOW, run.decision().action());
        assertEquals(0L, run.decision().duplicateOf());
        assertEquals(1, run.decision().evidence().size());
        assertEquals(2, run.steps().size());
        assertEquals(TriageTools.SEARCH_ISSUES, run.steps().get(0).tool());
        assertFalse(run.steps().get(0).error());
        assertEquals(1, run.toolCalls());
        // 第二次调用时，历史里必须有一条带 tool_calls 的 assistant 消息 + 一条 tool 结果
        List<Map<String, Object>> second = model.seen().get(1);
        assertTrue(second.stream().anyMatch(m -> "assistant".equals(m.get("role"))
                && m.get("tool_calls") != null));
        assertTrue(second.stream().anyMatch(m -> "tool".equals(m.get("role"))));
    }

    @Test
    void lastStepForcesTheTerminalTool() {
        // 真实跑 DeepSeek 时踩到的：模型连着看了 5 个候选、烧完预算都不收口，
        // 最后 stopReason=max_steps、一个判决都没有。所以最后一回合必须锁死 tool_choice。
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.SEARCH_ISSUES, "{\"query\":\"a\"}"))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(echo(TriageTools.SEARCH_ISSUES), echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 2, 6).run(TARGET, HITS);

        assertEquals(2, model.forced().size());
        assertNull(model.forced().get(0), "第一回合不强制");
        assertEquals(TriageTools.PROPOSE_DECISION, model.forced().get(1), "最后一回合必须强制收口");
        assertEquals(AgentRun.DECIDED, run.stopReason());
        assertTrue(run.decision().usable());
    }

    @Test
    void exhaustedBudgetAlsoForcesTheTerminalTool() {
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.SEARCH_ISSUES, "{\"query\":\"a\"}"))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(echo(TriageTools.SEARCH_ISSUES), echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 4, 1).run(TARGET, HITS);

        assertEquals(TriageTools.PROPOSE_DECISION, model.forced().get(1),
                "工具预算见底时也不能让模型继续查");
        assertEquals(AgentRun.DECIDED, run.stopReason());
    }

    @Test
    void harvestRecoversAfterAnInvalidForcedDecision() {
        // v1-v3 里 15-20% 的样本死在这里：最后一回合判决不合法，没有回合可自纠
        String bad = """
                {"label":"crash","action":"triage_now","evidence":["x"],"reply":"r"}""";
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.PROPOSE_DECISION, bad))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        AgentRun run = loop(model, tools(echo(TriageTools.PROPOSE_DECISION)), 1, 6).run(TARGET, HITS);

        assertEquals(AgentRun.DECIDED, run.stopReason(), "收口后的补交回合应该救回来");
        assertEquals(TriageAction.TRIAGE_NOW, run.decision().action());
        assertEquals(2, run.steps().size(), "一次非法判决 + 一次补交");
        assertTrue(run.steps().get(1).result().contains("harvest"));
    }

    @Test
    void harvestGivesUpAfterTwoAttempts() {
        String bad = """
                {"label":"crash","action":"triage_now","evidence":["x"],"reply":"r"}""";
        StubModel model = new StubModel().then(toolCall(TriageTools.PROPOSE_DECISION, bad));

        AgentRun run = loop(model, tools(echo(TriageTools.PROPOSE_DECISION)), 1, 6).run(TARGET, HITS);

        assertEquals(AgentRun.MAX_STEPS, run.stopReason());
        assertEquals(3, run.steps().size(), "1 次原回合 + 2 次补交，全部失败");
        assertFalse(run.decision().usable());
    }

    @Test
    void stopsAtMaxStepsWithoutInventingADecision() {
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.SEARCH_ISSUES, "{\"query\":\"a\"}"));

        TriageTools tools = tools(echo(TriageTools.SEARCH_ISSUES), echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 2, 6).run(TARGET, HITS);

        assertEquals(AgentRun.MAX_STEPS, run.stopReason());
        assertEquals(2, run.steps().size());
        assertEquals(2, run.toolCalls());
        assertFalse(run.decision().usable(), "没结论就是没结论，不能编一个");
    }

    @Test
    void toolFailureIsFedBackInsteadOfAborting() {
        TriageTool broken = new TriageTool() {
            @Override
            public String name() {
                return TriageTools.GET_ISSUE;
            }

            @Override
            public String description() {
                return "broken";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of("type", "object", "properties", Map.of());
            }

            @Override
            public String execute(Map<String, Object> args) {
                throw new IllegalStateException("github 403");
            }
        };
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.GET_ISSUE, "{\"number\":6132}"))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(broken, echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 4, 6).run(TARGET, HITS);

        assertTrue(run.steps().get(0).error());
        assertTrue(run.steps().get(0).result().contains("github 403"));
        assertEquals(AgentRun.DECIDED, run.stopReason());
        assertTrue(model.seen().get(1).stream()
                        .filter(m -> "tool".equals(m.get("role")))
                        .anyMatch(m -> String.valueOf(m.get("content")).contains("github 403")),
                "工具错误要回灌给模型，让它自己换查询");
    }

    @Test
    void invalidDecisionAsksTheModelToFixIt() {
        String badLabel = """
                {"label":"crash","action":"triage_now","evidence":["x"],"reply":"r"}""";
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.PROPOSE_DECISION, badLabel))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 4, 6).run(TARGET, HITS);

        assertEquals(AgentRun.DECIDED, run.stopReason());
        assertEquals(TriageAction.TRIAGE_NOW, run.decision().action());
        assertTrue(run.steps().get(0).error(), "非法判决要留痕，不能静默重试");
        assertTrue(run.steps().get(0).result().contains("label must be"));
        assertTrue(model.seen().get(1).stream()
                        .anyMatch(m -> String.valueOf(m.get("content")).contains("invalid decision")),
                "要明确告诉模型哪里不合法");
    }

    @Test
    void malformedJsonFallsBackToNoDecision() {
        StubModel model = new StubModel().then(content("I think it is a bug, not sure."));
        AgentRun run = loop(model, tools(echo(TriageTools.SEARCH_ISSUES)), 4, 6).run(TARGET, HITS);

        assertEquals(AgentRun.NO_TOOL_CALL, run.stopReason());
        assertFalse(run.decision().usable());
        assertEquals(0, run.steps().size());
    }

    @Test
    void plainTextDecisionIsAcceptedButLeavesNoTrace() {
        String text = "here: {\"label\":\"enhancement\",\"action\":\"triage_now\","
                + "\"evidence\":[\"no duplicate found\"],\"reply\":\"ok\"}";
        StubModel model = new StubModel().then(content(text));
        AgentRun run = loop(model, tools(echo(TriageTools.SEARCH_ISSUES)), 4, 6).run(TARGET, HITS);

        // 能解析出来就算可用；但这条路径没有任何工具证据，steps 为空 ——
        // 它的占比一高，就说明提示词/schema 有问题，评测里要单独看
        assertEquals(AgentRun.DECIDED, run.stopReason());
        assertEquals(Label.ENHANCEMENT, run.decision().label());
        assertEquals(0, run.toolCalls());
    }

    @Test
    void unknownToolIsReportedToTheModel() {
        StubModel model = new StubModel()
                .then(toolCall("lookup_everything", "{}"))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        AgentRun run = loop(model, tools(echo(TriageTools.SEARCH_ISSUES),
                echo(TriageTools.PROPOSE_DECISION)), 4, 6).run(TARGET, HITS);

        assertTrue(run.steps().get(0).error());
        assertTrue(run.steps().get(0).result().contains("unknown tool"));
        assertEquals(AgentRun.DECIDED, run.stopReason());
    }

    @Test
    void toolBudgetIsEnforcedButEveryCallStillGetsAResponse() {
        StubModel model = new StubModel()
                .then(toolCall(TriageTools.SEARCH_ISSUES, "{\"query\":\"a\"}"))
                .then(toolCall(TriageTools.SEARCH_ISSUES, "{\"query\":\"b\"}"))
                .then(toolCall(TriageTools.PROPOSE_DECISION, GOOD_DECISION));

        TriageTools tools = tools(echo(TriageTools.SEARCH_ISSUES), echo(TriageTools.PROPOSE_DECISION));
        AgentRun run = loop(model, tools, 4, 1).run(TARGET, HITS);

        assertEquals(1, run.toolCalls(), "预算只有一次，第二次不该执行");
        assertTrue(model.seen().get(2).stream()
                        .anyMatch(m -> String.valueOf(m.get("content")).contains("budget exhausted")),
                "超预算也要回一条 tool 消息，否则下一轮请求不合法");
    }

    // ---- 测试替身 ----

    private static ChatTurn toolCall(String name, String argsJson) {
        Map<String, Object> fn = Map.of("name", name, "arguments", argsJson);
        Map<String, Object> raw = Map.of("id", "call_" + name, "type", "function", "function", fn);
        return new ChatTurn(Map.of("tool_calls", List.of(raw)), "tool_calls");
    }

    private static ChatTurn content(String text) {
        return new ChatTurn(Map.of("content", text), "stop");
    }

    private static final class StubModel implements ToolChatModel {

        private final Deque<ChatTurn> turns = new ArrayDeque<>();
        private final List<List<Map<String, Object>>> seen = new ArrayList<>();
        private final List<String> forced = new ArrayList<>();

        StubModel then(ChatTurn turn) {
            turns.add(turn);
            return this;
        }

        @Override
        public ChatTurn call(List<Map<String, Object>> messages, List<Map<String, Object>> tools,
                             String forcedTool) {
            seen.add(List.copyOf(messages));
            forced.add(forcedTool);
            if (turns.isEmpty()) {
                throw new IllegalStateException("stub has no more turns");
            }
            return turns.size() > 1 ? turns.poll() : turns.peek();
        }

        List<List<Map<String, Object>>> seen() {
            return seen;
        }

        List<String> forced() {
            return forced;
        }
    }
}
