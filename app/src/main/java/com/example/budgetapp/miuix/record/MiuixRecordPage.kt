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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.CardSourceBounds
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
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.example.budgetapp.miuix.isMiuixDarkTheme
import com.example.budgetapp.ui.AiChatDialogActivity
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.ui.CalendarMonthPagerAdapter
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.RecordEntryGesturePrefs
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.function.BooleanSupplier
import java.util.function.Consumer

internal fun relativeCalendarDateLabel(today: LocalDate, date: LocalDate): String? {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days > 0 -> "${days}天后"
        days < 0 -> "${-days}天前"
        else -> null
    }
}

class MiuixRecordPage(
    private val activity: Activity,
    private val viewModel: FinanceViewModel,
    savedState: Bundle?,
    private val quickRecord: Consumer<View>,
    private val quickAi: BooleanSupplier,
    private val dayDetails: Consumer<LocalDate>,
    private val openBill: Consumer<Transaction>,
    private val billActions: Consumer<Transaction>,
) {
    private val prefs = activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val assistantConfig = AssistantConfig(activity)
    private var today by mutableStateOf(LocalDate.now())
    private var dateSelection by mutableStateOf(CalendarDateSelection(
        savedState?.takeIf { it.containsKey("miuix_record_date") }
            ?.let { LocalDate.ofEpochDay(it.getLong("miuix_record_date")) } ?: today
    ))
    private val selectedDate get() = dateSelection.date
    private var mode by mutableStateOf(
        CalendarMode.entries.getOrNull(savedState?.getInt("miuix_record_mode", -1) ?: -1)
            ?: CalendarMode.entries.getOrNull(prefs.getInt("miuix_calendar_last_mode", -1))
                ?.takeIf { it == CalendarMode.WEEK || it == CalendarMode.MONTH }
            ?: CalendarMode.MONTH
    )
    private val yearTransition = RecordYearTransition(
        YearMonth.from(selectedDate),
        savedState?.takeIf { it.containsKey("miuix_record_year") }?.getInt("miuix_record_year")
    )
    private var filter by mutableIntStateOf(
        (savedState?.getInt("miuix_record_filter", defaultFilter()) ?: defaultFilter()).let {
            if (ThemeConfig.isHideOvertimeEnabled(activity) && it in 3..4) RecordHeatmapPrefs.metric(prefs) else it
        }
    )
    private var heatmapEnabled by mutableStateOf(RecordHeatmapPrefs.isEnabled(prefs))
    private var heatmapMetric by mutableIntStateOf(RecordHeatmapPrefs.metric(prefs))
    private var dayAmountMode by mutableIntStateOf(RecordHeatmapPrefs.dayAmountMode(prefs))
    private var hideOvertime by mutableStateOf(ThemeConfig.isHideOvertimeEnabled(activity))
    private var aaTakeoverLedgerId by mutableLongStateOf(AaQuickRecordHelper.getTakeoverLedgerId(activity))
    private var renewalItems by mutableStateOf(assistantConfig.renewalList.toList())
    private var budgetRevision by mutableIntStateOf(0)
    private var yearDataRevision by mutableIntStateOf(0)

    val view = LinearLayout(activity).apply {
        id = R.id.miuix_record_page
        orientation = LinearLayout.VERTICAL
        // The tab animator keeps this header fixed while the calendar content translates.
        addView(ComposeView(activity).apply {
            id = R.id.layout_top_bar
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { RecordTopBar() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(ComposeView(activity).apply {
            id = R.id.miuix_record_content
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BudgetMiuixTheme { RecordContent() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    fun selectMonth(month: YearMonth) {
        dateSelection = CalendarDateSelection(month.atDay(selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth())))
    }

    private fun openYear(month: YearMonth) {
        if (yearTransition.stage != YearStage.MONTH) return
        yearTransition.year = month.year
        yearTransition.anchorMonth = month.monthValue
        yearTransition.stage = YearStage.ENTERING
    }

    private fun closeYear(month: YearMonth? = null) {
        if (yearTransition.stage != YearStage.YEAR) return
        if (month != null) selectMonth(month)
        yearTransition.anchorMonth = selectedDate.monthValue
        mode = CalendarMode.MONTH
        yearTransition.stage = YearStage.LEAVING
    }

    private fun openDatePicker(hostView: View) {
        if (yearTransition.stage == YearStage.ENTERING || yearTransition.stage == YearStage.LEAVING) return
        HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
        val date = selectedDate
        MiuixDatePickerHelper.showDatePicker(activity, date.year, date.monthValue, date.dayOfMonth) { year, month, day ->
            dateSelection = CalendarDateSelection(LocalDate.of(year, month, day))
            closeYear()
        }
    }

    fun save(state: Bundle) {
        state.putLong("miuix_record_date", selectedDate.toEpochDay())
        state.putInt("miuix_record_mode", mode.ordinal)
        state.putInt("miuix_record_filter", filter)
        if (yearTransition.stage == YearStage.YEAR || yearTransition.stage == YearStage.ENTERING) {
            state.putInt("miuix_record_year", yearTransition.year)
        }
    }

    fun refresh() {
        today = LocalDate.now()
        hideOvertime = ThemeConfig.isHideOvertimeEnabled(activity)
        heatmapEnabled = RecordHeatmapPrefs.isEnabled(prefs)
        heatmapMetric = RecordHeatmapPrefs.metric(prefs)
        dayAmountMode = RecordHeatmapPrefs.dayAmountMode(prefs)
        if (hideOvertime && filter in 3..4) filter = heatmapMetric
        if (filter in 0..2) filter = heatmapMetric
        aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(activity)
        renewalItems = assistantConfig.renewalList.toList()
        budgetRevision++
        invalidateRecordYearMonthsCache()
        yearDataRevision++
    }

    private fun defaultFilter(): Int {
        return initialRecordFilter(prefs, ThemeConfig.isHideOvertimeEnabled(activity))
    }

    private fun changeFilter(value: Int) {
        if (value == 3 && hideOvertime) return
        if (value != 3) {
            // 0 结余 / 1 收入 / 2 支出：同时作为日历热力图指标
            heatmapMetric = value
            filter = value
            prefs.edit().putInt(RecordHeatmapPrefs.KEY_METRIC, value).apply()
            return
        }
        val next = when (filter) {
            3 -> 4
            4 -> 3
            else -> prefs.getInt("overtime_display_mode", 3)
        }
        if (filter in 3..4) prefs.edit().putInt("overtime_display_mode", next).apply()
        filter = next
    }

    @Composable
    private fun RecordTopBar() {
        val hostView = LocalView.current
        val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == AaQuickRecordHelper.KEY_TAKEOVER_LEDGER_ID) {
                    aaTakeoverLedgerId = AaQuickRecordHelper.getTakeoverLedgerId(activity)
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val activeTakeoverAaLedger = remember(allLedgers, aaTakeoverLedgerId) {
            if (aaTakeoverLedgerId > 0L) {
                allLedgers.orEmpty().firstOrNull {
                    it.id == aaTakeoverLedgerId && it.isAaMode && !it.isArchived
                }
            } else {
                null
            }
        }
        val month = YearMonth.from(selectedDate)
        val title = if (month.year == today.year) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
        val relativeDate = relativeCalendarDateLabel(today, selectedDate)
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = false
        val colors = MiuixTheme.colorScheme
        val monet = ThemeConfig.getMiuixColorSource(activity) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
        val titleBackground = if (monet) colors.surface else if (dark) Color.Black else Color.White
        Box(
            Modifier.fillMaxWidth()
                                .background(titleBackground)
        ) {
            
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(MiuixModuleTopBarHeight)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (yearTransition.stage != YearStage.YEAR) {
                        Row(
                            Modifier.fillMaxWidth().graphicsLayer { alpha = yearTransition.monthTitleAlpha },
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                title,
                                modifier = Modifier.alignByBaseline().clickable(
                                    enabled = yearTransition.stage == YearStage.MONTH,
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = "打开年视图",
                                    onClick = { openYear(month) }
                                ),
                                color = colors.onSurface,
                                fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                                fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (relativeDate != null) {
                                Text(
                                    relativeDate,
                                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                                    color = colors.onSurface,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (yearTransition.stage != YearStage.MONTH) {
                        Text(
                            yearTransition.year.toString(),
                            modifier = Modifier.graphicsLayer { alpha = yearTransition.yearTitleAlpha },
                            color = colors.onSurface,
                            fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                            fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Months,
                    contentDescription = "跳转到日期",
                    onClick = { openDatePicker(hostView) }
                )
                val quickAddFabEnabled = remember {
                    activity.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                        .getBoolean("quick_add_fab_enabled", false)
                }
                if (!quickAddFabEnabled) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.Add,
                        contentDescription = "记一笔",
                        onClick = { quickRecord.accept(view) },
                        onLongClickLabel = "AI 记账",
                        onLongClick = { quickAi.asBoolean }
                    )
                }
                var showMoreMenu by remember { mutableStateOf(false) }
                val moreAnchor = rememberGlassPopupAnchor()
                val moreBackdrop = rememberLayerBackdrop(backgroundColor = titleBackground)
                var moreBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                Box(modifier = Modifier.onGloballyPositioned { moreBtnCoords = it }) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.More,
                        contentDescription = "更多",
                        onClick = {
                            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            showMoreMenu = true
                        },
                        modifier = Modifier.glassPopupAnchor(moreAnchor, cornerRadius = 21.dp),
                        iconModifier = Modifier.glassPopupAnchorContent(moreAnchor)
                    )
                    GlassTransformPopup(
                        show = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        anchor = moreAnchor,
                        backdrop = moreBackdrop,
                        anchorContent = {
                            top.yukonga.miuix.kmp.basic.Icon(
                                imageVector = androidx.compose.ui.graphics.vector.ImageVector.Builder(
                                    name = "MoreFallback",
                                    defaultWidth = 20.dp,
                                    defaultHeight = 20.dp,
                                    viewportWidth = 20f,
                                    viewportHeight = 20f
                                ).build(),
                                contentDescription = null,
                                tint = colors.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    ) {
                        if (activeTakeoverAaLedger != null) {
                            GlassPopupItem(
                                text = "AA 账本「${activeTakeoverAaLedger.name}」",
                                onClick = {
                                    showMoreMenu = false
                                    HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    val bounds = CardSourceBounds.fromLayoutCoordinates(moreBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                    MiuixAaLedgerActivity.startFromBounds(activity, activeTakeoverAaLedger.id, bounds)
                                }
                            )
                        }
                        GlassPopupItem(
                            text = "记账模板",
                            onClick = {
                                showMoreMenu = false
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                val bounds = CardSourceBounds.fromLayoutCoordinates(moreBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                com.example.budgetapp.miuix.MiuixEntryTemplateManagerActivity.startFromBounds(activity, bounds)
                            }
                        )
                        GlassPopupItem(
                            text = "效率工具箱",
                            onClick = {
                                showMoreMenu = false
                                com.example.budgetapp.miuix.MiuixFeatureCenterActivity.start(activity)
                            }
                        )
                        GlassPopupItem(
                            text = "设置",
                            onClick = {
                                showMoreMenu = false
                                val bounds = CardSourceBounds.fromLayoutCoordinates(moreBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                CardSourceBounds.startActivity(
                                    activity,
                                    Intent(activity, SettingsActivity::class.java),
                                    bounds
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun RecordContent() {
        val stage = yearTransition.stage
        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        BackHandler(enabled = stage != YearStage.MONTH && lifecycleState == Lifecycle.State.RESUMED) {
            closeYear()
        }
        LaunchedEffect(stage) {
            if (stage != YearStage.ENTERING && stage != YearStage.LEAVING) return@LaunchedEffect
            // Let both calendars lay out before starting their shared transition.
            withFrameNanos { }
            val entering = stage == YearStage.ENTERING
            yearTransition.animate(entering)
            yearTransition.stage = if (entering) YearStage.YEAR else YearStage.MONTH
        }
        val month = YearMonth.from(selectedDate)
        val zone = ZoneId.systemDefault()
        // Keep a 7-month preloaded window and only re-center when nearing the edge so swiping avoids Room/lunar rebuilds.
        var anchorMonth by remember { mutableStateOf(month) }
        if (ChronoUnit.MONTHS.between(anchorMonth, month) !in -2L..2L) {
            anchorMonth = month
        }
        val firstDay = monthGridStart(anchorMonth.minusMonths(3))
        val endDay = monthGridStart(anchorMonth.plusMonths(3)).plusWeeks(monthRows(anchorMonth.plusMonths(3)).toLong())
        val source = remember(firstDay, endDay, zone) {
            viewModel.observeTransactionsInRange(
                firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
                endDay.atStartOfDay(zone).toInstant().toEpochMilli() - 1
            )
        }
        val transactions = key(source) { source.observeAsState().value }
        LaunchedEffect(transactions) {
            if (transactions != null) {
                invalidateRecordYearMonthsCache()
                yearDataRevision++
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
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == "is_budget_enabled" || key == "is_detailed_budget_enabled" ||
                    key == "monthly_budget" || key.startsWith("budget_")
                ) budgetRevision++
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val budgetEnabled = remember(budgetRevision) { prefs.getBoolean("is_budget_enabled", false) }
        val showBudgetDates = remember(budgetRevision) {
            budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)
        }
        val showBudgetCard = remember(budgetRevision) {
            budgetEnabled && prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)
        }
        val monthlyBudgets = remember(firstDay, endDay, budgetRevision) {
            if (!showBudgetDates && !showBudgetCard) emptyMap() else {
                val lastMonth = YearMonth.from(endDay.minusDays(1))
                generateSequence(YearMonth.from(firstDay)) { it.plusMonths(1) }
                    .takeWhile { it <= lastMonth }
                    .associateWith { MonthlyBudget.resolve(activity, it) }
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
        val initialLunar = remember(firstDay, endDay) { snapshotRecordLunar(firstDay, endDay) }
        val lunar by produceState(initialLunar, firstDay, endDay) {
            value = withContext(Dispatchers.Default) {
                resolveRecordLunarRange(firstDay, endDay)
            }
        }
        val assets by viewModel.allAssets.observeAsState(emptyList())
        val assetsById = remember(assets) { assets.orEmpty().associateBy { it.id } }
        val dayBills = ledger.billsByDay[selectedDate].orEmpty()
        val density = LocalDensity.current
        val nav = activity.findViewById<View>(R.id.miuix_floating_nav)
        var navHeight by remember(nav) { mutableIntStateOf(nav?.height ?: 0) }
        DisposableEffect(nav) {
            val listener = View.OnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                navHeight = bottom - top
            }
            nav?.addOnLayoutChangeListener(listener)
            onDispose { nav?.removeOnLayoutChangeListener(listener) }
        }
        val navInset = WindowInsets.navigationBars.getBottom(density)
        val bottomClearance = with(density) {
            if (navHeight > 0) navHeight.toDp() + 8.dp else navInset.toDp() + 90.dp
        }
        val modeSetting = ThemeConfig.getMiuixColorMode(activity)
        val dark = isMiuixDarkTheme(modeSetting)
        val wallpaper = false
        if (wallpaper) {
            val host = LocalView.current
            DisposableEffect(host) {
                val observer = host.viewTreeObserver
                val listener = ViewTreeObserver.OnPreDrawListener {
                    // The calendar moves the bill sheet by placement, without a native scroll event.
                    
                    true
                }
                observer.addOnPreDrawListener(listener)
                onDispose {
                    if (observer.isAlive) observer.removeOnPreDrawListener(listener)
                }
            }
        }
        val colors = MiuixTheme.colorScheme
        val monet = ThemeConfig.getMiuixColorSource(activity) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
        val calendarBackground = if (dark) Color.Black else if (monet) colors.surface else Color.White
        val summaryBackground = if (monet || dark) colors.surfaceContainer else Color.White
        val drawerBackground = when {
            wallpaper -> Color.Transparent
            dark -> Color.Black
            else -> colors.surface
        }
        run {
            BoxWithConstraints(Modifier.fillMaxSize().background(drawerBackground).clipToBounds()) {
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
                        anchorMonth = yearTransition.anchorMonth,
                    )
                }
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        Box(
                            Modifier.fillMaxWidth()
                                .background(if (!wallpaper) calendarBackground else Color.Transparent)
                        ) {
                            
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { alpha = if (wallpaper) 0f else yearTransition.yearAlpha }
                        ) {
                            if (!wallpaper && stage != YearStage.MONTH) {
                                Box(Modifier.matchParentSize().background(calendarBackground))
                            }
                        }
                        ThreeStateCalendar(
                            modifier = Modifier.fillMaxSize()
                                .then(if (stage == YearStage.MONTH) Modifier else Modifier.blockCalendarInput()),
                            selection = dateSelection,
                            today = today,
                            mode = mode,
                            yearTransition = yearTransition,
                            yearTransitionGeometry = transitionGeometry,
                            onMode = {
                                mode = it
                                if (it == CalendarMode.WEEK || it == CalendarMode.MONTH) {
                                    prefs.edit().putInt("miuix_calendar_last_mode", it.ordinal).apply()
                                }
                            },
                            onPageDate = {
                                if (yearTransition.stage == YearStage.MONTH) dateSelection = CalendarDateSelection(it)
                            },
                            onSelectDate = { date ->
                                if (date != selectedDate) {
                                    dateSelection = CalendarDateSelection(date, animateOutline = date != today)
                                } else {
                                    dayDetails.accept(date)
                                }
                            },
                            summaries = ledger.dailyTotals,
                            dailyBudgets = dailyBudgets,
                            showBudgetDates = showBudgetDates,
                            showBudgetCard = showBudgetCard,
                            budgetLoaded = loadedLedger?.first?.contains(selectedDate) == true,
                            heatmapEnabled = heatmapEnabled,
                            heatmapMetric = heatmapMetric,
                            dayAmountMode = dayAmountMode,
                            lunar = lunar,
                            monthly = ledger.monthlyTotals[month] ?: RecordCalendarTotals(),
                            filter = filter,
                            hideOvertime = hideOvertime,
                            onFilter = ::changeFilter,
                            renewalItems = renewalItems,
                            bills = dayBills,
                            assets = assetsById,
                            bottomClearance = bottomClearance,
                            calendarBackground = calendarBackground,
                            drawerBackground = drawerBackground,
                            summaryBackground = summaryBackground,
                            openBill = { openBill.accept(it) },
                            billActions = { billActions.accept(it) },
                            onAddBill = { dayDetails.accept(selectedDate) }
                        )
                        Box(Modifier.fillMaxSize()) {
                            if (stage != YearStage.MONTH) {
                                RecordYearOverview(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = yearContentPadding,
                                    transition = yearTransition,
                                    geometry = transitionGeometry,
                                    today = today,
                                    dataRevision = yearDataRevision,
                                    onMonthSelected = { closeYear(it) }
                                )
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(top = MiuixModuleContentTopSpacing)
                                .graphicsLayer { alpha = yearTransition.monthTitleAlpha }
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
            val text = recordLunarCache[d] ?: CalendarMonthPagerAdapter.getLunarText(d).also {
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
    val displayMenuAnchor = rememberGlassPopupAnchor()
    var showQuickRecord by remember { mutableStateOf(false) }
    var quickRecordSession by remember { mutableIntStateOf(0) }
    var quickRecordInitialDate by remember { mutableStateOf(state.dateSelection.date) }

    val openQuickAi: () -> Boolean = {
        if (AiConfig.load(context).isEnabledAndReady) {
            HapticUtils.longPress(hostView)
            AiChatDialogActivity.launch(context)
            true
        } else {
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
            false
        }
    }

    val openLongPressAction: () -> Boolean = {
        when (RecordEntryGesturePrefs.get(context)) {
            RecordEntryGesturePrefs.ACTION_AI_CHAT -> openQuickAi()
            RecordEntryGesturePrefs.ACTION_TEMPLATE -> {
                HapticUtils.longPress(hostView)
                com.example.budgetapp.miuix.MiuixEntryTemplateManagerActivity.start(context)
                true
            }
            else -> {
                HapticUtils.longPress(hostView)
                com.example.budgetapp.miuix.MiuixVoiceBookkeepingActivity.start(context)
                true
            }
        }
    }

    // 点击账单：打开「账单详情」底部弹窗（编辑入口在弹窗内），不再直接进入编辑页。
    val openBill: (Transaction) -> Unit = { tx -> detailBillId = tx.id }

    val selectedDate = state.dateSelection.date
    val month = YearMonth.from(selectedDate)
    val stage = state.yearTransition.stage
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()

    BackHandler(enabled = stage != YearStage.MONTH && lifecycleState == Lifecycle.State.RESUMED) {
        if (state.yearTransition.stage == YearStage.YEAR) {
            state.yearTransition.anchorMonth = selectedDate.monthValue
            state.mode = CalendarMode.MONTH
            state.yearTransition.stage = YearStage.LEAVING
        }
    }
    LaunchedEffect(stage) {
        if (stage != YearStage.ENTERING && stage != YearStage.LEAVING) return@LaunchedEffect
        withFrameNanos { }
        val entering = stage == YearStage.ENTERING
        state.yearTransition.animate(entering)
        state.yearTransition.stage = if (entering) YearStage.YEAR else YearStage.MONTH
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

    val activeTakeoverAaLedger = remember(allLedgers, state.aaTakeoverLedgerId) {
        if (state.aaTakeoverLedgerId > 0L) {
            allLedgers.orEmpty().firstOrNull {
                it.id == state.aaTakeoverLedgerId && it.isAaMode && !it.isArchived
            }
        } else {
            null
        }
    }

    val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(context))
    val colors = MiuixTheme.colorScheme
    val monet = ThemeConfig.getMiuixColorSource(context) != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
    val calendarBackground = if (dark) Color.Black else if (monet) colors.surface else Color.White
    val summaryBackground = if (monet || dark) colors.surfaceContainer else Color.White
    val drawerBackground = if (dark) Color.Black else colors.surface

    val zone = ZoneId.systemDefault()
    var anchorMonth by remember { mutableStateOf(month) }
    if (ChronoUnit.MONTHS.between(anchorMonth, month) !in -2L..2L) {
        anchorMonth = month
    }
    val firstDay = monthGridStart(anchorMonth.minusMonths(3))
    val endDay = monthGridStart(anchorMonth.plusMonths(3)).plusWeeks(monthRows(anchorMonth.plusMonths(3)).toLong())
    val source = remember(firstDay, endDay, zone) {
        viewModel.observeTransactionsInRange(
            firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
            endDay.atStartOfDay(zone).toInstant().toEpochMilli() - 1
        )
    }
    val transactions = key(source) { source.observeAsState().value }
    LaunchedEffect(transactions) {
        if (transactions != null) {
            invalidateRecordYearMonthsCache()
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

    // 直接由外层 MiuixMainShell 的 rootBackdrop 负责模糊捕获，不再叠加内层 layerBackdrop 造成嵌套离屏录制污染
    Box(Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().background(drawerBackground)) {
        val title = if (month.year == state.today.year) "${month.monthValue}月" else "${month.year}/${month.monthValue}"
        val relativeDate = relativeCalendarDateLabel(state.today, selectedDate)
        Box(
            Modifier.fillMaxWidth().background(calendarBackground)
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(MiuixModuleTopBarHeight)
                    .offset(y = MiuixModuleTopBarContentOffset)
                    .padding(start = MiuixModuleTitleStartPadding, end = MiuixTopBarActionEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing)
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.yearTransition.stage != YearStage.YEAR) {
                        Row(
                            Modifier.fillMaxWidth().graphicsLayer { alpha = state.yearTransition.monthTitleAlpha },
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                title,
                                modifier = Modifier.alignByBaseline().clickable(
                                    enabled = state.yearTransition.stage == YearStage.MONTH,
                                    interactionSource = null,
                                    indication = null,
                                    onClickLabel = "打开年视图",
                                    onClick = {
                                        if (state.yearTransition.stage == YearStage.MONTH) {
                                            state.yearTransition.year = month.year
                                            state.yearTransition.anchorMonth = month.monthValue
                                            state.yearTransition.stage = YearStage.ENTERING
                                        }
                                    }
                                ),
                                color = colors.onSurface,
                                fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                                fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (relativeDate != null) {
                                Text(
                                    relativeDate,
                                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                                    color = colors.onSurface,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (state.yearTransition.stage != YearStage.MONTH) {
                        Text(
                            state.yearTransition.year.toString(),
                            modifier = Modifier.graphicsLayer { alpha = state.yearTransition.yearTitleAlpha },
                            color = colors.onSurface,
                            fontSize = (MIUIX_MODULE_TITLE_SIZE_SP + 2).sp,
                            fontWeight = FontWeight(MIUIX_MODULE_TITLE_WEIGHT),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                MiuixTopBarCircleButton(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_miuix_jump_previous),
                    contentDescription = "跳转到日期",
                    onClick = {
                        if (state.yearTransition.stage != YearStage.ENTERING && state.yearTransition.stage != YearStage.LEAVING) {
                            HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                            MiuixDatePickerHelper.showDatePicker(
                                activity ?: context,
                                selectedDate.year,
                                selectedDate.monthValue,
                                selectedDate.dayOfMonth
                            ) { y, m, d ->
                                state.dateSelection = CalendarDateSelection(LocalDate.of(y, m, d))
                                if (state.yearTransition.stage == YearStage.YEAR) {
                                    state.yearTransition.anchorMonth = state.dateSelection.date.monthValue
                                    state.mode = CalendarMode.MONTH
                                    state.yearTransition.stage = YearStage.LEAVING
                                }
                            }
                        }
                    }
                )
                if (activeTakeoverAaLedger != null) {
                    var aaBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    Box(modifier = Modifier.onGloballyPositioned { aaBtnCoords = it }) {
                        MiuixTopBarCircleButton(
                            symbol = MiuixIcons.Symbol.Community,
                            contentDescription = "进入AA账本「${activeTakeoverAaLedger.name}」",
                            onClick = {
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                val bounds = CardSourceBounds.fromLayoutCoordinates(aaBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                MiuixAaLedgerActivity.startFromBounds(context, activeTakeoverAaLedger.id, bounds)
                            }
                        )
                    }
                }
                val quickAddFabEnabled = remember {
                    context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                        .getBoolean("quick_add_fab_enabled", false)
                }
                if (!quickAddFabEnabled) {
                    MiuixTopBarCircleButton(
                        symbol = MiuixIcons.Symbol.Add,
                        contentDescription = "记一笔",
                        onClick = {
                            HapticUtils.tap(hostView)
                            quickRecordInitialDate = selectedDate
                            quickRecordSession++
                            showQuickRecord = true
                        },
                        onLongClickLabel = "AI 记账",
                        onLongClick = { openLongPressAction() }
                    )
                }
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.More,
                    contentDescription = "更多",
                    onClick = { showDisplayMenu = true },
                    modifier = Modifier.glassPopupAnchor(displayMenuAnchor, cornerRadius = 21.dp, floating = true)
                )
                MiuixTopBarCircleButton(
                    symbol = MiuixIcons.Symbol.Settings,
                    contentDescription = "设置",
                    onClick = {
                        HapticUtils.tap(hostView)
                        context.startActivity(Intent(context, SettingsActivity::class.java))
                    }
                )
            }
        }

        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().background(drawerBackground).clipToBounds()
        ) {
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
                    Box(Modifier.fillMaxWidth().background(calendarBackground)) {}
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
                            quickRecordInitialDate = selectedDate
                            quickRecordSession++
                            showQuickRecord = true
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
                                        state.yearTransition.anchorMonth = target.monthValue
                                        state.mode = CalendarMode.MONTH
                                        state.yearTransition.stage = YearStage.LEAVING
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
        }
    )

    QuickRecordSheet(
        show = showQuickRecord,
        viewModel = viewModel,
        sessionKey = quickRecordSession,
        initialDate = quickRecordInitialDate,
        onDismiss = { showQuickRecord = false }
    )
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
