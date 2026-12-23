package com.example.budgetapp.ai;

import android.content.Context;
import android.text.TextUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 自动记账确认弹窗的「AI 精确记账」入口：
 * 把自动记账在页面捕获到的文本交给用户已配置的 AI 文本模型重新解析，
 * 返回可回填到确认弹窗的字段（金额/收支类型/分类/摘要/资产/时间）。
 */
public final class AutoTrackAiRefiner {

    private static final String PREFS_NAME = "app_prefs";
    private static final String KEY_ENABLED = "autotrack_ai_precise_enabled";
    private static final int MAX_SOURCE_TEXT_LENGTH = 6000;
    private static final int AUTO_TRACK_CONNECT_TIMEOUT_MS = 6000;
    private static final int AUTO_TRACK_READ_TIMEOUT_MS = 12000;


    private AutoTrackAiRefiner() {
    }

    public static boolean isEnabled(Context context) {
        if (context == null) return true;
        if (!AiFeatureFlags.INSTANCE.isEnabled(context, AiFeatureFlags.Feature.AUTOTRACK_AI_REFINER)) {
            return false;
        }
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    public static class Result {
        public int type;
        public boolean isTransfer;
        /** AI 识别出的转出/转入资产名称（仅 isTransfer 时有效），供确认窗直接匹配转账账户。 */
        public String fromAsset = "";
        public String toAsset = "";
        public double amount;
        public String amountText = "";
        public String category = "";
        public String subCategory = "";
        public String suggestedCategory = "";
        public String suggestedSubCategory = "";
        public String suggestedCategoryReason = "";
        public String note = "";
        public int assetId;
        public long time;
        public com.example.budgetapp.util.autotrack.NormalizedTransaction normalizedTransaction;
    }

    /**
     * 生成即将发送给 AI 的脱敏内容预览（与 {@link #refine} 实际发送的 userContent 保持一致）。
     */
    public static String buildPreviewContent(Context context, String sourceText, String sourceApp,
                                             double currentAmount, int currentType, String currentCategory,
                                             String currentSubCategory, String currentNote, String userHint) {
        String text = sourceText == null ? "" : sourceText.trim();
        if (text.length() > MAX_SOURCE_TEXT_LENGTH) {
            text = text.substring(0, MAX_SOURCE_TEXT_LENGTH);
        }
        return buildUserContent(context, text, sourceApp, currentAmount, currentType,
                currentCategory, currentSubCategory, currentNote, userHint);
    }

    private static String buildUserContent(Context context, String rawText, String sourceApp,
                                           double currentAmount, int currentType, String currentCategory,
                                           String currentSubCategory, String currentNote, String userHint) {
        // 发送到云端模型前强制经 AiPrivacySanitizer 脱敏（手机号/身份证/卡号/邮箱/脱敏人名）
        String text = AiPrivacySanitizer.sanitizeForCloudAi(rawText == null ? "" : rawText);
        String sanitizedCategory = AiPrivacySanitizer.sanitizeForCloudAi(
                currentCategory == null ? "" : currentCategory.trim());
        String sanitizedSubCategory = AiPrivacySanitizer.sanitizeForCloudAi(
                currentSubCategory == null ? "" : currentSubCategory.trim());
        String sanitizedNote = AiPrivacySanitizer.sanitizeForCloudAi(currentNote == null ? "" : currentNote.trim());
        String sanitizedHint = AiPrivacySanitizer.sanitizeForCloudAi(userHint == null ? "" : userHint.trim());

        String appLabel = TextUtils.isEmpty(sourceApp) ? "" : sourceApp.trim();
        StringBuilder userContent = new StringBuilder();
        userContent.append("下面是从手机支付/订单页面自动捕获的页面文本")
                .append(appLabel.isEmpty() ? "" : "（来源应用：" + appLabel + "）")
                .append("，请提取本页对应的这一笔账单信息（实付金额、真实商户、收支类型、分类、时间、支付账户）：\n");
        userContent.append("<<<\n").append(text).append("\n>>>");

        userContent.append("\n\n确认弹窗当前字段（仅供参考，若与页面内容冲突，请以页面为准）：");
        userContent.append("金额=").append(formatAmount(currentAmount));
        String typeLabel = currentType == 1 ? "收入"
                : currentType == 2 ? "转账"
                : currentType == 3 ? "负债"
                : currentType == 4 ? "借出"
                : currentType == 0 ? "支出" : "未知";
        userContent.append("，类型=").append(typeLabel);
        if (!TextUtils.isEmpty(sanitizedCategory)) {
            userContent.append("，分类=").append(sanitizedCategory);
        }
        if (!TextUtils.isEmpty(sanitizedSubCategory)) {
            userContent.append("，二级分类=").append(sanitizedSubCategory);
        }
        if (!TextUtils.isEmpty(sanitizedNote)) {
            userContent.append("，摘要=").append(sanitizedNote);
        }
        userContent.append("\n请结合页面真实商户和交易内容重新判断分类，不要仅因为已有分类就照抄；页面证据支持时可以沿用。");
        if (!TextUtils.isEmpty(sanitizedHint)) {
            userContent.append("\n用户补充说明 / 分类纠正要求（请优先遵循）：").append(sanitizedHint);
        }
        // 注入历史商户分类记忆（用户此前确认/修正过的分类），显著提升分类准确率与一致性
        if (!TextUtils.isEmpty(sanitizedNote) && (currentType == 0 || currentType == 1)) {
            try {
                com.example.budgetapp.util.autotrack.MerchantCategoryMemory.Entry mem =
                        com.example.budgetapp.util.autotrack.MerchantCategoryMemory.lookup(context, currentType, sanitizedNote);
                if (mem != null && !TextUtils.isEmpty(mem.category)) {
                    userContent.append("\n历史用户偏好（若商户一致请优先遵循）：")
                            .append(mem.category);
                    if (!TextUtils.isEmpty(mem.subCategory)) {
                        userContent.append(" / ").append(mem.subCategory);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        userContent.append("\n分类必须严格从系统提示词给出的已启用一级/二级分类中选择，不要编造未启用的分类名。");
        userContent.append("\n如果页面含「转账备注」「转账说明」「付款备注」等字段且内容具体明确（例如「闲鱼惊喜红包」），note 请优先使用该备注内容，而不是公司抬头。");
        userContent.append("\n不要把客服QQ、订单号、商品说明里的联系方式当作商户名或 note；优先使用金额上方/页面顶部的真实商户标题。");
        userContent.append("\n请只返回本页这一笔账单的 JSON 数组。");
        return userContent.toString();
    }

    /**
     * 调用 AI 文本模型对自动记账捕获的页面文本做一次精确解析。
     * 需在后台线程调用；配置不可用或未捕获到文本时抛出带可读提示的 IOException。
     */
    public static Result refine(Context context, String sourceText, String sourceApp,
                                double currentAmount, int currentType, String currentCategory,
                                String currentSubCategory, String currentNote) throws Exception {
        return refine(context, sourceText, sourceApp, currentAmount, currentType,
                currentCategory, currentSubCategory, currentNote, null);
    }

    /**
     * 带用户补充提示词/纠正要求的 AI 精确解析。
     */
    public static Result refine(Context context, String sourceText, String sourceApp,
                                double currentAmount, int currentType, String currentCategory,
                                String currentSubCategory, String currentNote, String userHint) throws Exception {
        AiConfig config = AiConfig.load(context);
        if (!config.enabled) {
            throw new IOException("请先在「设置 → AI 记账配置」中启用 AI 记账");
        }
        if (!config.isTextReady()) {
            throw new IOException("请先在「设置 → AI 记账配置」中填写 Base URL、API Key 与文本模型");
        }
        String text = sourceText == null ? "" : sourceText.trim();
        if (text.isEmpty()) {
            throw new IOException("未捕获到当前页面文本，无法使用 AI 精确识别");
        }
        if (text.length() > MAX_SOURCE_TEXT_LENGTH) {
            text = text.substring(0, MAX_SOURCE_TEXT_LENGTH);
        }
        // A-12：云端 AI 发送前再做一次敏感页面硬拦截（防止跨页文本污染/敏感短语外发）。
        String sensitiveHit = com.example.budgetapp.util.autotrack.SensitivePageGuard
                .detectSensitiveText(java.util.Arrays.asList(text.split("\\r?\\n")));
        if (sensitiveHit != null) {
            throw new IOException("页面含密码/验证码等敏感信息，已中止云端 AI 识别");
        }
        String userContent = buildUserContent(context, text, sourceApp, currentAmount, currentType,
                currentCategory, currentSubCategory, currentNote, userHint);

        AiAccountingClient client = new AiAccountingClient();
        client.setConfig(config);
        List<TransactionDraft> drafts = client.parseTextWithTimeout(
                context, userContent, AUTO_TRACK_CONNECT_TIMEOUT_MS, AUTO_TRACK_READ_TIMEOUT_MS);
        if (drafts == null || drafts.isEmpty()) {
            throw new IOException("AI 没有返回有效账单");
        }
        TransactionDraft draft = pickDraft(drafts, currentAmount, currentNote);

        Result result = new Result();
        result.type = draft.type;
        result.isTransfer = draft.isTransfer;
        result.fromAsset = draft.fromAsset == null ? "" : draft.fromAsset;
        result.toAsset = draft.toAsset == null ? "" : draft.toAsset;
        result.amount = draft.amount;
        result.amountText = formatAmount(draft.amount);
        result.category = draft.category == null ? "" : draft.category;
        result.subCategory = draft.subCategory == null ? "" : draft.subCategory;
        result.suggestedCategory = draft.suggestedCategory == null ? "" : draft.suggestedCategory;
        result.suggestedSubCategory = draft.suggestedSubCategory == null ? "" : draft.suggestedSubCategory;
        result.suggestedCategoryReason = draft.suggestedCategoryReason == null ? "" : draft.suggestedCategoryReason;
        String refinedNote = com.example.budgetapp.util.autotrack.MerchantNameFilter
                .sanitize(draft.note == null ? "" : draft.note);
        if (refinedNote.isEmpty()) {
            refinedNote = com.example.budgetapp.util.autotrack.MerchantNameFilter
                    .sanitize(currentNote == null ? "" : currentNote);
        }
        if (refinedNote.isEmpty()) {
            // AI 把「商品说明」里的客服QQ/订单号当成了摘要：回退到页面标题里的真实商户名。
            java.util.List<String> lines = new java.util.ArrayList<>();
            for (String line : text.split("\\r?\\n")) {
                if (line != null && !line.trim().isEmpty()) lines.add(line.trim());
            }
            refinedNote = com.example.budgetapp.util.autotrack.MerchantRules.extractFromLines(lines);
        }
        result.note = refinedNote;
        result.assetId = draft.assetId;
        result.time = draft.date;
        result.normalizedTransaction = com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                .fromTransactionDraft(draft, "AI_REFINE", System.currentTimeMillis());
        return result;
    }

    private static TransactionDraft pickDraft(List<TransactionDraft> drafts,
                                              double currentAmount, String currentNote) {
        if (drafts.size() == 1) return drafts.get(0);
        if (currentAmount > 0) {
            for (TransactionDraft draft : drafts) {
                if (Math.abs(draft.amount - currentAmount) <= 0.011) {
                    return draft;
                }
            }
        }
        String note = currentNote == null ? "" : currentNote.trim();
        if (!note.isEmpty()) {
            for (TransactionDraft draft : drafts) {
                String draftNote = draft.note == null ? "" : draft.note.trim();
                if (!draftNote.isEmpty() && (draftNote.contains(note) || note.contains(draftNote))) {
                    return draft;
                }
            }
        }
        return drafts.get(0);
    }

    public static String formatAmount(double amount) {
        if (!(amount > 0)) return "";
        BigDecimal value = BigDecimal.valueOf(amount)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        return value.toPlainString();
    }
}
