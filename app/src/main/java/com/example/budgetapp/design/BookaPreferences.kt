package com.example.budgetapp.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiMenu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference as MiuixGlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference as MiuixArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference as MiuixSwitchPreference

@Composable
fun ArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    startAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    if (!BookaTheme.isCoui) {
        MiuixArrowPreference(
            title = title,
            modifier = modifier,
            summary = summary,
            startAction = startAction,
            endActions = endActions ?: {},
            onClick = onClick,
            enabled = enabled
        )
    } else {
        val colors = CouiPageDefaults.themeColors()
        CouiItem(
            modifier = modifier,
            enabled = enabled,
            onClick = onClick,
            icon = startAction,
            title = {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = if (enabled) colors.title else colors.disabled
                )
            },
            summary = if (!summary.isNullOrBlank()) {
                {
                    CouiText(
                        text = summary,
                        kind = CouiTextKind.ItemSummary,
                        color = if (enabled) colors.summary else colors.disabled
                    )
                }
            } else null,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (endActions != null) {
                        endActions()
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    CouiIcon(
                        modifier = Modifier.size(18.dp),
                        imageVector = CouiIcons.Outlined.Next,
                        contentDescription = null,
                        tint = if (enabled) colors.summary else colors.disabled
                    )
                }
            }
        )
    }
}

@Composable
fun SwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true
) {
    if (!BookaTheme.isCoui) {
        MiuixSwitchPreference(
            title = title,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            summary = summary,
            startAction = startAction,
            enabled = enabled
        )
    } else {
        val colors = CouiPageDefaults.themeColors()
        val view = LocalView.current
        val interactionSource = remember { MutableInteractionSource() }
        // 官方 COUI 整行开关写法：Item 省略 onClick，共享 interactionSource，保留拖动与触感。
        CouiItem(
            modifier = modifier
                .couiButtonFeedback(CouiTheme.isDark, interactionSource, enabled, list = true)
                .toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Switch
                ) { target ->
                    view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                    onCheckedChange(target)
                },
            enabled = enabled,
            icon = startAction,
            title = {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = if (enabled) colors.title else colors.disabled
                )
            },
            summary = if (!summary.isNullOrBlank()) {
                {
                    CouiText(
                        text = summary,
                        kind = CouiTextKind.ItemSummary,
                        color = if (enabled) colors.summary else colors.disabled
                    )
                }
            } else null,
            trailing = {
                CouiSwitch(
                    checked = checked,
                    onCheckedChange = null,
                    onDragCheckedChange = onCheckedChange,
                    interactionSource = interactionSource,
                    enabled = enabled
                )
            }
        )
    }
}

@Composable
fun GlassDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startAction: (@Composable () -> Unit)? = null,
    backdrop: Backdrop? = null
) {
    if (!BookaTheme.isCoui) {
        MiuixGlassDropdownPreference(
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            summary = summary,
            modifier = modifier,
            enabled = enabled,
            startAction = startAction,
            backdrop = backdrop
        )
    } else {
        val colors = CouiPageDefaults.themeColors()
        val anchor = rememberCouiMenuAnchor()
        val source = remember { MutableInteractionSource() }
        var expanded by remember { mutableStateOf(false) }
        val safeSelected = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
        val menuItems = items.mapIndexed { index, label ->
            CouiMenuItem(
                value = index,
                text = label,
                selected = index == safeSelected
            )
        }
        // 官方 COUI 设置行菜单：保持 Menu 常驻以保留退场动画，展开期间 hoverLocked 高亮触发行。
        Box(modifier = modifier) {
            CouiItem(
                modifier = Modifier
                    .couiMenuAnchor(anchor)
                    .couiButtonFeedback(
                        CouiTheme.isDark,
                        source,
                        enabled,
                        list = true,
                        hoverLocked = expanded
                    )
                    .clickable(
                        interactionSource = source,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button
                    ) {
                        anchor.open { expanded = true }
                    },
                enabled = enabled,
                icon = startAction,
                title = {
                    CouiText(
                        text = title,
                        kind = CouiTextKind.ItemTitle,
                        color = if (enabled) colors.title else colors.disabled
                    )
                },
                summary = {
                    CouiText(
                        text = summary ?: items.getOrElse(safeSelected) { "" },
                        kind = CouiTextKind.ItemSummary,
                        color = if (enabled) colors.summary else colors.disabled
                    )
                },
                trailing = {
                    CouiIcon(
                        modifier = Modifier.size(18.dp),
                        imageVector = CouiIcons.Outlined.Popup,
                        contentDescription = null,
                        tint = if (enabled) colors.summary else colors.disabled
                    )
                }
            )
            CouiMenu(
                anchor = anchor,
                expanded = expanded,
                onDismissRequest = { expanded = false },
                items = menuItems,
                showSelectionCheckmark = true,
                onItemClick = { item ->
                    expanded = false
                    if (item.value != selectedIndex) onSelectedIndexChange(item.value)
                }
            )
        }
    }
}
