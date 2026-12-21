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
