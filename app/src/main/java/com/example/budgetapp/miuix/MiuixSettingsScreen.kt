package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role
import com.itos.coui.effect.couiButtonFeedback
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Scaffold as CouiScaffold
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import com.itos.coui.topappbar.TopAppBar as CouiTopAppBar
import com.itos.coui.topappbar.TopAppBarButton as CouiTopAppBarButton
import com.itos.coui.topappbar.TopAppBarSearch as CouiTopAppBarSearch
import com.itos.coui.topappbar.TopAppBarSearchButton as CouiTopAppBarSearchButton
import com.itos.coui.topappbar.rememberCouiTopAppBarSearchState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AccountsSync
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.AiScan
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.icon.symbol.BatteryPowerSavingMode
import top.yukonga.miuix.kmp.icon.symbol.Currency
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HapticIntensity
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.InfoFill
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Log1
import top.yukonga.miuix.kmp.icon.symbol.MoreSettings
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.NotificationReminders
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.NotificationsStatusBar
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Security1
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.SimilarFilter
import top.yukonga.miuix.kmp.icon.symbol.SuperXiaoai
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.ToggleControlShortcut
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.icon.symbol.WorldClock
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.pack.FeaturePackScreen
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.MotionPolicy
import com.example.budgetapp.util.ReleaseHighlightRules
import com.example.budgetapp.util.ReleaseHighlightsManager
import com.example.budgetapp.util.ShizukuManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.util.UpdateChecker
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.design.BasicComponent
import com.example.budgetapp.design.BookaGroupEdge
import com.example.budgetapp.design.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import com.example.budgetapp.miuix.MiuixArrowPreference as ArrowPreference
import com.example.budgetapp.design.SwitchPreference

interface MiuixSettingsCallbacks {
    fun onBackupAction(actionKey: String)
}

object MiuixSettingsEntry {
    const val EXTRA_ROUTE = "miuix_settings_route"
    const val ROUTE_RECORD_MANAGEMENT = "record_management"
    const val ROUTE_BUDGET_MANAGEMENT = "budget_management"
    const val ROUTE_AUTO_ASSET = "auto_asset"
    const val ROUTE_AUTO_RENEWAL = "auto_renewal"

    @JvmStatic
    fun attach(activity: ComponentActivity, callbacks: MiuixSettingsCallbacks) {
        val routeKey = activity.intent?.getStringExtra(EXTRA_ROUTE)
        val sourceBounds = CardSourceBounds.readFromIntent(activity.intent)
        activity.setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { activity.finish() }
            ) { controller ->
                MiuixSettingsScreen(
                    activity = activity,
                    onBack = { controller.dismiss() },
                    callbacks = callbacks,
                    initialRoute = routeFromKey(routeKey)
                )
            }
        }
    }

    /** 从对应功能模块直接打开某个设置子页，返回时直接回到来源页。 */
    @JvmStatic
    fun launch(context: Context, routeKey: String) {
        context.startActivity(
            Intent(context, com.example.budgetapp.ui.SettingsActivity::class.java)
                .putExtra(EXTRA_ROUTE, routeKey)
        )
    }

    private fun routeFromKey(key: String?): MiuixSettingsRoute = when (key) {
        ROUTE_RECORD_MANAGEMENT -> MiuixSettingsRoute.RecordManagement
        ROUTE_BUDGET_MANAGEMENT -> MiuixSettingsRoute.BudgetManagement
        ROUTE_AUTO_ASSET -> MiuixSettingsRoute.AutoAsset
        ROUTE_AUTO_RENEWAL -> MiuixSettingsRoute.AutoRenewal
        else -> MiuixSettingsRoute.Root
    }
}

@Composable
fun MiuixSettingsScreen(
    activity: ComponentActivity,
    onBack: () -> Unit,
    callbacks: MiuixSettingsCallbacks,
    initialRoute: MiuixSettingsRoute = MiuixSettingsRoute.Root
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var colorMode by remember { mutableIntStateOf(ThemeConfig.getMiuixColorMode(context)) }
    var hideOvertime by remember { mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context)) }
    var singleLineRemark by remember { mutableStateOf(ThemeConfig.isSingleLineRemarkEnabled(context)) }
    var rememberLastPayer by remember {
        mutableStateOf(com.example.budgetapp.util.PayerLabelMemory.isEnabled(context))
    }
    var hapticEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var hapticScopeVersion by remember { mutableIntStateOf(0) }
    val hapticScopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledHapticScopeCount = remember(hapticScopeVersion, hapticEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }
    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    var manualDedupEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.TransactionDedupEngine.isDedupEnabled(context))
    }
    var transferFeeSeparateDefault by remember {
        mutableStateOf(appPrefs.getBoolean("key_transfer_fee_separate_default", false))
    }
    var showReconciledBadge by remember {
        mutableStateOf(appPrefs.getBoolean("key_show_reconciled_badge", true))
    }
    val hostView = androidx.compose.ui.platform.LocalView.current
    var superIslandEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.SuperIslandNotifier.isEnabled(context))
    }
    var superIslandMode by remember {
        mutableStateOf(com.example.budgetapp.util.SuperIslandNotifier.getMode(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        superIslandEnabled = granted
        com.example.budgetapp.util.SuperIslandNotifier.setEnabled(context, granted)
    }

    val localOnlyMode = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
    val quickItems = remember { listOf("进入账单详情页", "直接进入记一笔", "直接进入AI记账助手") }
    var quickMode by remember {
        mutableIntStateOf(appPrefs.getInt("quick_record_mode", 0).coerceIn(0, quickItems.lastIndex))
    }

    var colorSource by remember { mutableIntStateOf(ThemeConfig.getMiuixColorSource(context)) }
    var paletteStyleIndex by remember { mutableIntStateOf(ThemeConfig.getMiuixPaletteStyleIndex(context)) }
    var searchExpanded by remember { mutableStateOf(false) }
    var couiSearchQuery by remember { mutableStateOf("") }
    var couiSearchFocusPending by remember { mutableStateOf(false) }
    var topBarHiddenIconCount by remember { mutableIntStateOf(TopBarIconPrefs.hiddenCount(context)) }
    // 设置页顶部「新版本新功能」卡片：汇总 v5.0.0（含）到当前版本更新日志里的新功能（release_highlights.json / 缓存），
    // 关闭后按「版本号 + 新功能内容」签名记住，下一次有新功能时签名变化自动重新出现。
    val whatsNewVersion = remember { UpdateChecker.localVersionName(context) }
    var whatsNewHighlights by remember(whatsNewVersion) {
        mutableStateOf(
            if (whatsNewVersion.isBlank()) emptyList()
            else ReleaseHighlightsManager.loadFromBaseline(
                context,
                SettingsWhatsNewStore.BASELINE_VERSION,
                whatsNewVersion
            )
        )
    }
    LaunchedEffect(whatsNewVersion, localOnlyMode) {
        if (localOnlyMode) return@LaunchedEffect
        val currentMissing = whatsNewHighlights.none {
            it.version == ReleaseHighlightRules.normalizeVersion(whatsNewVersion)
        }
        if (whatsNewVersion.isNotBlank() && currentMissing) {
            val details = try {
                UpdateChecker.fetchReleaseDetails(whatsNewVersion)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            if (details != null) {
                ReleaseHighlightsManager.cacheFromReleaseDetails(context, details)
                whatsNewHighlights = ReleaseHighlightsManager.loadFromBaseline(
                    context,
                    SettingsWhatsNewStore.BASELINE_VERSION,
                    whatsNewVersion
                )
            }
        }
    }
    val whatsNewAnnouncement = remember(whatsNewHighlights, whatsNewVersion) {
        SettingsWhatsNewStore.buildAnnouncement(whatsNewHighlights, whatsNewVersion)
    }
    val whatsNewInitialVisible = remember(whatsNewAnnouncement?.id) {
        whatsNewAnnouncement != null &&
            !SettingsWhatsNewStore.isDismissed(context, whatsNewAnnouncement.id)
    }
    var whatsNewVisible by remember(whatsNewAnnouncement?.id) { mutableStateOf(whatsNewInitialVisible) }
    var whatsNewItemPresent by remember(whatsNewAnnouncement?.id) { mutableStateOf(whatsNewInitialVisible) }
    val whatsNewExitMs = MotionPolicy.durationOrZero(context, 260)
    LaunchedEffect(whatsNewVisible) {
        if (!whatsNewVisible) {
            if (whatsNewExitMs > 0) delay(whatsNewExitMs.toLong())
            whatsNewItemPresent = false
        }
    }

    val refreshRootSummary: () -> Unit = {
        colorMode = ThemeConfig.getMiuixColorMode(context)
        colorSource = ThemeConfig.getMiuixColorSource(context)
        paletteStyleIndex = ThemeConfig.getMiuixPaletteStyleIndex(context)
        hapticEnabled = com.example.budgetapp.util.HapticUtils.isEnabled(context)
        topBarHiddenIconCount = TopBarIconPrefs.hiddenCount(context)
        hapticScopeVersion++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshRootSummary()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val darkModeLabel = ThemeConfig.MIUIX_DARK_MODE_LABELS.getOrElse(ThemeConfig.getMiuixDarkMode(context)) { "跟随系统" }
    val colorSourceLabel = ThemeConfig.MIUIX_COLOR_SOURCE_LABELS.getOrElse(colorSource) { "官方默认" }
    val paletteStyleLabel = ThemeConfig.MIUIX_PALETTE_STYLE_LABELS.getOrElse(paletteStyleIndex) { "CMF (OS4)" }
    val colorModeLabel = if (colorSource == ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT) {
        "$darkModeLabel · $colorSourceLabel"
    } else {
        "$darkModeLabel · $colorSourceLabel · $paletteStyleLabel"
    }
    val navState = rememberMiuixNavStackState<MiuixSettingsRoute>(initialRoute)
    val rootListState = rememberLazyListState()
    val rootCouiScrollBehavior = if (MiuixTheme.isCoui) {
        com.itos.coui.topappbar.CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(rootListState)
    } else null
    val financeViewModel = remember(activity) {
        ViewModelProvider(activity)[FinanceViewModel::class.java]
    }
    val cardSurfaceColor = MiuixTheme.colorScheme.surfaceContainer
    val topRowCorners = remember {
        NavTransitionCorners(
            topLeft = MiuixSubPageCardCornerRadius,
            topRight = MiuixSubPageCardCornerRadius,
            bottomRight = 0.dp,
            bottomLeft = 0.dp
        )
    }
    val middleRowCorners = remember {
        NavTransitionCorners(
            topLeft = 0.dp,
            topRight = 0.dp,
            bottomRight = 0.dp,
            bottomLeft = 0.dp
        )
    }
    val bottomRowCorners = remember {
        NavTransitionCorners(
            topLeft = 0.dp,
            topRight = 0.dp,
            bottomRight = MiuixSubPageCardCornerRadius,
            bottomLeft = MiuixSubPageCardCornerRadius
        )
    }
    val reducedMotion = MotionPolicy.isReducedMotion(context)
    val navTransition = if (reducedMotion) {
        NavTransitions.None
    } else {
        NavTransitions.MiuixDefault
    }

    CompositionLocalProvider(
        LocalMiuixSettingsNavigator provides { route -> navState.push(route) }
    ) {
        MiuixNavStackHost(
            state = navState,
            transition = navTransition,
            reducedMotion = reducedMotion,
            onPoppedToRoot = {
                refreshRootSummary()
            }
        ) { route ->
            val popPage: () -> Unit = {
                if (!navState.pop()) {
                    onBack()
                }
            }
            when (route) {
                MiuixSettingsRoute.Root -> {
                    val useCouiTopBarSearch = MiuixTheme.isCoui &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                    val topBarSearchRenderer = remember(useCouiTopBarSearch) {
                        if (useCouiTopBarSearch) {
                            runCatching { CouiFloatingRenderer.standalone() }.getOrNull()
                        } else null
                    }
                    val rootSettingsList: @Composable (PaddingValues, LazyListState, Boolean) -> Unit =
                        { paddingValues, listState, locked ->
                        val rootOverscroll = rememberBookaOverscrollEffect()
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = !locked,
                            overscrollEffect = rootOverscroll,
                            flingBehavior = rememberBookaScrollFlingBehavior(rootOverscroll),
                            modifier = Modifier
                                .fillMaxSize()
                                .consumeWindowInsets(paddingValues)
                                .focusProperties { canFocus = !locked }
                                .then(if (locked) Modifier.clearAndSetSemantics {} else Modifier),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = paddingValues.calculateTopPadding() + 10.dp,
                                bottom = paddingValues.calculateBottomPadding() + 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val announce = whatsNewAnnouncement
                            if (announce != null && whatsNewItemPresent) {
                                item(key = "settings_whats_new") {
                                    AnimatedVisibility(
                                        visible = whatsNewVisible,
                                        exit = shrinkVertically(
                                            animationSpec = tween(whatsNewExitMs),
                                            shrinkTowards = Alignment.Top
                                        ) + fadeOut(tween(if (whatsNewExitMs > 0) whatsNewExitMs / 2 else 0))
                                    ) {
                                        SettingsWhatsNewCard(
                                            announcement = announce,
                                            onOpenRoute = { target -> navState.push(target) },
                                            onOpenAllHighlights = {
                                                navState.push(MiuixSettingsRoute.ReleaseHighlights)
                                            },
                                            onDismiss = {
                                                SettingsWhatsNewStore.dismiss(context, announce.id)
                                                whatsNewVisible = false
                                            }
                                        )
                                    }
                                }
                            }
                            item {
                                SmallTitle(text = "外观与交互")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.ThemeSettings, corners = topRowCorners, containerColor = cardSurfaceColor),
                                        title = "主题设置",
                                        summary = colorModeLabel,
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Theme, Color(0xFF7B61FF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.ThemeSettings) },
                                        groupEdge = BookaGroupEdge.First
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.DefaultPage, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "应用默认页面设置",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.HomeScreen, Color(0xFF2F7BFF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.DefaultPage) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.TopBarIcons, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "顶栏图标",
                                        summary = if (topBarHiddenIconCount == 0) {
                                            "自定义顶栏按钮显示与顺序，可跨板块拖动"
                                        } else {
                                            "已收起 $topBarHiddenIconCount 个图标，点击自定义"
                                        },
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Tune, Color(0xFF5B6DF6)) },
                                        onClick = { navState.push(MiuixSettingsRoute.TopBarIcons) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.WidgetPicker, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "桌面小部件",
                                        summary = "一键将今日收支、预算等小部件添加到桌面",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Widget, Color(0xFF24B54B)) },
                                        onClick = { navState.push(MiuixSettingsRoute.WidgetPicker) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.FeatureCenter, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "效率工具箱",
                                        summary = "记账模板、批量编辑、报销单、关联与对账等",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Layers, Color(0xFFFF8F1F)) },
                                        onClick = { navState.push(MiuixSettingsRoute.FeatureCenter) }
                                    )
                                    ArrowPreference(
                                        title = "管理统计板块",
                                        summary = "自定义统计页展示的模块与顺序",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFF5B6DF6)) },
                                        onClick = {
                                            MiuixStatsSectionDialogHelper.show(context) { }
                                        }
                                    )
                                    GlassDropdownPreference(
                                        backdrop = LocalMiuixBackdrop.current,
                                        title = "快捷按钮设置",
                                        summary = quickItems[quickMode],
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ToggleControlShortcut, Color(0xFF2F7BFF)) },
                                        items = quickItems,
                                        selectedIndex = quickMode,
                                        onSelectedIndexChange = { idx ->
                                            HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                                            quickMode = idx
                                            appPrefs.edit().putInt("quick_record_mode", idx).apply()
                                            MiuixToastHelper.showShort(context, "已设置为: ${quickItems[idx]}")
                                        }
                                    )
                                    val fabItems = com.example.budgetapp.util.QuickAddButtonPlacement.labels
                                    var quickAddPlacement by remember {
                                        mutableIntStateOf(com.example.budgetapp.util.QuickAddButtonPlacement.get(context))
                                    }
                                    GlassDropdownPreference(
                                        backdrop = LocalMiuixBackdrop.current,
                                        title = "记账加号按钮位置",
                                        summary = fabItems[quickAddPlacement],
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.MoreSettings, Color(0xFF24B54B)) },
                                        items = fabItems,
                                        selectedIndex = quickAddPlacement,
                                        onSelectedIndexChange = { idx ->
                                            HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                                            quickAddPlacement = idx
                                            com.example.budgetapp.util.QuickAddButtonPlacement.set(context, idx)
                                            MiuixToastHelper.showShort(context, "已设置为: ${fabItems[idx]}（重启应用生效）")
                                        }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.HapticSettings, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "振动反馈",
                                        summary = if (hapticEnabled) {
                                            "已开启 $enabledHapticScopeCount/${hapticScopes.size} 项触感反馈"
                                        } else {
                                            "已关闭"
                                        },
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.HapticIntensity, Color(0xFF14B8A6)) },
                                        onClick = { navState.push(MiuixSettingsRoute.HapticSettings) }
                                    )
                                    SwitchPreference(
                                        title = "一键金额隐私遮罩",
                                        summary = "开启后五大主模块顶栏显示眼睛按钮，一键将金额隐藏为 ****",
                                        startAction = {
                                            SettingsIconBadge(
                                                if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) MiuixIcons.Symbol.Hide else MiuixIcons.Symbol.Show,
                                                Color(0xFF5B6DF6)
                                            )
                                        },
                                        checked = com.example.budgetapp.util.PrivacyMaskManager.featureEnabled,
                                        onCheckedChange = { checked ->
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            com.example.budgetapp.util.PrivacyMaskManager.setFeatureEnabled(context, checked)
                                            MiuixToastHelper.showShort(
                                                context,
                                                if (checked) "已启用顶栏金额隐私遮罩" else "已关闭金额隐私遮罩"
                                            )
                                        },
                                        groupEdge = BookaGroupEdge.Middle
                                    )
                                    SwitchPreference(
                                        title = "账单备注单行显示",
                                        summary = "账单列表长备注单行显示，超出省略",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notes, Color(0xFF6B7280)) },
                                        checked = singleLineRemark,
                                        onCheckedChange = { checked ->
                                            singleLineRemark = checked
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            ThemeConfig.setSingleLineRemarkEnabled(context, checked)
                                        },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }

                            item {
                                SmallTitle(text = "自动记账与提醒")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrack, corners = topRowCorners, containerColor = cardSurfaceColor),
                                        title = "自动记账",
                                        summary = "记账通道、识别与截图、附加功能与诊断",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Scan, Color(0xFF2F7BFF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AutoTrack) },
                                        groupEdge = BookaGroupEdge.First
                                    )
                                    SwitchPreference(
                                        title = "记账成功提醒",
                                        summary = "记账后弹出提醒通知",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notifications, Color(0xFFEF4444)) },
                                        checked = superIslandEnabled,
                                        onCheckedChange = { checked ->
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            val needsPermission = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                                && ContextCompat.checkSelfPermission(
                                                    context,
                                                    android.Manifest.permission.POST_NOTIFICATIONS
                                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                            if (checked && needsPermission) {
                                                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                superIslandEnabled = checked
                                                com.example.budgetapp.util.SuperIslandNotifier.setEnabled(context, checked)
                                            }
                                        }
                                    )
                                    if (superIslandEnabled) {
                                        val remindModes = listOf(
                                            com.example.budgetapp.util.SuperIslandNotifier.MODE_FLOATING to "弹出悬浮通知",
                                            com.example.budgetapp.util.SuperIslandNotifier.MODE_SUPER_ISLAND to "小米超级岛",
                                            com.example.budgetapp.util.SuperIslandNotifier.MODE_OPPO_FLUID to "ColorOS 流体云",
                                            com.example.budgetapp.util.SuperIslandNotifier.MODE_LIVE to "实况通知（自动适配）"
                                        )
                                        val selectedRemindIndex = remindModes.indexOfFirst { it.first == superIslandMode }.coerceAtLeast(0)
                                        MiuixDropdownPreference(
                                            title = "提醒样式",
                                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.NotificationReminders, Color(0xFFFF6B6B)) },
                                            items = remindModes.map { it.second },
                                            selectedIndex = selectedRemindIndex,
                                            onSelectedIndexChange = { index ->
                                                val next = remindModes[index].first
                                                com.example.budgetapp.util.SuperIslandNotifier.setMode(context, next)
                                                superIslandMode = next
                                            }
                                        )
                                        val isOppoFluidSelected = superIslandMode == com.example.budgetapp.util.SuperIslandNotifier.MODE_OPPO_FLUID ||
                                            (superIslandMode == com.example.budgetapp.util.SuperIslandNotifier.MODE_LIVE &&
                                                com.example.budgetapp.util.OemLiveNoticeRouter.detectPlatform() ==
                                                    com.example.budgetapp.util.OemLiveNoticeAdapter.Platform.OPPO_COLOROS)
                                        if (isOppoFluidSelected &&
                                            android.os.Build.VERSION.SDK_INT >= 36 &&
                                            !com.example.budgetapp.util.SuperIslandNotifier.canPostPromotedNotifications(context)
                                        ) {
                                            ArrowPreference(
                                                title = "开启实况通知权限",
                                                summary = "ColorOS 16+ 流体云需在系统设置中允许本应用展示实况通知",
                                                startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notifications, Color(0xFF00B86B)) },
                                                onClick = {
                                                    val intent = com.example.budgetapp.util.SuperIslandNotifier
                                                        .createPromotedNotificationSettingsIntent(context)
                                                    if (intent != null) {
                                                        runCatching { context.startActivity(intent) }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AssetReminder, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "资产提醒",
                                        summary = "余额不足与定期存款到期通知",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Alarm, Color(0xFFFF8F1F)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AssetReminder) }
                                    )
                                    ArrowPreference(
                                        title = "添加「AI 一键识屏」磁贴",
                                        summary = "一键添加到系统控制中心",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AiScan, Color(0xFF7B61FF)) },
                                        onClick = {
                                            requestAddQuickSettingsTile(
                                                context = context,
                                                serviceClass = com.example.budgetapp.service.AiScanTileService::class.java,
                                                label = "AI 识屏",
                                                iconRes = com.example.budgetapp.R.mipmap.ic_launcher
                                            )
                                        },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }

                            item {
                                SmallTitle(text = "记账与资产")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.CurrencySettings, corners = topRowCorners, containerColor = cardSurfaceColor),
                                        title = "货币单位设置",
                                        summary = "多币种支持、默认货币与汇率刷新",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Currency, Color(0xFF24B54B)) },
                                        onClick = { navState.push(MiuixSettingsRoute.CurrencySettings) },
                                        groupEdge = BookaGroupEdge.First
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.CategorySettings, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "分类预设设置",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFFFF8F1F)) },
                                        onClick = { navState.push(MiuixSettingsRoute.CategorySettings) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.TagManager, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "标签管理",
                                        summary = "统一查看、重命名或移除全部 #场景标签",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Tags, Color(0xFF7B61FF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.TagManager) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AssetCategorySettings, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "资产分类设置",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFF2F7BFF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AssetCategorySettings) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.RecurringTransaction, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "周期记账设置",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Timer, Color(0xFF14B8A6)) },
                                        onClick = { navState.push(MiuixSettingsRoute.RecurringTransaction) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoRenewal, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "自动续费设置",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccountsSync, Color(0xFFEF4444)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AutoRenewal) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.ReimburseRefund, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "关联与对账",
                                        summary = "报销与退款集中管理：待报销、已抵扣与退款冲抵净额",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccountsSync, Color(0xFF14B8A6)) },
                                        onClick = { navState.push(MiuixSettingsRoute.ReimburseRefund) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.PayerRoles, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "付款人角色管理",
                                        summary = "调整当前账本付款人顺序、改名迁移与删除保护",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notes, Color(0xFF7B61FF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.PayerRoles) }
                                    )
                                    SwitchPreference(
                                        title = "记住上次付款人",
                                        summary = "新建账单时自动带出当前账本上次填写的付款人/角色",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notes, Color(0xFF14B8A6)) },
                                        checked = rememberLastPayer,
                                        onCheckedChange = { checked ->
                                            rememberLastPayer = checked
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            com.example.budgetapp.util.PayerLabelMemory.setEnabled(context, checked)
                                            MiuixToastHelper.showShort(
                                                context,
                                                if (checked) "已开启记住上次付款人" else "已关闭记住上次付款人"
                                            )
                                        }
                                    )
                                    SwitchPreference(
                                        title = "隐藏加班",
                                        summary = "开启后隐藏所有加班相关入口与统计",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Hide, Color(0xFF6B7280)) },
                                        checked = hideOvertime,
                                        onCheckedChange = { checked ->
                                            hideOvertime = checked
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            ThemeConfig.setHideOvertimeEnabled(context, checked)
                                            MiuixToastHelper.showShort(context, if (checked) "已隐藏加班元素" else "已显示加班元素")
                                        },
                                        groupEdge = BookaGroupEdge.Middle
                                    )
                                    if (!hideOvertime) {
                                        ArrowPreference(
                                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.OvertimeSettings, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                            title = "加班薪资标准",
                                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.WorldClock, Color(0xFFFF8F1F)) },
                                            onClick = { navState.push(MiuixSettingsRoute.OvertimeSettings) },
                                            groupEdge = BookaGroupEdge.Middle
                                        )
                                    }
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.TransferPresets, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "常用转账组合",
                                        summary = "管理转出/转入卡组、默认用途与手续费率预设",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccountsSync, Color(0xFF2F7BFF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.TransferPresets) },
                                        groupEdge = BookaGroupEdge.Middle
                                    )
                                    SwitchPreference(
                                        title = "转账手续费默认另记支出",
                                        summary = "关闭时默认从转账金额中扣除；开启后默认另记一笔转出账户支出（不计预算）",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFF14B8A6)) },
                                        checked = transferFeeSeparateDefault,
                                        onCheckedChange = { checked ->
                                            transferFeeSeparateDefault = checked
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            appPrefs.edit().putBoolean("key_transfer_fee_separate_default", checked).apply()
                                            MiuixToastHelper.showShort(
                                                context,
                                                if (checked) "转账手续费默认另记支出" else "转账手续费默认从转账金额中扣除"
                                            )
                                        },
                                        groupEdge = BookaGroupEdge.Middle
                                    )
                                    SwitchPreference(
                                        title = "保存前疑似重复提示",
                                        summary = "手动记账保存前检测交易时间前后两分钟内的同金额流水",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SimilarFilter, Color(0xFFEF4444)) },
                                        checked = manualDedupEnabled,
                                        onCheckedChange = { checked ->
                                            manualDedupEnabled = checked
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            com.example.budgetapp.util.TransactionDedupEngine.setDedupEnabled(context, checked)
                                            MiuixToastHelper.showShort(
                                                context,
                                                if (checked) "已开启保存前疑似重复提示" else "已关闭保存前疑似重复提示"
                                            )
                                        },
                                        groupEdge = BookaGroupEdge.Middle
                                    )
                                    SwitchPreference(
                                        title = "显示已核对徽章",
                                        summary = "在流水列表金额旁展示「已核对」标签，仅影响显示",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notes, Color(0xFF24B54B)) },
                                        checked = showReconciledBadge,
                                        onCheckedChange = { checked ->
                                            showReconciledBadge = checked
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            appPrefs.edit().putBoolean("key_show_reconciled_badge", checked).apply()
                                            MiuixToastHelper.showShort(
                                                context,
                                                if (checked) "已显示已核对徽章" else "已隐藏已核对徽章"
                                            )
                                        },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }

                            item {
                                SmallTitle(text = "AI 设置")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    if (!localOnlyMode) {
                                        ArrowPreference(
                                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiSetting, corners = topRowCorners, containerColor = cardSurfaceColor),
                                            title = "AI 记账配置",
                                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Ai, Color(0xFF7B61FF)) },
                                            onClick = { navState.push(MiuixSettingsRoute.AiSetting) },
                                            groupEdge = BookaGroupEdge.First
                                        )
                                        ArrowPreference(
                                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiFeatureCenter, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                            title = "AI 能力中心",
                                            summary = "管理 12 项 AI 功能与独立开关",
                                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.SuperXiaoai, Color(0xFF2F7BFF)) },
                                            onClick = { navState.push(MiuixSettingsRoute.AiFeatureCenter) }
                                        )
                                        ArrowPreference(
                                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiModelManager(), corners = middleRowCorners, containerColor = cardSurfaceColor),
                                            title = "模型预设管理",
                                            summary = "管理 AI 模型与 API 预设",
                                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.MoreSettings, Color(0xFF14B8A6)) },
                                            onClick = { navState.push(MiuixSettingsRoute.AiModelManager()) }
                                        )
                                    }
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(
                                            MiuixSettingsRoute.LocalModel,
                                            corners = if (localOnlyMode) topRowCorners else middleRowCorners,
                                            containerColor = cardSurfaceColor
                                        ),
                                        title = "本地模型（MobiInfer）",
                                        summary = "检测并拉取手机端已加载的本地模型",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Device, Color(0xFF24B54B)) },
                                        onClick = { navState.push(MiuixSettingsRoute.LocalModel) },
                                        groupEdge = if (localOnlyMode) BookaGroupEdge.First else BookaGroupEdge.Middle
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiCategoryRule, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "AI 分类关键字规则",
                                        summary = "自定义商户/品牌自动分类规则",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Filter, Color(0xFFFF8F1F)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AiCategoryRule) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AccuracyMetrics, corners = bottomRowCorners, containerColor = cardSurfaceColor),
                                        title = "AI 记账质量",
                                        summary = "本机统计分类采纳与自动入账数据，不上传",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.DigitalStatistics, Color(0xFFEF4444)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AccuracyMetrics) },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }

                            item {
                                SmallTitle(text = "数据与安全")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.BackupRestore, corners = topRowCorners, containerColor = cardSurfaceColor),
                                        title = "数据备份与恢复",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Backup, Color(0xFFFF8F1F)) },
                                        onClick = { navState.push(MiuixSettingsRoute.BackupRestore) },
                                        groupEdge = BookaGroupEdge.First
                                    )
                                    SwitchPreference(
                                        title = "纯本地模式",
                                        summary = if (localOnlyMode) {
                                            "已开启 · 已停用 WebDAV、AA 云同步、在线汇率与云端 AI"
                                        } else {
                                            "开启后停用一切主动外网请求（本地回环模型不受影响）"
                                        },
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Lock, Color(0xFF14B8A6)) },
                                        checked = localOnlyMode,
                                        onCheckedChange = { checked ->
                                            com.example.budgetapp.util.HapticUtils.toggle(hostView, checked)
                                            com.example.budgetapp.util.LocalOnlyModeManager.setEnabled(context, checked)
                                            if (checked && quickMode == 2) {
                                                quickMode = 0
                                            }
                                            MiuixToastHelper.showShort(
                                                context,
                                                if (checked) "已开启纯本地模式" else "已关闭纯本地模式"
                                            )
                                        },
                                        groupEdge = BookaGroupEdge.Middle
                                    )
                                    if (!localOnlyMode) {
                                        ArrowPreference(
                                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.WebdavSettings, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                            title = "WebDAV 云端备份",
                                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.UploadCloud, Color(0xFF2F7BFF)) },
                                            onClick = { navState.push(MiuixSettingsRoute.WebdavSettings) }
                                        )
                                    }
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.DuplicateCleanup, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "疑似重复账单处理",
                                        summary = "防重复记账开关、历史疑似重复账单扫描、合并与清理",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SimilarFilter, Color(0xFFEF4444)) },
                                        onClick = { navState.push(MiuixSettingsRoute.DuplicateCleanup) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.PhotoBackup, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "照片备注设置",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Photos, Color(0xFF24B54B)) },
                                        onClick = { navState.push(MiuixSettingsRoute.PhotoBackup) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.SecuritySettings, corners = bottomRowCorners, containerColor = cardSurfaceColor),
                                        title = "密码与生物识别",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Security1, Color(0xFF7B61FF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.SecuritySettings) },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }

                            item {
                                SmallTitle(text = "系统与诊断")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.KeepAliveSettings, corners = topRowCorners, containerColor = cardSurfaceColor),
                                        title = "后台隐藏与保活",
                                        summary = if (com.example.budgetapp.keepalive.KeepAliveSettings.isEnabled(context)) "保活已开启" else "常驻通知、隐藏任务卡片与电池白名单",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BatteryPowerSavingMode, Color(0xFF24B54B)) },
                                        onClick = { navState.push(MiuixSettingsRoute.KeepAliveSettings) },
                                        groupEdge = BookaGroupEdge.First
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.NotificationDisplay, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "通知栏显示",
                                        summary = "自定义通知栏预览、快捷按钮与今日收支显示",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.NotificationsStatusBar, Color(0xFF2F7BFF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.NotificationDisplay) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.McpSettings, corners = middleRowCorners, containerColor = cardSurfaceColor),
                                        title = "MCP 服务",
                                        summary = if (com.example.budgetapp.mcp.McpLocalServer.isRunning()) "已开启 · 仅本机 127.0.0.1" else "本地 AI 客户端接入（默认关闭）",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Link, Color(0xFF7B61FF)) },
                                        onClick = { navState.push(MiuixSettingsRoute.McpSettings) }
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoTrackLog, corners = bottomRowCorners, containerColor = cardSurfaceColor),
                                        title = "日志",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Log1, Color(0xFF6B7280)) },
                                        onClick = { navState.push(MiuixSettingsRoute.AutoTrackLog) },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }

                            item {
                                SmallTitle(text = "关于")
                                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.ReleaseHighlights, corners = topRowCorners, containerColor = cardSurfaceColor),
                                        title = "版本更新",
                                        summary = "查看版本亮点与自动检测更新",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Update, Color(0xFF24B54B)) },
                                        onClick = { navState.push(MiuixSettingsRoute.ReleaseHighlights) },
                                        groupEdge = BookaGroupEdge.First
                                    )
                                    ArrowPreference(
                                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.About, corners = bottomRowCorners, containerColor = cardSurfaceColor),
                                        title = "关于",
                                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.InfoFill, Color(0xFF6B7280)) },
                                        onClick = { navState.push(MiuixSettingsRoute.About) },
                                        groupEdge = BookaGroupEdge.Last
                                    )
                                }
                            }
                        }
                        }
                    if (useCouiTopBarSearch && topBarSearchRenderer != null) {
                        val pageColors = CouiPageDefaults.themeColors()
                        val topBarSearchState = rememberCouiTopAppBarSearchState(
                            expanded = searchExpanded,
                            renderer = topBarSearchRenderer
                        )
                        val toolbarSearchStyle = CouiTopAppBarButtonDefaults.style(search = true)
                        val closeCouiSearch = {
                            couiSearchFocusPending = false
                            couiSearchQuery = ""
                            searchExpanded = false
                        }
                        BackHandler(enabled = searchExpanded) { closeCouiSearch() }
                        CouiScaffold(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(pageColors.background)
                                .windowInsetsPadding(rememberCouiImeInsets()),
                            containerColor = pageColors.background,
                            topBar = {
                                CouiTopAppBar(
                                    navigationIcon = {
                                        CouiTopAppBarButton(
                                            onClick = {
                                                if (searchExpanded) closeCouiSearch() else onBack()
                                            }
                                        ) {
                                            CouiIcon(
                                                imageVector = CouiIcons.Outlined.Back,
                                                contentDescription = "返回"
                                            )
                                        }
                                    },
                                    title = {
                                        CouiTopAppBarSearch(
                                            state = topBarSearchState,
                                            style = toolbarSearchStyle,
                                            query = couiSearchQuery,
                                            onQueryChange = { couiSearchQuery = it },
                                            onSearch = {},
                                            placeholder = "搜索设置",
                                            focusPending = couiSearchFocusPending,
                                            onFocused = { couiSearchFocusPending = false },
                                            trailingIcon = {
                                                if (couiSearchQuery.isNotEmpty()) {
                                                    val clearSource = remember { MutableInteractionSource() }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .clip(CircleShape)
                                                            .couiButtonFeedback(
                                                                com.itos.coui.theme.CouiTheme.isDark,
                                                                clearSource,
                                                                enabled = true,
                                                                list = false
                                                            )
                                                            .clickable(
                                                                interactionSource = clearSource,
                                                                indication = null,
                                                                role = Role.Button
                                                            ) { couiSearchQuery = "" },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CouiIcon(
                                                            modifier = Modifier.size(16.dp),
                                                            imageVector = CouiIcons.Outlined.Close,
                                                            contentDescription = "清除"
                                                        )
                                                    }
                                                }
                                            },
                                            title = {
                                                CouiText(
                                                    text = "设置",
                                                    kind = CouiTextKind.TopBar,
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    },
                                    actions = {
                                        CouiTopAppBarSearchButton(
                                            state = topBarSearchState,
                                            style = toolbarSearchStyle,
                                            onClick = {
                                                searchExpanded = true
                                                couiSearchFocusPending = true
                                            },
                                            contentDescription = "搜索设置"
                                        )
                                    }
                                )
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(pageColors.background)
                            ) {
                                rootSettingsList(innerPadding, rootListState, searchExpanded)
                                AnimatedVisibility(
                                    visible = searchExpanded,
                                    enter = fadeIn(animationSpec = tween(180)),
                                    exit = fadeOut(animationSpec = tween(140))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(pageColors.background)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {}
                                            )
                                    ) {
                                        CouiSettingsSearchResultsList(
                                            keyword = couiSearchQuery.trim(),
                                            pageColors = pageColors,
                                            contentPadding = PaddingValues(
                                                top = innerPadding.calculateTopPadding() + 8.dp,
                                                bottom = innerPadding.calculateBottomPadding() + 16.dp
                                            ),
                                            onSelectRoute = { target, searchTerm ->
                                                closeCouiSearch()
                                                MiuixSettingsFocus.request(target, searchTerm)
                                                navState.push(target)
                                            },
                                            onClearSearch = closeCouiSearch
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            MiuixAdaptiveScaffold(
                                title = "设置",
                                onBack = onBack,
                                colorMode = colorMode,
                                listState = rootListState,
                                useLargeTitle = true,
                                couiScrollBehavior = rootCouiScrollBehavior,
                                actions = {
                                    MiuixTopBarCircleButton(
                                        symbol = MiuixIcons.Symbol.Search,
                                        contentDescription = "搜索设置",
                                        onClick = { searchExpanded = true },
                                        modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                                    )
                                }
                            ) { paddingValues, listState ->
                                rootSettingsList(paddingValues, listState, false)
                            }
                            MiuixSettingsSearchOverlay(
                                expanded = searchExpanded,
                                onDismissRequest = { searchExpanded = false },
                                onOpenRoute = { route -> navState.push(route) }
                            )
                        }
                    }
                }

                MiuixSettingsRoute.ThemeSettings -> MiuixThemeSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.DefaultPage -> MiuixDefaultPageScreen(onBack = popPage)
                MiuixSettingsRoute.TopBarIcons -> MiuixTopBarIconSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.HapticSettings -> MiuixHapticSettingsPage(
                    onBack = {
                        refreshRootSummary()
                        popPage()
                    }
                )
                MiuixSettingsRoute.CategorySettings -> MiuixCategorySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.BudgetManagement -> MiuixBudgetManagementScreen(onBack = popPage)
                MiuixSettingsRoute.AutoAsset -> MiuixAutoAssetScreen(onBack = popPage)
                MiuixSettingsRoute.QuickAssetMemory -> MiuixQuickAssetMemoryScreen(onBack = popPage)
                MiuixSettingsRoute.AssetCategorySettings -> MiuixAssetCategorySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.CurrencySettings -> MiuixCurrencySettingsScreen(onBack = popPage)
                MiuixSettingsRoute.RecurringTransaction -> MiuixRecurringTransactionScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.AutoRenewal -> MiuixAutoRenewalScreen(onBack = popPage)
                MiuixSettingsRoute.AssetReminder -> MiuixAssetReminderScreen(onBack = popPage)
                MiuixSettingsRoute.OvertimeSettings -> MiuixOvertimeSettingsPage(onBack = popPage)
                MiuixSettingsRoute.AiSetting -> MiuixAiSettingScreen(onBack = popPage)
                MiuixSettingsRoute.LocalModel -> MiuixLocalModelScreen(onBack = popPage)
                is MiuixSettingsRoute.AiModelManager -> MiuixAiModelManagerScreen(
                    modelType = route.modelType,
                    onBack = popPage
                )
                MiuixSettingsRoute.AiCategoryRule -> MiuixAiCategoryRuleScreen(onBack = popPage)
                MiuixSettingsRoute.AiGuide -> MiuixAiGuideScreen(onBack = popPage)
                MiuixSettingsRoute.AutoTrackLog -> MiuixAutoTrackLogScreen(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.ScreenshotSettings -> MiuixScreenshotSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.RecognitionSettings -> MiuixRecognitionSettingsScreen(
                    onBack = popPage,
                    onOpenAiSettings = { navState.push(MiuixSettingsRoute.AiSetting) }
                )
                MiuixSettingsRoute.KeepAliveSettings -> MiuixKeepAliveSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.NotificationDisplay -> MiuixNotificationDisplayScreen(onBack = popPage)
                MiuixSettingsRoute.McpSettings -> MiuixMcpSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.BackupRestore -> MiuixBackupRestorePage(
                    onBack = popPage,
                    onAction = { key -> callbacks.onBackupAction(key) }
                )
                MiuixSettingsRoute.WebdavSettings -> MiuixWebdavScreen(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.PhotoBackup -> MiuixPhotoBackupHost(onBack = popPage)
                MiuixSettingsRoute.SecuritySettings -> MiuixSecurityHost(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.About -> MiuixAboutScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.Onboarding -> OnboardingRootScreen(
                    fromSettings = true,
                    pageCount = MiuixOnboardingActivity.PAGE_COUNT,
                    onFinish = {
                        MiuixOnboardingActivity.markCompleted(context)
                        MiuixCoachMarkHelper.resetAll(context)
                        popPage()
                    }
                )
                MiuixSettingsRoute.ReleaseHighlights -> MiuixReleaseHighlightsScreen(onBack = popPage)
                MiuixSettingsRoute.UserNotice -> MiuixUserNoticeScreen(onBack = popPage)
                MiuixSettingsRoute.PrivacyPolicy -> MiuixPrivacyPolicyScreen(onBack = popPage)
                MiuixSettingsRoute.OpenSourceLicense -> MiuixOpenSourceLicenseScreen(onBack = popPage)
                MiuixSettingsRoute.KeywordSetting -> MiuixKeywordSettingScreen(onBack = popPage)
                MiuixSettingsRoute.StatsSections -> MiuixStatsSectionsScreen(onBack = popPage)
                MiuixSettingsRoute.AccuracyMetrics -> MiuixAccuracyMetricsScreen(onBack = popPage)
                MiuixSettingsRoute.AutoTrackDiagnostics -> MiuixAutoTrackDiagnosticsScreen(onBack = popPage)
                MiuixSettingsRoute.AutoTrackAllowlist -> MiuixAutoTrackAllowlistScreen(onBack = popPage)
                            MiuixSettingsRoute.TagManager -> MiuixTagManagerScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.RecordManagement -> MiuixRecordManagementScreen(onBack = popPage)
                MiuixSettingsRoute.AutoTrack -> MiuixAutoTrackScreen(onBack = popPage)
                MiuixSettingsRoute.WidgetPicker -> WidgetPickerScreen(onBack = popPage)
                MiuixSettingsRoute.FeatureCenter -> FeatureCenterScreen(onBack = popPage)
                MiuixSettingsRoute.AiFeatureCenter -> AiFeatureCenterScreen(onBack = popPage)
                MiuixSettingsRoute.AssistantManager -> MiuixAssistantManagerHost(onBack = popPage)
                MiuixSettingsRoute.DuplicateCleanup -> DuplicateCleanupScreen(onBack = popPage)
                MiuixSettingsRoute.A11yRuleManager -> MiuixA11yRuleManagerRoot(
                    initialSnapshotId = null,
                    onFinish = popPage
                )
                MiuixSettingsRoute.EntryTemplateManager -> MiuixEntryTemplateManagerScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.BatchEdit -> MiuixBatchEditScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.ReimbursementClaims -> MiuixReimbursementClaimsScreen(onBack = popPage)
                MiuixSettingsRoute.ReimburseRefund -> MiuixReimburseScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.PayerRoles -> MiuixPayerRoleScreen(onBack = popPage)
                MiuixSettingsRoute.TransferPresets -> MiuixTransferPresetsScreen(onBack = popPage)
                MiuixSettingsRoute.FinancialReport -> {
                    val today = remember { java.time.LocalDate.now() }
                    MiuixFinancialReportScreen(
                        initialYearly = false,
                        initialYear = today.year,
                        initialMonth = today.monthValue,
                        onBack = popPage
                    )
                }
                MiuixSettingsRoute.AssetTrend -> MiuixAssetTrendScreen(onBack = popPage)
                MiuixSettingsRoute.Investment -> MiuixInvestmentScreen(
                    viewModel = financeViewModel,
                    onBack = popPage,
                    onExport = { accounts, trades -> exportInvestmentTrades(activity, accounts, trades) }
                )
                MiuixSettingsRoute.SavingPlan -> MiuixSavingPlanScreen(
                    focusPlanId = 0,
                    onBack = popPage
                )
                MiuixSettingsRoute.BudgetOverview -> BudgetOverviewScreen(
                    activity = activity,
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.InterestFree -> MiuixInterestFreeScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.VectorLearning -> MiuixVectorLearningHost(onBack = popPage)
                MiuixSettingsRoute.AutoTagSettings -> MiuixAutoTagSettingsScreen(onBack = popPage)
                MiuixSettingsRoute.AiPromptEditor -> MiuixAiPromptEditorHost(
                    activity = activity,
                    onBack = popPage
                )
                MiuixSettingsRoute.LedgerManager -> MiuixLedgerManagerScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                MiuixSettingsRoute.LedgerIsolation -> MiuixLedgerIsolationScreen(
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                is MiuixSettingsRoute.TagDetail -> MiuixTagDetailScreen(
                    initialTag = route.tag,
                    viewModel = financeViewModel,
                    onBack = popPage
                )
                is MiuixSettingsRoute.FeaturePack -> FeaturePackScreen(
                    initialPackId = route.packId,
                    autoStart = route.autoStart,
                    onBack = popPage
                )
                is MiuixSettingsRoute.AaLedger -> MiuixAaLedgerScreen(
                    ledgerId = route.ledgerId,
                    viewModel = financeViewModel,
                    onBack = popPage
                )
            }
        }
    }
}

@Composable
private fun MiuixPhotoBackupHost(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var pathText by remember {
        mutableStateOf(
            MiuixPhotoBackupEntry.resolveDisplayPath(context, prefs.getString("photo_backup_uri", "") ?: "")
        )
    }
    val openDocTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            prefs.edit().putString("photo_backup_uri", uri.toString()).apply()
            pathText = MiuixPhotoBackupEntry.resolveDisplayPath(context, uri.toString())
            MiuixToastHelper.showShort(context, "路径已设置")
        }
    }
    MiuixPhotoBackupScreen(
        pathText = pathText,
        onPickFolder = {
            com.example.budgetapp.util.PickerGuard.begin()
            openDocTreeLauncher.launch(null)
        },
        onBack = onBack
    )
}

@Composable
private fun MiuixSecurityHost(activity: ComponentActivity, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    val biometricState = remember { mutableStateOf(prefs.getBoolean("biometric_enabled", false)) }

    val requestEnableBiometric: () -> Unit = {
        val biometricManager = BiometricManager.from(context)
        val status = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        val hostActivity = activity as? FragmentActivity
        if (status == BiometricManager.BIOMETRIC_SUCCESS && hostActivity != null) {
            val executor = ContextCompat.getMainExecutor(context)
            val biometricPrompt = BiometricPrompt(
                hostActivity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        MiuixToastHelper.showShort(context.applicationContext, "验证错误: $errString")
                        biometricState.value = false
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        prefs.edit().putBoolean("biometric_enabled", true).apply()
                        MiuixToastHelper.showShort(context.applicationContext, "指纹验证成功，已开启")
                        biometricState.value = true
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        MiuixToastHelper.showShort(context.applicationContext, "验证失败，请重试")
                        biometricState.value = false
                    }
                }
            )
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("验证指纹")
                .setSubtitle("请验证以开启生物识别登录功能")
                .setNegativeButtonText("取 消")
                .build()
            biometricPrompt.authenticate(promptInfo)
        } else {
            MiuixToastHelper.showLong(context, "设备不支持或未录入指纹识别")
            biometricState.value = false
        }
    }

    MiuixSecurityScreen(
        biometricState = biometricState,
        onRequestEnableBiometric = requestEnableBiometric,
        onBack = onBack
    )
}

@Composable
private fun MiuixHapticSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    var globalEnabled by remember { mutableStateOf(com.example.budgetapp.util.HapticUtils.isEnabled(context)) }
    var scopeVersion by remember { mutableIntStateOf(0) }
    val scopes = remember { com.example.budgetapp.util.HapticUtils.Scope.values().toList() }
    val enabledCount = remember(scopeVersion, globalEnabled) {
        com.example.budgetapp.util.HapticUtils.getEnabledScopeCount(context)
    }

    MiuixAdaptiveScaffold(
        title = "振动控件细分",
        onBack = onBack
    ) { paddingValues, listState ->
        val hapticOverscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            state = listState,
            overscrollEffect = hapticOverscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(hapticOverscroll),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "总开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "开启振动反馈",
                        summary = if (globalEnabled) "已开启 $enabledCount/${scopes.size} 类控件触感反馈" else "已关闭全部触感反馈",
                        checked = globalEnabled,
                        onCheckedChange = { checked ->
                            globalEnabled = checked
                            com.example.budgetapp.util.HapticUtils.setEnabled(context, checked)
                            if (checked) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        }
                    )
                }
            }

            if (globalEnabled) {
                item {
                    SmallTitle(text = "按控件细分")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        scopes.forEach { scope ->
                            val checked = remember(scopeVersion, scope) {
                                com.example.budgetapp.util.HapticUtils.isScopeFlagEnabled(context, scope)
                            }
                            SwitchPreference(
                                title = scope.title,
                                summary = scope.summary,
                                checked = checked,
                                onCheckedChange = { enabled ->
                                    com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, scope, enabled)
                                    scopeVersion++
                                    if (enabled) {
                                        com.example.budgetapp.util.HapticUtils.preview(hostView, scope)
                                    }
                                }
                            )
                        }
                    }
                }

                item {
                    TextButton(
                        text = if (enabledCount == scopes.size) "全部关闭" else "全部开启",
                        onClick = {
                            val target = enabledCount != scopes.size
                            scopes.forEach { s ->
                                com.example.budgetapp.util.HapticUtils.setScopeEnabled(context, s, target)
                            }
                            scopeVersion++
                            if (target) {
                                com.example.budgetapp.util.HapticUtils.toggle(hostView, true)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixAssistantManagerHost(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    MiuixAssistantManagerScreen(
        onToggleShizuku = { checked ->
            if (checked) {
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
                            com.example.budgetapp.util.AssistantConfig(context).isEnabled = true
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
                    MiuixToastHelper.showShort(context.applicationContext, "请在 Shizuku 弹窗中允许授权")
                } else {
                    MiuixToastHelper.showShort(context.applicationContext, "请先启动 Shizuku 服务")
                }
            }
        },
        onBack = onBack
    )
}

private const val SETTINGS_SEARCH_HISTORY_KEY = "settings_search_history_v1"
private const val SETTINGS_SEARCH_HISTORY_LIMIT = 6
private val SETTINGS_SEARCH_QUICK_KEYWORDS = listOf("分类", "预算", "AI 记账", "WebDAV", "日志")

private fun loadSettingsSearchHistory(prefs: android.content.SharedPreferences): List<String> =
    runCatching {
        val raw = prefs.getString(SETTINGS_SEARCH_HISTORY_KEY, null) ?: return@runCatching emptyList()
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val item = array.optString(i).trim()
                if (item.isNotEmpty() && item !in this) add(item)
            }
        }.take(SETTINGS_SEARCH_HISTORY_LIMIT)
    }.getOrDefault(emptyList())

private fun saveSettingsSearchHistory(
    prefs: android.content.SharedPreferences,
    history: List<String>
) {
    val array = JSONArray()
    history.take(SETTINGS_SEARCH_HISTORY_LIMIT).forEach { array.put(it) }
    prefs.edit().putString(SETTINGS_SEARCH_HISTORY_KEY, array.toString()).apply()
}

/**
 * OS4 设置搜索层：全屏 GlassSearchOverlay + 结果列表。
 * 外部提升 queryState（组件在初始化与 expanded 变化时会清空输入框），
 * 仅在用户点击最近搜索或常用关键词时回填；退场期间保留退出前的查询结果快照。
 */
@Composable
private fun MiuixSettingsSearchOverlay(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onOpenRoute: (MiuixSettingsRoute) -> Unit
) {
    if (MiuixTheme.isCoui) {
        CouiSettingsSearchOverlay(expanded, onDismissRequest, onOpenRoute)
        return
    }
    val context = LocalContext.current
    val appPrefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val queryState = remember { TextFieldState() }
    var exitQuery by remember { mutableStateOf<String?>(null) }
    var searchHistory by remember { mutableStateOf(loadSettingsSearchHistory(appPrefs)) }
    val blurActive = LocalMiuixBlurActive.current
    val resultsListState = rememberLazyListState()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 顶栏标题行 56dp（MiuixModuleTopBarHeight），44dp 搜索胶囊在其中垂直居中额外下移 2dp
    val searchTopPadding = 2.dp
    val resultsTopPadding = statusBarTop + searchTopPadding +
        GlassSearchOverlayDefaults.BarHeight + GlassSearchOverlayDefaults.VerticalPadding * 2

    fun recordQuery(raw: String) {
        val term = raw.trim()
        if (term.isEmpty()) return
        val updated = (listOf(term) + searchHistory.filterNot { it == term })
            .take(SETTINGS_SEARCH_HISTORY_LIMIT)
        if (updated != searchHistory) {
            searchHistory = updated
            saveSettingsSearchHistory(appPrefs, updated)
        }
    }

    fun closeOverlay() {
        val snapshot = queryState.text.toString()
        recordQuery(snapshot)
        exitQuery = snapshot
        onDismissRequest()
    }

    LaunchedEffect(expanded) {
        if (expanded) exitQuery = null
    }

    GlassSearchOverlay(
        expanded = expanded,
        onDismissRequest = ::closeOverlay,
        modifier = Modifier.fillMaxSize(),
        label = "搜索设置",
        scrollOffset = {
            if (resultsListState.firstVisibleItemIndex == 0) {
                resultsListState.firstVisibleItemScrollOffset.toFloat()
            } else {
                10_000f
            }
        },
        searchTopPadding = { searchTopPadding },
        blurEnabled = blurActive,
        queryState = queryState
    ) { query ->
        val keyword = (exitQuery ?: query).trim()
        LaunchedEffect(keyword) {
            if (resultsListState.firstVisibleItemIndex != 0 ||
                resultsListState.firstVisibleItemScrollOffset != 0
            ) {
                resultsListState.scrollToItem(0)
            }
        }
        LazyColumn(
            state = resultsListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = resultsTopPadding,
                bottom = navigationBarBottom + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (keyword.isEmpty()) {
                if (searchHistory.isNotEmpty()) {
                    item {
                        SmallTitle(text = "最近搜索")
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            searchHistory.forEach { item ->
                                ArrowPreference(
                                    title = item,
                                    enabled = expanded,
                                    onClick = { queryState.setTextAndPlaceCursorAtEnd(item) }
                                )
                            }
                            ArrowPreference(
                                title = "清空搜索历史",
                                summary = "清除全部最近搜索记录",
                                enabled = expanded,
                                onClick = {
                                    searchHistory = emptyList()
                                    saveSettingsSearchHistory(appPrefs, emptyList())
                                }
                            )
                        }
                    }
                }
                item {
                    SmallTitle(text = "常用搜索")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SETTINGS_SEARCH_QUICK_KEYWORDS.forEach { tag ->
                            ArrowPreference(
                                title = tag,
                                enabled = expanded,
                                onClick = { queryState.setTextAndPlaceCursorAtEnd(tag) }
                            )
                        }
                    }
                }
            } else {
                val results = MiuixSettingsSearchIndex.search(keyword)
                item {
                    SmallTitle(text = "搜索结果（${results.size}）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (results.isEmpty()) {
                            BasicComponent(
                                title = "未找到匹配的设置项",
                                summary = "试试搜索：分类、预算、AI、WebDAV、日志"
                            )
                        } else {
                            results.forEach { entry ->
                                ArrowPreference(
                                    title = entry.title,
                                    summary = entry.path,
                                    enabled = expanded,
                                    onClick = {
                                        when (val action = entry.action) {
                                            is SettingsSearchAction.Route -> {
                                                closeOverlay()
                                                MiuixSettingsFocus.request(action.route, "${entry.title} $keyword")
                                                onOpenRoute(action.route)
                                            }
                                            SettingsSearchAction.ClearSearch -> closeOverlay()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun CouiSettingsSearchOverlay(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onOpenRoute: (MiuixSettingsRoute) -> Unit
) {
    val searchState = com.itos.coui.search.rememberCouiSearchBarState(expanded = expanded)
    var query by remember { mutableStateOf("") }
    val resultsListState = rememberLazyListState()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pageColors = com.itos.coui.layout.CouiPageDefaults.themeColors()
    val searchBackdrop = rememberCouiBackdrop()
    val searchActive = searchState.active || expanded
    if (!searchActive) return
    androidx.activity.compose.BackHandler(enabled = expanded) {
        query = ""
        onDismissRequest()
    }
    val keyword = query.trim()
    // API 34+ SearchBar 必须读取不含自身的兄弟节点背景源，避免抛出 "搜索需要显式 backdrop 或独立的顶栏作用域"。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageColors.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .couiBackdrop(searchBackdrop)
                .background(pageColors.background)
        ) {
            CouiSettingsSearchResultsList(
                keyword = keyword,
                pageColors = pageColors,
                contentPadding = PaddingValues(
                    top = statusBarTop + 72.dp,
                    bottom = navigationBarBottom + 16.dp
                ),
                onSelectRoute = { target, searchTerm ->
                    query = ""
                    onDismissRequest()
                    MiuixSettingsFocus.request(target, searchTerm)
                    onOpenRoute(target)
                },
                onClearSearch = {
                    query = ""
                    onDismissRequest()
                }
            )
        }
        com.itos.coui.search.SearchBar(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusBarTop + 4.dp, start = 12.dp, end = 12.dp, bottom = 6.dp),
            state = searchState,
            query = query,
            onQueryChange = { query = it },
            onExpandedChange = { open ->
                if (!open) {
                    query = ""
                    onDismissRequest()
                }
            },
            placeholder = "搜索设置",
            cancelText = "取消",
            clearDescription = "清除",
            backdrop = searchBackdrop
        )
    }
}

@Composable
private fun CouiSettingsSearchResultsList(
    keyword: String,
    pageColors: com.itos.coui.layout.CouiPageColors,
    contentPadding: PaddingValues,
    onSelectRoute: (MiuixSettingsRoute, String) -> Unit,
    onClearSearch: () -> Unit
) {
    val resultsListState = rememberLazyListState()
    val searchOverscroll = rememberBookaOverscrollEffect()
    LazyColumn(
        state = resultsListState,
        overscrollEffect = searchOverscroll,
        flingBehavior = rememberBookaScrollFlingBehavior(searchOverscroll),
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (keyword.isEmpty()) {
            item {
                com.itos.coui.layout.Group(title = "搜索设置", colors = pageColors) {
                    BasicComponent(
                        title = "输入关键词搜索设置项",
                        summary = "可搜索：分类、预算、AI 记账、WebDAV、日志等"
                    )
                }
            }
        } else {
            val miuixOnlyTitleKeywords = listOf(
                "配色来源", "调色板", "种子色", "顶栏样式", "液态玻璃", "平滑圆角",
                "边缘高光", "TiltLight"
            )
            val results = MiuixSettingsSearchIndex.search(keyword).filter { entry ->
                miuixOnlyTitleKeywords.none { entry.title.contains(it, ignoreCase = true) }
            }
            item {
                com.itos.coui.layout.Group(title = "搜索结果（${results.size}）", colors = pageColors) {
                    if (results.isEmpty()) {
                        BasicComponent(
                            title = "未找到匹配的设置项",
                            summary = "试试搜索：分类、预算、AI、WebDAV、日志"
                        )
                    } else {
                        results.forEachIndexed { idx, entry ->
                            if (idx > 0) com.example.budgetapp.design.HorizontalDivider()
                            ArrowPreference(
                                title = entry.title,
                                summary = entry.path,
                                onClick = {
                                    when (val action = entry.action) {
                                        is SettingsSearchAction.Route -> {
                                            onSelectRoute(action.route, "${entry.title} $keyword")
                                        }
                                        SettingsSearchAction.ClearSearch -> {
                                            onClearSearch()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
