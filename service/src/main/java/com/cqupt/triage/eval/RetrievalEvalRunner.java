package com.cqupt.triage.eval;

import com.cqupt.triage.config.RetrievalProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.retrieval.Bm25Index;
import com.cqupt.triage.retrieval.DenseIndex;
import com.cqupt.triage.retrieval.Fusion;
import com.cqupt.triage.retrieval.Hit;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.QueryEmbedder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用 Java 复现检索指标（BM25 / 稠密 / RRF 混合），对齐 Python 侧 {@code retrieval_eval.py}。
 *
 * <p>为什么值得单独写一个 runner：报告里的 0.941 是 Python 算的，服务里跑的是 Java。
 * 如果这两个数字没人对过，那「Recall@5 0.941」在面试里就是一句无法兑现的话。
 * 这个 runner 的存在本身就是答案 —— 它证明服务侧代码和离线评测用的是同一套逻辑。</p>
 *
 * <p>query 向量按文本哈希落盘缓存（{@code data/emb_query_cache.jsonl}）：
 * 第一次跑要 118 次接口调用，之后复现零成本、不依赖网络。</p>
 *
 * <pre>
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=retrieval-eval
 * </pre>
 */
@Component
@Profile("retrieval-eval")
public class RetrievalEvalRunner implements ApplicationRunner {

    private static final int TOPK = 5;
    private static final int DEPTH = 50;
    private static final int RRF_K = 60;
    private static final double LINEAR_ALPHA = 0.5;

    /** Python 侧 retrieval.md 的同一组数字，放在报告里做对照。 */
    private static final double[] PY_BM25 = {0.8220, 0.8729, 0.8983, 0.8524};
    private static final double[] PY_DENSE = {0.7034, 0.8051, 0.8559, 0.7606};
    private static final double[] PY_HYBRID = {0.7881, 0.9407, 0.9407, 0.8531};

    private final Bm25Index bm25;
    private final DenseIndex dense;
    private final QueryEmbedder embedder;
    private final RetrievalProperties props;
    private final ObjectMapper mapper;
    private final Path cachePath = Path.of("../data/emb_query_cache.jsonl");

    public RetrievalEvalRunner(Bm25Index bm25, DenseIndex dense, QueryEmbedder embedder,
                               RetrievalProperties props, ObjectMapper mapper) {
        this.bm25 = bm25;
        this.dense = dense;
        this.embedder = embedder;
        this.props = props;
        this.mapper = mapper;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<Issue> docs = bm25.docs();
        System.out.printf("[eval] 文档 %d 条，开始 Jaccard 聚类…%n", docs.size());
        NearDuplicateQueries.Result cl = NearDuplicateQueries.build(docs);
        System.out.printf("[eval] 簇 %d，多成员 %d，query %d%n",
                cl.clusters(), cl.multiMember(), cl.queries().size());

        Map<String, double[]> rows = new LinkedHashMap<>();
        rows.put("BM25（词法）", evaluate(cl.queries(), docs, Method.BM25));
        double[] denseScores = null;
        double[] hybridScores = null;
        double[] linearScores = null;
        if (dense.available() && embedder.available()) {
            denseScores = evaluate(cl.queries(), docs, Method.DENSE);
            rows.put("稠密向量（" + embedder.model() + "）", denseScores);
            hybridScores = evaluate(cl.queries(), docs, Method.HYBRID);
            rows.put("混合（RRF，与 Python 对齐）", hybridScores);
            // P2 之后生产默认改成了线性融合，报告里必须同时给出，否则报告和服务对不上
            linearScores = evaluate(cl.queries(), docs, Method.LINEAR);
            rows.put("混合（线性融合 α=" + LINEAR_ALPHA + "，当前默认）", linearScores);
        } else {
            System.out.println("[warn] 稠密那一路不可用（缺 key 或向量文件），只出 BM25");
        }

        List<String> md = new ArrayList<>();
        md.add("# Java 侧检索评测（top-" + TOPK + "）\n");
        md.add("- 语料：**" + docs.size() + "** 条 issue");
        md.add("- 近重复簇：**" + cl.multiMember() + "** 组（全部 " + cl.clusters() + " 簇）");
        md.add("- query：**" + cl.queries().size() + "** 条");
        md.add("- 索引：内存 BM25（k1=1.5, b=0.75）+ 稠密（" + embedder.model()
                + "，离线缓存）+ 融合（RRF k=" + RRF_K + " / 线性 α=" + LINEAR_ALPHA + "）");
        md.add("");
        md.add("## 方法对比（Java 侧实测）\n");
        md.add("| 方法 | Recall@1 | Recall@3 | Recall@5 | MRR |");
        md.add("| --- | --- | --- | --- | --- |");
        for (Map.Entry<String, double[]> e : rows.entrySet()) {
            double[] v = e.getValue();
            md.add(String.format("| %s | %.4f | %.4f | **%.4f** | **%.4f** |",
                    e.getKey(), v[0], v[1], v[2], v[3]));
        }
        md.add("");
        md.add("## 与 Python 侧一致性\n");
        md.add("| 方法 | 口径 | Java Recall@5 | Python Recall@5 | Δ | Java MRR | Python MRR |");
        md.add("| --- | --- | --- | --- | --- | --- | --- |");
        compare(md, rows.get("BM25（词法）"), PY_BM25, "BM25");
        if (denseScores != null) {
            compare(md, denseScores, PY_DENSE, "稠密");
            compare(md, hybridScores, PY_HYBRID, "混合");
        }
        md.add("");
        md.add("> 两行混合的分工：**RRF 行**是为了和 Python 侧逐位对齐（原来的默认策略）；");
        md.add("> **线性融合行**是 P2 实验之后的生产默认 —— 同一份召回，只换融合方式，R@5 +1.7pt、MRR +5.5pt。");
        md.add("");
        md.add("> 差异来源：numpy 的 float32 点积与 Java 的 double 累加有末位误差；");
        md.add("> 若 Δ 超过 1 个百分点，说明两边的文本切分或窗口口径已经不一致，属于 bug 而非噪声。");

        Path dest = Path.of("../reports/java_retrieval.md");
        Files.createDirectories(dest.getParent());
        Files.write(dest, String.join("\n", md).getBytes(StandardCharsets.UTF_8));
        System.out.println("\n" + String.join("\n", md));
        System.out.println("written to " + dest.toAbsolutePath());
        System.exit(0);
    }

    private void compare(List<String> md, double[] java, double[] python, String name) {
        if (java == null) {
            return;
        }
        md.add(String.format("| %s | Recall@5 / MRR | %.4f | %.4f | %+.4f | %.4f | %.4f |",
                name, java[2], python[2], java[2] - python[2], java[3], python[3]));
    }

    private enum Method { BM25, DENSE, HYBRID, LINEAR }

    private double[] evaluate(List<NearDuplicateQueries.Query> queries, List<Issue> docs, Method method) {
        int n = queries.size();
        int at1 = 0;
        int at3 = 0;
        int atK = 0;
        double mrr = 0;
        int done = 0;
        boolean debug = System.getProperty("eval.debug") != null;
        for (NearDuplicateQueries.Query q : queries) {
            Issue target = docs.get(q.docId());
            int window = bm25.countBefore(target.createdAt());
            if (q.docId() < window) {
                System.out.printf("[debug] 窗口包含了自己: docId=%d window=%d createdAt=%s%n",
                        q.docId(), window, target.createdAt());
            }
            List<Hit> ranked;
            switch (method) {
                case BM25 -> ranked = bm25.rank(target.bm25Text(), DEPTH, window);
                case DENSE -> ranked = dense.search(queryVector(target), DEPTH, window);
                case HYBRID -> ranked = HybridRetriever.rrf(
                        bm25.rank(target.bm25Text(), DEPTH, window),
                        dense.search(queryVector(target), DEPTH, window),
                        TOPK, RRF_K);
                case LINEAR -> ranked = Fusion.linear(
                        bm25.rank(target.bm25Text(), DEPTH, window),
                        dense.search(queryVector(target), DEPTH, window),
                        TOPK, LINEAR_ALPHA);
                default -> throw new IllegalStateException();
            }
            int rank = 0;
            for (int i = 0; i < Math.min(TOPK, ranked.size()); i++) {
                if (q.gold().contains(ranked.get(i).docId())) {
                    rank = i + 1;
                    break;
                }
            }
            if (debug && done < 5) {
                List<String> top = new ArrayList<>();
                for (int i = 0; i < Math.min(5, ranked.size()); i++) {
                    Hit h = ranked.get(i);
                    top.add(h.docId() + "(" + docs.get(h.docId()).number() + ")"
                            + (q.gold().contains(h.docId()) ? "*" : ""));
                }
                System.out.printf("[debug] %s target=%d(#%d) window=%d gold=%s top=%s%n",
                        method, q.docId(), target.number(), window, q.gold(), top);
            }
            if (rank == 1) {
                at1++;
            }
            if (rank >= 1 && rank <= 3) {
                at3++;
            }
            if (rank >= 1) {
                atK++;
                mrr += 1.0 / rank;
            }
            if (++done % 20 == 0) {
                System.out.printf("  [%s %d/%d]%n", method, done, n);
            }
        }
        if (n == 0) {
            return new double[]{0, 0, 0, 0};
        }
        return new double[]{(double) at1 / n, (double) at3 / n, (double) atK / n, mrr / n};
    }

    /** query 向量按文本哈希缓存，重跑不再花钱。 */
    private float[] queryVector(Issue issue) {
        String text = issue.text();
        String sha = sha256(text);
        Map<String, float[]> cache = loadCache();
        float[] cached = cache.get(sha);
        if (cached != null) {
            return cached;
        }
        float[] vec = embedder.embed(text);
        appendCache(sha, vec);
        return vec;
    }

    private final Map<String, float[]> inMemory = new LinkedHashMap<>();
    private int cacheLoads = 0;

    private Map<String, float[]> loadCache() {
        if (cacheLoads > 0) {
            return inMemory;
        }
        cacheLoads++;
        if (!Files.exists(cachePath)) {
            return inMemory;
        }
        try {
            for (String line : Files.readAllLines(cachePath, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                Map<?, ?> row = mapper.readValue(line, Map.class);
                List<?> raw = (List<?>) row.get("vec");
                float[] v = new float[raw.size()];
                for (int i = 0; i < v.length; i++) {
                    v[i] = ((Number) raw.get(i)).floatValue();
                }
                inMemory.put(String.valueOf(row.get("sha")), v);
            }
            System.out.printf("[cache] 复用 %d 条 query 向量%n", inMemory.size());
        } catch (IOException | RuntimeException e) {
            System.out.println("[warn] query 向量缓存读取失败，忽略：" + e.getMessage());
        }
        return inMemory;
    }

    private void appendCache(String sha, float[] vec) {
        try {
            List<Float> boxed = new ArrayList<>(vec.length);
            for (float v : vec) {
                boxed.add(v);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sha", sha);
            row.put("vec", boxed);
            Files.writeString(cachePath,
                    mapper.writeValueAsString(row) + "\n", StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            inMemory.put(sha, vec);
        } catch (IOException e) {
            System.out.println("[warn] query 向量缓存写入失败：" + e.getMessage());
        }
    }

    private static String sha256(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(d);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
