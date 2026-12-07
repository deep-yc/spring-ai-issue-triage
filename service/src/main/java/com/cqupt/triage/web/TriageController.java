package com.cqupt.triage.web;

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

    public TriageController(TriageService service) {
        this.service = service;
    }

    /** 给一条新 issue 出分诊建议：类型 + 最相似的历史 issue。 */
    @PostMapping("/triage")
    @Operation(summary = "分诊一条 issue",
            description = "返回类型判定与最相似的 5 条历史 issue。重复内容会命中缓存（cacheHit=true）。")
    public TriageResponse triage(@Valid @RequestBody TriageRequest req) {
        TriageResult r = service.triage(0L, req.title(), req.body() == null ? "" : req.body());
        return new TriageResponse(r.label().text(), r.similar(), r.latencyMs(), r.cacheHit());
    }

    /** 只做相似检索（近重复检测）。 */
    @GetMapping("/similar")
    @Operation(summary = "近重复检索", description = "纯检索，不调用模型，不产生费用。")
    public List<SimilarIssue> similar(@RequestParam("q") String q,
                                      @RequestParam(name = "k", defaultValue = "5") int k) {
        return service.similar(q, Math.min(Math.max(k, 1), 20));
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
    @Operation(summary = "语料规模与落库记录数")
    public Map<String, Object> stats() {
        return Map.of("corpusSize", service.corpusSize(), "records", service.recordCount());
    }
}
