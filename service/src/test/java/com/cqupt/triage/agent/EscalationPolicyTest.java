package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 闸门的每条规则都对应一种「one-shot 会错」的具体情形。
 *
 * <p>这里不测准确率（那要靠评测集），只测「该不该叫醒 Agent」这个布尔判断 ——
 * 因为它决定了成本，而成本是策略问题，不是模型问题。</p>
 */
class EscalationPolicyTest {

    private static final String TITLE = "Ollama client hangs on startup";
    private static final String BODY = "When I create the client the call blocks forever.";

    private EscalationPolicy policy(String mode) {
        return new EscalationPolicy(new AgentProperties(true, mode, 0, 0, 0, 0, null, null, 0));
    }

    private static List<SimilarIssue> hits(String... titles) {
        return java.util.Arrays.stream(titles)
                .map(t -> new SimilarIssue(1, t, 1.0))
                .toList();
    }

    @Test
    void confidentOneShotDoesNotEscalate() {
        EscalationPolicy.Decision d = policy("cascade").decide(
                Label.BUG,
                List.of(new SimilarIssue(9, "Add Voyage embedding provider", 5.0)),
                TITLE, BODY);
        assertFalse(d.escalate(), d.reason());
        assertTrue(d.reason().contains("confident"), d.reason());
    }

    @Test
    void unresolvedLabelEscalates() {
        EscalationPolicy.Decision d = policy("cascade").decide(Label.UNKNOWN, hits("x"), TITLE, BODY);
        assertTrue(d.escalate());
        assertTrue(d.reason().contains("unresolved"), d.reason());
    }

    @Test
    void emptyRetrievalEscalates() {
        EscalationPolicy.Decision d = policy("cascade").decide(Label.BUG, List.of(), TITLE, BODY);
        assertTrue(d.escalate());
        assertTrue(d.reason().contains("no retrieval"), d.reason());
    }

    @Test
    void nearDuplicateTitleEscalates() {
        EscalationPolicy.Decision d = policy("cascade").decide(
                Label.BUG, hits("Ollama client hangs on startup"), TITLE, BODY);
        assertTrue(d.escalate());
        assertTrue(d.reason().contains("near-duplicate"), d.reason());
    }

    @Test
    void reporterHintingDuplicateEscalates() {
        EscalationPolicy.Decision d = policy("cascade").decide(
                Label.BUG, hits("Something unrelated"), TITLE,
                "This looks like a duplicate of #1234, same stack trace.");
        assertTrue(d.escalate());
        assertTrue(d.reason().contains("reporter hints"), d.reason());
    }

    @Test
    void chineseDuplicateHintAlsoEscalates() {
        EscalationPolicy.Decision d = policy("cascade").decide(
                Label.BUG, hits("Something unrelated"), "启动超时", "这个问题之前已经有人提过了。");
        assertTrue(d.escalate());
        assertTrue(d.reason().contains("reporter hints"), d.reason());
    }

    @Test
    void offModeNeverEscalates() {
        EscalationPolicy.Decision d = policy("off").decide(Label.UNKNOWN, List.of(), TITLE, BODY);
        assertFalse(d.escalate());
        assertTrue(d.reason().contains("disabled"), d.reason());
    }

    @Test
    void alwaysModeEscalatesEvenWhenConfident() {
        EscalationPolicy.Decision d = policy("always").decide(
                Label.BUG, hits("Add Voyage embedding provider"), TITLE, BODY);
        assertTrue(d.escalate());
        assertTrue(d.reason().contains("always"), d.reason());
    }
}
