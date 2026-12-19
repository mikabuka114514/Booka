package com.example.budgetapp.miuix

import android.content.Context
import android.widget.Toast
import com.example.budgetapp.util.BookkeepingToastHelper

/**
 * Miuix 统一轻提示入口：
 * - 有悬浮窗权限时复用 `BookkeepingToastHelper` 的 OS4 柔光玻璃胶囊 Toast（无 FLAG_BLUR_BEHIND）；
 * - 无权限或空上下文时安全回退至系统 Toast，避免在后台或不同 ROM 上被拦截。
 */
object MiuixToastHelper {

    @JvmStatic
    @JvmOverloads
    fun show(context: Context?, message: CharSequence?, duration: Int = Toast.LENGTH_SHORT) {
        if (context == null || message.isNullOrEmpty()) return
        val text = message.toString()
        if (duration == Toast.LENGTH_LONG) {
            // 长提示直接走系统 Toast 以保证足够阅读时长
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show()
            return
        }
        BookkeepingToastHelper.showMessage(context, text)
    }

    @JvmStatic
    fun showShort(context: Context?, message: CharSequence?) = show(context, message, Toast.LENGTH_SHORT)

    @JvmStatic
    fun showLong(context: Context?, message: CharSequence?) = show(context, message, Toast.LENGTH_LONG)
}
