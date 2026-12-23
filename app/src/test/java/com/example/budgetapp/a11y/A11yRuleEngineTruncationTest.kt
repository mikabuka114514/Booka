package com.example.budgetapp.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class A11yRuleEngineTruncationTest {

    @Test
    fun truncatedSnapshotCannotProduceRuleMatch() {
        val snapshot = A11yNodeSnapshot(
            packageName = "com.example.payment",
            appName = "测试支付",
            nodes = listOf(
                CapturedNode(
                    index = 0,
                    depth = 0,
                    viewId = "",
                    text = "支付成功",
                    desc = "",
                    className = "TextView"
                ),
                CapturedNode(
                    index = 1,
                    depth = 1,
                    viewId = "",
                    text = "￥12.00",
                    desc = "",
                    className = "TextView"
                )
            ),
            truncated = true
        )
        val rule = A11yRule(
            packageName = "com.example.payment",
            mustContainTexts = listOf("支付成功")
        )

        val result = A11yRuleEngine.testSingleRule(snapshot, rule)
        assertFalse(result.matched)
        assertNotNull(result.reason)

        assertFalse(A11yRuleEngine.matchAndExtract(snapshot, listOf(rule)) != null)
    }
}
