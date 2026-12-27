package com.example.budgetapp.miuix

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 下拉菜单条目：默认点击后关闭菜单并执行 [onClick]；子菜单触发项可设 closeOnClick = false。
 */
data class MiuixMenuEntry(
    val label: String,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val showArrow: Boolean = false,
    val enabled: Boolean = true,
    val closeOnClick: Boolean = true,
    val onClick: () -> Unit = {}
)

/**
 * 顶栏锚点下拉菜单：基于独立 PopupWindow（不依赖 Scaffold/MiuixPopupHost 宿主），
 * 面板与菜单行全部使用 Miuix 官方 ListPopupColumn + DropdownImpl。
 * 原按钮始终保留在原位不被隐藏、不复制抛飞图标，彻底避免白饼缩放、图标消失闪现与残影。
 *
 * @param anchorBounds 锚点按钮在 window 中的 bounds（px），菜单默认与其右边缘对齐并出现在下方（空间不足时翻到上方）。
 */
@Composable
fun MiuixAnchorDropdownMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect,
    entries: List<MiuixMenuEntry>,
    maxHeight: Dp = 480.dp,
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) return

    var renderPopup by remember { mutableStateOf(show) }
    LaunchedEffect(show) {
        if (show) renderPopup = true
    }

    val transition = updateTransition(targetState = show, label = "miuixAnchorDropdown")
    val alpha by transition.animateFloat(
        transitionSpec = { tween(durationMillis = if (targetState) 180 else 120) },
        label = "miuixAnchorDropdownAlpha"
    ) { if (it) 1f else 0f }
    val scale by transition.animateFloat(
        transitionSpec = { spring(dampingRatio = 0.85f, stiffness = 380f) },
        label = "miuixAnchorDropdownScale"
    ) { if (it) 1f else 0.88f }

    // 退出动画完整播放完毕后再销毁独立 Popup 窗口，避免关闭闪切
    LaunchedEffect(Unit) {
        snapshotFlow { transition.currentState to transition.isRunning }.collect { (st, running) ->
            if (!st && !running) renderPopup = false
        }
    }

    if (!renderPopup) return

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val safeTopPx = safeInsets.getTop(density)
    val safeBottomPx = safeInsets.getBottom(density)
    val safeLeftPx = safeInsets.getLeft(density, layoutDirection)
    val safeRightPx = safeInsets.getRight(density, layoutDirection)

    val anchorRect = anchorBounds
    val positionProvider = remember(anchorRect, safeTopPx, safeBottomPx, safeLeftPx, safeRightPx, density) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val marginPx = with(density) { 8.dp.roundToPx() }
                val gapPx = with(density) { 6.dp.roundToPx() }
                val leftMin = safeLeftPx + marginPx
                val leftMax = (windowSize.width - safeRightPx - marginPx - popupContentSize.width).coerceAtLeast(leftMin)
                val anchorRight = anchorRect.right.roundToInt()
                val anchorTop = anchorRect.top.roundToInt()
                val anchorBottom = anchorRect.bottom.roundToInt()
                val rawX = anchorRight - popupContentSize.width
                val x = rawX.coerceIn(leftMin, leftMax)

                val safeBottomY = windowSize.height - safeBottomPx - marginPx
                val safeTopY = safeTopPx + marginPx
                var y = anchorBottom + gapPx
                if (y + popupContentSize.height > safeBottomY) {
                    val aboveY = anchorTop - gapPx - popupContentSize.height
                    y = if (aboveY >= safeTopY) {
                        aboveY
                    } else {
                        (safeBottomY - popupContentSize.height).coerceAtLeast(safeTopY)
                    }
                }
                return IntOffset(x, y.coerceAtLeast(0))
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = modifier
                .heightIn(max = maxHeight)
                .graphicsLayer {
                    this.alpha = alpha
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .shadow(elevation = 12.dp, shape = RoundedCornerShape(16.dp), clip = false)
                .clip(RoundedCornerShape(16.dp))
                .background(MiuixTheme.colorScheme.surfaceContainer)
        ) {
            ListPopupColumn {
                entries.forEachIndexed { index, entry ->
                    val iconVec = entry.icon
                    val item = DropdownItem(
                        text = entry.label,
                        enabled = entry.enabled,
                        selected = entry.selected,
                        icon = iconVec?.let { vec ->
                            { mod: Modifier ->
                                Box(modifier = mod, contentAlignment = Alignment.CenterStart) {
                                    Image(
                                        imageVector = vec,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    )
                                }
                            }
                        }
                    )
                    DropdownImpl(
                        item = item,
                        optionSize = entries.size,
                        isSelected = entry.selected,
                        index = index,
                        enabled = entry.enabled,
                        dialogMode = false,
                        hasSubmenu = entry.showArrow,
                        isFirst = index == 0,
                        isLast = index == entries.lastIndex,
                        onSelectedIndexChange = {
                            entry.onClick()
                            if (entry.closeOnClick) onDismissRequest()
                        }
                    )
                }
            }
        }
    }
}
