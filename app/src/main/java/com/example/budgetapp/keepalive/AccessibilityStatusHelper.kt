package com.example.budgetapp.keepalive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.budgetapp.miuix.MiuixToastHelper
import com.example.budgetapp.util.ShizukuManager

/**
 * 统一判断无障碍服务运行状态，并提供 ColorOS / OPPO / 一加 / 真我 常见的
 * 权限解除与后台保活设置安全跳转（带多层 fallback，避免不同系统版本崩溃）。
 */
object AccessibilityStatusHelper {

    enum class Status {
        RUNNING,
        SWITCH_OFF,
        ENABLED_BUT_UNBOUND,
    }

    const val DISCLOSURE_TEXT =
        "自动记账通过无障碍节点读取微信、支付宝等支持的支付应用当前页面可见文字，提取金额、商户、账户与时间。\n\n" +
            "淘宝闪购或京东订单详情缺少必要节点时，会截取当前订单界面做 OCR 核验。仅在本机处理，截图不保存，不会上传屏幕内容，不代你点击或支付。\n\n" +
            "手动选图、拍照或分享截图时使用 OCR。"

    @JvmStatic
    fun getStatus(context: Context): Status {
        val running = try {
            ShizukuManager.isAccessibilityRunning(context)
        } catch (_: Throwable) {
            false
        }
        if (running) return Status.RUNNING

        val enabledInSecure = isEnabledInSecureSettings(context)
        return if (enabledInSecure) Status.ENABLED_BUT_UNBOUND else Status.SWITCH_OFF
    }

    private fun isEnabledInSecureSettings(context: Context): Boolean {
        return try {
            val raw = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val pkg = context.packageName
            raw.split(':').any { entry ->
                entry.startsWith("$pkg/") && entry.contains("SelectToSpeakService")
            }
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun statusTitle(status: Status): String = when (status) {
        Status.RUNNING -> "无障碍自动记账运行中"
        Status.SWITCH_OFF -> "无障碍开关已关闭"
        Status.ENABLED_BUT_UNBOUND -> "无障碍服务已断开（未绑定）"
    }

    @JvmStatic
    fun statusSummary(status: Status): String = when (status) {
        Status.RUNNING -> "当前可正常读取支持的支付页面文字并弹窗确认记账"
        Status.SWITCH_OFF -> "系统无障碍开关未开启，点击前往开启自动记账"
        Status.ENABLED_BUT_UNBOUND -> "系统开关仍为开启，但服务进程被回收；重新开关一次或解除后台限制即可恢复"
    }

    @JvmStatic
    fun isColorOs(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        if (manufacturer.contains("oppo") || manufacturer.contains("oneplus") || manufacturer.contains("realme") ||
            brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme")
        ) {
            return true
        }
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            val oplus = get.invoke(null, "ro.build.version.oplusrom", "") as? String
            val colorOs = get.invoke(null, "ro.build.version.opporom", "") as? String
            return !oplus.isNullOrBlank() || !colorOs.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun openAccessibilitySettings(context: Context) {
        tryStart(
            context,
            listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
            fallbackMessage = "无法打开无障碍设置，请手动前往系统设置",
        )
    }

    @JvmStatic
    fun openAppDetails(context: Context) {
        tryStart(
            context,
            listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            ),
            fallbackMessage = "无法打开应用详情，请手动前往系统设置",
        )
    }

    @JvmStatic
    fun openBatteryOptimization(context: Context) {
        tryStart(
            context,
            listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                },
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                },
            ),
            fallbackMessage = "无法打开电池优化设置，请手动前往系统设置",
        )
    }

    @JvmStatic
    fun openColorOsAutoStart(context: Context) {
        val pkg = context.packageName
        val candidates = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.startupapp.StartupAppListActivity",
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.oplus.safecenter",
                    "com.oplus.safecenter.permission.startup.StartupAppListActivity",
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.oppo.safe",
                    "com.oppo.safe.permission.startup.StartupAppListActivity",
                )
            ),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
            },
        )
        tryStart(
            context,
            candidates,
            fallbackMessage = "未能直达自启动页，请前往应用详情 → 权限/自启动手动开启",
        )
    }

    @JvmStatic
    fun openAutoRevokeSettings(context: Context) {
        val pkg = context.packageName
        val candidates = listOf(
            Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS).apply {
                data = Uri.parse("package:$pkg")
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
            },
        )
        tryStart(
            context,
            candidates,
            fallbackMessage = "无法打开权限管理页，请在应用详情中关闭「暂停未使用应用活动」",
        )
    }

    private fun tryStart(context: Context, intents: List<Intent>, fallbackMessage: String) {
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
        try {
            MiuixToastHelper.showLong(context, fallbackMessage)
        } catch (_: Throwable) {
        }
    }
}
