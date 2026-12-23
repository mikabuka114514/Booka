package com.example.budgetapp.util;

/**
 * 资产转移（转账 / 还款）优惠金额校验规则。
 *
 * <p>立减金等优惠抵扣后实际扣款金额必须大于 0，不能出现 0 元入账：
 * 优惠金额达到或超过转账金额时一律拒绝，而不是生成一笔 0 元或负数的账单。</p>
 */
public final class TransferDiscountRules {

    private TransferDiscountRules() {
    }

    /**
     * 金额转为分（四舍五入），用于按分比较，避免浮点边界（如 9.999 元优惠）漏判。
     */
    public static long toCents(double amount) {
        return Math.round(amount * 100d);
    }

    /**
     * 优惠金额是否可用于这笔转账：转账金额有效、优惠金额为非负数，
     * 且按分比较后优惠金额严格小于转账金额（抵扣后实付至少 0.01 元）。
     */
    public static boolean canApplyDiscount(double amount, double discount) {
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0d) return false;
        if (Double.isNaN(discount) || Double.isInfinite(discount) || discount < 0d) return false;
        long amountCents = toCents(amount);
        long discountCents = toCents(discount);
        return amountCents > 0L && discountCents < amountCents;
    }
}