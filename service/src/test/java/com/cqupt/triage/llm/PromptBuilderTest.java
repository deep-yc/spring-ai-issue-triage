package com.cqupt.triage.llm;

import com.cqupt.triage.domain.Issue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 提示词渲染的回归测试。
 *
 * <p>最重要的一条：示例必须渲染成真实标签。曾经因为只读 {@code labels} 数组、
 * 不读单数 {@code label}，12 条 few-shot 全部渲染成 {@code {"label": "unknown"}}，
 * 于是「12-shot 没用」的结论其实是被一个解析 bug 造出来的。</p>
 */
class PromptBuilderTest {

    private final PromptBuilder builder = new PromptBuilder();

    private Issue shot(long number, String label) {
        return new Issue(number, "shot " + number, "body", "2025-01-01", List.of(), label);
    }

    private String userContent(List<Issue> examples) {
        List<Map<String, String>> msgs = builder.build(examples,
                new Issue(999, "target title", "target body", "2025-02-01", List.of()));
        return msgs.get(1).get("content");
    }

    @Test
    void rendersRealLabelsNotUnknown() {
        String content = userContent(List.of(shot(1, "bug"), shot(2, "enhancement")));
        assertTrue(content.contains("Answer: {\"label\": \"bug\"}"), content);
        assertTrue(content.contains("Answer: {\"label\": \"enhancement\"}"), content);
        assertFalse(content.contains("\"unknown\""), content);
    }

    @Test
    void unlabeledExampleFallsBackToUnknownExplicitly() {
        Issue noLabel = new Issue(3, "t", "b", "2025-01-01", List.of());
        String content = userContent(List.of(noLabel));
        assertTrue(content.contains("\"unknown\""), content);
    }

    @Test
    void keepsTargetSectionAndInstruction() {
        String content = userContent(List.of(shot(1, "bug")));
        assertTrue(content.contains("### Issue #999"));
        assertTrue(content.contains("Reply with JSON only."));
        assertTrue(content.contains("target title"));
    }

    @Test
    void exampleBodyIsClipped() {
        Issue longBody = new Issue(4, "t", "x".repeat(5000), "2025-01-01", List.of(), "bug");
        String content = userContent(List.of(longBody));
        assertTrue(content.contains("...[truncated]"), "示例正文应被截断");
    }
}
