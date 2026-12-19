package com.example.budgetapp.util.statement;

import java.util.Locale;

/**
 * 通用账单 CSV 行的收支方向判定（纯 Java，可 JVM 单测）。
 *
 * <p>规则：类型列关键词优先；类型列缺失或无法识别时按带符号金额兜底——负数为支出、正数为收入；
 * 金额为 0 或方向仍不明返回 -1。绝不把未知方向默认成支出。</p>
 */
public final class GenericRowTypeResolver {

    private GenericRowTypeResolver() {
    }

    public static int resolve(String typeCell, double signedAmount) {
        if (typeCell != null) {
            String s = typeCell.trim();
            if (!s.isEmpty()) {
                String lower = s.toLowerCase(Locale.ROOT);
                if (s.contains("支出退款")) return 0;
                if (s.contains("收入退款")) return 1;
                if (s.contains("转账") || s.contains("余额变更") || s.contains("余额调整")
                        || s.contains("转入") || s.contains("转出") || s.contains("还款")
                        || s.contains("不计收支") || s.contains("中性") || lower.contains("transfer")) {
                    return 2;
                }
                if (s.contains("支出") || lower.contains("expense") || lower.equals("debit") || lower.equals("out")) return 0;
                if (s.contains("收入") || s.contains("入账") || s.contains("收款")
                        || lower.contains("income") || lower.equals("credit") || lower.equals("in")) return 1;
            }
        }
        if (signedAmount < 0) return 0;
        if (signedAmount > 0) return 1;
        return -1;
    }
}