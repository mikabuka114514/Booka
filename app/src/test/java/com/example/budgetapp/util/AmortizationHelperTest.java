package com.example.budgetapp.util;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class AmortizationHelperTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    private Transaction makeExpense(int id, double amount, int amortizeMonths, LocalDate date) {
        Transaction tx = new Transaction();
        tx.id = id;
        tx.type = 0;
        tx.category = "数码";
        tx.amount = amount;
        tx.amortizeMonths = amortizeMonths;
        tx.isSettled = true;
        tx.date = LocalDateTime.of(date.getYear(), date.getMonthValue(), date.getDayOfMonth(), 12, 0)
                .atZone(UTC)
                .toInstant()
                .toEpochMilli();
        return tx;
    }

    @Test
    public void weekModeReturnsRawUnchanged() {
        Transaction amortized = makeExpense(1, 300.0, 3, LocalDate.of(2026, 11, 10));
        List<Transaction> raw = Collections.singletonList(amortized);
        List<Transaction> result = AmortizationHelper.applyAmortizationView(
                raw, raw, 2, LocalDate.of(2026, 11, 10), UTC
        );
        assertSame(raw, result);
    }

    @Test
    public void monthViewSplitsAmountAndPreservesExcludeFlags() {
        Transaction amortized = makeExpense(10, 100.0, 3, LocalDate.of(2026, 11, 30));
        amortized.excludeFromStats = true;
        amortized.excludeFromBudget = true;
        Transaction normal = makeExpense(11, 50.0, 0, LocalDate.of(2026, 11, 5));

        List<Transaction> nov = AmortizationHelper.applyAmortizationView(
                Arrays.asList(amortized, normal),
                Collections.singletonList(amortized),
                1,
                LocalDate.of(2026, 11, 1),
                UTC
        );
        assertEquals(2, nov.size());
        Transaction novInstallment = nov.get(1);
        assertEquals(33.33, novInstallment.amount, 0.0001);
        assertTrue(novInstallment.excludeFromStats);
        assertTrue(novInstallment.excludeFromBudget);

        // 次年 1 月（跨年最后一期补足尾差：100.00 - 33.33 * 2 = 33.34）
        List<Transaction> jan = AmortizationHelper.applyAmortizationView(
                Collections.emptyList(),
                Collections.singletonList(amortized),
                1,
                LocalDate.of(2027, 1, 1),
                UTC
        );
        assertEquals(1, jan.size());
        assertEquals(33.34, jan.get(0).amount, 0.0001);
        assertEquals(0.0, jan.get(0).reimbursedAmount, 0.0001);
    }

    @Test
    public void yearViewAggregatesOnlyMatchingYearAndDeductsReimbursement() {
        Transaction amortized = makeExpense(20, 1200.0, 4, LocalDate.of(2026, 11, 15));
        amortized.reimbursedAmount = 200.0; // net 1000.0 -> 250.0/month

        List<Transaction> year2026 = AmortizationHelper.applyAmortizationView(
                Collections.singletonList(amortized),
                Collections.singletonList(amortized),
                0,
                LocalDate.of(2026, 1, 1),
                UTC
        );
        assertEquals(2, year2026.size());
        double sum2026 = year2026.get(0).amount + year2026.get(1).amount;
        assertEquals(500.0, sum2026, 0.0001);

        List<Transaction> year2027 = AmortizationHelper.applyAmortizationView(
                Collections.emptyList(),
                Collections.singletonList(amortized),
                0,
                LocalDate.of(2027, 1, 1),
                UTC
        );
        assertEquals(2, year2027.size());
        double sum2027 = year2027.get(0).amount + year2027.get(1).amount;
        assertEquals(500.0, sum2027, 0.0001);
    }

    @Test
    public void tinyAmountSkipsZeroInstallmentsAndKeepsTotalExact() {
        Transaction tiny = makeExpense(30, 0.02, 3, LocalDate.of(2026, 11, 15));

        List<Transaction> nov = AmortizationHelper.applyAmortizationView(
                Collections.singletonList(tiny),
                Collections.singletonList(tiny),
                1,
                LocalDate.of(2026, 11, 1),
                UTC
        );
        List<Transaction> dec = AmortizationHelper.applyAmortizationView(
                Collections.emptyList(),
                Collections.singletonList(tiny),
                1,
                LocalDate.of(2026, 12, 1),
                UTC
        );
        List<Transaction> jan = AmortizationHelper.applyAmortizationView(
                Collections.emptyList(),
                Collections.singletonList(tiny),
                1,
                LocalDate.of(2027, 1, 1),
                UTC
        );
        assertEquals(0, nov.size());
        assertEquals(0, dec.size());
        assertEquals(1, jan.size());
        assertEquals(0.02, jan.get(0).amount, 0.0001);

        List<Transaction> year2026 = AmortizationHelper.applyAmortizationView(
                Collections.singletonList(tiny),
                Collections.singletonList(tiny),
                0,
                LocalDate.of(2026, 1, 1),
                UTC
        );
        List<Transaction> year2027 = AmortizationHelper.applyAmortizationView(
                Collections.emptyList(),
                Collections.singletonList(tiny),
                0,
                LocalDate.of(2027, 1, 1),
                UTC
        );
        assertEquals(0, year2026.size());
        assertEquals(1, year2027.size());
        assertEquals(0.02, year2027.get(0).amount, 0.0001);
    }

    @Test
    public void shouldShowAmortizeToggleToastHidesInWeekMode() {
        assertTrue(com.example.budgetapp.miuix.stats.MiuixStatsPageKt.shouldShowAmortizeToggleToast(0));
        assertTrue(com.example.budgetapp.miuix.stats.MiuixStatsPageKt.shouldShowAmortizeToggleToast(1));
        org.junit.Assert.assertFalse(
                com.example.budgetapp.miuix.stats.MiuixStatsPageKt.shouldShowAmortizeToggleToast(2)
        );
    }
}
