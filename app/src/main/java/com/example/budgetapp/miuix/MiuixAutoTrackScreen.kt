package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.keepalive.AccessibilityStatusHelper
import com.example.budgetapp.ui.AssistantManagerActivity
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 自动记账统一入口：把原先散落在设置根页的「记账助手设置 / 识别方式 / 截图方式」
 * 收拢为一页，用 Miuix 偏好项承载。
 */
@Composable
internal fun MiuixAutoTrackScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navigator = LocalMiuixSettingsNavigator.current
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
    val assistantConfig = remember { com.example.budgetapp.util.AssistantConfig(context) }
    var allowlistLabel by remember {
        mutableStateOf(
            if (assistantConfig.isAllowlistModeEnabled) {
                "智能白名单 · 已自选 ${assistantConfig.allowlistPackages.size} 个"
            } else {
                "全部第三方应用"
            }
        )
    }
    var autoMealTime by remember { mutableStateOf(assistantConfig.isAutoMealTimeEnabled) }
    var autoLocation by remember { mutableStateOf(assistantConfig.isAutoLocationEnabled) }
    var autoLinkAccount by remember { mutableStateOf(assistantConfig.isAutoLinkAccountEnabled) }
    var autoMemoryCategory by remember { mutableStateOf(assistantConfig.isAutoMemoryCategoryEnabled) }
    var autoScreenshotBill by remember { mutableStateOf(assistantConfig.isAutoScreenshotBillEnabled) }
    var seamlessAiFallback by remember { mutableStateOf(assistantConfig.isSeamlessAiFallbackEnabled) }
    var autoDuplicateHint by remember { mutableStateOf(assistantConfig.isAutoDuplicateHintEnabled) }
    var refundMatchHint by remember { mutableStateOf(assistantConfig.isRefundMatchHintEnabled) }
    var autoTag by remember { mutableStateOf(assistantConfig.isAutoTagEnabled) }
    var largeAmountConfirm by remember { mutableStateOf(assistantConfig.isLargeAmountConfirmEnabled) }
    var silentPostToast by remember { mutableStateOf(assistantConfig.isSilentPostToastEnabled) }
    var autoStripOrderNo by remember { mutableStateOf(assistantConfig.isAutoStripOrderNoEnabled) }
    var lowConfidenceConfirm by remember { mutableStateOf(assistantConfig.isLowConfidenceConfirmEnabled) }
    var a11yStatus by remember { mutableStateOf(AccessibilityStatusHelper.getStatus(context)) }
    val isColorOs = remember { AccessibilityStatusHelper.isColorOs() }
    var silentPost by remember { mutableStateOf(assistantConfig.isAutoTrackSilentPostEnabled) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val previousStatus = a11yStatus
                val nextStatus = AccessibilityStatusHelper.getStatus(context)
                a11yStatus = nextStatus
                if (previousStatus != AccessibilityStatusHelper.Status.RUNNING &&
                    nextStatus == AccessibilityStatusHelper.Status.RUNNING
                ) {
                    MiuixToastHelper.showShort(context, "无障碍自动记账已就绪")
                }
                recognitionLabel = com.example.budgetapp.recognition.RecognitionSettings.label(
                    com.example.budgetapp.recognition.RecognitionSettings.getMode(context)
                )
                captureLabel = com.example.budgetapp.capture.CaptureSettings.modeLabel(
                    com.example.budgetapp.capture.CaptureSettings.getMode(context)
                )
                allowlistLabel = if (assistantConfig.isAllowlistModeEnabled) {
                    "智能白名单 · 已自选 ${assistantConfig.allowlistPackages.size} 个"
                } else {
                    "全部第三方应用"
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val listState = rememberLazyListState()
    var focusedKey by remember { mutableStateOf<String?>(null) }
    AutoClearFocusHighlight(focusedKey = focusedKey, onClear = { focusedKey = null })
    LaunchedEffect(Unit) {
        val target = MiuixSettingsFocus.consume(MiuixSettingsRoute.AutoTrack) ?: return@LaunchedEffect
        focusedKey = target
        val sectionIndex = when {
            target.contains("AI 兜底", ignoreCase = true) || target.contains("无感", ignoreCase = true) ||
                target.contains("截图", ignoreCase = true) || target.contains("识别方式", ignoreCase = true) -> 2
            target.contains("智能补全", ignoreCase = true) || target.contains("早中晚", ignoreCase = true) ||
                target.contains("定位", ignoreCase = true) || target.contains("关联账户", ignoreCase = true) ||
                target.contains("记忆类别", ignoreCase = true) || target.contains("标签", ignoreCase = true) ||
                target.contains("单号", ignoreCase = true) -> 3
            target.contains("静默", ignoreCase = true) || target.contains("重复", ignoreCase = true) ||
                target.contains("退款", ignoreCase = true) || target.contains("大额", ignoreCase = true) ||
                target.contains("置信度", ignoreCase = true) || target.contains("确认与入账", ignoreCase = true) -> 4
            target.contains("快捷", ignoreCase = true) || target.contains("识屏", ignoreCase = true) -> 5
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
            item {
                val dotColor = when (a11yStatus) {
                    AccessibilityStatusHelper.Status.RUNNING -> Color(0xFF22C55E)
                    AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND -> Color(0xFFF59E0B)
                    AccessibilityStatusHelper.Status.SWITCH_OFF -> Color(0xFFEF4444)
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
            item {
                SmallTitle(text = "自动记账通道")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier
                            .navTransitionSource(MiuixSettingsRoute.AssistantManager)
                            .settingsFocusHighlight(
                                focusedKey?.contains("剪贴板", ignoreCase = true) == true ||
                                    focusedKey?.contains("短信", ignoreCase = true) == true ||
                                    focusedKey?.contains("记账助手", ignoreCase = true) == true
                            ),
                        title = "记账助手设置",
                        summary = "无障碍读屏、银行短信、剪贴板短信、截图与小爱等自动记账通道",
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.AssistantManager)
                                ?: context.startActivity(Intent(context, AssistantManagerActivity::class.java))
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackAllowlist),
                        title = "监听范围",
                        summary = allowlistLabel,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.AutoTrackAllowlist) }
                    )
                }
            }

            item {
                SmallTitle(text = "识别与截图")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.RecognitionSettings),
                        title = "识别方式",
                        summary = recognitionLabel,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.RecognitionSettings) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.ScreenshotSettings),
                        title = "截图方式",
                        summary = captureLabel,
                        onClick = { navigator?.invoke(MiuixSettingsRoute.ScreenshotSettings) }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("自动截图", ignoreCase = true) == true),
                        title = "自动截图账单",
                        summary = "识别账单时自动保存截图凭证到该笔记录",
                        checked = autoScreenshotBill,
                        onCheckedChange = {
                            autoScreenshotBill = it
                            assistantConfig.setAutoScreenshotBillEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("AI 兜底", ignoreCase = true) == true || focusedKey?.contains("无感", ignoreCase = true) == true),
                        title = "无感 AI 兜底识别",
                        summary = "页面节点为空或本地 OCR 失败时自动截屏交 AI 识别并震动提示，未识别出账单则静默结束，仍需确认后入账",
                        checked = seamlessAiFallback,
                        onCheckedChange = {
                            seamlessAiFallback = it
                            assistantConfig.setSeamlessAiFallbackEnabled(it)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "智能补全")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "自动根据时间区分早中晚餐",
                        summary = "餐饮类按消费时段自动区分早餐、午餐、晚餐、夜宵",
                        checked = autoMealTime,
                        onCheckedChange = {
                            autoMealTime = it
                            assistantConfig.setAutoMealTimeEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("定位", ignoreCase = true) == true),
                        title = "自动定位",
                        summary = "记账时自动附带当前位置信息（需定位权限）",
                        checked = autoLocation,
                        onCheckedChange = {
                            autoLocation = it
                            assistantConfig.setAutoLocationEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动关联账户",
                        summary = "根据支付方式自动匹配已有资产账户",
                        checked = autoLinkAccount,
                        onCheckedChange = {
                            autoLinkAccount = it
                            assistantConfig.setAutoLinkAccountEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动记忆类别",
                        summary = "修改分类后记住商户映射，下次自动带出",
                        checked = autoMemoryCategory,
                        onCheckedChange = {
                            autoMemoryCategory = it
                            assistantConfig.setAutoMemoryCategoryEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动添加标签",
                        summary = "按规则或商户自动打标，如 #外卖、#订阅",
                        checked = autoTag,
                        onCheckedChange = {
                            autoTag = it
                            assistantConfig.setAutoTagEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "自动去除备注单号噪声",
                        summary = "清理“单号 xxx”等冗余文字，保持备注简洁",
                        checked = autoStripOrderNo,
                        onCheckedChange = {
                            autoStripOrderNo = it
                            assistantConfig.setAutoStripOrderNoEnabled(it)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "确认与入账")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("静默", ignoreCase = true) == true && focusedKey?.contains("轻提示", ignoreCase = true) != true),
                        title = "自动静默入账",
                        summary = "高置信度账单直接入账（默认关闭，仅弹窗确认）",
                        checked = silentPost,
                        onCheckedChange = {
                            silentPost = it
                            assistantConfig.setAutoTrackSilentPostEnabled(it)
                        }
                    )
                    SwitchPreference(
                        title = "静默入账轻提示",
                        summary = "自动入账后弹出简要提示，方便及时核对",
                        checked = silentPostToast,
                        onCheckedChange = {
                            silentPostToast = it
                            assistantConfig.setSilentPostToastEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("重复", ignoreCase = true) == true),
                        title = "疑似重复账单提示",
                        summary = "短时间同金额/同商户提醒，避免重复入账",
                        checked = autoDuplicateHint,
                        onCheckedChange = {
                            autoDuplicateHint = it
                            assistantConfig.setAutoDuplicateHintEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("退款", ignoreCase = true) == true),
                        title = "疑似退款原单提示",
                        summary = "收入类账单自动匹配近 90 天疑似原单，仅在详情/确认页提示，手动确认后抵扣",
                        checked = refundMatchHint,
                        onCheckedChange = {
                            refundMatchHint = it
                            assistantConfig.setRefundMatchHintEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("大额", ignoreCase = true) == true),
                        title = "大额消费强制确认",
                        summary = "金额 ≥ 500 元时始终弹窗确认，不静默入账",
                        checked = largeAmountConfirm,
                        onCheckedChange = {
                            largeAmountConfirm = it
                            assistantConfig.setLargeAmountConfirmEnabled(it)
                        }
                    )
                    SwitchPreference(
                        modifier = Modifier.settingsFocusHighlight(focusedKey?.contains("置信度", ignoreCase = true) == true),
                        title = "低置信度弹窗确认",
                        summary = "识别不确定时自动弹确认窗，不直接落库",
                        checked = lowConfidenceConfirm,
                        onCheckedChange = {
                            lowConfidenceConfirm = it
                            assistantConfig.setLowConfidenceConfirmEnabled(it)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "快捷触发")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "AI 一键识屏快捷接口",
                        summary = "booka://ai-scan · 可绑双击背盖/侧边栏/Tasker，点击复制（4 秒冷却）",
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("AI 一键识屏", "booka://ai-scan"))
                            MiuixToastHelper.showShort(context, "已复制 booka://ai-scan")
                        }
                    )
                }
            }
            item {
                SmallTitle(text = "规则与诊断")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.A11yRuleManager),
                        title = "无障碍规则集",
                        summary = "管理自定义无障碍识别规则与导入/导出",
                        onClick = { navigator?.invoke(MiuixSettingsRoute.A11yRuleManager) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackDiagnostics),
                        title = "无障碍诊断",
                        summary = "服务状态、最近扫描、按渠道统计（仅本机，可复制脱敏摘要）",
                        onClick = { navigator?.invoke(MiuixSettingsRoute.AutoTrackDiagnostics) }
                    )
                }
            }
        }
    }
}