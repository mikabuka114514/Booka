package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 自动记账识别词表的唯一事实来源（收支方向词）。
 *
 * <p>方向判定（{@link ParsedBill.Parser} 的金额上下文兜底、{@link BankDetailRules#directionFromTypeFields}）
 * 与统一管道的「回退含 contentDescription 行重解析」门控（{@link UnifiedPipelinePrefilter}）
 * 必须共用本类词表，不得在各自位置另写关键词白名单/正则——历史上招行交易详情页把
 * 「支出 / 收入」放在 Image 的 contentDescription 里（如 {@code D:【支出】}），
 * 仅 text 行解析拿不到方向，而门控只认金额/数字/单号线索，把回退直接跳过，最后落入看不到
 * contentDescription 的截屏 OCR 全部失败。</p>
 */
public final class BillVocabulary {

    /** 收入方向词（「交易类型 / 收支类型」字段值、行级方向标记通用）。 */
    public static final List<String> INCOME_DIRECTION_WORDS = Collections.unmodifiableList(
            Arrays.asList("收入", "收款", "入账", "转入"));

    /** 支出方向词（「交易类型 / 收支类型」字段值、行级方向标记通用）。 */
    public static final List<String> EXPENSE_DIRECTION_WORDS = Collections.unmodifiableList(
            Arrays.asList("支出", "付款", "消费", "实付", "应付", "转出", "出账"));

    /** 全部方向词（契约测试遍历用）。 */
    public static final List<String> DIRECTION_WORDS = Collections.unmodifiableList(union(
            INCOME_DIRECTION_WORDS, EXPENSE_DIRECTION_WORDS));

    /**
     * 金额同一行内可采信的收入词（收窄到「收入」：金额行里出现「收款方」等字段标签时不能判收入）。
     */
    public static final List<String> INLINE_INCOME_WORDS = Collections.singletonList("收入");

    /** 金额同一行内可采信的支出词。 */
    public static final List<String> INLINE_EXPENSE_WORDS = Collections.unmodifiableList(
            Arrays.asList("支出", "实付", "应付"));

    private BillVocabulary() {
    }

    /** 文本是否包含词表中任意一个词（null/空文本返回 false）。 */
    public static boolean containsAny(String text, List<String> words) {
        if (text == null || text.isEmpty() || words == null) return false;
        for (String w : words) {
            if (w != null && !w.isEmpty() && text.contains(w)) return true;
        }
        return false;
    }

    /**
     * 判断一整行（如金额相邻行、Image 的 contentDescription 行）是否就是一个方向标记。
     *
     * <p>先去掉常见包裹符号、空白、数字与 ASCII 前缀（如 {@code D:【支出】} → {@code 支出}），
     * 只有归一化后与方向词完全相等才算命中，避免「交易类型 支出」「支出明细」这类字段行误判。</p>
     *
     * @return 0 支出，1 收入，-1 未命中
     */
    public static int directionOfLine(String line) {
        String core = normalizeDirectionToken(line);
        if (core.isEmpty()) return -1;
        if (INCOME_DIRECTION_WORDS.contains(core)) return 1;
        if (EXPENSE_DIRECTION_WORDS.contains(core)) return 0;
        return -1;
    }

    /** 去掉方向标记行里的包裹符号、空白、数字与 ASCII 前缀（如 D:、C:、箭头等）。 */
    static String normalizeDirectionToken(String line) {
        if (line == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            boolean asciiLetter = (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z');
            if (asciiLetter || Character.isDigit(ch) || Character.isWhitespace(ch)) continue;
            if (isDecorationChar(ch)) continue;
            sb.append(ch);
        }
        return sb.toString();
    }

    private static boolean isDecorationChar(char ch) {
        return "【】[]（）()<>《》〈〉{}:：,，.。·•-—–_|/\\\"'“”‘’!！?？*#¥￥+=~`".indexOf(ch) >= 0;
    }

    private static List<String> union(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a.size() + b.size());
        for (String s : a) if (!out.contains(s)) out.add(s);
        for (String s : b) if (!out.contains(s)) out.add(s);
        return out;
    }
}