package com.cqupt.triage.agent;

import com.cqupt.triage.domain.AgentTraceRecord;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.repository.AgentTraceRepository;
import com.cqupt.triage.service.TriageRecordWriter;
import com.cqupt.triage.service.TriageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * 级联分诊：**先 one-shot，拿不准才叫 Agent**。
 *
 * <p>不清一色走 Agent，是算过账的：一次 Agent 是 2-4 次模型调用，而 one-shot 在大部分样本上
 * 已经稳；真正贵的错误集中在「重复判定」和「标签解析失败」两类，{{@link EscalationPolicy}}
 * 就只把这两类放行。这样平均成本可控，而且升级比例本身是个可调旋钮、可量化。</p>
 *
 * <p>失败语义：Agent 任何异常都退回 one-shot 的结论，{@code stopReason=degraded}。
 * 分诊可以变差，不能因为要查证而挂掉。</p>
 */
@Service
public class AgentTriageService {

    private static final Logger log = LoggerFactory.getLogger(AgentTriageService.class);

    private final TriageService triage;
    private final TriageAgentLoop loop;
    private final EscalationPolicy policy;
    private final TriageRecordWriter writer;
    private final AgentTraceRepository traces;
    private final ObjectMapper mapper;

    public AgentTriageService(TriageService triage, TriageAgentLoop loop, EscalationPolicy policy,
                              TriageRecordWriter writer, AgentTraceRepository traces, ObjectMapper mapper) {
        this.triage = triage;
        this.loop = loop;
        this.policy = policy;
        this.writer = writer;
        this.traces = traces;
        this.mapper = mapper;
    }

    public AgentTriageResult triage(long number, String title, String body) {
        long start = System.nanoTime();

        // one-shot 同时负责首次落库（缓存命中也走这条，行为与 /api/triage 一致）
        TriageResult base = triage.triage(number, title, body);
        AgentOutcome outcome = decide(base, title, body, policy);
        long latency = (System.nanoTime() - start) / 1_000_000L;

        AgentRun run = outcome.run();
        AgentDecision decision = outcome.decision();
        if (run != null) {
            String fingerprint = TriageService.fingerprint(title, body);
            updateRecord(fingerprint, outcome.label(), latency, base.cacheHit());
            saveTrace(fingerprint, base.label(), outcome.label(), decision, run, latency, outcome.reason());
        }

        return new AgentTriageResult(
                outcome.escalated(),
                outcome.reason(),
                base.label(),
                outcome.label(),
                decision.action(),
                decision.duplicateOf(),
                decision.evidence(),
                decision.replyDraft(),
                run == null ? "" : run.stopReason(),
                run == null ? List.of() : run.steps(),
                run == null ? 0 : run.toolCalls(),
                latency,
                base.cacheHit(),
                base.similar());
    }

    /**
     * 闸门 + Agent，不落库。评测与端点共用，避免两条链路口径漂移。
     *
     * <p>{@code effective} 允许评测换一种策略实例（off / cascade / always）而不改全局配置。</p>
     */
    public AgentOutcome decide(TriageResult base, String title, String body, EscalationPolicy effective) {
        EscalationPolicy.Decision gate = effective.decide(base.label(), base.similar(), title, body);
        if (!gate.escalate()) {
            return AgentOutcome.notEscalated(gate.reason(), base.label());
        }
        AgentRun run;
        try {
            run = loop.run(new Issue(0, title, body, "", List.of()), base.similar());
        } catch (RuntimeException e) {
            log.warn("agent run failed, falling back to one-shot: {}", e.toString());
            run = new AgentRun(AgentDecision.none(), List.of(), AgentRun.DEGRADED, 0, 0L);
        }
        AgentDecision decision = run.decision();
        Label label = decision.label() != Label.UNKNOWN ? decision.label() : base.label();
        return new AgentOutcome(true, gate.reason(), decision, run, label);
    }

    /** 落库失败不应该让分诊失败：标签已经算出来了，只是少一行记录。 */
    private void updateRecord(String fingerprint, Label label, long latencyMs, boolean cacheHit) {
        try {
            writer.update(fingerprint, label.text(), latencyMs, cacheHit);
        } catch (RuntimeException e) {
            log.warn("failed to update triage record: {}", e.toString());
        }
    }

    private void saveTrace(String fingerprint, Label oneShot, Label fin, AgentDecision decision,
                           AgentRun run, long latencyMs, String escalationReason) {
        try {
            String stepsJson = mapper.writeValueAsString(run.steps());
            if (stepsJson.length() > 20000) {
                stepsJson = stepsJson.substring(0, 20000);
            }
            traces.save(new AgentTraceRecord(
                    fingerprint, oneShot.text(), fin.text(), decision.action().text(),
                    decision.duplicateOf(), true, escalationReason, run.stopReason(),
                    run.toolCalls(), latencyMs, stepsJson, Instant.now()));
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("failed to persist agent trace: {}", e.toString());
        }
    }

    public List<AgentTraceRecord> recentTraces() {
        return traces.findTop20ByOrderByIdDesc();
    }
}
