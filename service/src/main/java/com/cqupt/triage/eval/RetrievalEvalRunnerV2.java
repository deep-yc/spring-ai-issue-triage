package com.cqupt.triage.eval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.retrieval.Bm25Index;
import com.cqupt.triage.retrieval.DenseIndex;
import com.cqupt.triage.retrieval.Fusion;
import com.cqupt.triage.retrieval.Hit;
import com.cqupt.triage.retrieval.LlmReranker;
import com.cqupt.triage.retrieval.QueryEmbedder;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

/**
 * P2：融合策略与重排的对照实验。
 *
 * <p>要回答的问题：<b>Recall@5 已经 0.949，剩下的错误是「没召回来」还是「没排上去」？</b>
 * 前者只能靠改召回（向量模型/切分/窗口），后者才轮到融合与重排。</p>
 *
 * <p>五个臂：</p>
 * <ol>
 *   <li>BM25 —— 只有词法</li>
 *   <li>稠密 —— 只有语义</li>
 *   <li>RRF（k=60，当前生产策略）</li>
 *   <li>线性融合（α=0.5 / 0.7）—— 保留分数的「差多少」，代价是引入分布差异</li>
 *   <li>RRF 召回 top-20 → LLM listwise 重排 top-5</li>
 * </ol>
 *
 * <p>判读：Recall@5 的提升看 McNemar（同一条 query 有没有命中）；
 * MRR 的提升看配对 bootstrap 的 95% CI。重排只该在 MRR 上证明自己。</p>
 *
 * <pre>
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=retrieval-eval-v2
 * </pre>
 */
@Component
@Profile("retrieval-eval-v2")
public class RetrievalEvalRunnerV2 implements ApplicationRunner {

    private static final int TOPK = 5;
    private static final int DEPTH = 50;
    private static final int RRF_K = 60;
    private static final int RERANK_CANDIDATES = 20;
    private static final int BOOTSTRAP = 4000;
    private static final long SEED = 42L;
    private static final int RERANK_CONCURRENCY = 4;

    private final Bm25Index bm25;
    private final DenseIndex dense;
    private final QueryEmbedder embedder;
    private final LlmClient llm;

    public RetrievalEvalRunnerV2(Bm25Index bm25, DenseIndex dense, QueryEmbedder embedder, LlmClient llm) {
        this.bm25 = bm25;
        this.dense = dense;
        this.embedder = embedder;
        this.llm = llm;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<Issue> docs = bm25.docs();
        NearDuplicateQueries.Result cl = NearDuplicateQueries.build(docs);
        List<NearDuplicateQueries.Query> queries = cl.queries();
        System.out.printf("[p2] 文档 %d，query %d%n", docs.size(), queries.size());

        // 每条的召回结果只算一次，后面所有融合/重排都复用
        List<List<Hit>> lexical = new ArrayList<>(queries.size());
        List<List<Hit>> semantic = new ArrayList<>(queries.size());
        List<List<Hit>> rrf = new ArrayList<>(queries.size());
        List<Integer> windows = new ArrayList<>(queries.size());
        for (NearDuplicateQueries.Query q : queries) {
            Issue target = docs.get(q.docId());
            int window = bm25.countBefore(target.createdAt());
            windows.add(window);
            List<Hit> lex = bm25.rank(target.bm25Text(), DEPTH, window);
            List<Hit> sem = dense.search(embedder.embed(target.text()), DEPTH, window);
            lexical.add(lex);
            semantic.add(sem);
            rrf.add(Fusion.rrf(lex, sem, RERANK_CANDIDATES, RRF_K));
        }

        Map<String, List<Integer>> ranks = new LinkedHashMap<>();
        ranks.put("BM25", ranks(queries, lexical));
        ranks.put("稠密", ranks(queries, semantic));
        ranks.put("RRF（生产当前）", ranks(queries, rrf));
        List<List<Hit>> linear05 = new ArrayList<>(queries.size());
        List<List<Hit>> linear07 = new ArrayList<>(queries.size());
        for (int i = 0; i < queries.size(); i++) {
            linear05.add(Fusion.linear(lexical.get(i), semantic.get(i), TOPK, 0.5));
            linear07.add(Fusion.linear(lexical.get(i), semantic.get(i), TOPK, 0.7));
        }
        ranks.put("线性融合 α=0.5", ranks(queries, linear05));
        ranks.put("线性融合 α=0.7", ranks(queries, linear07));

        // 重排：RRF 的 top-20 交给模型排 top-5
        long rerankStart = System.nanoTime();
        List<List<Hit>> reranked = rerankAll(queries, docs, rrf);
        long rerankMs = (System.nanoTime() - rerankStart) / 1_000_000L;
        ranks.put("RRF + LLM 重排", ranks(queries, reranked));

        List<String> md = new ArrayList<>();
        md.add("# 融合策略与重排：P2 实验\n");
        md.add("- 语料：**" + docs.size() + "** 条 issue；query：**" + queries.size() + "** 条");
        md.add("- 候选深度 " + DEPTH + "（重排取 RRF 的 top-" + RERANK_CANDIDATES + "）");
        md.add("- top-k = " + TOPK + "；重排模型 = `triage.llm.model`");
        md.add("");
        md.add("## 结果\n");
        md.add("| 方案 | Recall@1 | Recall@3 | Recall@5 | MRR |");
        md.add("| --- | --- | --- | --- | --- |");
        List<Map.Entry<String, List<Integer>>> entries = new ArrayList<>(ranks.entrySet());
        for (Map.Entry<String, List<Integer>> e : entries) {
            double[] m = metrics(e.getValue());
            md.add(String.format("| %s | %.4f | %.4f | **%.4f** | **%.4f** |",
                    e.getKey(), m[0], m[1], m[2], m[3]));
        }
        md.add("");
        md.add("重排耗时：" + rerankMs + " ms（" + queries.size() + " 条 query，并发 "
                + RERANK_CONCURRENCY + "），平均每条 "
                + String.format("%.0f", (double) rerankMs / Math.max(queries.size(), 1)) + " ms");
        md.add("");

        // 与生产策略 RRF 对比
        List<Integer> base = ranks.get("RRF（生产当前）");
        for (Map.Entry<String, List<Integer>> e : entries) {
            if (e.getKey().equals("RRF（生产当前）")) {
                continue;
            }
            md.addAll(compare(e.getKey(), base, e.getValue(), queries));
        }

        md.add("## 怎么读\n");
        md.add("- Recall@5 看 McNemar：同一条 query「命中/未命中」的翻转是否显著");
        md.add("- MRR 看配对 bootstrap 的 95% CI：CI 跨 0 就是分不出高下");
        md.add("- 重排只该在 MRR / Recall@1 上证明自己；它不改变召回集合，Recall@5 最多持平");

        Path dest = Path.of("../reports/rerank.md");
        Files.createDirectories(dest.getParent());
        Files.write(dest, String.join("\n", md).getBytes(StandardCharsets.UTF_8));
        System.out.println("\n" + String.join("\n", md));
        System.out.println("written to " + dest.toAbsolutePath());
        System.exit(0);
    }

    /** 并行跑重排：每条 query 一次模型调用。 */
    private List<List<Hit>> rerankAll(List<NearDuplicateQueries.Query> queries, List<Issue> docs,
                                      List<List<Hit>> rrf) throws Exception {
        LlmReranker reranker = new LlmReranker(llm);
        Semaphore permits = new Semaphore(RERANK_CONCURRENCY);
        List<List<Hit>> out = new ArrayList<>(queries.size());
        for (int i = 0; i < queries.size(); i++) {
            out.add(List.of());
        }
        List<Future<List<Hit>>> futures = new ArrayList<>(queries.size());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < queries.size(); i++) {
                int idx = i;
                futures.add(pool.submit(() -> {
                    permits.acquire();
                    try {
                        Issue target = docs.get(queries.get(idx).docId());
                        return reranker.rerank(target.title() + "\n" + target.body(),
                                rrf.get(idx), docs, TOPK);
                    } catch (Exception e) {
                        return rrf.get(idx);
                    } finally {
                        permits.release();
                    }
                }));
            }
            for (int i = 0; i < futures.size(); i++) {
                out.set(i, futures.get(i).get());
            }
        }
        System.out.printf("[p2] 重排完成 %d 条%n", out.size());
        return out;
    }

    private List<Integer> ranks(List<NearDuplicateQueries.Query> queries, List<List<Hit>> ranked) {
        List<Integer> out = new ArrayList<>(queries.size());
        for (int i = 0; i < queries.size(); i++) {
            out.add(firstHitRank(ranked.get(i), queries.get(i).gold()));
        }
        return out;
    }

    private static int firstHitRank(List<Hit> hits, java.util.Set<Integer> gold) {
        for (int i = 0; i < Math.min(TOPK, hits.size()); i++) {
            if (gold.contains(hits.get(i).docId())) {
                return i + 1;
            }
        }
        return 0;
    }

    /** 返回 {R@1, R@3, R@5, MRR}。 */
    private static double[] metrics(List<Integer> ranks) {
        int n = ranks.size();
        if (n == 0) {
            return new double[]{0, 0, 0, 0};
        }
        int at1 = 0;
        int at3 = 0;
        int at5 = 0;
        double mrr = 0;
        for (int r : ranks) {
            if (r == 1) {
                at1++;
            }
            if (r >= 1 && r <= 3) {
                at3++;
            }
            if (r >= 1) {
                at5++;
                mrr += 1.0 / r;
            }
        }
        return new double[]{(double) at1 / n, (double) at3 / n, (double) at5 / n, mrr / n};
    }

    private List<String> compare(String name, List<Integer> base, List<Integer> other,
                                 List<NearDuplicateQueries.Query> queries) {
        int baseHit = 0;
        int otherHit = 0;
        int baseOnlyMiss = 0;
        int otherOnlyMiss = 0;
        for (int i = 0; i < base.size(); i++) {
            boolean b = base.get(i) >= 1;
            boolean o = other.get(i) >= 1;
            if (b) {
                baseHit++;
            }
            if (o) {
                otherHit++;
            }
            if (!b && o) {
                otherOnlyMiss++;
            }
            if (b && !o) {
                baseOnlyMiss++;
            }
        }
        double[] ciMrr = bootstrapMrr(base, other);
        double[] ciR1 = bootstrapAt1(base, other);
        double p = AugEvalRunner.mcnemarExact(baseOnlyMiss, otherOnlyMiss);

        List<String> md = new ArrayList<>();
        md.add("## " + name + " vs RRF\n");
        md.add("| 指标 | RRF | " + name + " | 95% CI（差值） | 结论 |");
        md.add("| --- | --- | --- | --- | --- |");
        double[] mb = metrics(base);
        double[] mo = metrics(other);
        md.add(String.format("| Recall@1 | %.4f | %.4f | [%+.4f, %+.4f] | %s |",
                mb[0], mo[0], ciR1[0], ciR1[1], verdict(ciR1)));
        md.add(String.format("| MRR | %.4f | %.4f | [%+.4f, %+.4f] | %s |",
                mb[3], mo[3], ciMrr[0], ciMrr[1], verdict(ciMrr)));
        md.add(String.format("| Recall@5 | %.4f | %.4f | — | McNemar p = %.4f（%d vs %d） |",
                mb[2], mo[2], p, baseOnlyMiss, otherOnlyMiss));
        md.add("");
        return md;
    }

    private static String verdict(double[] ci) {
        if (ci[0] > 0) {
            return "更好";
        }
        if (ci[1] < 0) {
            return "更差";
        }
        return "**分不出高下**";
    }

    private static double[] bootstrapMrr(List<Integer> base, List<Integer> other) {
        int n = base.size();
        Random rng = new Random(SEED);
        double[] deltas = new double[BOOTSTRAP];
        for (int t = 0; t < BOOTSTRAP; t++) {
            double sa = 0;
            double sb = 0;
            for (int i = 0; i < n; i++) {
                int idx = rng.nextInt(n);
                sa += base.get(idx) >= 1 ? 1.0 / base.get(idx) : 0;
                sb += other.get(idx) >= 1 ? 1.0 / other.get(idx) : 0;
            }
            deltas[t] = (sb - sa) / n;
        }
        return interval(deltas);
    }

    private static double[] bootstrapAt1(List<Integer> base, List<Integer> other) {
        int n = base.size();
        Random rng = new Random(SEED);
        double[] deltas = new double[BOOTSTRAP];
        for (int t = 0; t < BOOTSTRAP; t++) {
            int a = 0;
            int b = 0;
            for (int i = 0; i < n; i++) {
                int idx = rng.nextInt(n);
                if (base.get(idx) == 1) {
                    a++;
                }
                if (other.get(idx) == 1) {
                    b++;
                }
            }
            deltas[t] = (double) (b - a) / n;
        }
        return interval(deltas);
    }

    private static double[] interval(double[] deltas) {
        java.util.Arrays.sort(deltas);
        return new double[]{deltas[(int) (0.025 * BOOTSTRAP)], deltas[(int) (0.975 * BOOTSTRAP) - 1]};
    }
}
