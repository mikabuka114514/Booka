package com.example.budgetapp.capture

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import com.example.budgetapp.MyApplication
import com.example.budgetapp.service.ScreenCaptureService
import com.example.budgetapp.ui.AuthActivity
import com.example.budgetapp.util.AppLock

/**
 * 轻量透明入口：根据「截图方式」直接启动 Shizuku / Root 截图。
 * 不再静态声明 MediaProjection，避免被银行 App 风控拦截。不会在最近任务留下卡片。
 */
class CaptureActivity : ComponentActivity() {
    private var fromAccessibilityShortcut = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppLock.isPasswordSet(this) && !MyApplication.isUnlocked) {
            Toast.makeText(this, "请先解锁布卡记账后再截图识别", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, AuthActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            finish()
            overridePendingTransition(0, 0)
            return
        }
        if (isAiScanDeepLink(intent) && isInDeepLinkCooldown()) {
            finish()
            overridePendingTransition(0, 0)
            return
        }
        fromAccessibilityShortcut = intent.getBooleanExtra(
            ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, false
        )
        startCaptureForCurrentMode()
    }

    private fun isAiScanDeepLink(intent: Intent?): Boolean {
        val data = intent?.data ?: return false
        return Intent.ACTION_VIEW == intent.action &&
            "booka".equals(data.scheme, ignoreCase = true) &&
            "ai-scan".equals(data.host, ignoreCase = true)
    }

    private fun isInDeepLinkCooldown(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastDeepLinkTriggerMs
        if (lastDeepLinkTriggerMs > 0L && elapsed in 0L until DEEP_LINK_COOLDOWN_MS) {
            return true
        }
        lastDeepLinkTriggerMs = now
        return false
    }

    private fun startCaptureForCurrentMode() {
        val mode = CaptureSettings.getMode(this)
        val useRoot = mode == CaptureSettings.MODE_ROOT && CaptureSettings.isRootReady()
        val useShizuku = mode == CaptureSettings.MODE_SHIZUKU && CaptureSettings.isShizukuReady()

        if (!useRoot && !useShizuku) {
            val hint = if (mode == CaptureSettings.MODE_ROOT) {
                "Root 不可用，请检查授权或在「截图方式」中切换方案"
            } else {
                "Shizuku 未授权，请先启动并授权 Shizuku"
            }
            Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
            finish()
            overridePendingTransition(0, 0)
            return
        }

        val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
            putExtra(ScreenCaptureService.EXTRA_USE_ROOT, useRoot)
            putExtra(ScreenCaptureService.EXTRA_USE_SHIZUKU, useShizuku)
            putExtra(ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, fromAccessibilityShortcut)
        }
        try {
            ContextCompat.startForegroundService(this, serviceIntent)
        } catch (t: Throwable) {
            Toast.makeText(this, "无法启动截图服务：${t.message ?: "系统限制"}", Toast.LENGTH_LONG).show()
        }
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val DEEP_LINK_COOLDOWN_MS = 4000L
        @Volatile
        private var lastDeepLinkTriggerMs = 0L

        @JvmStatic
        fun createIntent(context: Context, fromAccessibilityShortcut: Boolean = false): Intent =
            Intent(context, CaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(ScreenCaptureService.EXTRA_FROM_ACCESSIBILITY_SHORTCUT, fromAccessibilityShortcut)
            }
    }
}
