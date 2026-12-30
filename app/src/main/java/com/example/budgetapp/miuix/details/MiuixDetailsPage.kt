package com.example.budgetapp.miuix.details

import android.content.Context
import android.content.Intent
import android.widget.ImageView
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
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
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.MiuixAnchorDropdownMenu
import com.example.budgetapp.miuix.MiuixDateDetailActivity
import com.example.budgetapp.miuix.MiuixDatePickerHelper
import com.example.budgetapp.miuix.MiuixFeatureCenterActivity
import com.example.budgetapp.miuix.MiuixMenuEntry
import com.example.budgetapp.miuix.MiuixModuleDialogsHelper
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionItems
import com.example.budgetapp.miuix.MiuixTopBarActionOverlay
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.rememberMiuixTopBarActionHost
import com.example.budgetapp.miuix.rememberTopBarOverflowItems
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.miuix.rememberSymbolImageVector
import com.example.budgetapp.ui.AiChatActivity
import com.example.budgetapp.ui.ImageViewerActivity
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.launch
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CouiConfirmDialog
import top.yukonga.miuix.kmp.squircle.squircleSurface
import com.example.budgetapp.design.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.example.budgetapp.design.Scaffold
import com.example.budgetapp.design.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.example.budgetapp.miuix.rememberMiuixBackdrop
import com.example.budgetapp.miuix.miuixLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import com.example.budgetapp.miuix.trackPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.example.budgetapp.design.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Image as MiuixImageIcon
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

private val DETAILS_NOTE_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
private val DETAILS_DAY_HEADER_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日 EEEE", Locale.CHINA)

private const val DETAILS_CENTER_POSITION = 5000
private const val DETAILS_TOTAL_PAGES = 10000

data class DetailsFilterState(
    val type: Int? = null,
    val minAmount: Float? = null,
    val maxAmount: Float? = null,
    val category: String? = null,
    val assetName: String? = null,
    val startTime: Long? = null,
    val endTime: Long? = null,
    val reimburseFilter: Int? = null,
    val tagFilter: String? = null
) {
    val isGlobalFilter: Boolean
        get() = startTime != null || endTime != null ||
            type != null || minAmount != null || maxAmount != null ||
            !category.isNullOrBlank() || !assetName.isNullOrBlank() ||
            reimburseFilter != null || !tagFilter.isNullOrBlank()
}

@Stable
class DetailsTabState(initialMode: Int = 1) {
    var currentMode by mutableIntStateOf(initialMode)
    var anchorDate by mutableStateOf(LocalDate.now())
    var pagerGeneration by mutableIntStateOf(0)
    var filter by mutableStateOf(DetailsFilterState())
}

private fun detailsDateForPage(mode: Int, anchorDate: LocalDate, page: Int, isGlobal: Boolean): LocalDate {
    if (isGlobal) return anchorDate
    val offset = (page - DETAILS_CENTER_POSITION).toLong()
    return when (mode) {
        0 -> anchorDate.plusYears(offset)
        2 -> anchorDate.plusWeeks(offset)
        else -> anchorDate.plusMonths(offset)
    }
}

private fun detailsTimeRangeForPage(
    mode: Int,
    anchorDate: LocalDate,
    page: Int,
    filter: DetailsFilterState
): LongArray {
    if (filter.startTime != null && filter.endTime != null) {
        return longArrayOf(filter.startTime, filter.endTime + 86400000L - 1L)
    }
    if (filter.startTime != null) {
        return longArrayOf(filter.startTime, System.currentTimeMillis())
    }
    if (filter.endTime != null) {
        return longArrayOf(946656000000L, filter.endTime + 86400000L - 1L)
    }
    if (filter.isGlobalFilter) {
        return longArrayOf(946656000000L, System.currentTimeMillis())
    }
    val d = detailsDateForPage(mode, anchorDate, page, false)
    val zone = ZoneId.systemDefault()
    return when (mode) {
        0 -> longArrayOf(
            d.with(TemporalAdjusters.firstDayOfYear()).atStartOfDay(zone).toInstant().toEpochMilli(),
            d.with(TemporalAdjusters.lastDayOfYear()).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        )
        2 -> longArrayOf(
            d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant().toEpochMilli(),
            d.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        )
        else -> longArrayOf(
            d.with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay(zone).toInstant().toEpochMilli(),
            d.with(TemporalAdjusters.lastDayOfMonth()).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        )
    }
}

private fun detailsCompactPeriodTitle(mode: Int, date: LocalDate): String {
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
fun MiuixDetailsPage(
    viewModel: FinanceViewModel,
    state: DetailsTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val detailsPrefs = remember(context) { context.getSharedPreferences("details_prefs", Context.MODE_PRIVATE) }
    val appPrefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.orEmpty().associateBy { it.id } }
    val effectiveLedgerId by viewModel.effectiveLedgerId.observeAsState(LedgerManager.getEffectiveLedgerId(context))

    val showQuickButton = remember(refreshTick) { appPrefs.getBoolean("details_quick_button", true) }
    val showCurrency = remember(refreshTick) { appPrefs.getBoolean("enable_currency", false) }
    val showReconciledBadge = remember(refreshTick) { appPrefs.getBoolean("key_show_reconciled_badge", true) }
    val unifiedRemarkMode = remember(refreshTick) { ThemeConfig.isUnifiedRemarkMode(context) }
    val singleLineRemark = remember(refreshTick) { ThemeConfig.isSingleLineRemarkEnabled(context) }

    var deletingTransfer by remember { mutableStateOf<Transaction?>(null) }

    val isCoui = MiuixTheme.isCoui
    val scrollBehavior = if (isCoui) null else MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberMiuixBackdrop(backgroundColor = bgColor)

    val isGlobal = state.filter.isGlobalFilter
    val pageCount = if (isGlobal) 1 else DETAILS_TOTAL_PAGES
    val centerPage = if (isGlobal) 0 else DETAILS_CENTER_POSITION

    val pagerState = key(state.pagerGeneration, isGlobal) {
        rememberPagerState(initialPage = centerPage, pageCount = { pageCount })
    }
    val visibleDate = remember(state.currentMode, state.anchorDate, pagerState.currentPage, isGlobal) {
        detailsDateForPage(state.currentMode, state.anchorDate, pagerState.currentPage, isGlobal)
    }
    // 周期页数据快照（按 [start, end] 双键缓存，跨 年/月/周 切换与 pagerGeneration 不清空）：
    // 切换周期时先命中同区间缓存或从已加载的更大覆盖区间（如 年→月→周）同步切片预填，杜绝白屏闪烁。
    val pageTransactionsCache = remember(
        isGlobal,
        effectiveLedgerId,
        refreshTick,
        state.filter.type,
        state.filter.minAmount,
        state.filter.maxAmount,
        state.filter.category,
        state.filter.assetName
    ) {
        HashMap<Pair<Long, Long>, List<Transaction>>()
    }
    val collapsed by remember(scrollBehavior) {
        androidx.compose.runtime.derivedStateOf {
            scrollBehavior != null && scrollBehavior.state.collapsedFraction > 0.5f
        }
    }
    val topBarTitle = if (collapsed) detailsCompactPeriodTitle(state.currentMode, visibleDate) else "明细"

    val openQuickRecord: (CardSourceBounds?) -> Unit = { bounds ->
        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
        val quickMode = appPrefs.getInt("quick_record_mode", 0)
        when (quickMode) {
            1 -> MiuixRecordEditorActivity.startForNewFromBounds(context, LocalDate.now(), bounds)
            2 -> {
                val aiCfg = AiConfig.load(context)
                if (aiCfg.isEnabledAndReady) {
                    AiChatActivity.startFromBounds(context, null)
                } else {
                    com.example.budgetapp.miuix.MiuixToastHelper.showLong(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
                }
            }
            else -> MiuixDateDetailActivity.startFromBounds(context, LocalDate.now(), bounds)
        }
    }

    val openQuickAi = {
        val aiCfg = AiConfig.load(context)
        if (aiCfg.isEnabledAndReady) {
            HapticUtils.longPress(hostView)
            AiChatActivity.startFromBounds(context, null)
        } else {
            com.example.budgetapp.miuix.MiuixToastHelper.showLong(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
        }
    }

    val overflowAnchor = rememberGlassPopupAnchor()
    var showOverflowMenu by remember { mutableStateOf(false) }
    val topBarHost = rememberMiuixTopBarActionHost(
        page = TopBarIconPage.DETAILS,
        viewModel = viewModel,
        fallbackOverflowAnchor = overflowAnchor,
        backdrop = tabBackdrop
    )
    val detailsOverflowItems = rememberTopBarOverflowItems(topBarHost)
    val detailsToolsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Tune)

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
                                    showOverflowMenu = true
                                },
                                modifier = Modifier.trackPopupAnchor(overflowAnchor, cornerRadius = 21.dp, floating = true)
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
                            tabs = DETAILS_PERIOD_TABS,
                            selectedTabIndex = state.currentMode,
                            onTabSelected = { newMode ->
                                state.currentMode = newMode
                                detailsPrefs.edit().putInt("time_mode", newMode).apply()
                                state.anchorDate = visibleDate
                                state.pagerGeneration++
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        DetailsPeriodNavigator(
                            mode = state.currentMode,
                            date = visibleDate,
                            isGlobal = isGlobal,
                            onPrev = {
                                if (!isGlobal && pagerState.currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                            },
                            onNext = {
                                if (!isGlobal && pagerState.currentPage < pageCount - 1) {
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

                        if (isGlobal) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "已启用筛选条件（全范围结果）",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                Text(
                                    text = "清除",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            state.filter = DetailsFilterState()
                                            state.pagerGeneration++
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.weight(1f)
                        ) { page ->
                            val range = remember(state.currentMode, state.anchorDate, page, state.filter) {
                                detailsTimeRangeForPage(state.currentMode, state.anchorDate, page, state.filter)
                            }
                            val keyword = state.filter.category?.trim()?.ifEmpty { null }
                            val assetName = state.filter.assetName?.trim()?.ifEmpty { null }

                            // 所有页（含预加载的相邻页）统一订阅 LiveData，并优先复用最近一次结果：
                            // 避免翻页时 currentPage 变化切换数据源、页面重建回到空列表，造成“该周期暂无账单”/0 汇总闪烁。
                            val live = remember(
                                range[0],
                                range[1],
                                state.filter.type,
                                state.filter.minAmount,
                                state.filter.maxAmount,
                                keyword,
                                assetName,
                                effectiveLedgerId
                            ) {
                                viewModel.getFilteredTransactions(
                                    range[0],
                                    range[1],
                                    state.filter.type,
                                    state.filter.minAmount,
                                    state.filter.maxAmount,
                                    keyword,
                                    assetName
                                )
                            }
                            val rangeKey = range[0] to range[1]
                            val seededTransactions = remember(rangeKey, pageTransactionsCache) {
                                pageTransactionsCache[rangeKey] ?: pageTransactionsCache.entries
                                    .asSequence()
                                    .filter { (k, _) -> k.first <= range[0] && k.second >= range[1] }
                                    .minByOrNull { (k, _) -> k.second - k.first }
                                    ?.value
                                    ?.filter { tx -> tx.date in range[0]..range[1] }
                            }
                            val observedTransactions: List<Transaction>? = key(live) {
                                live.observeAsState(initial = seededTransactions).value
                            }
                            if (observedTransactions != null) {
                                pageTransactionsCache[rangeKey] = observedTransactions
                            }
                            val rawPageTransactions: List<Transaction>? =
                                observedTransactions ?: seededTransactions
                            val pageTransactions: List<Transaction>? = remember(
                                rawPageTransactions,
                                state.filter.reimburseFilter,
                                state.filter.tagFilter
                            ) {
                                rawPageTransactions?.let {
                                    com.example.budgetapp.ui.DetailsFilterSpec.applyExtraFilters(
                                        it,
                                        state.filter.reimburseFilter,
                                        state.filter.tagFilter
                                    )
                                }
                            }

                            DetailsPeriodContent(
                                transactions = pageTransactions,
                                assetMap = assetMap,
                                showCurrency = showCurrency,
                                showReconciledBadge = showReconciledBadge,
                                unifiedRemarkMode = unifiedRemarkMode,
                                singleLineRemark = singleLineRemark,
                                bottomClearance = bottomClearance,
                                onTransactionClick = { tx ->
                                    val isTransfer = tx.type == 2 || tx.category == "资产互转"
                                    if (isTransfer) {
                                        deletingTransfer = tx
                                    } else {
                                        MiuixRecordEditorActivity.startForEdit(context, tx.id)
                                    }
                                },
                                onPhotoClick = { photoUri ->
                                    val intent = Intent(context, ImageViewerActivity::class.java)
                                    intent.putExtra("image_uri", photoUri)
                                    context.startActivity(intent)
                                }
                            )
                        }
                    }
                }
            }

            var lastDeletingTransfer by remember { mutableStateOf(deletingTransfer) }
            LaunchedEffect(deletingTransfer) {
                if (deletingTransfer != null) lastDeletingTransfer = deletingTransfer
            }
            val deleteTargetTx = deletingTransfer ?: lastDeletingTransfer
            if (MiuixTheme.isCoui) {
                CouiConfirmDialog(
                    visible = deletingTransfer != null,
                    title = "删除记录",
                    message = "确定要删除这条资产转移记录吗？",
                    confirmText = "删除",
                    cancelText = "取消",
                    isDestructive = true,
                    onConfirm = {
                        val tx = deleteTargetTx ?: return@CouiConfirmDialog
                        viewModel.deleteTransaction(tx) { ok ->
                            if (ok == true) {
                                com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "转移记录已删除")
                            }
                            deletingTransfer = null
                        }
                    },
                    onDismissRequest = { deletingTransfer = null }
                )
            } else {
                WindowDialog(
                    show = deletingTransfer != null,
                    title = "删除记录",
                    summary = "确定要删除这条资产转移记录吗？",
                    onDismissRequest = { deletingTransfer = null }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { deletingTransfer = null },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "删除",
                            colors = ButtonDefaults.textButtonColors(
                                color = MiuixTheme.colorScheme.errorContainer,
                                textColor = MiuixTheme.colorScheme.onErrorContainer
                            ),
                            onClick = {
                                val tx = deleteTargetTx ?: return@TextButton
                                viewModel.deleteTransaction(tx) { ok ->
                                    if (ok == true) {
                                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "转移记录已删除")
                                    }
                                    deletingTransfer = null
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        MiuixTopBarActionOverlay(topBarHost)
        MiuixAnchorDropdownMenu(
            show = showOverflowMenu,
            onDismissRequest = { showOverflowMenu = false },
            anchor = overflowAnchor,
            entries = buildList {
                val overflowIds = detailsOverflowItems.map { it.id }.toSet()
                detailsOverflowItems.forEach { item ->
                    if (item.id == TopBarIconPrefs.DETAILS_FILTER) {
                        add(
                            MiuixMenuEntry(
                                label = item.label,
                                icon = item.icon,
                                showArrow = true,
                                closeOnClick = false,
                                submenu = listOf(
                                    MiuixMenuEntry(
                                        label = "全部",
                                        selected = topBarHost.detailsState.filter.type == null,
                                        onClick = { topBarHost.applyDetailsType(null) }
                                    ),
                                    MiuixMenuEntry(
                                        label = "仅支出",
                                        selected = topBarHost.detailsState.filter.type == 0,
                                        onClick = { topBarHost.applyDetailsType(0) }
                                    ),
                                    MiuixMenuEntry(
                                        label = "仅收入",
                                        selected = topBarHost.detailsState.filter.type == 1,
                                        onClick = { topBarHost.applyDetailsType(1) }
                                    ),
                                    MiuixMenuEntry(
                                        label = "高级筛选…",
                                        onClick = { topBarHost.openAdvancedDetailsFilter() }
                                    ),
                                    MiuixMenuEntry(
                                        label = "重置筛选",
                                        onClick = { topBarHost.resetDetailsFilter() }
                                    )
                                )
                            )
                        )
                    } else {
                        add(
                            MiuixMenuEntry(
                                label = item.label,
                                icon = item.icon,
                                onClick = item.onClick
                            )
                        )
                    }
                }
                if (TopBarIconPrefs.STATS_TOOLS !in overflowIds) {
                    add(
                        MiuixMenuEntry(
                            label = "效率工具箱",
                            icon = detailsToolsIcon,
                            onClick = { MiuixFeatureCenterActivity.start(context) }
                        )
                    )
                }
                if (TopBarIconPrefs.RECORD_SETTINGS !in overflowIds) {
                    add(
                        MiuixMenuEntry(
                            label = "设置",
                            onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) }
                        )
                    )
                }
            }
        )
        }
    }
}

@Composable
private fun DetailsPeriodNavigator(
    mode: Int,
    date: LocalDate,
    isGlobal: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPickDate: () -> Unit
) {
    val hostView = LocalView.current
    val mainText = detailsCompactPeriodTitle(mode, date)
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
                .clickable(enabled = !isGlobal) {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onPrev()
                }
                .alpha(if (isGlobal) 0.3f else 1f),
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
                .clickable(enabled = !isGlobal) {
                    HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                    onNext()
                }
                .alpha(if (isGlobal) 0.3f else 1f),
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

private val DETAILS_PERIOD_TABS = listOf("年", "月", "周")

@Composable
private fun DetailsPeriodContent(
    transactions: List<Transaction>?,
    assetMap: Map<Int, AssetAccount>,
    showCurrency: Boolean,
    showReconciledBadge: Boolean,
    unifiedRemarkMode: Boolean,
    singleLineRemark: Boolean,
    bottomClearance: Dp,
    onTransactionClick: (Transaction) -> Unit,
    onPhotoClick: (String) -> Unit
) {
    if (transactions == null) {
        // 数据尚未就绪（首次进入、快速跨月翻页）：保持空白，不渲染“该周期暂无账单”与 0 汇总，避免闪烁
        Box(modifier = Modifier.fillMaxSize())
        return
    }
    val summary = remember(transactions) {
        var count = 0
        var exp = 0.0
        var inc = 0.0
        for (t in transactions) {
            if (t.type == 2 || t.category == "资产互转") continue
            count++
            if (t.type == 0) exp += t.amount
            else if (t.type == 1) inc += t.amount
        }
        Triple(count, exp, inc)
    }
    val (count, totalExpense, totalIncome) = summary
    val balance = totalIncome - totalExpense

    val groupedByDay = remember(transactions) {
        val zone = ZoneId.systemDefault()
        transactions.groupBy { t ->
            Instant.ofEpochMilli(t.date).atZone(zone).toLocalDate()
        }.entries.sortedByDescending { it.key }
    }

    val context = LocalContext.current
    val assetColorMap = remember(assetMap, context, MiuixTheme.isDark, MiuixTheme.isCoui, MiuixTheme.colorScheme) {
        assetMap.mapValues { (_, acc) -> Color(ThemeConfig.resolveAssetDisplayColor(context, acc)) }
    }
    val expenseGreen = FinanceColors.expenseGreen
    val incomeRed = FinanceColors.incomeRed

    val detailsOverscroll = com.example.budgetapp.miuix.rememberBookaOverscrollEffect()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        overscrollEffect = detailsOverscroll,
        flingBehavior = com.example.budgetapp.miuix.rememberBookaScrollFlingBehavior(detailsOverscroll),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomClearance
        )
    ) {
        item(key = "summary_header") {
            val masked = com.example.budgetapp.util.PrivacyMaskManager.isMasked
            val summaryText = buildAnnotatedString {
                withStyle(SpanStyle(color = MiuixTheme.colorScheme.onSurfaceVariantSummary)) {
                    append(String.format(Locale.CHINA, "账单 %d 条  ", count))
                }
                withStyle(SpanStyle(color = FinanceColors.expenseGreen)) {
                    append(if (masked) "支出 ****  " else String.format(Locale.CHINA, "支出 %.2f  ", totalExpense))
                }
                withStyle(SpanStyle(color = FinanceColors.incomeRed)) {
                    append(if (masked) "收入 ****  " else String.format(Locale.CHINA, "收入 %.2f  ", totalIncome))
                }
                withStyle(
                    SpanStyle(color = if (balance >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen)
                ) {
                    append(if (masked) "结余 ****" else String.format(Locale.CHINA, "结余 %.2f", balance))
                }
            }
            // 外层 8dp 底部留白严格还原原 spacedBy(8.dp) 的 item 间距
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text(
                    text = summaryText,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }

        if (groupedByDay.isEmpty()) {
            item(key = "empty_hint") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "该周期暂无账单",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            // 逐行懒加载：单行只组合当前可见项，首/中/尾用与 Miuix Card 同源的 squircleSurface 与 surfaceContainer 背景精确还原圆角，
            // 行间无间距并保留原分割线；日期组间与标题前保留 8dp 间距，稳定 key 保证增删重排不错位。
            groupedByDay.forEachIndexed { dayIndex, (day, dayList) ->
                item(key = "hdr_${day.toEpochDay()}") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        SmallTitle(
                            text = day.format(DETAILS_DAY_HEADER_FMT),
                            insideMargin = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
                items(
                    count = dayList.size,
                    key = { idx -> "tx_${dayList[idx].id}" },
                    contentType = { "detail_tx_row" }
                ) { idx ->
                    val tx = dayList[idx]
                    val cardCorner = if (MiuixTheme.isCoui) 24.dp else 16.dp
                    val topR = if (idx == 0) cardCorner else 0.dp
                    val bottomR = if (idx == dayList.lastIndex) cardCorner else 0.dp
                    val isLastRowOfGroup = idx == dayList.lastIndex
                    val groupBottomSpace = when {
                        !isLastRowOfGroup -> 0.dp
                        dayIndex < groupedByDay.lastIndex -> 8.dp
                        else -> 0.dp
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = groupBottomSpace)
                            .then(
                                if (MiuixTheme.isCoui) {
                                    Modifier
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = topR,
                                                topEnd = topR,
                                                bottomEnd = bottomR,
                                                bottomStart = bottomR
                                            )
                                        )
                                        .background(MiuixTheme.colorScheme.surfaceContainer)
                                } else {
                                    Modifier.squircleSurface(
                                        color = MiuixTheme.colorScheme.surfaceContainer,
                                        topStart = topR,
                                        topEnd = topR,
                                        bottomEnd = bottomR,
                                        bottomStart = bottomR
                                    )
                                }
                            )
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            DetailsTransactionRow(
                                transaction = tx,
                                asset = if (tx.assetId == 0) null else assetMap[tx.assetId],
                                assetColorMap = assetColorMap,
                                expenseGreen = expenseGreen,
                                incomeRed = incomeRed,
                                showCurrency = showCurrency,
                                showReconciledBadge = showReconciledBadge,
                                unifiedRemarkMode = unifiedRemarkMode,
                                singleLineRemark = singleLineRemark,
                                onClick = { onTransactionClick(tx) },
                                onPhotoClick = onPhotoClick
                            )
                            if (idx < dayList.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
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
private fun DetailsTransactionRow(
    transaction: Transaction,
    asset: AssetAccount?,
    assetColorMap: Map<Int, Color>,
    expenseGreen: Color,
    incomeRed: Color,
    showCurrency: Boolean,
    showReconciledBadge: Boolean,
    unifiedRemarkMode: Boolean,
    singleLineRemark: Boolean,
    onClick: () -> Unit,
    onPhotoClick: (String) -> Unit
) {
    val settled = transaction.isSettled

    val symbol = if (!transaction.currencySymbol.isNullOrEmpty()) transaction.currencySymbol else "¥"
    val displayAmount = remember(transaction.type, transaction.amount, showCurrency, symbol) {
        val amountStr = String.format(Locale.CHINA, "%.2f", transaction.amount)
        val baseAmount = if (showCurrency) "$symbol $amountStr" else amountStr
        when (transaction.type) {
            2 -> baseAmount
            1 -> "+$baseAmount"
            else -> "-$baseAmount"
        }
    }

    val amountColor = when {
        !settled -> MiuixTheme.colorScheme.disabledOnSurface
        transaction.type == 2 -> MiuixTheme.colorScheme.primary
        transaction.type == 1 -> incomeRed
        else -> expenseGreen
    }
    val primaryColor = if (settled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface
    val secondaryColor = if (settled) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.disabledOnSurface

    val noteText = remember(transaction.date, transaction.note, transaction.remark, unifiedRemarkMode) {
        if (unifiedRemarkMode) {
            val timeStr = Instant.ofEpochMilli(transaction.date)
                .atZone(ZoneId.systemDefault())
                .format(DETAILS_NOTE_TIME_FMT)
            val clean = ThemeConfig.extractEditableRemark(transaction.note, transaction.remark)
            if (clean.isEmpty()) timeStr else "$timeStr $clean"
        } else {
            transaction.note.orEmpty()
        }
    }
    val extraMeta = remember(transaction.payerLabel, transaction.location) {
        buildList {
            transaction.payerLabel?.takeIf { it.isNotBlank() }?.let { add("付款人：$it") }
            transaction.location?.takeIf { it.isNotBlank() }?.let { add("位置：$it") }
        }.joinToString(" · ")
    }

    val accentColor = if (settled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.disabledOnSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = settled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = transaction.category ?: "其他",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!transaction.subCategory.isNullOrEmpty()) {
                    Text(
                        text = transaction.subCategory,
                        fontSize = 12.sp,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (transaction.reconciled && showReconciledBadge) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = if (settled) 0.14f else 0.08f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "已核对",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = accentColor
                        )
                    }
                }
                if (!transaction.photoPath.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = settled) { onPhotoClick(transaction.photoPath) }
                            .padding(2.dp)
                    ) {
                        MiuixSymbolIcon(
                            symbol = MiuixIcons.Symbol.MiuixImageIcon,
                            contentDescription = "查看照片",
                            modifier = Modifier.size(14.dp),
                            tint = accentColor
                        )
                    }
                }
            }
            if (noteText.isNotEmpty()) {
                Text(
                    text = noteText,
                    fontSize = 12.sp,
                    color = secondaryColor,
                    maxLines = if (singleLineRemark) 1 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (extraMeta.isNotEmpty()) {
                Text(
                    text = extraMeta,
                    fontSize = 11.5.sp,
                    color = secondaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = com.example.budgetapp.util.PrivacyMaskManager.mask(displayAmount),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = amountColor
            )
            if (transaction.originalAmount > transaction.amount + 0.004) {
                Text(
                    text = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "原价 ****"
                    else String.format("原价 %.2f", transaction.originalAmount),
                    fontSize = 10.5.sp,
                    color = secondaryColor,
                    maxLines = 1
                )
            }
            if (asset != null) {
                val assetColor = if (!settled) {
                    MiuixTheme.colorScheme.disabledOnSurface
                } else if (unifiedRemarkMode) {
                    val hasRemarkOrPhoto = !transaction.remark.isNullOrEmpty() || !transaction.photoPath.isNullOrEmpty()
                    assetColorMap[asset.id] ?: if (hasRemarkOrPhoto) expenseGreen else incomeRed
                } else {
                    val hasRemarkOrPhoto = !transaction.remark.isNullOrEmpty() || !transaction.photoPath.isNullOrEmpty()
                    if (hasRemarkOrPhoto) expenseGreen else incomeRed
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (AssetIconHelper.hasSvgIcon(asset.svgIcon)) {
                        AndroidView(
                            modifier = Modifier.size(12.dp).clip(CircleShape),
                            factory = { ctx -> ImageView(ctx) },
                            update = { iv -> AssetIconHelper.bindSvgIcon(iv, asset.svgIcon) }
                        )
                    }
                    Text(
                        text = asset.name,
                        fontSize = 11.sp,
                        color = assetColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                val hasRemarkOrPhoto = !transaction.remark.isNullOrEmpty() || !transaction.photoPath.isNullOrEmpty()
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (!settled) MiuixTheme.colorScheme.disabledOnSurface
                            else if (hasRemarkOrPhoto) expenseGreen
                            else incomeRed
                        )
                )
            }
        }
    }
}
