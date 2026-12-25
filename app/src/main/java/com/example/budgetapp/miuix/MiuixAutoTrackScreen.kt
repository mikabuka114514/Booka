package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import com.example.budgetapp.ui.AssistantManagerActivity
import top.yukonga.miuix.kmp.preference.ArrowPreference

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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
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

    MiuixAdaptiveScaffold(title = "自动记账", onBack = onBack) { paddingValues, _ ->
        LazyColumn(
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
                SmallTitle(text = "自动记账通道")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AssistantManager),
                        title = "记账助手设置",
                        summary = "无障碍读屏、银行短信、截图与小爱等自动记账通道",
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
                SmallTitle(text = "诊断")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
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