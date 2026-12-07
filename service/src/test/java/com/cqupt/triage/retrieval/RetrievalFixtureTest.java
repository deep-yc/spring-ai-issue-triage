package com.cqupt.triage.retrieval;

import com.cqupt.triage.domain.Issue;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真实语料路径的回归测试（P1.5）。
 *
 * <p>为什么单独一个测试：其它检索测试喂的是手搓的 3 条假数据，
 * 能证明「算法对」，证明不了「真的 60 条 + 真的 numpy 向量能装进服务里」。
 * 这一轮就踩到过一次只有真实启动才会暴露的问题（record 多构造器导致构造器绑定失败）。</p>
 *
 * <p>fixture 的来源：从 {@code data/issues.jsonl} 取前 60 条、从
 * {@code data/emb_ebe42f20.npz} 取对应的前 60 行（numpy 真实产出，不是自造的随机数）。
 * 重新生成见 {@link #regenerateFixtureWhenAsked()}。</p>
 */
class RetrievalFixtureTest {

    private static final Path DOCS = Path.of("src/test/resources/fixtures/retrieval/docs60.jsonl");
    private static final Path EMB = Path.of("src/test/resources/fixtures/retrieval/emb60.npz");
    private static final int DOCS_LIMIT = 60;
    private static final int BODY_CHARS = 600;

    // 语料里有 repo/state/comments 等一堆字段，测试用的 mapper 必须和线上一样忽略未知字段
    private final ObjectMapper mapper = com.fasterxml.jackson.databind.json.JsonMapper.builder()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .build();

    /** 只有显式加 {@code -Dfixture.regen=true} 时才写文件，平时什么都不做。 */
    @Test
    void regenerateFixtureWhenAsked() throws Exception {
        if (!Boolean.getBoolean("fixture.regen")) {
            return;
        }
        Path srcDocs = Path.of("../data/issues.jsonl");
        Path srcEmb = Path.of("../data/emb_ebe42f20.npz");
        assertTrue(Files.exists(srcDocs), "缺少 " + srcDocs.toAbsolutePath());
        assertTrue(Files.exists(srcEmb), "缺少 " + srcEmb.toAbsolutePath());

        List<String> lines = Files.readAllLines(srcDocs, StandardCharsets.UTF_8);
        assertEquals(3027, lines.size(), "语料行数变了，fixture 需要重新审视");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < DOCS_LIMIT; i++) {
            Issue issue = mapper.readValue(lines.get(i), Issue.class);
            Issue trimmed = new Issue(issue.number(), issue.title(),
                    clip(issue.body(), BODY_CHARS).replace("\n", " "), issue.createdAt(),
                    issue.labels(), issue.label());
            out.append(mapper.writeValueAsString(trimmed)).append('\n');
        }
        Files.createDirectories(DOCS.getParent());
        Files.writeString(DOCS, out.toString(), StandardCharsets.UTF_8);

        float[][] all = NpzReader.readMatrix(srcEmb);
        assertEquals(3027, all.length);
        float[][] subset = new float[DOCS_LIMIT][];
        System.arraycopy(all, 0, subset, 0, DOCS_LIMIT);
        NpzWriter.writeMatrix(EMB, subset);
        System.out.printf("[fixture] 写出 %d 条文档 + %d×%d 向量%n",
                DOCS_LIMIT, subset.length, subset[0].length);
    }

    @Test
    void fixtureIsRealNumpyOutput() throws IOException {
        float[][] vectors = NpzReader.readMatrix(EMB);
        assertEquals(DOCS_LIMIT, vectors.length);
        assertEquals(1024, vectors[0].length);
        // 这两个数是从真实 npz 里读出来的：证明 fixture 是 numpy 产出的那一份，不是随机数
        assertEquals(-0.04316609f, vectors[0][0], 1e-6);
        assertEquals(0.07966229f, vectors[0][1], 1e-6);
    }

    @Test
    void corpusLoadsAndKeepsTimeOrder() throws IOException {
        List<Issue> docs = docs();
        assertEquals(DOCS_LIMIT, docs.size());
        for (int i = 1; i < docs.size(); i++) {
            assertTrue(docs.get(i - 1).createdAt().compareTo(docs.get(i).createdAt()) <= 0,
                    "语料必须按时间升序，否则向量行会和文档错位");
        }
        assertTrue(docs.stream().allMatch(d -> !d.createdAt().isEmpty()), "createdAt 不能为空");
    }

    @Test
    void bm25FindsTheDocumentByItsOwnTitle() {
        List<Issue> docs = docs();
        Bm25Index index = new Bm25Index(docs);
        for (int i : new int[]{5, 29, 57}) {
            long expected = docs.get(i).number();
            List<Hit> hits = index.rank(docs.get(i).title(), 5, -1);
            assertFalse(hits.isEmpty(), "doc " + i + " 的标题应该能搜到东西");
            assertEquals(expected, docs.get(hits.get(0).docId()).number(),
                    "doc " + i + " 用自己标题检索，第一名应该是它自己");
        }
    }

    @Test
    void denseSearchOverRealVectorsRanksTheSameVectorFirst() throws IOException {
        float[][] vectors = NpzReader.readMatrix(EMB);
        DenseIndex dense = new DenseIndex(vectors);
        for (int i : new int[]{0, 17, 58}) {
            List<Hit> hits = dense.search(vectors[i], 1, -1);
            assertEquals(i, hits.get(0).docId());
            assertEquals(1.0, hits.get(0).score(), 1e-4);
        }
    }

    @Test
    void hybridOverRealVectorsRespectsTheTimeWindow() throws IOException {
        List<Issue> docs = docs();
        float[][] vectors = NpzReader.readMatrix(EMB);
        Bm25Index bm25 = new Bm25Index(docs);
        DenseIndex dense = new DenseIndex(vectors);

        int pivot = 30;
        Issue target = docs.get(pivot);
        int window = bm25.countBefore(target.createdAt());
        assertEquals(pivot, window, "窗口应当正好卡在第 " + pivot + " 条之前");

        QueryEmbedder embedder = new QueryEmbedder() {
            @Override
            public boolean available() {
                return true;
            }

            @Override
            public float[] embed(String text) {
                return vectors[pivot];
            }

            @Override
            public String model() {
                return "fixture";
            }
        };
        HybridRetriever retriever = new HybridRetriever(bm25, dense, embedder,
                new com.cqupt.triage.config.RetrievalProperties(null, null, "k", null, 50, 60, 5, true, "linear", 0.5));

        for (Hit h : retriever.rank(target.title(), target.text(), 10, window)) {
            assertTrue(h.docId() < window, "窗口内不该出现第 " + h.docId() + " 条（≥ " + window + "）");
        }
        assertEquals(0, retriever.rank(target.title(), target.text(), 10, 0).size(),
                "窗口为 0 时一条都不该返回");
    }

    private List<Issue> docs() {
        try {
            List<Issue> out = new ArrayList<>();
            for (String line : Files.readAllLines(DOCS, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    out.add(mapper.readValue(line, Issue.class));
                }
            }
            return out;
        } catch (IOException e) {
            throw new IllegalStateException("fixture 读取失败: " + DOCS.toAbsolutePath(), e);
        }
    }

    private static String clip(String text, int n) {
        String t = text == null ? "" : text.strip();
        return t.length() <= n ? t : t.substring(0, n);
    }
}
