package com.cqupt.triage.retrieval;

import com.cqupt.triage.domain.Issue;

import java.util.List;

/**
 * 重排器：拿到一堆召回候选，重新决定顺序。
 *
 * <p>为什么单独一层：召回（BM25 + 向量）负责「不漏」，重排负责「排对」。
 * 两者的评测口径也不同 —— 召回看 Recall@k，重排看 MRR 和 top-1。
 * 混在一层里就没法回答「是没召回来，还是召回来了没排上来」。</p>
 */
public interface Reranker {

    String name();

    /**
     * 重排候选。
     *
     * @param query      查询文本（新 issue 的标题 + 正文）
     * @param candidates 召回结果，按当前顺序给出
     * @param docs       候选对应的文档，供取标题/正文
     * @param topK       返回几条
     */
    List<Hit> rerank(String query, List<Hit> candidates, List<Issue> docs, int topK);
}
