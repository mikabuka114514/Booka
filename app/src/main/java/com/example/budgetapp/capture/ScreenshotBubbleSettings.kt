package com.example.budgetapp.capture

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * 「截图后右下角显示 AI 记账小按钮」开关与所需权限的本地偏好（沿用原偏好 key 兼容旧配置）。
 * 与 CaptureSettings 共用 capture_settings 偏好文件，但使用独立 key，不影响其余截图设置。
 */
object ScreenshotBubbleSettings {
    private const val PREFS = "capture_settings"
    private const val KEY_BUBBLE_ENABLED = "screenshot_ai_bubble_enabled"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BUBBLE_ENABLED, false)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BUBBLE_ENABLED, enabled).apply()
    }

    /** 悬浮窗权限（显示在其他应用上层），用于截屏后弹出「AI 记账」小按钮。 */
    @JvmStatic
    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    /** 读取系统截图文件所需权限名：Android 13+ 为 READ_MEDIA_IMAGES，否则为 READ_EXTERNAL_STORAGE。 */
    @JvmStatic
    fun mediaPermissionName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    @JvmStatic
    fun hasMediaPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, mediaPermissionName()) == PackageManager.PERMISSION_GRANTED

    @JvmStatic
    fun isReady(context: Context): Boolean =
        canDrawOverlays(context) && hasMediaPermission(context)
}
