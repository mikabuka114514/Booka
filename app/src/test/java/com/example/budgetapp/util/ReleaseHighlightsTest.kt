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
        assertTrue(
            "bundled release_highlights.json should only contain app-own items",
            parsed.all { release -> release.items.all { ReleaseHighlightRules.isAppOwnItem(it) } }
        )
    }

    @Test
    fun filtersOutNonAppScopeItemsWhilePreservingAppItemsAndOrder() {
        val json = """
            {
              "releases": [
                {
                  "version": "5.0.7",
                  "platform": "android",
                  "title": "5.0.7 版本亮点",
                  "items": [
                    "启动页：修复崩溃",
                    "README/官网：同步截图",
                    "website：重构官网",
                    "license：更新协议",
                    "发布：调整打包脚本",
                    "github：新增中文 Issue 表单模板与配置",
                    "ci：修复构建脚本",
                    "设置：修复搜索跳转"
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = ReleaseHighlightRules.parse(json)
        assertEquals(listOf("启动页：修复崩溃", "设置：修复搜索跳转"), parsed.single().items)

        val notes = """
            - **readme**: 更新文档 (`abcd123`)
            - 记账：支持自动定位
            - **官网**: 更换截图
            - 首页：新增视图切换
        """.trimIndent()
        val converted = ReleaseHighlightRules.fromReleaseNotes("v5.0.8", "v5.0.8", notes)
        assertNotNull(converted)
        assertEquals(listOf("记账：支持自动定位", "首页：新增视图切换"), converted!!.items)
    }

    @Test
    fun updateCheckerOnlyAllowsOwnRepoReleaseUrls() {
        assertTrue(UpdateChecker.isAllowedReleaseUrl("https://github.com/mikabuka114514/Booka/releases/tag/v5.0.7"))
        assertTrue(UpdateChecker.isAllowedReleaseUrl("/mikabuka114514/Booka/releases/tag/v5.0.7"))
        assertFalse(UpdateChecker.isAllowedReleaseUrl("https://github.com/other/repo/releases/tag/v5.0.7"))
        assertFalse(UpdateChecker.isAllowedReleaseUrl("https://github.com/IPADS-SAI/Mobiinfer-Android/releases/tag/v1.0.0"))
        assertFalse(UpdateChecker.isAllowedReleaseUrl("https://evil.example/mikabuka114514/Booka/releases/tag/v5.0.7"))
    }

    @Test
    fun findSinceVersionReturnsIntermediateVersionsInDescendingOrder() {
        val releases = listOf(
            ReleaseHighlight("4.2.3", "android", "4.2.3", "", listOf("a")),
            ReleaseHighlight("4.3.0", "android", "4.3.0", "", listOf("d")),
            ReleaseHighlight("4.2.5", "all", "4.2.5", "", listOf("c")),
            ReleaseHighlight("4.2.4", "android", "4.2.4", "", listOf("b")),
            ReleaseHighlight("4.2.4", "ios", "4.2.4 ios", "", listOf("x")),
            ReleaseHighlight("4.2.2", "android", "4.2.2", "", listOf("old"))
        )

        val range = ReleaseHighlightRules.findSinceVersion(releases, "4.2.2", "4.3.0", "android")
        assertEquals(listOf("4.3.0", "4.2.5", "4.2.4", "4.2.3"), range.map { it.version })
        assertTrue(ReleaseHighlightRules.findSinceVersion(releases, "4.3.0", "4.3.0", "android").isEmpty())
        assertTrue(ReleaseHighlightRules.findSinceVersion(releases, null, "4.3.0", "android").isEmpty())

        val merged = ReleaseHighlightRules.mergeForUpgrade(range, "4.3.0")
        assertNotNull(merged)
        assertEquals("v4.3.0 更新日志", merged!!.title)
        assertTrue(merged.items.any { it.startsWith("【v4.3.0】") })
        assertTrue(merged.items.any { it.startsWith("【v4.2.3】") })
    }

    @Test
    fun findFromBaselineIncludesBoundaryVersionsDescending() {
        val releases = listOf(
            ReleaseHighlight("5.0.2", "android", "5.0.2", "", listOf("c")),
            ReleaseHighlight("5.0.1", "android", "5.0.1", "", listOf("b")),
            ReleaseHighlight("5.0.0", "android", "5.0.0", "", listOf("a")),
            ReleaseHighlight("4.4.4", "android", "4.4.4", "", listOf("old")),
            ReleaseHighlight("5.0.1", "ios", "5.0.1 ios", "", listOf("x"))
        )

        val range = ReleaseHighlightRules.findFromBaseline(releases, "5.0.0", "5.0.2", "android")
        assertEquals(listOf("5.0.2", "5.0.1", "5.0.0"), range.map { it.version })
        assertEquals(
            listOf("5.0.1"),
            ReleaseHighlightRules.findFromBaseline(releases, "5.0.1", "5.0.1", "android").map { it.version }
        )
        assertTrue(ReleaseHighlightRules.findFromBaseline(releases, "5.1.0", "5.0.2", "android").isEmpty())
    }
}