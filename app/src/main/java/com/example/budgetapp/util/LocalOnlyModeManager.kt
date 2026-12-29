package com.example.budgetapp.util

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.budgetapp.widget.WidgetUtils

/**
 * 全局「纯本地模式」管理器：
 * - 开启后隐藏应用内需要联网的云端入口（WebDAV 云端备份、云端 AI 配置等）
 * - 同时在底层短路 WebDAV 自动同步与手动传输、在线实时汇率、AA 多人云端同步/WebSocket 与远端 AI 请求
 * - 保留本机回环服务（如 MobiInfer `127.0.0.1`）与本地向量模型可用，确保零主动外网连接。
 */
object LocalOnlyModeManager {
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_LOCAL_ONLY_MODE = "local_only_mode_enabled"

    @Volatile
    private var initialized = false

    @Volatile
    private var activeSnapshot = false

    var isLocalOnly by mutableStateOf(false)
        private set

    @JvmStatic
    fun ensureInit(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val enabled = sp.getBoolean(KEY_LOCAL_ONLY_MODE, false)
            isLocalOnly = enabled
            activeSnapshot = enabled
            initialized = true
        }
    }

    @JvmStatic
    fun isLocalOnlyActive(): Boolean = activeSnapshot

    @JvmStatic
    fun isEnabled(context: Context): Boolean {
        ensureInit(context)
        return activeSnapshot
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        ensureInit(context)
        activeSnapshot = enabled
        isLocalOnly = enabled
        val appCtx = context.applicationContext
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ed = sp.edit().putBoolean(KEY_LOCAL_ONLY_MODE, enabled)
        // 若此前快捷按钮设为「直接进入AI记账助手」(2)，开启纯本地模式时自动回退到「进入账单详情页」(0)
        if (enabled && sp.getInt("quick_record_mode", 0) == 2) {
            ed.putInt("quick_record_mode", 0)
        }
        ed.apply()
        try {
            WidgetUtils.updateAllWidgets(appCtx)
        } catch (_: Throwable) {
        }
    }
}
