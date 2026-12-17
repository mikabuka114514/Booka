package com.example.budgetapp.ai;

import android.content.Context;
import android.content.SharedPreferences;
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

    private AutoTrackAiRefiner() {
    }

    public static boolean isEnabled(Context context) {
        if (context == null) return true;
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
        public double amount;
        public String amountText = "";
        public String category = "";
        public String subCategory = "";
        public String note = "";
        public int assetId;
        public long time;
    }

    /**
     * 调用 AI 文本模型对自动记账捕获的页面文本做一次精确解析。
     * 需在后台线程调用；配置不可用或未捕获到文本时抛出带可读提示的 IOException。
     */
    public static Result refine(Context context, String sourceText, String sourceApp,
                                double currentAmount, int currentType, String currentNote) throws Exception {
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

        String appLabel = TextUtils.isEmpty(sourceApp) ? "" : sourceApp.trim();
        StringBuilder userContent = new StringBuilder();
        userContent.append("下面是从手机支付/订单页面自动捕获的页面文本")
                .append(appLabel.isEmpty() ? "" : "（来源应用：" + appLabel + "）")
                .append("，请提取本页对应的这一笔账单信息（实付金额、真实商户、收支类型、分类、时间、支付账户）：\n");
        userContent.append("<<<\n").append(text).append("\n>>>");

        userContent.append("\n\n规则引擎当前识别（仅供参考，若与页面内容冲突，请以页面为准）：");
        userContent.append("金额=").append(formatAmount(currentAmount));
        userContent.append("，类型=").append(currentType == 1 ? "收入" : "支出");
        if (!TextUtils.isEmpty(currentNote)) {
            userContent.append("，摘要=").append(currentNote.trim());
        }
        userContent.append("\n请只返回本页这一笔账单的 JSON 数组。");

        AiAccountingClient client = new AiAccountingClient();
        client.setConfig(config);
        List<TransactionDraft> drafts = client.parseText(context, userContent.toString());
        if (drafts == null || drafts.isEmpty()) {
            throw new IOException("AI 没有返回有效账单");
        }
        TransactionDraft draft = pickDraft(drafts, currentAmount, currentNote);

        Result result = new Result();
        result.type = draft.type;
        result.isTransfer = draft.isTransfer;
        result.amount = draft.amount;
        result.amountText = formatAmount(draft.amount);
        result.category = draft.category == null ? "" : draft.category;
        result.subCategory = draft.subCategory == null ? "" : draft.subCategory;
        result.note = draft.note == null ? "" : draft.note;
        result.assetId = draft.assetId;
        result.time = draft.date;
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