package com.example.budgetapp.util

import android.content.Context

/**
 * 「自动检测更新」开关。
 *
 * 默认关闭：只有用户主动打开后，每次打开应用或从后台回到前台时，
 * 都会在后台检查 GitHub Releases；发现新版本仅弹窗提示，不会自动下载安装。
 */
object UpdateAutoCheck {

    const val PREFS_NAME = "update_prefs"
    const val KEY_AUTO_CHECK_ENABLED = "auto_check_enabled"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHECK_ENABLED, false)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK_ENABLED, enabled).apply()
    }
}