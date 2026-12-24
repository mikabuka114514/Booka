package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import com.google.android.accessibility.selecttospeak.SelectToSpeakService

/**
 * 桌面快捷方式「一键截图识别」入口：
 * 触发无障碍截屏识账后立即关闭；若无障碍未运行，则跳转到系统无障碍设置页。
 */
class ScreenshotQuickScanActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val triggered = try {
            SelectToSpeakService.requestManualScreenshotScan()
        } catch (_: Throwable) {
            false
        }
        if (!triggered) {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Throwable) {
            }
        }
        finish()
    }
}
