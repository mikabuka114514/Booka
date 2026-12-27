package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.example.budgetapp.util.MotionPolicy
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.LedgerEntity
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.budgetapp.R
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.miuix.assets.AssetsTabState
import com.example.budgetapp.miuix.assets.MiuixAssetsPage
import com.example.budgetapp.miuix.budget.MiuixBudgetPage
import com.example.budgetapp.miuix.details.DetailsTabState
import com.example.budgetapp.miuix.details.MiuixDetailsPage
import com.example.budgetapp.miuix.record.MiuixRecordTabScreen
import com.example.budgetapp.miuix.record.MiuixRecordTabState
import com.example.budgetapp.miuix.record.QuickRecordSheet
import com.example.budgetapp.miuix.stats.MiuixStatsPage
import com.example.budgetapp.miuix.stats.StatsTabState
import com.example.budgetapp.ui.AiChatDialogActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.QuickAddButtonPlacement
import com.example.budgetapp.util.RecordEntryGesturePrefs
import com.example.budgetapp.util.ReleaseHighlightsManager
import com.example.budgetapp.util.UpdateAutoCheck
import com.example.budgetapp.util.UpdateChecker
import com.example.budgetapp.util.UpgradeHighlightResult
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TabSlideEasing = CubicBezierEasing(0.20f, 0.90f, 0.22f, 1.0f)

class MiuixMainShellController private constructor(
    initialTabId: Int,
    initialShowBudget: Boolean,
    initialShowAssets: Boolean,
    initialShowDetails: Boolean
) {
    internal var currentTabId by mutableIntStateOf(initialTabId)
    internal var showBudget by mutableStateOf(initialShowBudget)
    internal var showAssets by mutableStateOf(initialShowAssets)
    internal var showDetails by mutableStateOf(initialShowDetails)
    internal var refreshTick by mutableIntStateOf(0)

    fun getCurrentTabId(): Int = currentTabId

    fun selectTab(destId: Int) {
        if (destId != currentTabId) {
            currentTabId = destId
        }
    }

    fun refreshFromPrefs(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val config = AssistantConfig(context)
        val nextBudget = safeBoolean(prefs, "is_budget_enabled", false)
        val nextAssets = config.isAssetsEnabled
        val nextDetails = config.isDetailsEnabled
        showBudget = nextBudget
        showAssets = nextAssets
        showDetails = nextDetails
        if ((currentTabId == R.id.nav_budget && !nextBudget) ||
            (currentTabId == R.id.nav_assets && !nextAssets) ||
            (currentTabId == R.id.nav_details && !nextDetails)
        ) {
            currentTabId = R.id.nav_record
        }
        refreshTick++
    }

    companion object {
        private fun safeBoolean(prefs: SharedPreferences, key: String, def: Boolean): Boolean {
            return try {
                prefs.getBoolean(key, def)
            } catch (_: ClassCastException) {
                runCatching { prefs.getString(key, def.toString())?.toBoolean() ?: def }.getOrDefault(def)
            }
        }

        @JvmStatic
        fun attach(
            activity: AppCompatActivity,
            viewModel: FinanceViewModel,
            initialTabId: Int
        ): MiuixMainShellController {
            val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val config = AssistantConfig(activity)
            val showBudget = safeBoolean(prefs, "is_budget_enabled", false)
            val showAssets = config.isAssetsEnabled
            val showDetails = config.isDetailsEnabled
            val resolvedInitial = when (initialTabId) {
                R.id.nav_budget -> if (showBudget) initialTabId else R.id.nav_record
                R.id.nav_assets -> if (showAssets) initialTabId else R.id.nav_record
                R.id.nav_details -> if (showDetails) initialTabId else R.id.nav_record
                else -> initialTabId
            }
            val controller = MiuixMainShellController(
                initialTabId = resolvedInitial,
                initialShowBudget = showBudget,
                initialShowAssets = showAssets,
                initialShowDetails = showDetails
            )
            val composeView = ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    MiuixMainShell(
                        viewModel = viewModel,
                        controller = controller
                    )
                }
            }
            activity.setContentView(composeView)
            return controller
        }
    }
}

private fun tabOrderIndex(destId: Int): Int = when (destId) {
    R.id.nav_record -> 0
    R.id.nav_budget -> 1
    R.id.nav_assets -> 2
    R.id.nav_details -> 3
    R.id.nav_stats -> 4
    else -> 0
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiuixMainShell(
    viewModel: FinanceViewModel,
    controller: MiuixMainShellController
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val quickAddPlacement = remember { QuickAddButtonPlacement.get(context) }
    val quickAddAnchor = rememberGlassPopupAnchor()
    val useAnchoredQuickRecord = quickAddPlacement != QuickAddButtonPlacement.TOP_BAR

    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val multiLedgerEnabled by viewModel.multiLedgerEnabled.observeAsState(false)
    val activeLedgerId by viewModel.activeLedgerId.observeAsState(LedgerManager.DEFAULT_LEDGER_ID)

    val recordLabel = remember(multiLedgerEnabled, activeLedgerId, allLedgers) {
        LedgerManager.resolveRecordTabLabel(
            multiLedgerEnabled == true,
            activeLedgerId ?: LedgerManager.DEFAULT_LEDGER_ID,
            allLedgers.orEmpty()
        )
    }

    val visibleTabs = remember(controller.showBudget, controller.showAssets, controller.showDetails, recordLabel) {
        MiuixFloatingNavController.buildTabs(
            showBudget = controller.showBudget,
            showAssets = controller.showAssets,
            showDetails = controller.showDetails,
            recordLabel = recordLabel
        )
    }

    val recordState = remember { MiuixRecordTabState(context) }
    val quickAddOnClick: () -> Unit = {
        HapticUtils.tap(hostView)
        val initialDate = if (controller.currentTabId == R.id.nav_record) {
            recordState.dateSelection.date
        } else {
            java.time.LocalDate.now()
        }
        // 走页内 QuickRecordSheet（GlassTransformPopup）原位无缝展开，而不是跨 Activity 窗口平移跳转
        recordState.openQuickRecord(initialDate)
    }
    val quickAddOnLongClick: () -> Unit = {
        when (RecordEntryGesturePrefs.get(context)) {
            RecordEntryGesturePrefs.ACTION_AI_CHAT -> {
                HapticUtils.longPress(hostView)
                if (AiConfig.load(context).isEnabledAndReady) {
                    AiChatDialogActivity.launch(context)
                } else {
                    MiuixToastHelper.showShort(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
                }
            }
            RecordEntryGesturePrefs.ACTION_TEMPLATE -> {
                HapticUtils.longPress(hostView)
                MiuixEntryTemplateManagerActivity.start(context)
            }
            else -> {
                HapticUtils.longPress(hostView)
                MiuixVoiceBookkeepingActivity.start(context)
            }
        }
    }
    val assetsState = remember { AssetsTabState() }
    val detailsState = remember {
        val initialMode = context.getSharedPreferences("details_prefs", Context.MODE_PRIVATE)
            .getInt("time_mode", 1)
        DetailsTabState(initialMode)
    }
    val statsState = remember {
        val initialMode = context.getSharedPreferences("stats_prefs", Context.MODE_PRIVATE)
            .getInt("stats_time_mode", 2).coerceIn(0, 2)
        StatsTabState(initialMode = initialMode)
    }
    val topBarPeerStates = remember(recordState, assetsState, detailsState) {
        MiuixTopBarPeerStates(
            recordState = recordState,
            assetsState = assetsState,
            detailsState = detailsState,
            openRecordTab = { controller.selectTab(R.id.nav_record) }
        )
    }
    var showLedgerSwitcher by remember { mutableStateOf(false) }
    val stateHolder = rememberSaveableStateHolder()

    var navHeightPx by remember { mutableIntStateOf(0) }
    val navInset = WindowInsets.navigationBars.getBottom(density)
    val bottomClearance = with(density) {
        if (navHeightPx > 0) navHeightPx.toDp() + 8.dp else navInset.toDp() + 92.dp
    }

    val currentVersionName = remember { UpdateChecker.localVersionName(context) }
    // 升级后首次进入首页：优先内置/缓存亮点；缺失时异步从 GitHub Releases 获取（首次安装只记录、不弹窗）。
    val upgradeResolution = remember {
        ReleaseHighlightsManager.resolveUpgradeOnLaunch(context, currentVersionName)
    }
    var pendingReleaseHighlight by remember {
        mutableStateOf((upgradeResolution as? UpgradeHighlightResult.Available)?.highlight)
    }
    var pendingUpgradeFetchVersion by remember {
        mutableStateOf((upgradeResolution as? UpgradeHighlightResult.NeedsFetch)?.version)
    }
    var autoCheckResult by remember { mutableStateOf<UpdateChecker.Result?>(null) }
    var showAutoCheckDialog by remember { mutableStateOf(false) }
    var pendingAutoCheckDialog by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(pendingUpgradeFetchVersion) {
        val version = pendingUpgradeFetchVersion ?: return@LaunchedEffect
        val details = try {
            UpdateChecker.fetchReleaseDetails(version)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
        pendingUpgradeFetchVersion = null
        if (details != null) {
            val highlight = ReleaseHighlightsManager.cacheFromReleaseDetails(context, details)
            if (highlight != null) pendingReleaseHighlight = highlight
        }
    }

    // 升级亮点弹窗关闭或远程拉取结束后，再展示延后的自动更新提示。
    LaunchedEffect(pendingAutoCheckDialog, pendingReleaseHighlight, pendingUpgradeFetchVersion) {
        if (
            pendingAutoCheckDialog &&
            pendingReleaseHighlight == null &&
            pendingUpgradeFetchVersion == null
        ) {
            pendingAutoCheckDialog = false
            showAutoCheckDialog = true
        }
    }

    var hasAutoCheckedInSession by remember { mutableStateOf(false) }

    LaunchedEffect(lifecycleOwner, context) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // 开启「自动检测更新」后，每次启动应用只检查一次，避免从子页面返回主界面时重复弹窗。
            if (!hasAutoCheckedInSession && UpdateAutoCheck.isEnabled(context)) {
                hasAutoCheckedInSession = true
                val result = try {
                    if (currentVersionName.isBlank()) null else UpdateChecker.check(currentVersionName)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                if (result is UpdateChecker.Result.UpdateAvailable) {
                    autoCheckResult = result
                    if (pendingReleaseHighlight == null && pendingUpgradeFetchVersion == null) {
                        showAutoCheckDialog = true
                    } else {
                        pendingAutoCheckDialog = true
                    }
                }
            }
            awaitCancellation()
        }
    }

    BudgetMiuixTheme {
        BackHandler(enabled = controller.currentTabId == R.id.nav_budget) {
            controller.selectTab(R.id.nav_record)
        }
        val bgColor = MiuixTheme.colorScheme.background
        val rootBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)
        val launchContext = LocalContext.current
        val launchDurationMs = MotionPolicy.durationOrZero(launchContext, 340)
        val launchNavDurationMs = MotionPolicy.durationOrZero(launchContext, 280)
        val launchOffsetPx = with(LocalDensity.current) { 18.dp.toPx() }
        val launchNavOffsetPx = with(LocalDensity.current) { 14.dp.toPx() }
        var hasEntered by remember { mutableStateOf(launchDurationMs == 0) }
        LaunchedEffect(Unit) {
            if (!hasEntered) hasEntered = true
        }
        val contentAlpha by animateFloatAsState(
            targetValue = if (hasEntered) 1f else 0f,
            animationSpec = tween(durationMillis = MotionPolicy.durationOrZero(launchContext, 280)),
            label = "launch_content_alpha"
        )
        val contentProgress by animateFloatAsState(
            targetValue = if (hasEntered) 1f else 0f,
            animationSpec = tween(durationMillis = launchDurationMs, easing = TabSlideEasing),
            label = "launch_content_offset"
        )
        val navAlpha by animateFloatAsState(
            targetValue = if (hasEntered) 1f else 0f,
            animationSpec = tween(
                durationMillis = launchNavDurationMs,
                delayMillis = if (launchNavDurationMs == 0) 0 else 60
            ),
            label = "launch_nav_alpha"
        )
        val navProgress by animateFloatAsState(
            targetValue = if (hasEntered) 1f else 0f,
            animationSpec = tween(
                durationMillis = launchNavDurationMs,
                delayMillis = if (launchNavDurationMs == 0) 0 else 60,
                easing = TabSlideEasing
            ),
            label = "launch_nav_offset"
        )

        CompositionLocalProvider(
            LocalMiuixBackdrop provides rootBackdrop,
            LocalMiuixInRootScaffold provides true
        ) {
            Scaffold(containerColor = bgColor) { _ ->
                Box(modifier = Modifier.fillMaxSize()) {
                val layerBackdropHostView = LocalView.current
                DisposableEffect(layerBackdropHostView) {
                    CardSourceBounds.markBlurHost(layerBackdropHostView)
                    onDispose { }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = contentAlpha
                            translationY = (1f - contentProgress) * launchOffsetPx
                        }
                        .layerBackdrop(rootBackdrop)
                        .background(bgColor)
                ) {
                    val tabContext = LocalContext.current
                    val tabFadeMs = MotionPolicy.durationOrZero(tabContext, MotionPolicy.TOP_LEVEL_TAB_FADE_MS)
                    CompositionLocalProvider(LocalMiuixTopBarPeerStates provides topBarPeerStates) {
                    AnimatedContent(
                        targetState = controller.currentTabId,
                        transitionSpec = {
                            if (tabFadeMs == 0) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                fadeIn(animationSpec = tween(tabFadeMs)) togetherWith
                                    fadeOut(animationSpec = tween(tabFadeMs))
                            }
                        },
                        label = "main_tab_transition"
                    ) { tabId ->
                        stateHolder.SaveableStateProvider(key = tabId) {
                            when (tabId) {
                                R.id.nav_budget -> MiuixBudgetPage(
                                    viewModel = viewModel,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_assets -> MiuixAssetsPage(
                                    viewModel = viewModel,
                                    state = assetsState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_details -> MiuixDetailsPage(
                                    viewModel = viewModel,
                                    state = detailsState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_stats -> MiuixStatsPage(
                                    viewModel = viewModel,
                                    state = statsState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                else -> MiuixRecordTabScreen(
                                    viewModel = viewModel,
                                    state = recordState,
                                    bottomClearance = bottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                            }
                        }
                    }
                    }
                }

                if (showLedgerSwitcher && multiLedgerEnabled == true) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { showLedgerSwitcher = false }
                    )
                }

                AnimatedVisibility(
                    visible = showLedgerSwitcher && multiLedgerEnabled == true,
                    enter = fadeIn(tween(160)) + scaleIn(
                        initialScale = 0.90f,
                        animationSpec = tween(180),
                        transformOrigin = TransformOrigin(0.2f, 1f)
                    ),
                    exit = fadeOut(tween(120)) + scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(120),
                        transformOrigin = TransformOrigin(0.2f, 1f)
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, end = 20.dp, bottom = bottomClearance + 4.dp)
                ) {
                    val activeId = activeLedgerId ?: LedgerManager.DEFAULT_LEDGER_ID
                    val unarchivedLedgers = remember(allLedgers) {
                        allLedgers.orEmpty().filter { !it.isArchived }
                    }
                    LedgerQuickSwitcherPopup(
                        activeLedgerId = activeId,
                        ledgers = unarchivedLedgers,
                        onSelectLedger = { ledgerId ->
                            showLedgerSwitcher = false
                            viewModel.selectLedger(ledgerId)
                        },
                        onManageLedgers = {
                            showLedgerSwitcher = false
                            MiuixLedgerManagerActivity.start(context)
                        }
                    )
                }

                MiuixOs4FloatingNavBar(
                    tabs = visibleTabs,
                    selectedDestinationId = controller.currentTabId,
                    backdrop = rootBackdrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            alpha = navAlpha
                            translationY = (1f - navProgress) * launchNavOffsetPx
                        }
                        .onSizeChanged { navHeightPx = it.height },
                    onRecordLongPress = if (multiLedgerEnabled == true) {
                        {
                            showLedgerSwitcher = false
                            MiuixLedgerManagerActivity.start(context)
                        }
                    } else null,
                    onSelect = { destId ->
                        if (destId == R.id.nav_record
                            && controller.currentTabId == R.id.nav_record
                            && multiLedgerEnabled == true
                        ) {
                            showLedgerSwitcher = !showLedgerSwitcher
                        } else {
                            showLedgerSwitcher = false
                            controller.selectTab(destId)
                        }
                    },
                    trailingAction = if (quickAddPlacement == QuickAddButtonPlacement.DOCK_SIDE) {
                        {
                            MiuixDockQuickAddButton(
                                anchor = quickAddAnchor,
                                backdrop = rootBackdrop,
                                onClick = quickAddOnClick,
                                onLongClick = quickAddOnLongClick
                            )
                        }
                    } else null
                )

                QuickRecordSheet(
                    show = recordState.quickRecordShow,
                    viewModel = viewModel,
                    sessionKey = recordState.quickRecordSession,
                    initialDate = recordState.quickRecordInitialDate,
                    onDismiss = { recordState.dismissQuickRecord() },
                    anchor = if (useAnchoredQuickRecord) quickAddAnchor else null,
                    anchorContent = if (useAnchoredQuickRecord) {
                        {
                            MiuixSymbolIcon(
                                symbol = MiuixIcons.Symbol.Add,
                                contentDescription = null,
                                modifier = Modifier.size(MiuixTopBarActionIconSize),
                                tint = MiuixTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        null
                    }
                )
            }

            if (quickAddPlacement == QuickAddButtonPlacement.FLOATING) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    GlassFloatingActionButton(
                        onClick = quickAddOnClick,
                        modifier = Modifier
                            .padding(end = 18.dp, bottom = bottomClearance + 10.dp)
                            .glassPopupAnchor(
                                quickAddAnchor,
                                cornerRadius = GlassFloatingActionButtonDefaults.Size / 2,
                                floating = true
                            ),
                        backdrop = rootBackdrop
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .combinedClickable(
                                    onClickLabel = "记一笔",
                                    role = Role.Button,
                                    onClick = quickAddOnClick,
                                    onLongClickLabel = "快捷记一笔",
                                    onLongClick = quickAddOnLongClick
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            MiuixSymbolIcon(
                                symbol = MiuixIcons.Symbol.Add,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(MiuixTopBarActionIconSize)
                                    .glassPopupAnchorContent(quickAddAnchor),
                                tint = LocalContentColor.current
                            )
                        }
                    }
                }
            }

            // 弹窗必须放在 Scaffold 的内容 lambda 内：Miuix 的 OverlayDialog 依赖 Scaffold
            // 提供的 LocalRootDialogStates / LocalDialogStates 与 MiuixPopupHost 才能渲染。
            // 放到 Scaffold 外层会写进没有宿主消费的默认列表，弹窗永远不显示。
            ReleaseHighlightsDialog(
                show = pendingReleaseHighlight != null,
                highlight = pendingReleaseHighlight,
                onDismiss = { pendingReleaseHighlight = null }
            )
            UpdateResultDialog(
                show = showAutoCheckDialog,
                result = autoCheckResult,
                onDismiss = { showAutoCheckDialog = false },
                onOpenRelease = { url ->
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                        MiuixToastHelper.showShort(context, "无法打开浏览器")
                    }
                }
            )
            }
        }
    }
}

@Composable
private fun LedgerQuickSwitcherPopup(
    activeLedgerId: Long,
    ledgers: List<LedgerEntity>,
    onSelectLedger: (Long) -> Unit,
    onManageLedgers: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.widthIn(min = 168.dp, max = 232.dp),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(6.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            LedgerQuickSwitcherItem(
                label = "总账本",
                badge = "汇总",
                selected = activeLedgerId == LedgerManager.TOTAL_LEDGER_ID,
                onClick = { onSelectLedger(LedgerManager.TOTAL_LEDGER_ID) }
            )
            ledgers.forEach { ledger ->
                val badge = when {
                    ledger.isAaMode() -> "AA"
                    ledger.isDefault -> "默认"
                    else -> null
                }
                LedgerQuickSwitcherItem(
                    label = ledger.name.ifBlank { "未命名账本" },
                    badge = badge,
                    selected = activeLedgerId == ledger.id,
                    onClick = { onSelectLedger(ledger.id) }
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                color = colors.dividerLine.copy(alpha = 0.5f)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onManageLedgers)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = "管理账本…",
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun LedgerQuickSwitcherItem(
    label: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val bg = if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent
    val fg = if (selected) colors.primary else colors.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrEmpty()) {
            Text(
                text = badge,
                fontSize = 11.sp,
                color = if (selected) colors.primary else colors.onSurfaceVariantSummary
            )
        }
    }
}

/**
 * 底栏右侧「记一笔」圆形按钮：作为 GlassNavigationBar 的 trailingAction 使用 Miuix 官方 GlassIconButton，
 * 与底栏共用同一套玻璃材质、高度和弹出锚点（GlassTransformPopup 从按钮原位展开）。
 */
@Composable
private fun MiuixDockQuickAddButton(
    anchor: GlassPopupAnchor,
    backdrop: Backdrop?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    GlassIconButton(
        onClick = onClick,
        modifier = Modifier.glassPopupAnchor(
            anchor,
            cornerRadius = GlassNavigationBarDefaults.Height / 2,
            floating = true
        ),
        backdrop = backdrop,
        size = GlassNavigationBarDefaults.Height
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .combinedClickable(
                    onClickLabel = "记一笔",
                    role = Role.Button,
                    onClick = onClick,
                    onLongClickLabel = "快捷记一笔",
                    onLongClick = onLongClick
                ),
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Add,
                contentDescription = null,
                modifier = Modifier
                    .size(MiuixTopBarActionIconSize)
                    .glassPopupAnchorContent(anchor),
                tint = MiuixTheme.colorScheme.onSurface
            )
        }
    }
}
