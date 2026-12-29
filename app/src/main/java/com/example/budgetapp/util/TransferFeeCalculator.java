package com.example.budgetapp.util;

/**
 * 转账手续费计算：支持固定金额 / 费率（万分比）两种输入与试算，
 * 以及「从转账金额中扣除」与「手续费另记转出账户支出」两种模式。
 */
public final class TransferFeeCalculator {

    /** 费率单位：万分比（1‱ = 0.01%）。 */
    public static final double RATE_UNIT = 10000.0;

    public static final class Result {
        public final double fee;
        public final double actualReceived;
        public final double totalOutflow;
        /** 等效费率（万分比）。 */
        public final double effectiveRateBps;
        /** 错误信息；null 表示合法。 */
        public final String error;

        Result(double fee, double actualReceived, double totalOutflow,
               double effectiveRateBps, String error) {
            this.fee = fee;
            this.actualReceived = actualReceived;
            this.totalOutflow = totalOutflow;
            this.effectiveRateBps = effectiveRateBps;
            this.error = error;
        }
    }

    private TransferFeeCalculator() {
    }

    public static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return 0.0;
        return Math.round(value * 100.0) / 100.0;
    }

    /** 按万分比费率计算手续费（四舍五入到分）。 */
    public static double feeFromRate(double amount, double rateBps) {
        if (amount <= 0.0 || rateBps <= 0.0) return 0.0;
        return round2(amount * rateBps / RATE_UNIT);
    }

    /** 由手续费金额反算等效费率（万分比）。 */
    public static double effectiveRateBps(double amount, double fee) {
        if (amount <= 0.0 || fee <= 0.0) return 0.0;
        return round2(fee / amount * RATE_UNIT);
    }

    /**
     * 试算转账结果。
     *
     * @param amount               转账金额
     * @param fee                  手续费（>= 0）
     * @param deductFromAmount     true = 手续费从转账金额中扣除（转入实到 amount - fee）；false = 手续费另记支出，转入全额到账
     */
    public static Result compute(double amount, double fee, boolean deductFromAmount) {
        double a = round2(amount);
        double f = round2(fee);
        if (a <= 0.0) {
            return new Result(f, 0.0, 0.0, 0.0, "请输入有效的转账金额");
        }
        if (f < 0.0) {
            return new Result(f, 0.0, 0.0, 0.0, "手续费必须是有效的非负金额");
        }
        if (deductFromAmount) {
            if (f >= a - 0.004) {
                return new Result(f, 0.0, 0.0, 0.0, "手续费需小于转账金额");
            }
            double received = round2(a - f);
            if (received < 0.01) {
                return new Result(f, received, a, 0.0, "扣除手续费后金额不足0.01元");
            }
            return new Result(f, received, a, effectiveRateBps(a, f), null);
        } else {
            double received = a;
            double outflow = round2(a + f);
            return new Result(f, received, outflow, effectiveRateBps(a, f), null);
        }
    }
}
