package com.example.budgetapp.ai

import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.CategoryRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase23AiEnginesTest {

    private fun tx(id: Int, date: Long, amount: Double, remark: String, category: String = "其他"): Transaction {
        return Transaction().apply {
            this.id = id
            this.date = date
            this.amount = amount
            this.type = 0
            this.remark = remark
            this.category = category
        }
    }

    @Test
    fun reimbursementCandidateFinder_detectsKeywordsAndSkipsClaimed() {
        val list = listOf(
            tx(1, 1000L, 120.0, "滴滴打车去机场", "交通"),
            tx(2, 2000L, 35.0, "午饭快餐", "餐饮"),
            tx(3, 3000L, 300.0, "出差酒店住宿", "差旅").apply { reimbursedAmount = 300.0 }
        )
        val found = ReimbursementCandidateFinder.findCandidates(list)
        assertEquals(1, found.size)
        assertEquals(1, found.first().transaction.id)
    }

    @Test
    fun ruleOptimizer_detectsDuplicateAndOverlap() {
        val rules = listOf(
            CategoryRule("美团", "餐饮", "", 0),
            CategoryRule("美团", "外卖", "", 0),
            CategoryRule("美团打车", "交通", "", 0),
            CategoryRule("旧规则", "购物", "", 0).apply { isEnabled = false }
        )
        val issues = RuleOptimizer.analyze(rules)
        assertTrue(issues.any { it.type == RuleOptimizer.IssueType.DISABLED_RULE })
        assertTrue(issues.any { it.type == RuleOptimizer.IssueType.DUPLICATE_KEYWORD })
        assertTrue(issues.any { it.type == RuleOptimizer.IssueType.OVERLAPPING_KEYWORD })
    }

    @Test
    fun semanticDuplicateMatcher_matchesSimilarMerchantSameAmount() {
        val baseTime = 1_700_000_000_000L
        val incoming = listOf(tx(1, baseTime, 38.0, "美团-麦当劳"))
        val existing = listOf(tx(2, baseTime + 60_000L, 38.0, "麦当劳餐厅"))
        val matches = SemanticDuplicateMatcher.findPotentialDuplicates(incoming, existing)
        assertEquals(1, matches.size)
        assertTrue(matches.first().similarity >= 0.45)
    }

    @Test
    fun semanticDuplicateMatcher_confirmBannerMatchesSimilarOrTimeClose() {
        val baseTime = 1_700_000_000_000L
        val existing = listOf(
            tx(10, baseTime - 3 * 60 * 60 * 1000L, 38.0, "麦当劳餐厅", "餐饮"),
            tx(11, baseTime - 5 * 60 * 1000L, 18.0, "", "饮品")
        )
        val merchantMatch = SemanticDuplicateMatcher.findBestSimilarForConfirm(
            type = 0,
            amount = 38.0,
            dateMs = baseTime,
            note = "美团-麦当劳",
            remark = "",
            existing = existing
        )
        assertNotNull(merchantMatch)
        assertEquals(10, merchantMatch!!.existing.id)

        val timeCloseMatch = SemanticDuplicateMatcher.findBestSimilarForConfirm(
            type = 0,
            amount = 18.0,
            dateMs = baseTime,
            note = "星巴克",
            remark = "",
            existing = existing
        )
        assertNotNull(timeCloseMatch)
        assertEquals(11, timeCloseMatch!!.existing.id)

        val noMatch = SemanticDuplicateMatcher.findBestSimilarForConfirm(
            type = 0,
            amount = 99.0,
            dateMs = baseTime,
            note = "麦当劳",
            remark = "",
            existing = existing
        )
        assertNull(noMatch)
    }

    @Test
    fun ledgerQueryIntent_parsesValidJson() {
        val raw = """好的，查询条件如下：
            {"startDate":"2026-11-01","endDate":"2026-11-30","type":"expense","category":"餐饮","keyword":"外卖","aggregate":"sum"}
        """
        val intent = LedgerQueryIntent.parseJson(raw)
        assertNotNull(intent)
        assertEquals("2026-11-01", intent!!.startDate)
        assertEquals("2026-11-30", intent.endDate)
        assertEquals(0, intent.type)
        assertEquals("餐饮", intent.category)
        assertEquals("外卖", intent.keyword)
        assertEquals(LedgerQueryIntent.Aggregate.SUM, intent.aggregate)
    }
}
