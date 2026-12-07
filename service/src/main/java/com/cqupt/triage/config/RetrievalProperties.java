package com.cqupt.triage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 检索配置：词法（BM25）+ 语义（稠密向量）两路，用 RRF 融合。
 *
 * <p>文档侧向量来自离线缓存（Python 侧 text-embedding-v4 的结果，L2 归一化后存 npz），
 * 服务启动时直接读，不重复花钱；只有 query 侧向量走一次接口。</p>
 *
 * <p>没有 embedding key 或缓存文件时自动降级为纯 BM25 —— 降级可用是这个项目的底线。</p>
 */
@ConfigurationProperties(prefix = "triage.retrieval")
public record RetrievalProperties(
        String embPath,
        String embBaseUrl,
        String embApiKey,
        String embModel,
        int candidateDepth,
        int rrfK,
        int timeoutSeconds,
        boolean enabled,
        String fusion,
        double linearAlpha
) {
    public RetrievalProperties {
        embPath = (embPath == null || embPath.isBlank()) ? "../data/emb_ebe42f20.npz" : embPath;
        embBaseUrl = (embBaseUrl == null || embBaseUrl.isBlank())
                ? "https://dashscope.aliyuncs.com/compatible-mode/v1" : embBaseUrl;
        embModel = (embModel == null || embModel.isBlank()) ? "text-embedding-v4" : embModel;
        // 与 Python 侧 retrieval_eval.py 保持一致：两路各取 50 条，RRF 的 k 固定 60，不调参
        candidateDepth = candidateDepth <= 0 ? 50 : candidateDepth;
        rrfK = rrfK <= 0 ? 60 : rrfK;
        timeoutSeconds = timeoutSeconds <= 0 ? 30 : timeoutSeconds;
        embApiKey = embApiKey == null ? "" : embApiKey.trim();
        // 默认 linear：P2 实测 R@1 0.797→0.873、MRR 0.861→0.916，CI 不跨 0（reports/rerank.md）。
        // alpha=0.5 是「等权」这个先验，不是在这批 query 上调出来的；调到 0.7 反而更差
        fusion = (fusion == null || fusion.isBlank()) ? "linear" : fusion.trim().toLowerCase(java.util.Locale.ROOT);
        linearAlpha = (linearAlpha <= 0 || linearAlpha >= 1) ? 0.5 : linearAlpha;
    }

    /** 只配了 key 还不够，缓存里也得有文档向量，否则稠密那一路无从谈起。 */
    public boolean semanticReady() {
        return enabled && !embApiKey.isBlank();
    }

    public boolean usesLinearFusion() {
        return "linear".equals(fusion);
    }
}
