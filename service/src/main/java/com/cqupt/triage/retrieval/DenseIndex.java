package com.cqupt.triage.retrieval;

import com.cqupt.triage.config.RetrievalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/**
 * 文档向量索引：内存里一个 {@code [3027][1024]} 的 float 矩阵，3027 条约 12 MB。
 *
 * <p>文档向量由 Python 侧离线算好（text-embedding-v4，L2 归一化），服务启动直接读 npz。
 * 不重复调接口 = 不重复花钱，也保证「报告里的数字」和「服务里的行为」用的是同一份向量。</p>
 *
 * <p>索引加载失败（文件缺失/格式不对）时 {@link #available()} 为 false，
 * 上层退回纯 BM25，而不是启动失败。</p>
 */
@Component
public class DenseIndex {

    private static final Logger log = LoggerFactory.getLogger(DenseIndex.class);

    private final float[][] vectors;
    private final int dim;

    @Autowired
    public DenseIndex(RetrievalProperties props) {
        float[][] loaded = new float[0][];
        int d = 0;
        if (props.enabled()) {
            try {
                loaded = NpzReader.readMatrix(Path.of(props.embPath()));
                d = loaded.length == 0 ? 0 : loaded[0].length;
                log.info("稠密索引已加载：{} 条 × {} 维（{}）", loaded.length, d, props.embPath());
            } catch (IOException | RuntimeException e) {
                log.warn("稠密索引加载失败，退回纯 BM25：{}", e.getMessage());
                loaded = new float[0][];
                d = 0;
            }
        }
        this.vectors = loaded;
        this.dim = d;
    }

    /** 供单元测试直接注入矩阵，不碰文件系统。 */
    public DenseIndex(float[][] vectors) {
        this.vectors = vectors;
        this.dim = vectors.length == 0 ? 0 : vectors[0].length;
    }

    public boolean available() {
        return vectors.length > 0;
    }

    public int size() {
        return vectors.length;
    }

    public int dim() {
        return dim;
    }

    /** 取某条文档的向量；越界或未加载返回 null。用于从全量索引里切出子集建小索引。 */
    public float[] vectorAt(int docId) {
        if (docId < 0 || docId >= vectors.length) {
            return null;
        }
        return vectors[docId];
    }

    /**
     * 余弦 top-k。query 已归一化，所以点积就是余弦。
     *
     * @param maxDocExclusive 只考虑 id &lt; 该值的文档（评测时用来防未来信息泄漏）；
     *                        传 {@code -1} 表示不限。0 表示一条都不看。
     */
    public List<Hit> search(float[] query, int topK, int maxDocExclusive) {
        if (!available() || query == null || query.length != dim || topK <= 0) {
            return List.of();
        }
        int limit = maxDocExclusive < 0 ? vectors.length : Math.min(maxDocExclusive, vectors.length);
        if (limit <= 0) {
            return List.of();
        }
        PriorityQueue<Hit> heap = new PriorityQueue<>((a, b) -> Double.compare(a.score(), b.score()));
        for (int i = 0; i < limit; i++) {
            double score = dot(vectors[i], query);
            if (heap.size() < topK) {
                heap.offer(new Hit(i, score));
            } else if (heap.peek() != null && score > heap.peek().score()) {
                heap.poll();
                heap.offer(new Hit(i, score));
            }
        }
        List<Hit> out = new ArrayList<>(heap);
        out.sort((a, b) -> Double.compare(b.score(), a.score()));
        return out;
    }

    private static double dot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += (double) a[i] * b[i];
        }
        return s;
    }
}
