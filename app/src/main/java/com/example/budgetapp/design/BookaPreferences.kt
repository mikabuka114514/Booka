package com.example.budgetapp.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.budgetapp.util.MotionPolicy
import kotlinx.coroutines.delay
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
import com.itos.coui.radiobutton.RadioButton as CouiRadioButton
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference as MiuixGlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference as MiuixArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonLocation as MiuixRadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference as MiuixRadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference as MiuixSwitchPreference

/** COUI 多项 Group 首尾 2.dp 内边距规则标记（Single 表示单项分组，不额外加 2.dp）。 */
enum class BookaGroupEdge { Single, First, Middle, Last }

/**
 * 设置页统一自动定位状态：由设置导航宿主按路由消费并下发，
 * 所有 Preference 封装自动按 [title] 匹配并触发滚入视口 + 高亮，避免逐页手写。
 */
data class SettingsFocusState(
    val key: String,
    val title: String? = null,
    val active: Boolean = true
)

val LocalSettingsFocus = compositionLocalOf<SettingsFocusState?> { null }

private fun normalizeSettingsFocusText(raw: String): String =
    raw.lowercase().replace(" ", "").replace("　", "")

/** 判断设置行标题是否命中当前定位目标（优先精确/较长子串匹配 [SettingsFocusState.title]，避免短词误亮）。 */
fun matchesSettingsFocusTitle(rowTitle: String, focus: SettingsFocusState?): Boolean {
    if (focus == null) return false
    val normRow = normalizeSettingsFocusText(rowTitle)
    if (normRow.length < 2) return false
    val normFocusTitle = focus.title?.let(::normalizeSettingsFocusText).orEmpty()
    if (normFocusTitle.isNotEmpty()) {
        if (normRow == normFocusTitle) return true
        return normFocusTitle.length >= 3 && normRow.length >= 3 &&
            (normRow.contains(normFocusTitle) || normFocusTitle.contains(normRow))
    }
    val normKey = normalizeSettingsFocusText(focus.key)
    return normRow.length >= 3 && normKey.contains(normRow)
}

@Composable
fun Modifier.bookaSettingsFocusHighlight(
    active: Boolean,
    accent: Color = BookaTheme.colorScheme.primary
): Modifier {
    val context = LocalContext.current
    val reducedMotion = MotionPolicy.isReducedMotion(context)
    val durationMs = if (reducedMotion) 0 else 320
    val bgColor by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = tween(durationMillis = durationMs),
        label = "settings_focus_highlight_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(durationMillis = durationMs),
        label = "settings_focus_highlight_border"
    )
    if (bgColor.alpha <= 0f && borderColor.alpha <= 0f) return this
    val shape = if (BookaTheme.isCoui) {
        CouiPageDefaults.shape
    } else {
        RoundedCornerShape(CardDefaults.CornerRadius)
    }
    return this
        .background(bgColor, shape)
        .border(1.5.dp, borderColor, shape)
}

@Composable
fun Modifier.bookaSettingsFocusTarget(
    active: Boolean,
    accent: Color = BookaTheme.colorScheme.primary,
    scrollDelayMs: Long = 220L
): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(active) {
        if (active) {
            delay(scrollDelayMs)
            requester.bringIntoView()
        }
    }
    return this
        .bringIntoViewRequester(requester)
        .bookaSettingsFocusHighlight(active = active, accent = accent)
}

@Composable
private fun Modifier.autoSettingsFocus(title: String): Modifier {
    val focus = LocalSettingsFocus.current ?: return this
    val matched = focus.active && matchesSettingsFocusTitle(title, focus)
    return this.bookaSettingsFocusTarget(active = matched)
}

private fun Modifier.applyGroupEdgeMinHeight(edge: BookaGroupEdge): Modifier =
    if (edge == BookaGroupEdge.First || edge == BookaGroupEdge.Last) {
        this.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp)
    } else {
        this
    }

private val GroupEdgePaddingFirst = PaddingValues(
    start = CouiPageDefaults.contentPadding,
    end = CouiPageDefaults.contentPadding,
    top = 14.dp,
    bottom = 12.dp
)

private val GroupEdgePaddingLast = PaddingValues(
    start = CouiPageDefaults.contentPadding,
    end = CouiPageDefaults.contentPadding,
    top = 12.dp,
    bottom = 14.dp
)

private val GroupEdgePaddingDefault = PaddingValues(
    horizontal = CouiPageDefaults.contentPadding,
    vertical = 12.dp
)

private fun groupEdgePadding(edge: BookaGroupEdge): PaddingValues = when (edge) {
    BookaGroupEdge.First -> GroupEdgePaddingFirst
    BookaGroupEdge.Last -> GroupEdgePaddingLast
    else -> GroupEdgePaddingDefault
}

@Composable
fun ArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    startAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
    enabled: Boolean = true,
    groupEdge: BookaGroupEdge = BookaGroupEdge.Single
) {
    val effectiveModifier = modifier.autoSettingsFocus(title)
    if (!BookaTheme.isCoui) {
        MiuixArrowPreference(
            title = title,
            modifier = effectiveModifier,
            summary = summary,
            startAction = startAction,
            endActions = endActions ?: {},
            onClick = onClick,
            enabled = enabled
        )
    } else {
        val colors = CouiPageDefaults.themeColors()
        CouiItem(
            modifier = effectiveModifier.applyGroupEdgeMinHeight(groupEdge),
            enabled = enabled,
            onClick = onClick,
            contentPadding = groupEdgePadding(groupEdge),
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
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingDescription: String? = null,
    groupEdge: BookaGroupEdge = BookaGroupEdge.Single
) {
    val effectiveModifier = modifier.autoSettingsFocus(title)
    if (!BookaTheme.isCoui) {
        MiuixSwitchPreference(
            title = title,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = effectiveModifier,
            summary = summary,
            startAction = startAction,
            enabled = enabled && !loading
        )
    } else {
        val colors = CouiPageDefaults.themeColors()
        val view = LocalView.current
        val interactionSource = remember { MutableInteractionSource() }
        val interactive = enabled && !loading
        // 官方 COUI 整行开关写法：Item 省略 onClick，共享 interactionSource，保留拖动、加载态与触感。
        CouiItem(
            modifier = effectiveModifier
                .applyGroupEdgeMinHeight(groupEdge)
                .couiButtonFeedback(CouiTheme.isDark, interactionSource, interactive, list = true)
                .toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = interactive,
                    role = Role.Switch
                ) { target ->
                    view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                    onCheckedChange(target)
                },
            enabled = interactive,
            contentPadding = groupEdgePadding(groupEdge),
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
                    onDragCheckedChange = if (interactive) onCheckedChange else null,
                    interactionSource = interactionSource,
                    enabled = enabled,
                    loading = loading,
                    loadingDescription = loadingDescription
                )
            }
        )
    }
}

@Composable
fun RadioButtonPreference(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    groupEdge: BookaGroupEdge = BookaGroupEdge.Single
) {
    val effectiveModifier = modifier.autoSettingsFocus(title)
    if (!BookaTheme.isCoui) {
        MiuixRadioButtonPreference(
            title = title,
            selected = selected,
            onClick = onClick,
            modifier = effectiveModifier,
            summary = summary,
            startAction = startAction,
            radioButtonLocation = MiuixRadioButtonLocation.End,
            enabled = enabled
        )
    } else {
        val colors = CouiPageDefaults.themeColors()
        val source = remember { MutableInteractionSource() }
        // 官方 COUI 整行单选写法：Item 省略 onClick，共享 interactionSource，尾随纯绘制 RadioButton。
        CouiItem(
            modifier = effectiveModifier
                .applyGroupEdgeMinHeight(groupEdge)
                .couiButtonFeedback(CouiTheme.isDark, source, enabled, list = true)
                .selectable(
                    selected = selected,
                    interactionSource = source,
                    indication = null,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick
                ),
            enabled = enabled,
            contentPadding = groupEdgePadding(groupEdge),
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
                CouiRadioButton(
                    modifier = Modifier.size(24.dp),
                    selected = selected,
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
    backdrop: Backdrop? = null,
    groupEdge: BookaGroupEdge = BookaGroupEdge.Single,
    headerText: String? = null
) {
    val effectiveModifier = modifier.autoSettingsFocus(title)
    if (!BookaTheme.isCoui) {
        MiuixGlassDropdownPreference(
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            summary = summary,
            modifier = effectiveModifier,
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
        val menuItems = remember(items, safeSelected) {
            items.mapIndexed { index, label ->
                CouiMenuItem(
                    value = index,
                    text = label,
                    selected = index == safeSelected
                )
            }
        }
        // 官方 COUI 设置行菜单：保持 Menu 常驻以保留退场动画，展开期间 hoverLocked 高亮触发行。
        Box(modifier = effectiveModifier) {
            CouiItem(
                modifier = Modifier
                    .applyGroupEdgeMinHeight(groupEdge)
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
                contentPadding = groupEdgePadding(groupEdge),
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
                modifier = Modifier.heightIn(max = 320.dp),
                anchor = anchor,
                expanded = expanded,
                onDismissRequest = { expanded = false },
                items = menuItems,
                headerText = headerText,
                showSelectionCheckmark = true,
                onItemClick = { item ->
                    expanded = false
                    if (item.value != selectedIndex) onSelectedIndexChange(item.value)
                }
            )
        }
    }
}
