package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor

/** 被收进顶栏「更多」菜单的图标动作。 */
data class TopBarOverflowItem(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val id: String = ""
)

/** 主页面顶栏的「更多」溢出菜单：承载用户在设置中收起、不再直接显示在顶栏的图标。需要放在页面根 BoxScope 内。 */
@Composable
internal fun BoxScope.TopBarOverflowPopup(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    items: List<TopBarOverflowItem>
) {
    if (items.isEmpty()) return
    MiuixAnchorDropdownMenu(
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        entries = items.map { item ->
            MiuixMenuEntry(
                label = item.label,
                icon = item.icon,
                onClick = item.onClick
            )
        }
    )
}