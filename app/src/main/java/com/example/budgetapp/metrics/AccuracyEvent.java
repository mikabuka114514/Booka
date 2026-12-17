package com.example.budgetapp.metrics;

/**
 * 一条自动记账“建议 → 最终提交”的度量事件（纯数据，无 Android 依赖，便于 JVM 单测）。
 *
 * <p>只记录分类采纳相关字段，不记录备注、金额、商户等隐私信息。所有比较以字符串严谨相等为准；
 * 建议值为空时视为“无建议”，不计入采纳率分母。</p>
 */
public final class AccuracyEvent {
    public final String source;
    public final String suggestedCategory;
    public final String suggestedSubCategory;
    public final String finalCategory;
    public final String finalSubCategory;
    /** 是否处于向量/AI 建议路径；规则兜底与用户规则为 false，向量/模型为 true。 */
    public final boolean modelAssisted;

    public final boolean hadSuggestion;
    public final boolean endToEndAccepted;
    public final boolean parentAccepted;
    public final boolean subAccepted;
    public final boolean subApplicable;

    private AccuracyEvent(Builder b) {
        this.source = b.source == null ? "" : b.source;
        this.suggestedCategory = b.suggestedCategory == null ? "" : b.suggestedCategory;
        this.suggestedSubCategory = b.suggestedSubCategory == null ? "" : b.suggestedSubCategory;
        this.finalCategory = b.finalCategory == null ? "" : b.finalCategory;
        this.finalSubCategory = b.finalSubCategory == null ? "" : b.finalSubCategory;
        this.modelAssisted = b.modelAssisted;
        this.hadSuggestion = !this.suggestedCategory.isEmpty();
        this.parentAccepted = this.hadSuggestion && eq(this.suggestedCategory, this.finalCategory);
        // 二级只在“建议给了二级”且一级已采纳时有意义；建议无二级时不计入二级分母。
        this.subApplicable = this.hadSuggestion && !this.suggestedSubCategory.isEmpty();
        this.subAccepted = this.subApplicable && this.parentAccepted
                && eq(this.suggestedSubCategory, this.finalSubCategory);
        // 端到端采纳：有一级建议且一级、二级都与最终提交一致。
        this.endToEndAccepted = this.parentAccepted
                && (!this.subApplicable || eq(this.suggestedSubCategory, this.finalSubCategory));
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String source;
        private String suggestedCategory;
        private String suggestedSubCategory;
        private String finalCategory;
        private String finalSubCategory;
        private boolean modelAssisted;

        public Builder source(String v) { this.source = v; return this; }
        public Builder suggestedCategory(String v) { this.suggestedCategory = v; return this; }
        public Builder suggestedSubCategory(String v) { this.suggestedSubCategory = v; return this; }
        public Builder finalCategory(String v) { this.finalCategory = v; return this; }
        public Builder finalSubCategory(String v) { this.finalSubCategory = v; return this; }
        public Builder modelAssisted(boolean v) { this.modelAssisted = v; return this; }

        public AccuracyEvent build() {
            return new AccuracyEvent(this);
        }
    }
}
