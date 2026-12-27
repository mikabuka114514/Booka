package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;

/**
 * 自动识别结果在「确认弹窗」中使用的临时数据载体。
 *
 * <p>只在内存中从识别引擎传给确认窗，不再持久化到任何待确认队列；
 * 用户点「保存」才会写入账本，取消即丢弃。</p>
 */
public final class AutoTrackConfirmItem {
    public String packageName = "";
    public String appName = "";
    public double amount = 0d;
    public int type = 0;
    public String category = "";
    public String subCategory = "";
    public String note = "";
    public String merchant = "";
    public String summary = "";
    public String remark = "";
    public int assetId = -1;
    public String currencySymbol = "¥";
    public long transactionTime = 0L;
    public double confidence = 0d;
    public String decisionSource = "";
    public String confirmReason = "";
    /** True when amount evidence conflicts and the user must review the suggested amount. */
    public boolean requiresAmountReview = false;
    /** Human-readable warning shown when the confirmation popup opens. */
    public String amountReviewWarning = "";
    public java.util.List<String> candidates = new ArrayList<>();
    /** 用户确认后是否应同步资产余额；历史账单文件导入为 false，实时记账为 true。 */
    public boolean affectsAssets = true;
    public boolean aiUsed = false;
    public String sourceKind = "";
    public String photoPath = "";
    public long ledgerId = 0L;
    public String matchedRuleKeyword = "";
    /** 页面/账单解析出的支付方式原文（如「账户余额&红包」「零钱」），用于确认窗学习支付方式→账户记忆。 */
    public String payMethodRaw = "";
    public String sourceText = "";
    public String fingerprintExact = "";
    public String fingerprintShort = "";
    /** 短窗口冲突否决用：本笔交易的订单号与归一化交易对方。 */
    public String fingerprintOrderId = "";
    public String fingerprintTransactionId = "";
    public String fingerprintCounterparty = "";
    /** Batch entries without per-item order identity must not use shared-page dedup keys. */
    public boolean disableFingerprint = false;
    /** Stable within the source batch; distinguishes equal-amount siblings in the prompt queue. */
    public int batchIndex = -1;
    /** Precision of the source transaction time used to derive exact fingerprint keys. */
    public int fingerprintTimePrecision = com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE;
    public String visitId = "";
    public boolean excludeFromStats = false;
    public boolean excludeFromBudget = false;
    public boolean refundInflow = false;

    public AutoTrackConfirmItem() {
    }

    public static AutoTrackConfirmItem fromDecision(DecisionEngine.Decision decision, NormalizedTransaction tx,
                                                    String finalNote, int assetId, String packageName,
                                                    String appName, String sourceText,
                                                    String fingerprintExact, String fingerprintShort) {
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.packageName = packageName == null ? "" : packageName;
        item.appName = appName == null ? "" : appName;
        item.assetId = assetId;
        if (decision != null) {
            item.amount = decision.amount;
            item.type = decision.type;
            item.category = decision.category == null ? "" : decision.category;
            item.subCategory = decision.subCategory == null ? "" : decision.subCategory;
            item.merchant = decision.merchant == null ? "" : decision.merchant;
            item.remark = decision.remark == null ? "" : decision.remark;
            item.transactionTime = decision.time;
            item.confidence = decision.confidence;
            item.decisionSource = decision.decisionSource == null ? "" : decision.decisionSource;
            item.matchedRuleKeyword = decision.matchedRuleKeyword == null ? "" : decision.matchedRuleKeyword;
            if (decision.candidates != null && !decision.candidates.isEmpty()) {
                item.candidates.addAll(decision.candidates);
            }
            item.excludeFromStats = decision.excludeFromStats;
            item.excludeFromBudget = decision.excludeFromBudget;
            item.refundInflow = decision.refundInflow;
        }
        if (tx != null) {
            item.sourceKind = tx.sourceKind != null ? tx.sourceKind.name() : "";
            item.fingerprintOrderId = tx.orderId == null ? "" : tx.orderId;
            item.fingerprintTransactionId = tx.transactionId == null ? "" : tx.transactionId;
            if (item.merchant.isEmpty() && tx.merchant != null) {
                if (!tx.merchant.shortName.isEmpty()) item.merchant = tx.merchant.shortName;
                else if (!tx.merchant.displayName.isEmpty()) item.merchant = tx.merchant.displayName;
                else item.merchant = tx.merchant.raw;
            }
            if (tx.transactionTime != null && tx.transactionTime.precision != null) {
                switch (tx.transactionTime.precision) {
                    case DATE: item.fingerprintTimePrecision = TimeRules.PRECISION_DATE; break;
                    case MINUTE: item.fingerprintTimePrecision = TimeRules.PRECISION_MINUTE; break;
                    case SECOND: item.fingerprintTimePrecision = TimeRules.PRECISION_SECOND; break;
                    default: item.fingerprintTimePrecision = TimeRules.PRECISION_NONE; break;
                }
            }
            item.fingerprintCounterparty = TransactionFingerprintStore.normalizeCounterparty(
                    item.merchant, item.remark);
        }
        item.note = finalNote == null ? "" : finalNote;
        item.sourceText = sourceText == null ? "" : sourceText;
        item.fingerprintExact = fingerprintExact == null ? "" : fingerprintExact;
        item.fingerprintShort = fingerprintShort == null ? "" : fingerprintShort;
        return item;
    }

    /** @deprecated 使用 {@link #fromDecision(DecisionEngine.Decision, NormalizedTransaction, String, int, String, String, String, String, String)} */
    @Deprecated
    public static AutoTrackConfirmItem fromDecision(DecisionEngine.Decision decision, ParsedBill bill,
                                                    String finalNote, int assetId, String packageName,
                                                    String appName, String sourceText,
                                                    String fingerprintExact, String fingerprintShort) {
        return fromDecision(decision, (NormalizedTransaction) null,
                finalNote, assetId, packageName, appName, sourceText,
                fingerprintExact, fingerprintShort);
    }
}