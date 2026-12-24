package com.example.budgetapp.util.autotrack;

import java.util.regex.Pattern;

/**
 * 自动记账日志脱敏工具。
 *
 * <p>规范：日志中严禁出现完整订单号 / 交易单号 / 手机号 / 身份证号等敏感数字串。
 * 仅保留可读的金额、时间与状态文案。</p>
 */
public final class LogRedactor {

    /** 单次脱敏最大长度，防止超长异常文本拖慢日志路径。 */
    private static final int MAX_REDACT_LENGTH = 8192;
    /** UUID / 跟踪 ID。 */
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "(?i)(?<![0-9a-f])[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?![0-9a-f])");
    /** 邮箱地址。 */
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    /** 带明确标签的短流水号 / 验证码 / 动态口令 / 安全码（4–11 位）。 */
    private static final Pattern LABELED_SHORT_SECRET = Pattern.compile(
            "((?:交易订单号|商家订单号|订单编号|订单号|交易单号|业务流水号|交易流水号|流水号|凭证号|验证码|校验码|动态密码|动态口令|安全码)\\s*[:：]?\\s*)"
                    + "([A-Za-z0-9\\-_]{4,11})(?![A-Za-z0-9\\-_])");
    /** 银行卡 CVV/CVC 安全码（3–4 位数字）。 */
    private static final Pattern LABELED_CVV = Pattern.compile(
            "(?i)((?:CVV2?|CVC)\\s*[:：]?\\s*)\\d{3,4}(?!\\d)");
    /** 18 位中国大陆身份证号（末位支持 X/x）。 */
    private static final Pattern ID_CARD = Pattern.compile(
            "(?<!\\d)[1-9]\\d{16}[0-9Xx](?![0-9A-Za-z])");
    /** 12 位及以上连续数字视为订单号 / 交易单号 / 身份证号等长编号。 */
    private static final Pattern LONG_DIGITS = Pattern.compile("\\d{12,}");
    /** 中国大陆手机号（支持 +86 前缀及空格、短横线、NBSP 分隔）。 */
    private static final Pattern MOBILE = Pattern.compile(
            "(?<!\\d)(?:\\+?86[\\s\\-\\u00A0]?)?1[3-9]\\d[\\s\\-\\u00A0]?\\d{4}[\\s\\-\\u00A0]?\\d{4}(?!\\d)");
    /** 银行卡号常见分组（4 位一组，可能带空格、短横线或 NBSP）。 */
    private static final Pattern CARD_LIKE = Pattern.compile(
            "(?<!\\d)(?:\\d{4}[ \\-\\u00A0]?){3,4}\\d{1,4}(?!\\d)");
    /** 超长截断边界上残留的尾部字母数字片段，避免泄露半截单号或卡号。 */
    private static final Pattern TRAILING_TOKEN = Pattern.compile("[0-9A-Za-z\\-_]+$");

    private LogRedactor() {
    }

    /**
     * 对日志文本做脱敏。保证不抛异常、可重复调用；异常时 fail-closed 返回占位串，绝不回退原文。
     */
    public static String redact(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        try {
            boolean truncated = raw.length() > MAX_REDACT_LENGTH;
            String out = truncated ? raw.substring(0, MAX_REDACT_LENGTH) : raw;
            if (truncated) {
                out = TRAILING_TOKEN.matcher(out).replaceAll("");
            }
            out = UUID_PATTERN.matcher(out).replaceAll("[UUID已脱敏]");
            out = EMAIL_PATTERN.matcher(out).replaceAll("[邮箱已脱敏]");
            out = LABELED_SHORT_SECRET.matcher(out).replaceAll("$1[短编号已脱敏]");
            out = LABELED_CVV.matcher(out).replaceAll("$1[安全码已脱敏]");
            out = ID_CARD.matcher(out).replaceAll("[证件号已脱敏]");
            out = LONG_DIGITS.matcher(out).replaceAll("[长编号已脱敏]");
            out = MOBILE.matcher(out).replaceAll("[手机号已脱敏]");
            out = CARD_LIKE.matcher(out).replaceAll("[卡号已脱敏]");
            return truncated ? out + "...[超长截断]" : out;
        } catch (Throwable ignored) {
            return "[脱敏异常已隐藏]";
        }
    }
}