package com.cqupt.triage.repository;

import com.cqupt.triage.domain.AgentTraceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Agent trace 的读写。回放/归因按时间倒序取最近若干条。 */
public interface AgentTraceRepository extends JpaRepository<AgentTraceRecord, Long> {

    List<AgentTraceRecord> findTop20ByOrderByIdDesc();
}
