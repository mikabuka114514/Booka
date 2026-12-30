package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.example.budgetapp.util.MotionPolicy
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import android.os.Build
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.design.BookaNativeCouiMenu
import com.example.budgetapp.design.HorizontalDivider
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.floatingactionbutton.Fab as CouiFab
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.menu.CouiMenuItem
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.example.budgetapp.ui.AiChatActivity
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
import com.example.budgetapp.design.Scaffold
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import com.example.budgetapp.design.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import com.example.budgetapp.design.LocalContentColor
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.events.LedgerChangeBus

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

    internal fun onLedgerChange() {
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
    val privacyMasked = AppLockPrivacyState.masked
    DisposableEffect(controller) {
        val listener = LedgerChangeBus.Listener { controller.onLedgerChange() }
        LedgerChangeBus.addListener(listener)
        onDispose { LedgerChangeBus.removeListener(listener) }
    }
    val quickAddPlacement = remember { QuickAddButtonPlacement.get(context) }
    // 页内记一笔从 + 按钮位置原样展开成整屏，这里记录按钮在窗口中的位置用于展开动画
    var quickAddBounds by remember { mutableStateOf<Rect?>(null) }
    val useFullscreenQuickRecord = quickAddPlacement != QuickAddButtonPlacement.TOP_BAR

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
    val quickAddOnClick: () -> Unit = remember(hostView, controller, recordState) {
        {
            HapticUtils.tap(hostView)
            val initialDate = if (controller.currentTabId == R.id.nav_record) {
                recordState.dateSelection.date
            } else {
                java.time.LocalDate.now()
            }
            // 走页内 QuickRecordSheet 原位展开成整屏，而不是跨 Activity 窗口平移跳转
            recordState.openQuickRecord(initialDate)
        }
    }
    val quickAddOnLongClick: () -> Unit = remember(context, hostView) {
        {
            when (RecordEntryGesturePrefs.get(context)) {
                RecordEntryGesturePrefs.ACTION_AI_CHAT -> {
                    HapticUtils.longPress(hostView)
                    if (AiConfig.load(context).isEnabledAndReady) {
                        AiChatActivity.startFromBounds(context, null)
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
    var navBarBounds by remember { mutableStateOf(Rect.Zero) }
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

    BudgetMiuixTheme(isolateMenuBackdrop = false) {
        BackHandler(enabled = controller.currentTabId == R.id.nav_budget) {
            controller.selectTab(R.id.nav_record)
        }
        val bgColor = MiuixTheme.colorScheme.background
        val isCoui = MiuixTheme.isCoui
        val rootBackdrop = if (isCoui) null else rememberMiuixBackdrop(backgroundColor = bgColor)
        val couiBodyBackdrop = if (isCoui) rememberCouiBackdrop() else null

        CompositionLocalProvider(
            LocalMiuixBackdrop provides rootBackdrop,
            LocalMiuixInRootScaffold provides true
        ) {
            val shellContent: @Composable () -> Unit = {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // 宽屏（平板横屏/桌面窗口）：Miuix 使用官方 GlassNavigationRail 侧栏；COUI 统一使用 COUI 底栏，避免混入 Miuix 侧栏。
                val wideLayout = isMiuixWideLayout(maxWidth, maxHeight) && !isCoui
                val expandRail = maxWidth >= MiuixWideRailExpandBreakpoint
                val railState = if (!isCoui) {
                    val state = rememberGlassNavigationRailState(initialExpanded = expandRail)
                    var previousExpandRail by rememberSaveable { mutableStateOf(expandRail) }
                    LaunchedEffect(expandRail) {
                        // 仅在跨过宽度断点时覆盖用户手动展开/收起的选择
                        if (previousExpandRail != expandRail) {
                            state.expanded = expandRail
                            previousExpandRail = expandRail
                        }
                    }
                    state
                } else null
                val tabBottomClearance = if (wideLayout) {
                    with(density) { navInset.toDp() + 24.dp }
                } else {
                    bottomClearance
                }
                val layerBackdropHostView = LocalView.current
                DisposableEffect(layerBackdropHostView) {
                    CardSourceBounds.markBlurHost(layerBackdropHostView)
                    onDispose { }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (couiBodyBackdrop != null) Modifier.couiBackdrop(couiBodyBackdrop) else Modifier)
                        .miuixLayerBackdrop(rootBackdrop)
                        .background(bgColor)
                        .then(if (privacyMasked) Modifier.blur(18.dp) else Modifier)
                        .then(
                            if (wideLayout && railState != null) {
                                Modifier.windowInsetsPadding(MiuixRailStartInsets(railState))
                            } else {
                                Modifier
                            }
                        )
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
                                    bottomClearance = tabBottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_assets -> MiuixAssetsPage(
                                    viewModel = viewModel,
                                    state = assetsState,
                                    bottomClearance = tabBottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_details -> MiuixDetailsPage(
                                    viewModel = viewModel,
                                    state = detailsState,
                                    bottomClearance = tabBottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                R.id.nav_stats -> MiuixStatsPage(
                                    viewModel = viewModel,
                                    state = statsState,
                                    bottomClearance = tabBottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                                else -> MiuixRecordTabScreen(
                                    viewModel = viewModel,
                                    state = recordState,
                                    bottomClearance = tabBottomClearance,
                                    refreshTick = controller.refreshTick
                                )
                            }
                        }
                    }
                    }
                }

                val activeLedgerIdResolved = activeLedgerId ?: LedgerManager.DEFAULT_LEDGER_ID
                val unarchivedLedgers = remember(allLedgers) {
                    allLedgers.orEmpty().filter { !it.isArchived }
                }
                MiuixLedgerSwitcherMenu(
                    show = showLedgerSwitcher && multiLedgerEnabled == true,
                    onDismissRequest = { showLedgerSwitcher = false },
                    anchorBounds = navBarBounds,
                    activeLedgerId = activeLedgerIdResolved,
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

                if (!wideLayout) {
                MiuixOs4FloatingNavBar(
                    tabs = visibleTabs,
                    selectedDestinationId = controller.currentTabId,
                    backdrop = rootBackdrop,
                    couiBackdrop = couiBodyBackdrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onGloballyPositioned { navBarBounds = it.boundsInWindow() }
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
                                backdrop = rootBackdrop,
                                onClick = quickAddOnClick,
                                onLongClick = quickAddOnLongClick,
                                onBounds = { quickAddBounds = it }
                            )
                        }
                    } else null,
                    couiTrailingOnClick = if (quickAddPlacement == QuickAddButtonPlacement.DOCK_SIDE) quickAddOnClick else null,
                    couiTrailingOnLongClick = if (quickAddPlacement == QuickAddButtonPlacement.DOCK_SIDE) quickAddOnLongClick else null,
                    couiTrailingOnBounds = if (quickAddPlacement == QuickAddButtonPlacement.DOCK_SIDE) {
                        { quickAddBounds = it }
                    } else null
                )
                }

            if (wideLayout && railState != null) {
                // 宽屏侧栏：沿用同一套手绘描边导航图标；折叠为顶部胶囊，展开为起始侧栏并让正文避让
                val railItems = remember(visibleTabs) {
                    visibleTabs.map { tab -> GlassNavigationItem(icon = tab.icon, label = tab.label) }
                }
                val selectedRailIndex = visibleTabs
                    .indexOfFirst { it.destinationId == controller.currentTabId }
                    .coerceAtLeast(0)
                GlassNavigationRail(
                    items = railItems,
                    selectedIndex = selectedRailIndex,
                    onSelect = { index ->
                        val target = visibleTabs.getOrNull(index) ?: return@GlassNavigationRail
                        HapticUtils.tap(hostView, HapticUtils.Scope.NAV_BAR)
                        if (target.destinationId == R.id.nav_record &&
                            controller.currentTabId == R.id.nav_record &&
                            multiLedgerEnabled == true
                        ) {
                            showLedgerSwitcher = !showLedgerSwitcher
                        } else {
                            showLedgerSwitcher = false
                            controller.selectTab(target.destinationId)
                        }
                    },
                    backdrop = rootBackdrop,
                    state = railState,
                    modifier = Modifier.fillMaxSize(),
                    expandContentDescription = "展开侧栏",
                    collapseContentDescription = "收起侧栏"
                )
            }

            if (quickAddPlacement == QuickAddButtonPlacement.FLOATING ||
                (wideLayout && quickAddPlacement == QuickAddButtonPlacement.DOCK_SIDE)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    if (MiuixTheme.isCoui) {
                        val fabRenderer = remember(couiBodyBackdrop) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && couiBodyBackdrop != null) {
                                runCatching { CouiFloatingRenderer.standalone() }.getOrNull()
                            } else {
                                null
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                            couiBodyBackdrop != null &&
                            fabRenderer != null
                        ) {
                            CouiFab(
                                modifier = Modifier
                                    .padding(end = 18.dp, bottom = tabBottomClearance + 10.dp)
                                    .onGloballyPositioned { quickAddBounds = it.boundsInWindow() }
                                    .miuixLongPressAction(
                                        onClickLabel = "记一笔",
                                        onLongClickLabel = "快捷记一笔",
                                        onLongClick = quickAddOnLongClick
                                    ),
                                backdrop = couiBodyBackdrop,
                                renderer = fabRenderer,
                                onClick = quickAddOnClick
                            ) {
                                CouiIcon(
                                    modifier = Modifier.size(MiuixTopBarActionIconSize),
                                    imageVector = CouiIcons.Filled.Add,
                                    contentDescription = "记一笔"
                                )
                            }
                        } else {
                            CouiButton(
                                modifier = Modifier
                                    .padding(end = 18.dp, bottom = tabBottomClearance + 10.dp)
                                    .size(56.dp)
                                    .miuixLongPressAction(
                                        onClickLabel = "记一笔",
                                        onLongClickLabel = "快捷记一笔",
                                        onLongClick = quickAddOnLongClick
                                    )
                                    .onGloballyPositioned { quickAddBounds = it.boundsInWindow() },
                                onClick = quickAddOnClick,
                                style = CouiButtonStyle.Primary,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                CouiIcon(
                                    modifier = Modifier.size(MiuixTopBarActionIconSize),
                                    imageVector = CouiIcons.Filled.Add,
                                    contentDescription = "记一笔"
                                )
                            }
                        }
                    } else {
                    GlassFloatingActionButton(
                        onClick = quickAddOnClick,
                        modifier = Modifier
                            .padding(end = 18.dp, bottom = tabBottomClearance + 10.dp)
                            .onGloballyPositioned { quickAddBounds = it.boundsInWindow() }
                            .miuixLongPressAction(
                                onClickLabel = "记一笔",
                                onLongClickLabel = "快捷记一笔",
                                onLongClick = quickAddOnLongClick
                            ),
                        backdrop = rootBackdrop
                    ) {
                        MiuixSymbolIcon(
                            symbol = MiuixIcons.Symbol.Add,
                            contentDescription = null,
                            modifier = Modifier.size(MiuixTopBarActionIconSize),
                            tint = LocalContentColor.current
                        )
                    }
                    }
                }
            }

            QuickRecordSheet(
                show = recordState.quickRecordShow,
                viewModel = viewModel,
                sessionKey = recordState.quickRecordSession,
                initialDate = recordState.quickRecordInitialDate,
                onDismiss = { recordState.dismissQuickRecord() },
                fullscreen = useFullscreenQuickRecord,
                anchorBounds = quickAddBounds
            )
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
            if (privacyMasked) {
                AppLockPrivacyOverlay(modifier = Modifier.fillMaxSize())
            }
            }
            // COUI 弹窗与面板均走独立窗口与 ProvideCouiMenuBackdrop，不依赖外层 Miuix Scaffold，
            // 跳过空栏位 CouiScaffold 以避免与主壳/Tab 内层叠加多余容器与潜在录制层。
            if (isCoui) {
                Box(modifier = Modifier.fillMaxSize().background(bgColor)) {
                    shellContent()
                }
            } else {
                Scaffold(containerColor = bgColor) { _ ->
                    shellContent()
                }
            }
        }
    }
}

/** 多账本快捷切换菜单：锚定底栏的 Miuix 官方 GlassPopup，替代原先手写 AnimatedVisibility 卡片弹窗。 */
@Composable
private fun BoxScope.MiuixLedgerSwitcherMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect,
    activeLedgerId: Long,
    ledgers: List<LedgerEntity>,
    onSelectLedger: (Long) -> Unit,
    onManageLedgers: () -> Unit
) {
if (MiuixTheme.isCoui) {
        val manageKey = Long.MIN_VALUE
        val menuItems = remember(activeLedgerId, ledgers) {
            buildList {
                add(
                    CouiMenuItem(
                        value = LedgerManager.TOTAL_LEDGER_ID,
                        text = "总账本（汇总）",
                        selected = activeLedgerId == LedgerManager.TOTAL_LEDGER_ID
                    )
                )
                ledgers.forEach { ledger ->
                    val badge = when {
                        ledger.isAaMode() -> " (AA)"
                        ledger.isDefault -> " (默认)"
                        else -> ""
                    }
                    add(
                        CouiMenuItem(
                            value = ledger.id,
                            text = "${ledger.name.ifBlank { "未命名账本" }}$badge",
                            selected = activeLedgerId == ledger.id
                        )
                    )
                }
                add(
                    CouiMenuItem(
                        value = manageKey,
                        text = "管理账本…",
                        dividerBefore = true
                    )
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 84.dp)
        ) {
            BookaNativeCouiMenu(
                expanded = show,
                onDismissRequest = onDismissRequest,
                items = menuItems,
                modifier = Modifier.heightIn(max = 420.dp),
                showSelectionCheckmark = true,
                onItemClick = { clicked ->
                    if (clicked.value == manageKey) {
                        onManageLedgers()
                    } else {
                        onSelectLedger(clicked.value)
                    }
                }
            )
        }
        return
    }
    GlassPopup(
        show = show,
        onDismissRequest = onDismissRequest,
        anchorBounds = anchorBounds,
        backdrop = LocalMiuixBackdrop.current,
        sizing = GlassPopupSizing(minWidth = 200.dp, maxWidth = 300.dp, maxHeight = 420.dp),
        horizontalAlignment = Alignment.Start
    ) {
        GlassPopupItem(
            text = "总账本",
            summary = "汇总",
            selected = activeLedgerId == LedgerManager.TOTAL_LEDGER_ID,
            onClick = { onSelectLedger(LedgerManager.TOTAL_LEDGER_ID) }
        )
        ledgers.forEach { ledger ->
            val badge = when {
                ledger.isAaMode() -> "AA"
                ledger.isDefault -> "默认"
                else -> null
            }
            GlassPopupItem(
                text = ledger.name.ifBlank { "未命名账本" },
                summary = badge,
                selected = activeLedgerId == ledger.id,
                onClick = { onSelectLedger(ledger.id) }
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(
                horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                vertical = GlassPopupDefaults.DividerPaddingVertical
            ),
            color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f)
        )
        GlassPopupItem(
            text = "管理账本…",
            onClick = onManageLedgers
        )
    }
}

/**
 * 底栏右侧「记一笔」圆形按钮：作为 GlassNavigationBar 的 trailingAction 使用 Miuix 官方 GlassIconButton，
 * 与底栏共用同一套玻璃材质与高度；[onBounds] 上报按钮窗口位置，供页内记一笔展开动画从按钮原位展开。
 * 长按只在 Initial 阶段旁路监听，普通点击与按压缩放/高亮继续由官方组件负责。
 */
@Composable
private fun MiuixDockQuickAddButton(
    backdrop: Backdrop?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onBounds: (Rect) -> Unit
) {
    GlassIconButton(
        onClick = onClick,
        modifier = Modifier
            .onGloballyPositioned { onBounds(it.boundsInWindow()) }
            .miuixLongPressAction(
                onClickLabel = "记一笔",
                onLongClickLabel = "快捷记一笔",
                onLongClick = onLongClick
            ),
        backdrop = backdrop,
        size = GlassNavigationBarDefaults.Height
    ) {
        MiuixSymbolIcon(
            symbol = MiuixIcons.Symbol.Add,
            contentDescription = null,
            modifier = Modifier.size(MiuixTopBarActionIconSize),
            tint = MiuixTheme.colorScheme.onSurface
        )
    }
}

