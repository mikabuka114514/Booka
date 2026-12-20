package com.example.budgetapp.ai

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringExpenseDetectorTest {

    private val dayMs = 24L * 60L * 60L * 1000L

    private fun tx(daysAgo: Long, amount: Double, remark: String, category: String = "娱乐"): Transaction {
        return Transaction().apply {
            this.date = 1_700_000_000_000L - daysAgo * dayMs
            this.amount = amount
            this.type = 0
            this.remark = remark
            this.category = category
            this.excludeFromStats = false
        }
    }

    @Test
    fun detect_findsMonthlyAndFiltersExisting() {
        val list = listOf(
            tx(60, 15.0, "网易云音乐会员"),
            tx(30, 15.0, "网易云音乐会员"),
            tx(0, 18.0, "网易云音乐会员"), // 涨价
            tx(60, 25.0, "哔哩哔哩大会员"),
            tx(30, 25.0, "哔哩哔哩大会员"),
            tx(5, 35.0, "麦当劳午餐"),
            tx(2, 42.0, "麦当劳午餐")
        )
        val candidates = RecurringExpenseDetector.detect(
            transactions = list,
            existingAutoRenewalNames = setOf("哔哩哔哩大会员")
        )
        assertEquals(1, candidates.size)
        val c = candidates.first()
        assertEquals("网易云音乐会员", c.merchant)
        assertEquals(RecurringExpenseDetector.BillingCycle.MONTHLY, c.cycle)
        assertEquals(3, c.count)
        assertTrue(c.priceIncreased)
    }

    @Test
    fun detect_ignoresNonRecurringOrVolatileAmounts() {
        val list = listOf(
            tx(60, 100.0, "超市购物"),
            tx(30, 250.0, "超市购物"), // 金额波动过大
            tx(10, 50.0, "咖啡"),
            tx(5, 50.0, "咖啡") // 间隔不在周期窗口内
        )
        assertTrue(RecurringExpenseDetector.detect(list).isEmpty())
    }
}
