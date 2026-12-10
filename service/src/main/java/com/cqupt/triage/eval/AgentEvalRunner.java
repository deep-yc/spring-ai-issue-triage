package com.cqupt.triage.eval;

import com.cqupt.triage.agent.AgentOutcome;
import com.cqupt.triage.agent.AgentProperties;
import com.cqupt.triage.agent.AgentTriageService;
import com.cqupt.triage.agent.EscalationPolicy;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 三臂评测：{@code off}（纯 one-shot）/ {@code cascade}（默认）/ {@code always}（全量 Agent）。
 *
 * <pre>
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=agent-eval --limit=20
 * java -jar target/triage-service-0.1.0.jar --spring.profiles.active=agent-eval --concurrency=6
 * </pre>
 *
 * <p><b>口径先说清楚，免得报告被当成结论：</b></p>
 * <ul>
 *   <li>三条臂共用同一次 one-shot，所以差异只来自「要不要查证」；</li>
 *   <li>标签有金标，**动作没有**：历史 issue 的最终标签可查，但「当时应该 assign 还是 ask_reporter」
 *       没有 ground truth。所以这里只报标签指标与决策可用率，不报动作准确率；</li>
 *   <li>146 条样本、单次运行：macro-F1 的置信区间约 ±5 点，臂间差异小于 2 点不该被解读为改进
 *       （与本项目其他评测同一条规矩）。</li>
 * </ul>
 */
@Component
@Profile("agent-eval")
public class AgentEvalRunner implements ApplicationRunner {

    private static final List<String> LABELS =
            List.of("bug", "enhancement", "documentation", "question");

    private final TriageService triage;
    private final AgentTriageService agent;
    private final AgentProperties props;
    private final DataProperties data;
    private final ObjectMapper mapper;

    public AgentEvalRunner(TriageService triage, AgentTriageService agent, AgentProperties props,
                           DataProperties data, ObjectMapper mapper) {
        this.triage = triage;
        this.agent = agent;
        this.props = props;
        this.data = data;
        this.mapper = mapper;
    }

    /** 一条样本的三臂结果。 */
    private record Row(long number, String gold, String oneShot, String cascadeLabel,
                       boolean cascadeEscalated, String cascadeReason, String alwaysLabel,
                       String action, long duplicateOf, String stopReason, int tools,
                       long oneShotMs, long cascadeMs, long alwaysMs, String firstTool, String error) {
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<EvalItem> items = load(Path.of(data.evalPath()));
        int limit = intOption(args, "limit", 0);
        if (limit > 0 && limit < items.size()) {
            items = items.subList(0, limit);
        }
        int concurrency = Math.max(1, intOption(args, "concurrency", 6));

        EscalationPolicy cascadePolicy = new EscalationPolicy(withMode("cascade"));
        EscalationPolicy alwaysPolicy = new EscalationPolicy(withMode("always"));

        System.out.printf("[agent-eval] %d items x 3 arms, concurrency=%d%n", items.size(), concurrency);

        List<Row> rows = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        try {
            List<Callable<Row>> tasks = new ArrayList<>();
            for (EvalItem it : items) {
                tasks.add(() -> evaluate(it, cascadePolicy, alwaysPolicy));
            }
            int done = 0;
            for (Future<Row> f : pool.invokeAll(tasks)) {
                rows.add(getOrError(f, items.get(done)));
                done++;
                if (done % 10 == 0) {
                    System.out.printf("  [%d/%d]%n", done, items.size());
                }
            }
        } finally {
            pool.shutdownNow();
        }

        rows.sort(Comparator.comparingLong(Row::number));
        report(rows);
        System.exit(0);
    }

    private Row evaluate(EvalItem it, EscalationPolicy cascade, EscalationPolicy always) {
        long t0 = System.nanoTime();
        TriageResult base;
        try {
            // 排除样本自身：否则 top-1 永远是它自己，闸门 100% 升级、判「自己重复自己」
            base = triage.classify(it.number(), it.title(), it.body(), java.util.Set.of(it.number()));
        } catch (RuntimeException e) {
            return new Row(it.number(), it.label(), "error", "error", false, "", "error",
                    "", 0, "", 0, 0, 0, 0, "", e.toString());
        }
        long oneShotMs = (System.nanoTime() - t0) / 1_000_000L;

        AgentOutcome cascadeOut = safeDecide(base, it, cascade);
        // 已经升级的样本，两臂做的是同一件事：直接复用，省掉一半调用
        AgentOutcome alwaysOut = cascadeOut.escalated()
                ? new AgentOutcome(true, "mode=always", cascadeOut.decision(), cascadeOut.run(),
                        cascadeOut.label())
                : safeDecide(base, it, always);
        long cascadeMs = oneShotMs + (cascadeOut.run() == null ? 0 : cascadeOut.run().elapsedMs());
        long alwaysTotal = oneShotMs + (alwaysOut.run() == null ? 0 : alwaysOut.run().elapsedMs());

        String firstTool = alwaysOut.run() == null || alwaysOut.run().steps().isEmpty()
                ? ""
                : alwaysOut.run().steps().get(0).tool();
        String stop = alwaysOut.run() == null ? "not_escalated" : alwaysOut.run().stopReason();
        int tools = alwaysOut.run() == null ? 0 : alwaysOut.run().toolCalls();

        return new Row(it.number(), it.label(), text(base.label()),
                text(cascadeOut.label()), cascadeOut.escalated(), cascadeOut.reason(),
                text(alwaysOut.label()),
                alwaysOut.decision().action().text(), alwaysOut.decision().duplicateOf(),
                stop, tools, oneShotMs, cascadeMs, alwaysTotal, firstTool, "");
    }

    private Row getOrError(Future<Row> f, EvalItem it) {
        try {
            return f.get();
        } catch (Exception e) {
            return new Row(it.number(), it.label(), "error", "error", false, "", "error",
                    "", 0, "", 0, 0, 0, 0, "", e.toString());
        }
    }

    private AgentOutcome safeDecide(TriageResult base, EvalItem it, EscalationPolicy policy) {
        try {
            return agent.decide(base, it.title(), it.body(), policy);
        } catch (RuntimeException e) {
            return AgentOutcome.notEscalated("error: " + e.getMessage(), base.label());
        }
    }

    private static String text(Label l) {
        return l == Label.UNKNOWN ? "unknown" : l.text();
    }

    private void report(List<Row> rows) throws Exception {
        int n = rows.size();
        double oneShotAcc = accuracy(rows, Row::oneShot);
        double cascadeAcc = accuracy(rows, Row::cascadeLabel);
        double alwaysAcc = accuracy(rows, Row::alwaysLabel);
        Metrics.Report oneShotF1 = Metrics.compute(col(rows, Row::gold), col(rows, Row::oneShot), LABELS);
        Metrics.Report cascadeF1 = Metrics.compute(col(rows, Row::gold), col(rows, Row::cascadeLabel), LABELS);
        Metrics.Report alwaysF1 = Metrics.compute(col(rows, Row::gold), col(rows, Row::alwaysLabel), LABELS);

        long escalated = rows.stream().filter(Row::cascadeEscalated).count();
        long usable = rows.stream().filter(r -> r.error().isEmpty() && !"unknown".equals(r.action())
                && !r.action().isEmpty()).count();
        long duplicate = rows.stream().filter(r -> "close_duplicate".equals(r.action())).count();
        long changedVsOneShot = rows.stream().filter(r -> !r.alwaysLabel().equals(r.oneShot())).count();
        long tools = rows.stream().mapToLong(Row::tools).sum();
        long errors = rows.stream().filter(r -> !r.error().isEmpty()).count();
        // 泄漏信号：判「自己重复自己」只可能来自「样本自己还在候选里」
        long selfDuplicate = rows.stream()
                .filter(r -> r.duplicateOf() > 0 && r.duplicateOf() == r.number()).count();

        Map<String, Integer> actions = new TreeMap<>();
        Map<String, Integer> stops = new TreeMap<>();
        for (Row r : rows) {
            actions.merge(r.action().isEmpty() ? "none" : r.action(), 1, Integer::sum);
            stops.merge(r.stopReason().isEmpty() ? "none" : r.stopReason(), 1, Integer::sum);
        }

        System.out.println();
        System.out.println("=============== Agent evaluation (3 arms) ===============");
        System.out.printf("items: %d   escalated(cascade): %d (%.1f%%)   errors: %d%n",
                n, escalated, n == 0 ? 0 : 100.0 * escalated / n, errors);
        System.out.printf("%-10s %10s %10s %10s %10s%n", "arm", "acc", "macroF1", "p50ms", "p95ms");
        printArm("off", oneShotF1, oneShotAcc, rows, Row::oneShotMs);
        printArm("cascade", cascadeF1, cascadeAcc, rows, Row::cascadeMs);
        printArm("always", alwaysF1, alwaysAcc, rows, Row::alwaysMs);
        System.out.printf("decisions usable: %d/%d   close_duplicate: %d   label changed vs one-shot: %d (%.1f%%)%n",
                usable, n, duplicate, changedVsOneShot, n == 0 ? 0 : 100.0 * changedVsOneShot / n);
        if (selfDuplicate > 0) {
            System.out.printf("!! self-duplicate decisions: %d —— 样本自身仍在候选里，结果不可用%n", selfDuplicate);
        }
        System.out.printf("avg tool calls (always arm): %.2f%n", n == 0 ? 0 : (double) tools / n);
        System.out.println("actions: " + actions);
        System.out.println("stop reasons: " + stops);
        System.out.println("=======================================================");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", n);
        out.put("escalated", escalated);
        out.put("errors", errors);
        out.put("accuracy", Map.of("off", oneShotAcc, "cascade", cascadeAcc, "always", alwaysAcc));
        out.put("macroF1", Map.of("off", oneShotF1.macroF1(), "cascade", cascadeF1.macroF1(),
                "always", alwaysF1.macroF1()));
        out.put("latencyP50Ms", Map.of("off", p50(rows, Row::oneShotMs),
                "cascade", p50(rows, Row::cascadeMs), "always", p50(rows, Row::alwaysMs)));
        out.put("latencyP95Ms", Map.of("off", p95(rows, Row::oneShotMs),
                "cascade", p95(rows, Row::cascadeMs), "always", p95(rows, Row::alwaysMs)));
        out.put("actions", actions);
        out.put("stopReasons", stops);
        out.put("avgToolCalls", n == 0 ? 0 : (double) tools / n);
        out.put("labelChangedVsOneShot", changedVsOneShot);
        out.put("selfDuplicateDecisions", selfDuplicate);
        out.put("note", "动作无金标，只报标签指标与决策可用率；146 条样本、单次运行，臂间差异 <2pt 不可解读");

        Path json = Path.of("../reports/agent_eval.json");
        Files.createDirectories(json.getParent());
        mapper.writerWithDefaultPrettyPrinter().writeValue(json.toFile(), out);

        Path jsonl = Path.of("../reports/agent_eval_items.jsonl");
        try (var w = Files.newBufferedWriter(jsonl, StandardCharsets.UTF_8)) {
            for (Row r : rows) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("number", r.number());
                m.put("gold", r.gold());
                m.put("one_shot", r.oneShot());
                m.put("cascade", r.cascadeLabel());
                m.put("cascade_escalated", r.cascadeEscalated());
                m.put("cascade_reason", r.cascadeReason());
                m.put("always", r.alwaysLabel());
                m.put("action", r.action());
                m.put("duplicate_of", r.duplicateOf());
                m.put("stop_reason", r.stopReason());
                m.put("tools", r.tools());
                m.put("first_tool", r.firstTool());
                m.put("ms_one_shot", r.oneShotMs());
                m.put("ms_cascade", r.cascadeMs());
                m.put("ms_always", r.alwaysMs());
                if (!r.error().isEmpty()) {
                    m.put("error", r.error());
                }
                w.write(mapper.writeValueAsString(m));
                w.write("\n");
            }
        }

        Path md = Path.of("../reports/agent_eval.md");
        Files.writeString(md, markdown(rows, oneShotF1, cascadeF1, alwaysF1, oneShotAcc, cascadeAcc,
                alwaysAcc, escalated, usable, duplicate, changedVsOneShot, tools, actions, stops,
                selfDuplicate),
                StandardCharsets.UTF_8);

        System.out.println("written: " + json.toAbsolutePath());
        System.out.println("written: " + md.toAbsolutePath());
        System.out.println("written: " + jsonl.toAbsolutePath());
    }

    private void printArm(String name, Metrics.Report rep, double acc, List<Row> rows,
                          java.util.function.ToLongFunction<Row> ms) {
        System.out.printf("%-10s %10.4f %10.4f %10d %10d%n",
                name, acc, rep.macroF1(), p50(rows, ms), p95(rows, ms));
    }

    private String markdown(List<Row> rows, Metrics.Report off, Metrics.Report cascade,
                            Metrics.Report always, double offAcc, double cascadeAcc, double alwaysAcc,
                            long escalated, long usable, long duplicate, long changed, long tools,
                            Map<String, Integer> actions, Map<String, Integer> stops,
                            long selfDuplicate) {
        int n = rows.size();
        StringBuilder sb = new StringBuilder();
        sb.append("# Agent 三臂评测（off / cascade / always）\n\n");
        sb.append("> 生成时间：").append(java.time.Instant.now())
          .append("　样本：").append(n).append(" 条（`split_type_test_nonempty.jsonl`）\n\n");
        sb.append("## 结果\n\n");
        sb.append("| 臂 | accuracy | macro-F1 | p50 (ms) | p95 (ms) |\n");
        sb.append("| --- | --- | --- | --- | --- |\n");
        sb.append(String.format(Locale.ROOT, "| off（one-shot） | %.4f | %.4f | %d | %d |%n",
                offAcc, off.macroF1(), p50(rows, Row::oneShotMs), p95(rows, Row::oneShotMs)));
        sb.append(String.format(Locale.ROOT, "| cascade（默认） | %.4f | %.4f | %d | %d |%n",
                cascadeAcc, cascade.macroF1(), p50(rows, Row::cascadeMs), p95(rows, Row::cascadeMs)));
        sb.append(String.format(Locale.ROOT, "| always（全量 Agent） | %.4f | %.4f | %d | %d |%n",
                alwaysAcc, always.macroF1(), p50(rows, Row::alwaysMs), p95(rows, Row::alwaysMs)));
        sb.append("\n");
        sb.append("- 升级比例（cascade）：").append(escalated).append('/').append(n)
          .append(n == 0 ? "" : String.format(Locale.ROOT, "（%.1f%%）", 100.0 * escalated / n)).append('\n');
        sb.append("- 决策可用（always 臂给出合法动作）：").append(usable).append('/').append(n).append('\n');
        sb.append("- `close_duplicate` 判决：").append(duplicate).append(" 条\n");
        sb.append("- 标签被 Agent 改变：").append(changed).append(" 条\n");
        sb.append("- 自判重复（`duplicate_of` 等于自身）：").append(selfDuplicate)
          .append(" 条（不为 0 说明评测集样本还在候选里，结果不可用）\n");
        sb.append("- 平均工具调用（always）：").append(n == 0 ? "0" : String.format(Locale.ROOT, "%.2f", (double) tools / n)).append('\n');
        sb.append("- 动作分布：`").append(actions).append("`\n");
        sb.append("- 停止原因：`").append(stops).append("`\n\n");

        sb.append("## 口径与限制\n\n");
        sb.append("1. **动作没有金标。** 历史 issue 有最终标签，但没有「当时该 assign 还是 ask_reporter」的 ground truth，"
                + "所以这里只报标签指标、决策可用率与动作分布，**不报动作准确率**。\n");
        sb.append("2. **臂间差异的解释要保守。** 146 条样本、单次运行，macro-F1 的 95% CI 约 ±5 点；"
                + "小于 2 点的差异不应被解读为改进（与 `reports/` 其他评测同一条规矩）。\n");
        sb.append("3. **三条臂共用同一次 one-shot**，差异只来自「要不要查证」，不含 one-shot 的模型波动。\n");
        sb.append("4. 延迟是单条串行耗时，不含并发收益；`always` 臂的成本约为 one-shot 的 2-4 倍（按调用次数估）。\n\n");

        sb.append("## 逐条明细\n\n");
        sb.append("见 `reports/agent_eval_items.jsonl`；下表只列前 20 条。\n\n");
        sb.append("| # | gold | one-shot | cascade | always | action | tools | stop |\n");
        sb.append("| --- | --- | --- | --- | --- | --- | --- | --- |\n");
        for (Row r : rows.stream().limit(20).toList()) {
            sb.append("| ").append(r.number()).append(" | ").append(r.gold())
              .append(" | ").append(r.oneShot()).append(" | ").append(r.cascadeLabel())
              .append(" | ").append(r.alwaysLabel()).append(" | ").append(r.action())
              .append(" | ").append(r.tools()).append(" | ").append(r.stopReason()).append(" |\n");
        }
        return sb.toString();
    }

    private AgentProperties withMode(String mode) {
        return new AgentProperties(props.enabled(), mode, props.maxSteps(), props.maxToolCalls(),
                props.searchTopK(), props.duplicateTitleOverlap(), props.repo(), props.githubToken(),
                props.maxTokens());
    }

    private static List<String> col(List<Row> rows, java.util.function.Function<Row, String> f) {
        List<String> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            out.add(f.apply(r));
        }
        return out;
    }

    private static double accuracy(List<Row> rows, java.util.function.Function<Row, String> f) {
        long hit = rows.stream().filter(r -> f.apply(r).equals(r.gold())).count();
        return rows.isEmpty() ? 0 : (double) hit / rows.size();
    }

    private static long p50(List<Row> rows, java.util.function.ToLongFunction<Row> f) {
        return percentile(rows, f, 0.50);
    }

    private static long p95(List<Row> rows, java.util.function.ToLongFunction<Row> f) {
        return percentile(rows, f, 0.95);
    }

    /** 最近秩法，样本少时不插值。 */
    private static long percentile(List<Row> rows, java.util.function.ToLongFunction<Row> f, double p) {
        if (rows.isEmpty()) {
            return 0;
        }
        List<Long> v = rows.stream().map(r -> f.applyAsLong(r)).sorted().toList();
        int idx = (int) Math.ceil(p * v.size()) - 1;
        return v.get(Math.max(0, Math.min(idx, v.size() - 1)));
    }

    private static int intOption(ApplicationArguments args, String name, int def) {
        if (!args.containsOption(name)) {
            return def;
        }
        List<String> v = args.getOptionValues(name);
        if (v == null || v.isEmpty()) {
            return def;
        }
        try {
            return Integer.parseInt(v.get(0).trim());
        } catch (NumberFormatException e) {
            return def;
        }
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
