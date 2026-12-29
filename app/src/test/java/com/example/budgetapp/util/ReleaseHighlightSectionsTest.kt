package com.example.budgetapp.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseHighlightSectionsTest {

    @Test
    fun `legacy items auto split into added and improved sections`() {
        val highlight = ReleaseHighlight(
            version = "4.3.0",
            platform = "all",
            title = "更新",
            summary = "",
            items = listOf("新增优惠三字段", "优化统计页加载", "修复已知问题")
        )
        val sections = highlight.resolvedSections()
        assertEquals(2, sections.size)
        assertEquals("新增", sections[0].title)
        assertEquals(listOf("新增优惠三字段"), sections[0].items)
        assertEquals("优化与修复", sections[1].title)
        assertTrue(sections[1].items.contains("优化统计页加载"))
    }

    @Test
    fun `explicit sections are kept as is`() {
        val highlight = ReleaseHighlight(
            version = "4.3.0",
            platform = "all",
            title = "更新",
            summary = "",
            items = listOf("a", "b"),
            sections = listOf(HighlightSection("新增", listOf("a")), HighlightSection("优化", listOf("b")))
        )
        val sections = highlight.resolvedSections()
        assertEquals(2, sections.size)
        assertEquals("新增", sections[0].title)
        assertEquals("优化", sections[1].title)
    }
}
