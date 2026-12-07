package com.cqupt.triage.eval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

/**
 * 模块分类（11 类）在 Java 侧的 5 折交叉验证 —— P3。
 *
 * <p>为什么值得单独做：类型分类和检索都已经能在 Java 侧复现，
 * 只有模块分类还停在 Python 脚本里。简历上写「Java 复现全部指标」时，
 * 那一句是有条件的；把它补上，这句话才成立。</p>
 *
 * <p><b>协议上与 Python 的差异（必须写清楚）：</b></p>
 * <ul>
 *   <li>Python 的 few-shot 示例来自单独的 pool 文件，可能与被测折有交集；</li>
 *   <li>这里更严格：第 k 折的示例只从**其余 4 折**里按类别轮转抽 11 条（每类 1 条），
 *       保证示例和被测样本不重叠。</li>
 * </ul>
 * <p>所以两边的数字不该期待逐位一致，可比的量级和「均值±标准差」的稳定性。</p>
 *
 * <pre>
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=module-eval [--folds=5]
 * </pre>
 */
@Component
@Profile("module-eval")
public class ModuleEvalRunner implements ApplicationRunner {

    private static final List<String> LABELS = PromptBuilder.MODULE_LABELS;
    private static final int FEWSHOT = LABELS.size();
    private static final int MAX_CONCURRENCY = 8;
    private static final Path FOLD_DIR = Path.of("../data");

    private final PromptBuilder prompts;
    private final LlmClient llm;
    private final ObjectMapper mapper = JsonMapper.builder()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .build();

    public ModuleEvalRunner(PromptBuilder prompts, LlmClient llm) {
        this.prompts = prompts;
        this.llm = llm;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        int folds = 5;
        if (args.containsOption("folds")) {
            List<String> v = args.getOptionValues("folds");
            if (v != null && !v.isEmpty()) {
                folds = Math.min(5, Integer.parseInt(v.get(0)));
            }
        }
        int limit = 0;
        if (args.containsOption("limit")) {
            List<String> v = args.getOptionValues("limit");
            if (v != null && !v.isEmpty()) {
                limit = Integer.parseInt(v.get(0));
            }
        }

        List<List<EvalItem>> allFolds = new ArrayList<>();
        for (int f = 1; f <= 5; f++) {
            allFolds.add(load(FOLD_DIR.resolve("split_module_cv_fold" + f + ".jsonl")));
        }
        System.out.printf("[module] 折数 %d，样本 %s%n", folds,
                allFolds.stream().limit(folds).mapToInt(List::size).boxed().toList());

        List<String> md = new ArrayList<>();
        md.add("# 模块分类：Java 侧 5 折交叉验证\n");
        md.add("- 类别：**" + LABELS.size() + "** 个（" + String.join(" / ", LABELS) + "）");
        md.add("- 提示词：`SYSTEM_MODULE_V2`（与 Python 侧逐字一致）");
        md.add("- 测试折：" + folds + " 折，共 "
                + allFolds.stream().limit(folds).mapToInt(List::size).sum() + " 条");
        md.add("- **协议差异**：示例只从其余 4 折里按类别轮转抽 " + FEWSHOT
                + " 条（每类 1 条），保证示例与测试样本不重叠；Python 侧的示例来自单独 pool，可能与被测折有交集。\n");

        md.add("## 逐折结果\n");
        md.add("| fold | n | accuracy | macro-F1 |");
        md.add("| --- | --- | --- | --- |");

        List<Double> accs = new ArrayList<>();
        List<Double> f1s = new ArrayList<>();
        List<String> allGold = new ArrayList<>();
        List<String> allPred = new ArrayList<>();

        for (int f = 0; f < folds; f++) {
            List<EvalItem> test = allFolds.get(f);
            if (limit > 0) {
                test = test.subList(0, Math.min(limit, test.size()));
            }
            List<Issue> shots = shotsFromOtherFolds(allFolds, f);
            List<String> pred = predict(test, shots);
            List<String> gold = test.stream().map(EvalItem::label).toList();
            double acc = accuracy(gold, pred);
            double f1 = macroF1(gold, pred);
            accs.add(acc);
            f1s.add(f1);
            allGold.addAll(gold);
            allPred.addAll(pred);
            md.add(String.format("| %d | %d | %.4f | %.4f |", f + 1, gold.size(), acc, f1));
            System.out.printf("[module] fold %d: acc=%.4f f1=%.4f%n", f + 1, acc, f1);
        }

        double accMean = accs.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double f1Mean = f1s.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double accStd = std(accs, accMean);
        double f1Std = std(f1s, f1Mean);

        md.add("");
        md.add("## 汇总\n");
        md.add("| 口径 | accuracy | macro-F1 |");
        md.add("| --- | --- | --- |");
        md.add(String.format("| 各折均值 ± 标准差 | **%.4f ± %.4f** | **%.4f ± %.4f** |",
                accMean, accStd, f1Mean, f1Std));
        md.add(String.format("| 合并全部样本 | %.4f | %.4f |",
                accuracy(allGold, allPred), macroF1(allGold, allPred)));
        md.add("");

        md.add("## 与 Python 的对照\n");
        md.add("| 口径 | Python（cv_module_v2.md） | Java（本次） |");
        md.add("| --- | --- | --- |");
        md.add(String.format("| accuracy（各折均值） | 0.6917 | %.4f |", accMean));
        md.add(String.format("| macro-F1（各折均值） | 0.6525 | %.4f |", f1Mean));
        md.add("");
        md.add("> Python 的 few-shot 来自单独 pool，可能与测试折有交集；这里只用其余折的样本当示例。");
        md.add("> 若 Java 的数字偏低，应先看是不是协议更严，而不是先怀疑实现。");

        Path dest = Path.of("../reports/java_module_cv.md");
        Files.createDirectories(dest.getParent());
        Files.write(dest, String.join("\n", md).getBytes(StandardCharsets.UTF_8));

        Path predFile = Path.of("../reports/java_module_pred.jsonl");
        try (var w = Files.newBufferedWriter(predFile, StandardCharsets.UTF_8)) {
            for (int i = 0; i < allGold.size(); i++) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("gold", allGold.get(i));
                row.put("pred", allPred.get(i));
                w.write(mapper.writeValueAsString(row));
                w.write("\n");
            }
        }

        System.out.println("\n" + String.join("\n", md));
        System.out.println("written to " + dest.toAbsolutePath());
        System.exit(0);
    }

    /** 其余折叠里按类别轮转抽示例：保证示例不和测试折重叠，且每类都出现。 */
    private List<Issue> shotsFromOtherFolds(List<List<EvalItem>> folds, int testFold) {
        Map<String, List<EvalItem>> byLabel = new LinkedHashMap<>();
        for (int f = 0; f < folds.size(); f++) {
            if (f == testFold) {
                continue;
            }
            for (EvalItem it : folds.get(f)) {
                byLabel.computeIfAbsent(it.label(), k -> new ArrayList<>()).add(it);
            }
        }
        List<Issue> shots = new ArrayList<>(FEWSHOT);
        int cursor = 0;
        while (shots.size() < FEWSHOT) {
            boolean added = false;
            for (String label : LABELS) {
                List<EvalItem> bucket = byLabel.get(label);
                if (bucket != null && cursor < bucket.size() && shots.size() < FEWSHOT) {
                    EvalItem ex = bucket.get(cursor);
                    // 示例的答案列一律用单数 label 渲染，避免 labels[0] 是 "help wanted" 之类的干扰项
                    shots.add(new Issue(ex.number(), ex.title(), ex.body(), ex.createdAt(),
                            List.of(), ex.label()));
                    added = true;
                }
            }
            if (!added) {
                break;
            }
            cursor++;
        }
        return shots;
    }

    private List<String> predict(List<EvalItem> items, List<Issue> shots) {
        Semaphore permits = new Semaphore(MAX_CONCURRENCY);
        List<Callable<String>> tasks = new ArrayList<>(items.size());
        for (EvalItem it : items) {
            tasks.add(() -> {
                permits.acquire();
                try {
                    Issue target = new Issue(it.number(), it.title(), it.body(), it.createdAt(), List.of());
                    String raw = llm.chat(prompts.build(PromptBuilder.SYSTEM_MODULE_V2, shots, target));
                    String text = parseModule(raw);
                    return LABELS.contains(text) ? text : "other";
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
            throw new IllegalStateException("模块分类预测失败", e);
        }
        return out;
    }

    /**
     * 从模型输出里抽模块标签。
     *
     * <p>不能复用 {@code LabelParser}：那是给四类任务写的，正则只接受纯字母，
     * 而模块标签里有空格（{@code "vector store"}、{@code "chat memory"}），
     * 复用会让所有带空格的模块统统退化成 unknown —— 第一次跑全 0 分就是这么来的。</p>
     */
    static String parseModule(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"label\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(raw);
        if (m.find()) {
            String candidate = m.group(1).trim().toLowerCase(java.util.Locale.ROOT);
            for (String label : LABELS) {
                if (label.equals(candidate)) {
                    return label;
                }
            }
        }
        String lower = raw.toLowerCase(java.util.Locale.ROOT);
        String best = null;
        for (String label : LABELS) {
            if (lower.contains(label) && (best == null || label.length() > best.length())) {
                best = label;
            }
        }
        return best == null ? "unknown" : best;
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

    /** macro-F1：只对「在 gold 或 pred 里出现过」的类别求平均，避免把 11 类全算进去稀释。 */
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

    private static double std(List<Double> values, double mean) {
        if (values.size() <= 1) {
            return 0;
        }
        double sq = 0;
        for (double v : values) {
            sq += (v - mean) * (v - mean);
        }
        return Math.sqrt(sq / (values.size() - 1));
    }

    private List<EvalItem> load(Path path) throws Exception {
        if (!Files.exists(path)) {
            throw new IllegalStateException("fold 文件不存在: " + path.toAbsolutePath());
        }
        List<EvalItem> out = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            EvalItem it = mapper.readValue(line, EvalItem.class);
            if (LABELS.contains(it.label())) {
                out.add(it);
            }
        }
        return out;
    }
}
