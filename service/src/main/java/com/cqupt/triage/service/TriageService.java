package com.cqupt.triage.service;

import com.cqupt.triage.config.LlmProperties;
import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.llm.LabelParser;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.cqupt.triage.retrieval.HybridRetriever;
import com.cqupt.triage.retrieval.IssueStore;
import com.cqupt.triage.repository.TriageRecordRepository;
import com.cqupt.triage.web.BatchTriageRequest;
import com.cqupt.triage.web.BatchTriageResponse;
import com.github.benmanes.caffeine.cache.Cache;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

/**
 * 分诊主流程：检索相似历史 → 构造提示词 → 调模型 → 解析标签 → 落库。
 */
@Service
public class TriageService {

    /** 批量分诊时同时打到模型的最大并发，避免把上游打爆。 */
    private static final int MAX_BATCH_CONCURRENCY = 8;

    private final LlmClient llm;
    private final PromptBuilder prompts;
    private final HybridRetriever retriever;
    private final IssueStore store;
    private final Cache<String, Label> labelCache;
    private final TriageRecordWriter writer;
    private final TriageRecordRepository recordRepository;
    private final LlmProperties llmProps;

    public TriageService(LlmClient llm, PromptBuilder prompts, HybridRetriever retriever,
                         IssueStore store, Cache<String, Label> labelCache,
                         TriageRecordWriter writer, TriageRecordRepository recordRepository,
                         LlmProperties llmProps) {
        this.llm = llm;
        this.prompts = prompts;
        this.retriever = retriever;
        this.store = store;
        this.labelCache = labelCache;
        this.writer = writer;
        this.recordRepository = recordRepository;
        this.llmProps = llmProps;
    }

    /**
     * 只算不落库。
     *
     * <p>级联分诊需要先看 one-shot 的结论（标签是否解析失败、检索有没有命中）再决定要不要升级，
     * 升级后的最终标签只落一次库；因此把「算」和「存」拆开，
     * {@link #triage} 仍然保持原来的语义（算完就落库）。</p>
     */
    public TriageResult classify(long number, String title, String body) {
        return classify(number, title, body, java.util.Set.of());
    }

    /**
     * 同 {@link #classify}，但检索时排除指定编号。
     *
     * <p>评测集样本本身就在语料里，不排除会命中自己（见 ADR-0001 的语义泄漏）。</p>
     */
    public TriageResult classify(long number, String title, String body, java.util.Set<Long> excludeNumbers) {
        long start = System.nanoTime();
        String fingerprint = fingerprint(title, body);
        Issue target = new Issue(number, title, body, "", List.of());

        // 两路检索各用各的文本（与离线评测脚本逐字对齐），再 RRF 融合
        String lexical = Issue.bm25Text(title, body);
        String semantic = Issue.embedText(title, body);
        List<SimilarIssue> similar = retriever.searchExcluding(lexical, semantic, 5, excludeNumbers);

        Label cached = labelCache.getIfPresent(fingerprint);
        boolean hit = cached != null;

        Label label;
        if (hit) {
            label = cached;
        } else {
            String raw = llm.chat(prompts.build(examplesFor(lexical, semantic), target));
            label = LabelParser.parse(raw);
            if (label != Label.UNKNOWN) {
                labelCache.put(fingerprint, label);
            }
        }

        long latencyMs = (System.nanoTime() - start) / 1_000_000L;
        return new TriageResult(label, similar, latencyMs, hit);
    }

    public TriageResult triage(long number, String title, String body) {
        TriageResult result = classify(number, title, body);
        persist(fingerprint(title, body), result.label(), result.latencyMs(), result.cacheHit());
        return result;
    }

    /**
     * 批量分诊：每条一个虚拟线程，用信号量把真正打到模型的并发压到 8。
     * 单条失败只影响它自己，其余照常返回。
     */
    public BatchTriageResponse triageBatch(List<BatchTriageRequest.Item> items) {
        long start = System.nanoTime();
        Semaphore permits = new Semaphore(MAX_BATCH_CONCURRENCY);
        List<Callable<BatchTriageResponse.Item>> tasks = new ArrayList<>(items.size());

        for (BatchTriageRequest.Item item : items) {
            tasks.add(() -> {
                permits.acquire();
                try {
                    TriageResult r = triage(0L, item.title(), item.body() == null ? "" : item.body());
                    return new BatchTriageResponse.Item(
                            item.title(), r.label().text(), r.latencyMs(), r.cacheHit(), null);
                } catch (Exception e) {
                    return new BatchTriageResponse.Item(
                            item.title(), null, 0L, false,
                            e.getClass().getSimpleName() + ": " + e.getMessage());
                } finally {
                    permits.release();
                }
            });
        }

        List<BatchTriageResponse.Item> results = new ArrayList<>(items.size());
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Future<BatchTriageResponse.Item> f : executor.invokeAll(tasks)) {
                results.add(f.get());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("批量分诊被中断", e);
        } catch (Exception e) {
            throw new IllegalStateException("批量分诊失败", e);
        }

        int ok = (int) results.stream().filter(r -> r.error() == null).count();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        return new BatchTriageResponse(results.size(), ok, results.size() - ok, elapsedMs, results);
    }

    /**
     * few-shot 示例从哪来。
     *
     * <p>默认 {@code static}—— 这不是偷懒：A/B/C 三臂在同一批 146 条上做过配对检验，
     * 检索示例和「静态 + 检索」都没有打赢静态 12-shot（CI 全部跨 0，见
     * {@code reports/aug_prompt.md}）。默认值跟着证据走，不跟着先进感走。</p>
     */
    private List<Issue> examplesFor(String lexical, String semantic) {
        String mode = llmProps.fewShotMode();
        if ("static".equalsIgnoreCase(mode)) {
            return store.fewShot();
        }
        List<Issue> retrieved = retriever.labeledNeighbors(
                lexical, semantic, llmProps.retrievedShots(), -1);
        if (retrieved.size() < llmProps.retrievedShots()) {
            // 带标签的近邻不够就整段退回静态示例，别混着用 —— 混用会让示例数量和构成都不受控
            return store.fewShot();
        }
        if ("hybrid".equalsIgnoreCase(mode)) {
            List<Issue> out = new ArrayList<>(store.fewShot().size() + retrieved.size());
            out.addAll(store.fewShot());
            out.addAll(retrieved);
            return out;
        }
        return retrieved;
    }

    /** 纯词法检索：不调模型、不产生费用，供 {@code GET /api/similar} 使用。 */
    public List<SimilarIssue> similar(String query, int topK) {
        return retriever.bm25().search(query, topK);
    }

    /**
     * 混合检索：多花一次 query embedding 调用，换更高的召回。
     *
     * <p>没配 embedding key 或向量文件缺失时自动退回纯 BM25，调用方无须判断。</p>
     */
    public List<SimilarIssue> similarHybrid(String query, int topK) {
        return retriever.search(query, topK);
    }

    public String retrievalMode() {
        return retriever.mode().name();
    }

    public int corpusSize() {
        return retriever.bm25().size();
    }

    /** 已落库的分诊记录数（去重后）。 */
    public long recordCount() {
        return recordRepository.count();
    }

    /**
     * 并发下同一份内容可能被同时插入，唯一键冲突时退化为更新。
     * 插入和更新各自在独立事务里（见 {@link TriageRecordWriter}），
     * 否则冲突会把当前事务标记成 rollback-only，后面就没法改了。
     */
    private void persist(String fingerprint, Label label, long latencyMs, boolean cacheHit) {
        try {
            writer.insert(fingerprint, label.text(), latencyMs, cacheHit);
        } catch (DataIntegrityViolationException race) {
            writer.update(fingerprint, label.text(), latencyMs, cacheHit);
        }
    }

    public static String fingerprint(String title, String body) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((title + "\u0000" + (body == null ? "" : body)).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
