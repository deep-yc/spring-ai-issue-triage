package com.cqupt.triage.retrieval;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 两路检索结果的融合策略。放在这里而不是塞进 {@link HybridRetriever}，
 * 是因为「融合方式」和「检索器」是两件独立的事，评测里要能分别替换。
 */
public final class Fusion {

    private Fusion() {
    }

    /**
     * Reciprocal Rank Fusion：{@code score = Σ 1/(k + rank)}，rank 从 1 开始。
     *
     * <p>只用名次不用分数，所以两路的分数量纲差异被绕开 —— 这也是它「无调参」的原因。</p>
     */
    public static List<Hit> rrf(List<Hit> a, List<Hit> b, int topK, int k) {
        Map<Integer, Double> fused = new HashMap<>();
        accumulate(fused, a, k);
        accumulate(fused, b, k);
        return topK(fused, topK);
    }

    /**
     * 线性加权融合：两路分数各自 min-max 归一到 [0,1]，再按 alpha 加权。
     *
     * <p>与 RRF 的取舍：线性保留了「差多少」的信息（第一名可能遥遥领先），
     * 但也把两路的分数分布差异带进来了 —— 一路的长尾会压过另一路的头部。
     * 这里保留它是为了让评测能回答「名次信息够不够」这个问题，而不是凭直觉选 RRF。</p>
     *
     * @param alpha 语义那一路的权重，0..1
     */
    public static List<Hit> linear(List<Hit> lexical, List<Hit> semantic, int topK, double alpha) {
        Map<Integer, Double> fused = new LinkedHashMap<>();
        Map<Integer, Double> lexNorm = normalize(lexical);
        Map<Integer, Double> semNorm = normalize(semantic);
        for (Map.Entry<Integer, Double> e : lexNorm.entrySet()) {
            fused.merge(e.getKey(), (1 - alpha) * e.getValue(), Double::sum);
        }
        for (Map.Entry<Integer, Double> e : semNorm.entrySet()) {
            fused.merge(e.getKey(), alpha * e.getValue(), Double::sum);
        }
        return topK(fused, topK);
    }

    private static void accumulate(Map<Integer, Double> fused, List<Hit> hits, int k) {
        for (int i = 0; i < hits.size(); i++) {
            fused.merge(hits.get(i).docId(), 1.0 / (k + i + 1), Double::sum);
        }
    }

    private static Map<Integer, Double> normalize(List<Hit> hits) {
        Map<Integer, Double> out = new LinkedHashMap<>();
        if (hits.isEmpty()) {
            return out;
        }
        double max = Double.NEGATIVE_INFINITY;
        double min = Double.POSITIVE_INFINITY;
        for (Hit h : hits) {
            max = Math.max(max, h.score());
            min = Math.min(min, h.score());
        }
        double range = max - min;
        for (Hit h : hits) {
            // 全部分数相同（range=0）时给 1.0：这表示「这一路没有区分度」，而不是「都是 0 分」
            out.put(h.docId(), range == 0 ? 1.0 : (h.score() - min) / range);
        }
        return out;
    }

    private static List<Hit> topK(Map<Integer, Double> fused, int topK) {
        List<Hit> out = new ArrayList<>(fused.size());
        for (Map.Entry<Integer, Double> e : fused.entrySet()) {
            out.add(new Hit(e.getKey(), e.getValue()));
        }
        out.sort((x, y) -> Double.compare(y.score(), x.score()));
        return out.size() <= topK ? out : new ArrayList<>(out.subList(0, topK));
    }
}
