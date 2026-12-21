package com.example.budgetapp.util

import android.content.Context

/**
 * 底部「记一笔」按钮长按动作。
 *
 * 默认使用语音记账：Like 2.0.8 的长按加号语音入口在 Tally 中复用
 * AiChatActivity 已有的录音/转写链路，不另起一套 ASR。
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
            .getString(KEY_LONG_PRESS_ACTION, ACTION_VOICE) ?: ACTION_VOICE
        return if (value in actions) value else ACTION_VOICE
    }

    fun set(context: Context, action: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LONG_PRESS_ACTION, if (action in actions) action else ACTION_VOICE)
            .apply()
    }

    fun labelOf(action: String): String {
        val index = actions.indexOf(action).let { if (it >= 0) it else 0 }
        return labels[index]
    }

    fun actionAt(index: Int): String = actions.getOrElse(index) { ACTION_VOICE }
}
