package com.example.budgetapp.util

import android.content.Context

/**
 * 底部「记一笔」按钮长按动作。
 *
 * 默认使用 AI 聊天，避免长按加号按钮自动触发录音。
 */
object RecordEntryGesturePrefs {
    private const val PREFS = "app_prefs"
    private const val KEY_LONG_PRESS_ACTION = "record_long_press_action"

    const val ACTION_VOICE = "voice"
    const val ACTION_AI_CHAT = "ai_chat"
    const val ACTION_TEMPLATE = "template"

    private val actions = listOf(ACTION_VOICE, ACTION_AI_CHAT, ACTION_TEMPLATE)
    val labels = listOf("AI 语音记账", "AI 聊天", "记账模板")

    fun get(context: Context): String {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LONG_PRESS_ACTION, ACTION_AI_CHAT) ?: ACTION_AI_CHAT
        return if (value in actions) value else ACTION_AI_CHAT
    }

    fun set(context: Context, action: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LONG_PRESS_ACTION, if (action in actions) action else ACTION_AI_CHAT)
            .apply()
    }

    fun labelOf(action: String): String {
        val index = actions.indexOf(action).let { if (it >= 0) it else 1 }
        return labels[index]
    }

    fun actionAt(index: Int): String = actions.getOrElse(index) { ACTION_AI_CHAT }
}

/**
 * 「记一笔」入口按钮位置。
 * 顶栏右上角 / 右下角悬浮按钮（底栏上方）/ 底栏右侧圆形按钮（与底栏同高并排）。
 */
object QuickAddButtonPlacement {
    const val TOP_BAR = 0
    const val FLOATING = 1
    const val DOCK_SIDE = 2

    private const val PREFS = "app_prefs"
    private const val KEY_PLACEMENT = "quick_add_button_placement"
    private const val LEGACY_KEY_FAB = "quick_add_fab_enabled"

    val labels = listOf("顶栏右上角", "右下角悬浮按钮", "底栏右侧圆形按钮")

    fun get(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_PLACEMENT)) {
            return prefs.getInt(KEY_PLACEMENT, DOCK_SIDE).coerceIn(TOP_BAR, DOCK_SIDE)
        }
        // 兼容旧布尔开关：仅用户明确保存过旧值时沿用，未设置过时默认使用底栏右侧圆形按钮
        if (prefs.contains(LEGACY_KEY_FAB)) {
            return if (prefs.getBoolean(LEGACY_KEY_FAB, false)) FLOATING else TOP_BAR
        }
        return DOCK_SIDE
    }

    fun set(context: Context, placement: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PLACEMENT, placement.coerceIn(TOP_BAR, DOCK_SIDE))
            .apply()
    }
}
