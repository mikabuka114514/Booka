package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup

/** 被收进顶栏「更多」菜单的图标动作。 */
data class TopBarOverflowItem(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val id: String = ""
)

/** 主页面顶栏的「更多」溢出菜单：承载用户在设置中收起、不再直接显示在顶栏的图标。 */
@Composable
internal fun TopBarOverflowPopup(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    items: List<TopBarOverflowItem>
) {
    if (items.isEmpty()) return
    Box(modifier = Modifier.fillMaxSize()) {
        GlassTransformPopup(
            show = show,
            onDismissRequest = onDismissRequest,
            anchor = anchor,
            backdrop = null,
            anchorContent = {}
        ) {
            items.forEach { item ->
                GlassPopupItem(
                    text = item.label,
                    icon = item.icon,
                    onClick = {
                        onDismissRequest()
                        item.onClick()
                    }
                )
            }
        }
    }
}
