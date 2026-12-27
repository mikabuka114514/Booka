package com.example.budgetapp.miuix.record

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.budgetapp.miuix.TopBarOverflowItem
import com.example.budgetapp.miuix.rememberSymbolImageVector
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Tune

/**
 * 记账页右上角「更多」的 Miuix 玻璃变换菜单（GlassTransformPopup + GlassPopupItem）：
 * 从「更多」按钮原位变换展开，贴近按钮弹出。
 * 包含：热力背景开关、「热力图：指标」二级菜单（结余 / 支出 / 收入）、记账管理与更多设置入口，
 * 以及用户在「设置 → 顶栏图标」中收起、改为在「更多」菜单中显示的顶栏图标动作。
 */
@Composable
internal fun BoxScope.RecordDisplayMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    heatmapEnabled: Boolean,
    heatmapMetric: Int,
    dayAmountMode: Int = RecordHeatmapPrefs.DAY_AMOUNT_DUAL,
    onToggleHeatmap: () -> Unit,
    onSelectMetric: (Int) -> Unit,
    onToggleDayAmountMode: () -> Unit = {},
    onOpenRecordManagement: () -> Unit,
    onOpenSettings: () -> Unit,
    overflowItems: List<TopBarOverflowItem> = emptyList(),
) {
    var choosingMetric by remember { mutableStateOf(false) }
    LaunchedEffect(show) {
        if (!show) choosingMetric = false
    }
    val heatmapIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Date)
    val metricIcon = rememberSymbolImageVector(MiuixIcons.Symbol.GridView)
    val managementIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Notes)
    val settingsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Tune)
    GlassTransformPopup(
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        // 实色面板 + 面板全程不透明（锚点 floating=true）：不再采样嵌套模糊层，不绘制放大模糊的图标副本
        backdrop = null,
        anchorContent = {},
    ) {
        if (!choosingMetric) {
            GlassPopupItem(
                text = if (heatmapEnabled) "关闭热力背景" else "开启热力背景",
                icon = heatmapIcon,
                onClick = {
                    onDismissRequest()
                    onToggleHeatmap()
                }
            )
            GlassPopupItem(
                text = "热力图：${RecordHeatmapPrefs.label(heatmapMetric)}",
                icon = metricIcon,
                showArrow = true,
                onClick = {
                    choosingMetric = true
                }
            )
            GlassPopupItem(
                text = "日历金额：${RecordHeatmapPrefs.dayAmountLabel(dayAmountMode)}",
                icon = heatmapIcon,
                onClick = {
                    onDismissRequest()
                    onToggleDayAmountMode()
                }
            )
            overflowItems.forEach { item ->
                GlassPopupItem(
                    text = item.label,
                    icon = item.icon,
                    onClick = {
                        onDismissRequest()
                        item.onClick()
                    }
                )
            }
            GlassPopupItem(
                text = "记账管理",
                icon = managementIcon,
                onClick = {
                    onDismissRequest()
                    onOpenRecordManagement()
                }
            )
            val hasOverflowSettings = overflowItems.any { it.label == "设置" }
            if (!hasOverflowSettings) {
                GlassPopupItem(
                    text = "更多设置",
                    icon = settingsIcon,
                    onClick = {
                        onDismissRequest()
                        onOpenSettings()
                    }
                )
            }
        } else {
            GlassPopupItem(
                text = "返回",
                onClick = {
                    choosingMetric = false
                }
            )
            listOf(0, 2, 1).forEach { metric ->
                val label = RecordHeatmapPrefs.label(metric)
                val selected = metric == heatmapMetric
                GlassPopupItem(
                    text = label,
                    selected = selected,
                    onClick = {
                        onSelectMetric(metric)
                        onDismissRequest()
                    }
                )
            }
        }
    }
}