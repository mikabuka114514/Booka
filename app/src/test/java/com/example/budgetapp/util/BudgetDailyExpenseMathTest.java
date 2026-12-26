package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.ExpenseDayAmount;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * P2-2 预算历史按自然日预聚合精度与边界测试（纯 JVM）。
 */
public class BudgetDailyExpenseMathTest {

    @Test
    public void dailyAggregationMatchesBruteForceDayScanExactly() {
        ZoneOffset zone = ZoneOffset.ofHours(8);
        LocalDate base = LocalDate.of(2026, 1, 28);
        List<ExpenseDayAmount> items = new ArrayList<>();
        // 构造跨月、跨零点边界的支出记录，按 date DESC 排列（与 DAO ORDER BY date DESC 一致）
        for (int dayOffset = 10; dayOffset >= 0; dayOffset--) {
            LocalDate d = base.plusDays(dayOffset);
            long nightMillis = d.atTime(LocalTime.of(23, 59, 59, 999_000_000)).toInstant(zone).toEpochMilli();
            long noonMillis = d.atTime(LocalTime.of(12, 0)).toInstant(zone).toEpochMilli();
            long morningMillis = d.atTime(LocalTime.of(0, 0)).toInstant(zone).toEpochMilli();
            items.add(new ExpenseDayAmount(nightMillis, 33.33));
            items.add(new ExpenseDayAmount(noonMillis, 12.01));
            items.add(new ExpenseDayAmount(morningMillis, 0.1));
        }

        Map<LocalDate, Double> map = BudgetDailyExpenseMath.sumExpenseByLocalDate(items, zone);

        for (int dayOffset = -1; dayOffset <= 11; dayOffset++) {
            LocalDate d = base.plusDays(dayOffset);
            long startOfDay = d.atStartOfDay(zone).toInstant().toEpochMilli();
            long endOfDay = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
            double brute = 0.0;
            for (ExpenseDayAmount it : items) {
                if (it.date >= startOfDay && it.date < endOfDay) brute += it.amount;
            }
            double aggregated = map.getOrDefault(d, 0.0);
            assertEquals("Exact double accumulation parity for " + d, brute, aggregated, 0.0);
        }

        // 仅覆盖有支出的 11 天
        assertEquals(11, map.size());
        assertTrue(BudgetDailyExpenseMath.sumExpenseByLocalDate(null, zone).isEmpty());
        assertTrue(BudgetDailyExpenseMath.sumExpenseByLocalDate(new ArrayList<>(), zone).isEmpty());
    }
}
