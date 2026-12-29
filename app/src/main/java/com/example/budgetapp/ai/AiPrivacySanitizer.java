package com.example.budgetapp.ai;

import android.text.TextUtils;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 全局 AI 隐私脱敏与账单文本清洗工具类。
 * 所有发送到云端 AI 模型的用户文本、账单备注、查账上下文与迁移样本均须经过本类脱敏，
 * 避免手机号、身份证号、银行卡号、邮箱及敏感收款人姓名随请求外泄。
 */
public final class AiPrivacySanitizer {

    // 11 位中国大陆手机号（支持 +86/0086 及空格、短横线、NBSP）
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?<!\\d)(?:(?:\\+?86|0086)[\\s\\-\\u00A0]?)?1[3-9]\\d[\\s\\-\\u00A0]?\\d{4}[\\s\\-\\u00A0]?\\d{4}(?!\\d)");
    // 座机 / 400 / 800 客服电话
    private static final Pattern LANDLINE_PATTERN = Pattern.compile(
            "(?<!\\d)(?:0\\d{2,3}[\\-\\s]\\d{7,8}|[48]00[\\-\\s]?\\d{3}[\\-\\s]?\\d{4})(?!\\d)");

    // 18 位中国大陆身份证号（支持空格/短横线分段）
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<!\\d)[1-9]\\d{5}(?:[ \\-\\u00A0]?)(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])(?:[ \\-\\u00A0]?)\\d{3}[\\dXx](?!\\d)"
    );

    // 银行卡号（Amex 4-6-5 / BIN 6+9~13 / 16–19 位 4 位分组或连续数字，排除 14 位时间戳）
    private static final Pattern BANK_CARD_PATTERN = Pattern.compile(
            "(?<!\\d)(?:3[47]\\d{2}[ \\-\\u00A0]?\\d{6}[ \\-\\u00A0]?\\d{5}|\\d{6}[ \\-\\u00A0]\\d{9,13}|(?:\\d{4}[ \\-\\u00A0]?){4}\\d{1,3}|(?:\\d{4}[ \\-\\u00A0]?){3}\\d{4}|\\d{16,19})(?!\\d)");

    // 12 位及以上长交易/提现/商户单号（豁免 14 位紧凑时间戳 yyyyMMddHHmmss）
    private static final Pattern ORDER_NO_PATTERN = Pattern.compile(
            "(?<!\\d)(?!(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])(?:[01]\\d|2[0-3])[0-5]\\d[0-5]\\d(?!\\d))\\d{12,}(?!\\d)");

    // 带标签订单号 / 流水号 / 验证码 / 密码 / 口令（4–64 位，覆盖字母前缀与连字符）
    private static final Pattern LABELED_SECRET_PATTERN = Pattern.compile(
            "(?i)((?:交易订单号|商家订单号|商户单号|付款单号|订单编号|订单号|交易单号|业务流水号|交易流水号|流水号|回单号|参考号|交易号|凭证号|授权码|银行卡号|卡号|支付密码|动态密码|动态口令|安全码|验证码|校验码|密码|口令|OTP|PIN)\\s*[:：]?\\s*)"
                    + "([A-Za-z0-9\\-_]{4,64})(?![A-Za-z0-9\\-_])");

    private static final Pattern LABELED_CVV_PATTERN = Pattern.compile(
            "(?i)((?:CVV2?|CVC)\\s*[:：]?\\s*)\\d{3,4}(?!\\d)");

    private static final Pattern LABELED_EXPIRY_PATTERN = Pattern.compile(
            "(?i)((?:卡有效期|有效期|expiry|exp)\\s*[:：]?\\s*)(\\d{2}[/\\-]\\d{2,4}|\\d{4})(?!\\d)");

    private static final Pattern LABELED_NAME_PATTERN = Pattern.compile(
            "((?:付款人|姓名|户名|联系人|转账给)\\s*[:：]?\\s*)([\\u4e00-\\u9fa5·]{2,4})");

    private static final Pattern LABELED_BALANCE_PATTERN = Pattern.compile(
            "((?:可用余额|账户余额|当前余额|剩余额度|余额)\\s*[:：]?\\s*)[¥￥]?\\s*\\d{1,12}(?:,\\d{3})*(?:\\.\\d{1,2})?");

    private static final Pattern LABELED_ADDRESS_PATTERN = Pattern.compile(
            "((?:收货地址|联系地址|家庭住址|住址|地址)\\s*[:：]\\s*)[^\\s,，。；;]{4,60}");

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "(?i)(?<![0-9a-f])[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?![0-9a-f])");

    // 常见电子邮箱
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"
    );

    // 转账抓屏模式："待邱培轩13670358139确认收款" / "待张三确认收款"
    private static final Pattern WAIT_RECEIVE_PATTERN = Pattern.compile("待[^\\s,，。；;]{1,24}?确认收款");

    // 括号内脱敏人名后缀："(**侠)"、"（**运）"
    private static final Pattern MASKED_PERSON_SUFFIX = Pattern.compile("[\\(（]\\*{1,4}[^)）]{0,8}[\\)）]");

    // 记录标识前置时间戳："12-13 14:41 塔斯汀中国汉堡"
    private static final Pattern NOTE_TIMESTAMP_PREFIX = Pattern.compile("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*");

    // AA 转入备注："AA·烧鹅·打车（总金额 10.7）"
    private static final Pattern AA_REMARK_PATTERN = Pattern.compile(
            "^AA·[^·]+·(.+?)(?:[（(]总金额[^)）]*[)）])?$"
    );

    private AiPrivacySanitizer() {
    }

    /**
     * 对即将发往云端 AI 的任意文本执行隐私脱敏。
     * 保留金额、日期、商户名与分类语义，仅替换敏感个人身份信息（PII）。
     */
    public static String sanitizeForCloudAi(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String result = input;
        result = WAIT_RECEIVE_PATTERN.matcher(result).replaceAll("个人转账");
        result = UUID_PATTERN.matcher(result).replaceAll("[UUID]");
        result = EMAIL_PATTERN.matcher(result).replaceAll("[EMAIL]");
        result = LABELED_ADDRESS_PATTERN.matcher(result).replaceAll("$1[ADDRESS]");
        result = LABELED_NAME_PATTERN.matcher(result).replaceAll("$1[NAME]");
        result = LABELED_BALANCE_PATTERN.matcher(result).replaceAll("$1[BALANCE]");
        result = ID_CARD_PATTERN.matcher(result).replaceAll("[ID]");
        result = ORDER_NO_PATTERN.matcher(result).replaceAll("[ORDER_NO]");
        result = LABELED_SECRET_PATTERN.matcher(result).replaceAll("$1[SECRET]");
        result = LABELED_EXPIRY_PATTERN.matcher(result).replaceAll("$1[EXPIRY]");
        result = LABELED_CVV_PATTERN.matcher(result).replaceAll("$1[CVV]");
        result = BANK_CARD_PATTERN.matcher(result).replaceAll("[CARD]");
        result = PHONE_PATTERN.matcher(result).replaceAll("[PHONE]");
        result = LANDLINE_PATTERN.matcher(result).replaceAll("[PHONE]");
        result = MASKED_PERSON_SUFFIX.matcher(result).replaceAll("");
        return result.trim();
    }

    /**
     * 判断文本是否为无实际语义的自动/手动占位符。
     */
    public static boolean isPlaceholderText(String text) {
        if (text == null) return true;
        String t = text.trim().toLowerCase(Locale.ROOT);
        return t.isEmpty()
                || "auto".equals(t)
                || "manual".equals(t)
                || "shortcut".equals(t)
                || "自动".equals(t)
                || "手动".equals(t);
    }

    /**
     * 从账单的 remark（备注）与 note（记录标识）中提取干净、已脱敏的商户/消费核心词。
     * 若两者均为占位符或空，则返回空字符串。
     */
    public static String extractCleanMerchantText(String remark, String note) {
        String candidate = "";
        if (!isPlaceholderText(remark)) {
            candidate = remark.trim();
        } else if (!TextUtils.isEmpty(note)) {
            String stripped = NOTE_TIMESTAMP_PREFIX.matcher(note.trim()).replaceFirst("").trim();
            if (!isPlaceholderText(stripped)) {
                candidate = stripped;
            }
        }
        if (candidate.isEmpty()) {
            return "";
        }

        Matcher aaMatcher = AA_REMARK_PATTERN.matcher(candidate);
        if (aaMatcher.matches()) {
            String core = aaMatcher.group(1);
            if (!TextUtils.isEmpty(core)) {
                candidate = core.trim();
            }
        }

        String sanitized = sanitizeForCloudAi(candidate);
        return isPlaceholderText(sanitized) ? "" : sanitized;
    }
}
