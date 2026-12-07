package com.cqupt.triage.service;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import com.cqupt.triage.domain.TriageResult;
import com.cqupt.triage.llm.LabelParser;
import com.cqupt.triage.llm.LlmClient;
import com.cqupt.triage.llm.PromptBuilder;
import com.cqupt.triage.retrieval.Bm25Index;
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
    private final Bm25Index index;
    private final IssueStore store;
    private final Cache<String, Label> labelCache;
    private final TriageRecordWriter writer;
    private final TriageRecordRepository recordRepository;

    public TriageService(LlmClient llm, PromptBuilder prompts, Bm25Index index,
                         IssueStore store, Cache<String, Label> labelCache,
                         TriageRecordWriter writer, TriageRecordRepository recordRepository) {
        this.llm = llm;
        this.prompts = prompts;
        this.index = index;
        this.store = store;
        this.labelCache = labelCache;
        this.writer = writer;
        this.recordRepository = recordRepository;
    }

    public TriageResult triage(long number, String title, String body) {
        long start = System.nanoTime();
        String fingerprint = fingerprint(title, body);
        Issue target = new Issue(number, title, body, "", List.of());

        List<SimilarIssue> similar = index.search(title + "\n" + body, 5);

        Label cached = labelCache.getIfPresent(fingerprint);
        boolean hit = cached != null;

        Label label;
        if (hit) {
            label = cached;
        } else {
            String raw = llm.chat(prompts.build(store.fewShot(), target));
            label = LabelParser.parse(raw);
            if (label != Label.UNKNOWN) {
                labelCache.put(fingerprint, label);
            }
        }

        long latencyMs = (System.nanoTime() - start) / 1_000_000L;
        persist(fingerprint, label, latencyMs, hit);
        return new TriageResult(label, similar, latencyMs, hit);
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

    public List<SimilarIssue> similar(String query, int topK) {
        return index.search(query, topK);
    }

    public int corpusSize() {
        return index.size();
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

    static String fingerprint(String title, String body) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((title + "\u0000" + (body == null ? "" : body)).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
