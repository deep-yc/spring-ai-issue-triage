package com.cqupt.triage.web;

import com.cqupt.triage.agent.AgentTriageResult;
import com.cqupt.triage.agent.AgentTriageService;
import com.cqupt.triage.domain.AgentTraceRecord;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.service.TriageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Triage", description = "Issue 类型判定与近重复检索")
public class TriageController {

    private final TriageService service;
    private final AgentTriageService agent;

    public TriageController(TriageService service, AgentTriageService agent) {
        this.service = service;
        this.agent = agent;
    }

    /** 给一条新 issue 出分诊建议：类型 + 最相似的历史 issue。 */
    @PostMapping("/triage")
    @Operation(summary = "分诊一条 issue",
            description = "返回类型判定与最相似的 5 条历史 issue。重复内容会命中缓存（cacheHit=true）。")
    public TriageResponse triage(@Valid @RequestBody TriageRequest req) {
        TriageResult r = service.triage(0L, req.title(), req.body() == null ? "" : req.body());
        return new TriageResponse(r.label().text(), r.similar(), r.latencyMs(), r.cacheHit());
    }

    /**
     * 级联分诊：先 one-shot，拿不准才升级成语义 Agent（会调工具查证）。
     *
     * <p>响应里带 {@code escalated} 与整条 {@code steps} —— 没升级的样本可以当老的 /api/triage 用。</p>
     */
    @PostMapping("/triage/agent")
    @Operation(summary = "级联分诊（one-shot + Agent 查证）",
            description = "默认只有「标签解析失败 / 检索无命中 / 疑似重复」的样本会升级到 Agent。"
                    + "升级时模型会自主调用 search_issues / get_issue / check_linked_pr，"
                    + "并以 propose_decision 收口；返回动作、证据链与逐步 trace。")
    public AgentTriageResult triageAgent(@Valid @RequestBody TriageRequest req) {
        return agent.triage(0L, req.title(), req.body() == null ? "" : req.body());
    }

    @GetMapping("/triage/agent/traces")
    @Operation(summary = "最近 20 条 Agent trace（回放用）")
    public List<AgentTraceRecord> traces() {
        return agent.recentTraces();
    }

    /** 只做相似检索（近重复检测）。默认纯 BM25：不调模型、不产生费用。 */
    @GetMapping("/similar")
    @Operation(summary = "近重复检索",
            description = "默认 mode=bm25：纯词法，不调用模型，不产生费用。"
                    + "mode=hybrid 走 BM25 + 稠密向量 RRF 融合（Recall@5 0.898 → 0.941），"
                    + "代价是多一次 query embedding 调用；没配 embedding key 时自动退回 bm25。")
    public List<SimilarIssue> similar(@RequestParam("q") String q,
                                      @RequestParam(name = "k", defaultValue = "5") int k,
                                      @RequestParam(name = "mode", defaultValue = "bm25") String mode) {
        int topK = Math.min(Math.max(k, 1), 20);
        return "hybrid".equalsIgnoreCase(mode) ? service.similarHybrid(q, topK) : service.similar(q, topK);
    }

    /** 批量分诊：一次最多 50 条，虚拟线程并发，单条失败不影响其它。 */
    @PostMapping("/triage/batch")
    @Operation(summary = "批量分诊",
            description = "一次最多 50 条。每条一个虚拟线程，打到模型的并发被限制在 8；"
                    + "单条失败只在该条的 error 字段里体现，不影响整体。")
    public BatchTriageResponse triageBatch(@Valid @RequestBody BatchTriageRequest req) {
        return service.triageBatch(req.items());
    }

    @GetMapping("/stats")
    @Operation(summary = "语料规模、落库记录数与当前检索模式")
    public Map<String, Object> stats() {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("corpusSize", service.corpusSize());
        out.put("records", service.recordCount());
        out.put("retrieval", service.retrievalMode());
        return out;
    }
}
