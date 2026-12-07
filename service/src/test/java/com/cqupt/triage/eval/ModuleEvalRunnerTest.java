package com.cqupt.triage.eval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.llm.PromptBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 模块任务的口径与提示词渲染。 */
class ModuleEvalRunnerTest {

    @Test
    void parsesModuleLabelsThatContainSpaces() {
        // 用四类任务的 LabelParser 会把 "vector store" 解析成 unknown —— 这里必须自己解析
        assertEquals("vector store", ModuleEvalRunner.parseModule("{\"label\": \"vector store\"}"));
        assertEquals("chat memory", ModuleEvalRunner.parseModule("```json\n{\"label\":\"chat memory\"}\n```"));
        assertEquals("tool calling", ModuleEvalRunner.parseModule("{\"label\": \"Tool Calling\"}"));
    }

    @Test
    void fallsBackToScanningTheTextAndNeverThrows() {
        assertEquals("mcp", ModuleEvalRunner.parseModule("This looks like an MCP transport issue"));
        assertEquals("unknown", ModuleEvalRunner.parseModule(""));
        assertEquals("unknown", ModuleEvalRunner.parseModule(null));
        assertEquals("unknown", ModuleEvalRunner.parseModule("{\"label\": \"not-a-module\"}"));
    }

    @Test
    void macroF1IgnoresLabelsThatNeverAppear() {
        // 只出现 2 类时，macro-F1 只对这两类求平均 —— 把 11 类全算进去会把分数稀释掉
        List<String> gold = List.of("mcp", "mcp", "vector store", "vector store");
        List<String> pred = List.of("mcp", "mcp", "vector store", "other");
        assertEquals(0.75, ModuleEvalRunner.accuracy(gold, pred), 1e-9);
        assertTrue(ModuleEvalRunner.macroF1(gold, pred) < 0.75);
    }

    @Test
    void perfectPredictionScoresOne() {
        List<String> gold = List.of("mcp", "other", "embedding");
        assertEquals(1.0, ModuleEvalRunner.macroF1(gold, gold), 1e-9);
    }

    @Test
    void modulePromptCarriesTheOtherEscapeHatch() {
        assertTrue(PromptBuilder.SYSTEM_MODULE_V2.contains("Step 1"));
        assertTrue(PromptBuilder.SYSTEM_MODULE_V2.contains("\"other\" is a valid and COMMON answer"));
        assertEquals(11, PromptBuilder.MODULE_LABELS.size());
    }

    @Test
    void exampleLabelComesFromTheSingularField() {
        // 模块语料里 labels[0] 常常是 "help wanted" 之类的非模块标签，
        // 所以示例构造必须清空 labels 只留单数 label，否则示例答案会渲染成错的模块
        Issue shot = new Issue(1, "Add MongoDB Atlas Vector Store", "pgvector-like", "2025-01-01",
                List.of(), "vector store");
        PromptBuilder builder = new PromptBuilder();
        List<Map<String, String>> msgs = builder.build(PromptBuilder.SYSTEM_MODULE_V2,
                List.of(shot), new Issue(2, "t", "b", "2025-01-02", List.of()));
        String user = msgs.get(1).get("content");
        assertTrue(user.contains("Answer: {\"label\": \"vector store\"}"), user);
        assertFalse(user.contains("unknown"), user);
    }
}
