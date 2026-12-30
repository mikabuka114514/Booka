package com.example.budgetapp.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.design.bookaSettingsFocusHighlight
import com.example.budgetapp.design.bookaSettingsFocusTarget
import kotlinx.coroutines.delay

/**
 * 新功能卡片与设置搜索跳转设置子页时的一次性定位目标。
 * 导航宿主进入目标页后通过 [consumeTarget] 取出并清空，再经 LocalSettingsFocus 下发给全量设置页。
 */
internal object MiuixSettingsFocus {
    data class Target(val route: MiuixSettingsRoute, val key: String, val title: String? = null)

    var pending by mutableStateOf<Target?>(null)
        private set

    fun request(route: MiuixSettingsRoute, key: String, title: String? = null) {
        if (key.isNotBlank() || !title.isNullOrBlank()) {
            pending = Target(route, key, title?.takeIf { it.isNotBlank() })
        }
    }

    fun consumeTarget(route: MiuixSettingsRoute): Target? {
        val cur = pending ?: return null
        if (cur.route != route) return null
        pending = null
        return cur
    }

    fun consume(route: MiuixSettingsRoute): String? = consumeTarget(route)?.key

    fun clearIfRoute(route: MiuixSettingsRoute) {
        if (pending?.route == route) {
            pending = null
        }
    }
}

/**
 * 当 [active] 为 true 时，对设置项叠加一层短暂的高亮背景与边框，用于自动定位后的视觉提示。
 */
@Composable
internal fun Modifier.settingsFocusHighlight(
    active: Boolean,
    accent: Color = MiuixTheme.colorScheme.primary
): Modifier = this.bookaSettingsFocusHighlight(active = active, accent = accent)

/**
 * 组合自动滚入视口与短暂高亮：跳转到目标页后，即便目标开关位于卡片底部，也会在转场稳定后自动拉入视野并高亮。
 */
@Composable
internal fun Modifier.settingsFocusTarget(
    active: Boolean,
    accent: Color = MiuixTheme.colorScheme.primary,
    scrollDelayMs: Long = 220L
): Modifier = this.bookaSettingsFocusTarget(
    active = active,
    accent = accent,
    scrollDelayMs = scrollDelayMs
)

/**
 * 自动在 [durationMs] 后清除高亮状态。
 */
@Composable
internal fun AutoClearFocusHighlight(
    focusedKey: String?,
    onClear: () -> Unit,
    durationMs: Long = 2600L
) {
    LaunchedEffect(focusedKey) {
        if (focusedKey != null) {
            delay(durationMs)
            onClear()
        }
    }
}
