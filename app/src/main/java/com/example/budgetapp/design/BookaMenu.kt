package com.example.budgetapp.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.itos.coui.menu.CouiMenuAnchor
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiNativeMenu

/** COUI 原生弹出菜单入口（保持常驻组合以保留入退场动画、背景模糊与投影）。 */
@Composable
fun <T> BookaNativeCouiMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<CouiMenuItem<T>>,
    onItemClick: (CouiMenuItem<T>) -> Unit,
    modifier: Modifier = Modifier,
    anchor: CouiMenuAnchor? = null,
    showSelectionCheckmark: Boolean = true
) {
    CouiNativeMenu(
        modifier = modifier,
        anchor = anchor,
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        items = items,
        showSelectionCheckmark = showSelectionCheckmark,
        onItemClick = onItemClick
    )
}