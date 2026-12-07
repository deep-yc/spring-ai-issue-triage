package com.cqupt.triage.retrieval;

/**
 * query 侧向量化的抽象。
 *
 * <p>抽成接口不是为了「未来可能换实现」，而是为了让融合逻辑可以在不联网、不花钱的
 * 单元测试里跑通 —— 检索是这套系统里最该被测的一段，却最容易因为依赖外部接口而没人测。</p>
 */
public interface QueryEmbedder {

    /** 是否具备调用条件（配了 key 且启用）。 */
    boolean available();

    /** 取一条文本的归一化向量；失败抛运行时异常，由调用方决定降级。 */
    float[] embed(String text);

    String model();
}
