package com.example.budgetapp.miuix.record

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordHeatmapTest {
    private fun totals(income: Double, expense: Double): RecordCalendarTotals {
        val totals = RecordCalendarTotals()
        if (income > 0) {
            totals.add(Transaction().apply {
                type = 1
                category = "工资"
                amount = income
                isSettled = true
            }, 0.0)
        }
        if (expense > 0) {
            totals.add(Transaction().apply {
                type = 0
                category = "餐饮"
                amount = expense
                isSettled = true
            }, 0.0)
        }
        return totals
    }

    @Test
    fun metricValueSwitchesBetweenBalanceIncomeAndExpense() {
        val t = totals(income = 120.0, expense = 45.0)
        assertEquals(75.0, recordHeatmapValue(t, RecordHeatmapPrefs.METRIC_BALANCE), 0.001)
        assertEquals(120.0, recordHeatmapValue(t, RecordHeatmapPrefs.METRIC_INCOME), 0.001)
        assertEquals(45.0, recordHeatmapValue(t, RecordHeatmapPrefs.METRIC_EXPENSE), 0.001)

        val loss = totals(income = 10.0, expense = 66.19)
        assertEquals(-56.19, recordHeatmapValue(loss, RecordHeatmapPrefs.METRIC_BALANCE), 0.001)
        assertEquals(56.19, recordHeatmapMagnitude(loss, RecordHeatmapPrefs.METRIC_BALANCE), 0.001)
    }

    @Test
    fun nearZeroAndMissingSummariesProduceNoHeat() {
        assertEquals(0.0, recordHeatmapValue(null, RecordHeatmapPrefs.METRIC_BALANCE), 0.0)
        assertEquals(0.0, recordHeatmapValue(RecordCalendarTotals(), RecordHeatmapPrefs.METRIC_EXPENSE), 0.0)
        assertEquals(0f, recordHeatmapAlpha(0.0, 100.0), 0f)
        assertEquals(0f, recordHeatmapAlpha(10.0, 0.0), 0f)
    }

    @Test
    fun heatAlphaGrowsWithMagnitudeAndStaysWithinBounds() {
        val low = recordHeatmapAlpha(0.15, 66.19)
        val mid = recordHeatmapAlpha(20.49, 66.19)
        val max = recordHeatmapAlpha(66.19, 66.19)
        assertTrue(low > 0.10f)
        assertTrue(mid > low)
        assertTrue(max > mid)
        assertTrue(max <= 0.40f)
        assertEquals(0.40f, max, 0.0001f)
        // 超过当月最大值时透明度仍被限制在上限
        assertEquals(max, recordHeatmapAlpha(9999.0, 66.19), 0.0001f)
    }

    @Test
    fun dayAmountFormattingMatchesCalendarCellStyle() {
        assertEquals("-66.19", formatRecordDayAmount(66.19, '-'))
        assertEquals("+0.02", formatRecordDayAmount(0.02, '+'))
        assertEquals("+104.27", formatRecordDayAmount(104.27, '+'))
        assertEquals("+999.99", formatRecordDayAmount(999.99, '+'))
        assertEquals("-1234", formatRecordDayAmount(1234.56, '-'))
        assertEquals("+1000", formatRecordDayAmount(1000.0, '+'))
    }

    @Test
    fun metricLabelsMatchSelectorOrder() {
        assertEquals("结余", RecordHeatmapPrefs.label(RecordHeatmapPrefs.METRIC_BALANCE))
        assertEquals("收入", RecordHeatmapPrefs.label(RecordHeatmapPrefs.METRIC_INCOME))
        assertEquals("支出", RecordHeatmapPrefs.label(RecordHeatmapPrefs.METRIC_EXPENSE))
        assertEquals("结余", RecordHeatmapPrefs.label(9))
    }
}