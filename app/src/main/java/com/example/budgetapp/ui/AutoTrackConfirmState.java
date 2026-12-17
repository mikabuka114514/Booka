package com.example.budgetapp.ui;

/**
 * 保存自动记账确认弹窗在“最小化到底部边缘”与“再次呼出”之间的草稿状态。
 */
public class AutoTrackConfirmState {
    public boolean active = false;
    public String amountText = "";
    public int type = 0; // 0支出, 1收入, 3负债, 4借出
    public String category = "";
    public String subCategory = null;
    public String customCategory = "";
    public String note = "";
    public String remark = "";
    public String targetObject = "";
    public int matchedAssetId = 0;
    public int selectedAssetId = -1; // -1 表示尚未手动选择，使用 matched/default
    public String currencySymbol = "¥";
    public String photoPath = null;
    public long transactionTime = 0L;
    public boolean excludeFromBudget = false;
    public boolean isReimbursable = false;

    // ===== 自动记账准确率度量的“初始建议快照”：reset 时冻结，用户编辑不覆盖 =====
    /** 展示给用户的初始一级分类建议，为空表示无建议（不计入采纳率分母）。 */
    public String suggestedCategory = "";
    /** 展示给用户的初始二级分类建议，为空表示未建议二级。 */
    public String suggestedSubCategory = "";
    /** 该建议是否来自向量/模型辅助（而非用户规则/内置规则/渠道兜底）。 */
    public boolean suggestedModelAssisted = false;
    /** 度量来源标签（无障碍确认窗 / 离线截图等）。 */
    public String accuracySource = "";

    // ===== 自动记账弹窗「AI 精确记账」使用的页面上下文 =====
    /** 触发自动记账时从目标页面捕获的文本（节点清洗文本或 OCR 文本）。 */
    public String sourceText = "";
    /** 来源应用包名，可用于排查与提示。 */
    public String sourcePackage = "";
    /** 来源应用可读名称（如 微信 / 支付宝）。 */
    public String sourceApp = "";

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
        this.amountText = String.valueOf(amount);
        this.type = type;
        this.category = category != null ? category : "";
        this.subCategory = null;
        this.customCategory = "";
        this.note = note != null ? note : "";
        this.remark = "";
        this.targetObject = "";
        this.matchedAssetId = matchedAssetId;
        this.selectedAssetId = -1;
        this.currencySymbol = initialSymbol != null ? initialSymbol : "¥";
        this.photoPath = null;
        this.transactionTime = transactionTime;
        this.excludeFromBudget = false;
        this.isReimbursable = false;
        // 初始建议快照在 freezeSuggested 中单独设置；此处先清空，避免上一次会话残留。
        this.suggestedCategory = "";
        this.suggestedSubCategory = "";
        this.suggestedModelAssisted = false;
        this.accuracySource = "";
        this.sourceText = "";
        this.sourcePackage = "";
        this.sourceApp = "";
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
        this.photoPath = null;
        this.subCategory = null;
        this.selectedAssetId = -1;
        this.suggestedCategory = "";
        this.suggestedSubCategory = "";
        this.suggestedModelAssisted = false;
        this.accuracySource = "";
        this.sourceText = "";
        this.sourcePackage = "";
        this.sourceApp = "";
    }
}
