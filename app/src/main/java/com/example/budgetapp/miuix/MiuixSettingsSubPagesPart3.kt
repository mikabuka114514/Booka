package com.example.budgetapp.miuix

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.AiWriting
import top.yukonga.miuix.kmp.icon.symbol.Cycle
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.UsageHelp
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.KeywordSettingActivity
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ai.MobiInferClient
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.RecurringRule
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.ui.AiCategoryRuleActivity
import com.example.budgetapp.ui.AiGuideActivity
import com.example.budgetapp.ui.AiModelManagerActivity
import com.example.budgetapp.ui.AiPromptEditorActivity
import com.example.budgetapp.ui.AutoTagSettingsActivity
import com.example.budgetapp.ui.VectorLearningActivity
import com.example.budgetapp.pack.FeaturePackActivity
import com.example.budgetapp.pack.FeaturePackManager
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.RecurringTransactionManager
import com.example.budgetapp.util.ScreenshotAutoSaveManager
import com.example.budgetapp.util.ShizukuManager
import com.example.budgetapp.util.SuperIslandNotifier
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.autotrack.SmsBillParser
import com.example.budgetapp.vector.VectorConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.hyperai.HyperAiConfig
import com.example.budgetapp.hyperai.HyperAiOcrEngine
import com.example.budgetapp.xiaoai.XiaoAiHookConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.IconButton
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.BasicComponent
import com.example.budgetapp.design.BookaGroupEdge
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.RadioButtonPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import java.util.Calendar
import java.util.Locale

// =====================================================================
// 1. AiSettingActivity (AI 记账配置)
// =====================================================================
object MiuixAiSettingEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixSeamlessPage(activity = activity) { controller ->
                MiuixAiSettingScreen(onBack = { controller.dismiss() })
            }
        }
    }
}

@Composable
internal fun MiuixAiSettingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val initial = remember { AiConfig.load(context) }
    val screenshotMgr = remember { ScreenshotAutoSaveManager(context) }
    val appPrefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var enabled by remember { mutableStateOf(initial.enabled) }
    var screenshotAutoSave by remember { mutableStateOf(screenshotMgr.isEnabled) }
    var saveChatHistory by remember {
        mutableStateOf(com.example.budgetapp.ai.AiChatHistoryManager.isSaveHistoryEnabled(context))
    }
    var showPresetQuestions by remember {
        mutableStateOf(AiConfig.isShowPresetQuestionsEnabled(context))
    }
    var allowModelThinking by remember {
        mutableStateOf(com.example.budgetapp.ai.AiThinkingStore.isAllowModelThinking(context))
    }
    var showThinkingProcess by remember {
        mutableStateOf(com.example.budgetapp.ai.AiThinkingStore.isShowThinkingProcess(context))
    }

    var baseUrl by remember { mutableStateOf(initial.baseUrl ?: "") }
    var apiKey by remember { mutableStateOf(initial.apiKey ?: "") }

    var textModel by remember { mutableStateOf(initial.textModel ?: "") }
    var textBaseUrl by remember { mutableStateOf(initial.textBaseUrl ?: "") }
    var textApiKey by remember { mutableStateOf(initial.textApiKey ?: "") }

    var visionModel by remember { mutableStateOf(initial.visionModel ?: "") }
    var visionBaseUrl by remember { mutableStateOf(initial.visionBaseUrl ?: "") }
    var visionApiKey by remember { mutableStateOf(initial.visionApiKey ?: "") }

    var audioModel by remember { mutableStateOf(initial.audioModel ?: "") }
    var audioBaseUrl by remember { mutableStateOf(initial.audioBaseUrl ?: "") }
    var audioApiKey by remember { mutableStateOf(initial.audioApiKey ?: "") }

    var selectedModelTab by remember { mutableIntStateOf(0) } // 0=文本, 1=视觉, 2=音频
    var showProfilePicker by remember { mutableStateOf(false) }

    // MobiInfer 端侧本地模型：检测 /v1/models 并把已加载的模型一键写入上面的模型配置
    val aiSettingScope = rememberCoroutineScope()
    var mobiInferProbing by remember { mutableStateOf(false) }
    var mobiInferStatus by remember {
        mutableStateOf(
            if (MobiInferClient.isLoopbackUrl(if (textBaseUrl.isNotBlank()) textBaseUrl else baseUrl)) {
                "已填写本机地址 · 点击「检测并拉取模型」确认连接"
            } else {
                "未检测"
            }
        )
    }
    var mobiInferModels by remember { mutableStateOf<List<MobiInferClient.ModelInfo>>(emptyList()) }
    var mobiInferProbeUrl by remember { mutableStateOf(MobiInferClient.DEFAULT_BASE_URL) }
    var showMobiInferPicker by remember { mutableStateOf(false) }

    // 通用服务商：拉取 /models 后弹窗点选模型
    var fetchingProviderModels by remember { mutableStateOf(false) }
    var providerModelsStatus by remember { mutableStateOf("") }
    var providerModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var providerModelTab by remember { mutableIntStateOf(0) }
    var providerModelSearch by remember { mutableStateOf("") }
    var showProviderModelPicker by remember { mutableStateOf(false) }

    fun applyMobiInferModel(model: MobiInferClient.ModelInfo, url: String) {
        val prevTextUrl = textBaseUrl
        val prevTextKey = textApiKey
        textModel = model.id
        textBaseUrl = url
        textApiKey = if (MobiInferClient.isLoopbackUrl(prevTextUrl) && prevTextKey.isNotBlank()) {
            prevTextKey
        } else {
            MobiInferClient.DEFAULT_PLACEHOLDER_API_KEY
        }
        if (model.multimodal) {
            val prevVisionUrl = visionBaseUrl
            val prevVisionKey = visionApiKey
            visionModel = model.id
            visionBaseUrl = url
            visionApiKey = if (MobiInferClient.isLoopbackUrl(prevVisionUrl) && prevVisionKey.isNotBlank()) {
                prevVisionKey
            } else {
                MobiInferClient.DEFAULT_PLACEHOLDER_API_KEY
            }
        }
        mobiInferStatus = if (model.multimodal) {
            "已连接 · ${model.id}（已填入文本模型 + 视觉模型，保存后生效）"
        } else {
            "已连接 · ${model.id}（已填入文本模型，保存后生效）"
        }
    }

    fun probeMobiInfer(forceUrl: String? = null) {
        if (mobiInferProbing) return
        mobiInferProbing = true
        mobiInferStatus = "正在检测 MobiInfer 本地 API…"
        val probeUrl = forceUrl ?: MobiInferClient.pickProbeBaseUrl(textBaseUrl, baseUrl)
        val probeKey = textApiKey.trim()
            .ifEmpty { apiKey.trim() }
            .ifEmpty { MobiInferClient.DEFAULT_PLACEHOLDER_API_KEY }
        aiSettingScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { MobiInferClient.listModels(probeUrl, probeKey) }
            }
            mobiInferProbing = false
            val models = outcome.getOrNull()
            if (models == null) {
                val reason = outcome.exceptionOrNull()?.message ?: "连接 MobiInfer 失败"
                mobiInferStatus = "未连接 · $reason"
                MiuixToastHelper.showLong(context, reason)
                return@launch
            }
            if (models.isEmpty()) {
                mobiInferStatus = "已连接，但 MobiInfer 还没有加载模型"
                MiuixToastHelper.showLong(
                    context,
                    "已连接到 MobiInfer，但没有可用模型：请先在 MobiInfer 的「模型管理」下载并加载模型"
                )
                return@launch
            }
            mobiInferProbeUrl = probeUrl
            mobiInferModels = models
            if (models.size == 1) {
                applyMobiInferModel(models[0], probeUrl)
                MiuixToastHelper.showShort(context, "已填入 MobiInfer 模型：${models[0].id}")
            } else {
                mobiInferStatus = "已连接 · 检测到 ${models.size} 个模型"
                showMobiInferPicker = true
            }
        }
    }

    fun providerEndpointForTab(tab: Int): Pair<String, String> {
        fun pick(vararg values: String): String =
            values.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return when (tab) {
            0 -> pick(textBaseUrl, baseUrl) to pick(textApiKey, apiKey)
            1 -> pick(visionBaseUrl, textBaseUrl, baseUrl) to pick(visionApiKey, textApiKey, apiKey)
            else -> pick(audioBaseUrl, textBaseUrl, baseUrl) to pick(audioApiKey, textApiKey, apiKey)
        }
    }

    fun applyProviderModel(tab: Int, model: String) {
        when (tab) {
            0 -> textModel = model
            1 -> visionModel = model
            else -> audioModel = model
        }
    }

    fun fetchProviderModels() {
        if (fetchingProviderModels) return
        val tab = selectedModelTab
        val (fetchBaseUrl, fetchApiKey) = providerEndpointForTab(tab)
        if (fetchBaseUrl.isBlank()) {
            providerModelsStatus = "请先填写 Base URL"
            MiuixToastHelper.showLong(context, "请先填写 Base URL")
            return
        }
        fetchingProviderModels = true
        providerModelsStatus = "正在拉取模型列表…"
        aiSettingScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    com.example.budgetapp.ai.AiAccountingClient().fetchModels(fetchBaseUrl, fetchApiKey)
                }
            }
            fetchingProviderModels = false
            val models = outcome.getOrNull()
            if (models == null) {
                val reason = outcome.exceptionOrNull()?.message ?: "拉取失败"
                providerModelsStatus = "拉取失败：$reason"
                MiuixToastHelper.showLong(context, "拉取模型失败：$reason")
                return@launch
            }
            if (models.isEmpty()) {
                providerModelsStatus = "接口未返回可用模型"
                MiuixToastHelper.showLong(context, "接口未返回可用模型，请检查服务商是否支持 /models")
                return@launch
            }
            providerModels = models
            providerModelTab = tab
            providerModelSearch = ""
            if (models.size == 1) {
                applyProviderModel(tab, models[0])
                providerModelsStatus = "已填入模型：${models[0]}"
                MiuixToastHelper.showShort(context, "已填入模型：${models[0]}")
            } else {
                providerModelsStatus = "已拉取 ${models.size} 个模型"
                showProviderModelPicker = true
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "AI 记账配置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Help.toImageVector(),
                contentDescription = "配置指南",
                onClick = {
                    navigator?.invoke(MiuixSettingsRoute.AiGuide)
                        ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                },
                modifier = Modifier.padding(end = 14.dp).navTransitionSource(MiuixSettingsRoute.AiGuide)
            )
        }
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
                    SmallTitle(text = "功能开关")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = "启用 AI 记账",
                            summary = "通过文本、图片或语音智能解析账单",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Ai, Color(0xFF7B61FF)) },
                            checked = enabled,
                            onCheckedChange = { enabled = it }
                        )
                        SwitchPreference(
                            title = "截图自动保存为照片备注",
                            summary = "AI 识图记账时自动保存原截图到照片备注目录",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Photos, Color(0xFF24B54B)) },
                            checked = screenshotAutoSave,
                            onCheckedChange = {
                                screenshotAutoSave = it
                                screenshotMgr.isEnabled = it
                            }
                        )
                        SwitchPreference(
                            title = "保存对话历史记录",
                            summary = "开启后自动保存 AI 记账助手对话，默认不保存",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notes, Color(0xFF2F7BFF)) },
                            checked = saveChatHistory,
                            onCheckedChange = {
                                saveChatHistory = it
                                com.example.budgetapp.ai.AiChatHistoryManager.setSaveHistoryEnabled(context, it)
                            }
                        )
                        SwitchPreference(
                            title = "显示预设问题",
                            summary = "在 AI 记账助手显示快捷提问胶囊，关闭后更简洁",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Help, Color(0xFF14B8A6)) },
                            checked = showPresetQuestions,
                            onCheckedChange = {
                                showPresetQuestions = it
                                AiConfig.setShowPresetQuestionsEnabled(context, it)
                            }
                        )
                        SwitchPreference(
                            title = "允许模型思考",
                            summary = "开启后不再对混合推理模型（如 Qwen3/Qwen4）关闭思考，可能增加响应耗时",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.MindMap, Color(0xFF5B6DF6)) },
                            checked = allowModelThinking,
                            onCheckedChange = {
                                allowModelThinking = it
                                com.example.budgetapp.ai.AiThinkingStore.setAllowModelThinking(context, it)
                            }
                        )
                        SwitchPreference(
                            title = "展示思考过程",
                            summary = "在 AI 调用点旁显示「思考过程」入口，点击可查看推理内容",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Show, Color(0xFFFF8F1F)) },
                            checked = showThinkingProcess,
                            onCheckedChange = {
                                showThinkingProcess = it
                                com.example.budgetapp.ai.AiThinkingStore.setShowThinkingProcess(context, it)
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "常见服务商预设")
                    val presets = listOf(
                        Triple("请选择预设", "", ""),
                        Triple("OpenAI", "https://api.openai.com/v1", "gpt-5.4-mini"),
                        Triple("阿里百炼 (通义千问)", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen3.7-plus"),
                        Triple("DeepSeek", "https://api.deepseek.com", "deepseek-flash"),
                        Triple("Kimi (月之暗面)", "https://api.moonshot.cn/v1", "kimi-k3.1-pro"),
                        Triple("MiMo (小米)", "https://api.xiaomimimo.com/v1", "mimo-v2.6-flash"),
                        Triple("MiniMax", "https://api.minimax.cn/v1", "MiniMax-M4"),
                        Triple("硅基流动 (SiliconFlow)", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V4.1-Flash"),
                        Triple("魔搭社区 (ModelScope)", "https://api-inference.modelscope.cn/v1", "Qwen/Qwen3.8-27B"),
                        Triple("阶跃星辰 (StepFun)", "https://api.stepfun.com/v1", "step-5"),
                        Triple("智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-5.4"),
                        Triple("火山引擎 (豆包)", "https://ark.cn-beijing.volces.com/api/v3", "doubao-seed-2-2-turbo-261215"),
                        Triple("腾讯混元 (TokenHub)", "https://tokenhub.tencentmaas.com/v1", "hy4-flash"),
                        Triple("百度千帆", "https://qianfan.baidubce.com/v2", "ernie-5.1"),
                        Triple("讯飞星火", "https://spark-api-open.xf-yun.com/v1", "4.0Ultra"),
                        Triple("零一万物 (Yi)", "https://api.lingyiwanwu.com/v1", "yi-lightning"),
                        Triple("百川智能", "https://api.baichuan-ai.com/v1", "Baichuan4-Turbo"),
                        Triple("商汤日日新 (SenseNova)", "https://token.sensenova.cn/v1", "sensenova-6.7-flash-lite"),
                        Triple("无问芯穹 (GenStudio)", "https://cloud.infini-ai.com/maas/v1", "deepseek-v4.1-flash-1017"),
                        Triple("优云智算 (UModelVerse)", "https://api.modelverse.cn/v1", "deepseek-v4.1-flash"),
                        Triple("PPIO 派欧云", "https://api.ppio.com/openai/v1", "deepseek/deepseek-v4.1-flash"),
                        Triple("模力方舟 (Gitee AI)", "https://ai.gitee.com/v1", "DeepSeek-V4-Flash"),
                        Triple("AiHubMix", "https://aihubmix.com/v1", "auto"),
                        Triple("302.AI", "https://api.302.ai/v1", "deepseek-v4.1-flash-1214"),
                        Triple("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-3.8-flash"),
                        Triple("OpenRouter", "https://openrouter.ai/api/v1", "openrouter/auto"),
                        Triple("Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b"),
                        Triple("xAI (Grok)", "https://api.x.ai/v1", "grok-4.7"),
                        Triple("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
                        Triple("DeepInfra", "https://api.deepinfra.com/v1/openai", "deepseek-ai/DeepSeek-V4.1-Flash"),
                        Triple("Ollama (本地)", "http://localhost:11434/v1", "qwen2.5:7b"),
                        Triple("LM Studio (本地)", "http://localhost:1234/v1", "local-model"),
                        Triple("MobiInfer (手机端 · 本地)", MobiInferClient.DEFAULT_BASE_URL, "")
                    )
                    var presetIndex by remember { mutableIntStateOf(0) }
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "快速填充预设",
                            summary = if (presetIndex == 0) "不覆盖已填写的 API Key" else presets[presetIndex].second,
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Tune, Color(0xFF2F7BFF)) },
                            items = presets.map { it.first },
                            selectedIndex = presetIndex,
                            headerText = "快速填充预设",
                            onSelectedIndexChange = { idx ->
                                presetIndex = idx
                                val (name, url, model) = presets[idx]
                                if (url.isNotEmpty()) {
                                    baseUrl = url
                                    if (name.startsWith("MobiInfer")) {
                                        // 模型名需要向 MobiInfer 的 /v1/models 现拉，不能写死
                                        probeMobiInfer(url)
                                    } else {
                                        textModel = model
                                        MiuixToastHelper.showShort(context, "已填入 $name 预设")
                                    }
                                }
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "本地模型（MobiInfer）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "MobiInfer 的模型下载与加载只能在它自己的 App 内完成：先在 MobiInfer「模型管理」里下载并加载模型，再到「运行与连接 → 本地 API 服务（实验性质）」点「启动」（默认 http://127.0.0.1:8080/v1）。这里可检测并拉取已加载的模型，一键填入文本/视觉模型配置。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "状态：$mobiInferStatus",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = if (mobiInferProbing) "检测中…" else "检测并拉取模型",
                                    onClick = { probeMobiInfer() },
                                    enabled = !mobiInferProbing,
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

                item {
                    SmallTitle(text = "默认连接信息")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextField(
                                    value = baseUrl,
                                    onValueChange = { baseUrl = it },
                                    label = "Base URL",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "例如 https://api.openai.com/v1；本机模型：http://127.0.0.1:8080/v1",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                            TextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = "API Key",
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "模型配置（可单独设置 API 地址与 Key）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MiuixSlidingTabRow(
                                tabs = listOf("文本模型", "视觉模型", "音频模型"),
                                selectedTabIndex = selectedModelTab,
                                onTabSelected = { selectedModelTab = it }
                            )

                            when (selectedModelTab) {
                                0 -> {
                                    TextField(
                                        value = textModel,
                                        onValueChange = { textModel = it },
                                        label = "文本模型名称（必填）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = textBaseUrl,
                                        onValueChange = { textBaseUrl = it },
                                        label = "独立 API 地址（留空使用默认）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = textApiKey,
                                        onValueChange = { textApiKey = it },
                                        label = "独立 API Key（留空使用默认）",
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                1 -> {
                                    TextField(
                                        value = visionModel,
                                        onValueChange = { visionModel = it },
                                        label = "视觉模型名称（可选，用于识图）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = visionBaseUrl,
                                        onValueChange = { visionBaseUrl = it },
                                        label = "独立 API 地址（留空使用默认）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = visionApiKey,
                                        onValueChange = { visionApiKey = it },
                                        label = "独立 API Key（留空使用默认）",
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                else -> {
                                    TextField(
                                        value = audioModel,
                                        onValueChange = { audioModel = it },
                                        label = "音频模型名称（可选，用于语音）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = audioBaseUrl,
                                        onValueChange = { audioBaseUrl = it },
                                        label = "独立 API 地址（留空使用默认）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextField(
                                        value = audioApiKey,
                                        onValueChange = { audioApiKey = it },
                                        label = "独立 API Key（留空使用默认）",
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            TextButton(
                                text = if (fetchingProviderModels) "正在拉取模型列表…" else "拉取服务商模型列表",
                                onClick = { fetchProviderModels() },
                                enabled = !fetchingProviderModels,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (providerModelsStatus.isNotBlank()) {
                                Text(
                                    text = providerModelsStatus,
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextButton(
                                    text = "选择预设",
                                    onClick = { showProfilePicker = true },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "保存 AI 配置",
                                    onClick = {
                                        val cfg = AiConfig.load(context).apply {
                                            this.enabled = enabled
                                            this.baseUrl = baseUrl.trim()
                                            this.apiKey = apiKey.trim()
                                            this.textModel = textModel.trim()
                                            this.textBaseUrl = textBaseUrl.trim()
                                            this.textApiKey = textApiKey.trim()
                                            this.visionModel = visionModel.trim()
                                            this.visionBaseUrl = visionBaseUrl.trim()
                                            this.visionApiKey = visionApiKey.trim()
                                            this.audioModel = audioModel.trim()
                                            this.audioBaseUrl = audioBaseUrl.trim()
                                            this.audioApiKey = audioApiKey.trim()
                                        }
                                        // 先把用户填写的内容全部落盘，避免因为「启用 AI 记账」校验
                                        // 没通过而连刚粘贴的 API Key 都保存不下来。
                                        cfg.save(context)
                                        if (cfg.enabled && !cfg.isTextReady()) {
                                            val missing = buildList {
                                                if (cfg.effectiveTextBaseUrl.isBlank()) add("Base URL")
                                                if (cfg.effectiveTextApiKey.isBlank()) add("API Key")
                                                if (cfg.textModel.isBlank()) add("文本模型名称")
                                            }
                                            MiuixToastHelper.showLong(context, "连接信息已保存，但要启用 AI 记账还缺少：${missing.joinToString("、")}")
                                        } else {
                                            MiuixToastHelper.showShort(context, "AI 配置已保存")
                                            onBack()
                                        }
                                    },
                                    modifier = Modifier.weight(1.4f),
                                    colors = ButtonDefaults.textButtonColorsPrimary()
                                )
                            }
                        }
                    }
                }

                item {
                    SmallTitle(text = "进阶配置")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiModelManager()),
                            title = "模型预设管理",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Layers, Color(0xFF14B8A6)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiModelManager())
                                    ?: context.startActivity(Intent(context, AiModelManagerActivity::class.java))
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiCategoryRule),
                            title = "AI 分类关键字规则",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.AiWriting, Color(0xFF2F7BFF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiCategoryRule)
                                    ?: context.startActivity(Intent(context, AiCategoryRuleActivity::class.java))
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiPromptEditor),
                            title = "AI 识别提示词编辑",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Edit, Color(0xFF7B61FF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiPromptEditor)
                                    ?: context.startActivity(Intent(context, AiPromptEditorActivity::class.java))
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiGuide),
                            title = "AI 记账配置指南",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.UsageHelp, Color(0xFFFF8F1F)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiGuide)
                                    ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                            }
                        )
                    }
                }
            }
        }

    val currentModelType = when (selectedModelTab) {
        1 -> "vision"
        2 -> "audio"
        else -> "text"
    }
    val currentModelTitle = when (selectedModelTab) {
        1 -> "视觉模型预设"
        2 -> "音频模型预设"
        else -> "文本模型预设"
    }
    val applySelectedProfile: (com.example.budgetapp.ai.AiModelProfile) -> Unit = { p ->
        when (selectedModelTab) {
            0 -> {
                textModel = p.modelName.orEmpty()
                textBaseUrl = p.baseUrl.orEmpty()
                textApiKey = p.apiKey.orEmpty()
            }
            1 -> {
                visionModel = p.modelName.orEmpty()
                visionBaseUrl = p.baseUrl.orEmpty()
                visionApiKey = p.apiKey.orEmpty()
            }
            else -> {
                audioModel = p.modelName.orEmpty()
                audioBaseUrl = p.baseUrl.orEmpty()
                audioApiKey = p.apiKey.orEmpty()
            }
        }
        MiuixToastHelper.showShort(context, "已应用配置：${p.name}")
        showProfilePicker = false
    }
    val openModelManager: () -> Unit = {
        showProfilePicker = false
        navigator?.invoke(MiuixSettingsRoute.AiModelManager(currentModelType))
            ?: context.startActivity(
                Intent(context, AiModelManagerActivity::class.java)
                    .putExtra("model_type", currentModelType)
            )
    }
    if (MiuixTheme.isCoui) {
        val profiles = remember(showProfilePicker, currentModelType) {
            com.example.budgetapp.ai.AiModelProfile.loadProfilesByType(context, currentModelType)
        }
        val couiPageColors = CouiPageDefaults.themeColors()
        CouiActionDialogHost(
            visible = showProfilePicker,
            title = currentModelTitle,
            message = if (profiles.isEmpty()) "暂无已保存的$currentModelTitle" else null,
            actionRows = listOf(
                listOf(
                    CouiDialogAction("取消", { showProfilePicker = false }, style = CouiButtonStyle.Secondary),
                    CouiDialogAction("管理预设", openModelManager, style = CouiButtonStyle.Primary)
                )
            ),
            onDismissRequest = { showProfilePicker = false }
        ) {
            if (profiles.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    profiles.forEachIndexed { idx, p ->
                        CouiItem(
                            onClick = { applySelectedProfile(p) },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp),
                            title = {
                                CouiText(
                                    text = p.name.orEmpty(),
                                    kind = CouiTextKind.ItemTitle,
                                    color = couiPageColors.title,
                                    maxLines = 2
                                )
                            },
                            summary = {
                                CouiText(
                                    text = p.modelName.orEmpty(),
                                    kind = CouiTextKind.ItemSummary,
                                    color = couiPageColors.summary,
                                    maxLines = 1
                                )
                            },
                            trailing = {
                                CouiIcon(
                                    imageVector = CouiIcons.Outlined.Next,
                                    contentDescription = null,
                                    tint = couiPageColors.summary
                                )
                            }
                        )
                        if (idx < profiles.lastIndex) {
                            CouiDivider(startIndent = 0.dp)
                        }
                    }
                }
            }
        }
    } else {
        WindowDialog(
            show = showProfilePicker,
            title = currentModelTitle,
            onDismissRequest = { showProfilePicker = false }
        ) {
            val profiles = remember(showProfilePicker, currentModelType) {
                com.example.budgetapp.ai.AiModelProfile.loadProfilesByType(context, currentModelType)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (profiles.isEmpty()) {
                    Text(
                        text = "暂无已保存的$currentModelTitle",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    profiles.forEach { p ->
                        ArrowPreference(
                            title = p.name.orEmpty(),
                            summary = p.modelName.orEmpty(),
                            onClick = { applySelectedProfile(p) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showProfilePicker = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "管理预设",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = openModelManager,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        val couiPageColors = CouiPageDefaults.themeColors()
        CouiActionDialogHost(
            visible = showMobiInferPicker,
            title = "选择 MobiInfer 模型",
            actionRows = listOf(
                listOf(CouiDialogAction("取消", { showMobiInferPicker = false }, style = CouiButtonStyle.Secondary))
            ),
            onDismissRequest = { showMobiInferPicker = false }
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                mobiInferModels.forEachIndexed { idx, m ->
                    val summary = buildList {
                        if (m.multimodal) add("多模态 · 同步填入视觉模型")
                        if (m.contextSize > 0) add("上下文 ${m.contextSize}")
                    }.joinToString(" · ").ifEmpty { "纯文本模型" }
                    CouiItem(
                        onClick = {
                            applyMobiInferModel(m, mobiInferProbeUrl)
                            showMobiInferPicker = false
                            MiuixToastHelper.showShort(context, "已填入 MobiInfer 模型：${m.id}")
                        },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp),
                        title = {
                            CouiText(
                                text = m.id,
                                kind = CouiTextKind.ItemTitle,
                                color = couiPageColors.title,
                                maxLines = 2
                            )
                        },
                        summary = {
                            CouiText(
                                text = summary,
                                kind = CouiTextKind.ItemSummary,
                                color = couiPageColors.summary,
                                maxLines = 1
                            )
                        },
                        trailing = {
                            CouiIcon(
                                imageVector = CouiIcons.Outlined.Next,
                                contentDescription = null,
                                tint = couiPageColors.summary
                            )
                        }
                    )
                    if (idx < mobiInferModels.lastIndex) {
                        CouiDivider(startIndent = 0.dp)
                    }
                }
            }
        }
    } else {
        WindowDialog(
            show = showMobiInferPicker,
            title = "选择 MobiInfer 模型",
            onDismissRequest = { showMobiInferPicker = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                mobiInferModels.forEach { m ->
                    val summary = buildList {
                        if (m.multimodal) add("多模态 · 同步填入视觉模型")
                        if (m.contextSize > 0) add("上下文 ${m.contextSize}")
                    }.joinToString(" · ").ifEmpty { "纯文本模型" }
                    ArrowPreference(
                        title = m.id,
                        summary = summary,
                        onClick = {
                            applyMobiInferModel(m, mobiInferProbeUrl)
                            showMobiInferPicker = false
                            MiuixToastHelper.showShort(context, "已填入 MobiInfer 模型：${m.id}")
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showMobiInferPicker = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
    val providerPickerCurrentModel = when (providerModelTab) {
        0 -> textModel
        1 -> visionModel
        else -> audioModel
    }
    val providerPickerTitle = when (providerModelTab) {
        1 -> "选择视觉模型"
        2 -> "选择音频模型"
        else -> "选择文本模型"
    }
    val filteredProviderModels = remember(providerModels, providerModelSearch) {
        val query = providerModelSearch.trim()
        if (query.isEmpty()) {
            providerModels
        } else {
            providerModels.filter { it.contains(query, ignoreCase = true) }
        }
    }
    if (MiuixTheme.isCoui) {
        val couiPageColors = CouiPageDefaults.themeColors()
        CouiActionDialogHost(
            visible = showProviderModelPicker,
            title = providerPickerTitle,
            message = "共 ${providerModels.size} 个模型，点击即可填入",
            actionRows = listOf(
                listOf(CouiDialogAction("取消", { showProviderModelPicker = false }, style = CouiButtonStyle.Secondary))
            ),
            onDismissRequest = { showProviderModelPicker = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (providerModels.size > 8) {
                    TextField(
                        value = providerModelSearch,
                        onValueChange = { providerModelSearch = it },
                        label = "搜索模型（共 ${providerModels.size} 个）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (filteredProviderModels.isEmpty()) {
                    CouiText(
                        text = "没有匹配的模型",
                        kind = CouiTextKind.ItemSummary,
                        color = couiPageColors.summary
                    )
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        filteredProviderModels.forEachIndexed { idx, model ->
                            val isCurrent = model == providerPickerCurrentModel
                            CouiItem(
                                onClick = {
                                    applyProviderModel(providerModelTab, model)
                                    showProviderModelPicker = false
                                    MiuixToastHelper.showShort(context, "已填入模型：$model")
                                },
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 12.dp),
                                title = {
                                    CouiText(
                                        text = model,
                                        kind = CouiTextKind.ItemTitle,
                                        color = if (isCurrent) MiuixTheme.colorScheme.primary else couiPageColors.title,
                                        maxLines = 2
                                    )
                                },
                                summary = if (isCurrent) {
                                    {
                                        CouiText(
                                            text = "当前模型",
                                            kind = CouiTextKind.ItemSummary,
                                            color = couiPageColors.summary
                                        )
                                    }
                                } else null,
                                trailing = {
                                    CouiIcon(
                                        imageVector = CouiIcons.Outlined.Next,
                                        contentDescription = null,
                                        tint = couiPageColors.summary
                                    )
                                }
                            )
                            if (idx < filteredProviderModels.lastIndex) {
                                CouiDivider(startIndent = 0.dp)
                            }
                        }
                    }
                }
            }
        }
    } else {
        WindowDialog(
            show = showProviderModelPicker,
            title = providerPickerTitle,
            summary = "共 ${providerModels.size} 个模型，点击即可填入",
            onDismissRequest = { showProviderModelPicker = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (providerModels.size > 8) {
                    TextField(
                        value = providerModelSearch,
                        onValueChange = { providerModelSearch = it },
                        label = "搜索模型（共 ${providerModels.size} 个）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (filteredProviderModels.isEmpty()) {
                    Text(
                        text = "没有匹配的模型",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    LazyColumn(
                        overscrollEffect = rememberBookaOverscrollEffect(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredProviderModels) { model ->
                            ArrowPreference(
                                title = model,
                                summary = if (model == providerPickerCurrentModel) "当前模型" else "",
                                onClick = {
                                    applyProviderModel(providerModelTab, model)
                                    showProviderModelPicker = false
                                    MiuixToastHelper.showShort(context, "已填入模型：$model")
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showProviderModelPicker = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// =====================================================================
// 2. AssistantManagerActivity (记账助手设置)
// =====================================================================
object MiuixAssistantManagerEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        onToggleShizuku: java.util.function.Consumer<Boolean>
    ) {
        activity.setContent {
            MiuixSeamlessPage(activity = activity) { controller ->
                MiuixAssistantManagerScreen(
                    onToggleShizuku = { checked -> onToggleShizuku.accept(checked) },
                    onBack = { controller.dismiss() }
                )
            }
        }
    }
}

internal enum class AutoTrackPrimaryMode {
    OFF,
    ACCESSIBILITY,
    HYPEROS_XIAOAI,
    COLOROS_GLEANER
}

internal fun currentAutoTrackPrimaryMode(context: Context): AutoTrackPrimaryMode = when {
    XiaoAiHookConfig.isColorOsGleanerEnabled(context) -> AutoTrackPrimaryMode.COLOROS_GLEANER
    XiaoAiHookConfig.isEnabled(context) && XiaoAiHookConfig.isAutoBookkeepingEnabled(context) ->
        AutoTrackPrimaryMode.HYPEROS_XIAOAI
    AssistantConfig(context).isEnabled -> AutoTrackPrimaryMode.ACCESSIBILITY
    else -> AutoTrackPrimaryMode.OFF
}

internal fun applyAutoTrackPrimaryMode(context: Context, mode: AutoTrackPrimaryMode) {
    val config = AssistantConfig(context)
    when (mode) {
        AutoTrackPrimaryMode.OFF -> {
            config.isEnabled = false
            XiaoAiHookConfig.setAutoBookkeepingEnabled(context, false)
            XiaoAiHookConfig.setColorOsGleanerEnabled(context, false)
        }
        AutoTrackPrimaryMode.ACCESSIBILITY -> {
            config.isEnabled = true
            XiaoAiHookConfig.setAutoBookkeepingEnabled(context, false)
            XiaoAiHookConfig.setColorOsGleanerEnabled(context, false)
        }
        AutoTrackPrimaryMode.HYPEROS_XIAOAI -> {
            config.isEnabled = false
            XiaoAiHookConfig.setEnabled(context, true)
            XiaoAiHookConfig.setAutoBookkeepingEnabled(context, true)
            XiaoAiHookConfig.setColorOsGleanerEnabled(context, false)
        }
        AutoTrackPrimaryMode.COLOROS_GLEANER -> {
            config.isEnabled = false
            XiaoAiHookConfig.setAutoBookkeepingEnabled(context, false)
            XiaoAiHookConfig.setColorOsGleanerEnabled(context, true)
        }
    }
}

internal fun autoTrackPrimaryModeLabel(mode: AutoTrackPrimaryMode): String = when (mode) {
    AutoTrackPrimaryMode.OFF -> "已关闭"
    AutoTrackPrimaryMode.ACCESSIBILITY -> "通用无障碍"
    AutoTrackPrimaryMode.HYPEROS_XIAOAI -> "HyperOS 小爱接管"
    AutoTrackPrimaryMode.COLOROS_GLEANER -> "ColorOS 智慧数据感知"
}

internal fun isPaymentNotificationListenerGranted(context: Context): Boolean = try {
    androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context)
        .contains(context.packageName)
} catch (_: Throwable) {
    false
}

internal fun autoTrackSupplementLabels(context: Context): List<String> = buildList {
    if (SmsBillParser.isEnabled(context)) add("银行短信")
    if (SmsBillParser.isClipboardIntakeEnabled(context)) add("复制短信")
    if (currentAutoTrackPrimaryMode(context) != AutoTrackPrimaryMode.OFF &&
        isPaymentNotificationListenerGranted(context)
    ) {
        add("支付通知")
    }
}

internal fun autoTrackEntrySummary(context: Context): String {
    val modeLabel = autoTrackPrimaryModeLabel(currentAutoTrackPrimaryMode(context))
    val extras = autoTrackSupplementLabels(context)
    return if (extras.isEmpty()) modeLabel else "$modeLabel · ${extras.joinToString("、")}"
}

@Composable
internal fun SettingsGroupHeader(title: String, @Suppress("UNUSED_PARAMETER") subtitle: String? = null) {
    SmallTitle(text = title)
}

internal fun readSystemProp(key: String): String = runCatching {
    val cls = Class.forName("android.os.SystemProperties")
    val get = cls.getMethod("get", String::class.java)
    (get.invoke(null, key) as? String).orEmpty().trim()
}.getOrDefault("")

internal fun detectCurrentRomPlatform(): String {
    val oplusRom = readSystemProp("ro.build.version.oplusrom")
    val hyperOs = readSystemProp("ro.mi.os.version.name")
    val manufacturer = android.os.Build.MANUFACTURER.lowercase(Locale.ROOT)
    return when {
        oplusRom.isNotEmpty() || manufacturer.contains("oppo") || manufacturer.contains("oneplus") || manufacturer.contains("realme") -> "ColorOS"
        hyperOs.isNotEmpty() -> "HyperOS"
        else -> "其他 Android"
    }
}

internal fun installedPackageVersion(context: Context, packageName: String): String? = runCatching {
    @Suppress("DEPRECATION")
    context.packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull()

internal fun isVersionAtLeast(version: String?, minVersion: String): Boolean {
    if (version.isNullOrBlank()) return false
    val curParts = version.split('.').map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
    val minParts = minVersion.split('.').map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
    val len = maxOf(curParts.size, minParts.size)
    for (i in 0 until len) {
        val c = curParts.getOrElse(i) { 0 }
        val m = minParts.getOrElse(i) { 0 }
        if (c != m) return c > m
    }
    return true
}

internal fun handleShizukuKeepAliveToggle(
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    checked: Boolean
) {
    if (!checked) return
    if (ShizukuManager.hasShizukuPermission()) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                com.example.budgetapp.keepalive.PrivilegedKeepAliveHelper.grantViaShizuku(
                    context.applicationContext
                )
            }
            if (result.ok) {
                context.getSharedPreferences("assistant_settings", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("shizuku_keep_alive_enabled", true)
                    .apply()
                if (!XiaoAiHookConfig.isColorOsGleanerEnabled(context) &&
                    !(XiaoAiHookConfig.isEnabled(context) && XiaoAiHookConfig.isAutoBookkeepingEnabled(context))
                ) {
                    AssistantConfig(context).isEnabled = true
                }
                MiuixToastHelper.showShort(context.applicationContext, "后台保护与无障碍权限已静默激活！")
            } else {
                MiuixToastHelper.showShort(
                    context.applicationContext,
                    result.message.ifBlank { "激活失败，请检查 Shizuku 权限及 ADB 权限" }
                )
            }
        }
    } else if (ShizukuManager.isShizukuAvailable()) {
        ShizukuManager.requestPermission(1001)
        MiuixToastHelper.showShort(context, "请在 Shizuku 弹窗中允许授权")
    } else {
        MiuixToastHelper.showShort(context, "请先启动 Shizuku 服务")
    }
}

@Composable
internal fun MiuixAssistantManagerScreen(
    onToggleShizuku: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    // 兼容保留原有入口与路由，统一委托到合并后的「自动记账」单页
    MiuixAutoTrackScreen(onBack = onBack, onToggleShizuku = onToggleShizuku)
}

// =====================================================================
// 3. AutoRenewalScreen (自动续费设置)
// =====================================================================

@Composable
internal fun MiuixAutoRenewalScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val config = remember { AssistantConfig(context) }
    var itemsList by remember { mutableStateOf(config.renewalList) }
    var showDialog by remember { mutableStateOf(false) }
    var editIndex by remember { mutableIntStateOf(-1) }

    MiuixAdaptiveScaffold(
        title = "自动续费设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = "添加续费提醒",
                onClick = {
                    editIndex = -1
                    showDialog = true
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "订阅与续费项目 (${itemsList.size})")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (itemsList.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无续费提醒，点 + 添加",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                itemsList.forEachIndexed { idx, item ->
                                    val periodDesc = when (item.period) {
                                        "Year" -> "每年 ${item.month}月${item.day}日"
                                        "Custom" -> "每 ${item.durationValue} ${item.durationUnit}（起算 ${item.year}-${item.month}-${item.day}）"
                                        else -> "每月 ${item.day} 日"
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                editIndex = idx
                                                showDialog = true
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.`object` ?: "未命名订阅",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = periodDesc,
                                                fontSize = 13.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        Text(
                                            text = "¥${String.format(Locale.US, "%.2f", item.amount)}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.error
                                        )
                                        IconButton(onClick = {
                                            val next = itemsList.toMutableList().apply { removeAt(idx) }
                                            config.saveRenewalList(next)
                                            itemsList = next
                                        }) {
                                            Icon(
                                                MiuixIcons.Symbol.Delete.toImageVector(),
                                                contentDescription = "删除",
                                                tint = MiuixTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (idx < itemsList.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val editing = itemsList.getOrNull(editIndex)
            val cal = Calendar.getInstance()
            var name by remember { mutableStateOf("") }
            var amount by remember { mutableStateOf("") }
            var periodIdx by remember { mutableIntStateOf(0) }
            var monthStr by remember { mutableStateOf((cal.get(Calendar.MONTH) + 1).toString()) }
            var dayStr by remember { mutableStateOf(cal.get(Calendar.DAY_OF_MONTH).toString()) }
            LaunchedEffect(showDialog, editIndex) {
                if (showDialog) {
                    val item = itemsList.getOrNull(editIndex)
                    val c = Calendar.getInstance()
                    name = item?.`object` ?: ""
                    amount = item?.let { String.format(Locale.US, "%.2f", it.amount) } ?: ""
                    periodIdx = when (item?.period) {
                        "Year" -> 1
                        "Custom" -> 2
                        else -> 0
                    }
                    monthStr = (item?.month ?: (c.get(Calendar.MONTH) + 1)).toString()
                    dayStr = (item?.day ?: c.get(Calendar.DAY_OF_MONTH)).toString()
                }
            }

            val renewalBody: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TabRow(
                        tabs = listOf("每月", "每年", "自定义"),
                        selectedTabIndex = periodIdx,
                        onTabSelected = { periodIdx = it }
                    )
                    TextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "项目名称（如：Apple Music、视频会员）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = amount,
                        onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) amount = it },
                        label = "续费金额 (¥)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (periodIdx != 0) {
                            TextField(
                                value = monthStr,
                                onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) monthStr = it },
                                label = "月份 (1-12)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        TextField(
                            value = dayStr,
                            onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) dayStr = it },
                            label = "日期 (1-31)",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            val onSaveRenewal: () -> Unit = {
                val amt = amount.toFloatOrNull()
                if (name.isBlank() || amt == null || amt <= 0f) {
                    MiuixToastHelper.showShort(context, "请填写有效名称和金额")
                } else {
                    val saveItem = editing ?: RenewalItem()
                    saveItem.`object` = name.trim()
                    saveItem.amount = amt
                    saveItem.period = when (periodIdx) {
                        1 -> "Year"
                        2 -> "Custom"
                        else -> "Month"
                    }
                    saveItem.year = cal.get(Calendar.YEAR)
                    saveItem.month = (monthStr.toIntOrNull() ?: 1).coerceIn(1, 12)
                    saveItem.day = (dayStr.toIntOrNull() ?: 1).coerceIn(1, 31)
                    if (periodIdx == 2) {
                        saveItem.durationValue = saveItem.durationValue.coerceAtLeast(1)
                        if (saveItem.durationUnit.isNullOrEmpty()) saveItem.durationUnit = "Month"
                    }
                    val next = itemsList.toMutableList()
                    if (editIndex < 0) next.add(saveItem) else next[editIndex] = saveItem
                    config.saveRenewalList(next)
                    itemsList = next
                    showDialog = false
                }
            }
            val renewalTitle = if (editing == null) "新增续费提醒" else "修改续费提醒"
            if (MiuixTheme.isCoui) {
                CouiActionDialogHost(
                    visible = showDialog,
                    title = renewalTitle,
                    actionRows = listOf(
                        listOf(
                            CouiDialogAction(text = "取消", onClick = { showDialog = false }, style = CouiButtonStyle.Secondary),
                            CouiDialogAction(text = "保存", onClick = onSaveRenewal, style = CouiButtonStyle.Primary)
                        )
                    ),
                    onDismissRequest = { showDialog = false },
                    content = { renewalBody() }
                )
            } else {
                WindowDialog(
                    show = showDialog,
                    title = renewalTitle,
                    onDismissRequest = { showDialog = false }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        renewalBody()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(text = "取消", onClick = { showDialog = false }, modifier = Modifier.weight(1f))
                            TextButton(text = "保存", onClick = onSaveRenewal, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                        }
                    }
                }
            }
        }
}

// =====================================================================
// 4. RecurringTransactionScreen (周期记账设置)
// =====================================================================

@Composable
internal fun MiuixRecurringTransactionScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val rulesLiveData = remember(db) { db.recurringRuleDao().allRules }
    val rules by rulesLiveData.observeAsState(emptyList())
    val assets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(assets) { assets.associateBy { it.id } }

    var showDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRule?>(null) }

    MiuixAdaptiveScaffold(
        title = "周期记账设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = "新增周期规则",
                onClick = {
                    editingRule = null
                    showDialog = true
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "周期记账规则 (${rules.size})")
                }
                if (rules.isEmpty()) {
                    item {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无周期记账规则，点 + 添加",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                } else {
                    items(rules, key = { it.id }) { rule ->
                        val unitLabel = when (rule.periodUnit) {
                            "DAY" -> "天"
                            "WEEK" -> "周"
                            "YEAR" -> "年"
                            else -> "月"
                        }
                        val sym = rule.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                        val sign = if (rule.type == 1) "+" else "-"
                        val accName = assetMap[rule.assetId]?.name
                        val summary = buildString {
                            append("每 ${rule.periodInterval} $unitLabel · ${rule.triggerTime ?: "00:00"}")
                            if (!accName.isNullOrBlank()) append(" · $accName")
                            if (!rule.location.isNullOrBlank()) append(" · 位置 ${rule.location}")
                            if (!rule.payerLabel.isNullOrBlank()) append(" · 付款人 ${rule.payerLabel}")
                            if (!rule.note.isNullOrBlank()) append(" · ${rule.note}")
                        }
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SwitchPreference(
                                    title = "${rule.category ?: "未分类"}  $sign$sym${String.format(Locale.US, "%.2f", rule.amount)}",
                                    summary = summary,
                                    startAction = { SettingsIconBadge(MiuixIcons.Symbol.Timer, Color(0xFF14B8A6)) },
                                    checked = rule.isEnabled,
                                    onCheckedChange = { checked ->
                                        AppDatabase.databaseWriteExecutor.execute {
                                            rule.isEnabled = checked
                                            db.recurringRuleDao().update(rule)
                                            if (checked) {
                                                val cal = Calendar.getInstance()
                                                RecurringTransactionManager.generateMonthlyRecurringTransactions(
                                                    context, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH)
                                                )
                                            } else {
                                                db.transactionDao().deleteUnsettledTransactionsByRule(rule.id)
                                            }
                                            com.example.budgetapp.MyApplication.refreshRecurringTransactionWorker(context)
                                        }
                                    }
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        text = "编辑",
                                        onClick = {
                                            editingRule = rule
                                            showDialog = true
                                        }
                                    )
                                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                                    TextButton(
                                        text = "删除",
                                        onClick = {
                                            AppDatabase.databaseWriteExecutor.execute {
                                                db.runInTransaction {
                                                    db.transactionDao().deleteUnsettledTransactionsByRule(rule.id)
                                                    db.recurringRuleDao().delete(rule)
                                                }
                                                com.example.budgetapp.MyApplication.refreshRecurringTransactionWorker(context)
                                            }
                                            MiuixToastHelper.showShort(context, "已删除规则")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val editing = editingRule
            val selectableAssets = remember(assets) {
                assets.filter { it.type == 0 || it.type == 1 }
            }
            val assetLabels = remember(selectableAssets) {
                listOf("不关联资产") + selectableAssets.map { acc ->
                    if (acc.type == 1) "${acc.name}（负债）" else acc.name
                }
            }
            var typeIdx by remember { mutableIntStateOf(0) }
            val cats = remember(typeIdx) {
                if (typeIdx == 0) CategoryManager.getExpenseCategories(context)
                else CategoryManager.getIncomeCategories(context)
            }
            var catIdx by remember(typeIdx) {
                mutableIntStateOf(cats.indexOf(editingRule?.category).coerceAtLeast(0))
            }
            var assetIdx by remember { mutableIntStateOf(0) }
            var amountStr by remember { mutableStateOf("") }
            val unitKeys = listOf("DAY", "WEEK", "MONTH", "YEAR")
            val unitLabels = listOf("天", "周", "月", "年")
            var unitIdx by remember { mutableIntStateOf(2) }
            var intervalStr by remember { mutableStateOf("1") }
            var noteStr by remember { mutableStateOf("") }
            var locationStr by remember { mutableStateOf("") }
            var payerStr by remember { mutableStateOf("") }
            LaunchedEffect(showDialog, editingRule, selectableAssets) {
                if (showDialog) {
                    val r = editingRule
                    val nextType = if (r?.type == 1) 1 else 0
                    typeIdx = nextType
                    val nextCats = if (nextType == 0) CategoryManager.getExpenseCategories(context)
                    else CategoryManager.getIncomeCategories(context)
                    catIdx = nextCats.indexOf(r?.category).coerceAtLeast(0)
                    val targetAssetId = if (r != null) r.assetId else AssistantConfig(context).defaultAssetId
                    val foundAssetIdx = selectableAssets.indexOfFirst { it.id == targetAssetId }
                    assetIdx = if (foundAssetIdx >= 0) foundAssetIdx + 1 else 0
                    amountStr = r?.let { String.format(Locale.US, "%.2f", it.amount) } ?: ""
                    unitIdx = unitKeys.indexOf(r?.periodUnit).let { if (it >= 0) it else 2 }
                    intervalStr = (r?.periodInterval ?: 1).toString()
                    noteStr = r?.note ?: ""
                    locationStr = r?.location ?: ""
                    payerStr = r?.payerLabel ?: ""
                }
            }

            val recurringBody: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (MiuixTheme.isCoui) Modifier else Modifier.bookaVerticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TabRow(tabs = listOf("支出", "收入"), selectedTabIndex = typeIdx, onTabSelected = { typeIdx = it })
                    TextField(
                        value = amountStr,
                        onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) amountStr = it },
                        label = "金额 (¥)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (cats.isNotEmpty()) {
                            GlassDropdownPreference(
                                backdrop = LocalMiuixBackdrop.current,
                                title = "分类",
                                startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFFFF8F1F)) },
                                items = cats,
                                selectedIndex = catIdx.coerceIn(0, cats.lastIndex),
                                onSelectedIndexChange = { catIdx = it }
                            )
                        }
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "关联资产",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFF24B54B)) },
                            items = assetLabels,
                            selectedIndex = assetIdx.coerceIn(0, assetLabels.lastIndex),
                            onSelectedIndexChange = { assetIdx = it }
                        )
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "周期单位",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Cycle, Color(0xFF2F7BFF)) },
                            items = unitLabels,
                            selectedIndex = unitIdx,
                            onSelectedIndexChange = { unitIdx = it }
                        )
                    }
                    TextField(
                        value = intervalStr,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) intervalStr = it },
                        label = "间隔步长（如：1 表示每1${unitLabels[unitIdx]}）",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(value = noteStr, onValueChange = { noteStr = it }, label = "备注（选填）", singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextField(value = locationStr, onValueChange = { locationStr = it }, label = "位置 / 门店（选填）", singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextField(value = payerStr, onValueChange = { payerStr = it }, label = "付款人 / 角色（选填）", singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
            val onSaveRecurring: () -> Unit = {
                val amt = amountStr.toDoubleOrNull()
                if (amt == null || amt <= 0.0) {
                    MiuixToastHelper.showShort(context, "请输入有效金额")
                } else {
                    val rule = editing ?: RecurringRule().apply {
                        startDate = System.currentTimeMillis()
                        currencySymbol = "¥"
                    }
                    rule.type = typeIdx
                    rule.amount = amt
                    rule.category = cats.getOrElse(catIdx) { "其他" }
                    rule.assetId = if (assetIdx <= 0) 0 else selectableAssets.getOrNull(assetIdx - 1)?.id ?: 0
                    rule.periodUnit = unitKeys[unitIdx]
                    rule.periodInterval = (intervalStr.toIntOrNull() ?: 1).coerceAtLeast(1)
                    rule.note = noteStr.trim()
                    rule.location = locationStr.trim()
                    rule.payerLabel = payerStr.trim()
                    AppDatabase.databaseWriteExecutor.execute {
                        if (editing == null) {
                            val newId = db.recurringRuleDao().insert(rule)
                            rule.id = newId.toInt()
                        } else {
                            db.recurringRuleDao().update(rule)
                            val unsettled = db.transactionDao().getUnsettledTransactionsByRuleSync(rule.id)
                            unsettled?.forEach { tx ->
                                tx.assetId = rule.assetId
                                tx.amount = rule.amount
                                tx.category = rule.category
                                tx.type = rule.type
                                tx.location = rule.location
                                tx.payerLabel = rule.payerLabel
                                db.transactionDao().update(tx)
                            }
                        }
                        if (rule.isEnabled) {
                            val cal = Calendar.getInstance()
                            RecurringTransactionManager.generateMonthlyRecurringTransactions(
                                context, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH)
                            )
                        }
                        com.example.budgetapp.MyApplication.refreshRecurringTransactionWorker(context)
                    }
                    showDialog = false
                    MiuixToastHelper.showShort(context, "周期规则已保存")
                }
            }
            val recurringTitle = if (editing == null) "新增周期记账" else "编辑周期记账"
            if (MiuixTheme.isCoui) {
                CouiActionDialogHost(
                    visible = showDialog,
                    title = recurringTitle,
                    actionRows = listOf(
                        listOf(
                            CouiDialogAction(text = "取消", onClick = { showDialog = false }, style = CouiButtonStyle.Secondary),
                            CouiDialogAction(text = "保存", onClick = onSaveRecurring, style = CouiButtonStyle.Primary)
                        )
                    ),
                    onDismissRequest = { showDialog = false },
                    content = { recurringBody() }
                )
            } else {
                WindowDialog(
                    show = showDialog,
                    title = recurringTitle,
                    onDismissRequest = { showDialog = false }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        recurringBody()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(text = "取消", onClick = { showDialog = false }, modifier = Modifier.weight(1f))
                            TextButton(text = "保存", onClick = onSaveRecurring, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                        }
                    }
                }
            }
        }
}
