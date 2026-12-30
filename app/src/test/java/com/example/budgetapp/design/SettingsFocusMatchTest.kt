package com.example.budgetapp.design

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFocusMatchTest {

    @Test
    fun matchesExactAndNormalizedTitles() {
        val exact = SettingsFocusState(key = "纯本地模式 本地", title = "纯本地模式")
        assertTrue(matchesSettingsFocusTitle("纯本地模式", exact))
        assertFalse(matchesSettingsFocusTitle("数据备份与恢复", exact))

        val spaced = SettingsFocusState(key = "允许 AI 修改账单 mcp", title = "允许 AI 修改账单")
        assertTrue(matchesSettingsFocusTitle("允许AI修改账单", spaced))
        assertFalse(matchesSettingsFocusTitle("MCP 服务", spaced))
    }

    @Test
    fun avoidsShortAndUnrelatedFalseMatches() {
        val group = SettingsFocusState(key = "外观与显示 显示", title = "外观与显示")
        assertFalse(matchesSettingsFocusTitle("显示已核对徽章", group))
        assertFalse(matchesSettingsFocusTitle("", group))

        val shortRow = SettingsFocusState(key = "日志 排查", title = "日志")
        assertTrue(matchesSettingsFocusTitle("日志", shortRow))
        assertFalse(matchesSettingsFocusTitle("自动记账日志", shortRow))
    }

    @Test
    fun supportsKeyFallbackWhenTitleOmitted() {
        val legacy = SettingsFocusState(key = "记住上次付款人 自动带出", title = null)
        assertTrue(matchesSettingsFocusTitle("记住上次付款人", legacy))
        assertFalse(matchesSettingsFocusTitle("记住", legacy))
        assertFalse(matchesSettingsFocusTitle("日志", legacy))
    }
}
