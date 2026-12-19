package com.example.budgetapp.util.autotrack;

import java.util.regex.Pattern;

/**
 * 自动记账日志脱敏工具。
 *
 * <p>规范：日志中严禁出现完整订单号 / 交易单号 / 手机号 / 身份证号等敏感数字串。
 * 仅保留可读的金额、时间与状态文案。</p>
 */
public final class LogRedactor {

    /** 12 位及以上连续数字视为订单号 / 交易单号 / 身份证号等长编号。 */
    private static final Pattern LONG_DIGITS = Pattern.compile("\\d{12,}");
    /** 中国大陆手机号（11 位，1 开头）。 */
    private static final Pattern MOBILE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    /** 银行卡号常见分组（4-6 位一组，可能带空格或短横线）。 */
    private static final Pattern CARD_LIKE = Pattern.compile("(?<!\\d)(?:\\d{4}[ -]?){3,4}\\d{1,4}(?!\\d)");

    private LogRedactor() {
    }

    /**
     * 对日志文本做脱敏。保证不抛异常、可重复调用。
     */
    public static String redact(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        String out = raw;
        try {
            out = LONG_DIGITS.matcher(out).replaceAll("[长编号已脱敏]");
            out = MOBILE.matcher(out).replaceAll("[手机号已脱敏]");
            out = CARD_LIKE.matcher(out).replaceAll("[卡号已脱敏]");
        } catch (Throwable ignored) {
            return raw;
        }
        return out;
    }
}