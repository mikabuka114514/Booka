package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link OcrOverlayFilter} 纯逻辑单元测试：坐标换算与中心点遮挡判定。
 */
public class OcrOverlayFilterTest {

    @Test
    public void isCenterInAnyRect_insideAndOutsideBoundaries() {
        List<int[]> rects = Collections.singletonList(new int[]{100, 100, 200, 200});
        // 中心 (150,150) 在矩形内
        assertTrue(OcrOverlayFilter.isCenterInAnyRect(140, 140, 160, 160, rects));
        // 中心 (50,50) 在矩形外
        assertFalse(OcrOverlayFilter.isCenterInAnyRect(40, 40, 60, 60, rects));
        // 边界上的中心点按包含处理
        assertTrue(OcrOverlayFilter.isCenterInAnyRect(190, 190, 210, 210, rects));
        // 空列表 / null 列表不遮挡
        assertFalse(OcrOverlayFilter.isCenterInAnyRect(0, 0, 10, 10, Collections.emptyList()));
        assertFalse(OcrOverlayFilter.isCenterInAnyRect(0, 0, 10, 10, null));
    }

    @Test
    public void mapScreenRectsToBitmap_scalesAndOffsetsCropTop() {
        // 屏幕 1080x2400，位图 540x1200（0.5 倍缩放），顶部裁剪 60px
        List<int[]> screen = Collections.singletonList(new int[]{200, 400, 600, 800});
        List<int[]> mapped = OcrOverlayFilter.mapScreenRectsToBitmap(
                screen, 1080, 2400, 540, 1140, 60);
        assertEquals(1, mapped.size());
        int[] r = mapped.get(0);
        // x: 200*0.5=100, 600*0.5=300；y: 400*0.5-60=140, 800*0.5-60=340
        assertEquals(100, r[0]);
        assertEquals(140, r[1]);
        assertEquals(300, r[2]);
        assertEquals(340, r[3]);
    }

    @Test
    public void mapScreenRectsToBitmap_clipsOutOfBitmapAndHandlesInvalidInput() {
        // 完全被裁剪掉的矩形（位于状态栏区域）应被丢弃
        List<int[]> screen = Arrays.asList(
                new int[]{0, 0, 1080, 50},
                new int[]{0, 2300, 1080, 2400});
        List<int[]> mapped = OcrOverlayFilter.mapScreenRectsToBitmap(
                screen, 1080, 2400, 1080, 2320, 80);
        // 第一个矩形 y: 0-80=-80, 50-80=-30 → 裁剪后 top=0, bottom=-30 → 丢弃
        // 第二个矩形 y: 2300-80=2220, 2400-80=2320 → 保留
        assertEquals(1, mapped.size());
        assertEquals(2220, mapped.get(0)[1]);
        assertEquals(2320, mapped.get(0)[3]);

        assertTrue(OcrOverlayFilter.mapScreenRectsToBitmap(null, 1080, 2400, 1080, 2320, 0).isEmpty());
        assertTrue(OcrOverlayFilter.mapScreenRectsToBitmap(screen, 1080, 2400, 0, 0, 0).isEmpty());
    }

    @Test
    public void shouldApplyOverlayFilter_requiresAtLeast30PercentKeptAndNonEmpty() {
        // 保留 3/10 = 30% → 允许应用
        assertTrue(OcrOverlayFilter.shouldApplyOverlayFilter(10, 3));
        // 保留 2/10 = 20% → 判定异常，放弃过滤
        assertFalse(OcrOverlayFilter.shouldApplyOverlayFilter(10, 2));
        // 全部被剔除 → 放弃过滤
        assertFalse(OcrOverlayFilter.shouldApplyOverlayFilter(10, 0));
        // 没有原始行 → 不应用
        assertFalse(OcrOverlayFilter.shouldApplyOverlayFilter(0, 0));
        // 全部保留 → 允许
        assertTrue(OcrOverlayFilter.shouldApplyOverlayFilter(5, 5));
        // fail-closed 评估
        assertEquals(OcrOverlayFilter.FilterDecision.APPLY, OcrOverlayFilter.evaluateOverlayFilter(10, 3));
        assertEquals(OcrOverlayFilter.FilterDecision.ABORT_EXCESSIVE_OCCLUSION,
                OcrOverlayFilter.evaluateOverlayFilter(10, 2));
        assertEquals(OcrOverlayFilter.FilterDecision.ABORT_EXCESSIVE_OCCLUSION,
                OcrOverlayFilter.evaluateOverlayFilter(10, 0));
        assertEquals(OcrOverlayFilter.FilterDecision.NO_OVERLAY, OcrOverlayFilter.evaluateOverlayFilter(0, 0));
    }

    @Test
    public void maxIntersectionRatio_computesOverlapAndMostlyCoveredThreshold() {
        List<int[]> rects = Collections.singletonList(new int[]{100, 100, 200, 200});
        // 行框 100,100-200,200 完全重叠 → 1.0
        assertEquals(1.0f, OcrOverlayFilter.maxIntersectionRatio(100, 100, 200, 200, rects), 0.001f);
        // 行框 100,100-300,200：交集 100x100 / 200x100 = 0.5 → 恰好 50% 覆盖
        assertEquals(0.5f, OcrOverlayFilter.maxIntersectionRatio(100, 100, 300, 200, rects), 0.001f);
        assertTrue(OcrOverlayFilter.isMostlyCovered(100, 100, 300, 200, rects));
        // 行框 100,100-400,200：交集 100/300 ≈ 0.333 → 未达 50%
        assertEquals(1f / 3f, OcrOverlayFilter.maxIntersectionRatio(100, 100, 400, 200, rects), 0.01f);
        assertFalse(OcrOverlayFilter.isMostlyCovered(100, 100, 400, 200, rects));
        // 不相交 → 0
        assertEquals(0f, OcrOverlayFilter.maxIntersectionRatio(0, 0, 50, 50, rects), 0.001f);
        assertEquals(0f, OcrOverlayFilter.maxIntersectionRatio(0, 0, 10, 10, null), 0.001f);
    }
}
