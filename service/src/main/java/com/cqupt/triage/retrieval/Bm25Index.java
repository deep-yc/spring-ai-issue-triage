package com.cqupt.triage.retrieval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.SimilarIssue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 内存 BM25 索引。
 *
 * <p>与 Python 侧 retrieval_eval.py 的参数一致（k1=1.5, b=0.75），
 * 用来在 Java 服务里提供「找到相似历史 issue」这个工具能力。</p>
 *
 * <p>对外两种形状：{@link #rank} 返回文档 id，供 RRF 融合与评测使用；
 * {@link #search} 返回可直接给 API 的 {@link SimilarIssue}。</p>
 */
@Component
public class Bm25Index {

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private final List<Issue> docs;
    private final List<Map<String, Integer>> termFreqs;
    private final int[] lengths;
    private final long[] prefixLen;
    private final Map<String, List<int[]>> postings;
    private final Map<String, Integer> docFreq;
    private final double avgdl;

    @Autowired
    public Bm25Index(IssueStore store) {
        this(store.all());
    }

    /** 供单元测试和离线脚本使用。docs 必须已按 createdAt 升序。 */
    public Bm25Index(List<Issue> docs) {
        this.docs = docs;
        int n = docs.size();
        this.termFreqs = new ArrayList<>(n);
        this.lengths = new int[n];
        this.prefixLen = new long[n + 1];
        this.postings = new HashMap<>();
        this.docFreq = new HashMap<>();

        long total = 0;
        for (int i = 0; i < n; i++) {
            List<String> toks = Tokenizer.tokenize(docs.get(i).bm25Text());
            Map<String, Integer> tf = new HashMap<>();
            for (String t : toks) {
                tf.merge(t, 1, Integer::sum);
            }
            termFreqs.add(tf);
            lengths[i] = toks.size();
            total += toks.size();
            prefixLen[i + 1] = total;
            for (Map.Entry<String, Integer> e : tf.entrySet()) {
                postings.computeIfAbsent(e.getKey(), k -> new ArrayList<>())
                        .add(new int[]{i, e.getValue()});
                docFreq.merge(e.getKey(), 1, Integer::sum);
            }
        }
        this.avgdl = n == 0 ? 0 : (double) total / n;
    }

    /**
     * 窗口内的文档频次：postings 按 docId 升序插入，所以二分找到 limit 的位置即可。
     *
     * <p>不能直接用全语料的 df —— Python 侧的 df 是随文档逐个加进索引累积的，
     * 用全局值会让 idf 在窗口很小的时候偏大，指标对不上且没人会发现原因。</p>
     */
    private static int dfWithin(List<int[]> plist, int limit) {
        int lo = 0;
        int hi = plist.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (plist.get(mid)[0] < limit) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    public int size() {
        return docs.size();
    }

    public List<Issue> docs() {
        return docs;
    }

    /** 全量检索。 */
    public List<SimilarIssue> search(String query, int topK) {
        return search(query, topK, -1);
    }

    public List<SimilarIssue> search(String query, int topK, int maxDocExclusive) {
        List<Hit> hits = rank(query, topK, maxDocExclusive);
        List<SimilarIssue> out = new ArrayList<>(hits.size());
        for (Hit h : hits) {
            Issue d = docs.get(h.docId());
            out.add(new SimilarIssue(d.number(), d.title(), h.score()));
        }
        return out;
    }

    /**
     * 只在 created_at 早于 asOf 的文档里检索，用于防未来信息泄漏。
     *
     * @param maxDocExclusive 只考虑 docId &lt; 该值的文档；传 {@code -1} 表示不限。
     *                        注意 0 是「一条都不许看」而不是「不限」——
     *                        评测里最早的几条 query 确实是 0 窗口，混用会让它们把整个语料读进来。
     */
    public List<Hit> rank(String query, int topK, int maxDocExclusive) {
        if (docs.isEmpty() || topK <= 0) {
            return List.of();
        }
        int limit = maxDocExclusive < 0 ? docs.size() : Math.min(maxDocExclusive, docs.size());
        if (limit <= 0) {
            return List.of();
        }
        int n = limit;

        Map<String, Integer> qtf = new HashMap<>();
        for (String t : Tokenizer.tokenize(query)) {
            qtf.merge(t, 1, Integer::sum);
        }
        if (qtf.isEmpty()) {
            return List.of();
        }

        // 窗口内的 N、avgdl、df —— 三项都必须按窗口算，不能拿全语料的统计量
        // （Python 侧是边加文档边累计的，用了全局 df 会出现「语料越长 idf 越怪」的偏差）
        double windowAvgdl = prefixLen[limit] / (double) n;

        Map<Integer, Double> scores = new HashMap<>();
        for (String term : qtf.keySet()) {
            List<int[]> plist = postings.get(term);
            if (plist == null) {
                continue;
            }
            int df = dfWithin(plist, limit);
            if (df == 0) {
                continue;
            }
            double idf = Math.log(1 + (n - df + 0.5) / (df + 0.5));
            for (int p = 0; p < df; p++) {
                int[] posting = plist.get(p);
                int d = posting[0];
                int tf = posting[1];
                double dl = lengths[d];
                double denom = tf + K1 * (1 - B + B * dl / windowAvgdl);
                scores.merge(d, idf * tf * (K1 + 1) / denom, Double::sum);
            }
        }

        PriorityQueue<Hit> heap = new PriorityQueue<>((a, b) -> Double.compare(a.score(), b.score()));
        for (Map.Entry<Integer, Double> e : scores.entrySet()) {
            Hit h = new Hit(e.getKey(), e.getValue());
            if (heap.size() < topK) {
                heap.offer(h);
            } else if (heap.peek() != null && h.score() > heap.peek().score()) {
                heap.poll();
                heap.offer(h);
            }
        }

        List<Hit> top = new ArrayList<>(heap);
        top.sort((a, b) -> Double.compare(b.score(), a.score()));
        return top;
    }

    /** 二分：created_at 早于 asOf 的文档数量。 */
    public int countBefore(String asOf) {
        int lo = 0;
        int hi = docs.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (docs.get(mid).createdAt().compareTo(asOf) < 0) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }
}
