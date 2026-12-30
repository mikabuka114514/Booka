package com.example.budgetapp.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ai.TransactionDraft
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.COUI_DIALOG_CENTER_EXIT_MS
import com.example.budgetapp.design.COUI_DIALOG_ENTER_EASING
import com.example.budgetapp.design.COUI_DIALOG_ENTER_MS
import com.example.budgetapp.design.COUI_DIALOG_EXIT_EASING
import com.example.budgetapp.design.COUI_SHEET_DISMISS_WAIT_MS
import com.example.budgetapp.design.CouiWindowBottomSheetHost
import com.example.budgetapp.design.InfiniteProgressIndicator
import com.example.budgetapp.design.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.ErrorBold
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.Ok
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/** AI 语音记账弹窗的阶段。 */
enum class VoiceBookkeepingPhase {
    /** 正在调用系统语音识别聆听。 */
    LISTENING,
    /** 系统识别已出文字，正在交给 AI 解析账单。 */
    PARSING,
    /** 解析出账单草稿，等待用户确认/修改/入账。 */
    RESULT,
    /** 已入账成功。 */
    SAVED,
    /** 识别或解析失败。 */
    ERROR,
    /** 未启用 AI 记账或缺少文本模型配置。 */
    NOT_READY
}

/** 错误状态主按钮对应的动作。 */
enum class VoiceErrorAction {
    /** 重新发起系统语音识别。 */
    RETRY_LISTEN,
    /** 用同一段识别文字重新调用 AI 解析。 */
    RETRY_PARSE,
    /** 跳转到系统应用详情页开启麦克风权限。 */
    OPEN_APP_SETTINGS
}

@Stable
class MiuixVoiceBookkeepingState {
    var phase by mutableStateOf(VoiceBookkeepingPhase.LISTENING)
    /** 系统语音识别的实时部分结果。 */
    var partialText by mutableStateOf("")
    /** 最终确认的识别文字。 */
    var transcript by mutableStateOf("")
    var listeningHint by mutableStateOf("请说出记账内容")
    var speechLevel by mutableFloatStateOf(0f)
    var isSpeechEnded by mutableStateOf(false)
    var errorTitle by mutableStateOf("")
    var errorMessage by mutableStateOf("")
    var errorAction by mutableStateOf(VoiceErrorAction.RETRY_LISTEN)
    var fallbackNote by mutableStateOf("")
    var savedSummary by mutableStateOf("")
    var draftCards by mutableStateOf<List<AiDraftCardItem>>(emptyList())
    var assets by mutableStateOf<List<AssetAccount>>(emptyList())

    fun beginListening() {
        phase = VoiceBookkeepingPhase.LISTENING
        partialText = ""
        transcript = ""
        listeningHint = "请说出记账内容"
        speechLevel = 0f
        isSpeechEnded = false
        errorTitle = ""
        errorMessage = ""
        errorAction = VoiceErrorAction.RETRY_LISTEN
        fallbackNote = ""
        savedSummary = ""
        draftCards = emptyList()
    }
}

@Composable
internal fun MiuixVoiceBookkeepingScreen(
    state: MiuixVoiceBookkeepingState,
    viewModel: FinanceViewModel,
    onStopListening: () -> Unit,
    onRetryListen: () -> Unit,
    onErrorPrimaryAction: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onDraftSaved: (TransactionDraft) -> Unit,
    onDismiss: () -> Unit
) {
    val hostView = LocalView.current
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val multiLedgerEnabled by viewModel.multiLedgerEnabled.observeAsState(false)

    VoiceBookkeepingSheetFrame(onDismiss = onDismiss) { dragModifier, requestClose ->
        // 账单卡片全部处理完毕（入账或移除）后切换状态；入账成功自动收起弹窗。
        val remainingCount = state.draftCards.count { !it.saved && !it.dismissed }
        val savedCount = state.draftCards.count { it.saved }
        LaunchedEffect(remainingCount, savedCount, state.phase) {
            if (state.phase == VoiceBookkeepingPhase.RESULT && remainingCount == 0) {
                if (savedCount > 0) {
                    state.phase = VoiceBookkeepingPhase.SAVED
                } else {
                    requestClose()
                }
            }
        }
        LaunchedEffect(state.phase) {
            if (state.phase == VoiceBookkeepingPhase.SAVED) {
                delay(1800)
                requestClose()
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .then(dragModifier)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable {
                        HapticUtils.tap(hostView)
                        requestClose()
                    },
                contentAlignment = Alignment.Center
            ) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Close,
                    contentDescription = "关闭",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = phaseTitle(state.phase),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Box(modifier = Modifier.size(40.dp))
        }

        val isCoui = MiuixTheme.isCoui
        AnimatedContent(
            targetState = state.phase,
            transitionSpec = {
                if (isCoui) {
                    fadeIn(tween(COUI_DIALOG_ENTER_MS, easing = COUI_DIALOG_ENTER_EASING)) togetherWith
                            fadeOut(tween(COUI_DIALOG_CENTER_EXIT_MS, easing = COUI_DIALOG_EXIT_EASING))
                } else {
                    fadeIn(tween(200, easing = VoiceHyperOsEase)) togetherWith
                            fadeOut(tween(140, easing = VoiceHyperOsEase))
                }
            },
            label = "voiceBookkeepingPhase"
        ) { phase ->
            when (phase) {
                VoiceBookkeepingPhase.LISTENING -> VoiceListeningContent(
                    state = state,
                    onCancel = requestClose,
                    onStopListening = onStopListening
                )
                VoiceBookkeepingPhase.PARSING -> VoiceParsingContent(state)
                VoiceBookkeepingPhase.RESULT -> VoiceResultContent(
                    state = state,
                    viewModel = viewModel,
                    allLedgers = allLedgers.orEmpty(),
                    multiLedgerEnabled = multiLedgerEnabled == true,
                    onRetryListen = onRetryListen,
                    onDraftSaved = onDraftSaved,
                    onClose = requestClose
                )
                VoiceBookkeepingPhase.SAVED -> VoiceSavedContent(state, onDone = requestClose)
                VoiceBookkeepingPhase.ERROR -> VoiceErrorContent(
                    state = state,
                    onPrimary = onErrorPrimaryAction,
                    onCancel = requestClose
                )
                VoiceBookkeepingPhase.NOT_READY -> VoiceNotReadyContent(
                    onOpenSettings = onOpenAiSettings,
                    onCancel = requestClose
                )
            }
        }
    }
}

private fun phaseTitle(phase: VoiceBookkeepingPhase): String = when (phase) {
    VoiceBookkeepingPhase.PARSING -> "正在解析"
    VoiceBookkeepingPhase.RESULT -> "确认账单"
    VoiceBookkeepingPhase.SAVED -> "记账完成"
    else -> "AI 语音记账"
}

private val VoiceHyperOsEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * MIUIX / HyperOS 风格底部弹窗外壳：半透明遮罩 + 28dp 顶部圆角卡片 + 拖拽手柄 + 下滑关闭。
 * 高度随内容自适应，内容过高时内部滚动。
 */
@Composable
private fun VoiceBookkeepingSheetFrame(
    onDismiss: () -> Unit,
    content: @Composable (dragModifier: Modifier, requestClose: () -> Unit) -> Unit
) {
    if (MiuixTheme.isCoui) {
        val scope = rememberCoroutineScope()
        var couiVisible by remember { mutableStateOf(false) }
        var isClosing by remember { mutableStateOf(false) }
        val requestDismiss: () -> Unit = {
            if (!isClosing) {
                isClosing = true
                couiVisible = false
                scope.launch {
                    delay(COUI_SHEET_DISMISS_WAIT_MS)
                    onDismiss()
                }
            }
        }
        LaunchedEffect(Unit) { couiVisible = true }
        CouiWindowBottomSheetHost(
            visible = couiVisible,
            title = null,
            startAction = null,
            endAction = null,
            allowDismiss = true,
            backgroundColor = null,
            onDismissRequest = requestDismiss,
            scrollableContent = false
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content(Modifier, requestDismiss)
            }
        }
        return
    }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scrimAlpha = remember { Animatable(0f) }
    val sheetOffsetY = remember { Animatable(with(density) { 56.dp.toPx() }) }
    var sheetHeightPx by remember { mutableFloatStateOf(with(density) { 480.dp.toPx() }) }
    var isClosing by remember { mutableStateOf(false) }
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dragThresholdPx = with(density) { 72.dp.toPx() }
    val scrimMax = 0.42f
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp

    val requestDismiss: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            scope.launch {
                launch { scrimAlpha.animateTo(0f, tween(220, easing = VoiceHyperOsEase)) }
                sheetOffsetY.animateTo(sheetHeightPx, tween(260, easing = VoiceHyperOsEase))
                onDismiss()
            }
        }
    }

    BackHandler(enabled = !isClosing) { requestDismiss() }

    val dragState = rememberDraggableState { delta ->
        scope.launch {
            sheetOffsetY.snapTo((sheetOffsetY.value + delta).coerceAtLeast(0f))
            val progress = (sheetOffsetY.value / sheetHeightPx).coerceIn(0f, 1f)
            scrimAlpha.snapTo(scrimMax * (1f - progress))
        }
    }
    val dragModifier = Modifier.draggable(
        orientation = Orientation.Vertical,
        enabled = !isClosing,
        state = dragState,
        onDragStopped = { velocity ->
            if (sheetOffsetY.value > dragThresholdPx || velocity > 900f) {
                requestDismiss()
            } else {
                scope.launch {
                    launch { scrimAlpha.animateTo(scrimMax, tween(240, easing = VoiceHyperOsEase)) }
                    sheetOffsetY.animateTo(0f, tween(240, easing = VoiceHyperOsEase))
                }
            }
        }
    )

    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(scrimMax, tween(220)) }
        launch { sheetOffsetY.animateTo(0f, tween(280, easing = VoiceHyperOsEase)) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha.value.coerceIn(0f, 0.45f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = requestDismiss
                )
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                .graphicsLayer { translationY = sheetOffsetY.value }
                .clip(sheetShape)
                .background(MiuixTheme.colorScheme.background)
                .border(
                    width = 0.5.dp,
                    color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.4f),
                    shape = sheetShape
                )
                .bookaImePadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(dragModifier)
                        .padding(top = 10.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.18f))
                    )
                }
                content(dragModifier, requestDismiss)
            }
        }
    }
}

@Composable
private fun VoiceListeningContent(
    state: MiuixVoiceBookkeepingState,
    onCancel: () -> Unit,
    onStopListening: () -> Unit
) {
    val hostView = LocalView.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(4.dp))
        VoiceListeningOrb(level = state.speechLevel)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (state.isSpeechEnded) "正在整理你说的话…" else "正在聆听…",
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = state.listeningHint,
            fontSize = 12.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 78.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (state.partialText.isBlank()) {
                Text(
                    text = "例如：午饭 32 块，微信支付",
                    fontSize = 15.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                Text(
                    text = state.partialText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    lineHeight = 26.sp
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "由系统语音识别转写文字，再由 AI 解析账单",
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = {
                    HapticUtils.tap(hostView)
                    onCancel()
                },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "说完了",
                onClick = {
                    HapticUtils.tap(hostView)
                    onStopListening()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary()
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun VoiceListeningOrb(level: Float) {
    val primary = MiuixTheme.colorScheme.primary
    val onPrimary = MiuixTheme.colorScheme.onPrimary
    val infinite = rememberInfiniteTransition(label = "voicePulse")
    val pulse1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse1"
    )
    val pulse2 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, delayMillis = 600, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse2"
    )
    val levelScale by animateFloatAsState(
        targetValue = 1f + (level.coerceIn(0f, 10f) / 10f) * 0.12f,
        animationSpec = tween(120),
        label = "voiceLevelScale"
    )
    Box(modifier = Modifier.size(160.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .graphicsLayer {
                    val s = 1f + pulse1 * 0.72f
                    scaleX = s
                    scaleY = s
                    alpha = (1f - pulse1) * 0.26f
                }
                .clip(CircleShape)
                .background(primary)
        )
        Box(
            modifier = Modifier
                .size(92.dp)
                .graphicsLayer {
                    val s = 1f + pulse2 * 0.72f
                    scaleX = s
                    scaleY = s
                    alpha = (1f - pulse2) * 0.26f
                }
                .clip(CircleShape)
                .background(primary)
        )
        Box(
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer {
                    scaleX = levelScale
                    scaleY = levelScale
                }
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(primary),
                contentAlignment = Alignment.Center
            ) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Mic,
                    contentDescription = "正在聆听",
                    tint = onPrimary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceTranscriptQuote(text: String, label: String = "听到的内容") {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(if (MiuixTheme.isCoui) com.itos.coui.layout.CouiPageDefaults.shape else RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "“$text”",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            lineHeight = 21.sp
        )
    }
}

@Composable
private fun VoiceParsingContent(state: MiuixVoiceBookkeepingState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VoiceTranscriptQuote(text = state.transcript)
        Spacer(Modifier.height(18.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfiniteProgressIndicator(
                size = 18.dp,
                color = MiuixTheme.colorScheme.primary
            )
            Text(
                text = "正在解析账单…",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "AI 正在理解你说的话",
            fontSize = 12.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun VoiceResultContent(
    state: MiuixVoiceBookkeepingState,
    viewModel: FinanceViewModel,
    allLedgers: List<LedgerEntity>,
    multiLedgerEnabled: Boolean,
    onRetryListen: () -> Unit,
    onDraftSaved: (TransactionDraft) -> Unit,
    onClose: () -> Unit
) {
    val hostView = LocalView.current
    val visibleCards = state.draftCards.filter { !it.dismissed }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bookaVerticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
    ) {
        VoiceTranscriptQuote(text = state.transcript)
        if (state.fallbackNote.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.fallbackNote,
                fontSize = 12.sp,
                color = FinanceColors.warning,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        visibleCards.forEachIndexed { idx, cardItem ->
            key(cardItem) {
                AiDraftCard(
                    index = idx + 1,
                    cardItem = cardItem,
                    assets = state.assets,
                    allLedgers = allLedgers,
                    multiLedgerEnabled = multiLedgerEnabled,
                    viewModel = viewModel,
                    onSaved = onDraftSaved,
                    sourceLabel = "AI 语音记账"
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "关闭",
                onClick = {
                    HapticUtils.tap(hostView)
                    onClose()
                },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "重新说",
                onClick = {
                    HapticUtils.tap(hostView)
                    onRetryListen()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun VoiceSavedContent(state: MiuixVoiceBookkeepingState, onDone: () -> Unit) {
    val hostView = LocalView.current
    val success = FinanceColors.success
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(success.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Ok,
                contentDescription = "已入账",
                tint = success,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "已记一笔",
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface
        )
        if (state.savedSummary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = state.savedSummary,
                fontSize = 14.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))
        TextButton(
            text = "完成",
            onClick = {
                HapticUtils.tap(hostView)
                onDone()
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary()
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun VoiceErrorContent(
    state: MiuixVoiceBookkeepingState,
    onPrimary: () -> Unit,
    onCancel: () -> Unit
) {
    val hostView = LocalView.current
    val primaryLabel = when (state.errorAction) {
        VoiceErrorAction.RETRY_PARSE -> "重试解析"
        VoiceErrorAction.OPEN_APP_SETTINGS -> "去授权"
        VoiceErrorAction.RETRY_LISTEN -> "重试"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.error.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.ErrorBold,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.error,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = state.errorTitle.ifBlank { "出错了" },
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = state.errorMessage,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = {
                    HapticUtils.tap(hostView)
                    onCancel()
                },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = primaryLabel,
                onClick = {
                    HapticUtils.tap(hostView)
                    onPrimary()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary()
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun VoiceNotReadyContent(
    onOpenSettings: () -> Unit,
    onCancel: () -> Unit
) {
    val hostView = LocalView.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Info,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "AI 记账未启用",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型，语音识别后的文字才能解析成账单。",
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                text = "取消",
                onClick = {
                    HapticUtils.tap(hostView)
                    onCancel()
                },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "去设置",
                onClick = {
                    HapticUtils.tap(hostView)
                    onOpenSettings()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary()
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}