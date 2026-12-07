package com.cqupt.triage.service;

import com.cqupt.triage.domain.TriageRecord;
import com.cqupt.triage.repository.TriageRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * 负责把分诊结果写进库。
 *
 * <p><b>为什么单独一个类、而且用 REQUIRES_NEW：</b>
 * 批量分诊会并发插入同一份内容。唯一键冲突抛出的
 * {@code DataIntegrityViolationException} 会把当前事务标记成 rollback-only，
 * 如果插入和外层逻辑共用一个事务，冲突之后就没法再改成 update 了。
 * 拆成独立事务后，冲突只影响这一小段，外层还能接着走更新分支。</p>
 */
@Service
public class TriageRecordWriter {

    private final TriageRecordRepository repository;

    public TriageRecordWriter(TriageRecordRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insert(String fingerprint, String label, long latencyMs, boolean cacheHit) {
        Instant now = Instant.now();
        repository.saveAndFlush(new TriageRecord(fingerprint, label, latencyMs, cacheHit, now));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void update(String fingerprint, String label, long latencyMs, boolean cacheHit) {
        repository.findByFingerprint(fingerprint).ifPresent(rec -> {
            rec.setLabel(label);
            rec.setLatencyMs(latencyMs);
            rec.setCacheHit(cacheHit);
            rec.setUpdatedAt(Instant.now());
            repository.save(rec);
        });
    }
}
