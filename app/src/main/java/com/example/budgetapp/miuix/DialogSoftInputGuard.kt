package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * 替换 softInputMode 中的 adjust 位为 [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]，
 * 保留 state 位（STATE_VISIBLE / STATE_HIDDEN 等）与高位标记（如 SOFT_INPUT_IS_FORWARD_NAVIGATION = 0x100）。
 */
internal fun withAdjustNothingMode(softInputMode: Int): Int {
    return (softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
}

/**
 * 将窗口当前的 adjust 位恢复为 [savedSoftInputMode] 中的 adjust 位，
 * 同时保留当前窗口最新的 state 位与高位标记，避免覆盖系统期间更新的状态。
 */
internal fun restoreAdjustMode(currentSoftInputMode: Int, savedSoftInputMode: Int): Int {
    return (currentSoftInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
            (savedSoftInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
}

internal fun isAdjustNothingMode(softInputMode: Int): Boolean {
    return (softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST) ==
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
}

/**
 * 弹窗键盘避让保护（修复 issue #4 二次反弹）：
 *
 * Miuix 的 WindowDialog / WindowBottomSheet 在 in-window（OverlayDialog）模式下与宿主 Activity
 * 共享同一个 Window，GlassDialog 内部已默认应用 imePadding()。当宿主 Activity 处于 adjustPan
 * （未声明 windowSoftInputMode 的 SettingsActivity / MiuixLedgerManagerActivity，或
 * CardTransform 主题 windowIsTranslucent=true 导致系统忽略 adjustResize 退化为 pan）时，
 * 键盘弹出会同时触发：
 *   1. 系统 adjustPan 平移 DecorView（导致背景大标题被顶出屏幕，并产生随机残留的滚动偏移）；
 *   2. DialogContent 内部 imePadding() 再次抬升弹窗。
 * 两者叠加造成弹窗位置随机飘高甚至飞出屏幕顶部。
 *
 * 本保护在弹窗显示期间将宿主 Window 的 adjust 位临时切为 SOFT_INPUT_ADJUST_NOTHING：
 * 系统不再执行 pan/resize，WindowInsets.ime 照常派发，只由 Miuix 弹窗自身的 imePadding()
 * 做唯一一次避让，让弹窗稳定贴合键盘上方、背景页面保持不动。
 *
 * 支持多弹窗叠加（引用计数）、快速连续开关防抖（延迟恢复）以及页面内直接移除弹窗 composition 的兜底释放。
 */
internal object DialogSoftInputGuard {
    private const val DEFAULT_RELEASE_DELAY_MS = 400L

    private val lock = Any()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val states = WeakHashMap<Window, GuardState>()

    private class GuardState(
        val originalMode: Int,
        var refCount: Int = 0,
        var pendingRestore: Runnable? = null
    )

    fun acquire(window: Window) {
        val action = Runnable {
            synchronized(lock) {
                val existing = states[window]
                if (existing != null) {
                    existing.pendingRestore?.let { mainHandler.removeCallbacks(it) }
                    existing.pendingRestore = null
                    existing.refCount += 1
                    applyAdjustNothingLocked(window)
                } else {
                    val state = GuardState(originalMode = window.attributes.softInputMode, refCount = 1)
                    states[window] = state
                    applyAdjustNothingLocked(window)
                }
            }
        }
        runOnMainThread(action)
    }

    fun release(window: Window, releaseDelayMillis: Long = DEFAULT_RELEASE_DELAY_MS) {
        val action = Runnable {
            synchronized(lock) {
                val state = states[window] ?: return@Runnable
                state.refCount = (state.refCount - 1).coerceAtLeast(0)
                if (state.refCount == 0) {
                    state.pendingRestore?.let { mainHandler.removeCallbacks(it) }
                    val restore = Runnable {
                        synchronized(lock) {
                            val current = states[window]
                            if (current != null && current.refCount == 0) {
                                states.remove(window)
                                restoreModeLocked(window, current.originalMode)
                            }
                        }
                    }
                    state.pendingRestore = restore
                    mainHandler.postDelayed(restore, releaseDelayMillis)
                }
            }
        }
        runOnMainThread(action)
    }

    private fun applyAdjustNothingLocked(window: Window) {
        val current = window.attributes.softInputMode
        if (!isAdjustNothingMode(current)) {
            window.setSoftInputMode(withAdjustNothingMode(current))
        }
    }

    private fun restoreModeLocked(window: Window, originalMode: Int) {
        val current = window.attributes.softInputMode
        // 仅当我们仍处于 adjustNothing 时才恢复 adjust 位，避免覆盖外部后来设置的其他模式
        if (isAdjustNothingMode(current)) {
            window.setSoftInputMode(restoreAdjustMode(current, originalMode))
        }
    }

    private fun runOnMainThread(action: Runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }
}

internal fun findHostActivityWindow(context: Context?, view: View?): Window? {
    var ctx = context ?: view?.context
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx.window
        ctx = ctx.baseContext
    }
    return if (ctx is Activity) ctx.window else null
}

/**
 * 与宿主 window 绑定的弹窗键盘避让守卫。保证 acquire 与 release 严格 1:1 配对，
 * 即便弹窗在 active 状态下直接从 composition 移除（如 WindowDialog 非 rootScaffold 分支的 early return）也不会泄漏。
 */
@Composable
internal fun DialogSoftInputGuardEffect(
    active: Boolean,
    releaseDelayMillis: Long = 400L
) {
    val context = LocalContext.current
    val view = LocalView.current
    val window = remember(context, view) { findHostActivityWindow(context, view) }
    val holder = remember { arrayOfNulls<Window>(1) }

    LaunchedEffect(active, window) {
        val held = holder[0]
        if (active && window != null && held != window) {
            DialogSoftInputGuard.acquire(window)
            holder[0] = window
        } else if (!active && held != null) {
            DialogSoftInputGuard.release(held, releaseDelayMillis)
            holder[0] = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            holder[0]?.let { heldWindow ->
                DialogSoftInputGuard.release(heldWindow, releaseDelayMillis)
                holder[0] = null
            }
        }
    }
}
