package com.example.budgetapp.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 转账 / 还款优惠（立减金）抵扣后不能 0 元入账的回归测试。
 */
public class TransferDiscountRulesTest {

    @Test
    public void noDiscountIsValid() {
        assertTrue(TransferDiscountRules.canApplyDiscount(10d, 0d));
    }

    @Test
    public void partialDiscountIsValid() {
        assertTrue(TransferDiscountRules.canApplyDiscount(10d, 9.99d));
        assertTrue(TransferDiscountRules.canApplyDiscount(0.02d, 0.01d));
    }

    @Test
    public void discountEqualToAmountIsRejected() {
        assertFalse("立减金减到 0 块时不能 0 元入账",
                TransferDiscountRules.canApplyDiscount(10d, 10d));
        assertFalse(TransferDiscountRules.canApplyDiscount(0.01d, 0.01d));
    }

    @Test
    public void discountGreaterThanAmountIsRejected() {
        assertFalse(TransferDiscountRules.canApplyDiscount(10d, 10.01d));
    }

    @Test
    public void subCentDiscountCannotZeroOutPayment() {
        assertFalse(TransferDiscountRules.canApplyDiscount(10d, 9.999d));
    }

    @Test
    public void invalidAmountOrDiscountIsRejected() {
        assertFalse(TransferDiscountRules.canApplyDiscount(0d, 0d));
        assertFalse(TransferDiscountRules.canApplyDiscount(-1d, 0d));
        assertFalse(TransferDiscountRules.canApplyDiscount(10d, -1d));
        assertFalse(TransferDiscountRules.canApplyDiscount(Double.NaN, 0d));
        assertFalse(TransferDiscountRules.canApplyDiscount(10d, Double.NaN));
        assertFalse(TransferDiscountRules.canApplyDiscount(Double.POSITIVE_INFINITY, 0d));
    }
}