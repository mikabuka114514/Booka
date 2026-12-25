package com.example.budgetapp.miuix

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.aa.AaQuickRecordHelper
import com.example.budgetapp.ai.TransactionDraft
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.ui.AiSettingActivity
import com.example.budgetapp.ui.ImageViewerActivity
import com.example.budgetapp.util.BookkeepingToastHelper
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TransferDiscountRules
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Image as MiuixImageIcon
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class AiChatMessageKind {
    TEXT,
    DRAFTS,
    PRESETS
}

@Stable
class AiDraftCardItem(
    initialDraft: TransactionDraft,
    initialSaved: Boolean = false
) {
    var draft by mutableStateOf(initialDraft)
    var saved by mutableStateOf(initialSaved)
    var editing by mutableStateOf(false)
    var dismissed by mutableStateOf(false)
}

@Stable
class AiChatUiItem(
    val id: Long,
    val isMine: Boolean,
    val kind: AiChatMessageKind,
    initialContent: String,
    val image: Bitmap? = null,
    val draftCards: List<AiDraftCardItem> = emptyList(),
    val assets: List<AssetAccount> = emptyList(),
    val presetQuestions: List<String> = emptyList(),
    val canRetry: Boolean = false
) {
    var content by mutableStateOf(initialContent)
}

@Stable
class MiuixAiChatState {
    val messages = mutableStateListOf<AiChatUiItem>()
    var inputText by mutableStateOf("")
    var isSaveHistoryEnabled by mutableStateOf(false)
    var isRefreshing by mutableStateOf(false)
    var isRecordingVoice by mutableStateOf(false)
    var isCancelingVoice by mutableStateOf(false)
    var showVoiceListeningSheet by mutableStateOf(false)
    var voicePartialText by mutableStateOf("")
    var voiceSpeechLevel by mutableFloatStateOf(0f)
    var voiceIsSpeechEnded by mutableStateOf(false)
    var scrollTick by mutableIntStateOf(0)

    private var nextId = 1L

    fun nextMessageId(): Long = nextId++
}

interface MiuixAiChatCallbacks {
    fun onSendText(text: String)
    fun onPickImage()
    fun onVoiceDown()
    fun onVoiceMove(canceling: Boolean)
    fun onVoiceUp(canceling: Boolean)
    fun onVoiceSheetStop()
    fun onVoiceSheetCancel()
    fun onPresetQuestionClick(question: String)
    fun onRetryMessage(item: AiChatUiItem)
    fun onClearHistoryConfirm()
    fun onDraftSaved(draft: TransactionDraft)
}

object MiuixAiChatEntry {
    @JvmStatic
    fun attach(
        activity: AppCompatActivity,
        viewModel: FinanceViewModel,
        state: MiuixAiChatState,
        callbacks: MiuixAiChatCallbacks,
        dialogMode: Boolean = false
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixAiChatScreen(
                        viewModel = viewModel,
                        state = state,
                        callbacks = callbacks,
                        onBack = { activity.finish() },
                        onOpenSettings = {
                            activity.startActivity(Intent(activity, AiSettingActivity::class.java))
                        },
                        dialogMode = dialogMode
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

@Composable
private fun MiuixAiChatScreen(
    viewModel: FinanceViewModel,
    state: MiuixAiChatState,
    callbacks: MiuixAiChatCallbacks,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    dialogMode: Boolean = false
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val bgColor = MiuixTheme.colorScheme.background
    val chatBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    var showClearDialog by remember { mutableStateOf(false) }

    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val multiLedgerEnabled by viewModel.multiLedgerEnabled.observeAsState(false)

    LaunchedEffect(state.scrollTick, state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    val chatSurface: @Composable (Modifier, () -> Unit) -> Unit = { headerDragModifier, onCloseRequest ->
        CompositionLocalProvider(
            LocalMiuixBackdrop provides chatBackdrop,
            LocalMiuixInRootScaffold provides true
        ) {
            Scaffold(
                containerColor = bgColor,
                topBar = {
                    if (dialogMode) {
                        AiChatDialogHeader(
                            isSaveHistoryEnabled = state.isSaveHistoryEnabled,
                            onClose = onCloseRequest,
                            onClearHistory = { showClearDialog = true },
                            onOpenSettings = onOpenSettings,
                            modifier = headerDragModifier
                        )
                    } else {
                        MiuixAdaptiveTopAppBar(
                            title = "AI 记账",
                            onBack = onBack,
                            scrollBehavior = scrollBehavior,
                            actions = {
                                if (state.isSaveHistoryEnabled) {
                                    MiuixTopBarCircleButton(
                                        symbol = MiuixIcons.Symbol.Delete,
                                        contentDescription = "删除历史记录",
                                        onClick = { showClearDialog = true }
                                    )
                                }
                                MiuixTopBarCircleButton(
                                    symbol = MiuixIcons.Symbol.Settings,
                                    contentDescription = "AI 设置",
                                    onClick = onOpenSettings
                                )
                            }
                        )
                    }
                }
            ) { innerPadding ->
                CompositionLocalProvider(LocalMiuixBackdrop provides null) {
                    val layerBackdropHostView = LocalView.current
                    DisposableEffect(layerBackdropHostView) {
                        CardSourceBounds.markBlurHost(layerBackdropHostView)
                        onDispose { }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(chatBackdrop)
                            .background(bgColor)
                            .then(if (dialogMode) Modifier else Modifier.imePadding())
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .then(
                                    if (dialogMode) {
                                        Modifier
                                            .padding(top = innerPadding.calculateTopPadding())
                                            .clipToBounds()
                                    } else {
                                        Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                                    }
                                ),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = if (dialogMode) 8.dp else innerPadding.calculateTopPadding() + 8.dp,
                                bottom = 12.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(
                                items = state.messages,
                                key = { _, item -> item.id }
                            ) { _, item ->
                                when (item.kind) {
                                    AiChatMessageKind.PRESETS -> PresetQuestionsRow(
                                        questions = item.presetQuestions,
                                        onClick = callbacks::onPresetQuestionClick
                                    )
                                    AiChatMessageKind.DRAFTS -> AiDraftsMessageBlock(
                                        item = item,
                                        viewModel = viewModel,
                                        allLedgers = allLedgers.orEmpty(),
                                        multiLedgerEnabled = multiLedgerEnabled == true,
                                        onDraftSaved = callbacks::onDraftSaved
                                    )
                                    AiChatMessageKind.TEXT -> {
                                        if (item.isMine) {
                                            MineChatBubble(
                                                item = item,
                                                isRefreshing = state.isRefreshing,
                                                onRetry = { callbacks.onRetryMessage(item) },
                                                onImageClick = { bmp ->
                                                    ImageViewerActivity.setPendingBitmap(bmp)
                                                    context.startActivity(Intent(context, ImageViewerActivity::class.java))
                                                }
                                            )
                                        } else {
                                            AiTextBubble(content = item.content)
                                        }
                                    }
                                }
                            }
                        }

                        AiChatBottomInputBar(
                            text = state.inputText,
                            onTextChange = { state.inputText = it },
                            onSend = {
                                val trimmed = state.inputText.trim()
                                if (trimmed.isNotEmpty()) {
                                    state.inputText = ""
                                    callbacks.onSendText(trimmed)
                                }
                            },
                            onPickImage = callbacks::onPickImage,
                            onVoiceDown = {
                                HapticUtils.tap(hostView)
                                callbacks.onVoiceDown()
                            },
                            onVoiceMove = callbacks::onVoiceMove,
                            onVoiceUp = callbacks::onVoiceUp
                        )
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (dialogMode) {
            AiChatDialogFrame(onDismiss = onBack) { dragModifier, onCloseRequest ->
                chatSurface(dragModifier, onCloseRequest)
            }
        } else {
            chatSurface(Modifier, onBack)
        }

        if (state.showVoiceListeningSheet) {
            AiVoiceListeningSheet(
                partialText = state.voicePartialText,
                speechLevel = state.voiceSpeechLevel,
                isSpeechEnded = state.voiceIsSpeechEnded,
                onCancel = {
                    HapticUtils.tap(hostView)
                    callbacks.onVoiceSheetCancel()
                },
                onStop = {
                    HapticUtils.tap(hostView)
                    callbacks.onVoiceSheetStop()
                }
            )
        }

        if (state.isRecordingVoice) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f)),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    cornerRadius = 24.dp,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MiuixSymbolIcon(
                            symbol = MiuixIcons.Symbol.Mic,
                            contentDescription = null,
                            tint = if (state.isCancelingVoice) {
                                MiuixTheme.colorScheme.error
                            } else {
                                MiuixTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (state.isCancelingVoice) "松开手指，取消发送" else "松开发送，上滑取消",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (state.isCancelingVoice) {
                                MiuixTheme.colorScheme.error
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }
        }

        if (showClearDialog) {
            WindowDialog(
                show = true,
                title = "清空聊天记录",
                onDismissRequest = { showClearDialog = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "确定要删除所有本地保存的 AI 对话记录吗？",
                        fontSize = 14.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { showClearDialog = false },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "删除",
                            onClick = {
                                showClearDialog = false
                                callbacks.onClearHistoryConfirm()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }
        }
    }
}

private val AiDialogHyperOsEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * 弹窗形态的 AI 记账外壳：半透明遮罩 + 底部圆角弹窗卡片。
 * 顶部小横条与标题栏空白处支持上下拖动连续调整面板高度（上拉放大、下拉缩小），
 * 松手按落点/速度吸附到紧凑、默认、全屏放大三档；轻点小横条在默认与全屏放大间切换。
 * 在最小高度继续下拉（或最小档快速下甩）可下滑关闭；关闭时先播动画再回调 [onDismiss]。
 * 仅调整容器尺寸与手势，不改变聊天/记账交互逻辑。
 */
@Composable
private fun AiChatDialogFrame(
    onDismiss: () -> Unit,
    content: @Composable (dragModifier: Modifier, onCloseRequest: () -> Unit) -> Unit
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val scrimAlpha = remember { Animatable(0f) }
    val slideInOffsetY = remember { Animatable(with(density) { 48.dp.toPx() }) }
    var sheetFraction by remember { mutableFloatStateOf(0.55f) }
    var dragOffsetYPx by remember { mutableFloatStateOf(0f) }
    var containerHeightPx by remember {
        mutableFloatStateOf(with(density) { configuration.screenHeightDp.dp.toPx() })
    }
    var isClosing by remember { mutableStateOf(false) }
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dragThresholdPx = with(density) { 64.dp.toPx() }
    val minBodyPx = with(density) { 210.dp.toPx() }
    val closeSnapPx = with(density) { 20.dp.toPx() }
    val topGapPx = with(density) { 8.dp.toPx() }
    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val minFraction = 0.32f
    val defaultFraction = 0.55f
    val scrimMax = 0.42f

    // 最大高度避开顶部状态栏；键盘弹出时外层可用高度变小，自动约束在键盘上方
    val maxHeightPx = if (containerHeightPx > 0f) {
        (containerHeightPx - statusBarTopPx - topGapPx).coerceAtLeast(containerHeightPx * 0.5f)
    } else {
        with(density) { 520.dp.toPx() }
    }
    val minHeightPx = if (containerHeightPx > 0f) {
        maxOf(containerHeightPx * minFraction, minBodyPx).coerceAtMost(maxHeightPx)
    } else {
        minBodyPx
    }
    val defaultHeightPx = (containerHeightPx * defaultFraction).coerceIn(minHeightPx, maxHeightPx)
    val currentHeightPx = (sheetFraction * containerHeightPx).coerceIn(minHeightPx, maxHeightPx)

    // 统一关闭入口：先播放收起动画（遮罩淡出 + 卡片下滑出屏幕），结束后再关闭
    val requestDismiss: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            val startOffset = dragOffsetYPx
            val targetOffset = containerHeightPx.coerceAtLeast(currentHeightPx)
            scope.launch {
                launch { scrimAlpha.animateTo(0f, tween(220, easing = AiDialogHyperOsEase)) }
                animate(
                    initialValue = startOffset,
                    targetValue = targetOffset,
                    animationSpec = tween(260, easing = AiDialogHyperOsEase)
                ) { value, _ ->
                    dragOffsetYPx = value
                }
                onDismiss()
            }
        }
    }

    // 系统返回键 / 手势返回同样走收起动画
    BackHandler(enabled = !isClosing) { requestDismiss() }

    // 平滑吸附到指定高度（同步收回下拉偏移与遮罩透明度）
    val animateSheetTo: (Float) -> Unit = { targetHeight ->
        if (containerHeightPx > 0f) {
            val minFracLimit = minHeightPx / containerHeightPx
            val maxFracLimit = maxHeightPx / containerHeightPx
            val targetFraction = (targetHeight / containerHeightPx).coerceIn(minFracLimit, maxFracLimit)
            val startFraction = sheetFraction
            val startOffset = dragOffsetYPx
            scope.launch {
                launch { scrimAlpha.animateTo(scrimMax, tween(240, easing = AiDialogHyperOsEase)) }
                launch {
                    animate(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = tween(260, easing = AiDialogHyperOsEase)
                    ) { progress, _ ->
                        sheetFraction = startFraction + (targetFraction - startFraction) * progress
                    }
                }
                launch {
                    animate(
                        initialValue = startOffset,
                        targetValue = 0f,
                        animationSpec = tween(240, easing = AiDialogHyperOsEase)
                    ) { value, _ ->
                        dragOffsetYPx = value
                    }
                }
            }
        }
    }

    val dragModifier = Modifier.draggable(
        orientation = Orientation.Vertical,
        enabled = !isClosing,
        state = rememberDraggableState { delta ->
            if (containerHeightPx > 0f) {
                val h = (sheetFraction * containerHeightPx).coerceIn(minHeightPx, maxHeightPx)
                val minFracLimit = minHeightPx / containerHeightPx
                val maxFracLimit = maxHeightPx / containerHeightPx
                if (delta < 0f && dragOffsetYPx > 0f) {
                    // 先收回下拉位移，剩余行程再用于拉高面板
                    val pullUp = -delta
                    val consumed = minOf(pullUp, dragOffsetYPx)
                    dragOffsetYPx -= consumed
                    val remain = pullUp - consumed
                    if (remain > 0f) {
                        sheetFraction = ((h + remain) / containerHeightPx).coerceIn(minFracLimit, maxFracLimit)
                    }
                } else {
                    // delta 向下为正：下拉减小高度、上拉增大高度；高度触底后多余行程转为下拉关闭位移
                    val nextH = (h - delta).coerceIn(minHeightPx, maxHeightPx)
                    sheetFraction = (nextH / containerHeightPx).coerceIn(minFracLimit, maxFracLimit)
                    val overflowDown = delta - (h - nextH)
                    if (overflowDown > 0f) {
                        dragOffsetYPx = (dragOffsetYPx + overflowDown).coerceAtMost(containerHeightPx)
                    }
                }
                val dismissProgress = (dragOffsetYPx / (containerHeightPx * 0.6f)).coerceIn(0f, 1f)
                scope.launch { scrimAlpha.snapTo(scrimMax * (1f - dismissProgress)) }
            }
        },
        onDragStopped = { velocity ->
            if (dragOffsetYPx > dragThresholdPx || (velocity > 1200f && currentHeightPx <= minHeightPx + closeSnapPx)) {
                requestDismiss()
            } else {
                // 叠加甩动速度预测落点，上甩放大、下甩缩小并吸附到最近档位
                val projectedH = (currentHeightPx - velocity * 0.14f).coerceIn(minHeightPx, maxHeightPx)
                val anchors = floatArrayOf(minHeightPx, defaultHeightPx, maxHeightPx)
                val targetH = anchors.minByOrNull { abs(it - projectedH) } ?: defaultHeightPx
                animateSheetTo(targetH)
            }
        }
    )

    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(scrimMax, tween(220)) }
        launch { slideInOffsetY.animateTo(0f, tween(280, easing = AiDialogHyperOsEase)) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .onSizeChanged { containerHeightPx = it.height.toFloat() }
    ) {
        // 遮罩：与弹窗卡片为兄弟节点，点击遮罩关闭弹窗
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

        // 底部圆角弹窗卡片
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(with(density) { currentHeightPx.toDp() })
                .graphicsLayer { translationY = dragOffsetYPx + slideInOffsetY.value }
                .clip(sheetShape)
                .background(MiuixTheme.colorScheme.background)
                .border(
                    width = 0.5.dp,
                    color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.4f),
                    shape = sheetShape
                )
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 拖拽手柄：上拉放大、下拉缩小，最小档继续下拉可关闭；轻点在默认与全屏放大间切换
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .then(dragModifier)
                        .clickable(
                            enabled = !isClosing,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (currentHeightPx >= maxHeightPx - closeSnapPx) {
                                animateSheetTo(defaultHeightPx)
                            } else {
                                animateSheetTo(maxHeightPx)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.22f))
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    content(dragModifier, requestDismiss)
                }
            }
        }
    }
}

@Composable
private fun AiChatDialogHeader(
    isSaveHistoryEnabled: Boolean,
    onClose: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(modifier)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiuixTopBarCircleButton(
            symbol = MiuixIcons.Symbol.Close1,
            contentDescription = "关闭",
            onClick = onClose
        )
        Text(
            text = "AI 记账",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        AiThinkingProcessButton(modifier = Modifier.padding(end = 6.dp))
        if (isSaveHistoryEnabled) {
            MiuixTopBarCircleButton(
                symbol = MiuixIcons.Symbol.Delete,
                contentDescription = "删除历史记录",
                onClick = onClearHistory
            )
        }
        MiuixTopBarCircleButton(
            symbol = MiuixIcons.Symbol.Settings,
            contentDescription = "AI 设置",
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun MineChatBubble(
    item: AiChatUiItem,
    isRefreshing: Boolean,
    onRetry: () -> Unit,
    onImageClick: (Bitmap) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.Bottom
    ) {
        if (item.canRetry) {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !isRefreshing, onClick = onRetry),
                contentAlignment = Alignment.Center
            ) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Refresh,
                    contentDescription = "重新识别",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(
                        alpha = if (isRefreshing) 0.35f else 0.85f
                    ),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                .background(MiuixTheme.colorScheme.primary)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (item.image != null) {
                Image(
                    bitmap = item.image.asImageBitmap(),
                    contentDescription = "发送的图片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onImageClick(item.image) }
                )
            }
            if (item.content.isNotEmpty()) {
                Text(
                    text = item.content,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp,
                    color = MiuixTheme.colorScheme.onPrimary
                )
            }
        }
    }
}

@Composable
private fun AiTextBubble(content: String) {
    val primaryColor = MiuixTheme.colorScheme.onSurface
    val codeBg = primaryColor.copy(alpha = 0.08f)
    val parsed = remember(content) {
        AiChatChartParser.parse(content)
    }
    val displayText = parsed.displayText
    val annotated = remember(displayText, primaryColor, codeBg) {
        parseSimpleMarkdown(displayText, codeBg)
    }
    val chatCtx = LocalContext.current
    val parsedIntent = remember(displayText) {
        if (com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
                chatCtx,
                com.example.budgetapp.ai.AiFeatureFlags.Feature.LEDGER_QUERY_INTENT
            )
        ) com.example.budgetapp.ai.LedgerQueryIntent.parseJson(displayText) else null
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (displayText.isNotEmpty() || parsed.charts.isEmpty()) {
            Card(
                modifier = Modifier.widthIn(max = 320.dp),
                cornerRadius = 20.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text(
                        text = annotated,
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = primaryColor
                    )
                    if (parsedIntent != null) {
                        val hintParts = listOfNotNull(
                            parsedIntent.category?.let { "分类:$it" },
                            parsedIntent.keyword?.let { "关键词:$it" },
                            parsedIntent.startDate?.let { "自$it" }
                        )
                        if (hintParts.isNotEmpty()) {
                            Text(
                                text = "已识别查账条件：${hintParts.joinToString(" · ")}",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        if (parsed.charts.isNotEmpty()) {
            AiChatChartList(charts = parsed.charts)
        }
    }
}

private val MD_INLINE_PATTERN = Regex("""\*\*(.+?)\*\*|__(.+?)__|`([^`]+)`""")
private val MD_HEADING_PATTERN = Regex("""^\s*#{1,6}\s+(.+)$""")
private val MD_BULLET_PATTERN = Regex("""^(\s*)[-*]\s+(.+)$""")

private fun parseSimpleMarkdown(raw: String, codeBg: Color): AnnotatedString = buildAnnotatedString {
    val lines = raw.split('\n')
    lines.forEachIndexed { index, line ->
        if (index > 0) append('\n')
        val heading = MD_HEADING_PATTERN.matchEntire(line)
        if (heading != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)) {
                appendInlineMarkdown(heading.groupValues[1], codeBg)
            }
            return@forEachIndexed
        }
        val bullet = MD_BULLET_PATTERN.matchEntire(line)
        if (bullet != null) {
            append(bullet.groupValues[1])
            append("• ")
            appendInlineMarkdown(bullet.groupValues[2], codeBg)
            return@forEachIndexed
        }
        appendInlineMarkdown(line, codeBg)
    }
}

private fun AnnotatedString.Builder.appendInlineMarkdown(text: String, codeBg: Color) {
    var cursor = 0
    for (m in MD_INLINE_PATTERN.findAll(text)) {
        if (m.range.first > cursor) append(text.substring(cursor, m.range.first))
        when {
            m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(m.groupValues[1]) }
            m.groups[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(m.groupValues[2]) }
            m.groups[3] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(m.groupValues[3]) }
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetQuestionsRow(
    questions: List<String>,
    onClick: (String) -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        questions.forEach { q ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onClick(q) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = q,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun AiDraftsMessageBlock(
    item: AiChatUiItem,
    viewModel: FinanceViewModel,
    allLedgers: List<LedgerEntity>,
    multiLedgerEnabled: Boolean,
    onDraftSaved: (TransactionDraft) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (item.content.isNotEmpty()) {
            AiTextBubble(content = item.content)
        }
        item.draftCards.forEachIndexed { idx, cardItem ->
            if (!cardItem.dismissed) {
                AiDraftCard(
                    index = idx + 1,
                    cardItem = cardItem,
                    assets = item.assets,
                    allLedgers = allLedgers,
                    multiLedgerEnabled = multiLedgerEnabled,
                    viewModel = viewModel,
                    onSaved = onDraftSaved
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun AiDraftCard(
    index: Int,
    cardItem: AiDraftCardItem,
    assets: List<AssetAccount>,
    allLedgers: List<LedgerEntity>,
    multiLedgerEnabled: Boolean,
    viewModel: FinanceViewModel,
    onSaved: (TransactionDraft) -> Unit,
    sourceLabel: String = "AI对话记账"
) {
    val context = LocalContext.current
    val draft = cardItem.draft
    val timeText = remember(draft.date) {
        val ts = if (draft.date > 0L) draft.date else System.currentTimeMillis()
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
    }

    var editType by remember(draft) { mutableIntStateOf(draft.type) }
    var editAmount by remember(draft) { mutableStateOf(String.format(Locale.US, "%.2f", draft.amount)) }
    var editCategory by remember(draft) { mutableStateOf(draft.category.ifBlank { "其他" }) }
    var editSubCategory by remember(draft) { mutableStateOf(draft.subCategory.orEmpty()) }
    var editAssetId by remember(draft) { mutableIntStateOf(draft.assetId) }
    var editLedgerId by remember(draft) { mutableLongStateOf(draft.ledgerId) }
    var editNote by remember(draft) {
        mutableStateOf(
            if (draft.isTransfer && draft.note.isNullOrBlank()) {
                "${draft.fromAsset} -> ${draft.toAsset}"
            } else {
                draft.note.orEmpty()
            }
        )
    }
    var editExcludeBudget by remember(draft) { mutableStateOf(draft.excludeFromBudget) }

    var subCatDialogParent by remember { mutableStateOf<String?>(null) }
    var showAssetDialog by remember { mutableStateOf(false) }
    var showLedgerDialog by remember { mutableStateOf(false) }

    val selectableAssets = remember(assets) {
        buildList {
            val noAsset = AssetAccount("不关联资产", 0.0, 0).apply { id = 0 }
            add(noAsset)
            addAll(assets)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "账单 $index",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (cardItem.saved) "已入账" else "待确认",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (cardItem.saved) FinanceColors.expenseGreen else MiuixTheme.colorScheme.primary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = timeText,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    if (!cardItem.saved) {
                        Text(
                            text = "移除",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.error,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { cardItem.dismissed = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (!cardItem.editing || cardItem.saved) {
                val titleText = if (draft.isTransfer) {
                    "转账 ${draft.currencySymbol}${String.format(Locale.getDefault(), "%.2f", draft.amount)}"
                } else {
                    val typeLabel = when (draft.type) {
                        1 -> "收入"
                        3 -> "负债"
                        4 -> "借出"
                        else -> "支出"
                    }
                    "$typeLabel ${draft.currencySymbol}${String.format(Locale.getDefault(), "%.2f", draft.amount)}"
                }
                Text(
                    text = titleText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                val detailText = buildString {
                    if (draft.isTransfer) {
                        append("转出: ${resolveAssetName(assets, draft.fromAssetId)}")
                        append("\n转入: ${resolveAssetName(assets, draft.toAssetId)}")
                        if (draft.discount > 0) {
                            append("\n优惠: ${draft.currencySymbol}${String.format(Locale.getDefault(), "%.2f", draft.discount)}")
                        }
                    } else {
                        val catLine = if (!draft.subCategory.isNullOrBlank()) {
                            "${draft.category} / ${draft.subCategory}"
                        } else {
                            draft.category
                        }
                        append("分类: $catLine")
                        append("\n资产: ${resolveAssetName(assets, draft.assetId)}")
                        append("\n预算: ${if (draft.excludeFromBudget) "不计入" else "计入"}")
                    }
                    if (!draft.note.isNullOrBlank()) {
                        append("\n备注: ${draft.note}")
                    }
                }
                Text(
                    text = detailText,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                if (!draft.isTransfer) {
                    val typeOptions = listOf(0 to "支出", 1 to "收入", 3 to "负债", 4 to "借出")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        typeOptions.forEach { (t, label) ->
                            val selected = editType == t
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable {
                                        editType = t
                                        editSubCategory = ""
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 13.sp,
                                    color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    val categories = remember(editType) {
                        val raw = if (editType == 1) {
                            CategoryManager.getIncomeCategories(context)
                        } else {
                            CategoryManager.getExpenseCategories(context)
                        }
                        raw.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct().let { list ->
                            if (list.contains("其他")) list else list + "其他"
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            val selected = editCategory == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            editCategory = cat
                                            editSubCategory = ""
                                        },
                                        onLongClick = {
                                            editCategory = cat
                                            subCatDialogParent = cat
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                val text = if (selected && editSubCategory.isNotEmpty()) {
                                    "$cat/$editSubCategory"
                                } else cat
                                Text(
                                    text = text,
                                    fontSize = 12.5.sp,
                                    color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                MiuixOs4TextField(
                    value = editAmount,
                    onValueChange = { editAmount = it },
                    label = "金额",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                MiuixOs4TextField(
                    value = editNote,
                    onValueChange = { editNote = it },
                    label = if (draft.isTransfer) "转账备注（可选）" else "备注",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!draft.isTransfer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .clickable { showAssetDialog = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("资产账户", fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text(resolveAssetName(assets, editAssetId), fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurface)
                    }

                    if (multiLedgerEnabled && allLedgers.isNotEmpty()) {
                        val ledgerName = allLedgers.firstOrNull { it.id == editLedgerId }?.name ?: "默认账本"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                                .clickable { showLedgerDialog = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("所属账本", fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Text(ledgerName, fontSize = 13.5.sp, color = MiuixTheme.colorScheme.onSurface)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("不计入预算", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                        Switch(checked = editExcludeBudget, onCheckedChange = { editExcludeBudget = it })
                    }
                }
            }

            if (!cardItem.saved) {
                HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = if (cardItem.editing) "收起" else "修改",
                        onClick = { cardItem.editing = !cardItem.editing },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "入账",
                        onClick = {
                            val amount = editAmount.trim().toDoubleOrNull()
                            if (amount == null || amount <= 0.0) {
                                MiuixToastHelper.showShort(context, "请输入有效金额。")
                                return@TextButton
                            }
                            if (draft.isTransfer || draft.type == 2) {
                                if (draft.fromAssetId <= 0 || draft.toAssetId <= 0 || draft.fromAssetId == draft.toAssetId) {
                                    MiuixToastHelper.showShort(context, "请指定两个不同的转出和转入资产账户。")
                                    return@TextButton
                                }
                                val fromAcc = assets.firstOrNull { it.id == draft.fromAssetId }
                                val toAcc = assets.firstOrNull { it.id == draft.toAssetId }
                                if (fromAcc == null || toAcc == null) {
                                    MiuixToastHelper.showShort(context, "找不到对应的资产账户。")
                                    return@TextButton
                                }
                                if (draft.discount > 0 && !TransferDiscountRules.canApplyDiscount(amount, draft.discount)) {
                                    MiuixToastHelper.showShort(context, "优惠金额不能大于或等于转账金额")
                                    return@TextButton
                                }
                                draft.amount = amount
                                draft.note = editNote.trim()
                                viewModel.transferAsset(fromAcc, toAcc, draft.amount, draft.discount, draft.note)
                                MiuixToastHelper.showShort(context, "转账已完成。")
                                cardItem.saved = true
                                cardItem.editing = false
                                onSaved(draft)
                            } else {
                                val selectedLedger = allLedgers.firstOrNull { it.id == editLedgerId }
                                val isAaSelected = selectedLedger?.isAaMode == true
                                if (isAaSelected && editType != 0) {
                                    MiuixToastHelper.showShort(context, "AA 账本仅支持记录支出，请切换为支出或普通账本。")
                                    return@TextButton
                                }
                                draft.type = editType
                                draft.amount = amount
                                draft.category = editCategory
                                draft.subCategory = editSubCategory
                                draft.note = editNote.trim()
                                draft.assetId = editAssetId
                                if (editLedgerId > 0L) draft.ledgerId = editLedgerId
                                draft.excludeFromBudget = editExcludeBudget
                                if (draft.date <= 0L) draft.date = System.currentTimeMillis()

                                if (isAaSelected) {
                                    val appCtx = context.applicationContext
                                    AppDatabase.databaseWriteExecutor.execute {
                                        val res = AaQuickRecordHelper.insertQuickAaExpenseSync(
                                            appCtx,
                                            draft.ledgerId,
                                            draft.amount,
                                            draft.category,
                                            draft.subCategory,
                                            draft.note,
                                            draft.note,
                                            draft.date
                                        )
                                        (context as? AppCompatActivity)?.runOnUiThread {
                                            if (res != null) {
                                                MiuixToastHelper.showShort(context, String.format(
                                                        Locale.CHINA,
                                                        "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                                                        res.ledgerName, draft.amount, res.payerName, res.memberCount
                                                    ))
                                            }
                                        }
                                    }
                                } else {
                                    viewModel.addTransactionWithAssetSync(draft.toTransaction())
                                    BookkeepingToastHelper.show(
                                        context,
                                        sourceLabel,
                                        draft.type,
                                        draft.amount,
                                        draft.category,
                                        draft.subCategory,
                                        draft.note
                                    )
                                }
                                cardItem.saved = true
                                cardItem.editing = false
                                onSaved(draft)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }

    val parentForSub = subCatDialogParent
    if (parentForSub != null) {
        val subs = remember(parentForSub) { CategoryManager.getSubCategories(context, parentForSub).orEmpty() }
        WindowDialog(
            show = true,
            title = "$parentForSub · 二级分类",
            onDismissRequest = { subCatDialogParent = null }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (subs.isEmpty()) {
                    Text("暂无二级分类", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        subs.forEach { sub ->
                            val selected = editSubCategory == sub
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable {
                                        editSubCategory = sub
                                        subCatDialogParent = null
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = sub,
                                    fontSize = 13.5.sp,
                                    color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                TextButton(
                    text = "关闭",
                    onClick = { subCatDialogParent = null },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showAssetDialog) {
        WindowDialog(
            show = true,
            title = "选择资产账户",
            onDismissRequest = { showAssetDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                selectableAssets.forEach { acc ->
                    val selected = acc.id == editAssetId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MiuixTheme.colorScheme.primaryContainer
                                else MiuixTheme.colorScheme.surfaceContainerHigh
                            )
                            .clickable {
                                editAssetId = acc.id
                                showAssetDialog = false
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(acc.name.orEmpty(), fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                        if (acc.id != 0) {
                            Text(
                                String.format(Locale.CHINA, "¥%.2f", acc.amount),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showLedgerDialog) {
        WindowDialog(
            show = true,
            title = "选择账本",
            onDismissRequest = { showLedgerDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allLedgers.forEach { ledger ->
                    val selected = ledger.id == editLedgerId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MiuixTheme.colorScheme.primaryContainer
                                else MiuixTheme.colorScheme.surfaceContainerHigh
                            )
                            .clickable {
                                editLedgerId = ledger.id
                                showLedgerDialog = false
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(ledger.name.orEmpty(), fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiChatBottomInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onPickImage: () -> Unit,
    onVoiceDown: () -> Unit,
    onVoiceMove: (Boolean) -> Unit,
    onVoiceUp: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startY = down.position.y
                        var canceled = false
                        onVoiceDown()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                onVoiceUp(canceled)
                                break
                            }
                            val nextCancel = (startY - change.position.y) > 200f
                            if (nextCancel != canceled) {
                                canceled = nextCancel
                                onVoiceMove(canceled)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Mic,
                contentDescription = "按住说话",
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onPickImage),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.MiuixImageIcon,
                contentDescription = "选择图片",
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }

        MiuixOs4TextField(
            value = text,
            onValueChange = onTextChange,
            label = "输入记账或提问...",
            singleLine = true,
            modifier = Modifier.weight(1f)
        )

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary)
                .clickable(onClick = onSend),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Send,
                contentDescription = "发送",
                tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun resolveAssetName(assets: List<AssetAccount>, assetId: Int): String {
    if (assetId == 0) return "不关联资产"
    return assets.firstOrNull { it.id == assetId }?.name ?: "不关联资产"
}

@Composable
private fun AiVoiceListeningSheet(
    partialText: String,
    speechLevel: Float,
    isSpeechEnded: Boolean,
    onCancel: () -> Unit,
    onStop: () -> Unit
) {
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel
            )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(sheetShape)
                .background(MiuixTheme.colorScheme.background)
                .border(
                    width = 0.5.dp,
                    color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.4f),
                    shape = sheetShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.18f))
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
            Text(
                text = "AI 语音记账",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
            VoiceListeningOrb(level = speechLevel)
            androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
            Text(
                text = if (isSpeechEnded) "正在整理你说的话…" else "正在聆听…",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (partialText.isBlank()) {
                    Text(
                        text = "例如：午饭 32 块，微信支付",
                        fontSize = 15.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    Text(
                        text = partialText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        lineHeight = 24.sp
                    )
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "说完了",
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
        }
    }
}
