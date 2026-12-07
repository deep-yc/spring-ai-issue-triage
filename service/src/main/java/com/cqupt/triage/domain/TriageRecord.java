package com.cqupt.triage.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * 一次分诊的落库记录。
 *
 * <p>用 {@code fingerprint}（标题+正文的 SHA-256）做唯一键：
 * 同样的内容重复分诊只保留一行，而不是每次追加。</p>
 */
@Entity
@Table(name = "triage_record",
        uniqueConstraints = @UniqueConstraint(name = "uk_triage_fingerprint", columnNames = "fingerprint"))
public class TriageRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64, updatable = false)
    private String fingerprint;

    @Column(length = 32)
    private String label;

    private long latencyMs;

    private boolean cacheHit;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected TriageRecord() {
    }

    public TriageRecord(String fingerprint, String label, long latencyMs, boolean cacheHit, Instant now) {
        this.fingerprint = fingerprint;
        this.label = label;
        this.latencyMs = latencyMs;
        this.cacheHit = cacheHit;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public long getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(long latencyMs) {
        this.latencyMs = latencyMs;
    }

    public boolean isCacheHit() {
        return cacheHit;
    }

    public void setCacheHit(boolean cacheHit) {
        this.cacheHit = cacheHit;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
