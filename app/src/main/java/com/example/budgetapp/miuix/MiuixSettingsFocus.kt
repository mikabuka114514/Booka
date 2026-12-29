package com.example.budgetapp.miuix

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.budgetapp.util.MotionPolicy
import kotlinx.coroutines.delay
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 新功能卡片跳转设置子页时的一次性定位目标。
 * 目标页进入后通过 [consume] 取出并清空，再滚动到对应设置项并做短暂高亮提示。
 */
internal object MiuixSettingsFocus {
    data class Target(val route: MiuixSettingsRoute, val key: String)

    var pending by mutableStateOf<Target?>(null)
        private set

    fun request(route: MiuixSettingsRoute, key: String) {
        if (key.isNotBlank()) {
            pending = Target(route, key)
        }
    }

    fun consume(route: MiuixSettingsRoute): String? {
        val cur = pending ?: return null
        if (cur.route != route) return null
        pending = null
        return cur.key
    }
}

/**
 * 当 [active] 为 true 时，对设置项叠加一层短暂的高亮背景，用于自动定位后的视觉提示。
 */
@Composable
internal fun Modifier.settingsFocusHighlight(
    active: Boolean,
    accent: Color = MiuixTheme.colorScheme.primary
): Modifier {
    val context = LocalContext.current
    val reducedMotion = MotionPolicy.isReducedMotion(context)
    val targetColor = if (active) accent.copy(alpha = 0.14f) else Color.Transparent
    val bgColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 320),
        label = "settings_focus_highlight"
    )
    return if (bgColor.alpha > 0f) this.background(bgColor) else this
}

/**
 * 自动在 [durationMs] 后清除高亮状态。
 */
@Composable
internal fun AutoClearFocusHighlight(
    focusedKey: String?,
    onClear: () -> Unit,
    durationMs: Long = 1600L
) {
    LaunchedEffect(focusedKey) {
        if (focusedKey != null) {
            delay(durationMs)
            onClear()
        }
    }
}
