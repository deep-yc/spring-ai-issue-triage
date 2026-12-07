package com.cqupt.triage.repository;

import com.cqupt.triage.domain.TriageRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TriageRecordRepository extends JpaRepository<TriageRecord, Long> {

    Optional<TriageRecord> findByFingerprint(String fingerprint);

    long countByLabel(String label);
}
