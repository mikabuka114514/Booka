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
    /** 带明确标签的订单号 / 流水号 / 凭证号 / 验证码 / 密码 / 口令 / 卡号（4–64 位，兼容前缀与连字符）。 */
    private static final Pattern LABELED_SHORT_SECRET = Pattern.compile(
            "(?i)((?:交易订单号|商家订单号|商户单号|付款单号|订单编号|订单号|交易单号|业务流水号|交易流水号|流水号|回单号|参考号|交易号|凭证号|授权码|银行卡号|卡号|支付密码|动态密码|动态口令|安全码|验证码|校验码|密码|口令|OTP|PIN)\\s*[:：]?\\s*)"
                    + "([A-Za-z0-9\\-_]{4,64})(?![A-Za-z0-9\\-_])");
    /** 银行卡有效期。 */
    private static final Pattern LABELED_EXPIRY = Pattern.compile(
            "(?i)((?:卡有效期|有效期|expiry|exp)\\s*[:：]?\\s*)(\\d{2}[/\\-]\\d{2,4}|\\d{4})(?!\\d)");
    /** 银行卡 CVV/CVC 安全码（3–4 位数字）。 */
    private static final Pattern LABELED_CVV = Pattern.compile(
            "(?i)((?:CVV2?|CVC)\\s*[:：]?\\s*)\\d{3,4}(?!\\d)");
    /** 带明确标签的中文姓名（不含易混商户标签“收款方”）。 */
    private static final Pattern LABELED_NAME = Pattern.compile(
            "((?:付款人|姓名|户名|联系人|转账给)\\s*[:：]?\\s*)([\\u4e00-\\u9fa5·]{2,4})");
    /** 账户余额 / 可用余额 / 剩余额度。 */
    private static final Pattern LABELED_BALANCE = Pattern.compile(
            "((?:可用余额|账户余额|当前余额|剩余额度|余额)\\s*[:：]?\\s*)[¥￥]?\\s*\\d{1,12}(?:,\\d{3})*(?:\\.\\d{1,2})?");
    /** 地址字段（在空白或常见分隔标点处截断，避免吞掉同行后续商户/时间）。 */
    private static final Pattern LABELED_ADDRESS = Pattern.compile(
            "((?:收货地址|联系地址|家庭住址|住址|地址)\\s*[:：]\\s*)[^\\s,，。；;]{4,60}");
    /** 18 位中国大陆身份证号（支持空格/短横线分段，末位支持 X/x）。 */
    private static final Pattern ID_CARD = Pattern.compile(
            "(?<!\\d)[1-9]\\d{5}(?:[ \\-\\u00A0]?)(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])(?:[ \\-\\u00A0]?)\\d{3}[0-9Xx](?![0-9A-Za-z])");
    /** 12 位及以上连续数字视为长编号（豁免 14 位紧凑时间戳 yyyyMMddHHmmss）。 */
    private static final Pattern LONG_DIGITS = Pattern.compile(
            "(?<!\\d)(?!(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])(?:[01]\\d|2[0-3])[0-5]\\d[0-5]\\d(?!\\d))\\d{12,}");
    /** 中国大陆手机号（支持 +86 / 0086 前缀及空格、短横线、NBSP 分隔）。 */
    private static final Pattern MOBILE = Pattern.compile(
            "(?<!\\d)(?:(?:\\+?86|0086)[\\s\\-\\u00A0]?)?1[3-9]\\d[\\s\\-\\u00A0]?\\d{4}[\\s\\-\\u00A0]?\\d{4}(?!\\d)");
    /** 座机 / 400 / 800 客服电话。 */
    private static final Pattern LANDLINE = Pattern.compile(
            "(?<!\\d)(?:0\\d{2,3}[\\-\\s]\\d{7,8}|[48]00[\\-\\s]?\\d{3}[\\-\\s]?\\d{4})(?!\\d)");
    /** 银行卡号常见分组（Amex 4-6-5 / BIN 6+9~13 / 16–19 位 4 位分组，排除 14 位时间戳）。 */
    private static final Pattern CARD_LIKE = Pattern.compile(
            "(?<!\\d)(?:3[47]\\d{2}[ \\-\\u00A0]?\\d{6}[ \\-\\u00A0]?\\d{5}|\\d{6}[ \\-\\u00A0]\\d{9,13}|(?:\\d{4}[ \\-\\u00A0]?){4}\\d{1,3}|(?:\\d{4}[ \\-\\u00A0]?){3}\\d{4})(?!\\d)");
    /** 超长截断边界上残留的尾部片段（含空格分隔的半截卡号/单号）。 */
    private static final Pattern TRAILING_TOKEN = Pattern.compile(
            "[0-9A-Za-z\\-_]+(?:[ \\-\\u00A0]+[0-9A-Za-z\\-_]+)*$");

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
            out = LABELED_ADDRESS.matcher(out).replaceAll("$1[地址已脱敏]");
            out = LABELED_NAME.matcher(out).replaceAll("$1[姓名已脱敏]");
            out = LABELED_BALANCE.matcher(out).replaceAll("$1[余额已脱敏]");
            out = ID_CARD.matcher(out).replaceAll("[证件号已脱敏]");
            out = LONG_DIGITS.matcher(out).replaceAll("[长编号已脱敏]");
            out = LABELED_SHORT_SECRET.matcher(out).replaceAll("$1[短编号已脱敏]");
            out = LABELED_EXPIRY.matcher(out).replaceAll("$1[有效期已脱敏]");
            out = LABELED_CVV.matcher(out).replaceAll("$1[安全码已脱敏]");
            out = MOBILE.matcher(out).replaceAll("[手机号已脱敏]");
            out = LANDLINE.matcher(out).replaceAll("[手机号已脱敏]");
            out = CARD_LIKE.matcher(out).replaceAll("[卡号已脱敏]");
            return truncated ? out + "...[超长截断]" : out;
        } catch (Throwable ignored) {
            return "[脱敏异常已隐藏]";
        }
    }
}