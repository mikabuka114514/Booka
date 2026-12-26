package com.example.budgetapp.miuix.record;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

/**
 * P2-2 首页订阅窗口收窄（anchorMonth ±2 月网格）对当前查看月份完整覆盖的边界测试（纯 JVM）。
 */
public class RecordPrefetchWindowTest {

    private static LocalDate weekStart(LocalDate d) {
        // CalendarPager.kt 中 weekStart(month.atDay(1)) 对齐周一（dayOfWeek.value - 1）
        return d.minusDays(d.getDayOfWeek().getValue() - 1L);
    }

    private static LocalDate monthGridStart(YearMonth month) {
        return weekStart(month.atDay(1));
    }

    private static int monthRows(YearMonth month) {
        return (month.atDay(1).getDayOfWeek().getValue() - 1 + month.lengthOfMonth() + 6) / 7;
    }

    @Test
    public void narrowedWindowCoversEntireViewedMonthForAllAnchorOffsetsInRange() {
        for (int year = 2024; year <= 2028; year++) {
            for (int m = 1; m <= 12; m++) {
                YearMonth anchor = YearMonth.of(year, m);
                LocalDate firstDay = monthGridStart(anchor.minusMonths(2));
                YearMonth plusTwo = anchor.plusMonths(2);
                LocalDate endDay = monthGridStart(plusTwo).plusWeeks(monthRows(plusTwo));

                for (long offset = -2; offset <= 2; offset++) {
                    YearMonth viewed = anchor.plusMonths(offset);
                    assertTrue("ChronoUnit between must be within ±2 to keep anchor",
                            Math.abs(ChronoUnit.MONTHS.between(anchor, viewed)) <= 2);
                    LocalDate viewedStart = viewed.atDay(1);
                    LocalDate viewedEnd = viewed.atEndOfMonth();
                    assertTrue("firstDay must precede month start for " + viewed + " anchor " + anchor,
                            !firstDay.isAfter(viewedStart));
                    assertTrue("endDay (exclusive) must be after month last day for " + viewed + " anchor " + anchor,
                            endDay.isAfter(viewedEnd));
                }
            }
        }
    }
}
