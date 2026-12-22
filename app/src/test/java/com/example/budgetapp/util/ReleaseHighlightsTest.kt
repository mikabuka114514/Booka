package com.example.budgetapp.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseHighlightsTest {

    @Test
    fun parseKeepsItemsAndMatchesAndroidCurrentVersion() {
        val json = """
            {
              "releases": [
                {
                  "version": "4.2.2",
                  "platform": "android",
                  "title": "4.2.2 版本亮点",
                  "summary": "概览",
                  "items": [" 第一条 ", "", "第二条"]
                },
                {
                  "version": "4.2.2",
                  "platform": "ios",
                  "title": "iOS 日志",
                  "items": ["不应命中 Android"]
                },
                {
                  "version": "4.2.1",
                  "platform": "all",
                  "title": "旧版本"
                }
              ]
            }
        """.trimIndent()

        val parsed = ReleaseHighlightRules.parse(json)
        assertEquals(3, parsed.size)
        val current = ReleaseHighlightRules.findForVersion(parsed, "v4.2.2", "android")
        assertNotNull(current)
        assertEquals("4.2.2 版本亮点", current!!.title)
        assertEquals(listOf("第一条", "第二条"), current.items)

        val legacy = ReleaseHighlightRules.findForVersion(parsed, "4.2.1", "android")
        assertNotNull(legacy)
        assertNull(ReleaseHighlightRules.findForVersion(parsed, "9.9.9", "android"))
    }

    @Test
    fun parseToleratesMalformedOrEmptyJson() {
        assertTrue(ReleaseHighlightRules.parse("").isEmpty())
        assertTrue(ReleaseHighlightRules.parse("not json").isEmpty())
        assertTrue(ReleaseHighlightRules.parse("{}").isEmpty())
        assertNull(ReleaseHighlightRules.findForVersion(emptyList(), "4.2.2"))
    }

    @Test
    fun upgradePromptOnlyWhenCurrentVersionIsNewer() {
        assertFalse(ReleaseHighlightRules.shouldPromptAfterUpgrade(null, "4.2.2"))
        assertFalse(ReleaseHighlightRules.shouldPromptAfterUpgrade("", "4.2.2"))
        assertFalse(ReleaseHighlightRules.shouldPromptAfterUpgrade("4.2.2", "4.2.2"))
        assertFalse(ReleaseHighlightRules.shouldPromptAfterUpgrade("v4.2.2", "4.2.2"))
        assertTrue(ReleaseHighlightRules.shouldPromptAfterUpgrade("4.2.1", "4.2.2"))
        assertTrue(ReleaseHighlightRules.shouldPromptAfterUpgrade("v4.2.1", "4.2.2"))
        assertFalse(ReleaseHighlightRules.shouldPromptAfterUpgrade("4.2.3", "4.2.2"))
        assertFalse(ReleaseHighlightRules.shouldPromptAfterUpgrade("4.2.2", ""))
    }

    @Test
    fun releaseNotesConvertToDisplayItems() {
        val notes = """
            ## 新功能
            - **账户资金明细**：支持按时间查看余额变化。
            1. 修复 [导入问题](https://example.com/issue/1)
            完整对比：[4.2.2...4.3.0](https://example.com/compare)
            ---
        """.trimIndent()

        val highlight = ReleaseHighlightRules.fromReleaseNotes("v4.3.0", "v4.3.0", notes)
        assertNotNull(highlight)
        assertEquals("4.3.0", highlight!!.version)
        assertEquals("4.3.0 版本亮点", highlight.title)
        assertEquals(
            listOf("新功能", "账户资金明细：支持按时间查看余额变化。", "修复 导入问题"),
            highlight.items
        )
        assertNull(ReleaseHighlightRules.fromReleaseNotes("4.3.0", "", "   \n---"))
        assertNull(ReleaseHighlightRules.fromReleaseNotes("", "标题", "- 内容"))
    }

    @Test
    fun bundledAssetFileParsesAndContainsCurrentVersion() {
        val candidates = listOf(
            File("src/main/assets/release_highlights.json"),
            File("app/src/main/assets/release_highlights.json")
        )
        val file = candidates.firstOrNull { it.exists() }
        assertNotNull("release_highlights.json not found in test working dir", file)
        val parsed = ReleaseHighlightRules.parse(file!!.readText())
        assertTrue(parsed.isNotEmpty())

        // 版本号以 app/build.gradle.kts 的 versionName 为准，避免升级版本时忘记同步内置亮点。
        val gradleFile = listOf(File("build.gradle.kts"), File("app/build.gradle.kts"))
            .firstOrNull { it.exists() }
        assertNotNull("build.gradle.kts not found in test working dir", gradleFile)
        val versionName = Regex("versionName\\s*=\\s*\"([^\"]+)\"")
            .find(gradleFile!!.readText())?.groupValues?.get(1)
        assertNotNull("versionName not found in build.gradle.kts", versionName)
        assertNotNull(
            "bundled release_highlights.json has no entry for current version $versionName",
            ReleaseHighlightRules.findForVersion(parsed, versionName!!, "android")
        )
    }
}