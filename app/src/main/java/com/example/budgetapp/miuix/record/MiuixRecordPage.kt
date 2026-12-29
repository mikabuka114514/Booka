package com.example.budgetapp.miuix.record

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.budgetapp.R
import com.example.budgetapp.aa.AaQuickRecordHelper
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_SIZE_SP
import com.example.budgetapp.miuix.MIUIX_MODULE_TITLE_WEIGHT
import com.example.budgetapp.miuix.MiuixAaLedgerActivity
import com.example.budgetapp.miuix.MiuixDateDetailActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixModuleContentTopSpacing
import com.example.budgetapp.miuix.MiuixModuleTopBarContentOffset
import com.example.budgetapp.miuix.MiuixModuleTopBarHeight
import com.example.budgetapp.miuix.MiuixModuleTitleStartPadding
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionItems
import com.example.budgetapp.miuix.MiuixTopBarActionOverlay
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.rememberMiuixTopBarActionHost
import com.example.budgetapp.miuix.rememberTopBarOverflowItems
import com.example.budgetapp.miuix.TopBarOverflowItem
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.miuix.rememberSymbolImageVector
import com.example.budgetapp.design.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import com.example.budgetapp.miuix.rememberMiuixBackdrop
import com.example.budgetapp.miuix.miuixLayerBackdrop
import com.example.budgetapp.design.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import com.example.budgetapp.miuix.trackPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.example.budgetapp.miuix.isMiuixDarkTheme
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.QuickAddButtonPlacement
import com.example.budgetapp.util.RecordEntryGesturePrefs
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Settings
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.function.BooleanSupplier
import java.util.function.Consumer

internal fun relativeCalendarDateLabel(today: LocalDate, date: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days > 0 -> "${days}天后"
        days < 0 -> "${-days}天前"
        else -> "今天"
    }
}

// 记账页顶栏不可折叠（scrollBehavior = null），官方 GlassTopAppBar 大标题上方预留的
// CollapsedHeight（52dp）折叠行除了右上角按钮外全是留白，导致「12月 / 9天前」掉在按钮
// 下方一整行，页面顶部空出一大截。把顶栏内容整体上移，让大标题块与右侧按钮顶部对齐
// （上移量 = 折叠行高 − 按钮在折叠行里的上边距），并把顶栏高度同步收紧，日历区随之上移；
// 操作按钮用等量 offset 抵消，保持原位置不动。
private val RecordTopBarTitleLift =
    TopAppBarDefaults.CollapsedHeight -
        (TopAppBarDefaults.CollapsedHeight - GlassTopAppBarDefaults.ButtonSize) / 2f

private val recordLunarCache = java.util.concurrent.ConcurrentHashMap<LocalDate, String>()

private fun snapshotRecordLunar(firstDay: LocalDate, endDay: LocalDate): Map<LocalDate, String> {
    if (recordLunarCache.isEmpty()) return emptyMap()
    return buildMap {
        var d = firstDay
        while (d < endDay) {
            recordLunarCache[d]?.let { put(d, it) }
            d = d.plusDays(1)
        }
    }
}

private fun resolveRecordLunarRange(firstDay: LocalDate, endDay: LocalDate): Map<LocalDate, String> {
    return buildMap {
        var d = firstDay
        while (d < endDay) {
            val text = recordLunarCache[d] ?: CalendarDateUtils.getLunarText(d).also {
                recordLunarCache[d] = it
            }
            put(d, text)
            d = d.plusDays(1)
        }
    }
}

private fun Modifier.blockCalendarInput(): Modifier = clearAndSetSemantics { }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }

@Stable
class MiuixRecordTabState(context: Context) {
    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    var today by mutableStateOf(LocalDate.now())
    internal var dateSelection by mutableStateOf(CalendarDateSelection(today))
    internal var mode by mutableStateOf(CalendarMode.MONTH)
    internal val yearTransition = RecordYearTransition(YearMonth.from(dateSelection.date), null)
    var filter by mutableIntStateOf(resolveDefaultFilter(context, prefs))
    var heatmapEnabled by mutableStateOf(RecordHeatmapPrefs.isEnabled(prefs))
    var heatmapMetric by mutableIntStateOf(RecordHeatmapPrefs.metric(prefs))
    var dayAmountMode by mutableIntStateOf(RecordHeatmapPrefs.dayAmountMode(prefs))
    var hideOvertime by mutableStateOf(ThemeConfig.isHideOvertimeEnabled(context))
    var aaTakeoverLedgerId by mutableLongStateOf(AaQuickRecordHelper.getTakeoverLedgerId(context))
    var renewalItems by mutableStateOf(AssistantConfig(context).renewalList.toList())
    var budgetRevision by mutableIntStateOf(0)
    var yearDataRevision by mutableIntStateOf(0)
    internal var quickRecordShow by mutableStateOf(false)
    internal var quickRecordSession by mutableIntStateOf(0)
    internal var quickRecordInitialDate by mutableStateOf(dateSelection.date)

    internal fun openQuickRecord(date: LocalDate) {
        quickRecordInitialDate = date
        quickRecordSession++
        quickRecordShow = true
    }

    internal fun dismissQuickRecord() {
        quickRecordShow = false
    }

    fun refresh(context: Context) {
        today = LocalDate.now()
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(context)
        heatmapEnabled = RecordHeatmapPrefs.isEnabled(prefs)
        heatmapMetric = RecordHeatmapPrefs.metric(prefs)
        dayAmountMode = RecordHeatmapPrefs.dayAmountMode(prefs)
        if (hideOvertime && filter in 3..4) filter = heatmapMetric
        if (filter in 0..2) filter = heatmapMetric
        aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(context)
        renewalItems = AssistantConfig(context).renewalList.toList()
        budgetRevision++
        invalidateRecordYearMonthsCache()
        yearDataRevision++
    }

    private fun resolveDefaultFilter(context: Context, prefs: SharedPreferences): Int {
        return initialRecordFilter(prefs, ThemeConfig.isHideOvertimeEnabled(context))
    }
}

@Composable
fun MiuixRecordTabScreen(
    viewModel: FinanceViewModel,
    state: MiuixRecordTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val activity = context as? Activity
    val prefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }

    LaunchedEffect(refreshTick) {
        state.refresh(context)
    }

    var detailBillId by remember { mutableIntStateOf(0) }
    var showDisplayMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    val displayMenuAnchor = rememberGlassPopupAnchor()
    val viewMenuAnchor = rememberGlassPopupAnchor()
    val recordTopBarHost = rememberMiuixTopBarActionHost(
        page = TopBarIconPage.RECORD,
        viewModel = viewModel,
        fallbackOverflowAnchor = displayMenuAnchor
    )

    // 点击账单：打开「账单详情」底部弹窗（编辑入口在弹窗内），不再直接进入编辑页。
    val openBill: (Transaction) -> Unit = { tx -> detailBillId = tx.id }

    val selectedDate = state.dateSelection.date
    val month = YearMonth.from(selectedDate)
    val stage = state.yearTransition.stage

    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()

    BackHandler(enabled = stage != YearStage.MONTH && lifecycleState == Lifecycle.State.RESUMED) {
        if (state.yearTransition.stage == YearStage.YEAR) {
            state.mode = CalendarMode.MONTH
            state.yearTransition.beginLeaving(selectedDate.monthValue, CalendarMode.MONTH)
        }
    }
    LaunchedEffect(stage) {
        if (stage != YearStage.ENTERING && stage != YearStage.LEAVING) return@LaunchedEffect
        withFrameNanos { }
        val entering = stage == YearStage.ENTERING
        state.yearTransition.animate(entering)
        state.yearTransition.stage = if (entering) YearStage.YEAR else YearStage.MONTH
    }

    val currentView = if (stage == YearStage.YEAR || stage == YearStage.ENTERING) {
        RecordViewMode.YEAR
    } else when (state.mode) {
        CalendarMode.WEEK -> RecordViewMode.WEEK
        CalendarMode.STRETCHED -> RecordViewMode.STRETCHED
        CalendarMode.MONTH -> RecordViewMode.MONTH
    }
    val selectView: (RecordViewMode) -> Unit = { target ->
        when (state.yearTransition.stage) {
            YearStage.MONTH -> when (target) {
                RecordViewMode.YEAR -> {
                    state.yearTransition.beginEntering(month.year, month.monthValue, state.mode)
                }
                RecordViewMode.MONTH -> state.mode = CalendarMode.MONTH
                RecordViewMode.WEEK -> state.mode = CalendarMode.WEEK
                RecordViewMode.STRETCHED -> state.mode = CalendarMode.STRETCHED
            }
            YearStage.YEAR -> if (target != RecordViewMode.YEAR) {
                val next = when (target) {
                    RecordViewMode.WEEK -> CalendarMode.WEEK
                    RecordViewMode.STRETCHED -> CalendarMode.STRETCHED
                    else -> CalendarMode.MONTH
                }
                state.mode = next
                state.yearTransition.beginLeaving(selectedDate.monthValue, next)
            }
            YearStage.ENTERING, YearStage.LEAVING -> Unit
        }
    }

    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == AaQuickRecordHelper.KEY_TAKEOVER_LEDGER_ID) {
                state.aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(context)
            } else if (key == "is_budget_enabled" || key == "is_detailed_budget_enabled" ||
                key == "monthly_budget" || key.startsWith("budget_")
            ) {
                state.budgetRevision++
            } else if (key == RecordHeatmapPrefs.KEY_ENABLED) {
                state.heatmapEnabled = RecordHeatmapPrefs.isEnabled(prefs)
            } else if (key == RecordHeatmapPrefs.KEY_METRIC) {
                state.heatmapMetric = RecordHeatmapPrefs.metric(prefs)
                if (state.filter in 0..2) state.filter = state.heatmapMetric
            } else if (key == RecordHeatmapPrefs.KEY_DAY_AMOUNT_MODE) {
                state.dayAmountMode = RecordHeatmapPrefs.dayAmountMode(prefs)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val isCoui = MiuixTheme.isCoui
    val dark = MiuixTheme.isDark
    val colors = MiuixTheme.colorScheme
    val monet = !isCoui && ThemeConfig.getMiuixColorSource(context) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
    val calendarBackground = when {
        isCoui -> colors.background
        dark -> Color.Black
        monet -> colors.surface
        else -> Color.White
    }
    val summaryBackground = if (isCoui || monet || dark) colors.surfaceContainer else Color.White
    val drawerBackground = when {
        isCoui -> colors.background
        dark -> Color.Black
        else -> colors.surface
    }

    val zone = ZoneId.systemDefault()
    var anchorMonth by remember { mutableStateOf(month) }
    // 避免在组合期直接写状态触发二次重组，改由 LaunchedEffect 在副作用阶段更新锚点
    LaunchedEffect(month) {
        if (ChronoUnit.MONTHS.between(anchorMonth, month) !in -2L..2L) {
            anchorMonth = month
        }
    }
    // 预取窗口收窄为 anchorMonth 前后各 2 个月网格：仍完整覆盖 ±2 内的当前查看月份整月范围
    val firstDay = monthGridStart(anchorMonth.minusMonths(2))
    val endDay = monthGridStart(anchorMonth.plusMonths(2)).plusWeeks(monthRows(anchorMonth.plusMonths(2)).toLong())
    val source = remember(firstDay, endDay, zone) {
        viewModel.observeTransactionsInRange(
            firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
            endDay.atStartOfDay(zone).toInstant().toEpochMilli() - 1
        )
    }
    val transactions = key(source) { source.observeAsState().value }
    // 年视图仅在非月态组合显示：月视图日常记账不再全清年缓存或触发年视图重查；
    // 年视图打开或年视图展示期间数据变化时，仅精准失效当前年份缓存并驱动当前年份刷新。
    LaunchedEffect(transactions, stage, month.year) {
        if (transactions != null && stage != YearStage.MONTH) {
            invalidateRecordYearMonthsCacheForYear(month.year)
            state.yearDataRevision++
        }
    }
    val loadedLedger by produceState<Pair<ClosedRange<LocalDate>, RecordCalendarLedger>?>(
        null, transactions, firstDay, endDay, zone
    ) {
        if (transactions != null) {
            value = (firstDay..endDay.minusDays(1)) to withContext(Dispatchers.Default) {
                RecordCalendarLedger.from(transactions, zone)
            }
        }
    }
    val ledger = loadedLedger?.second ?: RecordCalendarLedger.Empty

    val budgetEnabled = remember(state.budgetRevision) { prefs.getBoolean("is_budget_enabled", false) }
    val showBudgetDates = remember(state.budgetRevision) {
        budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)
    }
    val showBudgetCard = remember(state.budgetRevision) {
        budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)
    }
    val monthlyBudgets = remember(firstDay, endDay, state.budgetRevision) {
        if (!showBudgetDates && !showBudgetCard) emptyMap() else {
            val lastMonth = YearMonth.from(endDay.minusDays(1))
            generateSequence(YearMonth.from(firstDay)) { it.plusMonths(1) }
                .takeWhile { it <= lastMonth }
                .associateWith { MonthlyBudget.resolve(context, it) }
        }
    }
    val dailyBudgets = remember(loadedLedger, monthlyBudgets) {
        if (monthlyBudgets.isEmpty()) emptyMap() else loadedLedger?.let { (dates, data) ->
            buildMap {
                generateSequence(dates.start) { it.plusDays(1) }.takeWhile { it <= dates.endInclusive }
                    .forEach { date ->
                        recordDayBudget(date, monthlyBudgets, data.dailyTotals[date])?.let { put(date, it) }
                    }
            }
        }.orEmpty()
    }
    val assets by viewModel.allAssets.observeAsState(emptyList())
    val assetsById = remember(assets) { assets.orEmpty().associateBy { it.id } }
    val dayBills = ledger.billsByDay[selectedDate].orEmpty()
    val detailBill = remember(detailBillId, dayBills) {
        if (detailBillId == 0) null else dayBills.firstOrNull { it.id == detailBillId }
    }
    val initialLunar = remember(firstDay, endDay) { snapshotRecordLunar(firstDay, endDay) }
    val lunar by produceState(initialLunar, firstDay, endDay) {
        value = withContext(Dispatchers.Default) { resolveRecordLunarRange(firstDay, endDay) }
    }
    val density = LocalDensity.current
    val recordOverflowItems = rememberTopBarOverflowItems(recordTopBarHost)
    val topBarTitleLiftPx = with(density) { RecordTopBarTitleLift.roundToPx() }

    // 记账页使用独立的页面级 backdrop 作为弹层玻璃的采样源，与资产/明细/统计页保持一致：
    // 若复用外层 MiuixMainShell 的 rootBackdrop，弹层节点本身位于祖先 layerBackdrop 的录制子树内，
    // Miuix 会跳过该次采样，导致菜单完全没有背景（透明直接叠在日历上）。
    val pageBackdrop = rememberMiuixBackdrop(backgroundColor = drawerBackground)
    CompositionLocalProvider(
        LocalMiuixBackdrop provides pageBackdrop,
        LocalMiuixInRootScaffold provides true
    ) {
        Box(Modifier.fillMaxSize()) {
            val title = if (month.year == state.today.year) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
            val relativeDate = relativeCalendarDateLabel(state.today, selectedDate)
            // 官方 GlassTopAppBar：自带大标题/副标题排版、背景带与按钮的玻璃材质继承；
            // 原过渡中月标题先淡出（进度 0→0.42）、年标题再淡入（0.42→0.90），两段不重叠，
            // 因此以年标题透明度是否已启动来切换官方标题文本：切换瞬间透明度为 0，不会跳变。
            val isYearTitle = stage == YearStage.YEAR ||
                (stage != YearStage.MONTH && state.yearTransition.yearTitleAlpha > 0f)
            val topBarTitle = if (isYearTitle) state.yearTransition.year.toString() else title
            // 副标题始终保留占位：今天显示「今天」，年视图用空格占位。副标题一旦变空，
            // 官方 GlassTopAppBar 会少掉副标题行与底部间距，滑到当月（选中今天）或进出年视图时
            // 顶栏突然变矮，整页内容跟着上下位移一截。
            Scaffold(
                containerColor = drawerBackground,
                topBar = {
                    GlassTopAppBar(
                        title = topBarTitle,
                        largeTitle = topBarTitle,
                        subtitle = if (isYearTitle) " " else relativeDate,
                        // Miuix 用上移量压掉 GlassTopAppBar 预留的 52dp 折叠行；
                        // COUI 大标题顶栏本身没有这行留白，继续上移会把状态栏内边距一起抵消，
                        // 导致标题钻进状态栏。COUI 下保持顶栏原始布局高度。
                        contentModifier = if (isCoui) {
                            Modifier
                        } else {
                            Modifier.layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val lift = topBarTitleLiftPx.coerceAtMost(placeable.height)
                                layout(placeable.width, placeable.height - lift) {
                                    placeable.placeRelative(0, -lift)
                                }
                            }
                        },
                        backdrop = pageBackdrop,
                        progressiveBlur = pageBackdrop != null,
                        scrollBehavior = null,
                        bandBrush = if (isCoui) null else GlassTopAppBarDefaults.bandBrush(calendarBackground),
                        titleAlpha = {
                            if (isYearTitle) state.yearTransition.yearTitleAlpha else state.yearTransition.monthTitleAlpha
                        },
                        stroke = if (isCoui) null else rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke()),
                        actions = {
                            Row(
                                modifier = Modifier
                                    .padding(end = MiuixTopBarActionEdgePadding)
                                    .offset(y = if (isCoui) 0.dp else RecordTopBarTitleLift),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
                            ) {
                                MiuixTopBarActionItems(recordTopBarHost)
                                MiuixTopBarCircleButton(
                                    symbol = currentView.symbol,
                                    contentDescription = "切换视图",
                                    onClick = { showViewMenu = true },
                                    modifier = Modifier.trackPopupAnchor(
                                        viewMenuAnchor,
                                        cornerRadius = 21.dp,
                                        floating = true
                                    )
                                )
                                MiuixTopBarCircleButton(
                                    symbol = MiuixIcons.Symbol.More,
                                    contentDescription = "更多",
                                    onClick = { showDisplayMenu = true },
                                    modifier = Modifier.trackPopupAnchor(
                                        displayMenuAnchor,
                                        cornerRadius = 21.dp,
                                        floating = true
                                    )
                                )
                            }
                        }
                    )
                }
            ) { innerPadding ->
                val backdropHostView = LocalView.current
                DisposableEffect(backdropHostView) {
                    CardSourceBounds.markBlurHost(backdropHostView)
                    onDispose { }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .miuixLayerBackdrop(pageBackdrop)
                        .background(drawerBackground)
                        .clipToBounds()
                        .padding(top = innerPadding.calculateTopPadding())
                ) {
                    CompositionLocalProvider(LocalMiuixBackdrop provides null) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val yearContentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = MiuixModuleContentTopSpacing,
                                bottom = bottomClearance
                            )
                            val defaultWeekHeaderHeightPx = with(density) { (MiuixModuleContentTopSpacing + 32.dp).roundToPx() }
                            var weekHeaderHeightPx by remember(defaultWeekHeaderHeightPx) {
                                mutableIntStateOf(defaultWeekHeaderHeightPx)
                            }
                            val transitionGeometry = with(density) {
                                yearTransitionGeometry(
                                    contentWidth = constraints.maxWidth.toFloat(),
                                    contentHeight = constraints.maxHeight.toFloat(),
                                    weekHeaderHeight = weekHeaderHeightPx.toFloat(),
                                    yearPaddingLeft = 12.dp.toPx(),
                                    yearPaddingRight = 12.dp.toPx(),
                                    yearPaddingTop = MiuixModuleContentTopSpacing.toPx(),
                                    yearPaddingBottom = bottomClearance.toPx(),
                                    tileHorizontalPadding = 10.dp.toPx(),
                                    monthHorizontalPadding = 16.dp.toPx(),
                                    anchorMonth = state.yearTransition.anchorMonth,
                                )
                            }
                            Layout(
                                modifier = Modifier.fillMaxSize(),
                                content = {
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .clip(
                                                RoundedCornerShape(
                                                    topStart = recordCalendarSurfaceCorner,
                                                    topEnd = recordCalendarSurfaceCorner
                                                )
                                            )
                                            .background(calendarBackground)
                                    ) {}
                                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = state.yearTransition.yearAlpha }) {
                                        if (stage != YearStage.MONTH) {
                                            Box(Modifier.matchParentSize().background(calendarBackground))
                                        }
                                    }
                                    ThreeStateCalendar(
                                        modifier = Modifier.fillMaxSize()
                                            .then(if (stage == YearStage.MONTH) Modifier else Modifier.blockCalendarInput()),
                                        selection = state.dateSelection,
                                        today = state.today,
                                        mode = state.mode,
                                        yearTransition = state.yearTransition,
                                        yearTransitionGeometry = transitionGeometry,
                                        onMode = { state.mode = it },
                                        onPageDate = {
                                            if (state.yearTransition.stage == YearStage.MONTH) {
                                                state.dateSelection = CalendarDateSelection(it)
                                            }
                                        },
                                        onSelectDate = { date ->
                                            if (date != selectedDate) {
                                                state.dateSelection = CalendarDateSelection(date, animateOutline = date != state.today)
                                            } else if (date != state.today) {
                                                MiuixDateDetailActivity.start(context, date)
                                            }
                                        },
                                        summaries = ledger.dailyTotals,
                                        dailyBudgets = dailyBudgets,
                                        showBudgetDates = showBudgetDates,
                                        showBudgetCard = showBudgetCard,
                                        budgetLoaded = loadedLedger?.first?.contains(selectedDate) == true,
                                        heatmapEnabled = state.heatmapEnabled,
                                        heatmapMetric = state.heatmapMetric,
                                        dayAmountMode = state.dayAmountMode,
                                        lunar = lunar,
                                        monthly = ledger.monthlyTotals[month] ?: RecordCalendarTotals(),
                                        filter = state.filter,
                                        hideOvertime = state.hideOvertime,
                                        onFilter = { value ->
                                            if (!(value == 3 && state.hideOvertime)) {
                                                if (value != 3) {
                                                    // 0 结余 / 1 收入 / 2 支出：同时作为热力图指标
                                                    state.heatmapMetric = value
                                                    state.filter = value
                                                    prefs.edit().putInt(RecordHeatmapPrefs.KEY_METRIC, value).apply()
                                                } else {
                                                    val next = when (state.filter) {
                                                        3 -> 4
                                                        4 -> 3
                                                        else -> prefs.getInt("overtime_display_mode", 3)
                                                    }
                                                    if (state.filter in 3..4) prefs.edit().putInt("overtime_display_mode", next).apply()
                                                    state.filter = next
                                                }
                                            }
                                        },
                                        renewalItems = state.renewalItems,
                                        bills = dayBills,
                                        assets = assetsById,
                                        bottomClearance = bottomClearance,
                                        calendarBackground = calendarBackground,
                                        drawerBackground = drawerBackground,
                                        summaryBackground = summaryBackground,
                                        openBill = openBill,
                                        billActions = { detailBillId = it.id },
                                        onAddBill = {
                                            HapticUtils.tap(hostView)
                                            MiuixRecordEditorActivity.startForNew(context, selectedDate)
                                        }
                                    )
                                    Box(Modifier.fillMaxSize()) {
                                        if (stage != YearStage.MONTH) {
                                            RecordYearOverview(
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = yearContentPadding,
                                                transition = state.yearTransition,
                                                geometry = transitionGeometry,
                                                today = state.today,
                                                dataRevision = state.yearDataRevision,
                                                onMonthSelected = { ym ->
                                                    if (state.yearTransition.stage == YearStage.YEAR) {
                                                        val target = ym.atDay(selectedDate.dayOfMonth.coerceAtMost(ym.lengthOfMonth()))
                                                        state.dateSelection = CalendarDateSelection(target)
                                                        state.mode = CalendarMode.MONTH
                                                        state.yearTransition.beginLeaving(target.monthValue, CalendarMode.MONTH)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .padding(top = MiuixModuleContentTopSpacing)
                                            .graphicsLayer { alpha = state.yearTransition.monthTitleAlpha }
                                            .then(if (stage == YearStage.MONTH) Modifier else Modifier.clearAndSetSemantics { })
                                    ) {
                                        CalendarWeekHeader()
                                    }
                                }
                            ) { measurables, bounds ->
                                val weekHeader = measurables[4].measure(bounds.copy(minHeight = 0))
                                if (weekHeaderHeightPx != weekHeader.height) weekHeaderHeightPx = weekHeader.height
                                val weekHeaderBackdrop = measurables[0].measure(
                                    bounds.copy(minHeight = weekHeader.height, maxHeight = weekHeader.height)
                                )
                                val yearBackdrop = measurables[1].measure(bounds)
                                val calendarHeight = (bounds.maxHeight - weekHeader.height).coerceAtLeast(0)
                                val calendar = measurables[2].measure(
                                    bounds.copy(minHeight = calendarHeight, maxHeight = calendarHeight)
                                )
                                val yearOverview = measurables[3].measure(bounds)
                                layout(bounds.maxWidth, bounds.maxHeight) {
                                    weekHeaderBackdrop.placeRelative(0, 0)
                                    yearBackdrop.placeRelative(0, 0)
                                    calendar.placeRelative(0, weekHeader.height)
                                    yearOverview.placeRelative(0, 0)
                                    weekHeader.placeRelative(0, 0)
                                }
                            }
                        }
                    }
                }
            }
            MiuixTopBarActionOverlay(recordTopBarHost)

            RecordDisplayMenu(
                show = showDisplayMenu,
                onDismissRequest = { showDisplayMenu = false },
                anchor = displayMenuAnchor,
                heatmapEnabled = state.heatmapEnabled,
                heatmapMetric = state.heatmapMetric,
                dayAmountMode = state.dayAmountMode,
                onToggleHeatmap = {
                    val next = !state.heatmapEnabled
                    state.heatmapEnabled = next
                    prefs.edit().putBoolean(RecordHeatmapPrefs.KEY_ENABLED, next).apply()
                },
                onSelectMetric = { metric ->
                    state.heatmapMetric = metric
                    state.filter = metric
                    prefs.edit().putInt(RecordHeatmapPrefs.KEY_METRIC, metric).apply()
                },
                onToggleDayAmountMode = {
                    val next = if (state.dayAmountMode == RecordHeatmapPrefs.DAY_AMOUNT_DUAL) {
                        RecordHeatmapPrefs.DAY_AMOUNT_BALANCE
                    } else {
                        RecordHeatmapPrefs.DAY_AMOUNT_DUAL
                    }
                    state.dayAmountMode = next
                    prefs.edit().putInt(RecordHeatmapPrefs.KEY_DAY_AMOUNT_MODE, next).apply()
                },
                onOpenRecordManagement = {
                    com.example.budgetapp.miuix.MiuixSettingsEntry.launch(
                        context,
                        com.example.budgetapp.miuix.MiuixSettingsEntry.ROUTE_RECORD_MANAGEMENT
                    )
                },
                onOpenSettings = {
                    context.startActivity(Intent(context, SettingsActivity::class.java))
                },
                overflowItems = recordOverflowItems
            )

            RecordViewSwitchMenu(
                show = showViewMenu,
                onDismissRequest = { showViewMenu = false },
                anchor = viewMenuAnchor,
                currentView = currentView,
                onSelectView = selectView,
                enabled = stage == YearStage.MONTH || stage == YearStage.YEAR
            )
        }
    }

    // 点击账单后的「账单详情」弹窗（编辑、复制、待报销、不计收支、当日明细、删除均在此完成）
    MiuixBillDetailSheet(
        bill = detailBill,
        asset = detailBill?.assetId?.let { assetsById[it] },
        ledgerName = detailBill?.let { tx ->
            if (LedgerManager.isMultiLedgerEnabled(context)) {
                LedgerManager.findLedgerName(tx.ledgerId, allLedgers.orEmpty())
            } else {
                null
            }
        },
        viewModel = viewModel,
        onDismiss = { detailBillId = 0 },
        onEdit = { tx ->
            detailBillId = 0
            hostView.postDelayed({
                MiuixRecordEditorActivity.startForEdit(context, tx.id)
            }, 220L)
        },
        onOpenDay = { tx ->
            detailBillId = 0
            val d = Instant.ofEpochMilli(tx.date).atZone(ZoneId.systemDefault()).toLocalDate()
            hostView.postDelayed({
                MiuixDateDetailActivity.start(context, d)
            }, 220L)
        }
    )
}
