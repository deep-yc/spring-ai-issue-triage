package com.cqupt.triage.agent;

import com.cqupt.triage.domain.AgentTraceRecord;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.repository.AgentTraceRepository;
import com.cqupt.triage.service.TriageRecordWriter;
import com.cqupt.triage.service.TriageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 级联语义：便宜的先跑，贵的只在该跑的时候跑，Agent 挂了退回 one-shot。
 *
 * <p>这几条如果写错，表现是「服务一切正常、账单翻三倍」或「标签悄悄变了」，
 * 都不会抛异常 —— 所以必须用测试钉住。</p>
 */
class AgentTriageServiceTest {

    private TriageService triage;
    private TriageAgentLoop loop;
    private TriageRecordWriter writer;
    private AgentTraceRepository traces;

    private static final String TITLE = "MCP client hangs on startup";
    private static final String BODY = "the call blocks forever";

    @BeforeEach
    void setUp() {
        triage = mock(TriageService.class);
        loop = mock(TriageAgentLoop.class);
        writer = mock(TriageRecordWriter.class);
        traces = mock(AgentTraceRepository.class);
    }

    private AgentTriageService service(String mode) {
        AgentProperties props = new AgentProperties(true, mode, 4, 6, 5, 0.45, null, null, 0);
        return new AgentTriageService(triage, loop, new EscalationPolicy(props),
                writer, traces, new ObjectMapper());
    }

    private static List<SimilarIssue> unrelatedHit() {
        return List.of(new SimilarIssue(11, "Add Voyage embedding provider", 3.2));
    }

    private void oneShot(Label label, List<SimilarIssue> similar) {
        given(triage.triage(anyLong(), anyString(), anyString()))
                .willReturn(new TriageResult(label, similar, 7L, false));
    }

    @Test
    void confidentOneShotSkipsTheAgentEntirely() {
        oneShot(Label.BUG, unrelatedHit());

        AgentTriageResult r = service("cascade").triage(0, TITLE, BODY);

        assertFalse(r.escalated());
        assertEquals(Label.BUG, r.label());
        assertEquals(0, r.toolCalls());
        assertTrue(r.steps().isEmpty());
        verify(loop, never()).run(any(), any());
        verify(traces, never()).save(any());
    }

    @Test
    void unresolvedLabelEscalatesAndUsesTheAgentLabel() {
        oneShot(Label.UNKNOWN, unrelatedHit());
        AgentDecision decision = new AgentDecision(Label.ENHANCEMENT, TriageAction.TRIAGE_NOW, 0L,
                List.of("no matching defect found"), "Looks like a feature request.");
        given(loop.run(any(), any())).willReturn(new AgentRun(decision,
                List.of(new AgentStep(1, TriageTools.SEARCH_ISSUES, "{}", "2 hits", 5, false)),
                AgentRun.DECIDED, 1, 900L));

        AgentTriageResult r = service("cascade").triage(0, TITLE, BODY);

        assertTrue(r.escalated());
        assertEquals(Label.UNKNOWN, r.oneShotLabel());
        assertEquals(Label.ENHANCEMENT, r.label(), "Agent 的结论要覆盖 one-shot");
        assertEquals(TriageAction.TRIAGE_NOW, r.action());
        assertEquals(AgentRun.DECIDED, r.stopReason());
        assertEquals(1, r.steps().size());
        verify(writer).update(any(), eq("enhancement"), anyLong(), anyBoolean());
        verify(traces).save(any(AgentTraceRecord.class));
    }

    @Test
    void decisionReplacesTheOneShotLabelAndKeepsEvidence() {
        oneShot(Label.BUG, List.of(new SimilarIssue(6132, "MCP client hangs on startup", 21.0)));
        AgentDecision decision = new AgentDecision(Label.ENHANCEMENT, TriageAction.TRIAGE_NOW, 0L,
                List.of("#6132 same stack trace"), "Related to #6132; needs a reproducer.");
        given(loop.run(any(), any())).willReturn(new AgentRun(decision,
                List.of(new AgentStep(1, TriageTools.GET_ISSUE, "{\"number\":6132}", "same NPE", 4, false),
                        new AgentStep(2, TriageTools.PROPOSE_DECISION, "{}", "terminal", 0, false)),
                AgentRun.DECIDED, 1, 1200L));

        AgentTriageResult r = service("cascade").triage(0, TITLE, BODY);

        assertTrue(r.escalated());
        assertEquals(Label.ENHANCEMENT, r.label());
        assertEquals(TriageAction.TRIAGE_NOW, r.action());
        assertEquals(0L, r.duplicateOf());
        assertEquals(1, r.evidence().size());
        assertTrue(r.replyDraft().contains("#6132"));
    }

    @Test
    void agentFailureDegradesToTheOneShotLabel() {
        oneShot(Label.BUG, List.of(new SimilarIssue(6132, "MCP client hangs on startup", 21.0)));
        given(loop.run(any(), any())).willThrow(new IllegalStateException("LLM 502"));

        AgentTriageResult r = service("cascade").triage(0, TITLE, BODY);

        assertTrue(r.escalated(), "尝试过升级，所以 escalated 仍为 true");
        assertEquals(Label.BUG, r.label(), "失败时不能把标签弄丢");
        assertEquals(AgentRun.DEGRADED, r.stopReason());
        assertEquals(0, r.toolCalls());
        verify(writer).update(any(), eq("bug"), anyLong(), anyBoolean());
    }

    @Test
    void offModeNeverCallsTheAgent() {
        oneShot(Label.UNKNOWN, List.of());

        AgentTriageResult r = service("off").triage(0, TITLE, BODY);

        assertFalse(r.escalated());
        assertEquals(Label.UNKNOWN, r.label());
        verify(loop, never()).run(any(), any());
    }

    @Test
    void traceIsPersistedWithTheEscalationReason() {
        oneShot(Label.BUG, List.of(new SimilarIssue(6132, "MCP client hangs on startup", 21.0)));
        given(loop.run(any(), any())).willReturn(new AgentRun(AgentDecision.none(),
                List.of(), AgentRun.MAX_STEPS, 2, 800L));

        service("cascade").triage(0, TITLE, BODY);

        ArgumentCaptor<AgentTraceRecord> captor = ArgumentCaptor.forClass(AgentTraceRecord.class);
        verify(traces).save(captor.capture());
        AgentTraceRecord saved = captor.getValue();
        assertTrue(saved.isEscalated());
        assertEquals("max_steps", saved.getStopReason());
        // 升级原因是闸门的，不是模型的停止原因 —— 这两个字段曾经被写成同一个值
        assertTrue(saved.getEscalationReason().contains("near-duplicate"),
                saved.getEscalationReason());
        assertTrue(saved.getStepsJson().startsWith("["), saved.getStepsJson());
    }
}
