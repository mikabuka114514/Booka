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
        assetId: Int = 0,
        ledgerId: Long = 1L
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
            this.ledgerId = ledgerId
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

    @Test
    fun normalizeAndFormatScanWindow_handlesPresetsAndCustomValues() {
        assertEquals(
            TransactionDedupEngine.WINDOW_SAME_DAY,
            TransactionDedupEngine.normalizeScanWindowMillis(TransactionDedupEngine.WINDOW_SAME_DAY)
        )
        assertEquals(
            TransactionDedupEngine.DEFAULT_SCAN_WINDOW_MILLIS,
            TransactionDedupEngine.normalizeScanWindowMillis(0L)
        )
        assertEquals(
            TransactionDedupEngine.MIN_CUSTOM_SCAN_WINDOW_MILLIS,
            TransactionDedupEngine.normalizeScanWindowMillis(10_000L)
        )
        assertEquals(
            TransactionDedupEngine.MAX_CUSTOM_SCAN_WINDOW_MILLIS,
            TransactionDedupEngine.normalizeScanWindowMillis(90L * 24L * 60L * 60_000L)
        )

        assertEquals("同一天", TransactionDedupEngine.formatScanWindowLabel(TransactionDedupEngine.WINDOW_SAME_DAY))
        assertEquals("15 分钟", TransactionDedupEngine.formatScanWindowLabel(15L * 60_000L))
        assertEquals("2 小时", TransactionDedupEngine.formatScanWindowLabel(2L * 60L * 60_000L))
        assertEquals("1 小时 30 分钟", TransactionDedupEngine.formatScanWindowLabel(90L * 60_000L))
        assertEquals("3 天", TransactionDedupEngine.formatScanWindowLabel(3L * 24L * 60L * 60_000L))
    }

    @Test
    fun isExactDuplicateGroup_distinguishesSameBusinessContentFromOrdinarySimilar() {
        val base = 1_700_000_000_000L
        val exact = tx(
            id = 1, amount = 30.0, date = base, category = "餐饮", subCategory = "午餐",
            remark = "黄焖鸡米饭", note = "美团", assetId = 2
        )
        val exactCopy = tx(
            id = 2, amount = 30.0, date = base + 20_000L, category = "餐饮", subCategory = "午餐",
            remark = "黄焖鸡米饭", note = "美团", assetId = 2
        )
        val normalSimilar = tx(
            id = 3, amount = 30.0, date = base + 40_000L, category = "其他", assetId = 2
        )
        val otherAccount = tx(id = 4, amount = 30.0, date = base + 10_000L, category = "餐饮",
            subCategory = "午餐", remark = "黄焖鸡米饭", note = "美团", assetId = 5)

        val exactGroup = TransactionDedupEngine.DuplicateGroup(
            "exact", 0, 30.0, listOf(exact, exactCopy), 1
        )
        val normalGroup = TransactionDedupEngine.DuplicateGroup(
            "normal", 0, 30.0, listOf(exact, normalSimilar), 1
        )
        val accountGroup = TransactionDedupEngine.DuplicateGroup(
            "account", 0, 30.0, listOf(exact, otherAccount), 1
        )

        assertTrue(TransactionDedupEngine.isExactDuplicateGroup(exactGroup))
        assertFalse(TransactionDedupEngine.isExactDuplicateGroup(normalGroup))
        assertFalse(TransactionDedupEngine.isExactDuplicateGroup(accountGroup))
    }

    @Test
    fun findDuplicateGroups_supportsCustomScanWindow() {
        val base = 1_700_000_000_000L
        val list = listOf(
            tx(id = 1, amount = 48.0, date = base, category = "餐饮"),
            tx(id = 2, amount = 48.0, date = base + 45 * 60_000L, category = "餐饮", remark = "外卖")
        )

        assertTrue(TransactionDedupEngine.findDuplicateGroups(list, windowMillis = 30L * 60_000L).isEmpty())
        val groups = TransactionDedupEngine.findDuplicateGroups(list, windowMillis = 60L * 60_000L)
        assertEquals(1, groups.size)
        assertEquals(2, groups[0].recommendedKeepId)
    }
}
