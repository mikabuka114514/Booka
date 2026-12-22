package com.example.budgetapp.util

import android.content.Context

/**
 * 「自动检测更新」开关与每日节流。
 *
 * 默认关闭：只有用户主动打开后，应用回到前台时才在后台检查 GitHub Releases，
 * 每 24 小时最多自动检查一次，且只在发现新版本时弹窗提示，不会自动下载安装。
 */
object UpdateAutoCheck {

    const val PREFS_NAME = "update_prefs"
    const val KEY_AUTO_CHECK_ENABLED = "auto_check_enabled"
    const val KEY_LAST_AUTO_CHECK_MS = "last_auto_check_ms"
    const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHECK_ENABLED, false)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK_ENABLED, enabled).apply()
    }

    @JvmStatic
    fun lastCheckedAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_AUTO_CHECK_MS, 0L)

    @JvmStatic
    fun markChecked(context: Context, nowMs: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_LAST_AUTO_CHECK_MS, nowMs).apply()
    }

    @JvmStatic
    fun shouldAutoCheck(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean =
        shouldCheck(isEnabled(context), nowMs, lastCheckedAt(context))

    /** 纯规则：开关关闭永不检查；从未检查过、系统时间回拨或距上次已满 24 小时则可检查。 */
    @JvmStatic
    fun shouldCheck(
        enabled: Boolean,
        nowMs: Long,
        lastCheckMs: Long,
        intervalMs: Long = CHECK_INTERVAL_MS
    ): Boolean {
        if (!enabled) return false
        if (lastCheckMs <= 0L) return true
        if (nowMs < lastCheckMs) return true
        return nowMs - lastCheckMs >= intervalMs
    }
}