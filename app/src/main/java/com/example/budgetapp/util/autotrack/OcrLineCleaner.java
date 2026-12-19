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

    /** OCR 误识别的 ¥：单独成行。出处：附件4 R3.1。 */
    private static final Pattern YEN_ALONE = Pattern.compile("^[Y羊半丫*＊]$");

    /** OCR 误识别的 ¥：位于数字前。出处：附件4 R3.1。 */
    private static final Pattern YEN_BEFORE_NUM = Pattern.compile("^[Y羊半丫*＊](?=\\s*-?\\d)");

    /** 纯金额行。出处：附件4 R3.1。 */
    private static final Pattern PURE_AMOUNT_LINE =
            Pattern.compile("^(\\d{1,3}(,\\d{3})+|\\d+)\\.\\d{2}$");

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
        String s = line;
        s = LEADING_NOISE.matcher(s).replaceAll("");
        s = TRAILING_NOISE.matcher(s).replaceAll("");
        s = CJK_COMMA.matcher(s).replaceAll(",");
        s = DIGIT_COLON.matcher(s).replaceAll(":");
        s = DIGIT_DOT.matcher(s).replaceAll(".");
        s = YEN_ALONE.matcher(s).replaceAll("¥");
        s = YEN_BEFORE_NUM.matcher(s).replaceAll("¥");
        return s.trim();
    }

    /**
     * 判断一行是否「纯金额行」，用于按行定位主金额。
     * 出处：附件4 R3.1。
     */
    public static boolean isPureAmountLine(String line) {
        return line != null && PURE_AMOUNT_LINE.matcher(line.trim()).matches();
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
