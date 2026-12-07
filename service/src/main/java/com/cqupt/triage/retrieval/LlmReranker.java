package com.cqupt.triage.retrieval;

import com.cqupt.triage.domain.Issue;
import com.cqupt.triage.llm.LlmClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用一次模型调用对召回候选做 listwise 重排。
 *
 * <p>为什么值得试：召回是「词面 + 语义」两路打分，它对「同模块、同类名、都在聊 MCP」
 * 这类噪声没有分辨力；而重排能看到全文，能判断「是不是同一个问题」。
 * 代价是每条 query 多一次调用（约 1 秒），所以只该用在「贵但少」的路径上。</p>
 *
 * <p>解析策略：先找 {@code "order"} 数组，找不到就退化成「按出现顺序取候选编号」。
 * 任何异常都不许让检索挂掉 —— 失败就保持原顺序返回（这才是重排应有的失败姿态）。</p>
 */
@Component
public class LlmReranker implements Reranker {

    private static final Logger log = LoggerFactory.getLogger(LlmReranker.class);

    private static final Pattern ORDER_ARRAY = Pattern.compile("\"order\"\\s*:\\s*\\[([^]]*)]");
    private static final Pattern NUMBER = Pattern.compile("#?(\\d+)");

    private static final int QUERY_BODY_CHARS = 900;
    private static final int CANDIDATE_BODY_CHARS = 220;
    private static final int MAX_OUTPUT_TOKENS = 512;

    static final String SYSTEM = """
            You are helping triage issues in the spring-projects/spring-ai repository.
            You get a NEW issue and a list of CANDIDATE historical issues.
            Rank the candidates by how likely they describe the SAME underlying problem as the new issue.

            Rules:
            - Judge by the actual defect/request, not by shared vocabulary.
              Many issues mention MCP, tools, Flux or embeddings without sharing a problem.
            - Sharing a module or a class name is weak evidence; saying "it breaks" is not the same problem.
            - Keep every candidate in the output, best first. Never invent a number.
            - Reply with JSON only: {"order": [<candidate numbers, best first>]}""";

    private final LlmClient llm;

    public LlmReranker(LlmClient llm) {
        this.llm = llm;
    }

    @Override
    public String name() {
        return "llm-listwise";
    }

    @Override
    public List<Hit> rerank(String query, List<Hit> candidates, List<Issue> docs, int topK) {
        if (candidates.size() <= 1) {
            return candidates.size() <= topK ? candidates : candidates.subList(0, topK);
        }
        Map<Long, Hit> byNumber = new LinkedHashMap<>();
        for (Hit h : candidates) {
            byNumber.put(docs.get(h.docId()).number(), h);
        }
        String raw;
        try {
            raw = llm.chat(List.of(
                    Map.of("role", "system", "content", SYSTEM),
                    Map.of("role", "user", "content", userPrompt(query, candidates, docs))
            ), MAX_OUTPUT_TOKENS);
        } catch (RuntimeException e) {
            log.warn("重排调用失败，保持召回顺序：{}", e.getMessage());
            return truncate(candidates, topK);
        }
        List<Long> order = parseOrder(raw, byNumber.keySet());
        if (order.isEmpty()) {
            return truncate(candidates, topK);
        }
        Set<Long> seen = new LinkedHashSet<>();
        List<Hit> out = new ArrayList<>(candidates.size());
        for (Long number : order) {
            Hit h = byNumber.get(number);
            if (h != null && seen.add(number)) {
                out.add(h);
            }
        }
        for (Hit h : candidates) {
            if (seen.add(docs.get(h.docId()).number())) {
                out.add(h);
            }
        }
        return truncate(out, topK);
    }

    private List<Hit> truncate(List<Hit> hits, int topK) {
        return hits.size() <= topK ? hits : new ArrayList<>(hits.subList(0, topK));
    }

    private String userPrompt(String query, List<Hit> candidates, List<Issue> docs) {
        StringBuilder sb = new StringBuilder("NEW ISSUE\n");
        sb.append(clip(query, QUERY_BODY_CHARS)).append("\n\nCANDIDATES\n");
        for (Hit h : candidates) {
            Issue d = docs.get(h.docId());
            sb.append("### #").append(d.number()).append(' ').append(clip(d.title(), 160))
              .append("\n").append(clip(d.body(), CANDIDATE_BODY_CHARS)).append("\n\n");
        }
        sb.append("Reply with JSON only.");
        return sb.toString();
    }

    private static String clip(String text, int n) {
        String t = text == null ? "" : text.strip();
        return t.length() <= n ? t : t.substring(0, n) + "…";
    }

    /**
     * 从模型输出里抽出候选编号顺序。
     *
     * <p>只在 {@code "order"} 数组里找，找不到再退化扫全文 —— 否则正文里出现的
     * "spring-ai 1.x" 这类数字会被当成候选编号。</p>
     */
    static List<Long> parseOrder(String raw, Set<Long> allowed) {
        List<Long> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        Matcher array = ORDER_ARRAY.matcher(raw);
        String scope = array.find() ? array.group(1) : raw;
        Matcher m = NUMBER.matcher(scope);
        Set<Long> seen = new LinkedHashSet<>();
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            if (allowed.contains(n) && seen.add(n)) {
                out.add(n);
            }
        }
        return out;
    }
}
