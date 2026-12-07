package com.cqupt.triage.eval;

import com.cqupt.triage.config.DataProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.llm.LabelParser;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.cqupt.triage.retrieval.Bm25Index;
import com.cqupt.triage.retrieval.Hit;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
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
 * 「检索增强 few-shot」实验：把检索到的近邻喂进 prompt，看它到底救不救得了分类。
 *
 * <p>三个臂，同一批 146 条样本、同一个 system prompt、同一套渲染代码，
 * 唯一变量是「示例从哪来」：</p>
 *
 * <ul>
 *   <li><b>A 静态 12-shot</b>：现成的 {@code fewshot_v1.jsonl}（P0 之前的生产路径）</li>
 *   <li><b>B 检索 3-shot</b>：时间窗内的近邻，只用带标签的</li>
 *   <li><b>C 静态 + 检索</b>：12 + 3 = 15 条</li>
 * </ul>
 *
 * <p>判读方式和 {@code scripts/compare.py} 一致：优先看 Δ 的配对 bootstrap 95% CI，
 * 再看 McNemar 精确检验。CI 跨 0 就是「分不出高下」，不许拿点估计当结论。</p>
 *
 * <pre>
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=aug-eval [--limit=8]
 * </pre>
 */
@Component
@Profile("aug-eval")
public class AugEvalRunner implements ApplicationRunner {

    private static final List<String> LABELS = List.of("bug", "enhancement", "documentation", "question");
    private static final int RETRIEVED_SHOTS = 3;
    private static final int CANDIDATE_DEPTH = 20;
    private static final int MAX_CONCURRENCY = 8;
    private static final int BOOTSTRAP = 4000;
    private static final long SEED = 42L;

    private final PromptBuilder prompts;
    private final LlmClient llm;
    private final HybridRetriever retriever;
    private final Bm25Index bm25;
    private final IssueStore store;
    private final DataProperties data;
    private final ObjectMapper mapper;

    public AugEvalRunner(PromptBuilder prompts, LlmClient llm, HybridRetriever retriever,
                         Bm25Index bm25, IssueStore store, DataProperties data, ObjectMapper mapper) {
        this.prompts = prompts;
        this.llm = llm;
        this.retriever = retriever;
        this.bm25 = bm25;
        this.store = store;
        this.data = data;
        this.mapper = mapper;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<EvalItem> items = load(Path.of(data.evalPath()));
        int limit = items.size();
        if (args.containsOption("limit")) {
            List<String> v = args.getOptionValues("limit");
            if (v != null && !v.isEmpty()) {
                limit = Math.min(limit, Integer.parseInt(v.get(0)));
            }
        }
        items = items.subList(0, limit);
        System.out.printf("[aug] 样本 %d 条，静态示例 %d 条，检索示例上限 %d 条%n",
                items.size(), store.fewShot().size(), RETRIEVED_SHOTS);

        // 1) 为每条样本检索「它之前」的近邻（带标签的才算数）
        List<List<Issue>> retrieved = new ArrayList<>(items.size());
        int withEnough = 0;
        for (EvalItem it : items) {
            List<Issue> picks = retrieveLabeledShots(it);
            retrieved.add(picks);
            if (picks.size() >= RETRIEVED_SHOTS) {
                withEnough++;
            }
        }
        System.out.printf("[aug] 检索到 ≥%d 条带标签近邻的样本：%d/%d%n",
                RETRIEVED_SHOTS, withEnough, items.size());

        // 2) 三个臂各自跑一遍
        Map<String, List<String>> preds = new LinkedHashMap<>();
        preds.put("A 静态12-shot", predict(items, "A", retrieved));
        preds.put("B 检索3-shot", predict(items, "B", retrieved));
        preds.put("C 静态+检索", predict(items, "C", retrieved));

        List<String> gold = items.stream().map(EvalItem::label).toList();

        // 3) 指标
        Map<String, double[]> metrics = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : preds.entrySet()) {
            metrics.put(e.getKey(), new double[]{accuracy(gold, e.getValue()),
                    macroF1(gold, e.getValue())});
        }

        List<String> md = new ArrayList<>();
        md.add("# 检索增强 few-shot 实验\n");
        md.add("- 样本：**" + items.size() + "** 条（`split_type_test_nonempty.jsonl`）");
        md.add("- 静态示例：**" + store.fewShot().size() + "** 条；检索示例上限 **"
                + RETRIEVED_SHOTS + "** 条");
        md.add("- 唯一的变量是「示例从哪来」，system prompt 与渲染代码三臂共用");
        md.add("");
        md.add("## 三臂对比\n");
        md.add("| 方案 | accuracy | macro-F1 |");
        md.add("| --- | --- | --- |");
        for (Map.Entry<String, double[]> e : metrics.entrySet()) {
            md.add(String.format("| %s | **%.4f** | **%.4f** |", e.getKey(), e.getValue()[0], e.getValue()[1]));
        }
        md.add("");

        // 4) 配对检验：A vs B、A vs C
        String[] names = {"A 静态12-shot", "B 检索3-shot", "C 静态+检索"};
        for (int i = 1; i < names.length; i++) {
            md.addAll(compare(names[0], names[i], gold, preds.get(names[0]), preds.get(names[i])));
        }

        md.add("## 怎么读这份报告\n");
        md.add("- Δ 的 95% CI 跨 0 → **分不出高下**，不能拿点估计当结论");
        md.add("- CI 整段在 0 右侧 → B/C 显著更好；整段在左侧 → 静态示例更好");
        md.add("- McNemar p ≥ 0.05 → 差异可以用抛硬币解释");
        md.add("");
        md.add("> 注意：单次运行、temperature=0。LLM 仍有 run-to-run 波动（历史实测 macro-F1 ±2 点），");
        md.add("> 所以 ±2 点以内的差异不应被解读为改进。");

        Path dest = Path.of("../reports/aug_prompt.md");
        Files.createDirectories(dest.getParent());
        Files.write(dest, String.join("\n", md).getBytes(StandardCharsets.UTF_8));

        // 5) 逐条预测落盘，便于和 Python 侧 diff
        Path predFile = Path.of("../reports/aug_pred.jsonl");
        try (var w = Files.newBufferedWriter(predFile, StandardCharsets.UTF_8)) {
            for (int i = 0; i < items.size(); i++) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("number", items.get(i).number());
                row.put("gold", gold.get(i));
                row.put("A", preds.get("A 静态12-shot").get(i));
                row.put("B", preds.get("B 检索3-shot").get(i));
                row.put("C", preds.get("C 静态+检索").get(i));
                w.write(mapper.writeValueAsString(row));
                w.write("\n");
            }
        }

        System.out.println("\n" + String.join("\n", md));
        System.out.println("written to " + dest.toAbsolutePath());
        System.out.println("predictions to " + predFile.toAbsolutePath());
        System.exit(0);
    }

    /** 时间窗内、带标签、且不是自己的近邻。 */
    private List<Issue> retrieveLabeledShots(EvalItem item) {
        int window = item.createdAt().isEmpty() ? -1 : bm25.countBefore(item.createdAt());
        if (window == 0) {
            return List.of();
        }
        String lexical = Issue.bm25Text(item.title(), item.body());
        String semantic = Issue.embedText(item.title(), item.body());
        List<Hit> hits = retriever.rank(lexical, semantic, CANDIDATE_DEPTH, window);
        List<Issue> docs = bm25.docs();
        List<Issue> picks = new ArrayList<>(RETRIEVED_SHOTS);
        for (Hit h : hits) {
            Issue d = docs.get(h.docId());
            if (d.number() == item.number() || !LABELS.contains(d.goldLabel())) {
                continue;
            }
            picks.add(d);
            if (picks.size() >= RETRIEVED_SHOTS) {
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
            List<Future<String>> futures = pool.invokeAll(tasks);
            for (Future<String> f : futures) {
                out.add(f.get());
            }
        } catch (Exception e) {
            throw new IllegalStateException("臂 " + arm + " 预测失败", e);
        }
        System.out.printf("[aug] 臂 %s 完成 %d 条%n", arm, out.size());
        return out;
    }

    private static List<Issue> concat(List<Issue> a, List<Issue> b) {
        List<Issue> out = new ArrayList<>(a.size() + b.size());
        out.addAll(a);
        out.addAll(b);
        return out;
    }

    private List<String> compare(String aName, String bName, List<String> gold,
                                 List<String> a, List<String> b) {
        int n = gold.size();
        int aRightBWrong = 0;
        int aWrongBRight = 0;
        for (int i = 0; i < n; i++) {
            boolean ga = a.get(i).equals(gold.get(i));
            boolean gb = b.get(i).equals(gold.get(i));
            if (ga && !gb) {
                aRightBWrong++;
            }
            if (!ga && gb) {
                aWrongBRight++;
            }
        }
        double accA = accuracy(gold, a);
        double accB = accuracy(gold, b);
        double f1A = macroF1(gold, a);
        double f1B = macroF1(gold, b);
        double[] dAcc = bootstrap(gold, a, b, 0);
        double[] dF1 = bootstrap(gold, a, b, 1);
        double p = mcnemarExact(aRightBWrong, aWrongBRight);

        List<String> md = new ArrayList<>();
        md.add("## 配对比较：" + aName + " vs " + bName + "\n");
        md.add("| 方案 | accuracy | macro-F1 |");
        md.add("| --- | --- | --- |");
        md.add(String.format("| %s | %.4f | %.4f |", aName, accA, f1A));
        md.add(String.format("| %s | %.4f | %.4f |", bName, accB, f1B));
        md.add("");
        md.add("| 指标 | 点估计 | 95% CI（配对 bootstrap） | 结论 |");
        md.add("| --- | --- | --- | --- |");
        md.add(String.format("| Δaccuracy | %+.4f | [%+.4f, %+.4f] | %s |",
                accB - accA, dAcc[0], dAcc[1], verdict(dAcc)));
        md.add(String.format("| Δmacro-F1 | %+.4f | [%+.4f, %+.4f] | %s |",
                f1B - f1A, dF1[0], dF1[1], verdict(dF1)));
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

    /** which=0 给 Δaccuracy，which=1 给 Δmacro-F1。 */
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
        int lo = (int) (0.025 * BOOTSTRAP);
        int hi = (int) (0.975 * BOOTSTRAP) - 1;
        return new double[]{deltas[lo], deltas[hi]};
    }

    static double accuracy(List<String> gold, List<String> pred) {
        int ok = 0;
        for (int i = 0; i < gold.size(); i++) {
            if (gold.get(i).equals(pred.get(i))) {
                ok++;
            }
        }
        return gold.isEmpty() ? 0 : (double) ok / gold.size();
    }

    static double macroF1(List<String> gold, List<String> pred) {
        double sum = 0;
        int counted = 0;
        for (String label : LABELS) {
            int tp = 0;
            int fp = 0;
            int fn = 0;
            for (int i = 0; i < gold.size(); i++) {
                boolean g = label.equals(gold.get(i));
                boolean p = label.equals(pred.get(i));
                if (g && p) {
                    tp++;
                } else if (!g && p) {
                    fp++;
                } else if (g) {
                    fn++;
                }
            }
            if (tp + fp + fn == 0) {
                continue;
            }
            double prec = (tp + fp) == 0 ? 0 : (double) tp / (tp + fp);
            double rec = (tp + fn) == 0 ? 0 : (double) tp / (tp + fn);
            sum += (prec + rec) == 0 ? 0 : 2 * prec * rec / (prec + rec);
            counted++;
        }
        return counted == 0 ? 0 : sum / counted;
    }

    /** 双侧精确 McNemar：H0 下 b ~ Binomial(b+c, 0.5)。 */
    static double mcnemarExact(int b, int c) {
        int n = b + c;
        if (n == 0) {
            return 1.0;
        }
        int k = Math.min(b, c);
        BigInteger tail = BigInteger.ZERO;
        for (int i = 0; i <= k; i++) {
            tail = tail.add(binomial(n, i));
        }
        double den = Math.pow(2, n);
        double p = 2 * tail.doubleValue() / den;
        return Math.min(1.0, p);
    }

    private static BigInteger binomial(int n, int k) {
        BigInteger out = BigInteger.ONE;
        for (int i = 0; i < k; i++) {
            out = out.multiply(BigInteger.valueOf(n - i)).divide(BigInteger.valueOf(i + 1L));
        }
        return out;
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
