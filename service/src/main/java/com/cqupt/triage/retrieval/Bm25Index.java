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
 */
@Component
public class Bm25Index {

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private final List<Issue> docs;
    private final List<Map<String, Integer>> termFreqs;
    private final int[] lengths;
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
        this.postings = new HashMap<>();
        this.docFreq = new HashMap<>();

        long total = 0;
        for (int i = 0; i < n; i++) {
            List<String> toks = Tokenizer.tokenize(docs.get(i).text());
            Map<String, Integer> tf = new HashMap<>();
            for (String t : toks) {
                tf.merge(t, 1, Integer::sum);
            }
            termFreqs.add(tf);
            lengths[i] = toks.size();
            total += toks.size();
            for (Map.Entry<String, Integer> e : tf.entrySet()) {
                postings.computeIfAbsent(e.getKey(), k -> new ArrayList<>())
                        .add(new int[]{i, e.getValue()});
                docFreq.merge(e.getKey(), 1, Integer::sum);
            }
        }
        this.avgdl = n == 0 ? 0 : (double) total / n;
    }

    public int size() {
        return docs.size();
    }

    /** 全量检索。 */
    public List<SimilarIssue> search(String query, int topK) {
        return search(query, topK, docs.size());
    }

    /**
     * 只在 created_at 早于 asOf 的文档里检索，用于防未来信息泄漏。
     *
     * @param maxDocExclusive 只考虑 docId &lt; 该值的文档
     */
    public List<SimilarIssue> search(String query, int topK, int maxDocExclusive) {
        if (docs.isEmpty() || topK <= 0 || maxDocExclusive <= 0) {
            return List.of();
        }
        int limit = Math.min(maxDocExclusive, docs.size());
        int n = limit;

        Map<String, Integer> qtf = new HashMap<>();
        for (String t : Tokenizer.tokenize(query)) {
            qtf.merge(t, 1, Integer::sum);
        }

        Map<Integer, Double> scores = new HashMap<>();
        for (String term : qtf.keySet()) {
            List<int[]> plist = postings.get(term);
            if (plist == null) {
                continue;
            }
            int df = docFreq.getOrDefault(term, 0);
            double idf = Math.log(1 + (n - df + 0.5) / (df + 0.5));
            for (int[] p : plist) {
                int d = p[0];
                if (d >= limit) {
                    continue;
                }
                int tf = p[1];
                double dl = lengths[d];
                double denom = tf + K1 * (1 - B + B * dl / avgdl);
                scores.merge(d, idf * tf * (K1 + 1) / denom, Double::sum);
            }
        }

        PriorityQueue<Map.Entry<Integer, Double>> heap =
                new PriorityQueue<>(Map.Entry.comparingByValue());
        for (Map.Entry<Integer, Double> e : scores.entrySet()) {
            heap.offer(e);
            if (heap.size() > topK) {
                heap.poll();
            }
        }

        List<Map.Entry<Integer, Double>> top = new ArrayList<>(heap);
        top.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<SimilarIssue> out = new ArrayList<>(top.size());
        for (Map.Entry<Integer, Double> e : top) {
            Issue d = docs.get(e.getKey());
            out.add(new SimilarIssue(d.number(), d.title(), e.getValue()));
        }
        return out;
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
