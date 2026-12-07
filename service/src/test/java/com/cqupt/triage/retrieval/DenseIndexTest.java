package com.cqupt.triage.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DenseIndexTest {

    private DenseIndex index() {
        return new DenseIndex(new float[][]{
                {1f, 0f, 0f},
                {0f, 1f, 0f},
                {(float) (1 / Math.sqrt(2)), (float) (1 / Math.sqrt(2)), 0f}
        });
    }

    @Test
    void ranksByCosine() {
        DenseIndex idx = index();
        List<Hit> hits = idx.search(new float[]{1f, 0f, 0f}, 2, -1);
        assertEquals(2, hits.size());
        assertEquals(0, hits.get(0).docId());
        // 对角线那条与 query 夹角 45°，应该排第二
        assertEquals(2, hits.get(1).docId());
        assertEquals(1.0, hits.get(0).score(), 1e-6);
    }

    @Test
    void honoursTimeWindow() {
        DenseIndex idx = index();
        List<Hit> hits = idx.search(new float[]{1f, 0f, 0f}, 3, 1);
        assertEquals(1, hits.size());
        assertEquals(0, hits.get(0).docId());
    }

    @Test
    void wrongDimensionReturnsNothingInsteadOfGarbage() {
        DenseIndex idx = index();
        assertTrue(idx.search(new float[]{1f, 0f}, 3, -1).isEmpty());
    }

    @Test
    void zeroWindowMeansNothingNotUnlimited() {
        // 这条是踩过的坑：评测里最早的几条 query 窗口正好是 0，
        // 如果 0 被当成「不限」，整个语料都会被读进来，指标会凭空变好/变坏且无人察觉
        DenseIndex idx = index();
        assertTrue(idx.search(new float[]{1f, 0f, 0f}, 3, 0).isEmpty());
        assertFalse(idx.search(new float[]{1f, 0f, 0f}, 3, -1).isEmpty());
    }

    @Test
    void exposesVectorsSoSubsetIndexCanBeBuilt() {
        DenseIndex idx = index();
        assertEquals(1f, idx.vectorAt(0)[0], 1e-6);
        assertEquals(index().dim(), idx.vectorAt(2).length);
        org.junit.jupiter.api.Assertions.assertNull(idx.vectorAt(5));
        org.junit.jupiter.api.Assertions.assertNull(idx.vectorAt(-1));
    }

    @Test
    void emptyIndexIsUnavailable() {
        DenseIndex idx = new DenseIndex(new float[0][]);
        assertFalse(idx.available());
        assertTrue(idx.search(new float[]{1f}, 3, -1).isEmpty());
    }
}
