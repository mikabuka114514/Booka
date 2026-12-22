package com.example.budgetapp.util

import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionDedupEngineTest {

    private fun tx(
        id: Int,
        type: Int = 0,
        amount: Double = 28.5,
        date: Long = 1_700_000_000_000L,
        category: String = "餐饮",
        subCategory: String = "",
        remark: String = "",
        note: String = "",
        tags: String = "",
        assetId: Int = 0
    ): Transaction {
        return Transaction().apply {
            this.id = id
            this.type = type
            this.amount = amount
            this.date = date
            this.category = category
            this.subCategory = subCategory
            this.remark = remark
            this.note = note
            this.tags = tags
            this.assetId = assetId
        }
    }

    @Test
    fun findDuplicateGroups_groupsSameTypeAmountWithinWindow() {
        val base = 1_700_000_000_000L
        val list = listOf(
            tx(id = 1, amount = 35.0, date = base, category = "其他"),
            tx(id = 2, amount = 35.0, date = base + 60_000L, category = "餐饮", subCategory = "午餐", remark = "黄焖鸡米饭"),
            tx(id = 3, amount = 35.0, date = base + 30 * 60_000L, category = "餐饮"),
            tx(id = 4, amount = 12.0, date = base + 30_000L, category = "餐饮")
        )

        val groups = TransactionDedupEngine.findDuplicateGroups(list, windowMillis = 5L * 60_000L)
        assertEquals(1, groups.size)
        assertEquals(2, groups[0].transactions.size)
        assertEquals(2, groups[0].recommendedKeepId)
    }

    @Test
    fun mergeCandidateInto_fillsGenericCategoryAndLongerRemark() {
        val existing = tx(id = 1, category = "其他", subCategory = "", remark = "咖啡", assetId = 0)
        val candidate = tx(id = 2, category = "餐饮", subCategory = "咖啡饮品", remark = "瑞幸咖啡-生椰拿铁大杯", assetId = 3)

        val changed = TransactionDedupEngine.mergeCandidateInto(existing, candidate)
        assertTrue(changed)
        assertEquals("餐饮", existing.category)
        assertEquals("咖啡饮品", existing.subCategory)
        assertEquals("瑞幸咖啡-生椰拿铁大杯", existing.remark)
        assertEquals(3, existing.assetId)
    }

    @Test
    fun isBetterText_ignoresBackgroundSuffix() {
        assertFalse(TransactionDedupEngine.isBetterText("瑞幸咖啡", "瑞幸咖啡(后台)"))
        assertTrue(TransactionDedupEngine.isBetterText("咖啡", "瑞幸咖啡-生椰拿铁"))
    }
}
