package com.cqupt.triage.eval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.retrieval.Tokenizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用 Jaccard 聚类造近重复查询集 —— 与 Python 侧 {@code retrieval_eval.py} 的
 * {@code build_clusters} 逐条对齐，否则「Java 复现」这四个字没有意义。
 *
 * <p>规则（阈值全部照搬 Python，未经调参）：</p>
 * <ul>
 *   <li>标题相似度 ≥ 0.7，或 标题 ≥ 0.4 且 正文 ≥ 0.3 → 判为同一簇</li>
 *   <li>候选对来自倒排表的共现：出现该词条的文档数必须在 [2, 120] 之间，
 *       太常见的词（如 spring）不产生候选对</li>
 *   <li>并查集合并，簇内最晚创建的一条当 query，其余成员是正确答案</li>
 * </ul>
 *
 * <p>为什么不用时间切分了事：近重复的两条 issue 往往一前一后创建，
 * 按时间切会把同一簇拆到训练/测试两侧，那就是语义泄漏（见 ADR-0001）。</p>
 */
public final class NearDuplicateQueries {

    /** 一条评测 query：文档 id + 正确答案集合（同簇中更早的成员）。 */
    public record Query(int docId, Set<Integer> gold) {
    }

    /** 聚类结果：全部簇数（含单成员）、多成员簇数，以及由此产生的 query 列表。 */
    public record Result(List<Query> queries, int clusters, int multiMember) {
    }

    private static final double MIN_TITLE_SIM = 0.7;
    private static final double PAIR_TITLE_SIM = 0.4;
    private static final double PAIR_BODY_SIM = 0.3;
    private static final int MAX_POSTING = 120;
    private static final int BODY_CHARS = 2500;

    private NearDuplicateQueries() {
    }

    /** 返回 query 列表（按创建时间升序，与 Python 一致）。 */
    public static Result build(List<Issue> docs) {
        int n = docs.size();
        List<Set<String>> titleSets = new ArrayList<>(n);
        List<Set<String>> bodySets = new ArrayList<>(n);
        for (Issue d : docs) {
            titleSets.add(new HashSet<>(Tokenizer.tokenize(d.title())));
            String body = d.body().length() > BODY_CHARS ? d.body().substring(0, BODY_CHARS) : d.body();
            bodySets.add(new HashSet<>(Tokenizer.tokenize(body)));
        }

        Map<String, List<Integer>> inverted = new HashMap<>();
        for (int i = 0; i < n; i++) {
            for (String t : titleSets.get(i)) {
                inverted.computeIfAbsent(t, k -> new ArrayList<>()).add(i);
            }
        }
        for (int i = 0; i < n; i++) {
            for (String t : bodySets.get(i)) {
                inverted.computeIfAbsent(t, k -> new ArrayList<>()).add(i);
            }
        }

        // 候选对先攒进 long[]，再排序去重：几百万对如果用 HashSet<Long> 装箱，堆会很难看
        long[] pairs = new long[4096];
        int size = 0;
        for (List<Integer> ids : inverted.values()) {
            if (ids.size() < 2 || ids.size() > MAX_POSTING) {
                continue;
            }
            int[] sorted = ids.stream().distinct().sorted().mapToInt(Integer::intValue).toArray();
            for (int a = 0; a < sorted.length; a++) {
                for (int b = a + 1; b < sorted.length; b++) {
                    if (size == pairs.length) {
                        pairs = Arrays.copyOf(pairs, pairs.length * 2);
                    }
                    pairs[size++] = (long) sorted[a] * n + sorted[b];
                }
            }
        }
        Arrays.sort(pairs, 0, size);

        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }

        long previous = -1;
        for (int i = 0; i < size; i++) {
            long key = pairs[i];
            if (key == previous) {
                continue;
            }
            previous = key;
            int a = (int) (key / n);
            int b = (int) (key % n);
            double ts = jaccard(titleSets.get(a), titleSets.get(b));
            double bs = jaccard(bodySets.get(a), bodySets.get(b));
            if (ts >= MIN_TITLE_SIM || (ts >= PAIR_TITLE_SIM && bs >= PAIR_BODY_SIM)) {
                union(parent, a, b);
            }
        }

        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            groups.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(i);
        }

        List<Query> out = new ArrayList<>();
        int multi = 0;
        for (List<Integer> group : groups.values()) {
            if (group.size() < 2) {
                continue;
            }
            multi++;
            List<Integer> sorted = new ArrayList<>(group);
            sorted.sort(Comparator.naturalOrder());
            int query = sorted.get(sorted.size() - 1);
            Set<Integer> gold = new HashSet<>(sorted.subList(0, sorted.size() - 1));
            out.add(new Query(query, gold));
        }
        out.sort(Comparator.comparingInt(Query::docId));
        return new Result(out, groups.size(), multi);
    }

    static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        int inter = 0;
        Set<String> small = a.size() <= b.size() ? a : b;
        Set<String> large = small == a ? b : a;
        for (String t : small) {
            if (large.contains(t)) {
                inter++;
            }
        }
        if (inter == 0) {
            return 0.0;
        }
        return (double) inter / (a.size() + b.size() - inter);
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];
            x = parent[x];
        }
        return x;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[rb] = ra;
        }
    }
}
