package com.example.budgetapp.miuix

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.ai.AiAccountingClient
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ai.LocalReceiptParser
import com.example.budgetapp.ai.TransactionDraft
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.ui.AiSettingActivity
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import java.util.Locale

/**
 * 独立的「AI 语音记账」MIUIX 弹窗。
 *
 * 设计要点：
 * 1. 语音转写只调用 Android 系统自带的语音识别（{@link SpeechRecognizer}），不再录制音频上传给音频大模型；
 * 2. 整个界面为 MIUIX / HyperOS 风格的底部弹窗，由 Compose 自绘遮罩、圆角卡片与拖拽关闭；
 * 3. 与「AI 记账助手」（{@link com.example.budgetapp.ui.AiChatDialogActivity}）完全解耦，
 *    触发语音记账时只弹出本弹窗，不再连带打开聊天界面。
 */
class MiuixVoiceBookkeepingActivity : AppCompatActivity() {

    private lateinit var viewModel: FinanceViewModel
    private val state = MiuixVoiceBookkeepingState()
    private val aiClient = AiAccountingClient()

    private var recognizer: SpeechRecognizer? = null
    private var parseGeneration = 0

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            showError(
                title = "需要麦克风权限",
                message = "语音记账需要使用麦克风进行系统语音识别，请在系统设置中允许布卡记账使用麦克风。",
                action = VoiceErrorAction.OPEN_APP_SETTINGS
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]

        setContent {
            BudgetMiuixTheme {
                MiuixVoiceBookkeepingScreen(
                    state = state,
                    viewModel = viewModel,
                    onStopListening = { finishListeningByUser() },
                    onRetryListen = { restartListeningFlow() },
                    onErrorPrimaryAction = { handleErrorPrimaryAction() },
                    onOpenAiSettings = { openAiSettings() },
                    onDraftSaved = { draft -> handleDraftSaved(draft) },
                    onDismiss = { dismissDialog() }
                )
            }
        }

        if (!AiConfig.load(this).isEnabledAndReady) {
            state.phase = VoiceBookkeepingPhase.NOT_READY
        } else {
            ensurePermissionAndListen()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseGeneration++
        if (!AiConfig.load(this).isEnabledAndReady) {
            state.phase = VoiceBookkeepingPhase.NOT_READY
            return
        }
        state.errorTitle = ""
        state.errorMessage = ""
        ensurePermissionAndListen()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        parseGeneration++
        destroyRecognizer()
        if (!isFinishing) {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        parseGeneration++
        destroyRecognizer()
        super.onDestroy()
    }

    // ---------------- 系统语音识别 ----------------

    private fun ensurePermissionAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun restartListeningFlow() {
        if (!AiConfig.load(this).isEnabledAndReady) {
            state.phase = VoiceBookkeepingPhase.NOT_READY
            return
        }
        ensurePermissionAndListen()
    }

    private fun startListening() {
        destroyRecognizer()
        val component = resolveRecognitionComponent()
        if (component == null) {
            showError(
                title = "系统语音识别不可用",
                message = "当前设备没有可用的系统语音识别服务，请在系统设置中启用语音输入或安装系统语音识别服务。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            return
        }
        state.beginListening()
        val r = try {
            // 显式传入组件：HyperOS 等 ROM 上 Settings.Secure.VOICE_RECOGNITION_SERVICE 可能为空，
            // 直接 createSpeechRecognizer(context) 会报 “no selected voice recognition service” 并回调 ERROR_CLIENT。
            SpeechRecognizer.createSpeechRecognizer(this, component)
        } catch (_: Throwable) {
            null
        }
        if (r == null) {
            showError(
                title = "语音识别不可用",
                message = "系统语音识别服务启动失败，请稍后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            return
        }
        recognizer = r
        r.setRecognitionListener(createRecognitionListener(r))
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try {
            r.startListening(intent)
        } catch (t: Throwable) {
            showError(
                title = "语音识别启动失败",
                message = t.message?.takeIf { it.isNotBlank() } ?: "请稍后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
        }
    }

    /**
     * 解析可用的系统语音识别服务组件。
     *
     * `SpeechRecognizer.isRecognitionAvailable()` 只检查系统里是否存在 RecognitionService，
     * 不会检查系统是否选中了默认服务。HyperOS / 部分国产 ROM 上默认服务未配置
     * （Settings.Secure.VOICE_RECOGNITION_SERVICE 为空），此时直接用系统默认创建识别器
     * 会在 startListening 时打印 “no selected voice recognition service” 并回调 ERROR_CLIENT。
     * 因此优先使用系统默认服务；默认服务缺失或不在可查询列表里时，从 PackageManager
     * 查询到的服务中挑选系统预装 / 常见语音服务显式传入。
     */
    private fun resolveRecognitionComponent(): ComponentName? {
        val resolved = try {
            packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        } catch (_: Throwable) {
            null
        } ?: return null
        val candidates = ArrayList<ComponentName>()
        for (info in resolved) {
            val si = info?.serviceInfo ?: continue
            if (si.packageName == packageName) continue
            if (!si.exported) continue
            candidates.add(ComponentName(si.packageName, si.name))
        }
        if (candidates.isEmpty()) return null

        val selected = try {
            Settings.Secure.getString(contentResolver, "voice_recognition_service")
        } catch (_: Throwable) {
            null
        }
        val selectedComponent = selected
            ?.takeIf { it.isNotBlank() }
            ?.let { ComponentName.unflattenFromString(it) }
        if (selectedComponent != null && candidates.contains(selectedComponent)) {
            return selectedComponent
        }
        return pickBestRecognitionComponent(candidates)
    }

    private fun pickBestRecognitionComponent(candidates: List<ComponentName>): ComponentName {
        var best = candidates[0]
        var bestScore = scoreRecognitionComponent(best)
        for (i in 1 until candidates.size) {
            val candidate = candidates[i]
            val score = scoreRecognitionComponent(candidate)
            if (score > bestScore) {
                best = candidate
                bestScore = score
            }
        }
        return best
    }

    private fun scoreRecognitionComponent(component: ComponentName): Int {
        var score = 0
        try {
            val si = packageManager.getServiceInfo(component, 0)
            if (si.enabled) score += 5
            val appInfo = si.applicationInfo
            if (appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) {
                score += 10
            }
        } catch (_: Throwable) {
        }
        val pkg = component.packageName.lowercase(Locale.ROOT)
        when {
            pkg == "com.miui.voiceassist" || pkg.startsWith("com.xiaomi.") -> score += 20
            pkg == "com.google.android.googlequicksearchbox" || pkg == "com.google.android.tts" -> score += 15
            pkg.startsWith("com.huawei.vassistant") || pkg.startsWith("com.hihonor.") -> score += 15
            pkg.contains("iflytek") || pkg.contains("speech") || pkg.contains("voice") -> score += 3
        }
        if (component.className.contains("RecognitionService")) score += 2
        return score
    }

    private fun createRecognitionListener(r: SpeechRecognizer): RecognitionListener {
        return object : RecognitionListener {
            private fun isActive(): Boolean =
                recognizer === r && state.phase == VoiceBookkeepingPhase.LISTENING

            override fun onReadyForSpeech(params: Bundle?) {
                if (isActive()) state.listeningHint = "请说出记账内容"
            }

            override fun onBeginningOfSpeech() {
                if (isActive()) state.isSpeechEnded = false
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (isActive()) state.speechLevel = rmsdB
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                if (isActive()) state.isSpeechEnded = true
            }

            override fun onError(error: Int) {
                if (isActive()) handleSpeechError(error)
            }

            override fun onResults(results: Bundle?) {
                if (!isActive()) return
                val text = bestResult(results)
                if (text.isNotEmpty()) {
                    submitTranscript(text)
                } else {
                    handleSpeechError(SpeechRecognizer.ERROR_NO_MATCH)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isActive()) return
                val text = bestResult(partialResults)
                if (text.isNotEmpty()) state.partialText = text
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    private fun bestResult(bundle: Bundle?): String {
        val list = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return ""
        return list.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
    }

    private fun finishListeningByUser() {
        if (state.phase != VoiceBookkeepingPhase.LISTENING) return
        val partial = state.partialText.trim()
        if (partial.isNotEmpty()) {
            submitTranscript(partial)
        } else {
            try {
                recognizer?.stopListening()
            } catch (_: Throwable) {
            }
        }
    }

    private fun handleSpeechError(error: Int) {
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                val partial = state.partialText.trim()
                if (partial.isNotEmpty()) {
                    submitTranscript(partial)
                } else {
                    showError(
                        title = "没听清",
                        message = "没听清你说的内容，请再试一次。",
                        action = VoiceErrorAction.RETRY_LISTEN
                    )
                }
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> showError(
                title = "需要麦克风权限",
                message = "语音记账需要使用麦克风进行系统语音识别，请在系统设置中允许布卡记账使用麦克风。",
                action = VoiceErrorAction.OPEN_APP_SETTINGS
            )
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> showError(
                title = "网络异常",
                message = "系统语音识别网络异常，请检查网络后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> showError(
                title = "语音识别正忙",
                message = "系统语音识别正忙，请稍后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            SpeechRecognizer.ERROR_AUDIO -> showError(
                title = "录音失败",
                message = "麦克风可能被占用，请检查后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            SpeechRecognizer.ERROR_SERVER -> showError(
                title = "识别服务异常",
                message = "系统语音识别服务异常，请稍后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            SpeechRecognizer.ERROR_CLIENT -> showError(
                title = "语音识别连接失败",
                message = "系统语音识别服务连接失败，请确认系统语音输入/语音识别已启用后重试。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
            else -> showError(
                title = "语音识别失败",
                message = "语音识别失败（错误码 $error），请再试一次。",
                action = VoiceErrorAction.RETRY_LISTEN
            )
        }
    }

    private fun destroyRecognizer() {
        val r = recognizer
        recognizer = null
        if (r != null) {
            // 只调 destroy()：它内部会 cancel(mListener, isShutdown=true)。
            // 若在服务尚未连接时先调 cancel()，AOSP SpeechRecognizerImpl 会额外触发一次
            // connectToSystemService()，重复打印 “no selected voice recognition service”。
            try {
                r.destroy()
            } catch (_: Throwable) {
            }
        }
    }

    // ---------------- AI 解析与入账 ----------------

    private fun submitTranscript(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        destroyRecognizer()
        state.transcript = clean
        state.partialText = clean
        startParse(clean)
    }

    private fun startParse(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        destroyRecognizer()
        state.transcript = clean
        state.phase = VoiceBookkeepingPhase.PARSING
        parseGeneration++
        val generation = parseGeneration
        Thread {
            val config = AiConfig.load(this)
            aiClient.setConfig(config)
            var drafts: List<TransactionDraft?> = emptyList()
            var fallbackUsed = false
            var errorMessage: String? = null
            try {
                drafts = aiClient.parseText(this, clean) ?: emptyList()
            } catch (e: Exception) {
                val fallback = try {
                    LocalReceiptParser.parse(this, clean)
                } catch (_: Throwable) {
                    emptyList()
                }
                if (fallback.isNotEmpty()) {
                    drafts = fallback
                    fallbackUsed = true
                } else {
                    errorMessage = e.message?.takeIf { it.isNotBlank() } ?: "解析失败"
                }
            }
            val assets = loadAccountingAssets()
            val prepared = prepareDrafts(drafts)
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != parseGeneration) return@runOnUiThread
                if (prepared.isEmpty()) {
                    showError(
                        title = "没有识别到账单",
                        message = errorMessage?.let { "解析失败：$it" }
                            ?: "换个说法再试试，比如“午饭 32 元，微信支付”。",
                        action = if (errorMessage != null) VoiceErrorAction.RETRY_PARSE
                        else VoiceErrorAction.RETRY_LISTEN
                    )
                    return@runOnUiThread
                }
                state.assets = assets
                state.fallbackNote = if (fallbackUsed) {
                    "在线 AI 暂时不可用，已用本地规则提取草稿，请确认后再入账。"
                } else {
                    ""
                }
                state.draftCards = prepared.map { AiDraftCardItem(it) }
                state.phase = VoiceBookkeepingPhase.RESULT
            }
        }.start()
    }

    private fun prepareDrafts(drafts: List<TransactionDraft?>): List<TransactionDraft> {
        val result = ArrayList<TransactionDraft>()
        val aaTakeoverLedgerId = try {
            com.example.budgetapp.aa.AaQuickRecordHelper
                .resolveActiveTakeoverLedgerIdSync(applicationContext)
        } catch (_: Throwable) {
            0L
        }
        for (draft in drafts) {
            if (draft == null) continue
            if (draft.currencySymbol.isNullOrBlank()) draft.currencySymbol = "¥"
            if (draft.category.isNullOrBlank()) draft.category = "其他"
            if (aaTakeoverLedgerId > 0L && !draft.isTransfer && draft.type == 0 && !draft.excludeFromStats) {
                draft.ledgerId = aaTakeoverLedgerId
            }
            result.add(draft)
        }
        return result
    }

    private fun loadAccountingAssets(): List<AssetAccount> {
        val raw = try {
            AppDatabase.getDatabase(this).assetAccountDao().getAllAssetsSync()
        } catch (_: Throwable) {
            null
        }
        val result = ArrayList<AssetAccount>()
        if (raw != null) {
            for (asset in raw) {
                if (asset != null && (asset.type == 0 || asset.type == 1 || asset.type == 2)) {
                    result.add(asset)
                }
            }
        }
        return result
    }

    private fun handleDraftSaved(draft: TransactionDraft) {
        val typeLabel = when (draft.type) {
            1 -> "收入"
            3 -> "负债"
            4 -> "借出"
            else -> "支出"
        }
        val symbol = draft.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
        val category = draft.category?.takeIf { it.isNotBlank() } ?: "其他"
        state.savedSummary = "$typeLabel ${symbol}${String.format(Locale.getDefault(), "%.2f", draft.amount)} · $category"
    }

    // ---------------- 状态与弹窗控制 ----------------

    private fun showError(title: String, message: String, action: VoiceErrorAction) {
        destroyRecognizer()
        state.errorTitle = title
        state.errorMessage = message
        state.errorAction = action
        state.phase = VoiceBookkeepingPhase.ERROR
    }

    private fun handleErrorPrimaryAction() {
        when (state.errorAction) {
            VoiceErrorAction.RETRY_LISTEN -> restartListeningFlow()
            VoiceErrorAction.RETRY_PARSE -> startParse(state.transcript)
            VoiceErrorAction.OPEN_APP_SETTINGS -> openAppSettings()
        }
    }

    private fun openAppSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
            startActivity(intent)
        } catch (_: Throwable) {
            MiuixToastHelper.showShort(this, "无法打开系统设置，请手动授权麦克风权限。")
        }
    }

    private fun openAiSettings() {
        dismissDialog()
        startActivity(Intent(this, AiSettingActivity::class.java))
    }

    private fun dismissDialog() {
        parseGeneration++
        destroyRecognizer()
        if (!isFinishing) {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        @JvmStatic
        fun start(context: Context) {
            if (context == null) return
            val intent = Intent(context, MiuixVoiceBookkeepingActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}