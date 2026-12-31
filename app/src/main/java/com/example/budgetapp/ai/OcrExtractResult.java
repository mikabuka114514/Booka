package com.example.budgetapp.ai;

import java.util.List;
import java.util.Locale;

public class OcrExtractResult {
    public final String rawText;
    public final String normalizedText;
    public final boolean hasAmount;
    public final String confidenceHint;
    public final double amountCandidate;
    public final boolean hasTradeKeyword;
    public final boolean hasIncomeKeyword;
    /** 实际产出该结果的离线 OCR 引擎标签，由 ScreenshotOcrHelper 填写。 */
    public String engineLabel = "ML Kit · 离线";
    /** OCR 行级结果（含位图坐标），可能为 null；供遮挡过滤/调试使用。 */
    public final List<OcrLineBox> lineBoxes;
    /** 是否实际应用了悬浮窗/通知条遮挡过滤（安全阀判定为异常时为 false）。 */
    public final boolean overlayFiltered;
    /** 被遮挡过滤剔除的行数（仅用于观测日志，未应用过滤时为 0）。 */
    public final int overlayFilteredOutLines;
    /** 重叠法比中心点法多剔除的行数（仅观测，当前过滤仍以中心点法为准）。 */
    public final int overlayOverlapMore;
    /** 中心点法比重叠法多剔除的行数（仅观测）。 */
    public final int overlayOverlapLess;
    /** 节点保守纠错实际改写的 OCR 行数（仅观测）。 */
    public int fusionKeptNodes = 0;
    /** 因对比度不足（<12）被拒收的不可见节点数（仅观测）。 */
    public int fusionRejectedLowContrast = 0;
    /** 被有效节点文本保守纠错替代的 OCR 行数（仅观测）。 */
    public int fusionDroppedOcr = 0;
    /** 未匹配到重叠 OCR 行而被跳过的孤立节点数（仅观测）。 */
    public int fusionRejectedOrphan = 0;
    /** 因相似度不足或高置信数字冲突而被拒收的节点数（仅观测）。 */
    public int fusionRejectedConflict = 0;
    /** 因框面积/宽高比例过大而被拒收的容器节点数（仅观测）。 */
    public int fusionRejectedOversized = 0;

    public OcrExtractResult(
            String rawText,
            String normalizedText,
            boolean hasAmount,
            String confidenceHint,
            double amountCandidate,
            boolean hasTradeKeyword,
            boolean hasIncomeKeyword
    ) {
        this(rawText, normalizedText, hasAmount, confidenceHint, amountCandidate,
                hasTradeKeyword, hasIncomeKeyword, null, false, 0, 0, 0);
    }

    public OcrExtractResult(
            String rawText,
            String normalizedText,
            boolean hasAmount,
            String confidenceHint,
            double amountCandidate,
            boolean hasTradeKeyword,
            boolean hasIncomeKeyword,
            List<OcrLineBox> lineBoxes
    ) {
        this(rawText, normalizedText, hasAmount, confidenceHint, amountCandidate,
                hasTradeKeyword, hasIncomeKeyword, lineBoxes, false, 0, 0, 0);
    }

    public OcrExtractResult(
            String rawText,
            String normalizedText,
            boolean hasAmount,
            String confidenceHint,
            double amountCandidate,
            boolean hasTradeKeyword,
            boolean hasIncomeKeyword,
            List<OcrLineBox> lineBoxes,
            boolean overlayFiltered,
            int overlayFilteredOutLines
    ) {
        this(rawText, normalizedText, hasAmount, confidenceHint, amountCandidate,
                hasTradeKeyword, hasIncomeKeyword, lineBoxes, overlayFiltered,
                overlayFilteredOutLines, 0, 0);
    }

    public OcrExtractResult(
            String rawText,
            String normalizedText,
            boolean hasAmount,
            String confidenceHint,
            double amountCandidate,
            boolean hasTradeKeyword,
            boolean hasIncomeKeyword,
            List<OcrLineBox> lineBoxes,
            boolean overlayFiltered,
            int overlayFilteredOutLines,
            int overlayOverlapMore,
            int overlayOverlapLess
    ) {
        this.rawText = rawText;
        this.normalizedText = normalizedText;
        this.hasAmount = hasAmount;
        this.confidenceHint = confidenceHint;
        this.amountCandidate = amountCandidate;
        this.hasTradeKeyword = hasTradeKeyword;
        this.hasIncomeKeyword = hasIncomeKeyword;
        this.lineBoxes = lineBoxes;
        this.overlayFiltered = overlayFiltered;
        this.overlayFilteredOutLines = overlayFilteredOutLines;
        this.overlayOverlapMore = overlayOverlapMore;
        this.overlayOverlapLess = overlayOverlapLess;
    }

    public boolean hasText() {
        return normalizedText != null && !normalizedText.trim().isEmpty();
    }

    public boolean isSufficientForAccounting() {
        return hasText() && hasAmount && hasTradeKeyword;
    }

    public String buildPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("以下是支付截图经过本地 OCR 提取的文字，请根据这些文字提取记账信息。");
        builder.append("如果是付款、消费、账单类截图，通常识别为支出；如果是收款、到账类截图，识别为收入。");
        if (hasAmount) {
            builder.append("\nOCR 推测金额：")
                    .append(String.format(Locale.US, "%.2f", amountCandidate));
        }
        builder.append("\nOCR 文字如下：\n");
        builder.append(normalizedText);
        return builder.toString();
    }
}
