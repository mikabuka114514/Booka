package com.example.budgetapp.keepalive

import android.content.Context
import android.content.SharedPreferences

/**
 * 后台隐藏与保活相关的持久化开关。
 * 默认全部关闭，由用户在「设置 → 后台隐藏与保活」主动启用。
 */
object KeepAliveSettings {
    private const val PREFS = "keepalive_settings"
    private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
    private const val KEY_HIDE_RECENTS = "background_hide_recents_enabled"
    private const val KEY_HIDE_NOTIFICATION_IN_FOREGROUND = "hide_notification_in_foreground"
    private const val KEY_NOTIF_SHOW_EXPENSE = "notif_show_expense"
    private const val KEY_NOTIF_SHOW_INCOME = "notif_show_income"
    private const val KEY_NOTIF_LEFT_ACTION = "notif_left_action"
    private const val KEY_NOTIF_RIGHT_ACTION = "notif_right_action"
    private const val KEY_AUTO_HEAL_A11Y = "auto_heal_a11y_enabled"
    private const val KEY_ROOT_KEEP_ALIVE = "root_keep_alive_enabled"

    const val ACTION_SCREENSHOT = "screenshot"
    const val ACTION_QUICK_ADD = "quick_add"
    const val ACTION_ACCESSIBILITY = "accessibility"
    const val ACTION_NONE = "none"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic
    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KEEP_ALIVE, false)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    @JvmStatic
    fun isBackgroundHideRecentsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HIDE_RECENTS, false)

    @JvmStatic
    fun setBackgroundHideRecentsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_RECENTS, enabled).apply()
    }

    @JvmStatic
    fun isHideNotificationInForegroundEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HIDE_NOTIFICATION_IN_FOREGROUND, true)

    @JvmStatic
    fun setHideNotificationInForegroundEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_NOTIFICATION_IN_FOREGROUND, enabled).apply()
    }

    @JvmStatic
    fun isNotificationShowExpense(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_SHOW_EXPENSE, true)

    @JvmStatic
    fun setNotificationShowExpense(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_NOTIF_SHOW_EXPENSE, show).apply()
    }

    @JvmStatic
    fun isNotificationShowIncome(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_SHOW_INCOME, true)

    @JvmStatic
    fun setNotificationShowIncome(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_NOTIF_SHOW_INCOME, show).apply()
    }

    @JvmStatic
    fun getNotificationLeftAction(context: Context): String =
        prefs(context).getString(KEY_NOTIF_LEFT_ACTION, ACTION_SCREENSHOT) ?: ACTION_SCREENSHOT

    @JvmStatic
    fun setNotificationLeftAction(context: Context, action: String) {
        prefs(context).edit().putString(KEY_NOTIF_LEFT_ACTION, action).apply()
    }

    @JvmStatic
    fun getNotificationRightAction(context: Context): String =
        prefs(context).getString(KEY_NOTIF_RIGHT_ACTION, ACTION_QUICK_ADD) ?: ACTION_QUICK_ADD

    @JvmStatic
    fun setNotificationRightAction(context: Context, action: String) {
        prefs(context).edit().putString(KEY_NOTIF_RIGHT_ACTION, action).apply()
    }

    @JvmStatic
    fun isAutoHealAccessibilityEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_HEAL_A11Y, false)

    @JvmStatic
    fun setAutoHealAccessibilityEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_HEAL_A11Y, enabled).apply()
    }

    @JvmStatic
    fun isRootKeepAliveEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ROOT_KEEP_ALIVE, false)

    @JvmStatic
    fun setRootKeepAliveEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ROOT_KEEP_ALIVE, enabled).apply()
    }
}
