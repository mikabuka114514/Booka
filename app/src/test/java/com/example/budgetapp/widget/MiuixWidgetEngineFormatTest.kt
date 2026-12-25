package com.example.budgetapp.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class MiuixWidgetEngineFormatTest {

    @Test
    fun compactMoneyFormattingBoundaries() {
        assertEquals("¥0.00", MiuixWidgetEngine.formatCompact("¥", 0.0))
        assertEquals("¥12.35", MiuixWidgetEngine.formatCompact("¥", 12.345))
        assertEquals("-¥50.00", MiuixWidgetEngine.formatCompact("¥", -50.0))
        assertEquals("¥1500", MiuixWidgetEngine.formatCompact("¥", 1500.0))
        assertEquals("¥1.23万", MiuixWidgetEngine.formatCompact("¥", 12345.0))
        assertEquals("¥15.0万", MiuixWidgetEngine.formatCompact("¥", 150000.0))
        assertEquals("50.00", MiuixWidgetEngine.formatCompact("", 50.0))
    }

    @Test
    fun signedExpenseIncomeBalanceFormatting() {
        assertEquals("¥0.00", MiuixWidgetEngine.formatExpenseSigned("¥", 0.0))
        assertEquals("-¥12.50", MiuixWidgetEngine.formatExpenseSigned("¥", 12.5))
        assertEquals("¥0.00", MiuixWidgetEngine.formatIncomeSigned("¥", 0.0))
        assertEquals("+¥100.00", MiuixWidgetEngine.formatIncomeSigned("¥", 100.0))
        assertEquals("+¥80.00", MiuixWidgetEngine.formatBalanceSigned("¥", 80.0))
        assertEquals("-¥20.00", MiuixWidgetEngine.formatBalanceSigned("¥", -20.0))
        assertEquals("¥0.00", MiuixWidgetEngine.formatBalanceSigned("¥", 0.0))
    }
}
