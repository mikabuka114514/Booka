package com.example.budgetapp.miuix.record

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import com.example.budgetapp.miuix.MiuixAnchorDropdownMenu
import com.example.budgetapp.miuix.MiuixMenuEntry
import com.example.budgetapp.miuix.rememberSymbolImageVector
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.Weeks
import top.yukonga.miuix.kmp.icon.symbol.Years
import top.yukonga.miuix.kmp.symbol.VariableSymbol

/** 首页（记账页）可选视图：年视图、月视图、周视图与展开月历。 */
internal enum class RecordViewMode { YEAR, MONTH, WEEK, STRETCHED }

/** 顶栏视图切换按钮的图标随当前视图变化。 */
internal val RecordViewMode.symbol: VariableSymbol
    get() = when (this) {
        RecordViewMode.YEAR -> MiuixIcons.Symbol.Years
        RecordViewMode.MONTH -> MiuixIcons.Symbol.Months
        RecordViewMode.WEEK -> MiuixIcons.Symbol.Weeks
        RecordViewMode.STRETCHED -> MiuixIcons.Symbol.GridView
    }

/**
 * 首页右上角视图切换菜单：沿用「更多」菜单同款官方 GlassTransformPopup 锚点菜单，
 * 可切换年视图、月视图、周视图与展开月历，选中项与当前日历状态同步。
 */
@Composable
internal fun BoxScope.RecordViewSwitchMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    currentView: RecordViewMode,
    onSelectView: (RecordViewMode) -> Unit,
    enabled: Boolean = true,
) {
    val yearIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Years)
    val monthIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Months)
    val weekIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Weeks)
    val stretchedIcon = rememberSymbolImageVector(MiuixIcons.Symbol.GridView)
    val entries = listOf(
        MiuixMenuEntry(
            label = "年视图",
            icon = yearIcon,
            selected = currentView == RecordViewMode.YEAR,
            enabled = enabled,
            onClick = { onSelectView(RecordViewMode.YEAR) }
        ),
        MiuixMenuEntry(
            label = "月视图",
            icon = monthIcon,
            selected = currentView == RecordViewMode.MONTH,
            enabled = enabled,
            onClick = { onSelectView(RecordViewMode.MONTH) }
        ),
        MiuixMenuEntry(
            label = "周视图",
            icon = weekIcon,
            selected = currentView == RecordViewMode.WEEK,
            enabled = enabled,
            onClick = { onSelectView(RecordViewMode.WEEK) }
        ),
        MiuixMenuEntry(
            label = "展开月历",
            icon = stretchedIcon,
            selected = currentView == RecordViewMode.STRETCHED,
            enabled = enabled,
            onClick = { onSelectView(RecordViewMode.STRETCHED) }
        )
    )
    MiuixAnchorDropdownMenu(
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        entries = entries
    )
}