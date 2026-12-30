package com.example.budgetapp.util.autotrack;

import java.util.List;

/**
 * 淘宝 / 天猫收银台与支付成功页专属解析器（纯 JVM 可单测）。
 *
 * <p>只匹配明确的支付成功/免密支付成功强结果短语，忽略仅含「确认付款 / 提交订单」的确认页；
 * 金额复用 {@link AmountRules#findPrimaryAmount(List)}，交由上层走 {@link PaymentVisitTracker}
 * 去重与 {@link DecisionEngine} 置信度门控。</p>
 */
public final class TaobaoCashierParser {

    public static final String PKG_TAOBAO = "com.taobao.taobao";
    public static final String PKG_TMALL = "com.tmall.wireless";

    private static final String[] SUCCESS_TOKENS = {
            "免密支付成功",
            "支付成功",
            "付款成功",
            "下单成功，商家备餐中",
            "下单成功，商家正在备餐",
            "下单成功，商家已接单",
            "下单成功，商家备货完成",
            "下单成功，等待商家接单"
    };

    private static final String[] KNOWN_ACCOUNTS = {
            "花呗分期", "花呗", "余额宝", "支付宝余额", "支付宝", "月付", "微信支付"
    };

    private static final java.util.regex.Pattern TRAILING_PUNCT =
            java.util.regex.Pattern.compile("[!！。\\s]+$");
    private static final java.util.regex.Pattern MERGED_SUCCESS_AMOUNT =
            java.util.regex.Pattern.compile("^[:：\\s]*[¥￥]?\\s*\\d[\\d,]*(?:\\.\\d{1,2})?\\s*元?$");

    private static final String[] TITLE_STOP_TOKENS = {
            "支付成功", "付款成功", "免密支付成功", "查看订单", "返回首页",
            "晒一晒", "去晒单", "查看详情", "订单信息", "订单号", "实付款", "实付", "合计",
            "返回", "客服", "消息", "首页", "购物车", "全部订单"
    };
    private static final String[] EXACT_SKIP_TITLES = {
            "淘宝", "天猫"
    };

    public static final class Result {
        public final double amount;
        public final String account;
        public final String title;
        public final double confidence;

        public Result(double amount, String account, String title, double confidence) {
            this.amount = amount;
            this.account = account == null ? "" : account;
            this.title = title == null ? "" : title;
            this.confidence = confidence;
        }
    }

    private TaobaoCashierParser() {
    }

    public static boolean isTaobaoPackage(String pkg) {
        return PKG_TAOBAO.equals(pkg) || PKG_TMALL.equals(pkg);
    }

    public static Result parse(List<String> lines) {
        if (lines == null || lines.isEmpty()) return null;
        if (ParsedBill.isBillListPage(safeJoinLines(lines))) return null;
        if (!hasSuccessToken(lines)) return null;

        AmountRules.AmountCandidate primary = AmountRules.findPrimaryAmount(lines);
        if (primary == null || primary.value <= 0d) return null;

        String account = normalizeAccount(lines);
        String title = extractOrderTitle(lines);
        double confidence = title.isEmpty() ? 0.72d : 0.80d;
        return new Result(primary.value, account, title, confidence);
    }

    private static String safeJoinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String raw : lines) {
            if (raw == null) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(raw);
        }
        return sb.toString();
    }

    private static boolean hasSuccessToken(List<String> lines) {
        for (String raw : lines) {
            if (isSuccessLine(raw)) return true;
        }
        return false;
    }

    /** 只接受整行状态词（允许末尾标点）或「状态词 + 金额」短节点，避免聊天/消息列表子串误命中。 */
    private static boolean isSuccessLine(String raw) {
        if (raw == null) return false;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return false;
        String norm = TRAILING_PUNCT.matcher(trimmed).replaceAll("");
        for (String token : SUCCESS_TOKENS) {
            if (token.equals(norm)) return true;
            if (norm.startsWith(token) && norm.length() <= token.length() + 18) {
                String rest = norm.substring(token.length());
                if (MERGED_SUCCESS_AMOUNT.matcher(rest).matches()) return true;
            }
        }
        return false;
    }

    static String normalizeAccount(List<String> lines) {
        for (String raw : lines) {
            if (raw == null) continue;
            for (String keyword : KNOWN_ACCOUNTS) {
                if (raw.contains(keyword)) {
                    if ("花呗分期".equals(keyword)) return "花呗";
                    return keyword;
                }
            }
        }
        return "";
    }

    static String extractOrderTitle(List<String> lines) {
        for (String raw : lines) {
            if (raw == null) continue;
            String s = raw.trim();
            if (s.length() < 2 || s.length() > 40) continue;
            if (s.startsWith("¥") || s.startsWith("￥") || s.startsWith("-") || s.startsWith("+")) continue;
            if (isStopToken(s)) continue;
            if (isExactSkipTitle(s)) continue;
            if (containsAccountOnly(s)) continue;
            if (MerchantNameFilter.isUiLabel(s)
                    || MerchantNameFilter.isChannelName(s)
                    || MerchantNameFilter.isNoise(s)
                    || com.example.budgetapp.recognition.RecognitionRulePack.isOcrUiNoise(s)) {
                continue;
            }
            return s;
        }
        return "";
    }

    private static boolean isStopToken(String s) {
        for (String stop : TITLE_STOP_TOKENS) {
            if (s.contains(stop)) return true;
        }
        return false;
    }

    private static boolean isExactSkipTitle(String s) {
        for (String skip : EXACT_SKIP_TITLES) {
            if (skip.equals(s)) return true;
        }
        return false;
    }

    private static boolean containsAccountOnly(String s) {
        for (String acc : KNOWN_ACCOUNTS) {
            if (s.equals(acc)) return true;
        }
        return false;
    }
}
