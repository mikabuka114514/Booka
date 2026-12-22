package com.example.budgetapp.assets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AssetReminderRulesTest {
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private AssetAccount account(int id, String name, double amount, int type, String symbol) {
        AssetAccount a = new AssetAccount(name, amount, type);
        a.id = id;
        a.currencySymbol = symbol;
        return a;
    }

    private AssetAccount deposit(int id, String name, double principal, double expectedReturn, LocalDate depositDay, int months) {
        AssetAccount a = account(id, name, principal, 3, "¥");
        a.isFixedTerm = true;
        a.depositDate = depositDay.atStartOfDay(ZONE).toInstant().toEpochMilli();
        a.durationMonths = months;
        a.expectedReturn = expectedReturn;
        return a;
    }

    @Test
    public void lowBalanceOnlyChecksAssetAccountsOfSameCurrencyBelowThreshold() {
        AssetAccount lowCny = account(3, "零钱", 100.0, 0, "¥");
        AssetAccount lowerCny = account(2, "饭卡", 20.0, 0, "￥");
        AssetAccount atThreshold = account(4, "余额刚好", 500.0, 0, "¥");
        AssetAccount usd = account(5, "美元账户", 10.0, 0, "$");
        AssetAccount liability = account(6, "信用卡", 100.0, 1, "¥");
        AssetAccount deposit = account(7, "理财", 100.0, 3, "¥");

        List<AssetAccount> result = AssetReminderRules.findLowBalanceAccounts(
                Arrays.asList(lowCny, lowerCny, atThreshold, usd, liability, deposit),
                500.0,
                "¥"
        );

        assertEquals(2, result.size());
        assertEquals(2, result.get(0).id);
        assertEquals(3, result.get(1).id);
    }

    @Test
    public void lowBalanceReturnsEmptyWhenThresholdInvalid() {
        AssetAccount low = account(1, "微信", 10.0, 0, "¥");
        assertTrue(AssetReminderRules.findLowBalanceAccounts(Collections.singletonList(low), 0.0, "¥").isEmpty());
        assertTrue(AssetReminderRules.findLowBalanceAccounts(null, 500.0, "¥").isEmpty());
    }

    @Test
    public void expiringDepositsWindowIncludesTodayAndWindowEndAndSkipsSettled() {
        LocalDate today = LocalDate.of(2026, 7, 1);
        // 到期 2026-07-01（今天，0 天）
        AssetAccount dueToday = deposit(1, "今日到期", 1000, 1010, LocalDate.of(2026, 1, 1), 6);
        // 到期 2026-07-04（3 天后，窗口末尾）
        AssetAccount inWindow = deposit(2, "三天后", 2000, 2020, LocalDate.of(2026, 1, 4), 6);
        // 到期 2026-07-05（4 天后，超出默认窗口）
        AssetAccount tooFar = deposit(3, "四天后", 2000, 2020, LocalDate.of(2026, 1, 5), 6);
        // 到期 2026-06-30（已过期）
        AssetAccount past = deposit(4, "已过期", 2000, 2020, LocalDate.of(2025, 12, 30), 6);
        // 已结息（余额已达 expectedReturn）
        AssetAccount settled = deposit(5, "已结息", 1010, 1010, LocalDate.of(2026, 1, 1), 6);
        // 活期理财
        AssetAccount current = account(6, "活期", 500, 3, "¥");
        current.isFixedTerm = false;

        List<AssetReminderRules.ExpiryAlert> result = AssetReminderRules.findExpiringDeposits(
                Arrays.asList(tooFar, inWindow, past, dueToday, settled, current),
                today,
                3
        );

        assertEquals(2, result.size());
        assertEquals(1, result.get(0).account.id);
        assertEquals(0L, result.get(0).daysLeft);
        assertEquals(LocalDate.of(2026, 7, 1), result.get(0).maturityDate);
        assertEquals(2, result.get(1).account.id);
        assertEquals(3L, result.get(1).daysLeft);
        assertEquals(LocalDate.of(2026, 7, 4), result.get(1).maturityDate);
    }

    @Test
    public void expiryCountdownTextAndCurrencyNormalization() {
        assertEquals("今日到期", AssetReminderRules.expiryCountdownText(0));
        assertEquals("明天到期", AssetReminderRules.expiryCountdownText(1));
        assertEquals("3 天后到期", AssetReminderRules.expiryCountdownText(3));
        assertEquals("¥", AssetReminderRules.normalizeCurrencySymbol(null));
        assertEquals("¥", AssetReminderRules.normalizeCurrencySymbol(" ￥ "));
        assertEquals("$", AssetReminderRules.normalizeCurrencySymbol("$"));
    }
}