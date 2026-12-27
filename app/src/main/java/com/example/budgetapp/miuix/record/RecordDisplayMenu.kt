package com.example.budgetapp.miuix.record

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.example.budgetapp.miuix.MiuixAnchorDropdownMenu
import com.example.budgetapp.miuix.MiuixMenuEntry
import com.example.budgetapp.miuix.TopBarOverflowItem
import com.example.budgetapp.miuix.rememberSymbolImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Years

/**
 * 记账页右上角「更多」下拉菜单：按钮原地不动，标准 Miuix 下拉菜单贴近按钮弹出。
 * 包含热力背景开关、热力图指标切换、日历金额、记账管理、更多设置与顶栏收纳项。
 */
@Composable
internal fun BoxScope.RecordDisplayMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect,
    heatmapEnabled: Boolean,
    heatmapMetric: Int,
    dayAmountMode: Int = RecordHeatmapPrefs.DAY_AMOUNT_DUAL,
    onToggleHeatmap: () -> Unit,
    onSelectMetric: (Int) -> Unit,
    onToggleDayAmountMode: () -> Unit = {},
    onOpenYearView: (() -> Unit)? = null,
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
    val yearViewIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Years)
    val managementIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Notes)
    val settingsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Tune)

    val entries: List<MiuixMenuEntry> = if (!choosingMetric) {
        buildList {
            add(
                MiuixMenuEntry(
                    label = if (heatmapEnabled) "关闭热力背景" else "开启热力背景",
                    icon = heatmapIcon,
                    onClick = onToggleHeatmap
                )
            )
            add(
                MiuixMenuEntry(
                    label = "热力图：${RecordHeatmapPrefs.label(heatmapMetric)}",
                    icon = metricIcon,
                    showArrow = true,
                    closeOnClick = false,
                    onClick = { choosingMetric = true }
                )
            )
            add(
                MiuixMenuEntry(
                    label = "日历金额：${RecordHeatmapPrefs.dayAmountLabel(dayAmountMode)}",
                    icon = heatmapIcon,
                    onClick = onToggleDayAmountMode
                )
            )
            if (onOpenYearView != null) {
                add(
                    MiuixMenuEntry(
                        label = "年视图",
                        icon = yearViewIcon,
                        onClick = onOpenYearView
                    )
                )
            }
            overflowItems.forEach { item ->
                add(MiuixMenuEntry(label = item.label, icon = item.icon, onClick = item.onClick))
            }
            add(MiuixMenuEntry(label = "记账管理", icon = managementIcon, onClick = onOpenRecordManagement))
            val hasOverflowSettings = overflowItems.any { it.label == "设置" }
            if (!hasOverflowSettings) {
                add(MiuixMenuEntry(label = "更多设置", icon = settingsIcon, onClick = onOpenSettings))
            }
        }
    } else {
        buildList {
            add(MiuixMenuEntry(label = "‹ 返回", closeOnClick = false, onClick = { choosingMetric = false }))
            listOf(0, 2, 1).forEach { metric ->
                add(
                    MiuixMenuEntry(
                        label = RecordHeatmapPrefs.label(metric),
                        selected = metric == heatmapMetric,
                        onClick = { onSelectMetric(metric) }
                    )
                )
            }
        }
    }

    MiuixAnchorDropdownMenu(
        show = show,
        onDismissRequest = onDismissRequest,
        anchorBounds = anchorBounds,
        entries = entries
    )
}
