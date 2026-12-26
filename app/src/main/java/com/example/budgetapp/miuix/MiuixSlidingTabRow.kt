package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * OS4 segmented tab row backed by official [GlassSegmentedTabRow].
 * Falls back to a horizontally scrollable pill row on narrow screens / low DPI
 * when equal-width tabs would otherwise truncate all labels to "...".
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
    val colors = MiuixTheme.colorScheme

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val avgTabWidth = if (tabs.isNotEmpty()) maxWidth / tabs.size else maxWidth
        val useScrollableFallback = tabs.size >= 4 && avgTabWidth < 72.dp
        if (useScrollableFallback) {
            val containerShape = RoundedCornerShape(999.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(containerShape)
                    .background(colors.surfaceContainer.copy(alpha = 0.72f))
                    .border(0.5.dp, colors.outline.copy(alpha = 0.28f), containerShape)
                    .horizontalScroll(rememberScrollState())
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, label ->
                    val selected = index == safeIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) colors.surface else colors.surface.copy(alpha = 0f))
                            .clickable {
                                if (index != safeIndex) {
                                    HapticUtils.tap(view)
                                    onTabSelected(index)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) colors.primary else colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        } else {
            GlassSegmentedTabRow(
                tabs = tabs,
                selectedIndex = safeIndex,
                onSelect = { index ->
                    if (index != safeIndex) {
                        HapticUtils.tap(view)
                        onTabSelected(index)
                    }
                },
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth(),
                stroke = rememberOs4EdgeStroke(GlassTabRowDefaults.stroke())
            )
        }
    }
}
