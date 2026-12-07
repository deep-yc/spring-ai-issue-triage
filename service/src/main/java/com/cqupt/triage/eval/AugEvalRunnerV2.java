package com.cqupt.triage.eval;

import com.cqupt.triage.config.DataProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.llm.LabelParser;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.cqupt.triage.retrieval.Bm25Index;
import com.cqupt.triage.retrieval.DenseIndex;
import com.cqupt.triage.retrieval.Hit;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
import com.cqupt.triage.retrieval.QueryEmbedder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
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
 * P0.5：把「检索增强 few-shot」这个实验重做一遍，修掉第一版（{@link AugEvalRunner}）的三个缺陷。
 *
 * <p>第一版的结论是「检索示例没赢」，但那个实验有三个前提问题：</p>
 * <ol>
 *   <li><b>候选池含大量无标签文档</b> → 146 条里只有 85 条能凑齐 3 条带标签近邻，
 *       B 臂实际不是稳定的 3-shot；</li>
 *   <li><b>不做类平衡</b> → 近邻高度同质，3 条示例经常全是 {@code bug}，
 *       等于给 prompt 写进一个偏向；</li>
 *   <li><b>每臂只跑一次</b> → 单次波动就有 ±2 点，跟待测差异同量级。</li>
 * </ol>
 *
 * <p>这一版对应地改三处：从**有标签的 521 条**里检索、按标签去重（每类最多 1 条）、
 * 每臂跑 {@code --runs} 次并报均值±标准差，配对检验用「多次运行的多数票」当稳定预测。</p>
 *
 * <pre>
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=aug-eval-v2 --runs=3
 * </pre>
 */
@Component
@Profile("aug-eval-v2")
public class AugEvalRunnerV2 implements ApplicationRunner {

    private static final List<String> LABELS = List.of("bug", "enhancement", "documentation", "question");
    private static final int SHOTS = 3;
    private static final int MAX_CONCURRENCY = 8;
    private static final int BOOTSTRAP = 4000;
    private static final long SEED = 42L;

    private final PromptBuilder prompts;
    private final LlmClient llm;
    private final Bm25Index bm25;
    private final DenseIndex dense;
    private final QueryEmbedder embedder;
    private final IssueStore store;
    private final DataProperties data;
    private final ObjectMapper mapper;

    public AugEvalRunnerV2(PromptBuilder prompts, LlmClient llm, Bm25Index bm25, DenseIndex dense,
                           QueryEmbedder embedder, IssueStore store, DataProperties data,
                           ObjectMapper mapper) {
        this.prompts = prompts;
        this.llm = llm;
        this.bm25 = bm25;
        this.dense = dense;
        this.embedder = embedder;
        this.store = store;
        this.data = data;
        this.mapper = mapper;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        int runs = intOption(args, "runs", 3);
        List<EvalItem> items = load(Path.of(data.evalPath()));
        System.out.printf("[v2] 样本 %d 条，每臂 %d 次运行%n", items.size(), runs);

        // 1) 只拿有标签的 issue 建一个「示例池」——这是第一版最大的漏洞
        List<Issue> pool = new ArrayList<>();
        List<Integer> poolSourceIds = new ArrayList<>();
        List<Issue> all = bm25.docs();
        for (int i = 0; i < all.size(); i++) {
            Issue d = all.get(i);
            if (LABELS.contains(d.goldLabel())) {
                pool.add(d);
                poolSourceIds.add(i);
            }
        }
        float[][] poolVectors = new float[pool.size()][];
        int skipped = 0;
        for (int i = 0; i < pool.size(); i++) {
            float[] v = dense.vectorAt(poolSourceIds.get(i));
            if (v == null) {
                skipped++;
                v = new float[dense.dim()];
            }
            poolVectors[i] = v;
        }
        System.out.printf("[v2] 有标签示例池 %d 条（缺向量 %d 条）%n", pool.size(), skipped);
        HybridRetriever poolRetriever = new HybridRetriever(
                new Bm25Index(pool), new DenseIndex(poolVectors), embedder,
                new com.cqupt.triage.config.RetrievalProperties(null, null, "x", null, 40, 60, 20, true, "rrf", 0.5));

        // 2) 为每条样本检索：池内、时间窗内、每类最多一条
        List<List<Issue>> retrieved = new ArrayList<>(items.size());
        int enough = 0;
        for (EvalItem it : items) {
            List<Issue> picks = balancedShots(poolRetriever, it);
            retrieved.add(picks);
            if (picks.size() >= SHOTS) {
                enough++;
            }
        }
        System.out.printf("[v2] 能凑齐 %d 条带标签近邻的样本：%d/%d%n", SHOTS, enough, items.size());

        // 3) 每臂跑 runs 次
        List<Map<String, List<String>>> perRun = new ArrayList<>();
        for (int r = 1; r <= runs; r++) {
            Map<String, List<String>> arm = new LinkedHashMap<>();
            arm.put("A 静态12-shot", predict(items, "A", retrieved));
            arm.put("B 检索3-shot（类平衡）", predict(items, "B", retrieved));
            arm.put("C 静态+检索", predict(items, "C", retrieved));
            perRun.add(arm);
            System.out.printf("[v2] 第 %d 轮完成%n", r);
        }

        List<String> gold = items.stream().map(EvalItem::label).toList();

        // 4) 报告
        List<String> md = new ArrayList<>();
        md.add("# 检索增强 few-shot：v2（修掉三个前提问题后重做）\n");
        md.add("- 样本：**" + items.size() + "** 条（`split_type_test_nonempty.jsonl`）");
        md.add("- 示例池：**" + pool.size() + "** 条（仅取有标签的 issue，第一版是 3027 条全量）");
        md.add("- 每条样本能凑齐 " + SHOTS + " 条带标签近邻的比例：**" + enough + "/" + items.size() + "**");
        md.add("- 类平衡：同一标签最多取 1 条示例");
        md.add("- 每臂运行 **" + runs + "** 次，配对检验用多次运行的多数票");
        md.add("");
        md.add("## 逐次结果\n");
        md.add("| 轮次 | A acc | A F1 | B acc | B F1 | C acc | C F1 |");
        md.add("| --- | --- | --- | --- | --- | --- | --- |");
        for (int r = 0; r < perRun.size(); r++) {
            Map<String, List<String>> arm = perRun.get(r);
            md.add(String.format("| %d | %.4f | %.4f | %.4f | %.4f | %.4f | %.4f |", r + 1,
                    accuracy(gold, arm.get("A 静态12-shot")), macroF1(gold, arm.get("A 静态12-shot")),
                    accuracy(gold, arm.get("B 检索3-shot（类平衡）")), macroF1(gold, arm.get("B 检索3-shot（类平衡）")),
                    accuracy(gold, arm.get("C 静态+检索")), macroF1(gold, arm.get("C 静态+检索"))));
        }
        md.add("");

        md.add("## 均值 ± 标准差\n");
        md.add("| 方案 | accuracy | macro-F1 |");
        md.add("| --- | --- | --- |");
        for (String arm : perRun.get(0).keySet()) {
            double[] acc = stats(perRun, arm, gold, true);
            double[] f1 = stats(perRun, arm, gold, false);
            md.add(String.format("| %s | %.4f ± %.4f | %.4f ± %.4f |",
                    arm, acc[0], acc[1], f1[0], f1[1]));
        }
        md.add("");

        // 5) 多数票 + 配对检验
        Map<String, List<String>> stable = new LinkedHashMap<>();
        for (String arm : perRun.get(0).keySet()) {
            stable.put(arm, majorityVote(perRun, arm));
        }
        String[] names = {"A 静态12-shot", "B 检索3-shot（类平衡）", "C 静态+检索"};
        for (int i = 1; i < names.length; i++) {
            md.addAll(compare(names[0], names[i], gold, stable.get(names[0]), stable.get(names[i])));
        }

        md.add("## 结论怎么下\n");
        md.add("- 先看均值差，再看 95% CI：CI 跨 0 就是「这轮实验分不出高下」");
        md.add("- 均值的标准差大于差值 → 样本量不够，加运行次数也不会救，要加样本");
        md.add("- 无论结果正负，都写进报告；负结果同样挡住一次没有证据的默认值变更");

        Path dest = Path.of("../reports/aug_prompt_v2.md");
        Files.createDirectories(dest.getParent());
        Files.write(dest, String.join("\n", md).getBytes(StandardCharsets.UTF_8));

        Path predFile = Path.of("../reports/aug_pred_v2.jsonl");
        try (var w = Files.newBufferedWriter(predFile, StandardCharsets.UTF_8)) {
            for (int i = 0; i < items.size(); i++) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("number", items.get(i).number());
                row.put("gold", gold.get(i));
                row.put("A", stable.get("A 静态12-shot").get(i));
                row.put("B", stable.get("B 检索3-shot（类平衡）").get(i));
                row.put("C", stable.get("C 静态+检索").get(i));
                w.write(mapper.writeValueAsString(row));
                w.write("\n");
            }
        }

        System.out.println("\n" + String.join("\n", md));
        System.out.println("written to " + dest.toAbsolutePath());
        System.exit(0);
    }

    /** 池内 + 时间窗内 + 类平衡的近邻。 */
    private List<Issue> balancedShots(HybridRetriever poolRetriever, EvalItem item) {
        int window = item.createdAt().isEmpty() ? -1 : poolRetriever.bm25().countBefore(item.createdAt());
        if (window == 0) {
            return List.of();
        }
        String lexical = Issue.bm25Text(item.title(), item.body());
        String semantic = Issue.embedText(item.title(), item.body());
        List<Hit> hits = poolRetriever.rank(lexical, semantic, 40, window);
        List<Issue> docs = poolRetriever.bm25().docs();
        List<Issue> picks = new ArrayList<>(SHOTS);
        java.util.Set<String> usedLabels = new java.util.HashSet<>();
        for (Hit h : hits) {
            Issue d = docs.get(h.docId());
            if (d.number() == item.number() || usedLabels.contains(d.goldLabel())) {
                continue;
            }
            usedLabels.add(d.goldLabel());
            picks.add(d);
            if (picks.size() >= SHOTS) {
                break;
            }
        }
        return picks;
    }

    private List<String> predict(List<EvalItem> items, String arm, List<List<Issue>> retrieved) {
        Semaphore permits = new Semaphore(MAX_CONCURRENCY);
        List<Callable<String>> tasks = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            int idx = i;
            tasks.add(() -> {
                permits.acquire();
                try {
                    EvalItem it = items.get(idx);
                    Issue target = new Issue(it.number(), it.title(), it.body(), it.createdAt(), List.of());
                    List<Issue> examples = switch (arm) {
                        case "A" -> store.fewShot();
                        case "B" -> retrieved.get(idx);
                        default -> concat(store.fewShot(), retrieved.get(idx));
                    };
                    String raw = llm.chat(prompts.build(examples, target));
                    var label = LabelParser.parse(raw);
                    return label == null ? "unknown" : label.text();
                } catch (Exception e) {
                    return "error";
                } finally {
                    permits.release();
                }
            });
        }
        List<String> out = new ArrayList<>(items.size());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Future<String> f : pool.invokeAll(tasks)) {
                out.add(f.get());
            }
        } catch (Exception e) {
            throw new IllegalStateException("臂 " + arm + " 预测失败", e);
        }
        return out;
    }

    private static List<Issue> concat(List<Issue> a, List<Issue> b) {
        List<Issue> out = new ArrayList<>(a.size() + b.size());
        out.addAll(a);
        out.addAll(b);
        return out;
    }

    private List<String> majorityVote(List<Map<String, List<String>>> perRun, String arm) {
        int n = perRun.get(0).get(arm).size();
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Map<String, Integer> votes = new HashMap<>();
            for (Map<String, List<String>> run : perRun) {
                votes.merge(run.get(arm).get(i), 1, Integer::sum);
            }
            out.add(votes.entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey).orElse("unknown"));
        }
        return out;
    }

    /** 返回 {mean, std}。 */
    private double[] stats(List<Map<String, List<String>>> perRun, String arm, List<String> gold,
                           boolean accuracyNotF1) {
        double sum = 0;
        double sumSq = 0;
        for (Map<String, List<String>> run : perRun) {
            double v = accuracyNotF1 ? accuracy(gold, run.get(arm)) : macroF1(gold, run.get(arm));
            sum += v;
            sumSq += v * v;
        }
        int n = perRun.size();
        double mean = sum / n;
        double variance = n <= 1 ? 0 : (sumSq - n * mean * mean) / (n - 1);
        return new double[]{mean, Math.sqrt(Math.max(variance, 0))};
    }

    private List<String> compare(String aName, String bName, List<String> gold,
                                 List<String> a, List<String> b) {
        int aRightBWrong = 0;
        int aWrongBRight = 0;
        for (int i = 0; i < gold.size(); i++) {
            boolean ga = a.get(i).equals(gold.get(i));
            boolean gb = b.get(i).equals(gold.get(i));
            if (ga && !gb) {
                aRightBWrong++;
            }
            if (!ga && gb) {
                aWrongBRight++;
            }
        }
        double[] dAcc = bootstrap(gold, a, b, 0);
        double[] dF1 = bootstrap(gold, a, b, 1);
        double p = AugEvalRunner.mcnemarExact(aRightBWrong, aWrongBRight);

        List<String> md = new ArrayList<>();
        md.add("## 配对比较（多次运行多数票）：" + aName + " vs " + bName + "\n");
        md.add("| 方案 | accuracy | macro-F1 |");
        md.add("| --- | --- | --- |");
        md.add(String.format("| %s | %.4f | %.4f |", aName, accuracy(gold, a), macroF1(gold, a)));
        md.add(String.format("| %s | %.4f | %.4f |", bName, accuracy(gold, b), macroF1(gold, b)));
        md.add("");
        md.add("| 指标 | 点估计 | 95% CI（配对 bootstrap） | 结论 |");
        md.add("| --- | --- | --- | --- |");
        md.add(String.format("| Δaccuracy | %+.4f | [%+.4f, %+.4f] | %s |",
                accuracy(gold, b) - accuracy(gold, a), dAcc[0], dAcc[1], verdict(dAcc)));
        md.add(String.format("| Δmacro-F1 | %+.4f | [%+.4f, %+.4f] | %s |",
                macroF1(gold, b) - macroF1(gold, a), dF1[0], dF1[1], verdict(dF1)));
        md.add("");
        md.add("| 逐条配对 | 条数 |");
        md.add("| --- | --- |");
        md.add("| A 对 / B 错 | " + aRightBWrong + " |");
        md.add("| A 错 / B 对 | " + aWrongBRight + " |");
        md.add(String.format("| 精确 McNemar p | **%.4f** |", p));
        md.add("");
        return md;
    }

    private static String verdict(double[] ci) {
        if (ci[0] > 0) {
            return "B 显著更好";
        }
        if (ci[1] < 0) {
            return "A 显著更好";
        }
        return "**分不出高下**（CI 跨 0）";
    }

    private double[] bootstrap(List<String> gold, List<String> a, List<String> b, int which) {
        int n = gold.size();
        Random rng = new Random(SEED);
        double[] deltas = new double[BOOTSTRAP];
        List<String> sa = new ArrayList<>(n);
        List<String> sb = new ArrayList<>(n);
        List<String> sg = new ArrayList<>(n);
        for (int t = 0; t < BOOTSTRAP; t++) {
            sa.clear();
            sb.clear();
            sg.clear();
            for (int i = 0; i < n; i++) {
                int idx = rng.nextInt(n);
                sa.add(a.get(idx));
                sb.add(b.get(idx));
                sg.add(gold.get(idx));
            }
            deltas[t] = which == 0
                    ? accuracy(sg, sb) - accuracy(sg, sa)
                    : macroF1(sg, sb) - macroF1(sg, sa);
        }
        java.util.Arrays.sort(deltas);
        return new double[]{deltas[(int) (0.025 * BOOTSTRAP)], deltas[(int) (0.975 * BOOTSTRAP) - 1]};
    }

    private static double accuracy(List<String> gold, List<String> pred) {
        int ok = 0;
        for (int i = 0; i < gold.size(); i++) {
            if (gold.get(i).equals(pred.get(i))) {
                ok++;
            }
        }
        return gold.isEmpty() ? 0 : (double) ok / gold.size();
    }

    private static double macroF1(List<String> gold, List<String> pred) {
        return AugEvalRunner.macroF1(gold, pred);
    }

    private static int intOption(ApplicationArguments args, String name, int fallback) {
        if (!args.containsOption(name)) {
            return fallback;
        }
        List<String> v = args.getOptionValues(name);
        return (v == null || v.isEmpty()) ? fallback : Integer.parseInt(v.get(0));
    }

    private List<EvalItem> load(Path path) throws Exception {
        if (!Files.exists(path)) {
            throw new IllegalStateException("Eval set not found: " + path.toAbsolutePath());
        }
        List<EvalItem> out = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            EvalItem it = mapper.readValue(line, EvalItem.class);
            if (!it.label().isBlank() && LABELS.contains(it.label())) {
                out.add(it);
            }
        }
        return out;
    }
}
