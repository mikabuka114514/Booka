package com.example.budgetapp.util;

/**
 * 优惠三字段（优惠前 / 优惠金额 / 优惠后）联动计算。
 *
 * <p>规则：任意填写其中两项自动推算第三项，金额按分（两位小数）四舍五入；</p>
 * <ul>
 *   <li>优惠前 ≥ 优惠后；</li>
 *   <li>优惠金额不能大于优惠前；</li>
 *   <li>启用优惠时优惠后金额必须大于 0。</li>
 * </ul>
 */
public final class DiscountCalculator {

    public static final int FIELD_ORIGINAL = 0;
    public static final int FIELD_DISCOUNT = 1;
    public static final int FIELD_FINAL = 2;

    public static final class Result {
        public final double originalAmount;
        public final double discountAmount;
        public final double finalAmount;
        /** 校验错误文案；null 表示合法。 */
        public final String error;

        Result(double originalAmount, double discountAmount, double finalAmount, String error) {
            this.originalAmount = originalAmount;
            this.discountAmount = discountAmount;
            this.finalAmount = finalAmount;
            this.error = error;
        }
    }

    private DiscountCalculator() {
    }

    public static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return 0.0;
        return Math.round(value * 100.0) / 100.0;
    }

    /**
     * 依据最后编辑的字段推算另外两项并校验。
     *
     * @param original 当前优惠前金额（未填按 0）
     * @param discount 当前优惠金额（未填按 0）
     * @param finalAmt 当前优惠后金额（未填按 0）
     * @param lastEdited {@link #FIELD_ORIGINAL} / {@link #FIELD_DISCOUNT} / {@link #FIELD_FINAL}
     */
    public static Result recalculate(double original, double discount, double finalAmt, int lastEdited) {
        double o = round2(original);
        double d = round2(discount);
        double f = round2(finalAmt);

        if (lastEdited == FIELD_ORIGINAL) {
            if (d > 0.0) {
                f = round2(o - d);
            } else if (f > 0.0) {
                d = round2(o - f);
            }
        } else if (lastEdited == FIELD_DISCOUNT) {
            if (o > 0.0) {
                f = round2(o - d);
            } else if (f > 0.0) {
                o = round2(f + d);
            }
        } else if (lastEdited == FIELD_FINAL) {
            if (o > 0.0) {
                d = round2(o - f);
            } else if (d > 0.0) {
                o = round2(f + d);
            }
        }

        String error = validate(o, d, f);
        return new Result(o, d, f, error);
    }

    /** 校验三项数值是否自洽。 */
    public static String validate(double original, double discount, double finalAmt) {
        if (original < 0.0 || discount < 0.0 || finalAmt < 0.0) {
            return "金额不能为负";
        }
        if (original > 0.0 && discount > original + 0.004) {
            return "优惠金额不能大于优惠前金额";
        }
        if (original > 0.0 && finalAmt > original + 0.004) {
            return "优惠后金额不能大于优惠前金额";
        }
        if (original > 0.0 && finalAmt <= 0.004) {
            return "优惠后金额须大于 0";
        }
        return null;
    }

    /**
     * 是否确实存在优惠：优惠前金额明显大于实付金额。
     */
    public static boolean hasDiscount(double paidAmount, double originalAmount) {
        return originalAmount > paidAmount + 0.004;
    }

    /**
     * 归一化写入 Transaction.originalAmount 的值：无优惠或数据异常时返回 0。
     */
    public static double normalizeOriginal(double paidAmount, double originalAmount) {
        double o = round2(originalAmount);
        double p = round2(paidAmount);
        if (p <= 0.0 || o <= p + 0.004) return 0.0;
        return o;
    }

    /** 依据优惠前与实付金额反推优惠金额（无优惠返回 0）。 */
    public static double discountOf(double paidAmount, double originalAmount) {
        if (!hasDiscount(paidAmount, originalAmount)) return 0.0;
        return round2(originalAmount - paidAmount);
    }
}
