package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.example.budgetapp.util.HapticUtils
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * 设置项左侧圆角彩色图标徽章（参考 HyperOS / Miuix 设置页风格）。
 */
@Composable
fun SettingsIconBadge(
    symbol: VariableSymbol,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = rememberSymbolPainter(symbol),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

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
    modifier: Modifier = Modifier,
    startAction: (@Composable () -> Unit)? = null
) {
    val hostView = LocalView.current
    ArrowPreference(
        modifier = modifier,
        title = title,
        summary = summary,
        startAction = startAction,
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
    enabled: Boolean = true,
    startAction: (@Composable () -> Unit)? = null
) {
    val hostView = LocalView.current
    SwitchPreference(
        title = title,
        summary = summary,
        startAction = startAction,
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
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null
) {
    val hostView = LocalView.current
    GlassDropdownPreference(
        title = title,
        summary = summary,
        startAction = startAction,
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