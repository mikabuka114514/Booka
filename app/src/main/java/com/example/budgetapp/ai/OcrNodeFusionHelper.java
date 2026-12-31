package com.example.budgetapp.ai;

import android.graphics.Bitmap;

import com.example.budgetapp.util.autotrack.OcrOverlayFilter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 无障碍节点文本与 OCR 行框的保守纠错融合（纯逻辑与 Android 位图入口解耦，便于 JVM 单测）。
 *
 * <p>为避免弹窗背后隐藏节点、列表残留节点或小窗节点引发误触发，本类采用 {@code REPAIR_ONLY} 模式：
 * <ol>
 *   <li>先复用 {@link OcrOverlayFilter#mapScreenRectsToBitmap} 将节点屏幕矩形映射到（裁剪后）OCR 位图坐标；</li>
 *   <li>剔除落入悬浮窗/小窗遮挡区的节点，并用 BT.601 三行扫描亮度对比度门控（max-min >= 12）筛除不可见节点；</li>
 *   <li><b>禁止插入 OCR 未检出的孤立节点</b>，仅允许匹配到重叠 OCR 行的节点做原地纠错；</li>
 *   <li>校对前校验框面积/宽高比例（防止大容器包裹整行）、文本归一化编辑相似度（普通 >= 0.50，含数字/币种 >= 0.65）
 *       以及高置信度数字保护（ocr.conf >= 0.88 且双方纯数字不一致时绝不覆盖），并保留 OCR 紧密外接框。</li>
 * </ol>
 * 调用顺序必须为 {@code OCR → OcrTemplateRefiner → OcrNodeFusionHelper → OcrLayoutReconstructor}。</p>
 */
public final class OcrNodeFusionHelper {

    public static final int MIN_VISIBLE_CONTRAST = 12;
    public static final float OVERLAP_MIN_AREA_RATIO = 0.25f;
    public static final float OVERLAP_VERT_RATIO = 0.45f;
    public static final float OVERLAP_HORIZ_RATIO = 0.35f;
    public static final float MAX_NODE_TO_OCR_AREA_RATIO = 3.0f;
    public static final float MAX_NODE_TO_OCR_HEIGHT_RATIO = 2.2f;
    public static final float MAX_NODE_TO_OCR_WIDTH_RATIO = 3.5f;
    public static final float MIN_TEXT_SIMILARITY = 0.50f;
    public static final float MIN_NUMERIC_SIMILARITY = 0.65f;
    public static final float HIGH_CONF_NUMERIC_GUARD = 0.88f;
    private static final int MAX_ROW_SAMPLES = 32;

    private OcrNodeFusionHelper() {
    }

    /** 来自无障碍节点树的文本及其屏幕坐标。 */
    public static final class NodeTextBox {
        public final String text;
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public NodeTextBox(String text, int left, int top, int right, int bottom) {
            this.text = text == null ? "" : text;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /** 位图像素亮度采样器（0..255）；抽成接口以便纯 JVM 单测。 */
    public interface PixelLumaSampler {
        int lumaAt(int x, int y);
    }

    /** 融合结果与观测统计。 */
    public static final class FusionResult {
        public final List<OcrLineBox> boxes;
        public final int candidateNodes;
        /** 实际用节点文本纠错覆盖的 OCR 行数（文本与原 OCR 不同）。 */
        public final int keptNodes;
        public final int rejectedLowContrast;
        public final int rejectedOccluded;
        public final int rejectedOrphan;
        public final int rejectedOversized;
        public final int rejectedConflict;
        public final int droppedOcrOverlaps;

        public FusionResult(List<OcrLineBox> boxes,
                            int candidateNodes,
                            int keptNodes,
                            int rejectedLowContrast,
                            int rejectedOccluded,
                            int droppedOcrOverlaps) {
            this(boxes, candidateNodes, keptNodes, rejectedLowContrast, rejectedOccluded,
                    0, 0, 0, droppedOcrOverlaps);
        }

        public FusionResult(List<OcrLineBox> boxes,
                            int candidateNodes,
                            int keptNodes,
                            int rejectedLowContrast,
                            int rejectedOccluded,
                            int rejectedOrphan,
                            int rejectedOversized,
                            int rejectedConflict,
                            int droppedOcrOverlaps) {
            this.boxes = boxes;
            this.candidateNodes = candidateNodes;
            this.keptNodes = keptNodes;
            this.rejectedLowContrast = rejectedLowContrast;
            this.rejectedOccluded = rejectedOccluded;
            this.rejectedOrphan = rejectedOrphan;
            this.rejectedOversized = rejectedOversized;
            this.rejectedConflict = rejectedConflict;
            this.droppedOcrOverlaps = droppedOcrOverlaps;
        }
    }

    /** 从 Bitmap 执行节点 + OCR 融合（bitmap 应为已裁剪状态栏、与 OCR 行框同坐标系的软件位图）。 */
    public static FusionResult fuse(List<OcrLineBox> ocrBoxes,
                                    List<NodeTextBox> nodeBoxes,
                                    Bitmap ocrBitmap,
                                    List<int[]> overlayBmpRects,
                                    int screenW,
                                    int screenH,
                                    int cropTop) {
        if (nodeBoxes == null || nodeBoxes.isEmpty() || ocrBitmap == null || ocrBitmap.isRecycled()) {
            List<OcrLineBox> safe = ocrBoxes == null ? Collections.emptyList() : ocrBoxes;
            return new FusionResult(safe, 0, 0, 0, 0, 0);
        }
        final int bmpW = ocrBitmap.getWidth();
        final int bmpH = ocrBitmap.getHeight();
        PixelLumaSampler sampler = (x, y) -> {
            int px = ocrBitmap.getPixel(x, y);
            return bt601Luma((px >> 16) & 0xFF, (px >> 8) & 0xFF, px & 0xFF);
        };
        return fusePure(ocrBoxes, nodeBoxes, bmpW, bmpH, sampler, overlayBmpRects, screenW, screenH, cropTop);
    }

    /** 纯逻辑保守纠错入口（JVM 单测直接调用）。 */
    public static FusionResult fusePure(List<OcrLineBox> ocrBoxes,
                                        List<NodeTextBox> nodeBoxes,
                                        int bmpW,
                                        int bmpH,
                                        PixelLumaSampler sampler,
                                        List<int[]> overlayBmpRects,
                                        int screenW,
                                        int screenH,
                                        int cropTop) {
        List<OcrLineBox> baseOcr = ocrBoxes == null ? Collections.emptyList() : ocrBoxes;
        if (nodeBoxes == null || nodeBoxes.isEmpty() || bmpW <= 0 || bmpH <= 0 || sampler == null) {
            return new FusionResult(baseOcr, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        List<OcrLineBox> working = new ArrayList<>(baseOcr);
        boolean[] repairedFlag = new boolean[working.size()];
        int candidates = 0;
        int repairedNodes = 0;
        int rejectedLowContrast = 0;
        int rejectedOccluded = 0;
        int rejectedOrphan = 0;
        int rejectedOversized = 0;
        int rejectedConflict = 0;

        for (NodeTextBox node : nodeBoxes) {
            if (node == null) continue;
            String text = node.text == null ? "" : node.text.trim();
            if (text.isEmpty() || node.right <= node.left || node.bottom <= node.top) continue;
            candidates++;

            List<int[]> mappedList = OcrOverlayFilter.mapScreenRectsToBitmap(
                    Collections.singletonList(new int[]{node.left, node.top, node.right, node.bottom}),
                    screenW, screenH, bmpW, bmpH, cropTop);
            if (mappedList.isEmpty()) continue;
            int[] rect = mappedList.get(0);
            int l = rect[0], t = rect[1], r = rect[2], b = rect[3];
            if (r - l < 4 || b - t < 4) continue;

            if (overlayBmpRects != null && !overlayBmpRects.isEmpty()
                    && (OcrOverlayFilter.isMostlyCovered(l, t, r, b, overlayBmpRects)
                    || OcrOverlayFilter.isCenterInAnyRect(l, t, r, b, overlayBmpRects))) {
                rejectedOccluded++;
                continue;
            }
            if (!hasVisibleTextContrast(l, t, r, b, bmpW, bmpH, sampler)) {
                rejectedLowContrast++;
                continue;
            }

            // 仅匹配已检出的重叠 OCR 行，绝不插入孤立节点。
            OcrLineBox nodeBox = new OcrLineBox(text, l, t, r, b, 1.0f);
            int bestIdx = -1;
            long bestInter = 0L;
            for (int i = 0; i < working.size(); i++) {
                if (repairedFlag[i]) continue;
                OcrLineBox ocr = working.get(i);
                if (ocr == null || ocr.text == null || ocr.text.trim().isEmpty()) continue;
                if (ocr.right <= ocr.left || ocr.bottom <= ocr.top) continue;
                if (!isOverlappingLine(nodeBox, ocr)) continue;
                long inter = intersectionArea(nodeBox, ocr);
                if (inter > bestInter) {
                    bestInter = inter;
                    bestIdx = i;
                }
            }
            if (bestIdx < 0) {
                rejectedOrphan++;
                continue;
            }

            OcrLineBox target = working.get(bestIdx);
            if (isOversizedContainerNode(nodeBox, target)) {
                rejectedOversized++;
                continue;
            }
            String ocrNorm = compactText(target.text);
            String nodeNorm = compactText(text);
            if (ocrNorm.equals(nodeNorm)) {
                // 文本完全一致，标记已核验无需改写
                repairedFlag[bestIdx] = true;
                continue;
            }
            if (!shouldRepairOcrWithNode(target.text, target.confidence, text)) {
                rejectedConflict++;
                continue;
            }
            // 原地替换为节点文本，保留 OCR 紧密视觉框防止版面行聚合偏移
            working.set(bestIdx, new OcrLineBox(text, target.left, target.top, target.right, target.bottom, 1.0f));
            repairedFlag[bestIdx] = true;
            repairedNodes++;
        }

        return new FusionResult(working, candidates, repairedNodes,
                rejectedLowContrast, rejectedOccluded, rejectedOrphan,
                rejectedOversized, rejectedConflict, repairedNodes);
    }

    /** 防止大容器或整行按钮节点包裹/覆盖细粒度 OCR 行。 */
    public static boolean isOversizedContainerNode(OcrLineBox node, OcrLineBox ocr) {
        int nw = Math.max(1, node.right - node.left);
        int nh = Math.max(1, node.bottom - node.top);
        int ow = Math.max(1, ocr.right - ocr.left);
        int oh = Math.max(1, ocr.bottom - ocr.top);
        long nodeArea = (long) nw * nh;
        long ocrArea = (long) ow * oh;
        return nodeArea > ocrArea * MAX_NODE_TO_OCR_AREA_RATIO
                || nh > oh * MAX_NODE_TO_OCR_HEIGHT_RATIO
                || nw > ow * MAX_NODE_TO_OCR_WIDTH_RATIO;
    }

    /**
     * 判断节点文本是否足以安全纠错对应 OCR 行：
     * <ul>
     *   <li>拒绝长度暴增（如把「¥128.50」替换成「立即支付 ¥128.50」）；</li>
     *   <li>普通文本归一化相似度 >= 0.50，含数字/币种文本 >= 0.65；</li>
     *   <li>双方均含数字且纯数字不一致时，若 OCR 置信度 >= 0.88 则拒绝覆盖。</li>
     * </ul>
     */
    public static boolean shouldRepairOcrWithNode(String ocrText, float ocrConfidence, String nodeText) {
        String a = compactText(ocrText);
        String b = compactText(nodeText);
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) return false;
        if (b.length() > a.length() * 2 + 2) return false;
        boolean numeric = hasDigitOrCurrency(a) || hasDigitOrCurrency(b);
        float sim = normalizedSimilarity(a, b);
        float minSim = numeric ? MIN_NUMERIC_SIMILARITY : MIN_TEXT_SIMILARITY;
        if (sim < minSim) return false;
        if (numeric) {
            String da = digitsOnly(a);
            String db = digitsOnly(b);
            if (!da.isEmpty() && !db.isEmpty() && !da.equals(db)
                    && ocrConfidence >= HIGH_CONF_NUMERIC_GUARD) {
                return false;
            }
        }
        return true;
    }

    public static float normalizedSimilarity(String a, String b) {
        if (a == null || b == null) return 0f;
        int maxLen = Math.max(a.length(), b.length());
        if (maxLen == 0) return 1f;
        int dist = levenshteinDistance(a, b);
        return Math.max(0f, 1f - (dist / (float) maxLen));
    }

    private static int levenshteinDistance(String a, String b) {
        int n = a.length();
        int m = b.length();
        int[] prev = new int[m + 1];
        int[] cur = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            cur[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[m];
    }

    private static long intersectionArea(OcrLineBox a, OcrLineBox b) {
        int iw = Math.min(a.right, b.right) - Math.max(a.left, b.left);
        int ih = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
        if (iw <= 0 || ih <= 0) return 0L;
        return (long) iw * ih;
    }

    private static String compactText(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) sb.append(c);
        }
        return sb.toString();
    }

    private static boolean hasDigitOrCurrency(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c) || c == '¥' || c == '￥' || c == '$' || c == '€') {
                return true;
            }
        }
        return false;
    }

    private static String digitsOnly(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    /** BT.601 近似亮度：(299R + 587G + 114B) / 1000。 */
    public static int bt601Luma(int r, int g, int b) {
        return (299 * r + 587 * g + 114 * b) / 1000;
    }

    /** 3 行水平扫描（30%/50%/70% 高度，每行最多 32 点），要求亮度极差 >= 12。 */
    public static boolean hasVisibleTextContrast(int left, int top, int right, int bottom,
                                                 int bmpW, int bmpH,
                                                 PixelLumaSampler sampler) {
        if (sampler == null || bmpW <= 0 || bmpH <= 0) return false;
        int l = Math.max(0, Math.min(bmpW - 1, left));
        int r = Math.max(0, Math.min(bmpW - 1, right - 1));
        int t = Math.max(0, Math.min(bmpH - 1, top));
        int b = Math.max(0, Math.min(bmpH - 1, bottom - 1));
        if (r <= l || b <= t) return false;

        int width = r - l + 1;
        int height = b - t + 1;
        int samples = Math.min(MAX_ROW_SAMPLES, Math.max(2, width));
        int[] ys = new int[]{
                clamp(t + Math.round(height * 0.3f), t, b),
                clamp(t + Math.round(height * 0.5f), t, b),
                clamp(t + Math.round(height * 0.7f), t, b)
        };
        int minLuma = 255;
        int maxLuma = 0;
        for (int y : ys) {
            for (int i = 0; i < samples; i++) {
                int x = l + Math.round((width - 1) * (i / (float) (samples - 1)));
                int luma = clamp(sampler.lumaAt(x, y), 0, 255);
                if (luma < minLuma) minLuma = luma;
                if (luma > maxLuma) maxLuma = luma;
                if (maxLuma - minLuma >= MIN_VISIBLE_CONTRAST) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 判定两条行框是否重叠（对齐 HyperPortal Lzo;.H 阈值）。 */
    public static boolean isOverlappingLine(OcrLineBox a, OcrLineBox b) {
        int iw = Math.min(a.right, b.right) - Math.max(a.left, b.left);
        int ih = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
        if (iw <= 0 || ih <= 0) return false;
        int aw = Math.max(1, a.right - a.left);
        int ah = Math.max(1, a.bottom - a.top);
        int bw = Math.max(1, b.right - b.left);
        int bh = Math.max(1, b.bottom - b.top);
        long interArea = (long) iw * ih;
        long minArea = Math.min((long) aw * ah, (long) bw * bh);
        if (minArea > 0L && (interArea / (float) minArea) >= OVERLAP_MIN_AREA_RATIO) {
            return true;
        }
        float vOverlap = ih / (float) Math.min(ah, bh);
        float hOverlap = iw / (float) Math.min(aw, bw);
        return vOverlap >= OVERLAP_VERT_RATIO && hOverlap >= OVERLAP_HORIZ_RATIO;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
