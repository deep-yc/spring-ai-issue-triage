package com.cqupt.triage.retrieval;

/**
 * 一条检索命中：文档 id + 分数。两种检索器共用的中间表示。
 *
 * <p>分数只在同一路内部可比（BM25 是字面量纲、稠密是余弦），
 * 跨路合并必须走 {@link HybridRetriever} 的 RRF，不能直接比大小。</p>
 */
public record Hit(int docId, double score) {
}
