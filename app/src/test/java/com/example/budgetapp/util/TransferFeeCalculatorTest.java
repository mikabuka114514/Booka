package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TransferFeeCalculatorTest {

    @Test
    public void rateInBasisPointsComputesFee() {
        assertEquals(1.5, TransferFeeCalculator.feeFromRate(1000.0, 15.0), 0.001);
        assertEquals(15.0, TransferFeeCalculator.effectiveRateBps(1000.0, 1.5), 0.001);
    }

    @Test
    public void deductFromAmountMode() {
        TransferFeeCalculator.Result r = TransferFeeCalculator.compute(1000.0, 2.0, true);
        assertNull(r.error);
        assertEquals(2.0, r.fee, 0.001);
        assertEquals(998.0, r.actualReceived, 0.001);
        assertEquals(1000.0, r.totalOutflow, 0.001);
        assertEquals(20.0, r.effectiveRateBps, 0.001);
    }

    @Test
    public void separateExpenseMode() {
        TransferFeeCalculator.Result r = TransferFeeCalculator.compute(1000.0, 2.0, false);
        assertNull(r.error);
        assertEquals(1000.0, r.actualReceived, 0.001);
        assertEquals(1002.0, r.totalOutflow, 0.001);
    }

    @Test
    public void invalidFeeOrAmountRejected() {
        assertNotNull(TransferFeeCalculator.compute(0.0, 1.0, true).error);
        assertNotNull(TransferFeeCalculator.compute(100.0, -1.0, true).error);
        assertNotNull(TransferFeeCalculator.compute(100.0, 100.0, true).error);
        assertNull(TransferFeeCalculator.compute(100.0, 0.5, true).error);
        TransferFeeCalculator.Result tiny = TransferFeeCalculator.compute(0.5, 0.4, true);
        assertNull(tiny.error);
        assertEquals(0.1, tiny.actualReceived, 0.001);
    }
}
