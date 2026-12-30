package com.example.budgetapp.miuix

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.budgetapp.capture.AccessibilityShortcutHelper
import com.example.budgetapp.capture.CaptureActivity
import com.example.budgetapp.capture.CaptureSettings
import com.example.budgetapp.capture.ScreenshotBubbleSettings
import com.example.budgetapp.keepalive.AccessibilityExitTracker
import com.example.budgetapp.keepalive.AccessibilityStatusHelper
import com.example.budgetapp.keepalive.KeepAliveSettings
import com.example.budgetapp.keepalive.PrivilegedKeepAliveHelper
import com.example.budgetapp.recognition.RecognitionSettings
import com.example.budgetapp.service.AccessibilityGuardWorker
import com.example.budgetapp.service.KeepAliveService
import com.example.budgetapp.capture.ScreenshotBubbleWatcher
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.AiScan
import top.yukonga.miuix.kmp.icon.symbol.SettingsFill
import top.yukonga.miuix.kmp.icon.symbol.BatteryPowerSavingMode
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Maintenance
import top.yukonga.miuix.kmp.icon.symbol.NotificationsFill
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.NotificationsStatusBar
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.ScreenCapture
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheck
import top.yukonga.miuix.kmp.icon.symbol.SecurityCheckFill
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.ToggleControlShortcut
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import com.example.budgetapp.design.BookaTheme as MiuixTheme

// =========================================================================
// 截图方式
// =========================================================================

@Composable
fun MiuixScreenshotSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(CaptureSettings.getMode(context)) }
    var noPrompt by remember { mutableStateOf(CaptureSettings.isNoPromptEnabled(context)) }
    var shortcut by remember { mutableStateOf(CaptureSettings.isVolumeShortcutEnabled(context)) }
    var shizukuReady by remember { mutableStateOf(false) }
    var rootReady by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(true) }
    var updating by remember { mutableStateOf(false) }
    var bubbleEnabled by remember { mutableStateOf(ScreenshotBubbleSettings.isEnabled(context)) }
    var overlayGranted by remember { mutableStateOf(ScreenshotBubbleSettings.canDrawOverlays(context)) }
    var mediaGranted by remember { mutableStateOf(ScreenshotBubbleSettings.hasMediaPermission(context)) }

    suspend fun refreshAvailability() {
        val sh = withContext(Dispatchers.IO) { CaptureSettings.isShizukuReady() }
        val root = withContext(Dispatchers.IO) { CaptureSettings.isRootReady() }
        shizukuReady = sh
        rootReady = root
        checking = false
        val bubblePrefEnabled = ScreenshotBubbleSettings.isEnabled(context)
        val overlayNow = ScreenshotBubbleSettings.canDrawOverlays(context)
        val mediaNow = ScreenshotBubbleSettings.hasMediaPermission(context)
        bubbleEnabled = bubblePrefEnabled
        overlayGranted = overlayNow
        mediaGranted = mediaNow
        if (bubblePrefEnabled && mediaNow && overlayNow) {
            ScreenshotBubbleWatcher.startIfEnabled(context)
        }
        val stored = CaptureSettings.getMode(context)
        if (stored == CaptureSettings.MODE_SHIZUKU && !sh && root) {
            CaptureSettings.setMode(context, CaptureSettings.MODE_ROOT)
            mode = CaptureSettings.MODE_ROOT
        } else if (stored == CaptureSettings.MODE_ROOT && !root && sh) {
            CaptureSettings.setMode(context, CaptureSettings.MODE_SHIZUKU)
            mode = CaptureSettings.MODE_SHIZUKU
        }
        if (CaptureSettings.isNoPromptEnabled(context)) {
            CaptureSettings.setNoPromptEnabled(context, false)
            noPrompt = false
        }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refreshAvailability()
                delay(1500)
            }
        }
    }

    val shortcutEnabled = !updating && (
        (mode == CaptureSettings.MODE_ROOT && rootReady) ||
            (mode == CaptureSettings.MODE_SHIZUKU && shizukuReady)
        )

    val shortcutSummary = when {
        mode == CaptureSettings.MODE_ROOT && rootReady ->
            "通过 Root 一键配置无障碍快捷方式，启用后可使用音量+ -键快捷触发截图识别"
        mode == CaptureSettings.MODE_SHIZUKU && shizukuReady ->
            "通过 Shizuku 一键配置无障碍快捷方式，启用后可使用音量+ -键快捷触发截图识别"
        else -> "当前方案不可用，请检查 Root/Shizuku 状态"
    }

    val selectMode: (Int) -> Unit = { index ->
        val target = CaptureSettings.MODES.getOrElse(index) { CaptureSettings.MODE_SHIZUKU }
        val available = when (target) {
            CaptureSettings.MODE_SHIZUKU -> shizukuReady
            CaptureSettings.MODE_ROOT -> rootReady
            else -> false
        }
        if (!available) {
            MiuixToastHelper.showShort(context, if (target == CaptureSettings.MODE_ROOT) "未检测到可用的 Root 权限" else "请先启动并授权 Shizuku")
        } else if (target != mode) {
            HapticUtils.tap(hostView)
            mode = target
            CaptureSettings.setMode(context, target)
        }
    }

    val toggleShortcut: (Boolean) -> Unit = { checked ->
        if (!updating && shortcutEnabled) {
            HapticUtils.toggle(hostView, checked)
            scope.launch {
                updating = true
                CaptureSettings.setSkipNextAccessibilityConnect(context, checked)
                val ok = withContext(Dispatchers.IO) {
                    when {
                        mode == CaptureSettings.MODE_ROOT -> if (checked) {
                            AccessibilityShortcutHelper.configureShortcutWithRoot(context)
                        } else {
                            AccessibilityShortcutHelper.disableServiceWithRoot(context)
                        }
                        mode == CaptureSettings.MODE_SHIZUKU -> if (checked) {
                            AccessibilityShortcutHelper.configureShortcutWithShizuku(context)
                        } else {
                            AccessibilityShortcutHelper.disableServiceWithShizuku(context)
                        }
                        else -> false
                    }
                }
                updating = false
                if (ok) {
                    CaptureSettings.setVolumeShortcutEnabled(context, checked)
                    shortcut = checked
                    MiuixToastHelper.showShort(context, if (checked) "已启用，按音量+ 和音量- 可快捷触发截图" else "已关闭音量键快捷触发")
                } else {
                    CaptureSettings.setSkipNextAccessibilityConnect(context, false)
                    MiuixToastHelper.showLong(context, "配置失败，请检查当前截图方案的权限")
                }
            }
        }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        mediaGranted = granted
        if (granted) {
            MiuixToastHelper.showShort(context, "已授予读取截图权限")
            if (ScreenshotBubbleSettings.isEnabled(context)) {
                ScreenshotBubbleWatcher.start(context)
            }
        } else {
            MiuixToastHelper.showLong(context, "未授予读取相册权限，无法发现新截图")
        }
    }

    val openOverlaySettings: () -> Unit = {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            MiuixToastHelper.showLong(context, "无法打开悬浮窗设置，请手动前往系统设置")
        }
    }

    val toggleBubble: (Boolean) -> Unit = { checked ->
        HapticUtils.toggle(hostView, checked)
        bubbleEnabled = checked
        ScreenshotBubbleSettings.setEnabled(context, checked)
        if (checked) {
            when {
                !overlayGranted -> openOverlaySettings()
                !mediaGranted -> mediaPermissionLauncher.launch(ScreenshotBubbleSettings.mediaPermissionName())
                else -> ScreenshotBubbleWatcher.start(context)
            }
        } else {
            ScreenshotBubbleWatcher.stop(context)
        }
    }

    MiuixAdaptiveScaffold(title = "截图方式", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "截图技术方案")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixDropdownPreference(
                        title = "截图技术方案",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ScreenCapture, Color(0xFF14B8A6)) },
                        items = CaptureSettings.MODE_LABELS.toList(),
                        selectedIndex = CaptureSettings.modeIndex(mode),
                        onSelectedIndexChange = selectMode,
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "音量键快捷触发",
                        summary = shortcutSummary,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.VolumeUp, Color(0xFF2F7BFF)) },
                        checked = shortcut,
                        enabled = shortcutEnabled,
                        onCheckedChange = toggleShortcut,
                    )
                }
            }

            item {
                SmallTitle(text = "系统截图 AI 记账")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "截屏后显示「AI 记账」小按钮",
                        summary = when {
                            bubbleEnabled && mediaGranted && overlayGranted ->
                                "已开启：系统截屏后右下角弹出「✦ AI 记账」小胶囊，点击后才识别并弹出确认窗，10 秒不点自动收起"
                            bubbleEnabled && !overlayGranted ->
                                "还需授予悬浮窗权限，授权后才能在截屏后显示「AI 记账」小按钮"
                            bubbleEnabled ->
                                "还需授予读取截图权限，授权后自动生效"
                            else ->
                                "截屏后在右下角弹出「✦ AI 记账」小按钮，点击才对截图进行识别并弹出确认窗；不点不识别、不打扰"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AiScan, Color(0xFF7B61FF)) },
                        checked = bubbleEnabled,
                        onCheckedChange = toggleBubble,
                    )
                    MiuixArrowPreference(
                        title = "悬浮窗权限",
                        summary = if (overlayGranted) "已授予" else "未授予；显示「AI 记账」小按钮需要此权限",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SmallWindow, Color(0xFFFF8F1F)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            if (!overlayGranted) {
                                openOverlaySettings()
                            } else {
                                MiuixToastHelper.showShort(context, "悬浮窗权限已授予")
                            }
                        },
                    )
                    MiuixArrowPreference(
                        title = "读取截图权限",
                        summary = if (mediaGranted) "已授予" else "未授予；点击授权后才能发现刚截取的屏幕截图",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Photos, Color(0xFF24B54B)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            if (!mediaGranted) {
                                mediaPermissionLauncher.launch(ScreenshotBubbleSettings.mediaPermissionName())
                            } else {
                                MiuixToastHelper.showShort(context, "读取截图权限已授予")
                            }
                        },
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "当前环境",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = when {
                                checking -> "正在检测 Root 与 Shizuku 状态…"
                                mode == CaptureSettings.MODE_ROOT && rootReady -> "Root 可用：由 su 直接执行 screencap，无需每次授权。"
                                mode == CaptureSettings.MODE_SHIZUKU && shizukuReady -> "Shizuku 已授权：由系统权限直接截图，无需共享屏幕弹窗。"
                                else -> "未检测到可用的 Root 或 Shizuku 权限；你仍可使用下方「系统截图 AI 记账」。"
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "白名单式能力校验：当前方案不可用时不会强行截图，也不会用假状态冒充已授权。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            item {
                TextButton(
                    text = "立即测试截图识别",
                    onClick = {
                        HapticUtils.tap(hostView)
                        try {
                            context.startActivity(CaptureActivity.createIntent(context))
                        } catch (t: Throwable) {
                            MiuixToastHelper.showLong(context, "无法启动截图：${t.message}")
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// =========================================================================
// 识别方式
// =========================================================================

@Composable
fun MiuixRecognitionSettingsScreen(
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var mode by remember { mutableStateOf(RecognitionSettings.getMode(context)) }
    val modeIndex = RecognitionSettings.MODES.indexOf(mode).coerceAtLeast(0)

    MiuixAdaptiveScaffold(title = "识别方式", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "识别方式")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixDropdownPreference(
                        title = "识别方式",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Scan, Color(0xFF2F7BFF)) },
                        items = listOf("离线识别", "在线识别"),
                        selectedIndex = modeIndex,
                        onSelectedIndexChange = { index ->
                            val target = RecognitionSettings.MODES.getOrElse(index) { RecognitionSettings.MODE_OFFLINE }
                            mode = target
                            RecognitionSettings.setMode(context, target)
                            HapticUtils.tap(hostView)
                        },
                    )
                }
            }

            if (mode == RecognitionSettings.MODE_OFFLINE) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "离线识别说明",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "离线模式在本机完成取字与账单解析，不发送截图和识别文本。使用 PP-OCRv6 Small 本地 ONNX OCR（ML Kit 仅作低置信度兜底），在设备本地离线识别。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                item {
                    SmallTitle(text = "在线识别服务")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiSetting),
                            title = "AI 记账配置",
                            summary = "配置视觉 / 文本模型、接口地址与 API Key",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Ai, Color(0xFF7B61FF)) },
                            onClick = onOpenAiSettings,
                        )
                    }
                }
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "在线识别说明",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "优先调用已配置的视觉模型；未配置视觉模型或调用失败时，使用本地 OCR + 文本模型；在线模型不可用时自动回退到离线识别，不阻断记账。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 后台隐藏与保活
// =========================================================================

@Composable
fun MiuixKeepAliveSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var keepAlive by remember { mutableStateOf(KeepAliveSettings.isEnabled(context)) }
    var hideRecents by remember { mutableStateOf(KeepAliveSettings.isBackgroundHideRecentsEnabled(context)) }
    var hideForegroundNotification by remember {
        mutableStateOf(KeepAliveSettings.isHideNotificationInForegroundEnabled(context))
    }
    var ignoringBattery by remember { mutableStateOf(false) }
    var writeSecureGranted by remember {
        mutableStateOf(PrivilegedKeepAliveHelper.hasWriteSecureSettings(context))
    }
    var shizukuAvailable by remember { mutableStateOf(ShizukuManager.isShizukuAvailable()) }
    var shizukuPermission by remember { mutableStateOf(ShizukuManager.hasShizukuPermission()) }
    val rootAvailable = remember { PrivilegedKeepAliveHelper.isRootAvailable() }
    var a11yRunning by remember { mutableStateOf(ShizukuManager.isAccessibilityRunning(context)) }
    var a11yStatus by remember { mutableStateOf(AccessibilityStatusHelper.getStatus(context)) }
    val isColorOs = remember { AccessibilityStatusHelper.isColorOs() }
    var lastExitSummary by remember { mutableStateOf(AccessibilityExitTracker.latestSummary(context)) }
    var autoHealA11y by remember {
        mutableStateOf(KeepAliveSettings.isAutoHealAccessibilityEnabled(context))
    }
    var rootKeepAlive by remember {
        mutableStateOf(KeepAliveSettings.isRootKeepAliveEnabled(context))
    }
    var privilegedBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val refreshPrivilegedStatus: () -> Unit = {
        writeSecureGranted = PrivilegedKeepAliveHelper.hasWriteSecureSettings(context)
        shizukuAvailable = ShizukuManager.isShizukuAvailable()
        shizukuPermission = ShizukuManager.hasShizukuPermission()
        val nextStatus = AccessibilityStatusHelper.getStatus(context)
        a11yStatus = nextStatus
        a11yRunning = nextStatus == AccessibilityStatusHelper.Status.RUNNING
        lastExitSummary = AccessibilityExitTracker.latestSummary(context)
        rootKeepAlive = KeepAliveSettings.isRootKeepAliveEnabled(context)
    }
    var notificationGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationGranted = granted
        MiuixToastHelper.showLong(context, if (granted) "通知权限已授予" else "未授予通知权限，保活服务仍可运行但通知可能被系统隐藏")
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                refreshPrivilegedStatus()
                delay(2000)
            }
        }
    }

    val openBatterySettings: () -> Unit = {
        HapticUtils.tap(hostView)
        AccessibilityStatusHelper.openBatteryOptimization(context)
    }

    var showNotificationDisplay by remember { mutableStateOf(false) }
    BackHandler(enabled = showNotificationDisplay) {
        showNotificationDisplay = false
    }
    if (showNotificationDisplay) {
        MiuixNotificationDisplayScreen(onBack = { showNotificationDisplay = false })
        return
    }

    MiuixAdaptiveScaffold(title = "后台隐藏与保活", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "后台隐藏与保活",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                        Text(
                            text = "开启保活后，应用切到后台时会显示今日支出与收入的常驻通知，并可按设置自动隐藏最近任务卡片，防止系统清理导致音量键截图识别、自动记账和周期提醒失效。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            item {
                val primaryMode = remember(a11yStatus) { currentAutoTrackPrimaryMode(context) }
                val isTakeover = primaryMode == AutoTrackPrimaryMode.COLOROS_GLEANER ||
                    primaryMode == AutoTrackPrimaryMode.HYPEROS_XIAOAI
                val dotColor = when (a11yStatus) {
                    AccessibilityStatusHelper.Status.RUNNING -> Color(0xFF22C55E)
                    AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND -> Color(0xFFF59E0B)
                    AccessibilityStatusHelper.Status.SWITCH_OFF -> if (isTakeover) Color(0xFF9CA3AF) else Color(0xFFEF4444)
                }
                SmallTitle(text = "无障碍运行状态")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isTakeover) {
                            Text(
                                text = "当前主模式为「${autoTrackPrimaryModeLabel(primaryMode)}」，无需强制开启无障碍服务；仅在切回「通用无障碍记账」或使用音量键无障碍截屏时需要。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Text(
                                text = AccessibilityStatusHelper.statusTitle(a11yStatus),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = AccessibilityStatusHelper.statusSummary(a11yStatus),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        if (!lastExitSummary.isNullOrBlank()) {
                            Text(
                                text = "最近记录：$lastExitSummary",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        if (a11yStatus != AccessibilityStatusHelper.Status.RUNNING) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = if (a11yStatus == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND) {
                                        "前往重新开启"
                                    } else {
                                        "前往开启无障碍"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.primary)
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            AccessibilityStatusHelper.openAccessibilitySettings(context)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(
                    text = if (isColorOs) "ColorOS 权限与后台限制检查" else "权限与后台限制检查",
                )
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixArrowPreference(
                        title = "1. 允许受限设置",
                        summary = if (isColorOs) {
                            "ColorOS 无障碍开关置灰时：点此进入应用信息 → 右上角 ⋮ → 允许受限设置"
                        } else {
                            "若无障碍开关置灰：点此进入应用信息 → 右上角 ⋮ → 允许受限设置"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SecurityCheckFill, Color(0xFFEF4444)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            AccessibilityStatusHelper.openAppDetails(context)
                        },
                    )
                    MiuixArrowPreference(
                        title = "2. 电池优化与完全后台行为",
                        summary = if (ignoringBattery) {
                            "已加入电池优化白名单 ✓；ColorOS 建议同时在「耗电管理」开启「允许完全后台行为」"
                        } else {
                            "待设置：点击申请忽略电池优化，并在「耗电管理」开启「允许完全后台行为」"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BatteryPowerSavingMode, Color(0xFF24B54B)) },
                        onClick = openBatterySettings,
                    )
                    MiuixArrowPreference(
                        title = "3. 自启动与关联启动",
                        summary = if (isColorOs) {
                            "防止 ColorOS 拦截后台恢复；点此前往自启动管理开启"
                        } else {
                            "点此尝试打开自启动管理，若未直达请在应用详情中手动开启"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Rocket, Color(0xFF2F7BFF)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            AccessibilityStatusHelper.openColorOsAutoStart(context)
                        },
                    )
                    MiuixArrowPreference(
                        title = "4. 关闭「暂停未使用应用活动」",
                        summary = "防止长期未打开应用时被系统自动撤回权限或休眠",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Timer, Color(0xFFFF8F1F)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            AccessibilityStatusHelper.openAutoRevokeSettings(context)
                        },
                    )
                    MiuixArrowPreference(
                        title = "5. 多任务卡片加锁",
                        summary = "上滑进入最近任务 → 点布卡记账卡片右上角 ⋮ → 锁定，避免一键清理杀后台",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Lock, Color(0xFF5B6DF6)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            MiuixToastHelper.showLong(context, "请在系统最近任务中为布卡记账卡片加锁")
                        },
                    )
                }
            }

            item {
                SmallTitle(text = "无障碍与 OCR 说明")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = AccessibilityStatusHelper.DISCLOSURE_TEXT,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            item {
                SmallTitle(text = "基础设置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "后台保活",
                        summary = "常驻显示今日收支以保持后台识别与提醒可用；关闭后停止保活",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BatteryPowerSavingMode, Color(0xFF24B54B)) },
                        checked = keepAlive,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            keepAlive = checked
                            KeepAliveSettings.setEnabled(context, checked)
                            if (checked) {
                                KeepAliveService.onUiForegroundChanged(context, true)
                                KeepAliveService.startIfEnabled(context)
                                if (!notificationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                KeepAliveService.stop(context)
                            }
                        },
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "后台隐藏任务卡片",
                        summary = if (hideRecents) {
                            "已开启：切到后台时自动从最近任务移除卡片，保活服务与进程继续运行"
                        } else {
                            "切到后台时自动从最近任务移除卡片；从桌面图标即可重新进入"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Hide, Color(0xFF6B7280)) },
                        checked = hideRecents,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            hideRecents = checked
                            KeepAliveSettings.setBackgroundHideRecentsEnabled(context, checked)
                            if (!checked) {
                                com.example.budgetapp.keepalive.BackgroundHideHelper.setTasksHidden(context, false)
                            }
                        },
                    )
                }
            }

            if (keepAlive) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixSwitchPreference(
                            title = "前台隐藏保活通知",
                            summary = if (hideForegroundNotification) {
                                "使用应用时以最低优先级显示保活通知（不占用状态栏）；离开应用后恢复常驻通知显示"
                            } else {
                                "常驻通知始终显示，便于确认保活服务正在运行"
                            },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.NotificationsStatusBar, Color(0xFF2F7BFF)) },
                            checked = hideForegroundNotification,
                            enabled = keepAlive,
                            onCheckedChange = { checked ->
                                HapticUtils.toggle(hostView, checked)
                                hideForegroundNotification = checked
                                KeepAliveSettings.setHideNotificationInForegroundEnabled(context, checked)
                                // 只切换通知样式，不要停止/重启前台服务，避免后台重建导致超时崩溃。
                                KeepAliveService.refreshNotificationMode(context)
                            },
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixArrowPreference(
                        title = "通知栏显示",
                        summary = "自定义通知栏预览、右侧快捷按钮与今日收支显示",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notifications, Color(0xFF2F7BFF)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            showNotificationDisplay = true
                        },
                    )
                }
            }

            item {
                SmallTitle(text = "电池优化与权限")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixArrowPreference(
                        title = "忽略电池优化",
                        summary = if (ignoringBattery) "已加入电池优化白名单，应用不会被系统休眠策略限制"
                        else "加入电池优化白名单，防止系统休眠时清理应用",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BatteryPowerSavingMode, Color(0xFF24B54B)) },
                        onClick = openBatterySettings,
                    )
                    MiuixArrowPreference(
                        title = "通知权限",
                        summary = if (notificationGranted) "已授予，可在后台显示保活与截图识别状态通知"
                        else "未授予；点击申请，Android 13 及以上需要此权限显示常驻通知",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.NotificationsFill, Color(0xFFEF4444)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!notificationGranted) {
                                try {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                } catch (_: Throwable) {
                                }
                            } else {
                                try {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                } catch (_: Throwable) {
                                }
                            }
                        },
                    )
                    MiuixArrowPreference(
                        title = "系统应用设置",
                        summary = "打开应用详情，手动设置自启动与省电策略",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SettingsFill, Color(0xFF6B7280)) },
                        onClick = {
                            HapticUtils.tap(hostView)
                            try {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            } catch (_: Throwable) {
                                MiuixToastHelper.showShort(context, "无法打开应用详情")
                            }
                        },
                    )
                }
            }

            item {
                SmallTitle(text = "高级保活与无障碍自愈")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "无障碍自动自愈",
                        summary = if (writeSecureGranted) {
                            "已获 WRITE_SECURE_SETTINGS 授权：开机或巡检时可离线恢复无障碍服务"
                        } else {
                            "开启后，开机或定期巡检时尝试通过已授权通道恢复无障碍服务"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Maintenance, Color(0xFF14B8A6)) },
                        checked = autoHealA11y,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            autoHealA11y = checked
                            KeepAliveSettings.setAutoHealAccessibilityEnabled(context, checked)
                            if (checked) {
                                AccessibilityGuardWorker.startPeriodicWork(context)
                            }
                        },
                    )
                    MiuixArrowPreference(
                        title = "通过 Shizuku 一键保活授权",
                        summary = when {
                            privilegedBusy -> "正在执行授权与保活设置…"
                            !shizukuAvailable -> "Shizuku 未运行；启动后可一键授予 WRITE_SECURE_SETTINGS 与 active 待机分组"
                            !shizukuPermission -> "Shizuku 已运行但未授权；点击请求 Shizuku 权限"
                            writeSecureGranted -> "已就绪且已获 WRITE_SECURE_SETTINGS；点击可重新应用保活策略"
                            else -> "Shizuku 已授权；点击授予 WRITE_SECURE_SETTINGS 并设置电池白名单/active 分组"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Key, Color(0xFF7B61FF)) },
                        onClick = {
                            if (privilegedBusy) return@MiuixArrowPreference
                            HapticUtils.tap(hostView)
                            if (shizukuAvailable && !shizukuPermission) {
                                ShizukuManager.requestPermission(10086)
                                MiuixToastHelper.showShort(context, "请在 Shizuku 弹窗中允许授权后重试")
                                return@MiuixArrowPreference
                            }
                            privilegedBusy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    PrivilegedKeepAliveHelper.grantViaShizuku(context)
                                }
                                privilegedBusy = false
                                refreshPrivilegedStatus()
                                MiuixToastHelper.showLong(context, result.message)
                            }
                        },
                    )
                    MiuixArrowPreference(
                        title = "通过 Root 一键保活授权",
                        summary = when {
                            privilegedBusy -> "正在执行 Root 授权…"
                            rootKeepAlive && writeSecureGranted -> "已通过 Root 授权并启用兜底自愈；点击可重新应用保活策略"
                            rootAvailable -> "检测到 Root 环境；点击授予 WRITE_SECURE_SETTINGS、保活白名单与 active 分组"
                            else -> "未检测到 Root 环境（可选，无需 Root 可改用 Shizuku）"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SecurityCheck, Color(0xFFFF8F1F)) },
                        onClick = {
                            if (privilegedBusy) return@MiuixArrowPreference
                            HapticUtils.tap(hostView)
                            privilegedBusy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    PrivilegedKeepAliveHelper.grantViaRoot(context)
                                }
                                privilegedBusy = false
                                refreshPrivilegedStatus()
                                MiuixToastHelper.showLong(context, result.message)
                            }
                        },
                    )
                    MiuixArrowPreference(
                        title = "立即自愈无障碍服务",
                        summary = buildString {
                            if (a11yRunning) {
                                append("当前状态：无障碍服务正在运行")
                            } else {
                                append("当前状态：未运行；点击尝试按 WRITE_SECURE_SETTINGS → Shizuku → Root 顺序恢复")
                            }
                            if (!lastExitSummary.isNullOrBlank()) {
                                append("\n最近记录：").append(lastExitSummary)
                            }
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Refresh, Color(0xFF2F7BFF)) },
                        onClick = {
                            if (privilegedBusy) return@MiuixArrowPreference
                            HapticUtils.tap(hostView)
                            privilegedBusy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    PrivilegedKeepAliveHelper.selfHealAccessibilityIfNeeded(
                                        context,
                                        allowRoot = rootKeepAlive || rootAvailable,
                                    )
                                }
                                privilegedBusy = false
                                refreshPrivilegedStatus()
                                MiuixToastHelper.showLong(context, result.message)
                            }
                        },
                    )
                }
            }

            item {
                SmallTitle(text = "锁定后台")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "在最近任务界面锁定应用，防止被系统一键清理：",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "1. 打开最近任务界面（多任务键或手势上滑悬停）\n2. 找到布卡记账卡片\n3. 长按卡片后点击卡片上的锁图标，或下滑卡片使其变为锁定状态",
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "锁定后卡片会显示锁图标，不会被一键清理。部分系统需同时开启自启动与无限制省电策略。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "厂商后台管理")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        VendorKeepAliveGuide(
                            vendor = "HyperOS / MIUI",
                            steps = listOf(
                                "设置 → 应用设置 → 应用管理 → 布卡记账",
                                "省电策略 → 无限制",
                                "自启动 → 开启；必要时允许后台弹出界面",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "ColorOS / Realme UI",
                            steps = listOf(
                                "设置 → 应用管理 → 布卡记账",
                                "电池 → 允许后台运行 / 关闭后台冻结",
                                "自启动 → 开启",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "OriginOS / FuntouchOS",
                            steps = listOf(
                                "设置 → 更多设置 → 权限管理 → 布卡记账",
                                "自启动 → 开启",
                                "后台弹出界面 → 允许；电池 → 高耗电时允许后台运行",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "One UI",
                            steps = listOf(
                                "设置 → 应用程序 → 布卡记账",
                                "电池 → 不受限制",
                                "若使用设备维护，请将布卡记账从「正在休眠的应用」中移除",
                            ),
                        )
                        VendorKeepAliveGuide(
                            vendor = "其他 Android 设备",
                            steps = listOf(
                                "允许应用在后台运行，并关闭对布卡记账的电池优化",
                                "在系统管家中允许自启动、关联启动与后台活动",
                                "若最近任务被隐藏，从桌面图标返回应用即可恢复任务卡片",
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VendorKeepAliveGuide(vendor: String, steps: List<String>) {
    var expanded by remember(vendor) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = vendor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = if (expanded) "收起" else "查看步骤",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            steps.forEachIndexed { index, step ->
                Text(
                    text = "${index + 1}. $step",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}

private fun notifActionLabel(action: String): String = when (action) {
    KeepAliveSettings.ACTION_SCREENSHOT -> "截图识别"
    KeepAliveSettings.ACTION_QUICK_ADD -> "快捷记一笔"
    KeepAliveSettings.ACTION_ACCESSIBILITY -> "无障碍状态"
    else -> "隐藏"
}

private fun notifActionSummary(action: String): String = when (action) {
    KeepAliveSettings.ACTION_SCREENSHOT -> "通过无障碍截屏直接识别当前界面并弹窗，不跳转应用"
    KeepAliveSettings.ACTION_QUICK_ADD -> "显示加号按钮，点击快速拉起记一笔"
    KeepAliveSettings.ACTION_ACCESSIBILITY -> "打开系统无障碍设置，方便查看或开启服务"
    else -> "隐藏该快捷按钮"
}

private val NOTIF_ACTION_ORDER = listOf(
    KeepAliveSettings.ACTION_SCREENSHOT,
    KeepAliveSettings.ACTION_QUICK_ADD,
    KeepAliveSettings.ACTION_ACCESSIBILITY,
    KeepAliveSettings.ACTION_NONE,
)

@Composable
fun MiuixNotificationDisplayScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var showExpense by remember { mutableStateOf(KeepAliveSettings.isNotificationShowExpense(context)) }
    var showIncome by remember { mutableStateOf(KeepAliveSettings.isNotificationShowIncome(context)) }
    var leftAction by remember { mutableStateOf(KeepAliveSettings.getNotificationLeftAction(context)) }
    var rightAction by remember { mutableStateOf(KeepAliveSettings.getNotificationRightAction(context)) }

    MiuixAdaptiveScaffold(title = "通知栏显示", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = "预览效果")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(
                                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(10.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "记",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (showExpense) {
                                Text(
                                    text = "支出 ¥0.00",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            if (showIncome) {
                                Text(
                                    text = "收入 ¥0.00",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            if (!showExpense && !showIncome) {
                                Text(
                                    text = "后台保活运行中",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                        if (leftAction != KeepAliveSettings.ACTION_NONE) {
                            NotificationPreviewActionChip(leftAction)
                            Spacer(Modifier.width(6.dp))
                        }
                        if (rightAction != KeepAliveSettings.ACTION_NONE) {
                            NotificationPreviewActionChip(rightAction)
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "右侧快捷按钮")
                val actionLabels = remember { NOTIF_ACTION_ORDER.map { notifActionLabel(it) } }
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixDropdownPreference(
                        title = "左侧按钮",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ToggleControlShortcut, Color(0xFF2F7BFF)) },
                        items = actionLabels,
                        selectedIndex = NOTIF_ACTION_ORDER.indexOf(leftAction).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            HapticUtils.tap(hostView)
                            val next = NOTIF_ACTION_ORDER[idx]
                            leftAction = next
                            KeepAliveSettings.setNotificationLeftAction(context, next)
                            KeepAliveService.refreshNotification(context)
                        },
                    )
                    MiuixDropdownPreference(
                        title = "右侧按钮",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ToggleControlShortcut, Color(0xFF7B61FF)) },
                        items = actionLabels,
                        selectedIndex = NOTIF_ACTION_ORDER.indexOf(rightAction).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            HapticUtils.tap(hostView)
                            val next = NOTIF_ACTION_ORDER[idx]
                            rightAction = next
                            KeepAliveSettings.setNotificationRightAction(context, next)
                            KeepAliveService.refreshNotification(context)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = "显示内容")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "支出金额",
                        summary = "在通知栏显示今日支出金额",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFFEF4444)) },
                        checked = showExpense,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            showExpense = checked
                            KeepAliveSettings.setNotificationShowExpense(context, checked)
                            KeepAliveService.refreshNotification(context)
                        },
                    )
                    MiuixSwitchPreference(
                        title = "收入金额",
                        summary = "在通知栏显示今日收入金额",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Financial, Color(0xFF24B54B)) },
                        checked = showIncome,
                        onCheckedChange = { checked ->
                            HapticUtils.toggle(hostView, checked)
                            showIncome = checked
                            KeepAliveSettings.setNotificationShowIncome(context, checked)
                            KeepAliveService.refreshNotification(context)
                        },
                    )
                }
            }

            item {
                Text(
                    text = "点击「截图识别」会自动收起通知栏并通过无障碍截屏识别当前界面，识别成功后直接弹出记账浮窗，不会跳转到应用；右侧两个按钮可自由替换为「截图识别」「快捷记一笔」「无障碍状态」或隐藏，修改后会立即刷新安卓通知栏。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun NotificationPreviewActionChip(action: String) {
    val label = when (action) {
        KeepAliveSettings.ACTION_SCREENSHOT -> "扫"
        KeepAliveSettings.ACTION_QUICK_ADD -> "+"
        KeepAliveSettings.ACTION_ACCESSIBILITY -> "助"
        else -> ""
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .background(
                color = MiuixTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(10.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = if (action == KeepAliveSettings.ACTION_QUICK_ADD) 18.sp else 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}
