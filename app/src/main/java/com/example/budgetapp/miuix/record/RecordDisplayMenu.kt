package com.example.budgetapp.miuix.record

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import com.example.budgetapp.miuix.MiuixAnchorDropdownMenu
import com.example.budgetapp.miuix.MiuixMenuEntry
import com.example.budgetapp.miuix.TopBarOverflowItem
import com.example.budgetapp.miuix.rememberSymbolImageVector
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Years

/**
 * 记账页右上角「更多」菜单：与明细页「更多」菜单同款官方 GlassTransformPopup 变形展开动画，
 * 热力图指标使用官方二级菜单切换。包含热力背景开关、日历金额、记账管理、更多设置与顶栏收纳项。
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
    onOpenYearView: (() -> Unit)? = null,
    onOpenRecordManagement: () -> Unit,
    onOpenSettings: () -> Unit,
    overflowItems: List<TopBarOverflowItem> = emptyList(),
) {
    val heatmapIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Date)
    val metricIcon = rememberSymbolImageVector(MiuixIcons.Symbol.GridView)
    val yearViewIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Years)
    val managementIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Notes)
    val settingsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Tune)

    val entries: List<MiuixMenuEntry> = buildList {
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
                submenu = listOf(0, 2, 1).map { metric ->
                    MiuixMenuEntry(
                        label = RecordHeatmapPrefs.label(metric),
                        selected = metric == heatmapMetric,
                        onClick = { onSelectMetric(metric) }
                    )
                }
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

    MiuixAnchorDropdownMenu(
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        entries = entries
    )
}