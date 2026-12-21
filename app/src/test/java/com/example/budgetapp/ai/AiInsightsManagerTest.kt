package com.example.budgetapp.ai

import com.example.budgetapp.miuix.stats.StatsOverview
import com.example.budgetapp.miuix.stats.StatsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AiInsightsManagerTest {

    private fun sampleSnapshot(
        mode: Int = 2,
        date: LocalDate = LocalDate.of(2026, 12, 1),
        expense: Double = 2400.0,
        income: Double = 8000.0,
        expenseMomPct: Double? = 12.5
    ): StatsSnapshot = StatsSnapshot(
        mode = mode,
        periodDate = date,
        scopeStr = "2026年12月",
        overview = StatsOverview(
            expense = expense,
            income = income,
            balance = income - expense,
            dailyAvg = expense / 30.0,
            prevLabel = "上月",
            expenseMomPct = expenseMomPct,
            incomeMomPct = 0.0
        ),
        incomeSeries = emptyMap(),
        expenseSeries = emptyMap(),
        maxX = 31,
        xSuffix = "日",
        customXLabels = null,
        expensePieSlices = emptyList(),
        incomePieSlices = emptyList(),
        topExpenses = emptyList(),
        frequentPlaces = emptyList(),
        heatmapDailyExpenses = emptyMap(),
        heatmapActiveDays = 18,
        heatmapMaxDay = 300.0,
        timeSlots = emptyList(),
        peakTimeSlotIndex = -1,
        topExpenseCategories = listOf("餐饮" to 1200.0, "交通" to 400.0),
        totalExpense = expense,
        dailyAvgExpense = expense / 30.0,
        topIncomeCategories = listOf("工资" to income),
        totalIncome = income,
        overtime = null
    )

    @Test
    fun buildPeriodKey_matchesModeAndDate() {
        assertEquals("year_2026", AiInsightsManager.buildPeriodKey(sampleSnapshot(mode = 0)))
        assertEquals("quarter_2026_q4", AiInsightsManager.buildPeriodKey(sampleSnapshot(mode = 1)))
        assertEquals("month_2026-12", AiInsightsManager.buildPeriodKey(sampleSnapshot(mode = 2)))
        assertEquals("week_2026-11-30", AiInsightsManager.buildPeriodKey(sampleSnapshot(mode = 3)))
    }

    @Test
    fun buildPeriodKey_weekUsesMondayAsStableKey() {
        val monday = LocalDate.of(2026, 11, 30)
        val sunday = LocalDate.of(2026, 12, 6)
        assertEquals("week_2026-11-30", AiInsightsManager.buildPeriodKey(sampleSnapshot(mode = 3, date = monday)))
        assertEquals("week_2026-11-30", AiInsightsManager.buildPeriodKey(sampleSnapshot(mode = 3, date = sunday)))
    }

    @Test
    fun buildDataFingerprint_changesWhenAmountsChange() {
        val base = AiInsightsManager.buildDataFingerprint(sampleSnapshot(expense = 2400.0))
        val same = AiInsightsManager.buildDataFingerprint(sampleSnapshot(expense = 2400.0))
        val changed = AiInsightsManager.buildDataFingerprint(sampleSnapshot(expense = 2500.0))
        assertEquals(base, same)
        assertNotEquals(base, changed)
    }

    @Test
    fun buildPromptPayload_containsOnlyAggregatedMetrics() {
        val payload = AiInsightsManager.buildPromptPayload(sampleSnapshot())
        assertTrue(payload.contains("统计周期：2026年12月"))
        assertTrue(payload.contains("总支出：¥2400.00"))
        assertTrue(payload.contains("总收入：¥8000.00"))
        assertTrue(payload.contains("结余：¥5600.00"))
        assertTrue(payload.contains("支出较上月：+12.5%"))
        assertTrue(payload.contains("餐饮 ¥1200.00(50%)"))
        assertTrue(payload.contains("消费活跃天数：18天"))
        assertFalse(payload.contains("单号"))
    }
}
