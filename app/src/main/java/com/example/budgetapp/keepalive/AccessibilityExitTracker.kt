package com.example.budgetapp.keepalive

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 记录最近一次无障碍服务断线与自愈状态，供保活通知和设置页诊断展示。
 */
object AccessibilityExitTracker {
    private const val PREFS_NAME = "accessibility_exit_tracker"
    private const val KEY_LAST_EXIT_TIME = "last_exit_time"
    private const val KEY_LAST_EXIT_REASON = "last_exit_reason"
    private const val KEY_LAST_HEAL_RESULT = "last_heal_result"
    private const val KEY_CURRENTLY_DISCONNECTED = "currently_disconnected"

    @JvmStatic
    fun recordDisconnected(context: Context, reason: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val alreadyDisconnected = prefs.getBoolean(KEY_CURRENTLY_DISCONNECTED, false)
        val editor = prefs.edit()
            .putBoolean(KEY_CURRENTLY_DISCONNECTED, true)
            .putString(KEY_LAST_EXIT_REASON, reason)
        if (!alreadyDisconnected) {
            editor.putLong(KEY_LAST_EXIT_TIME, System.currentTimeMillis())
        }
        editor.apply()
    }

    @JvmStatic
    fun recordRestored(context: Context, result: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CURRENTLY_DISCONNECTED, false)
            .putString(KEY_LAST_HEAL_RESULT, result)
            .apply()
    }

    @JvmStatic
    fun recordHealFailed(context: Context, result: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_HEAL_RESULT, result)
            .apply()
    }

    @JvmStatic
    fun latestSummary(context: Context): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val exitTime = prefs.getLong(KEY_LAST_EXIT_TIME, 0L)
        if (exitTime <= 0L) return null
        val timeText = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(exitTime))
        val reason = prefs.getString(KEY_LAST_EXIT_REASON, "").orEmpty()
        val heal = prefs.getString(KEY_LAST_HEAL_RESULT, "").orEmpty()
        return buildString {
            append(timeText)
            if (reason.isNotBlank()) append(" ").append(reason)
            if (heal.isNotBlank()) append("（").append(heal).append("）")
        }
    }
}
