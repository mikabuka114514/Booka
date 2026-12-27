package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState

/** 宽屏断点：可用宽度 ≥ 600dp，且宽度 ≥ 840dp 或处于横屏比例（高度 < 宽度 × 1.2）。 */
internal fun isMiuixWideLayout(width: Dp, height: Dp): Boolean =
    width >= 600.dp && (width >= 840.dp || height < width * 1.2f)

/** 宽屏默认展开侧栏的宽度断点。 */
internal val MiuixWideRailExpandBreakpoint: Dp = 1200.dp

/**
 * 宽屏侧栏在起始边占用的宽度（随侧栏展开/收起动画实时变化），
 * 作为 WindowInsets 加在页面容器上让正文避让侧栏；折叠态（顶部胶囊）不占宽度。
 */
internal class MiuixRailStartInsets(
    private val rail: GlassNavigationRailState
) : WindowInsets {
    private fun width(density: Density): Int = with(density) {
        ((GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) * rail.progress)
            .coerceAtLeast(0.dp)
            .roundToPx()
    }

    override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int =
        if (layoutDirection == LayoutDirection.Ltr) width(density) else 0

    override fun getRight(density: Density, layoutDirection: LayoutDirection): Int =
        if (layoutDirection == LayoutDirection.Rtl) width(density) else 0

    override fun getTop(density: Density): Int = 0

    override fun getBottom(density: Density): Int = 0

    override fun equals(other: Any?): Boolean = other is MiuixRailStartInsets && other.rail === rail

    override fun hashCode(): Int = System.identityHashCode(rail)
}