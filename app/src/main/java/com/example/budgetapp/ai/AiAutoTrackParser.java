package com.example.budgetapp.ai;

import android.content.Context;
import android.text.TextUtils;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.autotrack.MerchantNameFilter;
import com.example.budgetapp.util.autotrack.MerchantRules;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 云端 AI 自动记账统一解析器：
 * 1. 本地强信号粗筛（零成本拦截无关页面，防止误弹窗和浪费 Token）；
 * 2. 脱敏后调用云端 AI，先鉴权 is_valid_bill，再输出结构化账单与置信度；
 * 3. 显式容忍 OCR 错别字（0/O、1/l、￥/Y 等）并结合上下文纠偏。
 */
public final class AiAutoTrackParser {

    private static final int MAX_TEXT_LENGTH = 1200;
    private static final int FAST_MAX_TOKENS = 220;
    // 至少包含金额特征（带货币符号的数字或两位小数金额），过滤 WebView 未加载完成的骨架页
    private static final Pattern AMOUNT_LIKE_PATTERN = Pattern.compile(
            "(?:[¥￥]\\s*\\d+(?:[.,]\\d{1,2})?|[-+]?\\d+\\.\\d{2})"
    );

    private static final String[] STRONG_BILL_SIGNALS = {
            "支付成功", "付款成功", "交易成功", "已支付", "已付款", "收款成功",
            "已收款", "到账", "账单详情", "交易详情", "消费成功", "扣款成功",
            "转账成功", "已转账", "退款成功", "已退款", "实付款", "实付"
    };

    private static final String[] EXCLUDE_PENDING_SIGNALS = {
            "确认付款", "立即支付", "去支付", "输入密码", "请输入支付密码",
            "指纹支付", "面容支付", "余额不足", "付款方式"
    };

    public static final class ParseResult {
        public boolean isValidBill;
        public double confidence;
        public String reason = "";
        public TransactionDraft draft;
        public com.example.budgetapp.util.autotrack.NormalizedTransaction normalizedTransaction;
    }

    private AiAutoTrackParser() {
    }

    /**
     * 本地零成本粗筛：判断文本是否包含已完成的收支结果信号。
     * 未命中强信号或仅命中待支付确认信号时，直接拦截，不请求云端 AI。
     */
    public static boolean hasStrongBillSignal(String text) {
        if (TextUtils.isEmpty(text)) {
            return false;
        }
        boolean hasPositive = false;
        for (String signal : STRONG_BILL_SIGNALS) {
            if (text.contains(signal)) {
                hasPositive = true;
                break;
            }
        }
        if (!hasPositive) {
            return false;
        }
        if (!AMOUNT_LIKE_PATTERN.matcher(text).find()) {
            return false;
        }
        // 若同时出现待支付确认词且无明确金额完成态，保守拦截
        int pendingHits = 0;
        for (String exclude : EXCLUDE_PENDING_SIGNALS) {
            if (!text.contains(exclude)) {
                continue;
            }
            if ("余额不足".equals(exclude) && isOnlyBalanceSwitchCompletedNote(text)) {
                continue;
            }
            pendingHits++;
        }
        return pendingHits < 2;
    }

    private static boolean isOnlyBalanceSwitchCompletedNote(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String[] lines = text.split("\\r?\\n");
        boolean foundSwitchNote = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (!line.contains("余额不足")) {
                continue;
            }
            String paired = (i + 1 < lines.length) ? line + lines[i + 1] : line;
            if (com.example.budgetapp.recognition.LocalAutoTrackRulePack.isBalanceSwitchCompletedContext(line)
                    || com.example.budgetapp.recognition.LocalAutoTrackRulePack.isBalanceSwitchCompletedContext(paired)) {
                foundSwitchNote = true;
            } else {
                return false;
            }
        }
        return foundSwitchNote;
    }

    /**
     * 调用云端 AI 对无障碍/OCR 文本进行鉴权与结构化解析。
     * 必须在后台线程调用。
     */
    public static ParseResult parse(Context context, String rawText, String sourceApp) throws Exception {
        ParseResult result = new ParseResult();
        if (context == null || TextUtils.isEmpty(rawText)) {
            return result;
        }
        AiConfig config = AiConfig.load(context);
        if (!config.isEnabledAndReady()) {
            return result;
        }

        String text = filterNoiseLines(rawText);
        if (text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH);
        }
        String sanitized = AiPrivacySanitizer.sanitizeForCloudAi(text);
        String appLabel = TextUtils.isEmpty(sourceApp) ? "未知应用" : sourceApp.trim();

        String systemPrompt = buildSystemPrompt(context);
        String userPrompt = "来源应用：" + appLabel + "\n"
                + "以下是捕获到的屏幕文本（可能来自无障碍节点或本地 OCR，OCR 可能存在 0/O、1/l、￥/Y 等错别字，请结合上下文纠偏）：\n"
                + "<<<\n" + sanitized + "\n>>>";

        AiAccountingClient client = new AiAccountingClient();
        client.setConfig(config);
        String response = client.completeTextFast(systemPrompt, userPrompt, FAST_MAX_TOKENS);
        return parseJsonResponse(response, text);
    }

    private static String buildSystemPrompt(Context context) {
        List<String> expenseCats = CategoryManager.getExpenseCategories(context);
        List<String> incomeCats = CategoryManager.getIncomeCategories(context);
        StringBuilder assetNames = new StringBuilder();
        try {
            List<AssetAccount> assets = AppDatabase.getDatabase(context).assetAccountDao().getAllAssetsSync();
            if (assets != null) {
                for (AssetAccount asset : assets) {
                    if (asset != null && !TextUtils.isEmpty(asset.name)) {
                        if (assetNames.length() > 0) assetNames.append("、");
                        assetNames.append(AiPrivacySanitizer.sanitizeForCloudAi(asset.name));
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        return "你是手机自动记账解析器。判断屏幕文本是否为【已完成真实收支交易】，只输出单个合法 JSON（勿用 Markdown 代码块）：\n"
                + "{\"is_valid_bill\":bool,\"confidence\":0~1,\"type\":0支出/1收入/2转账/3不计,\"amount\":>0,\"category\":\"支出/收入分类\",\"subCategory\":\"\",\"assetAccount\":\"匹配账户或空\",\"note\":\"真实商户名/收款方/商品摘要\",\"reason\":\"简短依据\"}\n"
                + "规则：聊天/广告/新闻/商品页/未支付确认页设 is_valid_bill=false。amount 必须取真实成交/实付金额，绝不能把商品原价/商品总价、账户余额、可用额度、累计收益、积分/返金币数值当作 amount；待付款/已取消/收银台待输入金额页或多笔流水列表也设 is_valid_bill=false。\n"
                + "备注规则：note 必须填页面里的真实商户名、收款方、店铺名或商品摘要（例如“Valve”“盒马鲜生”）；禁止把页面标题或界面文字（如“账单详情”“交易详情”“全部账单”“支付成功”“当前状态”“微信支付”“支付宝”）当作 note；页面只有这些文字而没有商户信息时，note 填空字符串。\n"
                + "支出分类：" + TextUtils.join("、", expenseCats) + "\n"
                + "收入分类：" + TextUtils.join("、", incomeCats) + "\n"
                + "资产账户：" + (assetNames.length() == 0 ? "无" : assetNames.toString());
    }

    private static String filterNoiseLines(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        String[] lines = raw.split("\\r?\\n");
        StringBuilder sb = new StringBuilder(raw.length());
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.equals("对订单有疑惑") || t.equals("发起群收款") || t.equals("在此商户的交易")
                    || t.equals("申请电子凭证") || t.equals("本服务由财付通提供") || t.equals("全部账单")
                    || t.equals("切换到发消息") || t.equals("账单服务") || t.equals("联系商家")
                    || t.equals("商家电话") || t.equals("公众号") || t.equals("我的账单")
                    || t.equals("支付服务") || t.equals("更多信息") || t.equals("加载中")) {
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(t);
        }
        return sb.toString();
    }

    private static ParseResult parseJsonResponse(String response, String sourceText) {
        ParseResult result = new ParseResult();
        if (TextUtils.isEmpty(response)) {
            return result;
        }
        String cleaned = response.trim();
        if (cleaned.startsWith("```")) {
            int firstBrace = cleaned.indexOf('{');
            int lastBrace = cleaned.lastIndexOf('}');
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                cleaned = cleaned.substring(firstBrace, lastBrace + 1);
            }
        }
        try {
            JSONObject obj = new JSONObject(cleaned);
            result.isValidBill = obj.optBoolean("is_valid_bill", false);
            result.confidence = obj.optDouble("confidence", 0.0);
            result.reason = obj.optString("reason", "");
            if (!result.isValidBill) {
                return result;
            }
            double amount = obj.optDouble("amount", 0.0);
            if (amount <= 0) {
                result.isValidBill = false;
                return result;
            }
            TransactionDraft draft = new TransactionDraft();
            draft.type = obj.optInt("type", 0);
            draft.amount = amount;
            draft.category = obj.optString("category", "");
            draft.subCategory = obj.optString("subCategory", "");
            draft.note = sanitizeNote(obj.optString("note", ""), sourceText);
            draft.fromAsset = obj.optString("assetAccount", "");
            draft.date = System.currentTimeMillis();
            result.draft = draft;
            result.normalizedTransaction = com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                    .fromTransactionDraft(draft, "ACCESSIBILITY", draft.date);
        } catch (Throwable ignored) {
            result.isValidBill = false;
        }
        return result;
    }

    /**
     * 清洗云端 AI 返回的 note：
     * 1. 复用 MerchantNameFilter 过滤「账单详情」「交易详情」等页面 UI 标签、单号与联系方式；
     * 2. 若被过滤成空（云端 AI 常把微信/支付宝账单页的页面标题当成备注，如 note=“账单详情”），
     *    回退到页面文本中金额上方的真实商户标题（与 AutoTrackAiRefiner 同一套 MerchantRules 口径）。
     */
    static String sanitizeNote(String rawNote, String sourceText) {
        String clean = MerchantNameFilter.sanitize(rawNote == null ? "" : rawNote);
        if (clean.isEmpty() || isPageTitleNote(clean)) {
            String fallback = MerchantRules.extractFromLines(splitLines(sourceText));
            clean = MerchantNameFilter.sanitize(fallback == null ? "" : fallback);
        }
        return clean;
    }

    /** 页面标题/详情页抬头（含变体）不能作为备注。 */
    private static boolean isPageTitleNote(String note) {
        if (note == null) return true;
        String s = note.trim();
        return s.equals("账单详情") || s.equals("交易详情") || s.equals("订单详情")
                || s.equals("支付详情") || s.equals("消费详情") || s.equals("账单")
                || s.equals("全部账单") || s.equals("账单记录") || s.equals("交易记录");
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        if (text == null) return lines;
        for (String line : text.split("\\r?\\n")) {
            if (line != null && !line.trim().isEmpty()) {
                lines.add(line.trim());
            }
        }
        return lines;
    }
}
