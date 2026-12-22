package com.example.budgetapp.assets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;

public class FixedDepositSettlementTest {
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private AssetAccount deposit(long depositDateEpochDay, int durationMonths, double principal, double expectedReturn) {
        AssetAccount a = new AssetAccount("三年定期", principal, 3);
        a.id = 9;
        a.isFixedTerm = true;
        a.depositDate = depositDateEpochDay <= 0 ? 0 : LocalDate.ofEpochDay(depositDateEpochDay).atStartOfDay(ZONE).toInstant().toEpochMilli();
        a.durationMonths = durationMonths;
        a.expectedReturn = expectedReturn;
        return a;
    }

    @Test public void maturityDateIsDepositLocalDatePlusMonths() {
        AssetAccount a = deposit(LocalDate.of(2026, 1, 31).toEpochDay(), 1, 1000, 1010);
        assertEquals(LocalDate.of(2026, 2, 28), FixedDepositSettlement.maturityDate(a));
        assertEquals(10.0, FixedDepositSettlement.interestOf(a), 0.0001);
        assertTrue(FixedDepositSettlement.isEligible(a));
    }

    @Test public void dueStartsOnMaturityDay() {
        AssetAccount a = deposit(LocalDate.of(2026, 1, 15).toEpochDay(), 3, 1000, 1015);
        LocalDate maturity = LocalDate.of(2026, 4, 15);
        assertEquals(maturity, FixedDepositSettlement.maturityDate(a));
        assertFalse(FixedDepositSettlement.isDue(a, maturity.minusDays(1)));
        assertTrue(FixedDepositSettlement.isDue(a, maturity));
        assertTrue(FixedDepositSettlement.isDue(a, maturity.plusDays(30)));
    }

    @Test public void requiresFixedTermFlagAndDuration() {
        AssetAccount current = deposit(LocalDate.of(2026, 1, 1).toEpochDay(), 3, 1000, 1010);
        current.isFixedTerm = false;
        assertFalse(FixedDepositSettlement.isEligible(current));
        assertNull(FixedDepositSettlement.maturityDate(deposit(0, 3, 1000, 1010)));
        assertFalse(FixedDepositSettlement.isEligible(deposit(LocalDate.of(2026, 1, 1).toEpochDay(), 0, 1000, 1010)));
    }

    @Test public void alreadySettledWhenBalanceReachedExpectedReturn() {
        AssetAccount a = deposit(LocalDate.of(2026, 1, 1).toEpochDay(), 3, 1000, 1012.5);
        assertFalse(FixedDepositSettlement.isAlreadySettled(a));
        a.amount = 1012.5;
        assertTrue(FixedDepositSettlement.isAlreadySettled(a));
        assertEquals(0.0, FixedDepositSettlement.interestOf(a), 0.0001);
        assertEquals(1012.5, FixedDepositSettlement.settledBalance(a), 0.0001);
    }

    @Test public void buildsInterestIncomeWithExplicitStatsPolicy() {
        AssetAccount a = deposit(LocalDate.of(2026, 1, 1).toEpochDay(), 6, 1000, 1018);
        Transaction tx = FixedDepositSettlement.buildInterestTransaction(a, 1700000000000L, 7L);
        assertEquals(1, tx.type);
        assertEquals(FixedDepositSettlement.INTEREST_CATEGORY, tx.category);
        assertEquals(FixedDepositSettlement.INTEREST_SUBCATEGORY, tx.subCategory);
        assertEquals(18.0, tx.amount, 0.0001);
        assertEquals(9, tx.assetId);
        assertEquals(7L, tx.ledgerId);
        assertEquals("¥", tx.currencySymbol);
        assertTrue(tx.isSettled);
        // 口径：不占消费预算，但利息是真实收入，计入收支统计。
        assertTrue(tx.excludeFromBudget);
        assertFalse(tx.excludeFromStats);
        assertEquals("定期存款到期结息 · 三年定期 · 到期 2026-07-01", tx.note);
        assertNotNull(tx.remark);
    }

    @Test public void settlementNoteChangesWithMaturityDateForRenewal() {
        AssetAccount a = deposit(LocalDate.of(2026, 1, 1).toEpochDay(), 3, 1000, 1010);
        String first = FixedDepositSettlement.settlementNote(a);
        a.depositDate = LocalDate.of(2026, 4, 1).atStartOfDay(ZONE).toInstant().toEpochMilli();
        String second = FixedDepositSettlement.settlementNote(a);
        assertFalse(first.equals(second));
        assertTrue(second.endsWith("到期 2026-07-01"));
    }
}