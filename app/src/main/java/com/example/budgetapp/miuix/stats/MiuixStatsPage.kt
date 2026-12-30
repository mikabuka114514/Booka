package com.example.budgetapp.miuix.stats

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.widget.Toast
import com.example.budgetapp.miuix.MiuixSelectableChip
import com.example.budgetapp.miuix.MiuixTagBadge
import com.example.budgetapp.miuix.MiuixToastHelper
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.R
import com.example.budgetapp.util.AmortizationHelper
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ai.AiInsightsManager
import com.example.budgetapp.ai.RecurringExpenseDetector
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixAnchorDropdownMenu
import com.example.budgetapp.miuix.MiuixCategoryListActivity
import com.example.budgetapp.miuix.MiuixMenuEntry
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixStatsSectionDialogHelper
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionIconSize
import com.example.budgetapp.miuix.MiuixTopBarActionItems
import com.example.budgetapp.miuix.MiuixTopBarActionOverlay
import com.example.budgetapp.miuix.MiuixTopBarActionSize
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.rememberMiuixTopBarActionHost
import com.example.budgetapp.miuix.rememberTopBarOverflowItems
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.miuix.rememberSymbolImageVector
import com.example.budgetapp.design.GlassIconButton
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import com.example.budgetapp.miuix.trackPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.example.budgetapp.design.Scaffold
import com.example.budgetapp.design.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.example.budgetapp.miuix.rememberMiuixBackdrop
import com.example.budgetapp.miuix.miuixLayerBackdrop
import com.example.budgetapp.design.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.material.GlassShape
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.miuix.scrollEdgeHaptic
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

private const val STATS_CENTER_POSITION = 5000
private const val STATS_TOTAL_PAGES = 10000

@Stable
class StatsTabState(initialMode: Int = 2) {
    var currentMode by mutableIntStateOf(initialMode)
    var anchorDate by mutableStateOf(LocalDate.now())
    var pagerGeneration by mutableIntStateOf(0)
}

fun shouldShowAmortizeToggleToast(currentMode: Int): Boolean = currentMode != 2

private fun statsDateForPage(mode: Int, anchorDate: LocalDate, page: Int): LocalDate {
    val offset = (page - STATS_CENTER_POSITION).toLong()
    return when (mode) {
        0 -> anchorDate.plusYears(offset)
        1 -> anchorDate.plusMonths(offset)
        else -> anchorDate.plusWeeks(offset)
    }
}

private fun statsCompactPeriodTitle(mode: Int, date: LocalDate): String {
    return when (mode) {
        0 -> date.format(DateTimeFormatter.ofPattern("yyyy年", Locale.CHINA))
        1 -> date.format(DateTimeFormatter.ofPattern("yyyy年MM月", Locale.CHINA))
        else -> {
            val weekFields = WeekFields.of(Locale.CHINA)
            String.format(
                Locale.CHINA,
                "%s 第%d周",
                date.format(DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA)),
                date.get(weekFields.weekOfMonth())
            )
        }
    }
}

@Composable
fun MiuixStatsPage(
    viewModel: FinanceViewModel,
    state: StatsTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()

    val statsPrefs = remember(context) { context.getSharedPreferences("stats_section_prefs", Context.MODE_PRIVATE) }
    val sectionRevision = MiuixStatsSectionDialogHelper.revision

    val showOverview = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_overview", true) }
    val showTrend = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_trend", true) }
    val showExpensePie = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_expense_pie", true) }
    val showIncomePie = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_income_pie", true) }
    val showTopExpenses = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_top_expenses", true) }
    val showFrequentPlaces = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_frequent_places", true) }
    val showRoles = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_roles", true) }
    val showHabits = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_habits", true) }
    val showSummary = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_summary", true) }
    val showTotalBills = remember(refreshTick, sectionRevision) { statsPrefs.getBoolean("show_total_bills", true) }

    val hideOvertime = remember(refreshTick) { ThemeConfig.isHideOvertimeEnabled(context) }
    val monthlyBaseSalary = remember(refreshTick) { AssistantConfig(context).monthlyBaseSalary }
    val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(LedgerManager.getEffectiveLedgerId(context))
    val resolvedLedgerId = effectiveLedgerId ?: LedgerManager.TOTAL_LEDGER_ID

    // 历年总账单对比弹窗：打开时后台加载当前账本口径下的全部有效收支账单并按年聚合
    var showAnnualBillsDialog by remember { mutableStateOf(false) }
    var annualBills by remember { mutableStateOf<List<StatsAnnualBill>>(emptyList()) }
    var annualBillsLoading by remember { mutableStateOf(false) }
    var annualCacheKey by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    val openAnnualCompare: () -> Unit = {
        showAnnualBillsDialog = true
        val cacheKey = resolvedLedgerId to refreshTick
        if (annualCacheKey != cacheKey) {
            annualBillsLoading = true
            val ledgerId = resolvedLedgerId
            val appContext = context.applicationContext
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    try {
                        val raw = AppDatabase.getDatabase(appContext).transactionDao()
                            .getSettledStatsTransactionsByRangeAndLedgerSync(0L, 4102444800000L, ledgerId)
                            .orEmpty()
                        StatsAggregator.aggregateAnnualBills(raw)
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
                annualBills = loaded
                annualBillsLoading = false
                annualCacheKey = cacheKey
            }
        }
    }

    // 摊销视角开关与按 ledgerId 复用的查询缓存：同一账本在切换/刷新周期内只查询一次
    val statsModePrefs = remember(context) { context.getSharedPreferences("stats_prefs", Context.MODE_PRIVATE) }
    var isAmortizeViewEnabled by remember {
        mutableStateOf(statsModePrefs.getBoolean("stats_amortize_view", false))
    }
    var amortizedCacheLedgerId by remember { mutableStateOf<Long?>(null) }
    var amortizedCacheRefreshTick by remember { mutableIntStateOf(-1) }
    var amortizedCacheList by remember { mutableStateOf<List<Transaction>>(emptyList()) }
    var isTogglingAmortize by remember { mutableStateOf(false) }

    LaunchedEffect(isAmortizeViewEnabled, state.currentMode, resolvedLedgerId, refreshTick) {
        if (!isAmortizeViewEnabled || state.currentMode == 2) return@LaunchedEffect
        if (amortizedCacheLedgerId == resolvedLedgerId && amortizedCacheRefreshTick == refreshTick) {
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            try {
                AppDatabase.getDatabase(context.applicationContext)
                    .transactionDao()
                    .getAmortizedExpenseTransactionsByLedgerSync(resolvedLedgerId)
                    .orEmpty()
            } catch (_: Throwable) {
                emptyList()
            }
        }
        amortizedCacheLedgerId = resolvedLedgerId
        amortizedCacheRefreshTick = refreshTick
        amortizedCacheList = loaded
    }

    val activeAmortizedAll = if (isAmortizeViewEnabled && state.currentMode != 2 && amortizedCacheLedgerId == resolvedLedgerId) {
        amortizedCacheList
    } else {
        emptyList()
    }
    val onToggleAmortize: () -> Unit = {
        if (!isTogglingAmortize) {
            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
            val nextEnabled = !isAmortizeViewEnabled
            if (!nextEnabled) {
                isAmortizeViewEnabled = false
                statsModePrefs.edit().putBoolean("stats_amortize_view", false).apply()
                MiuixToastHelper.showShort(context, "已切换至现金流视角")
            } else {
                isTogglingAmortize = true
                val targetLedgerId = resolvedLedgerId
                val appCtx = context.applicationContext
                scope.launch {
                    val loaded = withContext(Dispatchers.IO) {
                        try {
                            AppDatabase.getDatabase(appCtx)
                                .transactionDao()
                                .getAmortizedExpenseTransactionsByLedgerSync(targetLedgerId)
                                .orEmpty()
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    }
                    amortizedCacheLedgerId = targetLedgerId
                    amortizedCacheRefreshTick = refreshTick
                    amortizedCacheList = loaded
                    isAmortizeViewEnabled = true
                    statsModePrefs.edit().putBoolean("stats_amortize_view", true).apply()
                    isTogglingAmortize = false
                    if (shouldShowAmortizeToggleToast(state.currentMode)) {
                        MiuixToastHelper.showShort(context, "已切换至摊销视角（大额按月均摊）")
                    }
                }
            }
        }
    }

    val isCoui = MiuixTheme.isCoui
    val scrollBehavior = if (isCoui) null else MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberMiuixBackdrop(backgroundColor = bgColor)

    val pagerState = key(state.pagerGeneration) {
        rememberPagerState(initialPage = STATS_CENTER_POSITION, pageCount = { STATS_TOTAL_PAGES })
    }
    val visibleDate = remember(state.currentMode, state.anchorDate, pagerState.currentPage) {
        statsDateForPage(state.currentMode, state.anchorDate, pagerState.currentPage)
    }
    val collapsed by remember(scrollBehavior) {
        androidx.compose.runtime.derivedStateOf {
            scrollBehavior != null && scrollBehavior.state.collapsedFraction > 0.5f
        }
    }
    val topBarTitle = if (collapsed) statsCompactPeriodTitle(state.currentMode, visibleDate) else "统计"

    val sectionAnchor = rememberGlassPopupAnchor()
    var showSectionMenu by remember { mutableStateOf(false) }
    val toolsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Tune)
    val topBarHost = rememberMiuixTopBarActionHost(
        page = TopBarIconPage.STATS,
        viewModel = viewModel,
        fallbackOverflowAnchor = sectionAnchor,
        backdrop = tabBackdrop
    )
    val statsOverflowItems = rememberTopBarOverflowItems(topBarHost)

    CompositionLocalProvider(
        LocalMiuixBackdrop provides tabBackdrop,
        LocalMiuixInRootScaffold provides true
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = bgColor,
            topBar = {
                GlassTopAppBar(
                    title = topBarTitle,
                    backdrop = tabBackdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = tabBackdrop != null,
                    stroke = if (MiuixTheme.isCoui) null else rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke()),
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                        ) {
                            MiuixTopBarActionItems(topBarHost)
                            MiuixTopBarCircleButton(
                                symbol = MiuixIcons.Symbol.More,
                                contentDescription = "更多",
                                onClick = {
                                    HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    showSectionMenu = true
                                },
                                modifier = Modifier.trackPopupAnchor(
                                    sectionAnchor,
                                    cornerRadius = 21.dp,
                                    floating = true
                                )
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            val layerBackdropHostView = LocalView.current
            DisposableEffect(layerBackdropHostView) {
                CardSourceBounds.markBlurHost(layerBackdropHostView)
                onDispose { }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .miuixLayerBackdrop(tabBackdrop)
                    .background(bgColor)
                    .scrollEdgeHaptic()
                    .then(
                        if (scrollBehavior == null) Modifier
                        else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                    )
            ) {
                CompositionLocalProvider(LocalMiuixBackdrop provides null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = innerPadding.calculateTopPadding())
                    ) {
                        MiuixSlidingTabRow(
                            tabs = listOf("年", "月", "周"),
                            selectedTabIndex = state.currentMode,
                            onTabSelected = { newMode ->
                                if (newMode != state.currentMode) {
                                    state.currentMode = newMode
                                    context.getSharedPreferences("stats_prefs", Context.MODE_PRIVATE)
                                        .edit().putInt("stats_time_mode", newMode).apply()
                                    state.anchorDate = visibleDate
                                    state.pagerGeneration++
                                }
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        StatsPeriodNavigator(
                            mode = state.currentMode,
                            date = visibleDate,
                            onPrev = {
                                if (pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                            },
                            onNext = {
                                if (pagerState.currentPage < STATS_TOTAL_PAGES - 1) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                            },
                            onPickDate = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                                MiuixDatePickerHelper.showDatePicker(
                                    context,
                                    visibleDate.year,
                                    visibleDate.monthValue,
                                    visibleDate.dayOfMonth
                                ) { y, m, d ->
                                    state.anchorDate = LocalDate.of(y, m, d)
                                    state.pagerGeneration++
                                }
                            }
                        )

                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.weight(1f)
                        ) { page ->
                            val periodDate = remember(state.currentMode, state.anchorDate, page) {
                                statsDateForPage(state.currentMode, state.anchorDate, page)
                            }
                            val range = remember(state.currentMode, periodDate) {
                                StatsAggregator.periodRangeMillis(state.currentMode, periodDate)
                            }
                            val prevDate = remember(state.currentMode, state.anchorDate, page) {
                                statsDateForPage(state.currentMode, state.anchorDate, page - 1)
                            }
                            val prevRange = remember(state.currentMode, prevDate) {
                                StatsAggregator.periodRangeMillis(state.currentMode, prevDate)
                            }

                            // 所有可见及预加载页统一订阅 LiveData，避免翻页时 currentPage 变化导致数据源切换并闪回 emptyList
                            val live = remember(range[0], range[1], effectiveLedgerId) {
                                viewModel.getSettledTransactionsByRangeLive(range[0], range[1])
                            }
                            val pageTxOrNull: List<Transaction>? = key(live) {
                                live.observeAsState(initial = null).value
                            }
                            val pageTx: List<Transaction> = pageTxOrNull.orEmpty()

                            // 上一期与当前期共用同一 LiveData 查询口径（isSettled=1 + 相同账本范围），修改上期账单后自动刷新环比
                            val prevLive = remember(prevRange[0], prevRange[1], effectiveLedgerId) {
                                viewModel.getSettledTransactionsByRangeLive(prevRange[0], prevRange[1])
                            }
                            val prevTx: List<Transaction>? = key(prevLive) {
                                prevLive.observeAsState(initial = null).value
                            }

                            val snapshot by produceState<StatsSnapshot?>(
                                initialValue = null,
                                state.currentMode,
                                periodDate,
                                pageTxOrNull,
                                prevTx,
                                hideOvertime,
                                monthlyBaseSalary,
                                isAmortizeViewEnabled,
                                activeAmortizedAll
                            ) {
                                val loadedPageTx = pageTxOrNull ?: return@produceState
                                val loadedPrevTx = prevTx ?: return@produceState
                                value = withContext(Dispatchers.Default) {
                                    val effectivePageTx = if (isAmortizeViewEnabled && state.currentMode != 2) {
                                        AmortizationHelper.applyAmortizationView(
                                            loadedPageTx, activeAmortizedAll, state.currentMode, periodDate
                                        )
                                    } else {
                                        loadedPageTx
                                    }
                                    val effectivePrevTx = if (isAmortizeViewEnabled && state.currentMode != 2) {
                                        AmortizationHelper.applyAmortizationView(
                                            loadedPrevTx, activeAmortizedAll, state.currentMode, prevDate
                                        )
                                    } else {
                                        loadedPrevTx
                                    }
                                    StatsAggregator.aggregate(
                                        mode = state.currentMode,
                                        periodDate = periodDate,
                                        transactions = effectivePageTx,
                                        prevTransactions = effectivePrevTx,
                                        hideOvertime = hideOvertime,
                                        monthlyBaseSalary = monthlyBaseSalary
                                    )
                                }
                            }

                            // 周期订阅卡片仅在 RECURRING_DETECTOR 功能开关开启时才执行后台识别，关闭时完全零计算
                            val recurringDetectorEnabled = remember(context) {
                                com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
                                    context,
                                    com.example.budgetapp.ai.AiFeatureFlags.Feature.RECURRING_DETECTOR
                                )
                            }
                            val recurringCandidates by produceState(
                                initialValue = emptyList<RecurringExpenseDetector.Candidate>(),
                                recurringDetectorEnabled,
                                pageTx,
                                prevTx
                            ) {
                                value = if (!recurringDetectorEnabled) {
                                    emptyList()
                                } else {
                                    withContext(Dispatchers.Default) {
                                        RecurringExpenseDetector.detect(pageTx + prevTx.orEmpty())
                                    }
                                }
                            }

                            val snap = snapshot
                            if (snap != null) {
                                StatsPageSections(
                                    snapshot = snap,
                                    recurringCandidates = recurringCandidates,
                                    showOverview = showOverview,
                                    showTrend = showTrend,
                                    showExpensePie = showExpensePie,
                                    showIncomePie = showIncomePie,
                                    showTopExpenses = showTopExpenses,
                                    showFrequentPlaces = showFrequentPlaces,
                                    showRoles = showRoles,
                                    showHabits = showHabits,
                                    showSummary = showSummary,
                                    showTotalBills = showTotalBills,
                                    onOpenAnnualCompare = openAnnualCompare,
                                    bottomClearance = bottomClearance,
                                    amortizeEnabled = isAmortizeViewEnabled,
                                    onToggleAmortize = onToggleAmortize,
                                    onPieSliceClick = { category, type ->
                                        MiuixCategoryListActivity.start(
                                            context,
                                            category,
                                            type,
                                            snap.mode,
                                            snap.periodDate
                                        )
                                    },
                                    onRoleClick = { roleKey ->
                                        MiuixCategoryListActivity.start(
                                            context,
                                            "",
                                            0,
                                            snap.mode,
                                            snap.periodDate,
                                            payerFilter = roleKey
                                        )
                                    },
                                    onExpenseClick = { tx ->
                                        MiuixRecordEditorActivity.startForEdit(context, tx.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        MiuixTopBarActionOverlay(topBarHost)
        MiuixAnchorDropdownMenu(
            show = showSectionMenu,
            onDismissRequest = { showSectionMenu = false },
            anchor = sectionAnchor,
            entries = buildList {
                val overflowIds = statsOverflowItems.map { it.id }.toSet()
                statsOverflowItems.forEach { item ->
                    add(MiuixMenuEntry(label = item.label, icon = item.icon, onClick = item.onClick))
                }
                if (TopBarIconPrefs.STATS_SECTIONS !in overflowIds) {
                    add(
                        MiuixMenuEntry(
                            label = "管理统计板块",
                            icon = MiuixStatsSectionDialogHelper.StatsSectionsIcon,
                            onClick = { MiuixStatsSectionDialogHelper.show(context) { } }
                        )
                    )
                }
                if (TopBarIconPrefs.STATS_TOOLS !in overflowIds) {
                    add(
                        MiuixMenuEntry(
                            label = "效率工具箱",
                            icon = toolsIcon,
                            onClick = { com.example.budgetapp.miuix.MiuixFeatureCenterActivity.start(context) }
                        )
                    )
                }
                if (TopBarIconPrefs.RECORD_SETTINGS !in overflowIds) {
                    add(
                        MiuixMenuEntry(
                            label = "设置",
                            onClick = {
                                context.startActivity(
                                    android.content.Intent(
                                        context,
                                        com.example.budgetapp.ui.SettingsActivity::class.java
                                    )
                                )
                            }
                        )
                    )
                }
            }
        )
        }
        AnnualBillsCompareDialog(
            show = showAnnualBillsDialog,
            years = annualBills,
            loading = annualBillsLoading,
            onDismiss = { showAnnualBillsDialog = false }
        )
    }
}

@Composable
private fun StatsPeriodNavigator(
    mode: Int,
    date: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit
) {
    val hostView = LocalView.current
    val mainText = statsCompactPeriodTitle(mode, date)
    val subText = if (mode == 2) {
        val start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val end = date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val fmt = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
        "${start.format(fmt)} - ${end.format(fmt)}"
    } else {
        null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onPrev()
                },
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.ChevronBackward,
                contentDescription = "上一周期",
                modifier = Modifier.size(18.dp)
            )
        }

        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { onPickDate() }
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = mainText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (subText != null) {
                Text(
                    text = subText,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onNext()
                },
            contentAlignment = Alignment.Center
        ) {
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.ChevronForward,
                contentDescription = "下一周期",
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun StatsPageSections(
    snapshot: StatsSnapshot,
    recurringCandidates: List<RecurringExpenseDetector.Candidate> = emptyList(),
    showOverview: Boolean,
    showTrend: Boolean,
    showExpensePie: Boolean,
    showIncomePie: Boolean,
    showTopExpenses: Boolean,
    showFrequentPlaces: Boolean,
    showRoles: Boolean = true,
    showHabits: Boolean,
    showSummary: Boolean,
    showTotalBills: Boolean = true,
    onOpenAnnualCompare: () -> Unit = {},
    bottomClearance: Dp,
    amortizeEnabled: Boolean = false,
    onToggleAmortize: () -> Unit = {},
    onPieSliceClick: (category: String, type: Int) -> Unit,
    onRoleClick: (roleKey: String) -> Unit = {},
    onExpenseClick: (Transaction) -> Unit
) {
    val hasOverview = showOverview && snapshot.overview != null
    val hasTrend = showTrend && (snapshot.incomeSeries.isNotEmpty() || snapshot.expenseSeries.isNotEmpty())
    val hasExpensePie = showExpensePie && snapshot.expensePieSlices.isNotEmpty()
    val hasIncomePie = showIncomePie && snapshot.incomePieSlices.isNotEmpty()
    val hasTop = showTopExpenses && snapshot.topExpenses.isNotEmpty()
    val hasPlaces = showFrequentPlaces && snapshot.frequentPlaces.isNotEmpty()
    val hasRoles = showRoles && snapshot.roleSummaries.isNotEmpty() && snapshot.totalExpense > 0.001
    val hasHabits = showHabits && (
        (snapshot.mode == 0 && snapshot.heatmapDailyExpenses.isNotEmpty()) ||
            (snapshot.mode != 0 && snapshot.timeSlots.isNotEmpty())
        )
    val hasSummary = showSummary && (
        snapshot.totalExpense > 0.001 || snapshot.totalIncome > 0.001 || snapshot.overtime != null
        )
    val hasTotalBills = showTotalBills && snapshot.billSummary != null
    val insightContext = LocalContext.current
    val aiInsightReady = remember(snapshot.scopeStr, snapshot.periodDate) {
        AiConfig.load(insightContext).isEnabledAndReady &&
            com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
                insightContext,
                com.example.budgetapp.ai.AiFeatureFlags.Feature.STATS_INSIGHT
            )
    }
    val hasAiInsight = aiInsightReady && (snapshot.totalExpense > 0.001 || snapshot.totalIncome > 0.001)
    val recurringEnabled = remember {
        com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
            insightContext,
            com.example.budgetapp.ai.AiFeatureFlags.Feature.RECURRING_DETECTOR
        )
    }
    val hasRecurring = recurringEnabled && recurringCandidates.isNotEmpty()
    val anyVisible = hasOverview || hasAiInsight || hasRecurring || hasTrend || hasExpensePie || hasIncomePie || hasTop || hasPlaces || hasRoles || hasHabits || hasSummary || hasTotalBills

    val statsOverscroll = com.example.budgetapp.miuix.rememberBookaOverscrollEffect()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        overscrollEffect = statsOverscroll,
        flingBehavior = com.example.budgetapp.miuix.rememberBookaScrollFlingBehavior(statsOverscroll),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!anyVisible) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "该周期暂无统计数据",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            return@LazyColumn
        }

        if (hasOverview) {
            item(key = "sec_overview") {
                StatsOverviewCard(
                    overview = snapshot.overview,
                    showAmortizeToggle = snapshot.mode != 2,
                    amortizeEnabled = amortizeEnabled,
                    onToggleAmortize = onToggleAmortize
                )
            }
        }
        if (hasAiInsight) {
            item(key = "sec_ai_insight") {
                StatsAiInsightCard(snapshot = snapshot)
            }
        }
        if (hasTotalBills) {
            item(key = "sec_total_bills") {
                StatsTotalBillsCard(
                    snapshot = snapshot,
                    onOpenAnnualCompare = onOpenAnnualCompare
                )
            }
        }
        if (hasTrend) {
            item(key = "sec_trend") {
                StatsTrendCard(snapshot = snapshot)
            }
        }
        if (hasExpensePie) {
            item(key = "sec_exp_pie") {
                StatsPieCard(
                    title = "支出构成",
                    slices = snapshot.expensePieSlices,
                    type = 0,
                    onSliceClick = { cat -> onPieSliceClick(cat, 0) }
                )
            }
        }
        if (hasIncomePie) {
            item(key = "sec_inc_pie") {
                StatsPieCard(
                    title = "收入构成",
                    slices = snapshot.incomePieSlices,
                    type = 1,
                    onSliceClick = { cat -> onPieSliceClick(cat, 1) }
                )
            }
        }
        if (hasRoles) {
            item(key = "sec_roles") {
                StatsRoleCard(
                    roles = snapshot.roleSummaries,
                    totalExpense = snapshot.totalExpense,
                    onRoleClick = onRoleClick
                )
            }
        }
        if (hasTop) {
            item(key = "sec_top_exp") {
                StatsTopExpensesCard(
                    expenses = snapshot.topExpenses,
                    onExpenseClick = onExpenseClick
                )
            }
        }
        if (hasPlaces) {
            item(key = "sec_places") {
                StatsFrequentPlacesCard(places = snapshot.frequentPlaces)
            }
        }
        if (hasHabits) {
            item(key = "sec_habits") {
                StatsHabitsCard(snapshot = snapshot)
            }
        }
        if (hasSummary) {
            item(key = "sec_summary") {
                StatsSummaryCard(
                    snapshot = snapshot,
                    onCategoryClick = { category, type -> onPieSliceClick(category, type) }
                )
            }
        }
        if (hasRecurring) {
            item(key = "sec_recurring") {
                StatsRecurringSubscriptionsCard(candidates = recurringCandidates)
            }
        }
    }
}

@Composable
private fun StatsOverviewCard(
    overview: StatsOverview,
    showAmortizeToggle: Boolean = false,
    amortizeEnabled: Boolean = false,
    onToggleAmortize: () -> Unit = {}
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 26.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "周期概览",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                if (showAmortizeToggle) {
                    val accent = colors.primary
                    Box(
                        modifier = Modifier
                            .heightIn(min = 26.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (amortizeEnabled) accent.copy(alpha = 0.14f)
                                else colors.onSurfaceVariantSummary.copy(alpha = 0.10f)
                            )
                            .clickable(onClick = onToggleAmortize)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (amortizeEnabled) "摊销视角 ⇄" else "现金流视角 ⇄",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (amortizeEnabled) accent else colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("总支出", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "%.2f", overview.expense)
                        ),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.expenseGreen
                    )
                    overview.expenseMomPct?.let { pct ->
                        val momColor = if (pct <= 0) FinanceColors.expenseGreen else FinanceColors.incomeRed
                        MomPill(
                            text = String.format(
                                Locale.CHINA,
                                "%s %s%.1f%% %s",
                                overview.prevLabel,
                                if (pct >= 0) "+" else "",
                                pct,
                                if (pct >= 0) "↑" else "↓"
                            ),
                            color = momColor
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("总收入", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "%.2f", overview.income)
                        ),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.incomeRed
                    )
                    overview.incomeMomPct?.let { pct ->
                        val momColor = if (pct >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                        MomPill(
                            text = String.format(
                                Locale.CHINA,
                                "%s %s%.1f%% %s",
                                overview.prevLabel,
                                if (pct >= 0) "+" else "",
                                pct,
                                if (pct >= 0) "↑" else "↓"
                            ),
                            color = momColor
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("净结余", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "%s%.2f", if (overview.balance >= 0) "+" else "", overview.balance)
                        ),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (overview.balance >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("日均消费", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "%.2f", overview.dailyAvg)
                        ),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MomPill(text: String, color: Color) {
    MiuixTagBadge(text = text, color = color)
}

@Composable
private fun StatsTrendCard(snapshot: StatsSnapshot) {
    val primaryArgb = MiuixTheme.colorScheme.primary.toArgb()
    val incomeArgb = FinanceColors.incomeRed.toArgb()
    val expenseArgb = FinanceColors.expenseGreen.toArgb()
    val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()
    val summaryTextArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val dividerArgb = MiuixTheme.colorScheme.dividerLine.toArgb()
    val cardSurfaceArgb = MiuixTheme.colorScheme.surfaceContainer.toArgb()
    val context = LocalContext.current
    val isDark = MiuixTheme.isDark
    val chartPrefs = remember(context) {
        context.getSharedPreferences("stats_section_prefs", Context.MODE_PRIVATE)
    }
    var chartStyle by remember(context) {
        mutableStateOf(
            chartPrefs.getString("trend_chart_style", "line")?.takeIf { it == "bar" } ?: "line"
        )
    }
    var selectedX by remember(snapshot) { mutableStateOf<Int?>(null) }
    val neutralHighlightArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f).toArgb()

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "收支趋势",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrendStylePill(
                        label = "折线",
                        selected = chartStyle == "line",
                        onClick = {
                            if (chartStyle != "line") {
                                chartStyle = "line"
                                chartPrefs.edit().putString("trend_chart_style", "line").apply()
                            }
                        }
                    )
                    TrendStylePill(
                        label = "柱状",
                        selected = chartStyle == "bar",
                        onClick = {
                            if (chartStyle != "bar") {
                                chartStyle = "bar"
                                chartPrefs.edit().putString("trend_chart_style", "bar").apply()
                            }
                        }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val idx = selectedX
                if (idx == null) {
                    Text(
                        text = "点击或滑动查看明细",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else {
                    val label = snapshot.customXLabels?.let { labels ->
                        if (idx in 1 until labels.size) labels[idx] else "$idx${snapshot.xSuffix}"
                    } ?: "$idx${snapshot.xSuffix}"
                    val inc = snapshot.incomeSeries[idx] ?: 0.0
                    val exp = snapshot.expenseSeries[idx] ?: 0.0
                    val net = inc - exp
                    val masked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
                    val incText = if (masked) "****" else if (Math.abs(inc) < 0.005) "0.00" else String.format(Locale.CHINA, "+%.2f", inc)
                    val expText = if (masked) "****" else if (Math.abs(exp) < 0.005) "0.00" else String.format(Locale.CHINA, "-%.2f", exp)
                    val netText = if (masked) "****" else if (Math.abs(net) < 0.005) "0.00" else String.format(
                        Locale.CHINA,
                        "%s%.2f",
                        if (net > 0) "+" else "",
                        net
                    )
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "收 $incText",
                        fontSize = 12.sp,
                        color = FinanceColors.incomeRed
                    )
                    Text(
                        text = "支 $expText",
                        fontSize = 12.sp,
                        color = FinanceColors.expenseGreen
                    )
                    Text(
                        text = "净 $netText",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.primary
                    )
                }
            }
            if (chartStyle == "bar") {
                key("trend_bar") {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        factory = { ctx ->
                            BarChart(ctx).apply {
                                description.isEnabled = false
                                axisRight.isEnabled = false
                                axisLeft.setDrawAxisLine(false)
                                axisLeft.enableGridDashedLine(10f, 8f, 0f)
                                xAxis.position = XAxis.XAxisPosition.BOTTOM
                                xAxis.granularity = 1f
                                xAxis.setDrawGridLines(false)
                                xAxis.setDrawAxisLine(false)
                                legend.form = Legend.LegendForm.SQUARE
                                legend.formSize = 8f
                                legend.xEntrySpace = 14f
                                extraBottomOffset = 10f
                                isDragEnabled = false
                                setScaleEnabled(false)
                                isHighlightPerDragEnabled = true
                                marker = null
                            }
                        },
                        update = { chart ->
                            chart.axisLeft.textColor = summaryTextArgb
                            chart.axisLeft.gridColor = dividerArgb
                            chart.xAxis.textColor = summaryTextArgb
                            chart.legend.textColor = summaryTextArgb

                            val inEntries = ArrayList<BarEntry>()
                            val outEntries = ArrayList<BarEntry>()
                            val netEntries = ArrayList<BarEntry>()
                            for (i in 1..snapshot.maxX) {
                                val inc = snapshot.incomeSeries[i] ?: 0.0
                                val exp = snapshot.expenseSeries[i] ?: 0.0
                                if (snapshot.incomeSeries.containsKey(i)) {
                                    inEntries.add(BarEntry(i.toFloat(), inc.toFloat()))
                                }
                                if (snapshot.expenseSeries.containsKey(i)) {
                                    outEntries.add(BarEntry(i.toFloat(), exp.toFloat()))
                                }
                                if (snapshot.incomeSeries.containsKey(i) || snapshot.expenseSeries.containsKey(i)) {
                                    netEntries.add(BarEntry(i.toFloat(), (inc - exp).toFloat()))
                                }
                            }

                            fun buildBarSet(entries: List<BarEntry>, label: String, color: Int): BarDataSet {
                                return BarDataSet(entries, label).apply {
                                    this.color = color
                                    highLightColor = neutralHighlightArgb
                                    highLightAlpha = 70
                                    setDrawValues(false)
                                }
                            }

                            val barData = BarData(
                                buildBarSet(inEntries, "收入", incomeArgb),
                                buildBarSet(outEntries, "支出", expenseArgb),
                                buildBarSet(netEntries, "净收支", primaryArgb)
                            )
                            barData.barWidth = 0.22f
                            chart.data = barData
                            chart.xAxis.axisMinimum = 1f
                            chart.xAxis.axisMaximum = snapshot.maxX.toFloat()
                            chart.xAxis.labelCount = if (snapshot.maxX <= 12) snapshot.maxX else 6
                            chart.xAxis.valueFormatter = trendXFormatter(snapshot)
                            chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                                override fun onValueSelected(e: Entry?, h: Highlight?) {
                                    selectedX = e?.x?.toInt()
                                }

                                override fun onNothingSelected() {
                                    selectedX = null
                                }
                            })
                            chart.invalidate()
                        }
                    )
                }
            } else {
                key("trend_line") {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                factory = { ctx ->
                    LineChart(ctx).apply {
                        description.isEnabled = false
                        axisRight.isEnabled = false
                        axisLeft.setDrawAxisLine(false)
                        axisLeft.enableGridDashedLine(10f, 8f, 0f)
                        xAxis.position = XAxis.XAxisPosition.BOTTOM
                        xAxis.granularity = 1f
                        xAxis.setDrawGridLines(false)
                        xAxis.setDrawAxisLine(false)
                        legend.form = Legend.LegendForm.CIRCLE
                        legend.formSize = 8f
                        legend.xEntrySpace = 14f
                        extraBottomOffset = 10f
                        isDragEnabled = false
                        setScaleEnabled(false)
                        isHighlightPerDragEnabled = true
                        marker = null
                    }
                },
                update = { chart ->
                    chart.axisLeft.textColor = summaryTextArgb
                    chart.axisLeft.gridColor = dividerArgb
                    chart.xAxis.textColor = summaryTextArgb
                    chart.legend.textColor = summaryTextArgb

                    val inEntries = ArrayList<Entry>()
                    val outEntries = ArrayList<Entry>()
                    val netEntries = ArrayList<Entry>()
                    for (i in 1..snapshot.maxX) {
                        val inc = snapshot.incomeSeries[i] ?: 0.0
                        val exp = snapshot.expenseSeries[i] ?: 0.0
                        if (snapshot.incomeSeries.containsKey(i)) inEntries.add(Entry(i.toFloat(), inc.toFloat()))
                        if (snapshot.expenseSeries.containsKey(i)) outEntries.add(Entry(i.toFloat(), exp.toFloat()))
                        if (snapshot.incomeSeries.containsKey(i) || snapshot.expenseSeries.containsKey(i)) {
                            netEntries.add(Entry(i.toFloat(), (inc - exp).toFloat()))
                        }
                    }

                    fun buildSet(entries: List<Entry>, label: String, color: Int, dashed: Boolean): LineDataSet {
                        return LineDataSet(entries, label).apply {
                            highLightColor = neutralHighlightArgb
                            highlightLineWidth = 1.0f
                            setDrawHorizontalHighlightIndicator(false)
                            enableDashedHighlightLine(8f, 6f, 0f)
                            this.color = color
                            setCircleColor(color)
                            circleRadius = 3.2f
                            setDrawCircleHole(true)
                            circleHoleRadius = 1.6f
                            circleHoleColor = cardSurfaceArgb
                            lineWidth = 2.4f
                            setDrawValues(false)
                            mode = LineDataSet.Mode.HORIZONTAL_BEZIER
                            cubicIntensity = 0.18f
                            setDrawFilled(true)
                            val topAlpha = if (isDark) 0x38 else 0x28
                            val topColor = (color and 0x00FFFFFF) or (topAlpha shl 24)
                            fillDrawable = GradientDrawable(
                                GradientDrawable.Orientation.TOP_BOTTOM,
                                intArrayOf(topColor, AndroidColor.TRANSPARENT)
                            )
                            if (dashed) enableDashedLine(10f, 5f, 0f)
                        }
                    }

                    chart.data = LineData(
                        buildSet(inEntries, "收入", incomeArgb, false),
                        buildSet(outEntries, "支出", expenseArgb, false),
                        buildSet(netEntries, "净收支", primaryArgb, true)
                    )
                    chart.xAxis.axisMinimum = 1f
                    chart.xAxis.axisMaximum = snapshot.maxX.toFloat()
                    chart.xAxis.labelCount = if (snapshot.maxX <= 12) snapshot.maxX else 6
                    chart.xAxis.valueFormatter = trendXFormatter(snapshot)
                    chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                            selectedX = e?.x?.toInt()
                        }

                        override fun onNothingSelected() {
                            selectedX = null
                        }
                    })
                    chart.invalidate()
                }
            )
                }
            }
        }
    }
}

private fun trendXFormatter(snapshot: StatsSnapshot): ValueFormatter {
    return object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String {
            val idx = value.toInt()
            if (idx < 1 || idx > snapshot.maxX) return ""
            val labels = snapshot.customXLabels
            if (labels != null) {
                return if (idx in 1 until labels.size) labels[idx] else ""
            }
            return "$idx${snapshot.xSuffix}"
        }
    }
}

@Composable
private fun TrendStylePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    MiuixSelectableChip(
        text = label,
        selected = selected,
        onClick = onClick,
        selectedContainerColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f),
        unselectedContainerColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
        selectedContentColor = MiuixTheme.colorScheme.primary,
        unselectedContentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        selectedFontWeight = FontWeight.SemiBold,
        textStyle = TextStyle(fontSize = 12.sp),
        cornerRadius = 10.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun StatsRoleCard(
    roles: List<StatsRoleSummary>,
    totalExpense: Double,
    onRoleClick: (String) -> Unit
) {
    val expenseColor = FinanceColors.expenseGreen
    val summaryTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val trackColor = MiuixTheme.colorScheme.surfaceContainerHigh
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "按角色统计",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "合计 **** 元"
                    else String.format(Locale.CHINA, "合计 %.2f 元", totalExpense),
                    fontSize = 13.sp,
                    color = summaryTextColor
                )
            }
            roles.forEach { role ->
                val ratio = ((role.amount / totalExpense).coerceIn(0.0, 1.0)).toFloat()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onRoleClick(role.key) }
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = role.label,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${role.count} 笔",
                            fontSize = 12.sp,
                            color = summaryTextColor
                        )
                        Text(
                            text = String.format(Locale.CHINA, "%.1f%%", ratio * 100f),
                            fontSize = 12.sp,
                            color = summaryTextColor
                        )
                        Text(
                            text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "**** 元"
                            else String.format(Locale.CHINA, "%.2f 元", role.amount),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(trackColor)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(expenseColor)
                        )
                    }
                }
            }
            Text(
                text = "角色按账单的付款人标签归集；未填写付款人的账单计入「未指定」，各角色金额合计等于本期支出。点击角色查看对应明细。",
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = summaryTextColor
            )
        }
    }
}

@Composable
private fun StatsPieCard(
    title: String,
    slices: List<StatsPieSlice>,
    type: Int,
    onSliceClick: (String) -> Unit
) {
    val primaryArgb = MiuixTheme.colorScheme.primary.toArgb()
    val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()
    val outlineArgb = MiuixTheme.colorScheme.outline.toArgb()
    val paletteColors = remember(primaryArgb) {
        intArrayOf(
            primaryArgb,
            AndroidColor.parseColor("#FF6B6B"),
            AndroidColor.parseColor("#26A69A"),
            AndroidColor.parseColor("#FFA726"),
            AndroidColor.parseColor("#AB47BC"),
            AndroidColor.parseColor("#42A5F5"),
            AndroidColor.parseColor("#66BB6A"),
            AndroidColor.parseColor("#EC407A"),
            AndroidColor.parseColor("#5C6BC0"),
            AndroidColor.parseColor("#26C6DA")
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                factory = { ctx ->
                    PieChart(ctx).apply {
                        description.isEnabled = false
                        holeRadius = 58f
                        transparentCircleRadius = 62f
                        setTransparentCircleAlpha(25)
                        setHoleColor(AndroidColor.TRANSPARENT)
                        setEntryLabelTextSize(10f)
                        isRotationEnabled = false
                        setUsePercentValues(true)
                        setExtraOffsets(25f, 10f, 25f, 10f)
                        legend.verticalAlignment = Legend.LegendVerticalAlignment.BOTTOM
                        legend.horizontalAlignment = Legend.LegendHorizontalAlignment.CENTER
                        legend.orientation = Legend.LegendOrientation.HORIZONTAL
                        legend.setDrawInside(false)
                        legend.form = Legend.LegendForm.CIRCLE
                        legend.formSize = 8f
                        legend.xEntrySpace = 12f
                    }
                },
                update = { chart ->
                    val entries = ArrayList<PieEntry>()
                    val colors = ArrayList<Int>()
                    var colorIdx = 0
                    for (slice in slices) {
                        entries.add(PieEntry(slice.amount.toFloat(), slice.label))
                        if (slice.isOther) {
                            colors.add(AndroidColor.LTGRAY)
                        } else {
                            colors.add(paletteColors[colorIdx % paletteColors.size])
                            colorIdx++
                        }
                    }

                    val pieSet = PieDataSet(entries, "").apply {
                        this.colors = colors
                        yValuePosition = PieDataSet.ValuePosition.OUTSIDE_SLICE
                        xValuePosition = PieDataSet.ValuePosition.OUTSIDE_SLICE
                        valueLineColor = outlineArgb
                        valueLineWidth = 1.0f
                        sliceSpace = 3f
                        valueLinePart1OffsetPercentage = 80f
                        valueLinePart1Length = 0.3f
                        valueLinePart2Length = 0.8f
                        valueTextSize = 11f
                        valueTextColor = onSurfaceArgb
                        valueFormatter = object : ValueFormatter() {
                            override fun getFormattedValue(value: Float): String =
                                String.format(Locale.CHINA, "%.1f%%", value)
                        }
                    }
                    chart.setCenterTextColor(onSurfaceArgb)
                    chart.setEntryLabelColor(onSurfaceArgb)
                    chart.legend.textColor = onSurfaceArgb
                    chart.data = PieData(pieSet).apply {
                        setValueTextSize(11f)
                        setValueTextColor(onSurfaceArgb)
                    }
                    chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                            val label = (e as? PieEntry)?.label ?: return
                            onSliceClick(label)
                        }

                        override fun onNothingSelected() {}
                    })
                    chart.invalidate()
                }
            )
        }
    }
}

@Composable
private fun StatsTopExpensesCard(
    expenses: List<Transaction>,
    onExpenseClick: (Transaction) -> Unit
) {
    val timeFmt = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "单笔大额 Top 5",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            expenses.forEachIndexed { idx, tx ->
                val catTitle = if (!tx.subCategory.isNullOrBlank()) {
                    "${tx.category ?: "其他"} · ${tx.subCategory.trim()}"
                } else {
                    tx.category ?: "其他"
                }
                val timeStr = Instant.ofEpochMilli(tx.date)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                    .format(timeFmt)
                val note = if (!tx.remark.isNullOrBlank()) tx.remark.trim() else tx.note?.trim().orEmpty()
                val sub = if (note.isEmpty()) timeStr else "$timeStr · $note"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onExpenseClick(tx) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RankBadge(rank = idx + 1)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = catTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = sub,
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "-%.2f", tx.amount)
                        ),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.expenseGreen
                    )
                }
                if (idx < expenses.lastIndex) {
                    HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun StatsFrequentPlacesCard(places: List<StatsFrequentPlace>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "高频去处 Top 5",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            places.forEachIndexed { idx, place ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RankBadge(rank = idx + 1)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = place.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "消费 ${place.visits} 次 · 均单 **** 元"
                            else String.format(Locale.CHINA, "消费 %d 次 · 均单 %.2f 元", place.visits, place.avgAmount),
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "-%.2f", place.totalAmount)
                        ),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = FinanceColors.expenseGreen
                    )
                }
                if (idx < places.lastIndex) {
                    HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.45f))
                }
            }
        }
    }
}

@Composable
private fun RankBadge(rank: Int) {
    val bgAlpha = when (rank) {
        1 -> 0.88f
        2 -> 0.60f
        else -> 0.35f
    }
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.primary.copy(alpha = bgAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = rank.toString(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 2) Color.White else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun StatsHabitsCard(snapshot: StatsSnapshot) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (snapshot.mode == 0) {
                Text(
                    text = "年度消费热力图",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                YearHeatmapCanvas(
                    year = snapshot.periodDate.year,
                    dailyExpenses = snapshot.heatmapDailyExpenses,
                    maxDailyExpense = snapshot.heatmapMaxDay
                )
                Text(
                    text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) {
                        "全年有消费记录 ${snapshot.heatmapActiveDays} 天 · 单日最高 **** 元"
                    } else String.format(
                        Locale.CHINA,
                        "全年有消费记录 %d 天 · 单日最高 %.2f 元",
                        snapshot.heatmapActiveDays,
                        snapshot.heatmapMaxDay
                    ),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                Text(
                    text = "消费时段分布",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                val accent = MiuixTheme.colorScheme.primary
                snapshot.timeSlots.forEachIndexed { idx, slot ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(slot.label, fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface)
                            Text(
                                text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) String.format(Locale.CHINA, "**** 元 (%.1f%%)", slot.percent)
                                else String.format(Locale.CHINA, "%.2f 元 (%.1f%%)", slot.amount, slot.percent),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(accent.copy(alpha = 0.14f))
                        ) {
                            val fraction = (slot.percent / 100.0).toFloat().coerceIn(0.001f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(accent.copy(alpha = if (idx == snapshot.peakTimeSlotIndex) 0.94f else 0.58f))
                            )
                        }
                    }
                }
                val peak = snapshot.timeSlots.getOrNull(snapshot.peakTimeSlotIndex)
                if (peak != null) {
                    Text(
                        text = String.format(
                            Locale.CHINA,
                            "%s消费最集中，共 %d 笔，占总支出的 %.1f%%",
                            peak.label.take(2),
                            peak.count,
                            peak.percent
                        ),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
    }
}

@Composable
private fun YearHeatmapCanvas(
    year: Int,
    dailyExpenses: Map<LocalDate, Double>,
    maxDailyExpense: Double
) {
    val accent = MiuixTheme.colorScheme.primary
    val emptyColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val labelArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val density = LocalDensity.current
    val labelPaint = remember(labelArgb, density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.LEFT
            color = labelArgb
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(106.dp)
    ) {
        val cols = 53
        val gap = 2.dp.toPx()
        val cellSize = ((size.width - gap * (cols - 1)) / cols).coerceAtLeast(2.dp.toPx())
        val corner = (cellSize * 0.3f).coerceAtMost(2.2.dp.toPx())
        val labelH = 14.dp.toPx()
        val startY = labelH
        val minLabelGap = 24.dp.toPx()

        val jan1 = LocalDate.of(year, 1, 1)
        val dec31 = LocalDate.of(year, 12, 31)
        val startDow = jan1.dayOfWeek.value - 1
        var lastLabelMonth = -1
        var lastLabelX = -100f

        var cur = jan1
        var dayIdx = 0
        while (!cur.isAfter(dec31)) {
            val slot = startDow + dayIdx
            val col = slot / 7
            val row = slot % 7
            if (col >= cols) break

            val x = col * (cellSize + gap)
            val y = startY + row * (cellSize + gap)

            if (cur.dayOfMonth == 1 && cur.monthValue != lastLabelMonth) {
                if (x - lastLabelX >= minLabelGap) {
                    drawContext.canvas.nativeCanvas.drawText("${cur.monthValue}月", x, 10.dp.toPx(), labelPaint)
                    lastLabelX = x
                }
                lastLabelMonth = cur.monthValue
            }

            val amount = dailyExpenses[cur] ?: 0.0
            val cellColor = if (amount <= 0.001 || maxDailyExpense <= 0.001) {
                emptyColor
            } else {
                val ratio = amount / maxDailyExpense
                val alpha = when {
                    ratio < 0.2 -> 0.28f
                    ratio < 0.45 -> 0.52f
                    ratio < 0.75 -> 0.75f
                    else -> 1f
                }
                accent.copy(alpha = alpha)
            }
            drawRoundRect(
                color = cellColor,
                topLeft = Offset(x, y),
                size = Size(cellSize, cellSize),
                cornerRadius = CornerRadius(corner, corner)
            )
            cur = cur.plusDays(1)
            dayIdx++
        }
    }
}

@Composable
private fun StatsSummaryCard(
    snapshot: StatsSnapshot,
    onCategoryClick: (category: String, type: Int) -> Unit = { _, _ -> }
) {
    val expenseColor = FinanceColors.expenseGreen
    val incomeColor = FinanceColors.incomeRed
    val trackColor = MiuixTheme.colorScheme.surfaceContainerHigh
    val summaryTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${snapshot.scopeStr}消费",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                if (snapshot.totalExpense > 0.001) {
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "-%.2f", snapshot.totalExpense)
                        ),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = expenseColor
                    )
                }
            }
            if (snapshot.totalExpense <= 0.001) {
                Text("暂无消费记录", fontSize = 13.5.sp, color = summaryTextColor)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    snapshot.topExpenseCategories.forEachIndexed { idx, (cat, amt) ->
                        val ratio = ((amt / snapshot.totalExpense).coerceIn(0.0, 1.0)).toFloat()
                        SummaryCategoryBarRow(
                            rank = idx + 1,
                            category = cat,
                            amountText = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "**** 元"
                            else String.format(Locale.CHINA, "%.2f 元", amt),
                            percentText = String.format(Locale.CHINA, "%.1f%%", ratio * 100f),
                            ratio = ratio,
                            barColor = expenseColor,
                            trackColor = trackColor,
                            onClick = { onCategoryClick(cat, 0) }
                        )
                    }
                }
                Text(
                    text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "日均消费 **** 元"
                    else String.format(Locale.CHINA, "日均消费 %.2f 元", snapshot.dailyAvgExpense),
                    fontSize = 12.sp,
                    color = summaryTextColor
                )
            }

            if (snapshot.totalIncome > 0.001) {
                HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${snapshot.scopeStr}收入",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "+%.2f", snapshot.totalIncome)
                        ),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = incomeColor
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    snapshot.topIncomeCategories.forEachIndexed { idx, (cat, amt) ->
                        val ratio = ((amt / snapshot.totalIncome).coerceIn(0.0, 1.0)).toFloat()
                        SummaryCategoryBarRow(
                            rank = idx + 1,
                            category = cat,
                            amountText = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "**** 元"
                            else String.format(Locale.CHINA, "%.2f 元", amt),
                            percentText = String.format(Locale.CHINA, "%.1f%%", ratio * 100f),
                            ratio = ratio,
                            barColor = incomeColor,
                            trackColor = trackColor,
                            onClick = { onCategoryClick(cat, 1) }
                        )
                    }
                }
                if (snapshot.mode == 0 || snapshot.mode == 1) {
                    val balance = snapshot.totalIncome - snapshot.totalExpense
                    val label = if (snapshot.mode == 0) "本年结余" else "本月结余"
                    Text(
                        text = buildAnnotatedString {
                            append("$label ")
                            withStyle(SpanStyle(color = if (balance >= 0) incomeColor else expenseColor, fontWeight = FontWeight.Medium)) {
                                append(
                                    if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "**** 元"
                                    else String.format(Locale.CHINA, "%s%.2f 元", if (balance > 0) "+" else "", balance)
                                )
                            }
                        },
                        fontSize = 12.sp,
                        color = summaryTextColor
                    )
                }
            }

            snapshot.overtime?.let { ot ->
                HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${snapshot.scopeStr}加班",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                            String.format(Locale.CHINA, "+%.2f", ot.totalIncome)
                        ),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = incomeColor
                    )
                }
                Text(
                    text = buildAnnotatedString {
                        append(String.format(Locale.CHINA, "共计 %.1f 小时（工作日 %.1f / 节假日 %.1f）", ot.totalHours, ot.weekdayHours, ot.holidayHours))
                        ot.estimatedMonthlySalary?.let { salary ->
                            append(
                                if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "\n本月预估工资 **** 元"
                                else String.format(Locale.CHINA, "\n本月预估工资 %.2f 元", salary)
                            )
                        }
                    },
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = summaryTextColor
                )
            }
        }
    }
}

@Composable
private fun SummaryCategoryBarRow(
    rank: Int,
    category: String,
    amountText: String,
    percentText: String,
    ratio: Float,
    barColor: Color,
    trackColor: Color,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(barColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = rank.toString(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = barColor
                )
            }
            Text(
                text = category,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = percentText,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Text(
                text = amountText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(trackColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun StatsAiInsightCard(snapshot: StatsSnapshot) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val periodKey = remember(snapshot.mode, snapshot.periodDate) {
        AiInsightsManager.buildPeriodKey(snapshot)
    }
    var insightText by remember(periodKey) {
        mutableStateOf(AiInsightsManager.getCachedInsight(context, snapshot)?.text)
    }
    var isFresh by remember(periodKey, snapshot.totalExpense, snapshot.totalIncome) {
        val cached = AiInsightsManager.getCachedInsight(context, snapshot)
        mutableStateOf(AiInsightsManager.isCacheFresh(cached, snapshot))
    }
    var loading by remember(periodKey) { mutableStateOf(false) }
    var errorMsg by remember(periodKey) { mutableStateOf<String?>(null) }

    fun triggerGenerate(force: Boolean) {
        if (loading) return
        loading = true
        errorMsg = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { AiInsightsManager.generateInsight(context, snapshot, forceRefresh = force) }
            }
            loading = false
            result.onSuccess { text ->
                insightText = text
                isFresh = true
            }.onFailure { err ->
                errorMsg = err.message?.takeIf { it.isNotBlank() } ?: "生成失败，请稍后重试"
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "AI 账单解读",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            val actionLabel = when {
                loading -> "生成中…"
                insightText == null || !isFresh -> "生成解读"
                else -> "重新生成"
            }
            Text(
                text = actionLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (loading) MiuixTheme.colorScheme.onSurfaceVariantSummary
                else MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !loading) {
                        triggerGenerate(force = insightText != null && isFresh)
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        when {
            !errorMsg.isNullOrBlank() -> {
                Text(
                    text = errorMsg!!,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error
                )
            }
            !insightText.isNullOrBlank() && isFresh -> {
                Text(
                    text = insightText!!,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
            loading -> {
                Text(
                    text = "正在根据本周期聚合统计生成解读…",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            else -> {
                Text(
                    text = "仅上传本周期聚合收支统计（不含单笔明细），点击右上角生成 3–4 句简短解读。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun StatsRecurringSubscriptionsCard(
    candidates: List<RecurringExpenseDetector.Candidate>
) {
    val shown = remember(candidates) { candidates.take(5) }
    val totalYearly = remember(candidates) { candidates.sumOf { it.estimatedYearlyCost } }

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "发现隐形订阅",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "预计年化 ¥${String.format(Locale.US, "%.0f", totalYearly)}",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            shown.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.merchant,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.priceIncreased) {
                                Text(
                                    text = "涨价",
                                    fontSize = 10.sp,
                                    color = MiuixTheme.colorScheme.error,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MiuixTheme.colorScheme.error.copy(alpha = 0.12f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Text(
                            text = "${item.cycle.label} · ${item.category} · 已扣 ${item.count} 次",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = com.example.budgetapp.util.PrivacyMaskManager.mask("¥${String.format(Locale.US, "%.2f", item.latestAmount)}"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
