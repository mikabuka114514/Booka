package com.example.budgetapp.ai;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.content.Context;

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

public class ScreenshotOcrHelper {
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("(?:[¥￥]\\s*)?(\\d{1,6}(?:\\.\\d{1,2})?)");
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
        FeaturePackManager.requireOcrRuntime(context);
        // OCR 前裁掉系统状态栏，避免时间/网速/VPN/电量等状态栏文字混入识别结果
        Bitmap ocrBitmap = OcrScreenCropper.cropStatusBar(context, bitmap);
        TextRecognizer recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        try {
            Text text = Tasks.await(recognizer.process(InputImage.fromBitmap(ocrBitmap, 0)));
            int cropTop = Math.max(0, bitmap.getHeight() - ocrBitmap.getHeight());
            List<OcrLineBox> boxes = collectLineBoxes(text);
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
                if (centerCovered) {
                    filteredAny = true;
                    continue;
                }
                kept.add(box);
            }
            int totalNonEmpty = countNonEmptyLines(boxes);
            int keptNonEmpty = countNonEmptyLines(kept);
            // 安全阀：遮挡矩形异常（如坐标缩放错误）时剔除比例可能过高，此时放弃过滤回退整页文本
            boolean applyFilter = filteredAny
                    && OcrOverlayFilter.shouldApplyOverlayFilter(totalNonEmpty, keptNonEmpty);
            int filteredOut = applyFilter ? Math.max(0, totalNonEmpty - keptNonEmpty) : 0;
            List<OcrLineBox> finalBoxes = applyFilter ? kept : boxes;
            String rawText;
            if (!finalBoxes.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (OcrLineBox box : finalBoxes) {
                    if (box.text == null || box.text.trim().isEmpty()) continue;
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(box.text.trim());
                }
                rawText = sb.toString().trim();
            } else {
                rawText = text.getText() == null ? "" : text.getText().trim();
            }
            String normalizedText = normalizeText(rawText);
            double amountCandidate = findAmountCandidate(normalizedText);
            boolean hasAmount = amountCandidate > 0d;
            boolean hasTradeKeyword = containsAny(normalizedText, TRADE_KEYWORDS);
            boolean hasIncomeKeyword = containsAny(normalizedText, INCOME_KEYWORDS);
            String confidenceHint = buildConfidenceHint(normalizedText, hasAmount, hasTradeKeyword);
            return new OcrExtractResult(
                    rawText,
                    normalizedText,
                    hasAmount,
                    confidenceHint,
                    amountCandidate,
                    hasTradeKeyword,
                    hasIncomeKeyword,
                    boxes,
                    applyFilter,
                    filteredOut,
                    overlapMore,
                    overlapLess
            );
        } finally {
            recognizer.close();
            if (ocrBitmap != null && ocrBitmap != bitmap) {
                try {
                    ocrBitmap.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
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
                int score = scoreLine(line, amount);
                if (score > bestScore || (score == bestScore && amount > bestAmount)) {
                    bestScore = score;
                    bestAmount = amount;
                }
            }
        }
        return bestAmount;
    }

    private int scoreLine(String line, double amount) {
        int score = (int) Math.round(amount);
        String normalized = line == null ? "" : line.toLowerCase(Locale.ROOT);
        if (normalized.contains("¥") || normalized.contains("￥")) score += 60;
        if (normalized.contains("支付") || normalized.contains("实付")) score += 120;
        if (normalized.contains("收款") || normalized.contains("到账")) score += 120;
        if (normalized.contains("金额") || normalized.contains("合计") || normalized.contains("总计")) score += 100;
        if (normalized.contains("优惠")) score -= 50;
        if (normalized.contains("手续费")) score -= 30;
        return score;
    }

    private double parseAmount(String rawAmount) {
        try {
            return Double.parseDouble(rawAmount);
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
