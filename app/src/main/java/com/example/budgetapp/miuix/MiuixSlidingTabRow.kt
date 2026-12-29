package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.budgetapp.util.HapticUtils
import com.itos.coui.segmentbutton.SegmentedControl
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * OS4 segmented tab row backed by official [GlassSegmentedTabRow].
 * On narrow screens / low DPI where equal-width tabs would otherwise truncate
 * all labels to "...", switches to official [GlassScrollableTabRow].
 *
 * 官方 [GlassSegmentedTabRow] 在无限宽约束（例如父布局做固有宽度测量 maxIntrinsicWidth）下，
 * 会把 constraints.maxWidth 带入 `constraints.copy(minWidth = w, maxWidth = w)`，
 * 算出超出 Constraints 可表示范围的宽度（如 536870880）并抛
 * `IllegalArgumentException: Can't represent a width of ... in Constraints` 闪退。
 * 这里统一把传给官方 TabRow 的宽度约束夹到屏幕宽度，并在固有测量阶段直接返回有限值、不再向内递归，
 * 从根上避免所有弹窗/可滚动容器（WindowDialog、GlassTransformPopup 等）触发该问题。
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
    if (MiuixTheme.isCoui) {
        if (tabs.isEmpty()) return
        val couiIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)
        SegmentedControl(
            modifier = modifier.fillMaxWidth(),
            labels = tabs,
            selectedIndex = couiIndex,
            onSelected = { index ->
                if (index != couiIndex) {
                    HapticUtils.tap(view)
                    onTabSelected(index)
                }
            }
        )
        return
    }
    val blurActive = LocalMiuixBlurActive.current
    val hostBackdrop = LocalMiuixBackdrop.current
    // rc06 的 GlassSegmentedTabRow 要求非空 Backdrop：模糊关闭时传一份未挂载的备用源并设 surfaceAlpha = 0f，
    // 轨道退回实色填充，指示器与文字保持可见。
    val fallbackBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)
    val effectiveBackdrop = if (blurActive) hostBackdrop ?: fallbackBackdrop else null
    val safeIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val avgTabWidth = if (tabs.isNotEmpty()) screenWidthDp / tabs.size else screenWidthDp
    val useScrollable = tabs.size >= 4 && avgTabWidth < 72.dp
    val maxWidthPx = with(LocalDensity.current) { screenWidthDp.roundToPx() }.coerceAtLeast(1)
    val measurePolicy = remember(maxWidthPx) { BoundedTabRowMeasurePolicy(maxWidthPx) }
    val onSelect: (Int) -> Unit = { index ->
        if (index != safeIndex) {
            HapticUtils.tap(view)
            onTabSelected(index)
        }
    }

    Layout(
        content = {
            if (useScrollable) {
                GlassScrollableTabRow(
                    tabs = tabs,
                    selectedIndex = safeIndex,
                    onSelect = onSelect,
                    backdrop = effectiveBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                    stroke = rememberOs4EdgeStroke(GlassTabRowDefaults.stroke())
                )
            } else {
                GlassSegmentedTabRow(
                    tabs = tabs,
                    selectedIndex = safeIndex,
                    onSelect = onSelect,
                    backdrop = effectiveBackdrop ?: fallbackBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                    surfaceAlpha = if (blurActive) 1f else 0f,
                    stroke = rememberOs4EdgeStroke(GlassTabRowDefaults.stroke())
                )
            }
        },
        modifier = modifier,
        measurePolicy = measurePolicy
    )
}

/**
 * 仅约束官方 TabRow 的宽度：无限宽约束夹到屏幕宽度；
 * 固有宽度测量直接返回屏幕宽度上限，避免递归进官方实现的无限宽路径。
 */
private class BoundedTabRowMeasurePolicy(private val maxWidthPx: Int) : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints
    ): MeasureResult {
        val boundedMaxWidth = constraints.maxWidth.coerceAtMost(maxWidthPx)
        val boundedMinWidth = constraints.minWidth.coerceAtMost(boundedMaxWidth)
        val boundedConstraints = constraints.copy(
            minWidth = boundedMinWidth,
            maxWidth = boundedMaxWidth
        )
        val placeables = measurables.map { it.measure(boundedConstraints) }
        val width = placeables.maxOfOrNull { it.width } ?: 0
        val height = placeables.maxOfOrNull { it.height } ?: 0
        return layout(
            width = width.coerceIn(constraints.minWidth, constraints.maxWidth),
            height = height.coerceIn(constraints.minHeight, constraints.maxHeight)
        ) {
            placeables.forEach { it.placeRelative(0, 0) }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int
    ): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int
    ): Int = maxWidthPx

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int
    ): Int {
        val safeWidth = width.coerceAtMost(maxWidthPx).coerceAtLeast(0)
        return measurables.maxOfOrNull { it.minIntrinsicHeight(safeWidth) } ?: 0
    }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int
    ): Int {
        val safeWidth = width.coerceAtMost(maxWidthPx).coerceAtLeast(0)
        return measurables.maxOfOrNull { it.maxIntrinsicHeight(safeWidth) } ?: 0
    }
}
