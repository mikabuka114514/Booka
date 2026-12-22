package com.example.budgetapp.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PP-OCRv6 / ML Kit 行级字段清洗。
 *
 * <p>只做确定性的 OCR 形近字、货币符号、时间分隔符修正，不改变金额与文字语义：</p>
 * <ul>
 *   <li>{@code ￥} → {@code ¥}，修复「已支付?30.00」这类 ¥ 被识别成问号的金额行；</li>
 *   <li>日期与时间之间漏掉的空格（{@code 2026-12-2113:30:22} → {@code 2026-12-21 13:30:22}）；</li>
 *   <li>底部截断导致的固定标签形近字（{@code 计入收古} → {@code 计入收支}）。</li>
 * </ul>
 */
public final class OcrFieldPostProcessor {
    private static final Pattern CURRENCY_QUESTION_AFTER_PREFIX =
            Pattern.compile("(?<=[付收款额账])[?？](?=\\d)");
    private static final Pattern CURRENCY_QUESTION_AT_START =
            Pattern.compile("^\\s*[?？]\\s*(?=\\d)");
    private static final Pattern COMPACT_DATETIME_DASH = Pattern.compile(
            "(\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2})(\\d{1,2}:\\d{2}(?::\\d{2})?)");
    private static final Pattern COMPACT_DATETIME_CN = Pattern.compile(
            "(\\d{4}年\\d{1,2}月\\d{1,2}日)(\\d{1,2}:\\d{2}(?::\\d{2})?)");
    private static final Pattern COMPACT_DATETIME_SHORT_CN = Pattern.compile(
            "(\\d{1,2}月\\d{1,2}日)(\\d{1,2}:\\d{2}(?::\\d{2})?)");
    private static final Pattern MULTI_SPACE = Pattern.compile("[ \\t\\u3000]+");

    private OcrFieldPostProcessor() {
    }

    /** 单行字段级清洗；null 返回空串。 */
    public static String normalizeLine(String raw) {
        if (raw == null) return "";
        String s = raw.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
        if (s.isEmpty()) return "";
        s = s.replace('￥', '¥');
        s = s.replace("计入收古", "计入收支");
        s = CURRENCY_QUESTION_AFTER_PREFIX.matcher(s).replaceAll("¥");
        s = CURRENCY_QUESTION_AT_START.matcher(s).replaceAll("¥");
        s = COMPACT_DATETIME_DASH.matcher(s).replaceAll("$1 $2");
        s = COMPACT_DATETIME_CN.matcher(s).replaceAll("$1 $2");
        s = COMPACT_DATETIME_SHORT_CN.matcher(s).replaceAll("$1 $2");
        s = MULTI_SPACE.matcher(s).replaceAll(" ").trim();
        return s;
    }

    /** 整页文本逐行清洗，保留换行顺序。 */
    public static String normalizeText(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        String[] lines = rawText.replace('\r', '\n').split("\n");
        List<String> out = new ArrayList<>(lines.length);
        for (String line : lines) {
            String cleaned = normalizeLine(line);
            if (!cleaned.isEmpty()) out.add(cleaned);
        }
        StringBuilder sb = new StringBuilder();
        for (String line : out) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }

    /** 判断一天中的时间是否被紧贴在日期后面（用于模板 ROI 二次识别的择优比较）。 */
    static boolean hasCompactDateTime(String text) {
        if (text == null || text.isEmpty()) return false;
        return COMPACT_DATETIME_DASH.matcher(text).find()
                || COMPACT_DATETIME_CN.matcher(text).find()
                || COMPACT_DATETIME_SHORT_CN.matcher(text).find();
    }

    /** 把日期时间之间的空格找回（供择优比较时判断新结果是否更规范）。 */
    static String findCompactDateTimeIssue(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = COMPACT_DATETIME_DASH.matcher(text);
        if (m.find()) return m.group();
        m = COMPACT_DATETIME_CN.matcher(text);
        if (m.find()) return m.group();
        m = COMPACT_DATETIME_SHORT_CN.matcher(text);
        if (m.find()) return m.group();
        return "";
    }
}