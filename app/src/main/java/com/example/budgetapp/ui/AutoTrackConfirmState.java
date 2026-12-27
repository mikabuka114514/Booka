package com.example.budgetapp.ui;

/**
 * 保存自动记账确认弹窗在“最小化到底部边缘”与“再次呼出”之间的草稿状态。
 */
public class AutoTrackConfirmState {
    public boolean active = false;
    public String amountText = "";
    /** Persistent source/amount review warning shown inside the confirmation form. */
    public String confirmationReviewWarning = "";
    /** True when a batch draft has no per-item source identity suitable for deduplication. */
    public boolean disableFingerprint = false;
    public int batchIndex = -1;
    public int type = 0; // 0支出, 1收入, 2转账, 3负债, 4借出
    public String category = "";
    public String subCategory = null;
    public String customCategory = "";
    public String note = "";
    public String remark = "";
    /** 独立位置栏（自动定位/手动填写），写入 Transaction.location，不再混入备注。 */
    public String location = "";
    public String targetObject = "";
    public int matchedAssetId = 0;
    public int selectedAssetId = -1; // -1 表示尚未手动选择，使用 matched/default
    /** 转账模式下的转入账户 ID；-1 表示尚未选择。转出账户复用 selectedAssetId。 */
    public int transferToAssetId = -1;
    public String currencySymbol = "¥";
    public String photoPath = null;
    public long transactionTime = 0L;
    public boolean excludeFromBudget = false;
    public boolean excludeFromStats = false;
    /** 层 2 退款/押金退回：类型为 0（不计收支）但资产方向应为入账（+），不是扣款（-）。 */
    public boolean refundInflow = false;
    public boolean isReimbursable = false;
    /** 已选场景标签（逗号分隔，见 TagManager.encodeTags）。 */
    public String tags = "";
    /** 目标账本 ID；0 表示默认账本。 */
    public long ledgerId = 0L;

    // ===== 自动记账准确率度量的“初始建议快照”：reset 时冻结，用户编辑不覆盖 =====
    /** 展示给用户的初始一级分类建议，为空表示无建议（不计入采纳率分母）。 */
    public String suggestedCategory = "";
    /** 展示给用户的初始二级分类建议，为空表示未建议二级。 */
    public String suggestedSubCategory = "";
    /** 该建议是否来自向量/模型辅助（而非用户规则/内置规则/渠道兜底）。 */
    public boolean suggestedModelAssisted = false;
    /** 度量来源标签（无障碍确认窗 / 离线截图等）。 */
    public String accuracySource = "";
    /** 持久化去重指纹：用户在确认窗保存后写入指纹库，跨通道防止通知/读屏双记。 */
    public String fingerprintExact = "";
    public String fingerprintShort = "";
    /** 短窗口冲突否决用：本笔交易的订单号与归一化交易对方。 */
    public String fingerprintOrderId = "";
    public String fingerprintTransactionId = "";
    public String fingerprintCounterparty = "";
    /** Source time precision used to rebuild the fingerprint from the user's final edited fields. */
    public int fingerprintTimePrecision = com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE;
    /** 统一管道 reserve 占位时写入短窗口表的时间戳；确认窗复核重复时据此排除自占位。 */
    public long fingerprintReservedAt = 0L;

    // ===== 自动记账弹窗「AI 精确记账」使用的页面上下文 =====
    /** 触发自动记账时从目标页面捕获的文本（节点清洗文本或 OCR 文本）。 */
    public String sourceText = "";
    /** 来源应用包名，可用于排查与提示。 */
    public String sourcePackage = "";
    /** 来源应用可读名称（如 微信 / 支付宝）。 */
    public String sourceApp = "";
    /** 本次识别到的支付方式原文，用于保存时学习「支付方式→账户」强记忆。 */
    public String payMethodRaw = "";
    /** 实时弹窗先展示本地结果、后台 AI 正在识别中时为 true；返回后清除并原地刷新 UI。 */
    public boolean aiRecognizing = false;
    /** 每次 reset 递增，避免旧会话的后台 AI 回调覆盖新弹窗。 */
    public int sessionVersion = 0;

    public interface OnAiResultListener {
        void onAiUpdated(int sessionVersion);
    }

    public static volatile OnAiResultListener aiResultListener;

    public static void notifyAiUpdated(int version) {
        OnAiResultListener listener = aiResultListener;
        if (listener != null) {
            listener.onAiUpdated(version);
        }
    }

    private static AutoTrackConfirmState instance;

    public static synchronized AutoTrackConfirmState getInstance() {
        if (instance == null) {
            instance = new AutoTrackConfirmState();
        }
        return instance;
    }

    public synchronized void reset(double amount, int type, String category, String note,
                                   int matchedAssetId, String initialSymbol, long transactionTime) {
        this.active = true;
        this.sessionVersion++;
        this.aiRecognizing = false;
        this.amountText = String.valueOf(amount);
        this.confirmationReviewWarning = "";
        this.disableFingerprint = false;
        this.batchIndex = -1;
        this.type = type;
        this.category = category != null ? category : "";
        this.subCategory = null;
        this.customCategory = "";
        this.note = note != null ? note : "";
        this.remark = "";
        this.location = "";
        this.targetObject = "";
        this.matchedAssetId = matchedAssetId;
        this.selectedAssetId = -1;
        this.transferToAssetId = -1;
        this.currencySymbol = initialSymbol != null ? initialSymbol : "¥";
        this.photoPath = null;
        this.transactionTime = transactionTime;
        this.excludeFromBudget = false;
        this.excludeFromStats = false;
        this.refundInflow = false;
        this.isReimbursable = false;
        this.tags = "";
        this.ledgerId = 0L;
        // 初始建议快照在 freezeSuggested 中单独设置；此处先清空，避免上一次会话残留。
        this.suggestedCategory = "";
        this.suggestedSubCategory = "";
        this.suggestedModelAssisted = false;
        this.accuracySource = "";
        this.sourceText = "";
        this.sourcePackage = "";
        this.sourceApp = "";
        this.payMethodRaw = "";
        this.fingerprintExact = "";
        this.fingerprintShort = "";
        this.fingerprintOrderId = "";
        this.fingerprintTransactionId = "";
        this.fingerprintCounterparty = "";
        this.fingerprintTimePrecision = com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE;
        this.fingerprintReservedAt = 0L;
    }

    /** 设置触发本次自动记账的页面上下文，供确认窗内的 AI 精确记账复用。 */
    public synchronized void setSourceContext(String text, String packageName, String appName) {
        this.sourceText = text == null ? "" : text;
        this.sourcePackage = packageName == null ? "" : packageName;
        this.sourceApp = appName == null ? "" : appName;
    }

    /**
     * 冻结展示给用户的初始建议，用于“建议 → 最终提交”的采纳度量。
     * 在分类细化/向量预测完成、确认窗弹出之前调用；之后用户编辑不会改写这些字段。
     */
    public synchronized void freezeSuggested(String cat, String sub, boolean modelAssisted, String source) {
        this.suggestedCategory = cat == null ? "" : cat;
        this.suggestedSubCategory = sub == null ? "" : sub;
        this.suggestedModelAssisted = modelAssisted;
        this.accuracySource = source == null ? "" : source;
    }

    public synchronized void clear() {
        this.active = false;
        this.aiRecognizing = false;
        this.confirmationReviewWarning = "";
        this.disableFingerprint = false;
        this.batchIndex = -1;
        this.photoPath = null;
        this.location = "";
        this.subCategory = null;
        this.selectedAssetId = -1;
        this.transferToAssetId = -1;
        this.tags = "";
        this.ledgerId = 0L;
        this.excludeFromStats = false;
        this.refundInflow = false;
        this.suggestedCategory = "";
        this.suggestedSubCategory = "";
        this.suggestedModelAssisted = false;
        this.accuracySource = "";
        this.sourceText = "";
        this.sourcePackage = "";
        this.sourceApp = "";
        this.payMethodRaw = "";
        this.fingerprintExact = "";
        this.fingerprintShort = "";
        this.fingerprintOrderId = "";
        this.fingerprintTransactionId = "";
        this.fingerprintCounterparty = "";
        this.fingerprintTimePrecision = com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE;
        this.fingerprintReservedAt = 0L;
    }
}
