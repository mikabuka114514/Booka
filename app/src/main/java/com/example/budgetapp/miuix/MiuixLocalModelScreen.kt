package com.example.budgetapp.miuix

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.Download
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ai.MobiInferClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 本地模型（MobiInfer）独立设置页：设置 → 记账与 AI → 本地模型（MobiInfer）。
 *
 * <p>MobiInfer 的模型下载与加载只能在它自己的 App 内完成（模型管理 → 下载并加载 → 启动本地 API 服务）。
 * 本页负责：检测 MobiInfer 本地 OpenAI 兼容 API（默认 http://127.0.0.1:8080/v1）、拉取它当前已加载的模型
 * （GET /v1/models），点选后直接写入 Booka 的 AI 记账配置（文本模型；多模态模型同步写入视觉模型）。</p>
 */
@Composable
internal fun MiuixLocalModelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val initial = remember { AiConfig.load(context) }

    var baseUrl by remember {
        mutableStateOf(
            MobiInferClient.pickProbeBaseUrl(
                initial.textBaseUrl ?: "",
                initial.baseUrl ?: ""
            )
        )
    }
    var apiKey by remember {
        val existing = initial.textApiKey?.trim().orEmpty()
            .ifEmpty { initial.apiKey?.trim().orEmpty() }
        mutableStateOf(existing.ifEmpty { MobiInferClient.DEFAULT_PLACEHOLDER_API_KEY })
    }

    // 已生效的记账模型（用于页首展示）
    var savedTextModel by remember { mutableStateOf(initial.textModel?.trim().orEmpty()) }
    var savedVisionModel by remember { mutableStateOf(initial.visionModel?.trim().orEmpty()) }
    var savedTextBaseUrl by remember { mutableStateOf(initial.textBaseUrl?.trim().orEmpty()) }

    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("未检测：点下方「检测并拉取模型」") }
    var models by remember { mutableStateOf<List<MobiInferClient.ModelInfo>>(emptyList()) }
    var probedUrl by remember { mutableStateOf("") }

    fun applyModel(model: MobiInferClient.ModelInfo) {
        val cfg = AiConfig.load(context)
        val url = probedUrl.ifBlank { MobiInferClient.normalizeBaseUrl(baseUrl) }
        val key = apiKey.trim().ifEmpty { MobiInferClient.DEFAULT_PLACEHOLDER_API_KEY }
        cfg.textModel = model.id
        cfg.textBaseUrl = url
        cfg.textApiKey = key
        if (model.multimodal) {
            cfg.visionModel = model.id
            cfg.visionBaseUrl = url
            cfg.visionApiKey = key
        }
        cfg.save(context)
        savedTextModel = model.id
        savedTextBaseUrl = url
        if (model.multimodal) savedVisionModel = model.id
        status = if (model.multimodal) {
            "已保存为文本模型 + 视觉模型：${model.id}"
        } else {
            "已保存为文本模型：${model.id}"
        }
        MiuixToastHelper.showShort(
            context,
            if (model.multimodal) "已保存：文本模型 + 视觉模型 = ${model.id}" else "已保存：文本模型 = ${model.id}"
        )
    }

    fun probe() {
        if (probing) return
        probing = true
        val url = MobiInferClient.normalizeBaseUrl(baseUrl)
        val key = apiKey.trim().ifEmpty { MobiInferClient.DEFAULT_PLACEHOLDER_API_KEY }
        status = "正在检测 $url …"
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { MobiInferClient.listModels(url, key) }
            }
            probing = false
            val list = outcome.getOrNull()
            if (list == null) {
                models = emptyList()
                val reason = outcome.exceptionOrNull()?.message ?: "连接 MobiInfer 失败"
                status = "未连接 · $reason"
                MiuixToastHelper.showLong(context, reason)
                return@launch
            }
            probedUrl = url
            models = list
            if (list.isEmpty()) {
                status = "已连接，但 MobiInfer 还没有加载模型"
                MiuixToastHelper.showLong(
                    context,
                    "已连接到 MobiInfer，但没有可用模型：请先在 MobiInfer 的「模型管理」下载并加载模型"
                )
            } else {
                status = "已连接 · 检测到 ${list.size} 个模型，点一下即可设为记账模型"
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "本地模型（MobiInfer）",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "当前记账模型")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (savedTextModel.isBlank()) "文本模型：未设置" else "文本模型：$savedTextModel",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (savedVisionModel.isBlank()) "视觉模型：未设置" else "视觉模型：$savedVisionModel",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        if (MobiInferClient.isLoopbackUrl(savedTextBaseUrl)) {
                            Text(
                                text = "本地地址：$savedTextBaseUrl",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "连接 MobiInfer 本地 API")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "使用前先在手机上安装 MobiInfer：到它的「模型管理」下载并加载模型，再到「运行与连接 → 本地 API 服务（实验性质）」点「启动」。模型下载只能在 MobiInfer 里完成；这里会拉取它当前已加载的模型并直接写入 Booka 的 AI 记账配置（「启用 AI 记账」开关仍在 AI 记账配置里）。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        TextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = "MobiInfer 本地 API 地址",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = "API 密钥",
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "MobiInfer 未设置鉴权保持默认即可",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "状态：$status",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                text = if (probing) "检测中…" else "检测并拉取模型",
                                onClick = { probe() },
                                enabled = !probing,
                                modifier = Modifier.weight(1f),
                                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                            TextButton(
                                text = if (MobiInferClient.isInstalled(context)) "打开 MobiInfer" else "下载 MobiInfer",
                                onClick = {
                                    if (!MobiInferClient.openApp(context)) {
                                        MobiInferClient.openDownloadPage(context)
                                        MiuixToastHelper.showLong(
                                            context,
                                            "未安装 MobiInfer，已打开下载页；安装后先在 App 内下载并加载模型、启动本地 API"
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            if (models.isNotEmpty()) {
                item {
                    SmallTitle(text = "已拉取的模型（点一下设为记账模型）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            models.forEach { m ->
                                val summary = buildList {
                                    if (m.multimodal) add("多模态 · 同步设为视觉模型")
                                    if (m.contextSize > 0) add("上下文 ${m.contextSize}")
                                }.joinToString(" · ").ifEmpty { "纯文本模型" }
                                ArrowPreference(
                                    title = m.id,
                                    summary = summary,
                                    startAction = { SettingsIconBadge(MiuixIcons.Symbol.Device, Color(0xFF24B54B)) },
                                    onClick = { applyModel(m) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "没有安装或连不上？")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "去 GitHub Releases 下载 MobiInfer",
                        summary = "需骁龙 8 Elite / 8 Elite Gen 5 / 8 Elite Gen 6 机型",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Download, Color(0xFF2F7BFF)) },
                        onClick = { MobiInferClient.openDownloadPage(context) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiSetting),
                        title = "去 AI 记账配置",
                        summary = "查看完整模型配置与「启用 AI 记账」开关",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Ai, Color(0xFF7B61FF)) },
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.AiSetting)
                                ?: context.startActivity(
                                    Intent(context, com.example.budgetapp.ui.AiSettingActivity::class.java)
                                )
                        }
                    )
                }
            }
        }
    }
}