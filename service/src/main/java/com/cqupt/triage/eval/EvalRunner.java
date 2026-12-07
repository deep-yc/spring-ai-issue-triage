package com.cqupt.triage.eval;

import com.cqupt.triage.config.DataProperties;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.service.TriageService;
import com.fasterxml.jackson.databind.ObjectMapper;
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

/**
 * 用 Java 服务跑评测集，复现 Python 侧的指标。
 *
 * <p>启动方式：</p>
 * <pre>
 * mvn -q -DskipTests package
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=eval --limit=20
 * </pre>
 */
@Component
@Profile("eval")
public class EvalRunner implements ApplicationRunner {

    private static final List<String> LABELS =
            List.of("bug", "enhancement", "documentation", "question");

    private final TriageService service;
    private final DataProperties data;
    private final ObjectMapper mapper;

    public EvalRunner(TriageService service, DataProperties data, ObjectMapper mapper) {
        this.service = service;
        this.data = data;
        this.mapper = mapper;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<EvalItem> items = load(Path.of(data.evalPath()));

        int limit = 0;
        if (args.containsOption("limit")) {
            List<String> v = args.getOptionValues("limit");
            if (v != null && !v.isEmpty()) {
                limit = Integer.parseInt(v.get(0));
            }
        }
        if (limit > 0 && limit < items.size()) {
            items = items.subList(0, limit);
        }

        System.out.printf("[eval] %d items, calling the service%n", items.size());

        List<String> gold = new ArrayList<>();
        List<String> pred = new ArrayList<>();
        long start = System.nanoTime();
        int done = 0;
        for (EvalItem it : items) {
            TriageResult r = service.triage(it.number(), it.title(), it.body());
            gold.add(it.label());
            pred.add(r.label() == Label.UNKNOWN ? "unknown" : r.label().text());
            done++;
            if (done % 20 == 0) {
                System.out.printf("  [%d/%d]%n", done, items.size());
            }
        }

        Metrics.Report rep = Metrics.compute(gold, pred, LABELS);
        double seconds = (System.nanoTime() - start) / 1e9;

        System.out.println();
        System.out.println("================ Java evaluation ================");
        System.out.printf("items: %d   elapsed: %.1fs   %.2f s/item%n", rep.n(), seconds,
                rep.n() == 0 ? 0 : seconds / rep.n());
        System.out.printf("accuracy = %.4f%n", rep.accuracy());
        System.out.printf("macro-F1 = %.4f%n", rep.macroF1());
        System.out.println();
        System.out.printf("%-16s %8s %10s %10s %10s%n", "label", "support", "precision", "recall", "F1");
        for (Metrics.ClassMetrics c : rep.perClass()) {
            System.out.printf("%-16s %8d %10.3f %10.3f %10.3f%n",
                    c.label(), c.support(), c.precision(), c.recall(), c.f1());
        }
        System.out.println("==============================================");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("n", rep.n());
        out.put("accuracy", rep.accuracy());
        out.put("macroF1", rep.macroF1());
        out.put("seconds", seconds);        List<Map<String, Object>> per = new ArrayList<>();
        for (Metrics.ClassMetrics c : rep.perClass()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", c.label());
            m.put("support", c.support());
            m.put("precision", c.precision());
            m.put("recall", c.recall());
            m.put("f1", c.f1());
            per.add(m);
        }
        out.put("perClass", per);

        Path dest = Path.of("../reports/java_eval.json");
        Files.createDirectories(dest.getParent());
        mapper.writerWithDefaultPrettyPrinter().writeValue(dest.toFile(), out);
        System.out.println("written to " + dest.toAbsolutePath());

        // 逐条预测，用于和 Python 侧 diff —— 只有能逐条对比，才谈得上「可复现」
        Path predFile = Path.of("../reports/java_pred.jsonl");
        try (var w = Files.newBufferedWriter(predFile, StandardCharsets.UTF_8)) {
            for (int i = 0; i < items.size(); i++) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("number", items.get(i).number());
                row.put("gold", gold.get(i));
                row.put("pred", pred.get(i));
                w.write(mapper.writeValueAsString(row));
                w.write("\n");
            }
        }
        System.out.println("per-item predictions written to " + predFile.toAbsolutePath());

        System.exit(0);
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
            if (!it.label().isBlank()) {
                out.add(it);
            }
        }
        return out;
    }
}
