package com.example.budgetapp.miuix.record

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.RenewalItem
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.MiuixGlassTextButton
import com.example.budgetapp.miuix.MiuixAssetTransferActivity
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.HapticUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.LinearProgressIndicator
import com.example.budgetapp.design.ProgressIndicatorDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class CalendarMode { WEEK, MONTH, STRETCHED }

private val calendarSectionSpacing = 12.dp
internal val recordCalendarSurfaceCorner = 22.dp

internal enum class CalendarDragTarget { CALENDAR, BILLS }

internal class CalendarDrag {
    private var target: CalendarDragTarget? = null

    fun route(atWeek: Boolean, listCanScrollBack: Boolean, delta: Float): CalendarDragTarget {
        target?.let { return it }
        val next = if (atWeek && (listCanScrollBack || delta < 0f)) {
            CalendarDragTarget.BILLS
        } else {
            CalendarDragTarget.CALENDAR
        }
        target = next
        return next
    }

    fun finish(): CalendarDragTarget? = target.also { target = null }
}

// 周/月之间展开与收起共用的短滑动阈值：拖过 22% 距离即可吸附到目标状态
private const val CALENDAR_SNAP_FRACTION = 0.22f
private const val CALENDAR_FLING_THRESHOLD_DP = 360f
private const val DEFAULT_CALENDAR_FLING_THRESHOLD_PX = 1000f

internal data class CalendarAnchors(val week: Int, val month: Int, val stretched: Int) {
    fun height(mode: CalendarMode): Float = when (mode) {
        CalendarMode.WEEK -> week
        CalendarMode.MONTH -> month
        CalendarMode.STRETCHED -> stretched
    }.toFloat()

    fun closest(height: Float, from: CalendarMode = CalendarMode.MONTH): CalendarMode {
        val expandLine = week + (month - week) * CALENDAR_SNAP_FRACTION
        val collapseLine = month - (month - week) * CALENDAR_SNAP_FRACTION
        val stretchLine = (month + stretched) / 2f
        if (from == CalendarMode.WEEK) {
            return when {
                height < expandLine -> CalendarMode.WEEK
                height > stretchLine -> CalendarMode.STRETCHED
                else -> CalendarMode.MONTH
            }
        }
        return when {
            height < collapseLine -> CalendarMode.WEEK
            height > stretchLine -> CalendarMode.STRETCHED
            else -> CalendarMode.MONTH
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordDayBillRow(
    bill: Transaction,
    asset: AssetAccount?,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isDark = MiuixTheme.isDark
    val shape = RoundedCornerShape(
        topStart = if (isFirst) 18.dp else 0.dp,
        topEnd = if (isFirst) 18.dp else 0.dp,
        bottomStart = if (isLast) 18.dp else 0.dp,
        bottomEnd = if (isLast) 18.dp else 0.dp
    )
    val catLabel = if (!bill.subCategory.isNullOrBlank()) "${bill.category} / ${bill.subCategory}" else bill.category.orEmpty()
    val isTransfer = bill.type == 2 || bill.category == "资产互转"
    val visual = remember(bill.category, bill.type) {
        when {
            isTransfer -> QuickRecordVisuals.visualFor("杂项")
            bill.category.isNullOrBlank() -> QuickRecordVisuals.visualFor("其他")
            else -> QuickRecordVisuals.visualFor(bill.category, abs(bill.category.hashCode()))
        }
    }
    val noteText = com.example.budgetapp.util.ThemeConfig.extractEditableRemark(bill.note, bill.remark)
    val timeStr = remember(bill.date) {
        RECORD_DAY_TIME_FORMAT.get()!!.format(java.util.Date(bill.date))
    }
    val isIncome = bill.type == 1
    val amountColor = when (bill.type) {
        1 -> FinanceColors.incomeRed
        0 -> FinanceColors.expenseGreen
        else -> MiuixTheme.colorScheme.onSurface
    }
    val sign = if (isIncome) "+" else if (bill.type == 0) "-" else ""
    val symbol = bill.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = if (isFirst) calendarSectionSpacing else 0.dp
            )
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(visual.background),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(visual.iconRes),
                    contentDescription = null,
                    tint = QuickRecordVisuals.Ink,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val relationBadge = when {
                    bill.type == 0 && bill.reimburseStatus == Transaction.REIMBURSE_PENDING -> "待报销"
                    bill.type == 0 && (bill.reimbursedAmount > 0.004
                            || bill.reimburseStatus == Transaction.REIMBURSE_DONE) -> "关联·1笔"
                    bill.type == 1 && bill.excludeFromStats
                            && ((bill.category ?: "").contains("退款")
                            || (bill.note ?: "").contains("退款")
                            || (bill.remark ?: "").contains("退款")) -> "关联·1笔"
                    else -> ""
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = catLabel,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (relationBadge.isNotEmpty()) {
                        Text(
                            text = relationBadge,
                            fontSize = 10.5.sp,
                            color = MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                        )
                    }
                }
                val subLine = buildString {
                    append(timeStr)
                    if (asset != null) append(" · ${asset.name}")
                    if (noteText.isNotEmpty()) append(" · $noteText")
                }
                Text(
                    text = subLine,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = com.example.budgetapp.util.PrivacyMaskManager.mask(
                    String.format(Locale.CHINA, "%s%s%.2f", sign, symbol, bill.amount)
                ),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = amountColor
            )
        }
        if (!isLast) {
            com.example.budgetapp.design.HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = if (MiuixTheme.isCoui) {
                    MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.28f)
                } else {
                    MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.45f)
                }
            )
        }
    }
}

internal class CalendarMotion(
    val anchors: CalendarAnchors,
    initialMode: CalendarMode,
    private val yearTransition: RecordYearTransition? = null,
    private val flingThresholdPx: Float = DEFAULT_CALENDAR_FLING_THRESHOLD_PX,
) {
    private var settledMode: CalendarMode = initialMode
    private var gestureHeight by mutableFloatStateOf(anchors.height(initialMode))
    /** 当前已确定（或正在收尾吸附）的目标状态，供外部切换视图时比对。 */
    val settledTarget: CalendarMode get() = settledMode
    val height: Float
        get() {
            val transition = yearTransition ?: return gestureHeight
            if (transition.stage == YearStage.MONTH) return gestureHeight
            val sheet = transition.sheetHeightPx
            return if (sheet > 0f) sheet else gestureHeight
        }
    var isSettling by mutableStateOf(false)
        private set
    private var settling: Job? = null

    val atWeek get() = height <= anchors.week
    val fold get() = ((anchors.month - height) / (anchors.month - anchors.week)).coerceIn(0f, 1f)

    fun interrupt() {
        settling?.cancel()
        settling = null
        isSettling = false
    }

    fun snapTo(mode: CalendarMode) {
        interrupt()
        gestureHeight = anchors.height(mode)
        settledMode = mode
    }

    fun drag(delta: Float): Float {
        if (delta == 0f) return 0f
        interrupt()
        val before = height
        gestureHeight = (before + delta).coerceIn(anchors.week.toFloat(), anchors.stretched.toFloat())
        return height - before
    }

    // 松手后的吸附目标：快速滑动按方向直接展开/收起，其余情况按当前高度与起始模式就近吸附
    fun resolveSettleTarget(velocity: Float): CalendarMode {
        if (abs(velocity) >= flingThresholdPx) {
            return if (velocity > 0f) {
                when (settledMode) {
                    CalendarMode.WEEK -> CalendarMode.MONTH
                    CalendarMode.MONTH -> CalendarMode.STRETCHED
                    CalendarMode.STRETCHED -> CalendarMode.STRETCHED
                }
            } else {
                when (settledMode) {
                    CalendarMode.WEEK -> CalendarMode.WEEK
                    CalendarMode.MONTH -> CalendarMode.WEEK
                    CalendarMode.STRETCHED -> CalendarMode.MONTH
                }
            }
        }
        return anchors.closest(height, settledMode)
    }

    fun settle(
        scope: CoroutineScope,
        onSettled: (CalendarMode) -> Unit,
        target: CalendarMode? = null,
        velocity: Float = 0f
    ) {
        interrupt()
        val resolved = target ?: resolveSettleTarget(velocity)
        settledMode = resolved
        val end = anchors.height(resolved)
        if (height == end) {
            onSettled(resolved)
            return
        }
        isSettling = true
        settling = scope.launch {
            animate(
                initialValue = height,
                targetValue = end,
                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
            ) { value, _ -> gestureHeight = value }
            gestureHeight = end
            isSettling = false
            onSettled(resolved)
        }
    }
}


private val RECORD_DAY_TIME_FORMAT = ThreadLocal.withInitial {
    java.text.SimpleDateFormat("HH:mm", Locale.getDefault())
}

@Composable
internal fun ThreeStateCalendar(
    modifier: Modifier,
    selection: CalendarDateSelection,
    today: LocalDate,
    mode: CalendarMode,
    yearTransition: RecordYearTransition,
    yearTransitionGeometry: YearTransitionGeometry,
    onMode: (CalendarMode) -> Unit,
    onPageDate: (LocalDate) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    summaries: Map<LocalDate, RecordCalendarTotals>,
    dailyBudgets: Map<LocalDate, RecordDayBudget>,
    showBudgetDates: Boolean,
    showBudgetCard: Boolean,
    budgetLoaded: Boolean,
    heatmapEnabled: Boolean,
    heatmapMetric: Int,
    dayAmountMode: Int = RecordHeatmapPrefs.DAY_AMOUNT_DUAL,
    lunar: Map<LocalDate, String>,
    monthly: RecordCalendarTotals,
    filter: Int,
    hideOvertime: Boolean,
    onFilter: (Int) -> Unit,
    renewalItems: List<RenewalItem>,
    bills: List<Transaction>,
    assets: Map<Int, AssetAccount>,
    bottomClearance: Dp,
    calendarBackground: Color,
    drawerBackground: Color,
    summaryBackground: Color,
    openBill: (Transaction) -> Unit,
    billActions: (Transaction) -> Unit,
    onAddBill: () -> Unit,
) {
    val hostView = LocalView.current
    val creditAccounts = remember(assets) {
        assets.values.filter { it.hasCreditBillingConfig() }
    }
    val selectedDayRepayAccounts = remember(selection.date, creditAccounts) {
        CreditCardBillingHelper.getRepaymentMapForMonth(
            selection.date.year, selection.date.monthValue, creditAccounts
        )[selection.date.dayOfMonth].orEmpty()
    }
    val selectedDayBillAccounts = remember(selection.date, creditAccounts) {
        CreditCardBillingHelper.getBillingMapForMonth(
            selection.date.year, selection.date.monthValue, creditAccounts
        )[selection.date.dayOfMonth].orEmpty()
    }
    val gridData = remember(
        summaries, dailyBudgets, showBudgetDates, lunar, renewalItems, creditAccounts,
        heatmapEnabled, heatmapMetric, dayAmountMode
    ) {
        CalendarGridData(
            summaries = summaries,
            dailyBudgets = if (showBudgetDates) dailyBudgets else emptyMap(),
            lunar = lunar,
            renewalItems = renewalItems,
            creditAccounts = creditAccounts,
            heatmapEnabled = heatmapEnabled,
            heatmapMetric = heatmapMetric,
            dayAmountMode = dayAmountMode
        )
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val selectedDate = selection.date
        val density = LocalDensity.current
        val calendarCorner = recordCalendarSurfaceCorner
        val preferredFooterHeight = calendarCorner + 4.dp
        val footerHeight = minOf(preferredFooterHeight, maxHeight / 5)
        val handleHeight = 3.dp
        val handleCenter = if (footerHeight < preferredFooterHeight) footerHeight / 2 else 17.dp
        val handleTop = (handleCenter - handleHeight / 2).coerceAtLeast(0.dp)
        val anchors = with(density) {
            val gridLimit = constraints.maxHeight - footerHeight.roundToPx()
            val stretched = (gridLimit - bottomClearance.roundToPx() - 16.dp.roundToPx())
                .coerceAtLeast(7)
            val compactLimit = (gridLimit - 90.dp.roundToPx()).coerceAtLeast(6)
            val scaledFont = fontScale.coerceIn(1f, 1.35f)
            // Use the same five-row reference height for every month.
            val month = minOf((340.dp * scaledFont).roundToPx(), stretched - 1, compactLimit)
            val week = minOf((56.dp * scaledFont).roundToPx(), month / 6)
            CalendarAnchors(week, month, stretched)
        }
        val surfaceBackdropHeight = maxHeight
        val motion = remember(anchors) {
            CalendarMotion(
                anchors,
                mode,
                yearTransition,
                flingThresholdPx = with(density) { CALENDAR_FLING_THRESHOLD_DP.dp.toPx() }
            )
        }
        DisposableEffect(motion) { onDispose { motion.interrupt() } }
        SideEffect {
            yearTransition.weekHeightPx = anchors.week.toFloat()
            yearTransition.monthHeightPx = anchors.month.toFloat()
            yearTransition.stretchedGridHeightPx = anchors.stretched.toFloat()
        }
        LaunchedEffect(motion, yearTransition.stage) {
            when (yearTransition.stage) {
                YearStage.ENTERING -> motion.interrupt()
                // 离开年视图时直接把日历落在目标视图（周 / 月 / 展开月历），缩放与折叠在同一条过渡里完成，不再二次吸附
                YearStage.LEAVING -> motion.snapTo(yearTransition.calendarMode)
                else -> Unit
            }
        }
        val scope = rememberCoroutineScope()
        val onSettled by rememberUpdatedState(onMode)
        // 右上角视图切换等外部入口直接改 mode 时，让日历平滑吸附到对应状态；
        // 手势拖动结束会同步 mode，此时 settledTarget 已一致，不会重复动画。
        LaunchedEffect(motion, mode, yearTransition.stage) {
            if (yearTransition.stage == YearStage.MONTH && motion.settledTarget != mode) {
                motion.settle(scope, onSettled, target = mode)
            }
        }
        val list = rememberLazyListState()
        LaunchedEffect(selectedDate) { list.scrollToItem(0) }
        val inWeek by remember(motion) { derivedStateOf { motion.atWeek } }
        val connection = remember(motion, scope, list) {
            object : NestedScrollConnection {
                private val drag = CalendarDrag()

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                    if (drag.route(motion.atWeek, list.canScrollBackward, available.y) == CalendarDragTarget.CALENDAR) {
                        motion.drag(available.y)
                        // Keep even the excess delta in this gesture once the calendar reaches a stop.
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (drag.finish() == CalendarDragTarget.CALENDAR) {
                        motion.settle(scope, onSettled, velocity = available.y)
                        return Velocity(0f, available.y)
                    }
                    return Velocity.Zero
                }
            }
        }
        val calendarDrag = remember(motion, list) { CalendarDrag() }
        val billsEdgeGate = remember { HapticUtils.ScrollEdgeGate(0.5f) }
        val dragState = rememberDraggableState { delta ->
            if (delta != 0f) {
                when (calendarDrag.route(motion.atWeek, list.canScrollBackward, delta)) {
                    CalendarDragTarget.CALENDAR -> motion.drag(delta)
                    CalendarDragTarget.BILLS -> {
                        val requested = -delta
                        val consumed = list.dispatchRawDelta(requested)
                        if (billsEdgeGate.onOffsetChanged(requested - consumed)) {
                            HapticUtils.scrollEdge(hostView)
                        }
                    }
                }
            }
        }
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            startDragImmediately = motion.isSettling,
            onDragStarted = {
                motion.interrupt()
                list.stopScroll()
                billsEdgeGate.onOffsetChanged(0f)
            },
            onDragStopped = { velocity ->
                billsEdgeGate.onOffsetChanged(0f)
                if (calendarDrag.finish() != CalendarDragTarget.BILLS) {
                    motion.settle(scope, onSettled, velocity = velocity)
                }
            }
        )
        val colors = MiuixTheme.colorScheme
        val wallpaper = false
        val baseCalendarShape = remember(calendarCorner) {
            RoundedCornerShape(bottomStart = calendarCorner, bottomEnd = calendarCorner)
        }
        Layout(
            modifier = Modifier.fillMaxSize()
                .then(if (yearTransition.stage == YearStage.MONTH) Modifier.clipToBounds() else Modifier),
            content = {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            clip = true
                            shape = if (wallpaper && yearTransition.stage != YearStage.MONTH) {
                                val corner = calendarCorner * (1f - yearTransition.motionProgress)
                                RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
                            } else {
                                baseCalendarShape
                            }
                        }
                        .then(dragModifier)
                ) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(if (!wallpaper) calendarBackground else Color.Transparent)
                    ) {
                        Box(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(footerHeight)
                                .semantics {
                                    contentDescription = "日历拖拽手柄"
                                    customActions = CalendarMode.entries.map { target ->
                                        val label = when (target) {
                                            CalendarMode.WEEK -> "收起为周历"
                                            CalendarMode.MONTH -> "显示普通月历"
                                            CalendarMode.STRETCHED -> "拉伸月历"
                                        }
                                        CustomAccessibilityAction(label) {
                                            motion.settle(scope, onSettled, target)
                                            true
                                        }
                                    }
                                },
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                Modifier.padding(top = handleTop).size(36.dp, handleHeight)
                                    .graphicsLayer { alpha = yearTransition.drawerAlpha }
                                    .clip(CircleShape)
                                    .background(colors.outline.copy(alpha = 0.5f))
                            )
                        }
                    }
                }
                val calendarOverscroll = com.example.budgetapp.miuix.rememberBookaOverscrollEffect()
                LazyColumn(
                    overscrollEffect = calendarOverscroll,
                    flingBehavior = com.example.budgetapp.miuix.rememberBookaScrollFlingBehavior(calendarOverscroll),
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer { alpha = yearTransition.drawerAlpha }
                        .background(drawerBackground)
                        .nestedScroll(connection),
                    state = list,
                    contentPadding = PaddingValues(bottom = bottomClearance)
                ) {
                    item(key = "monthly_totals") {
                        MonthlySummary(monthly, filter, hideOvertime, onFilter, summaryBackground)
                    }
                    if (selectedDayRepayAccounts.isNotEmpty() || selectedDayBillAccounts.isNotEmpty()) {
                        item(key = "credit_reminder") {
                            CreditBillingReminderCard(
                                repayAccounts = selectedDayRepayAccounts,
                                billAccounts = selectedDayBillAccounts,
                                background = summaryBackground
                            )
                        }
                    }
                    if (showBudgetCard) {
                        item(key = "day_budget") {
                            DailyBudgetCard(selectedDate, today, dailyBudgets[selectedDate], budgetLoaded, summaryBackground)
                        }
                    }
                    if (bills.isEmpty()) {
                        item(key = "empty_day") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    if (selection.date == today) "今天还没有账单" else "这一天还没有账单",
                                    modifier = if (!wallpaper) Modifier
                                        else Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    color = colors.onSurfaceVariantSummary,
                                    fontSize = 14.sp
                                )
                                Text(
                                    "记下一笔，之后可以从月历里快速找到。",
                                    color = colors.onSurfaceVariantSummary.copy(alpha = 0.78f),
                                    fontSize = 12.sp
                                )
                                MiuixGlassTextButton(
                                    text = "记一笔",
                                    onClick = onAddBill,
                                    primary = true
                                )
                            }
                        }
                    }
                    itemsIndexed(bills, key = { _, bill -> bill.id }) { index, bill ->
                        RecordDayBillRow(
                            bill = bill,
                            asset = assets[bill.assetId],
                            isFirst = index == 0,
                            isLast = index == bills.lastIndex,
                            onClick = { openBill(bill) },
                            onLongClick = { billActions(bill) }
                        )
                    }
                }
                Box(
                    Modifier.fillMaxSize()
                        .then(
                            if (yearTransition.stage == YearStage.MONTH) {
                                Modifier.clipToBounds()
                            } else {
                                // 年/月视图缩放时在顶栏底边裁剪，防止月历网格越过标题栏
                                Modifier.drawWithContent {
                                    clipRect(top = -yearTransitionGeometry.weekHeaderHeight) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            }
                        )
                        .graphicsLayer {
                            if (yearTransition.stage != YearStage.MONTH) {
                                val progress = yearTransition.motionProgress
                                val zoom = yearTransitionGeometry.zoomScale
                                val scale = (1f + (zoom - 1f) * (1f - progress)) / zoom
                                val monthCenter = yearTransitionGeometry.monthCenter(motion.height)
                                transformOrigin = TransformOrigin.Center
                                scaleX = scale
                                scaleY = scale
                                translationX = (yearTransitionGeometry.tileCenter.x - monthCenter.x) * progress
                                translationY = (yearTransitionGeometry.tileCenter.y - monthCenter.y) * progress
                                alpha = yearTransition.monthAlpha
                            }
                        }
                        .then(dragModifier)
                ) {
                    CalendarPager(
                        motion, inWeek, selection, today, gridData, filter,
                        onPageDate, onSelectDate
                    )
                }
            }
        ) { measurables, bounds ->
            val footer = footerHeight.roundToPx()
            val gridHeight = motion.height.roundToInt().coerceAtMost((bounds.maxHeight - footer).coerceAtLeast(0))
            val height = (gridHeight + footer).coerceAtMost(bounds.maxHeight)
            val surfaceHeight = if (wallpaper && yearTransition.stage != YearStage.MONTH) {
                (height + ((bounds.maxHeight - height) * yearTransition.motionProgress).roundToInt())
                    .coerceAtMost(bounds.maxHeight)
            } else {
                height
            }
            val calendarSurface = measurables[0].measure(bounds.copy(minHeight = surfaceHeight, maxHeight = surfaceHeight))
            // Measure the list at its settled size so drag frames only move it.
            val sheetHeight = (bounds.maxHeight - anchors.week - footer).coerceAtLeast(0)
            val sheet = measurables[1].measure(bounds.copy(minHeight = sheetHeight, maxHeight = sheetHeight))
            val calendarGrid = measurables[2].measure(bounds.copy(minHeight = gridHeight, maxHeight = gridHeight))
            layout(bounds.maxWidth, bounds.maxHeight) {
                calendarSurface.placeRelative(0, 0)
                sheet.placeRelative(0, surfaceHeight)
                calendarGrid.placeRelative(0, 0)
            }
        }
    }
}


@Composable
private fun CreditBillingReminderCard(
    repayAccounts: List<AssetAccount>,
    billAccounts: List<AssetAccount>,
    background: Color,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme
    RecordSummaryCard(background) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repayAccounts.forEach { acc ->
                val accent = Color(CreditCardBillingHelper.resolveHighlightColorInt(acc))
                val sym = acc.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(8.dp).background(accent, CircleShape))
                            Text(
                                "${acc.name} · 还款日",
                                color = colors.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            if (acc.amount > 0.005) {
                                if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "当前待还 ${com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT}"
                                else "当前待还 $sym${String.format(Locale.US, "%.2f", acc.amount)}"
                            }
                            else "当前已结清",
                            color = colors.onSurfaceVariantSummary,
                            fontSize = 12.5.sp
                        )
                    }
                    if (acc.amount > 0.005) {
                        Text(
                            text = "一键还款",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .clickable {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                    MiuixAssetTransferActivity.startForRepayment(
                                        context,
                                        acc.id,
                                        acc.amount,
                                        "${acc.name} 还款"
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            billAccounts.forEach { acc ->
                val accent = Color(CreditCardBillingHelper.resolveBillingHighlightColorInt(acc))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).background(accent, CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${acc.name} · 账单日",
                            color = colors.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            CreditCardBillingHelper.formatRuleShortText(acc),
                            color = colors.onSurfaceVariantSummary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyBudgetCard(
    date: LocalDate,
    today: LocalDate,
    budget: RecordDayBudget?,
    loaded: Boolean,
    background: Color,
) {
    val colors = MiuixTheme.colorScheme
    val title = if (date == today) "今日预算" else "${date.monthValue}月${date.dayOfMonth}日预算"
    RecordSummaryCard(background) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (budget == null) {
                Text(
                    if (loaded) "当月暂无可用预算" else "正在加载",
                    color = colors.onSurfaceVariantSummary,
                    fontSize = 13.sp
                )
            } else {
                val statusColor = if (budget.exceeded) FinanceColors.incomeRed else FinanceColors.expenseGreen
                val amounts = if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) {
                    "已用 ${com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT} / 日预算 ${com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT}"
                } else {
                    String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales.let { if (it.isEmpty) java.util.Locale.getDefault() else it[0] }, "已用 %.2f / 日预算 %.2f", budget.spent, budget.limit)
                }
                Text(amounts, color = colors.onSurfaceVariantSummary, fontSize = 13.sp)
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = budget.progress,
                    height = 5.dp,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = statusColor)
                )
                val status = if (budget.exceeded) "已超支" else "剩余"
                Text(
                    if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) "$status ${com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT}"
                    else String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales.let { if (it.isEmpty) java.util.Locale.getDefault() else it[0] }, "%s %.2f", status, abs(budget.limit - budget.spent)),
                    color = statusColor,
                    fontSize = 13.sp
                )
            }
        }
    }
}


@Composable
private fun MonthlySummary(
    totals: RecordCalendarTotals,
    filter: Int,
    hideOvertime: Boolean,
    onFilter: (Int) -> Unit,
    background: Color,
) {
    val colors = MiuixTheme.colorScheme
    // 与资产模块 @drawable/ripple_stat_item (#331677FF) 保持完全一致的水波纹色值
    val pressColor = colors.primary.copy(alpha = 0.20f)
    val pressIndication = remember(pressColor) { RecordSummaryIndication(pressColor) }
    val displaysHours = filter == 4
    val labels = if (hideOvertime) listOf("收入", "支出", "结余") else listOf("收入", "支出", "结余", "加班")
    val filters = if (hideOvertime) listOf(1, 2, 0) else listOf(1, 2, 0, 3)
    val values = buildList {
        add(formatSummary(totals.income))
        add(formatSummary(-totals.expense, forceMinus = true))
        add(formatSummary(totals.balance))
        if (!hideOvertime) {
            add(if (displaysHours) String.format(Locale.US, "%.1fh", totals.overtimeHours) else formatSummary(totals.overtimePay))
        }
    }
    val valueColors = buildList {
        add(FinanceColors.incomeRed)
        add(FinanceColors.expenseGreen)
        add(colors.primary)
        if (!hideOvertime) {
            add(FinanceColors.warning)
        }
    }
    val activeFilter = if (filter in 3..4) 3 else filter
    RecordSummaryCard(background) {
        Row(
            Modifier.fillMaxWidth().padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            labels.indices.forEach { index ->
                val active = filters[index] == activeFilter
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                        .clickable(
                            interactionSource = null,
                            indication = pressIndication,
                            role = Role.Button,
                            onClick = { onFilter(filters[index]) }
                        )
                        .padding(horizontal = 3.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        labels[index],
                        color = if (active) colors.primary else colors.onSurfaceVariantSummary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Text(
                        values[index], color = valueColors[index], fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}


@Composable
private fun RecordSummaryCard(background: Color, content: @Composable () -> Unit) {
    val wallpaper = false
    Box(
        Modifier.fillMaxWidth()
            .padding(start = 16.dp, top = calendarSectionSpacing, end = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (!wallpaper) background else Color.Transparent)
    ) {
        
        content()
    }
}


private fun formatSummary(amount: Double, forceMinus: Boolean = false): String {
    if (com.example.budgetapp.util.PrivacyMaskManager.isMasked) {
        return com.example.budgetapp.util.PrivacyMaskManager.MASK_TEXT
    }
    val prefix = if (forceMinus || amount < 0) "-" else "+"
    val result = prefix + String.format(Locale.US, "%.2f", abs(amount))
    return if (result.length > 8) result.substringBefore('.') else result
}
