package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing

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
 * 顶栏锚点下拉菜单：直接使用 Miuix 官方 [GlassPopup] + [GlassPopupItem]，
 * 由官方组件负责锚点定位、边缘展开动画、玻璃材质、按压反馈与外部点击/返回关闭。
 * 需要放在页面根部的 BoxScope 内调用，避免被锚点所在容器裁剪。
 *
 * @param anchorBounds 锚点按钮在 window 中的 bounds（px），菜单默认与其右边缘对齐并出现在下方（空间不足时翻到上方）。
 */
@Composable
fun BoxScope.MiuixAnchorDropdownMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect,
    entries: List<MiuixMenuEntry>,
    maxHeight: Dp = 480.dp,
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) return
    GlassPopup(
        show = show,
        onDismissRequest = onDismissRequest,
        anchorBounds = anchorBounds,
        backdrop = LocalMiuixBackdrop.current,
        modifier = modifier,
        sizing = GlassPopupSizing(maxHeight = maxHeight),
        horizontalAlignment = Alignment.End
    ) {
        entries.forEach { entry ->
            GlassPopupItem(
                text = entry.label,
                onClick = {
                    entry.onClick()
                    if (entry.closeOnClick) onDismissRequest()
                },
                icon = entry.icon,
                enabled = entry.enabled,
                selected = entry.selected,
                showArrow = entry.showArrow
            )
        }
    }
}