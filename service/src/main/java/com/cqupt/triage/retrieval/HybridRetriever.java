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

    /**
     * 检索时排除若干 issue 编号。
     *
     * <p>只给评测用：评测集里的样本本身就在语料里，不排除的话 top-1 永远是它自己
     * （标题重合度 1.00、检索分数最高），于是闸门 100% 升级、Agent 判「自己重复自己」。
     * 这就是 ADR-0001 里那种语义泄漏，只不过从切分阶段挪到了检索阶段。</p>
     *
     * <p>实现的取巧之处：先按 {@code topK + 排除数} 取候选再过滤 —— 候选深度本来就有 50，
     * 排除几个不会改变排序，只是为了不在截断之后再丢掉。</p>
     */
    public List<SimilarIssue> searchExcluding(String lexicalQuery, String semanticQuery, int topK,
                                              java.util.Set<Long> excludeNumbers) {
        if (excludeNumbers == null || excludeNumbers.isEmpty()) {
            return search(lexicalQuery, semanticQuery, topK, -1);
        }
        List<Issue> docs = bm25.docs();
        List<Hit> hits = rank(lexicalQuery, semanticQuery, topK + excludeNumbers.size(), -1);
        List<SimilarIssue> out = new ArrayList<>(topK);
        for (Hit h : hits) {
            Issue d = docs.get(h.docId());
            if (excludeNumbers.contains(d.number())) {
                continue;
            }
            out.add(new SimilarIssue(d.number(), d.title(), h.score()));
            if (out.size() >= topK) {
                break;
            }
        }
        return out;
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
        // 融合策略由配置决定：默认 linear（实测 R@1/MRR 都显著优于 RRF），可切回 rrf
        return props.usesLinearFusion()
                ? Fusion.linear(lexical, semantic, topK, props.linearAlpha())
                : Fusion.rrf(lexical, semantic, topK, props.rrfK());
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
     * <p>实现移到 {@link Fusion}，这里保留同名入口只是为了不打断已有调用方。</p>
     */
    public static List<Hit> rrf(List<Hit> a, List<Hit> b, int topK, int k) {
        return Fusion.rrf(a, b, topK, k);
    }
}
