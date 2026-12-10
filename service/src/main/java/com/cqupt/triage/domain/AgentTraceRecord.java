package com.cqupt.triage.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 一次 Agent 运行的痕迹。
 *
 * <p>只给升级到 Agent 的样本写，一次一行；{@code stepsJson} 是步骤数组的原样 JSON。
 * 落库的目的是回放与事后归因：出了问题要能回答「模型当时查了什么、工具回了什么」，
 * 而不是只剩一个标签。</p>
 */
@Entity
@Table(name = "agent_trace")
public class AgentTraceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Column(length = 32)
    private String oneShotLabel;

    @Column(length = 32)
    private String finalLabel;

    @Column(length = 32)
    private String action;

    private long duplicateOf;

    private boolean escalated;

    @Column(length = 64)
    private String escalationReason;

    @Column(length = 32)
    private String stopReason;

    private int toolCalls;

    private long latencyMs;

    /** 步骤 JSON，截断到 20000 字符：够放 4 步的工具摘要，又不至于把库撑爆。 */
    @Column(length = 20000)
    private String stepsJson;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected AgentTraceRecord() {
    }

    public AgentTraceRecord(String fingerprint, String oneShotLabel, String finalLabel, String action,
                            long duplicateOf, boolean escalated, String escalationReason,
                            String stopReason, int toolCalls, long latencyMs, String stepsJson,
                            Instant createdAt) {
        this.fingerprint = fingerprint;
        this.oneShotLabel = oneShotLabel;
        this.finalLabel = finalLabel;
        this.action = action;
        this.duplicateOf = duplicateOf;
        this.escalated = escalated;
        this.escalationReason = escalationReason;
        this.stopReason = stopReason;
        this.toolCalls = toolCalls;
        this.latencyMs = latencyMs;
        this.stepsJson = stepsJson;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public String getOneShotLabel() {
        return oneShotLabel;
    }

    public String getFinalLabel() {
        return finalLabel;
    }

    public String getAction() {
        return action;
    }

    public long getDuplicateOf() {
        return duplicateOf;
    }

    public boolean isEscalated() {
        return escalated;
    }

    public String getEscalationReason() {
        return escalationReason;
    }

    public String getStopReason() {
        return stopReason;
    }

    public int getToolCalls() {
        return toolCalls;
    }

    public long getLatencyMs() {
        return latencyMs;
    }

    public String getStepsJson() {
        return stepsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
