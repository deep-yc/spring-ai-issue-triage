package com.cqupt.triage.web;

import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.service.TriageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 只加载 Web 层，TriageService 用 mock —— 这样 CI 不需要 data/ 和 API key。
 */
@WebMvcTest(TriageController.class)
class TriageControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TriageService service;

    @Test
    void triageReturnsLabelAndSimilarIssues() throws Exception {
        given(service.triage(anyLong(), anyString(), anyString())).willReturn(
                new TriageResult(Label.BUG,
                        List.of(new SimilarIssue(42, "MCP client hangs on startup", 1.5)), 12L, false));

        mvc.perform(post("/api/triage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"MCP client hangs\",\"body\":\"blocks forever\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("bug"))
                .andExpect(jsonPath("$.latencyMs").value(12))
                .andExpect(jsonPath("$.cacheHit").value(false))
                .andExpect(jsonPath("$.similar[0].number").value(42));
    }

    @Test
    void blankTitleIsRejectedByValidation() throws Exception {
        mvc.perform(post("/api/triage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \",\"body\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void similarEndpointDelegates() throws Exception {
        given(service.similar(anyString(), anyInt()))
                .willReturn(List.of(new SimilarIssue(7, "ollama timeout", 9.9)));

        mvc.perform(get("/api/similar").param("q", "ollama timeout").param("k", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].number").value(7));
    }

    @Test
    void statsExposesCorpusSize() throws Exception {
        given(service.corpusSize()).willReturn(3027);
        given(service.recordCount()).willReturn(12L);

        mvc.perform(get("/api/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.corpusSize").value(3027))
                .andExpect(jsonPath("$.records").value(12));
    }

    @Test
    void batchDelegatesAndReturnsCounts() throws Exception {
        given(service.triageBatch(org.mockito.ArgumentMatchers.anyList())).willReturn(
                new BatchTriageResponse(2, 1, 1, 42L, java.util.List.of(
                        new BatchTriageResponse.Item("a", "bug", 10L, false, null),
                        new BatchTriageResponse.Item("b", null, 0L, false, "boom"))));

        mvc.perform(post("/api/triage/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"title\":\"a\"},{\"title\":\"b\",\"body\":\"x\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.ok").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.results[1].error").value("boom"));
    }

    @Test
    void similarDefaultsToLexicalAndRoutesHybridOnDemand() throws Exception {
        given(service.similar(anyString(), anyInt()))
                .willReturn(List.of(new SimilarIssue(7, "lexical hit", 9.9)));
        given(service.similarHybrid(anyString(), anyInt()))
                .willReturn(List.of(new SimilarIssue(11, "hybrid hit", 0.03)));

        mvc.perform(get("/api/similar").param("q", "x"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].number").value(7));

        mvc.perform(get("/api/similar").param("q", "x").param("mode", "hybrid"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].number").value(11));

        org.mockito.Mockito.verify(service).similarHybrid("x", 5);
    }

    @Test
    void emptyBatchIsRejected() throws Exception {
        mvc.perform(post("/api/triage/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[]}"))
                .andExpect(status().isBadRequest());
    }
}
