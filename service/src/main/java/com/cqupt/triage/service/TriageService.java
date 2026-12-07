package com.cqupt.triage.service;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.llm.LabelParser;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.cqupt.triage.retrieval.Bm25Index;
import com.cqupt.triage.retrieval.IssueStore;
import com.github.benmanes.caffeine.cache.Cache;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 分诊主流程：检索相似历史 → 构造提示词 → 调模型 → 解析标签。
 *
 * <p>两个能力是一体的：检索先给出「可能重复的历史 issue」，
 * 分类给出「这条该归哪类」，合起来才是维护者真正需要的分诊建议。</p>
 */
@Service
public class TriageService {

    private final LlmClient llm;
    private final PromptBuilder prompts;
    private final Bm25Index index;
    private final IssueStore store;
    private final Cache<String, Label> labelCache;

    public TriageService(LlmClient llm, PromptBuilder prompts, Bm25Index index,
                         IssueStore store, Cache<String, Label> labelCache) {
        this.llm = llm;
        this.prompts = prompts;
        this.index = index;
        this.store = store;
        this.labelCache = labelCache;
    }

    public TriageResult triage(long number, String title, String body) {
        long start = System.nanoTime();
        Issue target = new Issue(number, title, body, "", List.of());

        List<SimilarIssue> similar = index.search(title + "\n" + body, 5);

        String key = title + "\u0000" + body;
        Label cached = labelCache.getIfPresent(key);
        boolean hit = cached != null;

        Label label;
        if (hit) {
            label = cached;
        } else {
            String raw = llm.chat(prompts.build(store.fewShot(), target));
            label = LabelParser.parse(raw);
            if (label != Label.UNKNOWN) {
                labelCache.put(key, label);
            }
        }

        long latencyMs = (System.nanoTime() - start) / 1_000_000L;
        return new TriageResult(label, similar, latencyMs, hit);
    }

    public List<SimilarIssue> similar(String query, int topK) {
        return index.search(query, topK);
    }

    public int corpusSize() {
        return index.size();
    }
}
