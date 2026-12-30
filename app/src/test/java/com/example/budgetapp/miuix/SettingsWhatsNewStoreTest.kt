package com.example.budgetapp.miuix

import com.example.budgetapp.util.ReleaseHighlight
import com.example.budgetapp.util.ReleaseHighlightRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SettingsWhatsNewStoreTest {

    @Test
    fun baselineStartsAt510AndIgnoresOlderOrFutureVersions() {
        assertEquals("5.1.0", SettingsWhatsNewStore.BASELINE_VERSION)
        val highlights = listOf(
            ReleaseHighlight(
                version = "5.2.0",
                platform = "android",
                title = "5.2.0",
                summary = "",
                items = listOf("外观：新增应用图标 6")
            ),
            ReleaseHighlight(
                version = "5.1.0",
                platform = "android",
                title = "5.1.0",
                summary = "",
                items = listOf("外观与显示：新增一键金额隐私遮罩，可快速隐藏与显示页面金额")
            ),
            ReleaseHighlight(
                version = "5.0.7.8",
                platform = "android",
                title = "5.0.7.8",
                summary = "",
                items = listOf("github：新增中文 Issue 表单模板与配置")
            ),
            ReleaseHighlight(
                version = "5.0.0",
                platform = "android",
                title = "5.0.0",
                summary = "",
                items = listOf("理财台账：新增买卖台账、移动加权成本、已实现盈亏与导出")
            )
        )

        val announcement = SettingsWhatsNewStore.buildAnnouncement(highlights, "5.1.0")
        assertNotNull(announcement)
        assertEquals("汇总 v5.1.0 以来可直达设置页的新功能", announcement!!.subtitle)
        assertEquals(listOf("5.1.0"), announcement.features.map { it.version })
        assertEquals(listOf(MiuixSettingsRoute.AppearanceDisplay), announcement.features.map { it.route })
    }

    @Test
    fun routeMatchingPrefersSpecificChildPagesAndRejectsGithubPrefix() {
        val highlights = listOf(
            ReleaseHighlight(
                version = "5.1.0",
                platform = "android",
                title = "5.1.0",
                summary = "",
                items = listOf(
                    "github：新增中文 Issue 表单模板与配置",
                    "自动记账：新增无感 AI 兜底识别与疑似退款原单提示开关",
                    "自动记账：新增剪贴板短信自动识别并统一短信核对链路",
                    "多账本：新增分类标签商户隔离与账本场景模板并补齐设置搜索",
                    "流体云：新增 ColorOS 16+ 短信核对实况通知"
                )
            )
        )

        val announcement = SettingsWhatsNewStore.buildAnnouncement(highlights, "5.1.0")
        assertNotNull(announcement)
        val byText = announcement!!.features.associateBy { it.text }
        assertNull(byText["github：新增中文 Issue 表单模板与配置"])
        assertEquals(
            MiuixSettingsRoute.AutoTrackRecognition,
            byText["自动记账：新增无感 AI 兜底识别与疑似退款原单提示开关"]?.route
        )
        assertEquals(
            "短信记账",
            byText["自动记账：新增剪贴板短信自动识别并统一短信核对链路"]?.destinationTitle
        )
        assertEquals(
            MiuixSettingsRoute.LedgerManager,
            byText["多账本：新增分类标签商户隔离与账本场景模板并补齐设置搜索"]?.route
        )
        assertEquals(
            MiuixSettingsRoute.NotificationReminder,
            byText["流体云：新增 ColorOS 16+ 短信核对实况通知"]?.route
        )
    }

    @Test
    fun bundled510HighlightsResolveToExpectedSettingsRoutes() {
        val file = listOf(
            File("src/main/assets/release_highlights.json"),
            File("app/src/main/assets/release_highlights.json")
        ).firstOrNull { it.exists() }
        assertNotNull(file)
        val highlights = ReleaseHighlightRules.parse(file!!.readText())
        val announcement = SettingsWhatsNewStore.buildAnnouncement(highlights, "5.1.0")
        assertNotNull(announcement)
        val routes = announcement!!.features.associate { it.destinationTitle to it.route }
        assertEquals(MiuixSettingsRoute.ThemeSettings, routes["主题设置"])
        assertEquals(MiuixSettingsRoute.AutoTrackColorOs, routes["ColorOS 智慧数据感知"])
        assertEquals(MiuixSettingsRoute.AutoTrack, routes["记账助手设置"])
        assertEquals(MiuixSettingsRoute.DataBackupGroup, routes["纯本地模式"])
        assertEquals(MiuixSettingsRoute.AppearanceDisplay, routes["一键金额隐私遮罩"])
        assertEquals(MiuixSettingsRoute.PayerRoles, routes["付款人角色管理"])
        assertEquals(MiuixSettingsRoute.TransferPresets, routes["常用转账组合"])
        assertEquals(MiuixSettingsRoute.AssetTransferGroup, routes["转账手续费默认另记支出"])
        assertEquals(MiuixSettingsRoute.BatchEdit, routes["批量编辑账单"])
    }
}
