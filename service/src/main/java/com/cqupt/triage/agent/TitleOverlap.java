package com.cqupt.triage.agent;

import com.cqupt.triage.retrieval.Tokenizer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 标题词集重合度，用来给「要不要叫醒 Agent」提供与分数无关的信号。
 *
 * <p>为什么不直接用检索分数：BM25 分数没有上界、稠密/线性融合后量纲又变了一次，
 * 一个阈值在 BM25 模式和 hybrid 模式下含义完全不同。标题 Jaccard 只吃词，不吃量纲，
 * 换检索策略不用重新调参 —— 这是它能进闸门、分数不能进的原因。</p>
 */
public final class TitleOverlap {

    private TitleOverlap() {
    }

    public static double jaccard(String a, String b) {
        Set<String> x = new HashSet<>(Tokenizer.tokenize(a));
        Set<String> y = new HashSet<>(Tokenizer.tokenize(b));
        if (x.isEmpty() || y.isEmpty()) {
            return 0d;
        }
        int inter = 0;
        for (String t : x) {
            if (y.contains(t)) {
                inter++;
            }
        }
        return (double) inter / (x.size() + y.size() - inter);
    }

    /** 候选标题里和新标题最像的那一条的重合度。 */
    public static double max(String title, List<String> candidates) {
        double best = 0d;
        for (String c : candidates) {
            best = Math.max(best, jaccard(title, c));
        }
        return best;
    }
}
