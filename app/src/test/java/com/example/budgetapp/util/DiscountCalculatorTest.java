package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DiscountCalculatorTest {

    @Test
    public void originalAndDiscountComputeFinal() {
        DiscountCalculator.Result r = DiscountCalculator.recalculate(100.0, 20.0, 0.0,
                DiscountCalculator.FIELD_ORIGINAL);
        assertNull(r.error);
        assertEquals(100.0, r.originalAmount, 0.001);
        assertEquals(20.0, r.discountAmount, 0.001);
        assertEquals(80.0, r.finalAmount, 0.001);
    }

    @Test
    public void originalAndFinalComputeDiscount() {
        DiscountCalculator.Result r = DiscountCalculator.recalculate(88.8, 0.0, 66.6,
                DiscountCalculator.FIELD_FINAL);
        assertNull(r.error);
        assertEquals(22.2, r.discountAmount, 0.001);
    }

    @Test
    public void discountAndFinalComputeOriginal() {
        DiscountCalculator.Result r = DiscountCalculator.recalculate(0.0, 15.0, 85.0,
                DiscountCalculator.FIELD_DISCOUNT);
        assertNull(r.error);
        assertEquals(100.0, r.originalAmount, 0.001);
    }

    @Test
    public void finalNotGreaterThanZeroRejected() {
        DiscountCalculator.Result r = DiscountCalculator.recalculate(100.0, 100.0, 0.0,
                DiscountCalculator.FIELD_ORIGINAL);
        assertNotNull(r.error);
    }

    @Test
    public void discountGreaterThanOriginalRejected() {
        assertNotNull(DiscountCalculator.validate(50.0, 60.0, 0.0));
        assertNotNull(DiscountCalculator.validate(50.0, 0.0, 60.0));
        assertNotNull(DiscountCalculator.validate(-1.0, 0.0, 10.0));
    }

    @Test
    public void normalizeOriginalDropsInvalidDiscount() {
        assertEquals(0.0, DiscountCalculator.normalizeOriginal(100.0, 0.0), 0.001);
        assertEquals(0.0, DiscountCalculator.normalizeOriginal(100.0, 99.99), 0.001);
        assertEquals(120.0, DiscountCalculator.normalizeOriginal(100.0, 120.0), 0.001);
        assertTrue(DiscountCalculator.hasDiscount(100.0, 120.0));
        assertFalse(DiscountCalculator.hasDiscount(100.0, 100.004));
        assertEquals(20.0, DiscountCalculator.discountOf(100.0, 120.0), 0.001);
    }
}
