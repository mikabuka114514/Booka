package com.example.budgetapp.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.budgetapp.service.KeepAliveService
import java.util.concurrent.Executors

/** 重启设备或应用更新后，在用户已开启保活或无障碍自愈的前提下恢复后台服务。 */
class KeepAliveBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val appContext = context.applicationContext
        try {
            KeepAliveService.startIfEnabled(appContext)
        } catch (t: Throwable) {
            Log.w("TallyKeepAliveBoot", "restart keep-alive service failed", t)
        }
        try {
            com.example.budgetapp.capture.ScreenshotBubbleWatcher.startIfEnabled(appContext)
        } catch (t: Throwable) {
            Log.w("TallyKeepAliveBoot", "restart screenshot bubble service failed", t)
        }
        if (KeepAliveSettings.isAutoHealAccessibilityEnabled(appContext)) {
            val pendingResult = goAsync()
            executor.execute {
                try {
                    val result = PrivilegedKeepAliveHelper.selfHealAccessibilityIfNeeded(appContext)
                    Log.i("TallyKeepAliveBoot", "auto-heal result: ok=${result.ok}, msg=${result.message}")
                } catch (t: Throwable) {
                    Log.w("TallyKeepAliveBoot", "auto-heal accessibility failed", t)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()
    }
}
