package com.cqupt.triage.agent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 标题重合度是级联闸门里唯一与检索分数无关的信号，阈值语义必须钉住。 */
class TitleOverlapTest {

    @Test
    void identicalTitlesScoreOne() {
        assertEquals(1.0, TitleOverlap.jaccard(
                "MCP client hangs on startup",
                "MCP client hangs on startup"), 1e-9);
    }

    @Test
    void unrelatedTitlesScoreZero() {
        assertEquals(0.0, TitleOverlap.jaccard(
                "Ollama read timeout",
                "Add Voyage embedding provider"), 1e-9);
    }

    @Test
    void stopwordsDoNotInflate() {
        // the / the 都是停用词，不该把两条不相干的标题抬起来
        double score = TitleOverlap.jaccard("the timeout in the client", "the timeout of the server");
        assertTrue(score > 0.0, "共享 timeout 应该有一点重合");
        assertTrue(score < 0.6, "但停用词不能把分数抬到「疑似重复」区间，实际=" + score);
    }

    @Test
    void maxPicksTheClosestCandidate() {
        double max = TitleOverlap.max("Ollama client hangs forever", java.util.List.of(
                "Add Voyage embedding",
                "Ollama client hangs on startup",
                "MCP transport error"));
        assertTrue(max >= 0.45, "第二条应该被判成疑似重复，实际=" + max);
    }

    @Test
    void singleCjkCharsStillOverlap() {
        // 中文标题按单字入词：4/6 个共同字 → Jaccard = 2/3
        assertEquals(2.0 / 3.0, TitleOverlap.jaccard("启动超时问题", "启动超时"), 1e-9);
    }
}
