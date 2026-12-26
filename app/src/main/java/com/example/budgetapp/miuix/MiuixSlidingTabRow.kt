package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * OS4 segmented tab row backed by official [GlassSegmentedTabRow].
 * On narrow screens / low DPI where equal-width tabs would otherwise truncate
 * all labels to "...", switches to official [GlassScrollableTabRow].
 */
@Composable
fun MiuixSlidingTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    useHostGlassBackground: Boolean = false
) {
    val view = LocalView.current
    val backdrop = LocalMiuixBackdrop.current ?: rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)
    val safeIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val avgTabWidth = if (tabs.isNotEmpty()) maxWidth / tabs.size else maxWidth
        val useScrollable = tabs.size >= 4 && avgTabWidth < 72.dp
        val onSelect: (Int) -> Unit = { index ->
            if (index != safeIndex) {
                HapticUtils.tap(view)
                onTabSelected(index)
            }
        }
        if (useScrollable) {
            GlassScrollableTabRow(
                tabs = tabs,
                selectedIndex = safeIndex,
                onSelect = onSelect,
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth(),
                stroke = rememberOs4EdgeStroke(GlassTabRowDefaults.stroke())
            )
        } else {
            GlassSegmentedTabRow(
                tabs = tabs,
                selectedIndex = safeIndex,
                onSelect = onSelect,
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth(),
                stroke = rememberOs4EdgeStroke(GlassTabRowDefaults.stroke())
            )
        }
    }
}
