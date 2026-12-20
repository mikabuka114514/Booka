package com.example.budgetapp.ai

import com.example.budgetapp.miuix.budget.BudgetHeaderSummary
import com.example.budgetapp.miuix.budget.CategoryBudgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBudgetAdvisorTest {

    private fun sampleSummary(
        monthlyBudget: Double = 3000.0,
        actualExpense: Double = 1800.0,
        hasBudget: Boolean = true
    ) = BudgetHeaderSummary(
        monthlyBudget = monthlyBudget,
        actualExpense = actualExpense,
        monthRemaining = monthlyBudget - actualExpense,
        dailyAvailable = (monthlyBudget - actualExpense) / 10.0,
        hasBudget = hasBudget
    )

    private val sampleCategories = listOf(
        CategoryBudgetItem(name = "餐饮", limit = 1200f, spent = 1100.0),
        CategoryBudgetItem(name = "交通", limit = 400f, spent = 180.0)
    )

    @Test
    fun buildDataFingerprint_changesWhenBudgetOrSpendChanges() {
        val base = AiBudgetAdvisor.buildDataFingerprint("2026-12", sampleSummary(), sampleCategories)
        val same = AiBudgetAdvisor.buildDataFingerprint("2026-12", sampleSummary(), sampleCategories)
        val changed = AiBudgetAdvisor.buildDataFingerprint(
            "2026-12",
            sampleSummary(actualExpense = 2100.0),
            sampleCategories
        )
        assertEquals(base, same)
        assertNotEquals(base, changed)
    }

    @Test
    fun buildPromptPayload_includesSummaryAndCategories() {
        val payload = AiBudgetAdvisor.buildPromptPayload("2026-12", sampleSummary(), sampleCategories)
        assertTrue(payload.contains("预算月份：2026-12"))
        assertTrue(payload.contains("本月总预算：¥3000.00"))
        assertTrue(payload.contains("已支出：¥1800.00"))
        assertTrue(payload.contains("餐饮：已花 ¥1100.00 / 预算 ¥1200.00（92%）"))
        assertTrue(payload.contains("交通：已花 ¥180.00 / 预算 ¥400.00（45%）"))
    }
}
