package com.cqupt.triage.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 字段名映射的回归测试。两个 bug 都在这里钉死：
 * {@code created_at} 不映射 → 时间全空；{@code label} 不映射 → few-shot 全变 unknown。
 */
class IssueTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void readsSnakeCaseCreatedAt() throws Exception {
        Issue i = mapper.readValue(
                "{\"number\":7,\"title\":\"t\",\"body\":\"b\",\"created_at\":\"2025-01-02T03:04:05Z\"}",
                Issue.class);
        assertEquals("2025-01-02T03:04:05Z", i.createdAt());
    }

    @Test
    void readsSingularLabel() throws Exception {
        Issue i = mapper.readValue(
                "{\"number\":7,\"title\":\"t\",\"body\":\"b\",\"label\":\"enhancement\"}", Issue.class);
        assertEquals("enhancement", i.goldLabel());
        assertTrue(i.hasLabels());
    }

    @Test
    void prefersLabelsArrayOverSingular() throws Exception {
        Issue i = mapper.readValue(
                "{\"number\":7,\"title\":\"t\",\"body\":\"b\",\"labels\":[\"bug\",\"mcp\"],\"label\":\"question\"}",
                Issue.class);
        assertEquals("bug", i.goldLabel());
    }

    @Test
    void unlabeledIssueReportsNoLabel() throws Exception {
        Issue i = mapper.readValue("{\"number\":7,\"title\":\"t\",\"body\":\"b\"}", Issue.class);
        assertEquals("", i.goldLabel());
        assertFalse(i.hasLabels());
    }

    @Test
    void fiveArgumentConstructorKeepsLabelEmpty() {
        Issue i = new Issue(1, "t", "b", "2025-01-01", java.util.List.of());
        assertEquals("", i.goldLabel());
    }
}
