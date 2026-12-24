package com.example.budgetapp.keepalive

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.budgetapp.util.ShizukuManager
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 特权保活与无障碍自愈工具：
 * 1. 通过 Shizuku 或 Root 一次性授予 WRITE_SECURE_SETTINGS、电池白名单、appops 与 active 待机分组；
 * 2. 授权后即使 Shizuku 重启掉线，也可直接写 Settings.Secure 合并恢复无障碍服务；
 * 3. Root（su）作为可选兜底通道，带超时控制与参数正则校验。
 */
object PrivilegedKeepAliveHelper {
    const val SELECT_TO_SPEAK_CLASS = "com.google.android.accessibility.selecttospeak.SelectToSpeakService"

    private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9._]+$")
    private val COMPONENT_REGEX = Regex("^[a-zA-Z0-9._$/]+$")

    private val SU_PATHS = listOf(
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/magisk/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
    )

    data class ActionResult(val ok: Boolean, val message: String)

    @JvmStatic
    fun a11yComponent(context: Context): String = "${context.packageName}/$SELECT_TO_SPEAK_CLASS"

    @JvmStatic
    fun isValidPackage(pkg: String): Boolean = PACKAGE_REGEX.matches(pkg)

    @JvmStatic
    fun isValidComponent(component: String): Boolean = COMPONENT_REGEX.matches(component)

    /**
     * 将目标无障碍组件安全合并到现有的 enabled_accessibility_services 字符串中，保留顺序并去重。
     */
    @JvmStatic
    fun mergeAccessibilityServices(current: String?, component: String): String {
        val services = LinkedHashSet<String>()
        if (!current.isNullOrBlank() && !current.equals("null", ignoreCase = true)) {
            current.split(':').forEach { part ->
                val trimmed = part.trim()
                if (trimmed.isNotEmpty() && !trimmed.equals("null", ignoreCase = true)) {
                    services.add(trimmed)
                }
            }
        }
        if (component.isNotBlank()) {
            services.add(component.trim())
        }
        return services.joinToString(":")
    }

    @JvmStatic
    fun hasWriteSecureSettings(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    @JvmStatic
    fun isRootAvailable(): Boolean = SU_PATHS.any { path ->
        try {
            File(path).exists()
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun healAccessibilityViaSecureSettings(context: Context): Boolean {
        if (!hasWriteSecureSettings(context)) return false
        return try {
            val cr = context.contentResolver
            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val merged = mergeAccessibilityServices(current, a11yComponent(context))
            val ok1 = Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, merged)
            val ok2 = Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            ok1 && ok2
        } catch (_: Throwable) {
            false
        }
    }

    private fun runFirstShizukuOk(commands: List<Array<String>>): Boolean {
        for (cmd in commands) {
            if (ShizukuManager.execCommandOk(cmd)) return true
        }
        return false
    }

    @JvmStatic
    fun grantViaShizuku(context: Context): ActionResult {
        if (!ShizukuManager.isShizukuAvailable()) {
            return ActionResult(false, "Shizuku 服务未运行，请先启动 Shizuku")
        }
        if (!ShizukuManager.hasShizukuPermission()) {
            return ActionResult(false, "尚未授予 Shizuku 权限，请先点击授权")
        }
        val pkg = context.packageName
        if (!isValidPackage(pkg)) {
            return ActionResult(false, "非法包名：$pkg")
        }
        val userId = (Process.myUid() / 100000).toString()

        val secureSettingsOk = runFirstShizukuOk(
            listOf(
                arrayOf("pm", "grant", "--user", userId, pkg, Manifest.permission.WRITE_SECURE_SETTINGS),
                arrayOf("pm", "grant", pkg, Manifest.permission.WRITE_SECURE_SETTINGS),
            )
        ) || hasWriteSecureSettings(context)

        ShizukuManager.execCommandOk(arrayOf("dumpsys", "deviceidle", "whitelist", "+$pkg"))
        runFirstShizukuOk(
            listOf(
                arrayOf("cmd", "appops", "set", "--user", userId, pkg, "RUN_IN_BACKGROUND", "allow"),
                arrayOf("cmd", "appops", "set", pkg, "RUN_IN_BACKGROUND", "allow"),
            )
        )
        runFirstShizukuOk(
            listOf(
                arrayOf("cmd", "appops", "set", "--user", userId, pkg, "RUN_ANY_IN_BACKGROUND", "allow"),
                arrayOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow"),
            )
        )
        runFirstShizukuOk(
            listOf(
                arrayOf("am", "set-standby-bucket", "--user", userId, pkg, "active"),
                arrayOf("am", "set-standby-bucket", pkg, "active"),
            )
        )

        val healed = if (ShizukuManager.isAccessibilityRunning(context)) {
            true
        } else {
            healAccessibilityViaSecureSettings(context) || ShizukuManager.enableAccessibilityService(context)
        }

        return if (secureSettingsOk) {
            ActionResult(
                true,
                if (healed) "已通过 Shizuku 完成保活授权并确保无障碍开启" else "已完成保活与自愈权限授权"
            )
        } else {
            ActionResult(false, "已尝试保活设置，但 WRITE_SECURE_SETTINGS 授权失败")
        }
    }

    @JvmStatic
    fun execRoot(command: String, timeoutMs: Long = 8000L): Pair<Boolean, String> {
        return try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                return false to "Root 命令执行超时"
            }
            val output = process.inputStream.bufferedReader().use { it.readText().trim() }
            val ok = process.exitValue() == 0
            ok to output
        } catch (t: Throwable) {
            false to (t.message ?: "未检测到 Root 权限")
        }
    }

    private fun buildRootHealCommand(component: String): String {
        return "cur=\$(settings get secure enabled_accessibility_services); " +
            "if [ -z \"\$cur\" ] || [ \"\$cur\" = \"null\" ]; then " +
            "settings put secure enabled_accessibility_services '$component'; " +
            "elif ! printf '%s' \"\$cur\" | grep -Fq '$component'; then " +
            "settings put secure enabled_accessibility_services \"\$cur:$component\"; " +
            "fi; settings put secure accessibility_enabled 1"
    }

    @JvmStatic
    fun healAccessibilityViaRoot(context: Context): Boolean {
        val component = a11yComponent(context)
        if (!isValidComponent(component)) return false
        val (ok, _) = execRoot(buildRootHealCommand(component))
        return ok
    }

    @JvmStatic
    fun grantViaRoot(context: Context): ActionResult {
        val pkg = context.packageName
        val component = a11yComponent(context)
        if (!isValidPackage(pkg) || !isValidComponent(component)) {
            return ActionResult(false, "非法包名或组件名")
        }
        if (!isRootAvailable()) {
            return ActionResult(false, "未检测到 Root 环境")
        }
        val cmd = "pm grant $pkg ${Manifest.permission.WRITE_SECURE_SETTINGS} ; " +
            "dumpsys deviceidle whitelist +$pkg ; " +
            "cmd appops set $pkg RUN_IN_BACKGROUND allow ; " +
            "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow ; " +
            "am set-standby-bucket $pkg active ; " +
            buildRootHealCommand(component)
        val (ok, output) = execRoot(cmd)
        return if (ok) {
            KeepAliveSettings.setRootKeepAliveEnabled(context, true)
            ActionResult(true, "已通过 Root 完成保活授权与无障碍恢复")
        } else {
            val detail = if (output.isNotBlank()) "（$output）" else ""
            ActionResult(false, "Root 授权未通过$detail")
        }
    }

    @JvmStatic
    @JvmOverloads
    fun selfHealAccessibilityIfNeeded(
        context: Context,
        allowRoot: Boolean = KeepAliveSettings.isRootKeepAliveEnabled(context),
    ): ActionResult {
        if (ShizukuManager.isAccessibilityRunning(context)) {
            AccessibilityExitTracker.recordRestored(context, "无障碍服务正在运行")
            return ActionResult(true, "无障碍服务正在运行")
        }
        if (healAccessibilityViaSecureSettings(context)) {
            AccessibilityExitTracker.recordRestored(context, "WRITE_SECURE_SETTINGS 自动恢复")
            return ActionResult(true, "已通过 WRITE_SECURE_SETTINGS 自动恢复无障碍服务")
        }
        if (ShizukuManager.hasShizukuPermission()) {
            val ok = ShizukuManager.enableAccessibilityService(context)
            val msg = if (ok) "已通过 Shizuku 恢复无障碍服务" else "Shizuku 恢复无障碍服务失败"
            if (ok) AccessibilityExitTracker.recordRestored(context, msg) else AccessibilityExitTracker.recordHealFailed(context, msg)
            return ActionResult(ok, msg)
        }
        if (allowRoot && isRootAvailable()) {
            val ok = healAccessibilityViaRoot(context)
            val msg = if (ok) "已通过 Root 恢复无障碍服务" else "Root 恢复无障碍服务失败"
            if (ok) AccessibilityExitTracker.recordRestored(context, msg) else AccessibilityExitTracker.recordHealFailed(context, msg)
            return ActionResult(ok, msg)
        }
        val failMsg = "无可用自愈通道，请先通过 Shizuku 或 Root 授权"
        AccessibilityExitTracker.recordHealFailed(context, failMsg)
        return ActionResult(false, failMsg)
    }
}
