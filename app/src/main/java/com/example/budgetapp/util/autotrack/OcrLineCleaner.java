package com.example.budgetapp.util.autotrack;

import java.util.regex.Pattern;

/**
 * OCR 文本行清洗。
 *
 * <p>正则与形近字表逐字抄录自附件4 base4_report.md R3.1，
 * 出处：{@code com.wangc.bill.auto.ocr.l} 静态初始化 {@code <clinit>()V}。</p>
 */
public final class OcrLineCleaner {

    /** 行首噪声。出处：附件4 R3.1。 */
    private static final Pattern LEADING_NOISE =
            Pattern.compile("^[\\s|｜丨·•<＜>＞《》〈〉‹›「」【】]+");

    /** 行尾噪声。出处：附件4 R3.1。 */
    private static final Pattern TRAILING_NOISE =
            Pattern.compile("[\\s|｜丨·•>＞》〉›」】]+$");

    /** 中文旁逗号归一。出处：附件4 R3.1。 */
    private static final Pattern CJK_COMMA =
            Pattern.compile("(?<=[\\u4e00-\\u9fa5]),|,(?=[\\u4e00-\\u9fa5])");

    /** 数字间冒号归一。出处：附件4 R3.1。 */
    private static final Pattern DIGIT_COLON = Pattern.compile("(?<=\\d)[：:](?=\\d)");

    /** 数字间句点归一。出处：附件4 R3.1。 */
    private static final Pattern DIGIT_DOT = Pattern.compile("(?<=\\d)[．。](?=\\d)");

    /** OCR 误识别的 ¥：单独成行（不再把掩码符号 * 改写为 ¥）。出处：附件4 R3.1。 */
    private static final Pattern YEN_ALONE = Pattern.compile("^[Y羊半丫]$");

    /** OCR 误识别的 ¥：位于数字前（不再把 *123.00 改写为 ¥123.00）。出处：附件4 R3.1。 */
    private static final Pattern YEN_BEFORE_NUM = Pattern.compile("^[Y羊半丫](?=\\s*[-−+]?\\d)");

    /** 长单号 / 流水号噪点（16 位以上 hex，或 20 位以上纯字母数字）。 */
    private static final Pattern NOISE_HEX_ID =
            Pattern.compile("^(?=[0-9a-fA-F]*\\d)[0-9a-fA-F]{16,}$");
    private static final Pattern NOISE_ALNUM_ID =
            Pattern.compile("^(?=[0-9a-zA-Z]*\\d)[0-9a-zA-Z]{20,}$");

    /** 纯金额行。出处：附件4 R3.1。 */
    private static final Pattern PURE_AMOUNT_LINE =
            Pattern.compile("^(\\d{1,3}(,\\d{3})+|\\d+)\\.\\d{2}$");

    private static final Pattern AMOUNT_CONFUSABLE_BODY =
            Pattern.compile("^[0-9OoDlI|Ss.,\\s]+$");

    private OcrLineCleaner() {
    }

    /**
     * 清洗单行文本（OCR 与无障碍节点文本共用）。
     *
     * <p>处理顺序：行首噪声 → 行尾噪声 → 中文旁逗号 → 数字间冒号 → 数字间句点
     * → ¥ 形近字纠错 → 首尾空白。</p>
     *
     * <p>注意：不再做「形近字对里把第二个字替换为空格」的处理。那份形近字表里的
     * 第二个字（信/文/什/切/己/季/颜/洋/壮…）大量是「微信」「文字」「什么」「自己」
     * 等高频正常用字，无条件抹掉会把正常文本破坏成「微 」「 字」「自 」，比 OCR 误识更糟。</p>
     */
    public static String cleanLine(String line) {
        if (line == null || line.isEmpty()) return "";
        String s = LEADING_NOISE.matcher(line).replaceAll("");
        s = TRAILING_NOISE.matcher(s).replaceAll("");
        if (s.indexOf(':') >= 0 || s.indexOf('：') >= 0) s = DIGIT_COLON.matcher(s).replaceAll(":");
        if (s.indexOf('．') >= 0 || s.indexOf('。') >= 0) s = DIGIT_DOT.matcher(s).replaceAll(".");
        if (!s.isEmpty()) {
            char first = s.charAt(0);
            if (first == 'Y' || first == '羊' || first == '半' || first == '丫') {
                s = YEN_ALONE.matcher(s).replaceAll("¥");
                s = YEN_BEFORE_NUM.matcher(s).replaceAll("¥");
            }
        }
        return s.trim();
    }

    /**
     * 仅针对「纯金额 / 疑似金额」文本做形近字归一（避免误伤中文正常用字）。
     * 例如：{@code ¥1O.50} → {@code ¥10.50}，{@code l2.00} → {@code 12.00}。
     */
    public static String normalizeAmountConfusables(String line) {
        if (line == null || line.isEmpty()) return "";
        String s = cleanLine(line);
        if (s.isEmpty()) return "";
        String body = s;
        String prefix = "";
        int prefixEnd = 0;
        while (prefixEnd < s.length()) {
            char c = s.charAt(prefixEnd);
            if (c == '¥' || c == '￥' || c == '-' || c == '−' || c == '+' || c == '＋' || Character.isWhitespace(c)) {
                prefixEnd++;
            } else {
                break;
            }
        }
        if (prefixEnd > 0) {
            prefix = s.substring(0, prefixEnd).replace('−', '-').replace('＋', '+');
            body = s.substring(prefixEnd).trim();
        }
        // 只在整段字符都属于「数字/小数点/逗号/常见形近字」时才替换，确保不破坏普通文字
        if (!AMOUNT_CONFUSABLE_BODY.matcher(body).matches()) {
            return s;
        }
        String normalized = body
                .replace('O', '0')
                .replace('o', '0')
                .replace('D', '0')
                .replace('l', '1')
                .replace('I', '1')
                .replace('|', '1')
                .replace('S', '5')
                .replace('s', '5');
        return prefix + normalized;
    }

    /**
     * 判断一行是否为长订单号/流水号等噪点串（仅筛选纯 hex/字母数字，不影响中文商户名）。
     * 要求串内至少含一位数字，避免把长英文商户名/备注（纯字母）误判为单号。
     */
    public static boolean isNoiseId(String line) {
        if (line == null) return true;
        String s = line.trim();
        if (s.isEmpty()) return true;
        return NOISE_HEX_ID.matcher(s).matches() || NOISE_ALNUM_ID.matcher(s).matches();
    }

    /**
     * 判断一行是否为支付结果页里的营销活动/待领券广告行（如「1.12元 碰一下支付红包 仅限今日碰一下支付可用 已领取」）。
     * 采用窄特征组合匹配，避免误伤真实的微信/支付宝收发红包。
     */
    public static boolean isPromoCouponLine(String line) {
        if (line == null || line.isEmpty()) return false;
        String s = line.trim();
        if (s.contains("碰一下支付红包")) return true;
        boolean hasPromoRedPacket = s.contains("支付红包");
        if (hasPromoRedPacket && (s.contains("仅限") || s.contains("可用")
                || s.contains("已领取") || s.contains("立即领")
                || s.contains("去使用") || s.contains("去兑换"))) {
            return true;
        }
        return false;
    }

    /**
     * 判断一行是否「纯金额行」，用于按行定位主金额。
     * 出处：附件4 R3.1。
     */
    public static boolean isPureAmountLine(String line) {
        return line != null && PURE_AMOUNT_LINE.matcher(normalizeAmountConfusables(line)).matches();
    }

    /**
     * 批量清洗文本行。
     */
    public static String[] cleanLines(String[] lines) {
        if (lines == null) return new String[0];
        String[] out = new String[lines.length];
        for (int i = 0; i < lines.length; i++) {
            out[i] = cleanLine(lines[i]);
        }
        return out;
    }
}
