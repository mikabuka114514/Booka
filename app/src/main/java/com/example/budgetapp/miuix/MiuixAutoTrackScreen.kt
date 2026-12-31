package com.example.budgetapp.miuix

import com.example.budgetapp.design.LocalSettingsFocus
import com.example.budgetapp.design.matchesSettingsFocusTitle
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.KeywordSettingActivity
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.BasicComponent
import com.example.budgetapp.design.BookaGroupEdge
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.RadioButtonPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.Text
import com.example.budgetapp.hyperai.HyperAiConfig
import com.example.budgetapp.hyperai.HyperAiOcrEngine
import com.example.budgetapp.keepalive.AccessibilityStatusHelper
import com.example.budgetapp.pack.FeaturePackActivity
import com.example.budgetapp.pack.FeaturePackManager
import com.example.budgetapp.ui.AiCategoryRuleActivity
import com.example.budgetapp.ui.AutoTagSettingsActivity
import com.example.budgetapp.ui.VectorLearningActivity
import com.example.budgetapp.util.ShizukuManager
import com.example.budgetapp.util.SuperIslandNotifier
import com.example.budgetapp.util.autotrack.SmsBillParser
import com.example.budgetapp.vector.VectorConfig
import com.example.budgetapp.xiaoai.XiaoAiHookConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AccessControl
import top.yukonga.miuix.kmp.icon.symbol.AiScan
import top.yukonga.miuix.kmp.icon.symbol.AiWriting
import top.yukonga.miuix.kmp.icon.symbol.AuthenticityCheck
import top.yukonga.miuix.kmp.icon.symbol.BankCard
import top.yukonga.miuix.kmp.icon.symbol.BatteryPowerSavingMode
import top.yukonga.miuix.kmp.icon.symbol.BlinkingPrompt
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Data
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.NotificationsFill
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.PageUp
import top.yukonga.miuix.kmp.icon.symbol.Paste
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Power
import top.yukonga.miuix.kmp.icon.symbol.QuickNotes
import top.yukonga.miuix.kmp.icon.symbol.RepairFill
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.ScreenCapture
import top.yukonga.miuix.kmp.icon.symbol.SecurityBolt
import top.yukonga.miuix.kmp.icon.symbol.SimilarFilter
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.SuperXiaoAi
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.icon.symbol.ThirdPartyAppsData
import top.yukonga.miuix.kmp.icon.symbol.TimeLapse
import top.yukonga.miuix.kmp.icon.symbol.Undo
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 自动记账首页：精简为「顶部状态卡 + 主模式 + 补充来源 + 更多设置」，
 * ColorOS 与 HyperOS 拆为各自独立子页，互不混杂且共享同一互斥主模式状态。
 */
@Composable
internal fun MiuixAutoTrackScreen(
    onBack: () -> Unit,
    onToggleShizuku: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navigator = LocalMiuixSettingsNavigator.current
    var localSubRoute by remember { mutableStateOf<MiuixSettingsRoute?>(null) }

    val openSubRoute: (MiuixSettingsRoute) -> Unit = { target ->
        if (navigator != null) {
            navigator(target)
        } else {
            localSubRoute = target
        }
    }

    if (navigator == null && localSubRoute != null) {
        val currentSub = localSubRoute!!
        val closeSub: () -> Unit = { localSubRoute = null }
        BackHandler(onBack = closeSub)
        when (currentSub) {
            MiuixSettingsRoute.AutoTrackColorOs -> MiuixAutoTrackColorOsScreen(onBack = closeSub)
            MiuixSettingsRoute.AutoTrackHyperOs -> MiuixAutoTrackHyperOsScreen(onBack = closeSub)
            MiuixSettingsRoute.AutoTrackRecognition -> MiuixAutoTrackRecognitionScreen(onBack = closeSub)
            MiuixSettingsRoute.AutoTrackFillConfirm -> MiuixAutoTrackFillConfirmScreen(onBack = closeSub)
            MiuixSettingsRoute.AutoTrackRules -> MiuixAutoTrackRulesScreen(onBack = closeSub)
            MiuixSettingsRoute.AutoTrackPermissions -> MiuixAutoTrackPermissionsScreen(
                onBack = closeSub,
                onToggleShizuku = onToggleShizuku
            )
            else -> localSubRoute = null
        }
        return
    }

    var a11yStatus by remember { mutableStateOf(AccessibilityStatusHelper.getStatus(context)) }
    var primaryMode by remember { mutableStateOf(currentAutoTrackPrimaryMode(context)) }
    var smsBillEnabled by remember { mutableStateOf(SmsBillParser.isEnabled(context)) }
    var smsDeliveryMode by remember { mutableIntStateOf(SmsBillParser.getDeliveryMode(context)) }
    var clipboardSmsEnabled by remember { mutableStateOf(SmsBillParser.isClipboardIntakeEnabled(context)) }
    var liveStatusTick by remember { mutableIntStateOf(0) }

    val isColorOs = remember { AccessibilityStatusHelper.isColorOs() }
    val romPlatform = remember { detectCurrentRomPlatform() }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.RECEIVE_SMS] == true
        if (granted) {
            SmsBillParser.setEnabled(context, true)
            smsBillEnabled = true
            MiuixToastHelper.showShort(context, "已开启银行短信自动记账")
        } else {
            SmsBillParser.setEnabled(context, false)
            smsBillEnabled = false
            MiuixToastHelper.showLong(context, "未授予短信权限，无法开启短信记账")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val previousStatus = a11yStatus
                val nextStatus = AccessibilityStatusHelper.getStatus(context)
                val nextMode = currentAutoTrackPrimaryMode(context)
                a11yStatus = nextStatus
                primaryMode = nextMode
                smsBillEnabled = SmsBillParser.isEnabled(context)
                smsDeliveryMode = SmsBillParser.getDeliveryMode(context)
                clipboardSmsEnabled = SmsBillParser.isClipboardIntakeEnabled(context)
                liveStatusTick++
                if (nextMode == AutoTrackPrimaryMode.ACCESSIBILITY &&
                    previousStatus != AccessibilityStatusHelper.Status.RUNNING &&
                    nextStatus == AccessibilityStatusHelper.Status.RUNNING
                ) {
                    MiuixToastHelper.showShort(context, "无障碍自动记账已就绪")
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val switchPrimaryMode: (AutoTrackPrimaryMode) -> Unit = { next ->
        applyAutoTrackPrimaryMode(context, next)
        primaryMode = next
        val msg = when (next) {
            AutoTrackPrimaryMode.OFF -> "已关闭主模式"
            AutoTrackPrimaryMode.ACCESSIBILITY -> "已切换为通用无障碍"
            AutoTrackPrimaryMode.HYPEROS_XIAOAI -> "已切换为 HyperOS 小爱接管"
            AutoTrackPrimaryMode.COLOROS_GLEANER -> "已切换为 ColorOS 智慧数据感知"
        }
        MiuixToastHelper.showShort(context, msg)
    }

    val listState = rememberLazyListState()
    val focus = LocalSettingsFocus.current
    val focusedKey = focus?.takeIf { it.active }?.key
    LaunchedEffect(focus?.key) {
        val target = focusedKey ?: return@LaunchedEffect
        val sectionIndex = when {
            target.contains("短信", ignoreCase = true) ||
                target.contains("剪贴板", ignoreCase = true) ||
                target.contains("通知监听", ignoreCase = true) -> 2
            else -> 1
        }
        kotlinx.coroutines.delay(150)
        listState.animateScrollToItem(sectionIndex)
    }

    MiuixAdaptiveScaffold(title = "自动记账", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. 顶部精简状态卡
            item {
                val isTakeover = primaryMode == AutoTrackPrimaryMode.COLOROS_GLEANER ||
                    primaryMode == AutoTrackPrimaryMode.HYPEROS_XIAOAI
                val dotColor = when {
                    isTakeover -> Color(0xFF22C55E)
                    primaryMode == AutoTrackPrimaryMode.OFF -> Color(0xFF9CA3AF)
                    a11yStatus == AccessibilityStatusHelper.Status.RUNNING -> Color(0xFF22C55E)
                    a11yStatus == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND -> Color(0xFFF59E0B)
                    else -> Color(0xFFEF4444)
                }
                val cardTitle = when (primaryMode) {
                    AutoTrackPrimaryMode.COLOROS_GLEANER -> "ColorOS 接管已开启"
                    AutoTrackPrimaryMode.HYPEROS_XIAOAI -> "HyperOS 小爱接管已开启"
                    AutoTrackPrimaryMode.OFF -> "主模式已关闭"
                    AutoTrackPrimaryMode.ACCESSIBILITY -> AccessibilityStatusHelper.statusTitle(a11yStatus)
                }
                val extras = remember(smsBillEnabled, clipboardSmsEnabled, primaryMode, liveStatusTick) {
                    autoTrackSupplementLabels(context)
                }
                val cardSummary = when (primaryMode) {
                    AutoTrackPrimaryMode.COLOROS_GLEANER ->
                        if (extras.isEmpty()) "无需无障碍服务" else "无需无障碍 · 补充：${extras.joinToString("、")}"
                    AutoTrackPrimaryMode.HYPEROS_XIAOAI ->
                        if (extras.isEmpty()) "无需无障碍服务" else "无需无障碍 · 补充：${extras.joinToString("、")}"
                    AutoTrackPrimaryMode.OFF ->
                        if (extras.isEmpty()) null else "补充来源仍生效：${extras.joinToString("、")}"
                    AutoTrackPrimaryMode.ACCESSIBILITY -> AccessibilityStatusHelper.statusSummary(a11yStatus)
                }
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
                                text = cardTitle,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        if (!cardSummary.isNullOrBlank()) {
                            Text(
                                text = cardSummary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        if (primaryMode == AutoTrackPrimaryMode.ACCESSIBILITY) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (a11yStatus != AccessibilityStatusHelper.Status.RUNNING) {
                                    Text(
                                        text = "去开启",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MiuixTheme.colorScheme.primary)
                                            .clickable {
                                                AccessibilityStatusHelper.openAccessibilitySettings(context)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                                Text(
                                    text = if (isColorOs) "排查 ColorOS 限制" else "保活与限制排查",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .clickable {
                                            navigator?.invoke(MiuixSettingsRoute.KeepAliveSettings)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                            Text(
                                text = AccessibilityStatusHelper.DISCLOSURE_TEXT,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }

            // 1. 主模式（4 选 1 互斥单选，平台标注放副标题避免标题断行）
            item {
                SettingsGroupHeader(title = "主模式")
                MiuixSubPageCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsFocusTarget(
                            focusedKey != null &&
                                !focusedKey!!.contains("短信", ignoreCase = true) &&
                                !focusedKey!!.contains("剪贴板", ignoreCase = true) &&
                                !focusedKey!!.contains("通知监听", ignoreCase = true)
                        )
                ) {
                    Column(modifier = Modifier.selectableGroup()) {
                        val modeRows = listOf(
                            Triple(AutoTrackPrimaryMode.OFF, "关闭", null),
                            Triple(AutoTrackPrimaryMode.ACCESSIBILITY, "通用无障碍", "需无障碍权限"),
                            Triple(
                                AutoTrackPrimaryMode.HYPEROS_XIAOAI,
                                "HyperOS 小爱接管",
                                if (romPlatform == "HyperOS") "仅 HyperOS · 本机匹配" else "仅 HyperOS · 非本机"
                            ),
                            Triple(
                                AutoTrackPrimaryMode.COLOROS_GLEANER,
                                "ColorOS 智慧数据感知",
                                if (romPlatform == "ColorOS") "仅 ColorOS · 本机匹配" else "仅 ColorOS · 非本机"
                            )
                        )
                        modeRows.forEachIndexed { idx, (mode, title, summary) ->
                            val edge = when (idx) {
                                0 -> BookaGroupEdge.First
                                modeRows.lastIndex -> BookaGroupEdge.Last
                                else -> BookaGroupEdge.Middle
                            }
                            val (icon, iconColor) = when (mode) {
                                AutoTrackPrimaryMode.OFF -> MiuixIcons.Symbol.Power to Color(0xFF6B7280)
                                AutoTrackPrimaryMode.ACCESSIBILITY -> MiuixIcons.Symbol.AccessControl to Color(0xFF2F7BFF)
                                AutoTrackPrimaryMode.HYPEROS_XIAOAI -> MiuixIcons.Symbol.SuperXiaoAi to Color(0xFF7B61FF)
                                AutoTrackPrimaryMode.COLOROS_GLEANER -> MiuixIcons.Symbol.Data to Color(0xFF00B86B)
                            }
                            RadioButtonPreference(
                                title = title,
                                summary = summary,
                                startAction = { SettingsIconBadge(icon, iconColor) },
                                selected = primaryMode == mode,
                                groupEdge = edge,
                                onClick = {
                                    if (primaryMode != mode) {
                                        switchPrimaryMode(mode)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 2. 补充来源
            item {
                SettingsGroupHeader(title = "补充来源")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        modifier = Modifier.settingsFocusTarget(
                            focusedKey?.contains("短信", ignoreCase = true) == true &&
                                !matchesSettingsFocusTitle("银行短信自动记账", focus)
                        ),
                        title = "银行短信自动记账",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Messages, Color(0xFF24B54B)) },
                        checked = smsBillEnabled,
                        groupEdge = BookaGroupEdge.First,
                        onCheckedChange = { checked ->
                            if (checked) {
                                if (ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECEIVE_SMS
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    SmsBillParser.setEnabled(context, true)
                                    smsBillEnabled = true
                                    MiuixToastHelper.showShort(context, "已开启银行短信自动记账")
                                } else {
                                    smsBillEnabled = false
                                    val permissions = mutableListOf(
                                        Manifest.permission.RECEIVE_SMS,
                                        Manifest.permission.READ_SMS
                                    )
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    smsPermissionLauncher.launch(permissions.toTypedArray())
                                }
                            } else {
                                SmsBillParser.setEnabled(context, false)
                                smsBillEnabled = false
                                MiuixToastHelper.showShort(context, "已关闭银行短信自动记账")
                            }
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusTarget(
                            focusedKey?.contains("剪贴板", ignoreCase = true) == true &&
                                !matchesSettingsFocusTitle("复制短信自动识别", focus)
                        ),
                        title = "复制短信自动识别",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Paste, Color(0xFF14B8A6)) },
                        checked = clipboardSmsEnabled,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = { checked ->
                            SmsBillParser.setClipboardIntakeEnabled(context, checked)
                            clipboardSmsEnabled = checked
                            MiuixToastHelper.showShort(
                                context,
                                if (checked) "已开启复制短信自动识别" else "已关闭复制短信自动识别"
                            )
                        }
                    )
                    if (smsBillEnabled || clipboardSmsEnabled) {
                        val smsModeOrder = listOf(
                            SmsBillParser.DELIVERY_NOTIFICATION,
                            SmsBillParser.DELIVERY_HEADS_UP,
                            SmsBillParser.DELIVERY_LIVE,
                            SmsBillParser.DELIVERY_POPUP
                        )
                        val liveNoticeAvailable = remember(liveStatusTick) {
                            SuperIslandNotifier.isLiveNoticeAvailable(context)
                        }
                        val needsOppoLivePermission = remember(liveStatusTick) {
                            SuperIslandNotifier.needsOppoLiveNoticePermission(context)
                        }
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "短信核对方式",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.NotificationsFill, Color(0xFFFF8F1F)) },
                            summary = if (smsDeliveryMode == SmsBillParser.DELIVERY_LIVE && !liveNoticeAvailable) {
                                if (needsOppoLivePermission) "需在「通知与提醒」开启实况通知权限"
                                else "不支持实况通知，将改为横幅"
                            } else null,
                            items = listOf("通知栏核对", "弹出式通知", "实况通知", "直接弹窗核对"),
                            selectedIndex = smsModeOrder.indexOf(smsDeliveryMode).coerceAtLeast(0),
                            groupEdge = BookaGroupEdge.Middle,
                            onSelectedIndexChange = { idx ->
                                val normalized = smsModeOrder.getOrElse(idx) {
                                    SmsBillParser.DELIVERY_NOTIFICATION
                                }
                                SmsBillParser.setDeliveryMode(context, normalized)
                                smsDeliveryMode = normalized
                                liveStatusTick++
                                if (normalized != SmsBillParser.DELIVERY_POPUP
                                    && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                    && ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    MiuixToastHelper.showShort(context, "尚未授予通知权限，核对时将退回直接弹窗")
                                } else if (normalized == SmsBillParser.DELIVERY_LIVE) {
                                    when {
                                        SuperIslandNotifier.isLiveNoticeAvailable(context) -> Unit
                                        SuperIslandNotifier.needsOppoLiveNoticePermission(context) ->
                                            MiuixToastHelper.showShort(context, "请先在「通知与提醒」开启实况通知权限")
                                        else ->
                                            MiuixToastHelper.showShort(context, "当前设备不支持实况通知，将以弹出式通知展示")
                                    }
                                }
                            }
                        )
                    }
                    val notifyListenerGranted = remember(liveStatusTick) {
                        isPaymentNotificationListenerGranted(context)
                    }
                    ArrowPreference(
                        title = "支付通知监听授权",
                        summary = when {
                            !notifyListenerGranted -> "未授权"
                            primaryMode == AutoTrackPrimaryMode.OFF -> "已授权 · 主模式关闭时暂停"
                            else -> "已授权 · 随主模式兜底"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notifications, Color(0xFFEF4444)) },
                        groupEdge = BookaGroupEdge.Last,
                        onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            } catch (_: Exception) {
                                MiuixToastHelper.showShort(context, "无法打开通知使用权设置")
                            }
                        }
                    )
                }
            }

            // 3. 更多设置（ColorOS 与 HyperOS 独立成页）
            item {
                SettingsGroupHeader(title = "更多设置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackColorOs),
                        title = "ColorOS 智慧数据感知",
                        summary = if (primaryMode == AutoTrackPrimaryMode.COLOROS_GLEANER) "仅 ColorOS · 已开启" else "仅 ColorOS",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Data, Color(0xFF00B86B)) },
                        groupEdge = BookaGroupEdge.First,
                        onClick = { openSubRoute(MiuixSettingsRoute.AutoTrackColorOs) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackHyperOs),
                        title = "HyperOS 小爱与识图",
                        summary = if (primaryMode == AutoTrackPrimaryMode.HYPEROS_XIAOAI) "仅 HyperOS · 已开启" else "仅 HyperOS",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SuperXiaoAi, Color(0xFF7B61FF)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = { openSubRoute(MiuixSettingsRoute.AutoTrackHyperOs) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackRecognition),
                        title = "识别与截图",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Scan, Color(0xFF2F7BFF)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = { openSubRoute(MiuixSettingsRoute.AutoTrackRecognition) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackFillConfirm),
                        title = "补全与确认",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.QuickNotes, Color(0xFFFF8F1F)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = { openSubRoute(MiuixSettingsRoute.AutoTrackFillConfirm) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackRules),
                        title = "分类与规则",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.MindMap, Color(0xFF5B6DF6)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = { openSubRoute(MiuixSettingsRoute.AutoTrackRules) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackPermissions),
                        title = "权限与诊断",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SecurityBolt, Color(0xFF14B8A6)) },
                        groupEdge = BookaGroupEdge.Last,
                        onClick = { openSubRoute(MiuixSettingsRoute.AutoTrackPermissions) }
                    )
                }
            }
        }
    }
}

/**
 * ColorOS 智慧数据感知独立设置页（与 HyperOS / 小爱完全分离）。
 */
@Composable
internal fun MiuixAutoTrackColorOsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    var primaryMode by remember { mutableStateOf(currentAutoTrackPrimaryMode(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                tick++
                primaryMode = currentAutoTrackPrimaryMode(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val romPlatform = remember { detectCurrentRomPlatform() }
    val gleanerVersion = remember(tick) {
        installedPackageVersion(context, XiaoAiHookConfig.TARGET_GLEANER_PKG)
    }
    val aiMemoryVersion = remember(tick) {
        installedPackageVersion(context, "com.oplus.aimemory")
    }
    val enabled = primaryMode == AutoTrackPrimaryMode.COLOROS_GLEANER
    val matchSummary = if (romPlatform == "ColorOS") "仅 ColorOS · 本机匹配" else "仅 ColorOS · 非本机"
    val versionLine = remember(gleanerVersion, aiMemoryVersion) {
        val g = if (gleanerVersion != null) "智慧数据感知 $gleanerVersion" else "未安装智慧数据感知"
        val a = if (aiMemoryVersion != null) "小布记忆 $aiMemoryVersion" else "未安装小布记忆"
        "$g · $a"
    }
    val requirementLine = remember(aiMemoryVersion) {
        val upgradeNote = if (aiMemoryVersion != null && !isVersionAtLeast(aiMemoryVersion, "17.7.2")) {
            "美团/外卖/点评需小布记忆 17.7.2+"
        } else null
        buildString {
            append("LSPosed 勾选 com.oplus.gleanerservice")
            if (upgradeNote != null) append(" · $upgradeNote")
        }
    }

    val focus = LocalSettingsFocus.current
    val focusedKey = focus?.takeIf { it.active }?.key

    MiuixAdaptiveScaffold(title = "ColorOS 智慧数据感知", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        modifier = Modifier.settingsFocusTarget(
                            focusedKey != null && !matchesSettingsFocusTitle("智慧数据感知接管", focus)
                        ),
                        title = "智慧数据感知接管",
                        summary = matchSummary,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Data, Color(0xFF00B86B)) },
                        checked = enabled,
                        groupEdge = BookaGroupEdge.First,
                        onCheckedChange = { checked ->
                            val next = if (checked) AutoTrackPrimaryMode.COLOROS_GLEANER else AutoTrackPrimaryMode.OFF
                            applyAutoTrackPrimaryMode(context, next)
                            primaryMode = next
                            MiuixToastHelper.showShort(
                                context,
                                if (checked) "已开启 ColorOS 智慧数据感知接管" else "已关闭 ColorOS 智慧数据感知接管"
                            )
                        }
                    )
                    BasicComponent(
                        title = "组件版本状态",
                        summary = "$versionLine\n$requirementLine",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Info, Color(0xFF6B7280)) }
                    )
                }
            }
        }
    }
}

/**
 * HyperOS 小爱与识图独立设置页（与 ColorOS 完全分离，开关统一走主模式互斥）。
 */
@Composable
internal fun MiuixAutoTrackHyperOsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    var primaryMode by remember { mutableStateOf(currentAutoTrackPrimaryMode(context)) }
    var xiaoAiFallbackAi by remember { mutableStateOf(XiaoAiHookConfig.isFallbackAiEnabled(context)) }
    var xiaoAiRedirectThreeFinger by remember { mutableStateOf(XiaoAiHookConfig.isRedirectThreeFingerEnabled(context)) }
    var hyperAiEnabled by remember { mutableStateOf(HyperAiConfig.isEnabled(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                tick++
                primaryMode = currentAutoTrackPrimaryMode(context)
                xiaoAiFallbackAi = XiaoAiHookConfig.isFallbackAiEnabled(context)
                xiaoAiRedirectThreeFinger = XiaoAiHookConfig.isRedirectThreeFingerEnabled(context)
                hyperAiEnabled = HyperAiConfig.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val romPlatform = remember { detectCurrentRomPlatform() }
    val xiaoAiPkgVersion = remember(tick) {
        installedPackageVersion(context, "com.miui.voiceassist")
    }
    val aicrPkgVersion = remember(tick) {
        installedPackageVersion(context, "com.xiaomi.aicr")
    }
    val xiaoAiActive = primaryMode == AutoTrackPrimaryMode.HYPEROS_XIAOAI
    val matchSummary = buildString {
        append(if (romPlatform == "HyperOS") "仅 HyperOS · 本机匹配" else "仅 HyperOS · 非本机")
        if (xiaoAiPkgVersion != null) append(" · 小爱 $xiaoAiPkgVersion")
    }
    val threeFingerIndex = when {
        xiaoAiRedirectThreeFinger -> 2
        xiaoAiFallbackAi -> 1
        else -> 0
    }
    val threeFingerItems = remember { listOf("默认", "转内置 AI", "跳截图识账") }
    val hyperAiStatus = remember(hyperAiEnabled, tick, aicrPkgVersion) {
        val lastSummary = HyperAiConfig.getOcrSummary(context)
        when {
            !hyperAiEnabled -> if (aicrPkgVersion != null) {
                "已装 com.xiaomi.aicr $aicrPkgVersion · 未启用时使用离线 OCR"
            } else {
                "未检测到 com.xiaomi.aicr · 自动使用离线 OCR"
            }
            HyperAiOcrEngine.isLosslessBitmapSupported() ->
                "无损 Bitmap 桥接已就绪（上限 1920px）\n$lastSummary"
            HyperAiOcrEngine.isAvailable() ->
                "桥接已就绪（JPEG 兼容模式，重启 com.xiaomi.aicr 后启用无损 1920px）\n$lastSummary"
            else ->
                "需 LSPosed 勾选 com.xiaomi.aicr 并重启（未就绪时自动回退离线 OCR）\n$lastSummary"
        }
    }

    MiuixAdaptiveScaffold(title = "HyperOS 小爱与识图", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "小爱 AI 记账劫持",
                        summary = matchSummary,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SuperXiaoAi, Color(0xFF7B61FF)) },
                        checked = xiaoAiActive,
                        groupEdge = BookaGroupEdge.First,
                        onCheckedChange = { checked ->
                            if (checked) {
                                applyAutoTrackPrimaryMode(context, AutoTrackPrimaryMode.HYPEROS_XIAOAI)
                                primaryMode = AutoTrackPrimaryMode.HYPEROS_XIAOAI
                            } else {
                                applyAutoTrackPrimaryMode(context, AutoTrackPrimaryMode.OFF)
                                XiaoAiHookConfig.setEnabled(context, false)
                                primaryMode = AutoTrackPrimaryMode.OFF
                            }
                            MiuixToastHelper.showShort(
                                context,
                                if (checked) "已开启 HyperOS 小爱接管" else "已关闭 HyperOS 小爱接管"
                            )
                        }
                    )
                    GlassDropdownPreference(
                        backdrop = LocalMiuixBackdrop.current,
                        title = "三指上滑行为",
                        summary = if (!xiaoAiActive) "仅 HyperOS · 开启上方开关后生效" else null,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.PageUp, Color(0xFF2F7BFF)) },
                        items = threeFingerItems,
                        selectedIndex = threeFingerIndex,
                        groupEdge = BookaGroupEdge.Middle,
                        onSelectedIndexChange = { idx ->
                            val fallback = idx == 1
                            val redirect = idx == 2
                            xiaoAiFallbackAi = fallback
                            xiaoAiRedirectThreeFinger = redirect
                            XiaoAiHookConfig.setFallbackAiEnabled(context, fallback)
                            XiaoAiHookConfig.setRedirectThreeFingerEnabled(context, redirect)
                            if (idx != 0 && !xiaoAiActive) {
                                applyAutoTrackPrimaryMode(context, AutoTrackPrimaryMode.HYPEROS_XIAOAI)
                                primaryMode = AutoTrackPrimaryMode.HYPEROS_XIAOAI
                            }
                            MiuixToastHelper.showShort(context, "三指上滑行为已设为：${threeFingerItems[idx]}")
                        }
                    )
                    SwitchPreference(
                        title = "澎湃 AI 系统识图",
                        summary = hyperAiStatus,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Image, Color(0xFF14B8A6)) },
                        checked = hyperAiEnabled,
                        groupEdge = BookaGroupEdge.Last,
                        onCheckedChange = {
                            hyperAiEnabled = it
                            HyperAiConfig.setEnabled(context, it)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiuixAutoTrackRecognitionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navigator = LocalMiuixSettingsNavigator.current
    val assistantConfig = remember { com.example.budgetapp.util.AssistantConfig(context) }

    var packTick by remember { mutableIntStateOf(0) }
    var recognitionLabel by remember {
        mutableStateOf(
            com.example.budgetapp.recognition.RecognitionSettings.label(
                com.example.budgetapp.recognition.RecognitionSettings.getMode(context)
            )
        )
    }
    var captureLabel by remember {
        mutableStateOf(
            com.example.budgetapp.capture.CaptureSettings.modeLabel(
                com.example.budgetapp.capture.CaptureSettings.getMode(context)
            )
        )
    }
    var allowlistLabel by remember {
        mutableStateOf(
            if (assistantConfig.isAllowlistModeEnabled) {
                "白名单 · ${assistantConfig.allowlistPackages.size} 个"
            } else {
                "全部第三方应用"
            }
        )
    }
    var autoScreenshotBill by remember { mutableStateOf(assistantConfig.isAutoScreenshotBillEnabled) }
    var seamlessAiFallback by remember { mutableStateOf(assistantConfig.isSeamlessAiFallbackEnabled) }
    val ocrPackUpdateAvailable = remember(packTick) {
        FeaturePackManager.isUpdateAvailable(context, FeaturePackManager.Pack.OCR)
    }
    val ocrInstalledVersion = remember(packTick) {
        FeaturePackManager.getInstalledVersion(context, FeaturePackManager.Pack.OCR)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                packTick++
                recognitionLabel = com.example.budgetapp.recognition.RecognitionSettings.label(
                    com.example.budgetapp.recognition.RecognitionSettings.getMode(context)
                )
                captureLabel = com.example.budgetapp.capture.CaptureSettings.modeLabel(
                    com.example.budgetapp.capture.CaptureSettings.getMode(context)
                )
                allowlistLabel = if (assistantConfig.isAllowlistModeEnabled) {
                    "白名单 · ${assistantConfig.allowlistPackages.size} 个"
                } else {
                    "全部第三方应用"
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val focus = LocalSettingsFocus.current
    val focusedKey = focus?.takeIf { it.active }?.key

    MiuixAdaptiveScaffold(title = "识别与截图", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackAllowlist),
                        title = "监听范围",
                        summary = allowlistLabel,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ThirdPartyAppsData, Color(0xFF5B6DF6)) },
                        groupEdge = BookaGroupEdge.First,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.AutoTrackAllowlist) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.RecognitionSettings),
                        title = "识别方式",
                        summary = recognitionLabel,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Scan, Color(0xFF2F7BFF)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.RecognitionSettings) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.ScreenshotSettings),
                        title = "截图方式",
                        summary = captureLabel,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ScreenCapture, Color(0xFF14B8A6)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.ScreenshotSettings) }
                    )
                    SwitchPreference(
                        title = "自动截图账单",
                        summary = "留存凭证副本至私有目录（防缓存清理）；临时无损识别图 5 分钟自动清理；仅同帧主窗口保守校对重叠 OCR 错字（不插入孤立节点，避免误触发）",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Photos, Color(0xFF24B54B)) },
                        checked = autoScreenshotBill,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            autoScreenshotBill = it
                            assistantConfig.setAutoScreenshotBillEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusTarget(
                            focusedKey?.let {
                                it.contains("无感") ||
                                    it.contains("兜底") ||
                                    it.contains("AI", ignoreCase = true)
                            } == true && !matchesSettingsFocusTitle("无感 AI 兜底识别", focus)
                        ),
                        title = "无感 AI 兜底识别",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AiScan, Color(0xFF7B61FF)) },
                        checked = seamlessAiFallback,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            seamlessAiFallback = it
                            assistantConfig.setSeamlessAiFallbackEnabled(it)
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(
                            MiuixSettingsRoute.FeaturePack(FeaturePackManager.Pack.VECTOR.id, false)
                        ),
                        title = "离线识别组件",
                        summary = if (ocrPackUpdateAvailable) {
                            "OCR 可更新至 v${FeaturePackManager.Pack.OCR.version}（当前 v$ocrInstalledVersion）"
                        } else null,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Download, Color(0xFFFF8F1F)) },
                        groupEdge = BookaGroupEdge.Last,
                        onClick = {
                            navigator?.invoke(
                                MiuixSettingsRoute.FeaturePack(FeaturePackManager.Pack.VECTOR.id, false)
                            ) ?: FeaturePackActivity.start(context, FeaturePackManager.Pack.VECTOR, false)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiuixAutoTrackFillConfirmScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val assistantConfig = remember { com.example.budgetapp.util.AssistantConfig(context) }

    var autoMealTime by remember { mutableStateOf(assistantConfig.isAutoMealTimeEnabled) }
    var autoLocation by remember { mutableStateOf(assistantConfig.isAutoLocationEnabled) }
    var autoLinkAccount by remember { mutableStateOf(assistantConfig.isAutoLinkAccountEnabled) }
    var autoMemoryCategory by remember { mutableStateOf(assistantConfig.isAutoMemoryCategoryEnabled) }
    var autoTag by remember { mutableStateOf(assistantConfig.isAutoTagEnabled) }
    var autoStripOrderNo by remember { mutableStateOf(assistantConfig.isAutoStripOrderNoEnabled) }
    var silentPost by remember { mutableStateOf(assistantConfig.isAutoTrackSilentPostEnabled) }
    var silentPostToast by remember { mutableStateOf(assistantConfig.isSilentPostToastEnabled) }
    var autoDuplicateHint by remember { mutableStateOf(assistantConfig.isAutoDuplicateHintEnabled) }
    var refundMatchHint by remember { mutableStateOf(assistantConfig.isRefundMatchHintEnabled) }
    var largeAmountConfirm by remember { mutableStateOf(assistantConfig.isLargeAmountConfirmEnabled) }
    var lowConfidenceConfirm by remember { mutableStateOf(assistantConfig.isLowConfidenceConfirmEnabled) }

    val listState = rememberLazyListState()
    val focus = LocalSettingsFocus.current
    val focusedKey = focus?.takeIf { it.active }?.key
    LaunchedEffect(focus?.key) {
        val target = focusedKey ?: return@LaunchedEffect
        val sectionIndex = if (
            target.contains("退款") ||
            target.contains("重复") ||
            target.contains("静默") ||
            target.contains("大额") ||
            target.contains("置信度")
        ) 1 else 0
        if (sectionIndex > 0) {
            kotlinx.coroutines.delay(150)
            listState.animateScrollToItem(sectionIndex)
        }
    }

    MiuixAdaptiveScaffold(title = "补全与确认", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsGroupHeader(title = "自动补全")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "自动根据时间区分早中晚餐",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.TimeLapse, Color(0xFFFF8F1F)) },
                        checked = autoMealTime,
                        groupEdge = BookaGroupEdge.First,
                        onCheckedChange = {
                            autoMealTime = it
                            assistantConfig.setAutoMealTimeEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动定位",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Location, Color(0xFF2F7BFF)) },
                        checked = autoLocation,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            autoLocation = it
                            assistantConfig.setAutoLocationEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动关联账户",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BankCard, Color(0xFF24B54B)) },
                        checked = autoLinkAccount,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            autoLinkAccount = it
                            assistantConfig.setAutoLinkAccountEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动记忆类别",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.MemoryFunction, Color(0xFF7B61FF)) },
                        checked = autoMemoryCategory,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            autoMemoryCategory = it
                            assistantConfig.setAutoMemoryCategoryEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动添加标签",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Tags, Color(0xFF14B8A6)) },
                        checked = autoTag,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            autoTag = it
                            assistantConfig.setAutoTagEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动去除备注单号噪声",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Clear, Color(0xFF6B7280)) },
                        checked = autoStripOrderNo,
                        groupEdge = BookaGroupEdge.Last,
                        onCheckedChange = {
                            autoStripOrderNo = it
                            assistantConfig.setAutoStripOrderNoEnabled(it)
                        }
                    )
                }
            }

            item {
                SettingsGroupHeader(title = "确认与提示")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "自动静默入账",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Ok, Color(0xFF24B54B)) },
                        checked = silentPost,
                        groupEdge = BookaGroupEdge.First,
                        onCheckedChange = {
                            silentPost = it
                            assistantConfig.setAutoTrackSilentPostEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "静默入账轻提示",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BlinkingPrompt, Color(0xFF2F7BFF)) },
                        checked = silentPostToast,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            silentPostToast = it
                            assistantConfig.setSilentPostToastEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "疑似重复账单提示",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SimilarFilter, Color(0xFFEF4444)) },
                        checked = autoDuplicateHint,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            autoDuplicateHint = it
                            assistantConfig.setAutoDuplicateHintEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusTarget(
                            focusedKey?.contains("退款") == true &&
                                !matchesSettingsFocusTitle("疑似退款原单提示", focus)
                        ),
                        title = "疑似退款原单提示",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Undo, Color(0xFFFF8F1F)) },
                        checked = refundMatchHint,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            refundMatchHint = it
                            assistantConfig.setRefundMatchHintEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "大额消费强制确认",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AuthenticityCheck, Color(0xFFEF4444)) },
                        checked = largeAmountConfirm,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = {
                            largeAmountConfirm = it
                            assistantConfig.setLargeAmountConfirmEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "低置信度弹窗确认",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Help, Color(0xFF5B6DF6)) },
                        checked = lowConfidenceConfirm,
                        groupEdge = BookaGroupEdge.Last,
                        onCheckedChange = {
                            lowConfidenceConfirm = it
                            assistantConfig.setLowConfidenceConfirmEnabled(it)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiuixAutoTrackRulesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navigator = LocalMiuixSettingsNavigator.current

    var packTick by remember { mutableIntStateOf(0) }
    var vectorEnabled by remember { mutableStateOf(VectorConfig.isEnabled(context)) }
    var pendingVectorEnable by remember { mutableStateOf(false) }
    val vectorPackReady = remember(packTick) {
        FeaturePackManager.isInstalled(context, FeaturePackManager.Pack.VECTOR)
    }

    LaunchedEffect(packTick, vectorPackReady, pendingVectorEnable) {
        if (pendingVectorEnable && vectorPackReady) {
            pendingVectorEnable = false
            vectorEnabled = true
            VectorConfig.setEnabled(context, true)
            com.example.budgetapp.vector.BgeEmbedder.get(context).warmUpAsync()
            MiuixToastHelper.showShort(context, "向量模型组件已就绪，已开启本地向量智能分类")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                packTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MiuixAdaptiveScaffold(title = "分类与规则", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "本地向量智能分类",
                        summary = if (vectorPackReady) null else "需先下载约 ${FeaturePackManager.Pack.VECTOR.approximateSize()} 组件",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.MindMap, Color(0xFF7B61FF)) },
                        checked = vectorEnabled && vectorPackReady,
                        groupEdge = BookaGroupEdge.First,
                        onCheckedChange = {
                            if (it && !vectorPackReady) {
                                pendingVectorEnable = true
                                vectorEnabled = false
                                MiuixToastHelper.showShort(context, "向量模型组件未下载，正在打开下载页面…")
                                navigator?.invoke(MiuixSettingsRoute.FeaturePack(FeaturePackManager.Pack.VECTOR.id, true))
                                    ?: FeaturePackActivity.start(context, FeaturePackManager.Pack.VECTOR, true)
                            } else {
                                pendingVectorEnable = false
                                vectorEnabled = it
                                VectorConfig.setEnabled(context, it)
                                if (it) {
                                    com.example.budgetapp.vector.BgeEmbedder.get(context).warmUpAsync()
                                }
                            }
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.VectorLearning),
                        title = "向量学习与样本管理",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Book, Color(0xFF5B6DF6)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.VectorLearning)
                                ?: context.startActivity(Intent(context, VectorLearningActivity::class.java))
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTagSettings),
                        title = "分类规则",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Filter, Color(0xFFFF8F1F)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.AutoTagSettings)
                                ?: context.startActivity(Intent(context, AutoTagSettingsActivity::class.java))
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiCategoryRule),
                        title = "AI 分类关键字规则",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AiWriting, Color(0xFF2F7BFF)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.AiCategoryRule)
                                ?: context.startActivity(Intent(context, AiCategoryRuleActivity::class.java))
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.KeywordSetting),
                        title = "收支关键字管理",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Edit, Color(0xFF14B8A6)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.KeywordSetting)
                                ?: context.startActivity(Intent(context, KeywordSettingActivity::class.java))
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.A11yRuleManager),
                        title = "无障碍规则集",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccessControl, Color(0xFF24B54B)) },
                        groupEdge = BookaGroupEdge.Last,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.A11yRuleManager) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun MiuixAutoTrackPermissionsScreen(
    onBack: () -> Unit,
    onToggleShizuku: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navigator = LocalMiuixSettingsNavigator.current
    val scope = rememberCoroutineScope()
    val assistantSp = remember { context.getSharedPreferences("assistant_settings", Context.MODE_PRIVATE) }

    var tick by remember { mutableIntStateOf(0) }
    var shizukuEnabled by remember { mutableStateOf(assistantSp.getBoolean("shizuku_keep_alive_enabled", false)) }
    val shizukuStatus = remember(shizukuEnabled, tick) {
        if (ShizukuManager.hasShizukuPermission()) "已授权" else "未授权或未运行"
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                tick++
                shizukuEnabled = assistantSp.getBoolean("shizuku_keep_alive_enabled", false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MiuixAdaptiveScaffold(title = "权限与诊断", onBack = onBack) { paddingValues, _ ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "AI 一键识屏快捷接口",
                        summary = "booka://ai-scan",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AiScan, Color(0xFF7B61FF)) },
                        groupEdge = BookaGroupEdge.First,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("AI 一键识屏", "booka://ai-scan"))
                            MiuixToastHelper.showShort(context, "已复制 booka://ai-scan")
                        }
                    )
                    SwitchPreference(
                        title = "Shizuku 无障碍保活",
                        summary = shizukuStatus,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BatteryPowerSavingMode, Color(0xFF24B54B)) },
                        checked = shizukuEnabled,
                        groupEdge = BookaGroupEdge.Middle,
                        onCheckedChange = { checked ->
                            shizukuEnabled = checked
                            assistantSp.edit().putBoolean("shizuku_keep_alive_enabled", checked).apply()
                            if (onToggleShizuku != null) {
                                onToggleShizuku(checked)
                            } else {
                                handleShizukuKeepAliveToggle(context, scope, checked)
                            }
                        }
                    )
                    ArrowPreference(
                        title = "系统无障碍服务设置",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccessControl, Color(0xFF2F7BFF)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            } catch (_: Exception) {
                                MiuixToastHelper.showShort(context, "无法打开无障碍设置")
                            }
                        }
                    )
                    ArrowPreference(
                        title = "系统悬浮窗权限设置",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SmallWindow, Color(0xFFFF8F1F)) },
                        groupEdge = BookaGroupEdge.Middle,
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            } catch (_: Exception) {
                                MiuixToastHelper.showShort(context, "无法打开悬浮窗设置")
                            }
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackDiagnostics),
                        title = "无障碍诊断",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.RepairFill, Color(0xFF6B7280)) },
                        groupEdge = BookaGroupEdge.Last,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.AutoTrackDiagnostics) }
                    )
                }
            }
        }
    }
}
