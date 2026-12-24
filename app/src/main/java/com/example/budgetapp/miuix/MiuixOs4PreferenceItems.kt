package com.example.budgetapp.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * OS4 (Miuix 0.9.5) 偏好项封装：
 * 统一为 12-17 新增页面提供与旧 Super* 调用点一致的命名参数，
 * 底层全部使用 Miuix OS4 的 ArrowPreference / SwitchPreference / GlassDropdownPreference，
 * 并统一内置轻量振动反馈。
 */
@Composable
fun MiuixArrowPreference(
    title: String,
    onClick: () -> Unit,
    summary: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    ArrowPreference(
        modifier = modifier,
        title = title,
        summary = summary,
        onClick = {
            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
            onClick()
        },
        enabled = enabled
    )
}

@Composable
fun MiuixSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
    enabled: Boolean = true
) {
    val hostView = LocalView.current
    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = { newChecked ->
            HapticUtils.toggle(hostView, newChecked)
            onCheckedChange(newChecked)
        },
        enabled = enabled
    )
}

@Composable
fun MiuixDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null
) {
    val hostView = LocalView.current
    GlassDropdownPreference(
        title = title,
        summary = summary,
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = { newIndex ->
            if (newIndex != selectedIndex) {
                HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
            }
            onSelectedIndexChange(newIndex)
        },
        backdrop = LocalMiuixBackdrop.current
    )
}