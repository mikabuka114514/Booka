package com.example.budgetapp.util.autotrack;

import java.util.List;

/**
 * OCR 行级遮挡过滤的纯逻辑（不依赖 Android 框架对象，便于 JVM 单测）。
 *
 * <p>用途：把悬浮窗/通知条等位于目标应用窗口之上的系统窗口区域，从截屏 OCR 的
 * 行结果中剔除，防止悬浮条文字混入金额/商户解析。坐标约定：</p>
 * <ul>
 *   <li>exclusion 矩形为屏幕坐标（{left, top, right, bottom}），与
 *       {@code AccessibilityWindowInfo.getBoundsInScreen} 一致；</li>
 *   <li>OCR 行框为截屏位图坐标（可能经过缩放与状态栏裁剪）。</li>
 * </ul>
 */
public final class OcrOverlayFilter {

    private OcrOverlayFilter() {
    }

    /**
     * 把屏幕坐标的遮挡矩形换算到 OCR 位图坐标。
     *
     * @param screenRects 屏幕坐标矩形列表，每个元素为 {left, top, right, bottom}
     * @param screenW     屏幕宽度（px），<=0 时不做横向缩放
     * @param screenH     屏幕高度（px），<=0 时不做纵向缩放
     * @param bmpW        OCR 位图宽度
     * @param bmpH        OCR 位图高度
     * @param cropTop     位图顶部被裁掉的高度（状态栏裁剪）
     * @return 换算后的位图坐标矩形（只保留与位图相交的部分）
     */
    public static java.util.List<int[]> mapScreenRectsToBitmap(List<int[]> screenRects,
                                                                int screenW, int screenH,
                                                                int bmpW, int bmpH, int cropTop) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        if (screenRects == null || screenRects.isEmpty() || bmpW <= 0 || bmpH <= 0) return out;
        float sx = screenW > 0 ? (bmpW / (float) screenW) : 1f;
        float sy = screenH > 0 ? ((bmpH + cropTop) / (float) screenH) : 1f;
        for (int[] r : screenRects) {
            if (r == null || r.length < 4) continue;
            int left = Math.round(r[0] * sx);
            int top = Math.round(r[1] * sy) - cropTop;
            int right = Math.round(r[2] * sx);
            int bottom = Math.round(r[3] * sy) - cropTop;
            left = Math.max(0, left);
            top = Math.max(0, top);
            right = Math.min(bmpW, right);
            bottom = Math.min(bmpH, bottom);
            if (right > left && bottom > top) {
                out.add(new int[]{left, top, right, bottom});
            }
        }
        return out;
    }

    /**
     * 判断一个矩形（如 OCR 行框）的中心点是否落在任一遮挡矩形内。
     */
    public static boolean isCenterInAnyRect(int left, int top, int right, int bottom,
                                            List<int[]> rects) {
        if (rects == null || rects.isEmpty()) return false;
        int cx = (left + right) / 2;
        int cy = (top + bottom) / 2;
        for (int[] r : rects) {
            if (r == null || r.length < 4) continue;
            if (cx >= r[0] && cx <= r[2] && cy >= r[1] && cy <= r[3]) return true;
        }
        return false;
    }

    /**
     * 行框与任一遮挡矩形的最大重叠比例（交集面积 / 行框面积），0~1。
     * 用于对比「中心点法」与「行框重叠 50% 法」的差异。
     */
    public static float maxIntersectionRatio(int left, int top, int right, int bottom,
                                             List<int[]> rects) {
        long area = (long) Math.max(0, right - left) * Math.max(0, bottom - top);
        if (area <= 0L || rects == null || rects.isEmpty()) return 0f;
        float best = 0f;
        for (int[] r : rects) {
            if (r == null || r.length < 4) continue;
            int iw = Math.max(0, Math.min(right, r[2]) - Math.max(left, r[0]));
            int ih = Math.max(0, Math.min(bottom, r[3]) - Math.max(top, r[1]));
            if (iw <= 0 || ih <= 0) continue;
            float ratio = (iw * (float) ih) / (float) area;
            if (ratio > best) best = ratio;
        }
        return best;
    }

    /** 行框是否至少 50% 面积被遮挡矩形覆盖（候选替代判定，先观测差异再决定是否启用）。 */
    public static boolean isMostlyCovered(int left, int top, int right, int bottom,
                                          List<int[]> rects) {
        return maxIntersectionRatio(left, top, right, bottom, rects) >= 0.5f;
    }

    /** 遮挡过滤决策：NO_OVERLAY 无需过滤、APPLY 应用过滤、ABORT_EXCESSIVE_OCCLUSION 遮挡过多中止 OCR。 */
    public enum FilterDecision {
        NO_OVERLAY,
        APPLY,
        ABORT_EXCESSIVE_OCCLUSION
    }

    /**
     * fail-closed 遮挡过滤评估：非空行保留比例不足 30%（或被清空）时返回中止 OCR，
     * 防止大面积遮挡或坐标异常时回退未过滤全文误识别。
     */
    public static FilterDecision evaluateOverlayFilter(int totalNonEmptyLines, int keptNonEmptyLines) {
        if (totalNonEmptyLines <= 0) return FilterDecision.NO_OVERLAY;
        if (keptNonEmptyLines <= 0 || keptNonEmptyLines * 10 < totalNonEmptyLines * 3) {
            return FilterDecision.ABORT_EXCESSIVE_OCCLUSION;
        }
        return FilterDecision.APPLY;
    }

    /**
     * 兼容旧接口：剔除后至少保留 30% 的非空行且不能清空整页时返回 true。
     * 新调用方应优先使用 {@link #evaluateOverlayFilter(int, int)} 对遮挡过多做中止处理。
     */
    public static boolean shouldApplyOverlayFilter(int totalNonEmptyLines, int keptNonEmptyLines) {
        return evaluateOverlayFilter(totalNonEmptyLines, keptNonEmptyLines) == FilterDecision.APPLY;
    }
}
