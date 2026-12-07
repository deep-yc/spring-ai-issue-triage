package com.cqupt.triage.retrieval;

import com.cqupt.triage.config.RetrievalProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 两路检索 + RRF 融合。
 *
 * <p>为什么要融合：ground truth（近重复簇）是用 Jaccard 词法聚类出来的，
 * 只测 BM25 等于同族互证。稠密向量是另一族方法，能同意的部分才算语义自洽。
 * 实测混合把 Recall@5 从 0.898（纯 BM25）抬到 0.941，代价是多一次 query embedding 调用。</p>
 *
 * <p>融合用 Reciprocal Rank Fusion，k=60 固定不调参 ——
 * 两路的分数不同量纲（BM25 是字面量纲、稠密是余弦），除了只用名次以外，
 * 任何加权相加都是过拟合的来源。</p>
 *
 * <p>任何一路不可用（没 key、向量文件缺失、接口失败）都退回纯 BM25；
 * 检索变差可以接受，检索挂掉不行。</p>
 */
@Component
public class HybridRetriever {

    private static final Logger log = LoggerFactory.getLogger(HybridRetriever.class);

    public enum Mode { BM25, HYBRID }

    private final Bm25Index bm25;
    private final DenseIndex dense;
    private final QueryEmbedder embedder;
    private final RetrievalProperties props;

    public HybridRetriever(Bm25Index bm25, DenseIndex dense, QueryEmbedder embedder,
                           RetrievalProperties props) {
        this.bm25 = bm25;
        this.dense = dense;
        this.embedder = embedder;
        this.props = props;
    }

    public Mode mode() {
        return dense.available() && embedder.available() ? Mode.HYBRID : Mode.BM25;
    }

    public Bm25Index bm25() {
        return bm25;
    }

    public DenseIndex dense() {
        return dense;
    }

    public QueryEmbedder embedder() {
        return embedder;
    }

    /** 服务路径：把一条新 issue 当 query，在全量语料里找相似。 */
    public List<SimilarIssue> search(String query, int topK) {
        return search(query, query, topK, -1);
    }

    public List<SimilarIssue> search(String query, int topK, int maxDocExclusive) {
        return search(query, query, topK, maxDocExclusive);
    }

    /**
     * 两路各用自己的文本：词法吃 {@code title + " " + body[:3000]}、
     * 语义吃 {@code title + "\n" + body[:2000]}。
     *
     * <p>这不是洁癖 —— 离线评测脚本就是这么切的两份文本，服务侧必须逐字对齐，
     * 否则「Java 复现的指标」和「Python 算的指标」会差出几个点，而且查不出原因。</p>
     */
    public List<SimilarIssue> search(String lexicalQuery, String semanticQuery, int topK, int maxDocExclusive) {
        List<Issue> docs = bm25.docs();
        List<Hit> hits = rank(lexicalQuery, semanticQuery, topK, maxDocExclusive);
        List<SimilarIssue> out = new ArrayList<>(hits.size());
        for (Hit h : hits) {
            Issue d = docs.get(h.docId());
            out.add(new SimilarIssue(d.number(), d.title(), h.score()));
        }
        return out;
    }

    /** 融合后的命中（文档 id + RRF 分数），供评测与上层映射使用。 */
    public List<Hit> rank(String query, int topK, int maxDocExclusive) {
        return rank(query, query, topK, maxDocExclusive);
    }

    public List<Hit> rank(String lexicalQuery, String semanticQuery, int topK, int maxDocExclusive) {
        List<Hit> lexical = bm25.rank(lexicalQuery, props.candidateDepth(), maxDocExclusive);
        if (mode() == Mode.BM25) {
            return trim(lexical, topK);
        }
        float[] qv;
        try {
            qv = embedder.embed(semanticQuery);
        } catch (RuntimeException e) {
            log.warn("query embedding 失败，本次退回纯 BM25：{}", e.getMessage());
            return trim(lexical, topK);
        }
        List<Hit> semantic = dense.search(qv, props.candidateDepth(), maxDocExclusive);
        if (semantic.isEmpty()) {
            return trim(lexical, topK);
        }
        return rrf(lexical, semantic, topK, props.rrfK());
    }

    /**
     * 检索「带标签的」近邻，供检索增强 few-shot 使用。
     *
     * <p>为什么非要带标签：示例最终会渲染成 {@code {"label": "..."}} 喂给模型，
     * 语料里 70% 的 issue 没有标签，直接取 top-k 会得到一堆 {@code unknown} ——
     * 那种示例不但没有信息量，还会教模型忽略标签这一列。</p>
     */
    public List<Issue> labeledNeighbors(String lexicalQuery, String semanticQuery, int k, int maxDocExclusive) {
        if (k <= 0) {
            return List.of();
        }
        List<Issue> docs = bm25.docs();
        List<Issue> out = new ArrayList<>(k);
        for (Hit h : rank(lexicalQuery, semanticQuery, Math.max(k * 8, 40), maxDocExclusive)) {
            Issue d = docs.get(h.docId());
            if (!d.hasLabels()) {
                continue;
            }
            out.add(d);
            if (out.size() >= k) {
                break;
            }
        }
        return out;
    }

    private List<Hit> trim(List<Hit> hits, int topK) {
        return hits.size() <= topK ? hits : new ArrayList<>(hits.subList(0, topK));
    }

    /**
     * Reciprocal Rank Fusion：{@code score = Σ 1/(k + rank)}，rank 从 1 开始。
     *
     * <p>只用名次不用分数，所以两路的分数量纲差异被绕开 —— 这也是它「无调参」的原因。</p>
     */
    public static List<Hit> rrf(List<Hit> a, List<Hit> b, int topK, int k) {
        Map<Integer, Double> fused = new HashMap<>();
        for (int i = 0; i < a.size(); i++) {
            fused.merge(a.get(i).docId(), 1.0 / (k + i + 1), Double::sum);
        }
        for (int i = 0; i < b.size(); i++) {
            fused.merge(b.get(i).docId(), 1.0 / (k + i + 1), Double::sum);
        }
        List<Hit> out = new ArrayList<>(fused.size());
        for (Map.Entry<Integer, Double> e : fused.entrySet()) {
            out.add(new Hit(e.getKey(), e.getValue()));
        }
        out.sort((x, y) -> Double.compare(y.score(), x.score()));
        return out.size() <= topK ? out : new ArrayList<>(out.subList(0, topK));
    }
}
