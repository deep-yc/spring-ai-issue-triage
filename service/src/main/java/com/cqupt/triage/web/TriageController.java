package com.cqupt.triage.web;

import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.service.TriageService;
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
public class TriageController {

    private final TriageService service;

    public TriageController(TriageService service) {
        this.service = service;
    }

    /** 给一条新 issue 出分诊建议：类型 + 最相似的历史 issue。 */
    @PostMapping("/triage")
    public TriageResponse triage(@Valid @RequestBody TriageRequest req) {
        TriageResult r = service.triage(0L, req.title(), req.body() == null ? "" : req.body());
        return new TriageResponse(r.label().text(), r.similar(), r.latencyMs(), r.cacheHit());
    }

    /** 只做相似检索（近重复检测）。 */
    @GetMapping("/similar")
    public List<SimilarIssue> similar(@RequestParam("q") String q,
                                      @RequestParam(name = "k", defaultValue = "5") int k) {
        return service.similar(q, Math.min(Math.max(k, 1), 20));
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return Map.of("corpusSize", service.corpusSize());
    }
}
