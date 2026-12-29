package com.example.budgetapp.util.autotrack;

import java.util.regex.Pattern;

/**
 * 支付宝转账方向 OCR 补签：无障碍节点缺失方向词时，
 * 依据 OCR 文本里的强方向短语为 ParsedBill 补全收支方向。
 *
 * <p>只处理 type 未知（-1）的账单，不覆盖解析器已确定的类型；
 * 同时出现支出与收入方向词时放弃补签，避免误判。</p>
 */
public final class AlipayTransferOcrRules {

    private static final Pattern EXPENSE_SIGN = Pattern.compile(
            "(扣款成功|扣款|支付成功|付款成功|已付款|已支付|转出成功|转出|消费|支出)");
    private static final Pattern INCOME_SIGN = Pattern.compile(
            "(提现成功|提现|返现|返利|收款成功|已收款|转入成功|转入|收入)");

    private AlipayTransferOcrRules() {
    }

    /**
     * 依据 OCR 原文为方向未知的账单补签 type。
     *
     * @return 是否发生了补签
     */
    public static boolean applyDirectionSign(ParsedBill bill, String rawText) {
        if (bill == null || rawText == null || rawText.trim().isEmpty()) return false;
        if (bill.type != -1) return false;
        boolean expense = EXPENSE_SIGN.matcher(rawText).find();
        boolean income = INCOME_SIGN.matcher(rawText).find();
        if (expense == income) return false; // 都没命中或同时命中，保持未知
        bill.type = income ? 1 : 0;
        return true;
    }

    /** 页面文本是否需要等待 OCR 补签方向（缺少明确方向词）。 */
    public static boolean needsDirectionSign(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return true;
        boolean expense = EXPENSE_SIGN.matcher(rawText).find();
        boolean income = INCOME_SIGN.matcher(rawText).find();
        return !expense && !income;
    }
}
