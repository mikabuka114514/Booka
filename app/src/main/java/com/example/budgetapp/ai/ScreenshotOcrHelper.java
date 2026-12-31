package com.example.budgetapp.ai;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Log;

import com.example.budgetapp.hyperai.HyperAiConfig;
import com.example.budgetapp.hyperai.HyperAiOcrEngine;
import com.example.budgetapp.pack.FeaturePackManager;
import com.example.budgetapp.util.autotrack.OcrOverlayFilter;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 截图 OCR 统一入口：优先 PP-OCRv6 small 本地 ONNX 引擎，低置信度/缺包/异常时回退 ML Kit。
 */
public class ScreenshotOcrHelper {
    private static final String TAG = "ScreenshotOcrHelper";
    public static final String ENGINE_HYPERAI = "澎湃 AI · 系统";
    public static final String ENGINE_PPOCR = "PP-OCRv6 Small · 离线";
    public static final String ENGINE_MLKIT = "ML Kit · 离线";
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("(?<![\\d.])(?:[¥￥]\\s*)?((?:\\d{1,3}(?:,\\d{3})+|\\d{1,6})(?:\\.\\d{1,2})?)(?![\\d.]|,\\d)");
    private static final String[] TRADE_KEYWORDS = {
            "支付", "付款", "收款", "到账", "交易", "账单", "订单", "金额", "合计", "总计", "实付", "微信支付", "支付宝", "转账"
    };
    private static final String[] INCOME_KEYWORDS = {
            "收款", "到账", "入账", "收入", "退款成功"
    };

    public OcrExtractResult extract(Context context, Bitmap bitmap) throws Exception {
        return extract(context, bitmap, null, 0, 0);
    }

    /**
     * 带遮挡区过滤的 OCR 取字。
     *
     * @param overlayScreenRects 位于目标应用窗口之上的其他窗口（悬浮窗/通知条）屏幕坐标矩形，
     *                           每个元素为 {left, top, right, bottom}；中心点落入这些区域的 OCR 行会被剔除
     * @param screenW            屏幕宽度（px），用于把屏幕坐标换算到位图坐标
     * @param screenH            屏幕高度（px）
     */
    public OcrExtractResult extract(Context context, Bitmap bitmap,
                                    List<int[]> overlayScreenRects,
                                    int screenW, int screenH) throws Exception {
        return extract(context, bitmap, overlayScreenRects, screenW, screenH, null);
    }

    /**
     * 带遮挡区过滤与可选无障碍节点融合的 OCR 取字。
     *
     * @param overlayScreenRects 位于目标应用窗口之上的其他窗口（悬浮窗/通知条）屏幕坐标矩形
     * @param screenW            真实屏幕宽度（px），用于把屏幕坐标换算到位图坐标
     * @param screenH            真实屏幕高度（px）
     * @param nodeTextBoxes      可选的当前页面无障碍节点文本与屏幕坐标；非空时在 OCR + Refiner 后融合
     */
    public OcrExtractResult extract(Context context, Bitmap bitmap,
                                    List<int[]> overlayScreenRects,
                                    int screenW, int screenH,
                                    List<OcrNodeFusionHelper.NodeTextBox> nodeTextBoxes) throws Exception {
        if (bitmap == null) throw new IllegalArgumentException("bitmap == null");
        long startedMs = System.currentTimeMillis();
        String hyperError = "";
        // 自动记账截屏可能来自 HardwareBuffer；OCR 管线统一转成软件 ARGB_8888 位图再处理。
        Bitmap sourceBitmap = bitmap;
        if (bitmap.getConfig() == Bitmap.Config.HARDWARE) {
            Bitmap software = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (software != null) sourceBitmap = software;
        }
        Bitmap ocrBitmap = null;
        TextRecognizer recognizer = null;
        try {
            // OCR 前裁掉系统状态栏，并保留实际 cropTop 供遮挡过滤与节点融合同口径换算
            OcrScreenCropper.CropResult cropResult = OcrScreenCropper.cropStatusBarWithOffset(context, sourceBitmap);
            ocrBitmap = cropResult.bitmap;
            int cropTop = cropResult.cropTop;

            List<OcrLineBox> boxes = null;
            String engineLabel = ENGINE_MLKIT;
            boolean onnxSuccess = false;
            boolean hyperSuccess = false;

            // 第一优先级：LSPosed 桥接的 com.xiaomi.aicr 系统 OCR（AiCrCoreService / IVisionService V2）
            if (HyperAiConfig.isEnabled(context) && HyperAiOcrEngine.isAvailable()) {
                try {
                    List<OcrLineBox> hyperBoxes = HyperAiOcrEngine.recognize(context, ocrBitmap);
                    if (hyperBoxes != null && !hyperBoxes.isEmpty() && countTextChars(hyperBoxes) >= 4) {
                        boxes = hyperBoxes;
                        hyperSuccess = true;
                        engineLabel = ENGINE_HYPERAI;
                    } else {
                        hyperError = HyperAiOcrEngine.getLastError();
                    }
                } catch (Throwable t) {
                    hyperError = t.getClass().getSimpleName();
                    Log.w(TAG, "HyperAI OCR failed, fallback to local engines: " + t.getClass().getSimpleName());
                }
            }

            if (!hyperSuccess) {
                if (FeaturePackManager.isInstalled(context, FeaturePackManager.Pack.OCR)) {
                    try {
                        List<OcrLineBox> onnxBoxes = OnnxOcrEngine.getInstance(context).recognize(ocrBitmap);
                        if (onnxBoxes != null && !onnxBoxes.isEmpty()) {
                            boxes = onnxBoxes;
                            onnxSuccess = true;
                            engineLabel = ENGINE_PPOCR;
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "PP-OCRv6 small failed, fallback to ML Kit: " + t.getClass().getSimpleName());
                    }
                }

                // 低置信度、结果过短、或没有 v2 组件包时，走 ML Kit 兜底（旧 ocr-pack-v1 也仍可使用）。
                if (!onnxSuccess || shouldFallbackToMlkit(boxes)) {
                    Bitmap mlkitCopy = null;
                    boolean mlkitManagedByListener = false;
                    try {
                        FeaturePackManager.requireLegacyMlkitRuntime(context);
                        recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                        mlkitCopy = ocrBitmap.copy(Bitmap.Config.ARGB_8888, false);
                        final Bitmap bitmapForMlkit = mlkitCopy != null ? mlkitCopy : ocrBitmap;
                        final com.google.android.gms.tasks.Task<Text> task =
                                recognizer.process(InputImage.fromBitmap(bitmapForMlkit, 0));
                        if (mlkitCopy != null) {
                            final Bitmap toRecycle = mlkitCopy;
                            mlkitManagedByListener = true;
                            task.addOnCompleteListener(ignored -> {
                                try {
                                    if (!toRecycle.isRecycled()) toRecycle.recycle();
                                } catch (Throwable ignored2) {
                                }
                            });
                        }
                        Text text = Tasks.await(
                                task,
                                10,
                                java.util.concurrent.TimeUnit.SECONDS);
                        List<OcrLineBox> legacyBoxes = collectLineBoxes(text);
                        if (!onnxSuccess) {
                            boxes = legacyBoxes;
                            engineLabel = ENGINE_MLKIT;
                        } else if (shouldReplaceOnnxWithLegacy(boxes, legacyBoxes)) {
                            boxes = legacyBoxes;
                            engineLabel = ENGINE_MLKIT;
                        } else {
                            engineLabel = ENGINE_PPOCR;
                        }
                    } catch (Throwable legacyError) {
                        if (onnxSuccess) {
                            Log.w(TAG, "ML Kit fallback failed, keep PP-OCRv6 result: "
                                    + legacyError.getClass().getSimpleName());
                            engineLabel = ENGINE_PPOCR;
                        } else {
                            throw legacyError;
                        }
                    } finally {
                        if (mlkitCopy != null && !mlkitManagedByListener) {
                            try {
                                if (!mlkitCopy.isRecycled()) mlkitCopy.recycle();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }
            if (boxes == null) boxes = new ArrayList<>();

            List<int[]> bmpRects = OcrOverlayFilter.mapScreenRectsToBitmap(
                    overlayScreenRects, screenW, screenH,
                    ocrBitmap.getWidth(), ocrBitmap.getHeight(), cropTop);
            List<OcrLineBox> kept = new ArrayList<>();
            boolean filteredAny = false;
            int overlapMore = 0;
            int overlapLess = 0;
            for (OcrLineBox box : boxes) {
                boolean centerCovered = OcrOverlayFilter.isCenterInAnyRect(
                        box.left, box.top, box.right, box.bottom, bmpRects);
                boolean overlapCovered = OcrOverlayFilter.isMostlyCovered(
                        box.left, box.top, box.right, box.bottom, bmpRects);
                if (overlapCovered && !centerCovered) overlapMore++;
                else if (centerCovered && !overlapCovered) overlapLess++;
                if (overlapCovered) {
                    filteredAny = true;
                    continue;
                }
                kept.add(box);
            }
            int totalNonEmpty = countNonEmptyLines(boxes);
            int keptNonEmpty = countNonEmptyLines(kept);
            OcrOverlayFilter.FilterDecision decision = filteredAny
                    ? OcrOverlayFilter.evaluateOverlayFilter(totalNonEmpty, keptNonEmpty)
                    : OcrOverlayFilter.FilterDecision.NO_OVERLAY;
            if (decision == OcrOverlayFilter.FilterDecision.ABORT_EXCESSIVE_OCCLUSION) {
                OcrExtractResult aborted = new OcrExtractResult(
                        "", "", false, "遮挡过多已中止", 0d, false, false,
                        java.util.Collections.emptyList(), true, totalNonEmpty, overlapMore, overlapLess);
                aborted.engineLabel = engineLabel;
                return aborted;
            }
            boolean applyFilter = decision == OcrOverlayFilter.FilterDecision.APPLY;
            int filteredOut = applyFilter ? Math.max(0, totalNonEmpty - keptNonEmpty) : 0;
            List<OcrLineBox> finalBoxes = applyFilter ? kept : boxes;

            // 顺序约束：在 OCR（含 OcrTemplateRefiner 二次放大）与遮挡过滤之后、版面重建之前融合节点文本
            OcrNodeFusionHelper.FusionResult fusion = OcrNodeFusionHelper.fuse(
                    finalBoxes, nodeTextBoxes, ocrBitmap,
                    applyFilter ? bmpRects : java.util.Collections.emptyList(),
                    screenW, screenH, cropTop);
            finalBoxes = fusion.boxes;

            String rawText = "";
            if (!finalBoxes.isEmpty()) {
                // 按行框坐标重建「左标签 + 右值」的视觉行顺序，修正整列分块/上下行乱序输出
                rawText = OcrLayoutReconstructor.reconstructText(finalBoxes);
            }
            rawText = OcrFieldPostProcessor.normalizeText(rawText);
            String normalizedText = normalizeText(rawText);
            double amountCandidate = findAmountCandidate(normalizedText);
            boolean hasAmount = amountCandidate > 0d;
            boolean hasTradeKeyword = containsAny(normalizedText, TRADE_KEYWORDS);
            boolean hasIncomeKeyword = containsAny(normalizedText, INCOME_KEYWORDS);
            String confidenceHint = buildConfidenceHint(normalizedText, hasAmount, hasTradeKeyword);
            if (fusion.keptNodes > 0) {
                confidenceHint += "（已保守校对 " + fusion.keptNodes + " 条重叠 OCR 文本）";
            }
            OcrExtractResult result = new OcrExtractResult(
                    rawText,
                    normalizedText,
                    hasAmount,
                    confidenceHint,
                    amountCandidate,
                    hasTradeKeyword,
                    hasIncomeKeyword,
                    finalBoxes,
                    applyFilter,
                    filteredOut,
                    overlapMore,
                    overlapLess
            );
            result.engineLabel = engineLabel;
            result.fusionKeptNodes = fusion.keptNodes;
            result.fusionRejectedLowContrast = fusion.rejectedLowContrast;
            result.fusionRejectedOrphan = fusion.rejectedOrphan;
            result.fusionRejectedConflict = fusion.rejectedConflict;
            result.fusionRejectedOversized = fusion.rejectedOversized;
            result.fusionDroppedOcr = fusion.droppedOcrOverlaps;
            HyperAiConfig.recordOcrResult(context, engineLabel,
                    countNonEmptyLines(finalBoxes), System.currentTimeMillis() - startedMs,
                    hyperSuccess ? "" : hyperError,
                    hyperSuccess ? HyperAiOcrEngine.getLastTransport() : "",
                    fusion.keptNodes);
            return result;
        } finally {
            if (recognizer != null) {
                try {
                    recognizer.close();
                } catch (Throwable ignored) {
                }
            }
            if (ocrBitmap != null && ocrBitmap != sourceBitmap && ocrBitmap != bitmap) {
                try {
                    ocrBitmap.recycle();
                } catch (Throwable ignored) {
                }
            }
            if (sourceBitmap != bitmap) {
                try {
                    sourceBitmap.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private boolean shouldFallbackToMlkit(List<OcrLineBox> boxes) {
        if (boxes == null || boxes.isEmpty()) return true;
        if (countTextChars(boxes) < 4) return true;
        return averageConfidence(boxes) < 0.72d;
    }

    private boolean shouldReplaceOnnxWithLegacy(List<OcrLineBox> onnx, List<OcrLineBox> legacy) {
        if (legacy == null || legacy.isEmpty()) return false;
        int onnxChars = countTextChars(onnx);
        int legacyChars = countTextChars(legacy);
        if (legacyChars > onnxChars) return true;
        double conf = averageConfidence(onnx);
        return conf < 0.78d && legacyChars * 10 >= onnxChars * 6;
    }

    private int countTextChars(List<OcrLineBox> boxes) {
        int count = 0;
        if (boxes == null) return 0;
        for (OcrLineBox box : boxes) {
            if (box == null || box.text == null) continue;
            for (int i = 0; i < box.text.length(); i++) {
                if (!Character.isWhitespace(box.text.charAt(i))) count++;
            }
        }
        return count;
    }

    private double averageConfidence(List<OcrLineBox> boxes) {
        if (boxes == null || boxes.isEmpty()) return 0d;
        double sum = 0d;
        int n = 0;
        for (OcrLineBox box : boxes) {
            if (box == null || box.text == null || box.text.trim().isEmpty()) continue;
            sum += box.confidence;
            n++;
        }
        return n == 0 ? 0d : sum / n;
    }

    /** 把 ML Kit 识别结果摊平成带位图坐标的行列表（坐标相对传入的 OCR 位图）。 */
    private List<OcrLineBox> collectLineBoxes(Text text) {
        List<OcrLineBox> boxes = new ArrayList<>();
        if (text == null) return boxes;
        try {
            for (Text.TextBlock block : text.getTextBlocks()) {
                if (block == null) continue;
                for (Text.Line line : block.getLines()) {
                    if (line == null) continue;
                    String t = line.getText();
                    if (t == null || t.trim().isEmpty()) continue;
                    Rect r = line.getBoundingBox();
                    if (r != null) {
                        boxes.add(new OcrLineBox(t, r.left, r.top, r.right, r.bottom));
                    } else {
                        boxes.add(new OcrLineBox(t, 0, 0, 0, 0));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return boxes;
    }

    /** 统计非空文本行数量（用于遮挡过滤安全阀与观测日志）。 */
    private int countNonEmptyLines(List<OcrLineBox> boxes) {
        int n = 0;
        if (boxes == null) return 0;
        for (OcrLineBox box : boxes) {
            if (box != null && box.text != null && !box.text.trim().isEmpty()) n++;
        }
        return n;
    }

    private String normalizeText(String rawText) {
        if (rawText == null) return "";
        return rawText.replace('\r', '\n')
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{2,}", "\n")
                .trim();
    }

    private double findAmountCandidate(String text) {
        if (text == null || text.isEmpty()) return 0d;
        String[] lines = text.split("\\n");
        double bestAmount = 0d;
        int bestScore = Integer.MIN_VALUE;

        for (String line : lines) {
            Matcher matcher = AMOUNT_PATTERN.matcher(line);
            while (matcher.find()) {
                double amount = parseAmount(matcher.group(1));
                if (amount <= 0d) continue;
                String matched = matcher.group();
                boolean hasCurrency = matched.contains("¥") || matched.contains("￥");
                boolean isBareYear = !hasCurrency && amount >= 1900d && amount <= 2099d && amount == Math.rint(amount);
                int score = scoreLine(line, amount, hasCurrency, isBareYear);
                if (score > bestScore || (score == bestScore && amount > bestAmount)) {
                    bestScore = score;
                    bestAmount = amount;
                }
            }
        }
        return bestAmount;
    }

    private int scoreLine(String line, double amount, boolean hasCurrency, boolean isBareYear) {
        int score = hasCurrency ? 60 : 0;
        if (isBareYear) score -= 200;
        String normalized = line == null ? "" : line.toLowerCase(Locale.ROOT);
        if (normalized.contains("¥") || normalized.contains("￥")) score += 60;
        if (normalized.contains("支付") || normalized.contains("实付")) score += 120;
        if (normalized.contains("收款") || normalized.contains("到账")) score += 120;
        if (normalized.contains("金额") || normalized.contains("合计") || normalized.contains("总计")) score += 100;
        if (normalized.contains("优惠")) score -= 50;
        if (normalized.contains("手续费")) score -= 30;
        if (amount != Math.rint(amount)) score += 15;
        return score;
    }

    private double parseAmount(String rawAmount) {
        try {
            return Double.parseDouble(rawAmount.replace(",", ""));
        } catch (Exception ignored) {
            return 0d;
        }
    }

    private boolean containsAny(String text, String[] keywords) {
        if (text == null || text.isEmpty()) return false;
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String buildConfidenceHint(String text, boolean hasAmount, boolean hasTradeKeyword) {
        if (text == null || text.trim().isEmpty()) {
            return "OCR 未提取到有效文字";
        }
        if (hasAmount && hasTradeKeyword) {
            return "OCR 已识别到金额和交易关键词";
        }
        if (hasAmount) {
            return "OCR 已识别到金额，但交易语义不够明确";
        }
        return "OCR 提取到了文字，但未找到可靠金额";
    }
}