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
    private const val SHIZUKU_BINDER_WAIT_MS = 1200L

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
        ShizukuManager.waitForShizukuBinder(context, SHIZUKU_BINDER_WAIT_MS)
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

        val secureSettingsOk = hasWriteSecureSettings(context) || runFirstShizukuOk(
            listOf(
                arrayOf("pm", "grant", "--user", userId, pkg, Manifest.permission.WRITE_SECURE_SETTINGS),
                arrayOf("pm", "grant", pkg, Manifest.permission.WRITE_SECURE_SETTINGS),
                arrayOf("cmd", "package", "grant", "--user", userId, pkg, Manifest.permission.WRITE_SECURE_SETTINGS),
                arrayOf("cmd", "package", "grant", pkg, Manifest.permission.WRITE_SECURE_SETTINGS),
            )
        )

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
        runFirstShizukuOk(
            listOf(
                arrayOf("pm", "grant", "--user", userId, pkg, Manifest.permission.SYSTEM_ALERT_WINDOW),
                arrayOf("pm", "grant", pkg, Manifest.permission.SYSTEM_ALERT_WINDOW),
                arrayOf("cmd", "appops", "set", "--user", userId, pkg, "SYSTEM_ALERT_WINDOW", "allow"),
                arrayOf("cmd", "appops", "set", pkg, "SYSTEM_ALERT_WINDOW", "allow"),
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

    internal fun buildRootHealCommand(component: String): String {
        return "cur=\$(settings get secure enabled_accessibility_services); " +
            "if [ -z \"\$cur\" ] || [ \"\$cur\" = \"null\" ]; then " +
            "settings put secure enabled_accessibility_services '$component'; " +
            "elif ! printf '%s' \"\$cur\" | grep -Fq '$component'; then " +
            "settings put secure enabled_accessibility_services \"\$cur:$component\"; " +
            "fi && settings put secure accessibility_enabled 1"
    }

    internal fun buildRootGrantCommand(pkg: String, component: String, userId: String): String {
        val securePerm = Manifest.permission.WRITE_SECURE_SETTINGS
        val overlayPerm = Manifest.permission.SYSTEM_ALERT_WINDOW
        return "grant_rc=1; " +
            "(pm grant --user $userId $pkg $securePerm >/dev/null 2>&1" +
            " || pm grant $pkg $securePerm >/dev/null 2>&1" +
            " || cmd package grant --user $userId $pkg $securePerm >/dev/null 2>&1" +
            " || cmd package grant $pkg $securePerm >/dev/null 2>&1) && grant_rc=0; " +
            "dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1 ; " +
            "(cmd appops set --user $userId $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1" +
            " || cmd appops set $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1); " +
            "(cmd appops set --user $userId $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1" +
            " || cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1); " +
            "(am set-standby-bucket --user $userId $pkg active >/dev/null 2>&1" +
            " || am set-standby-bucket $pkg active >/dev/null 2>&1); " +
            "(pm grant --user $userId $pkg $overlayPerm >/dev/null 2>&1" +
            " || pm grant $pkg $overlayPerm >/dev/null 2>&1" +
            " || cmd appops set --user $userId $pkg SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1" +
            " || cmd appops set $pkg SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1); " +
            "a11y_rc=1; (${buildRootHealCommand(component)}) && a11y_rc=0; " +
            "[ \"\$grant_rc\" -eq 0 ] || [ \"\$a11y_rc\" -eq 0 ]"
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
        val userId = (Process.myUid() / 100000).toString()
        val cmd = buildRootGrantCommand(pkg, component, userId)
        val (ok, output) = execRoot(cmd, timeoutMs = 12000L)
        if (!ok) {
            val detail = if (output.isNotBlank()) "（$output）" else ""
            return ActionResult(false, "Root 授权未通过$detail")
        }
        KeepAliveSettings.setRootKeepAliveEnabled(context, true)
        return if (hasWriteSecureSettings(context)) {
            ActionResult(true, "已通过 Root 完成保活授权与无障碍恢复")
        } else {
            ActionResult(true, "Root 保活与自愈已生效，但 WRITE_SECURE_SETTINGS 未生效，可改用 Shizuku 授权或通过 ADB 授予")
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
        ShizukuManager.waitForShizukuBinder(context, SHIZUKU_BINDER_WAIT_MS)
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
