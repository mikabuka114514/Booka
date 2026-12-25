package com.example.budgetapp.miuix

import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.assets.AccountFundLogCalculator
import com.example.budgetapp.assets.AccountFundLogCalculator.CategorySlice
import com.example.budgetapp.assets.AccountFundLogCalculator.Entry as FundEntry
import com.example.budgetapp.assets.AccountFundLogCalculator.FlowBucket
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.record.QuickRecordVisuals
import com.example.budgetapp.util.ThemeConfig
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.data.Entry as MpEntry
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * 账户资金明细页：账户卡片 + 时间/类型分段筛选 + 余额走势与收支对比图表 +
 * 分类构成环形图 + 按日分组流水。数据由账户当前余额与交易记录派生，不新增数据表。
 */
class MiuixAccountFundLogActivity : ComponentActivity() {
    companion object {
        const val EXTRA_ACCOUNT_ID = "extra_account_id"

        @JvmStatic
        fun start(context: Context, accountId: Int) {
            startFromBounds(context, accountId, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, accountId: Int, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixAccountFundLogActivity::class.java)
                .putExtra(EXTRA_ACCOUNT_ID, accountId)
            CardSourceBounds.startActivity(context, intent, bounds)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val accountId = intent.getIntExtra(EXTRA_ACCOUNT_ID, 0)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixAccountFundLogActivity, isOpen = false)
                }
            ) { controller ->
                MiuixAccountFundLogScreen(accountId = accountId, onBack = { controller.dismiss() })
            }
        }
    }
}

private data class BalanceNode(
    val axisLabel: String,
    val pointTime: String,
    val balance: Double,
    val delta: Double
)

@Composable
private fun MiuixAccountFundLogScreen(accountId: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val db = remember(appContext) { AppDatabase.getDatabase(appContext) }
    val accountsLiveData = remember(db) { db.assetAccountDao().getAllAssets() }
    val accounts by accountsLiveData.observeAsState(emptyList())
    val account = accounts.firstOrNull { it.id == accountId }
    val accountName = account?.name.orEmpty()
    val txLiveData = remember(db, accountId, accountName) {
        db.transactionDao().getAccountFundLogTransactionsLive(accountId, accountName)
    }
    val transactions by txLiveData.observeAsState(emptyList())
    val ledger = remember(account, accounts, transactions) {
        account?.let { AccountFundLogCalculator.build(it, accounts, transactions) }
    }

    MiuixAdaptiveScaffold(title = "资金明细", onBack = onBack) { paddingValues, listState ->
        if (account == null || ledger == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "账户不存在或已被删除",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            return@MiuixAdaptiveScaffold
        }

        val symbol = account.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
        var timeFilter by remember { mutableIntStateOf(0) }
        var typeFilter by remember { mutableIntStateOf(0) }
        var trendMode by remember { mutableIntStateOf(0) } // 0 余额走势, 1 收支对比

        val startMs = remember(timeFilter) { fundLogRangeStartMs(timeFilter) }
        val selectedType: Int? = when (typeFilter) {
            1 -> 0
            2 -> 1
            3 -> 2
            else -> null
        }
        val filtered = remember(ledger, startMs, selectedType) {
            if (startMs == Long.MIN_VALUE && selectedType == null) {
                ledger.entries
            } else {
                AccountFundLogCalculator.filter(ledger.entries, startMs, 0L, selectedType)
            }
        }
        val selectedNet = remember(filtered) { AccountFundLogCalculator.sumDelta(filtered) }
        val selectedInflow = remember(filtered) {
            filtered.filter { it.delta > 0 }.sumOf { it.delta }
        }
        val selectedOutflow = remember(filtered) {
            filtered.filter { it.delta < 0 }.sumOf { -it.delta }
        }
        val displayEntries = remember(filtered) { filtered.reversed() }
        val balanceNodes = remember(filtered, ledger.currentBalance) {
            if (filtered.isEmpty()) {
                emptyList()
            } else {
                val zone = ZoneId.systemDefault()
                val singleDay = Instant.ofEpochMilli(filtered.first().date).atZone(zone).toLocalDate() ==
                        Instant.ofEpochMilli(filtered.last().date).atZone(zone).toLocalDate()
                val labelFmt = DateTimeFormatter.ofPattern(if (singleDay) "HH:mm" else "MM-dd", Locale.CHINA)
                val fullFmt = DateTimeFormatter.ofPattern("MM月dd日 HH:mm", Locale.CHINA)
                val nodes = ArrayList<BalanceNode>(filtered.size + 1)
                nodes.add(
                    BalanceNode(
                        axisLabel = "期初",
                        pointTime = "区间期初",
                        balance = AccountFundLogCalculator.openingBalanceFor(filtered, ledger.currentBalance),
                        delta = 0.0
                    )
                )
                filtered.forEach { e ->
                    val dt = Instant.ofEpochMilli(e.date).atZone(zone)
                    nodes.add(
                        BalanceNode(
                            axisLabel = dt.format(labelFmt),
                            pointTime = dt.format(fullFmt),
                            balance = e.balanceAfter,
                            delta = e.delta
                        )
                    )
                }
                nodes
            }
        }
        val flowBuckets = remember(filtered, startMs) {
            AccountFundLogCalculator.buildFlowBuckets(filtered, startMs, System.currentTimeMillis())
        }
        val groupedByDay = remember(displayEntries) {
            displayEntries.groupBy {
                Instant.ofEpochMilli(it.date).atZone(ZoneId.systemDefault()).toLocalDate()
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. 账户概览卡片
            item(key = "overview") {
                FundOverviewCard(account = account, ledger = ledger, symbol = symbol)
            }

            // 2. 时间范围分段选择（与统计页一致的 Miuix 原生分段栏）
            item(key = "time_tabs") {
                MiuixSlidingTabRow(
                    tabs = listOf("全部", "近30天", "近90天", "今年"),
                    selectedTabIndex = timeFilter,
                    onTabSelected = { timeFilter = it }
                )
            }

            // 3. 趋势图表卡片（余额折线 / 收支柱状）
            item(key = "trend_chart") {
                FundTrendCard(
                    timeFilter = timeFilter,
                    typeFilter = typeFilter,
                    mode = trendMode,
                    onModeChange = { trendMode = it },
                    symbol = symbol,
                    nodes = balanceNodes,
                    buckets = flowBuckets,
                    selectedNet = selectedNet,
                    totalInflow = selectedInflow,
                    totalOutflow = selectedOutflow
                )
            }

            // 4. 类型筛选分段栏
            item(key = "type_tabs") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "筛选流水",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "${filtered.size} 笔 · 净变动 ${formatSignedMoney(symbol, selectedNet, true)}",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    MiuixSlidingTabRow(
                        tabs = listOf("全部", "支出", "收入", "转账"),
                        selectedTabIndex = typeFilter,
                        onTabSelected = { typeFilter = it }
                    )
                }
            }

            // 5. 分类构成环形图
            if (filtered.isNotEmpty()) {
                item(key = "category_pie") {
                    FundCategoryPieCard(
                        filtered = filtered,
                        typeFilter = typeFilter,
                        symbol = symbol
                    )
                }
            }

            // 6. 流水记录（按日分组）
            item(key = "records_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "流水记录",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (filtered.isEmpty()) "暂无数据" else "最新在前",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            if (groupedByDay.isEmpty()) {
                item(key = "empty_records") {
                    MiuixSubPageCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(QuickRecordVisuals.Receipt),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Text(
                                text = if (ledger.entries.isEmpty()) "该账户暂无资金流水" else "当前筛选条件下暂无流水",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            if (ledger.entries.isNotEmpty()) {
                                Text(
                                    text = "试试切换上方的时间范围或收支类型",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
            } else {
                groupedByDay.forEach { (day, dayList) ->
                    val dayKey = day.toEpochDay()
                    item(key = "day_header_$dayKey") {
                        val dayNet = dayList.sumOf { it.delta }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatFundDayHeader(day),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "净变动 ${formatSignedMoney(symbol, dayNet, true)}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                    item(key = "day_card_$dayKey") {
                        MiuixSubPageCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                dayList.forEachIndexed { idx, entry ->
                                    FundLogRow(
                                        entry = entry,
                                        symbol = symbol,
                                        onClick = {
                                            MiuixRecordEditorActivity.startForEdit(context, entry.transactionId)
                                        }
                                    )
                                    if (idx < dayList.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 66.dp, end = 16.dp),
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
    }
}

@Composable
private fun FundOverviewCard(
    account: AssetAccount,
    ledger: AccountFundLogCalculator.Ledger,
    symbol: String
) {
    val balanceWord = when (account.type) {
        1 -> "当前欠款"
        2 -> "当前借出"
        else -> "当前余额"
    }
    MiuixSubPageCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = account.name ?: "未命名账户",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = accountTypeLabel(account.type),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.13f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Text(
                text = balanceWord,
                fontSize = 12.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Text(
                text = formatSignedMoney(symbol, ledger.currentBalance, false),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface
            )

            HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OverviewMetric(
                    label = "期初余额",
                    value = formatSignedMoney(symbol, ledger.openingBalance, false),
                    valueColor = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                OverviewMetric(
                    label = "全部净变化",
                    value = formatSignedMoney(symbol, ledger.netChange, true),
                    valueColor = if (ledger.netChange >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen,
                    modifier = Modifier.weight(1f)
                )
                OverviewMetric(
                    label = "流水笔数",
                    value = ledger.entries.size.toString(),
                    valueColor = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(0.72f)
                )
            }

            Text(
                text = "期初余额按当前余额倒推，初始金额、手动调账等未生成流水的变动计入期初。",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f)
            )
            if (account.type == 3 && account.hasInvestmentPosition()) {
                Text(
                    text = "该账户有投资持仓：此处按账户金额计算，持仓市值浮动以资产页为准。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun OverviewMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun FundTrendCard(
    timeFilter: Int,
    typeFilter: Int,
    mode: Int,
    onModeChange: (Int) -> Unit,
    symbol: String,
    nodes: List<BalanceNode>,
    buckets: List<FlowBucket>,
    selectedNet: Double,
    totalInflow: Double,
    totalOutflow: Double
) {
    var selectedBalanceIdx by remember(mode, timeFilter, typeFilter, nodes.size) { mutableStateOf<Int?>(null) }
    var selectedBucketIdx by remember(mode, timeFilter, typeFilter, buckets.size) { mutableStateOf<Int?>(null) }

    MiuixSubPageCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (mode == 0) "余额走势" else "收支对比",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrendModePill(label = "余额曲线", selected = mode == 0) { onModeChange(0) }
                    TrendModePill(label = "收支柱状", selected = mode == 1) { onModeChange(1) }
                }
            }

            // 摘要读数栏：默认展示区间关键数字，点击图表后展示选中点详情
            if (filteredEmpty(nodes, buckets)) {
                Text(
                    text = "当前筛选范围内暂无资金变动",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else if (mode == 0) {
                val sel = selectedBalanceIdx?.takeIf { it in nodes.indices }
                if (sel == null) {
                    val endBalance = nodes.lastOrNull()?.balance ?: 0.0
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "期末余额 ${formatSignedMoney(symbol, endBalance, false)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "区间变动 ${formatSignedMoney(symbol, selectedNet, true)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (selectedNet >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                            )
                        }
                        Text(
                            text = "点击或滑动曲线查看每笔后的余额",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                } else {
                    val node = nodes[sel]
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = node.pointTime,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "余额 ${formatSignedMoney(symbol, node.balance, false)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary
                            )
                            if (sel > 0) {
                                Text(
                                    text = "变动 ${formatSignedMoney(symbol, node.delta, true)}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (node.delta >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                                )
                            }
                        }
                    }
                }
            } else {
                val sel = selectedBucketIdx?.takeIf { it in buckets.indices }
                if (sel == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "流入 ${formatSignedMoney(symbol, totalInflow, false)}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = FinanceColors.incomeRed
                        )
                        Text(
                            text = "流出 ${formatSignedMoney(symbol, totalOutflow, false)}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = FinanceColors.expenseGreen
                        )
                    }
                } else {
                    val bucket = buckets[sel]
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "${bucket.label} 时段汇总",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "流入 ${formatSignedMoney(symbol, bucket.inflow, false)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = FinanceColors.incomeRed
                            )
                            Text(
                                text = "流出 ${formatSignedMoney(symbol, bucket.outflow, false)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = FinanceColors.expenseGreen
                            )
                        }
                    }
                }
            }

            if (filteredEmpty(nodes, buckets)) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无图表数据",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            } else if (mode == 0) {
                FundBalanceLineChart(
                    nodes = nodes,
                    selectedIdx = selectedBalanceIdx,
                    onSelect = { selectedBalanceIdx = it }
                )
            } else {
                FundFlowBarChart(
                    buckets = buckets,
                    selectedIdx = selectedBucketIdx,
                    onSelect = { selectedBucketIdx = it }
                )
            }
        }
    }
}

private fun filteredEmpty(nodes: List<BalanceNode>, buckets: List<FlowBucket>): Boolean {
    return nodes.isEmpty() || buckets.isEmpty()
}

@Composable
private fun TrendModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun FundBalanceLineChart(
    nodes: List<BalanceNode>,
    selectedIdx: Int?,
    onSelect: (Int?) -> Unit
) {
    val primaryArgb = MiuixTheme.colorScheme.primary.toArgb()
    val summaryTextArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val dividerArgb = MiuixTheme.colorScheme.dividerLine.toArgb()
    val cardSurfaceArgb = MiuixTheme.colorScheme.surfaceContainer.toArgb()
    val neutralHighlightArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f).toArgb()
    val isDark = ThemeConfig.isMiuixEffectiveDark(LocalContext.current)

    key("fund_balance_line_${nodes.size}") {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(215.dp),
            factory = { ctx ->
                LineChart(ctx).apply {
                    description.isEnabled = false
                    axisRight.isEnabled = false
                    axisLeft.setDrawAxisLine(false)
                    axisLeft.enableGridDashedLine(10f, 8f, 0f)
                    xAxis.position = XAxis.XAxisPosition.BOTTOM
                    xAxis.granularity = 1f
                    xAxis.isGranularityEnabled = true
                    xAxis.setDrawGridLines(false)
                    xAxis.setDrawAxisLine(false)
                    legend.isEnabled = false
                    extraBottomOffset = 6f
                    extraTopOffset = 10f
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

                val entries = ArrayList<MpEntry>(nodes.size)
                nodes.forEachIndexed { idx, n -> entries.add(MpEntry(idx.toFloat(), n.balance.toFloat())) }
                val set = LineDataSet(entries, "余额").apply {
                    color = primaryArgb
                    lineWidth = 2.4f
                    mode = LineDataSet.Mode.LINEAR
                    setCircleColor(primaryArgb)
                    setDrawCircles(nodes.size <= 40)
                    circleRadius = 3.2f
                    setDrawCircleHole(true)
                    circleHoleRadius = 1.5f
                    circleHoleColor = cardSurfaceArgb
                    setDrawValues(false)
                    highLightColor = neutralHighlightArgb
                    highlightLineWidth = 1.0f
                    setDrawHorizontalHighlightIndicator(false)
                    enableDashedHighlightLine(8f, 6f, 0f)
                    setDrawFilled(true)
                    val topAlpha = if (isDark) 0x38 else 0x28
                    val topColor = (primaryArgb and 0x00FFFFFF) or (topAlpha shl 24)
                    fillDrawable = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(topColor, AndroidColor.TRANSPARENT)
                    )
                }
                chart.data = LineData(set)
                chart.xAxis.axisMinimum = 0f
                chart.xAxis.axisMaximum = (nodes.size - 1).coerceAtLeast(1).toFloat()
                chart.xAxis.labelCount = minOf(nodes.size, 6).coerceAtLeast(2)
                chart.xAxis.valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String {
                        val idx = value.toInt()
                        return if (abs(value - idx) < 0.01f && idx in nodes.indices) nodes[idx].axisLabel else ""
                    }
                }
                chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                    override fun onValueSelected(e: MpEntry?, h: Highlight?) {
                        val idx = e?.x?.toInt()
                        onSelect(if (idx != null && idx in nodes.indices) idx else null)
                    }

                    override fun onNothingSelected() {
                        onSelect(null)
                    }
                })
                chart.invalidate()
            }
        )
    }
}

@Composable
private fun FundFlowBarChart(
    buckets: List<FlowBucket>,
    selectedIdx: Int?,
    onSelect: (Int?) -> Unit
) {
    val incomeArgb = FinanceColors.incomeRed.toArgb()
    val expenseArgb = FinanceColors.expenseGreen.toArgb()
    val summaryTextArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val dividerArgb = MiuixTheme.colorScheme.dividerLine.toArgb()
    val neutralHighlightArgb = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f).toArgb()

    key("fund_flow_bar_${buckets.size}") {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(215.dp),
            factory = { ctx ->
                BarChart(ctx).apply {
                    description.isEnabled = false
                    axisRight.isEnabled = false
                    axisLeft.setDrawAxisLine(false)
                    axisLeft.enableGridDashedLine(10f, 8f, 0f)
                    xAxis.position = XAxis.XAxisPosition.BOTTOM
                    xAxis.granularity = 1f
                    xAxis.isGranularityEnabled = true
                    xAxis.setDrawGridLines(false)
                    xAxis.setDrawAxisLine(false)
                    legend.form = Legend.LegendForm.SQUARE
                    legend.formSize = 8f
                    legend.xEntrySpace = 14f
                    extraBottomOffset = 6f
                    extraTopOffset = 10f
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

                val inEntries = ArrayList<BarEntry>(buckets.size)
                val outEntries = ArrayList<BarEntry>(buckets.size)
                buckets.forEachIndexed { idx, b ->
                    inEntries.add(BarEntry(idx.toFloat(), b.inflow.toFloat()))
                    outEntries.add(BarEntry(idx.toFloat(), b.outflow.toFloat()))
                }
                val inSet = BarDataSet(inEntries, "流入").apply {
                    color = incomeArgb
                    highLightColor = neutralHighlightArgb
                    highLightAlpha = 70
                    setDrawValues(false)
                }
                val outSet = BarDataSet(outEntries, "流出").apply {
                    color = expenseArgb
                    highLightColor = neutralHighlightArgb
                    highLightAlpha = 70
                    setDrawValues(false)
                }
                val barData = BarData(inSet, outSet)
                barData.barWidth = 0.32f
                // groupWidth = 2*(0.32+0.04)+0.28 = 1.0，每组中心恰好落在整数 x 上
                barData.groupBars(-0.5f, 0.28f, 0.04f)
                chart.data = barData
                chart.xAxis.axisMinimum = -0.5f
                chart.xAxis.axisMaximum = buckets.size.toFloat() - 0.5f
                chart.xAxis.labelCount = minOf(buckets.size, 6).coerceAtLeast(1)
                chart.xAxis.valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String {
                        val idx = kotlin.math.round(value).toInt()
                        return if (abs(value - idx) < 0.02f && idx in buckets.indices) buckets[idx].label else ""
                    }
                }
                chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                    override fun onValueSelected(e: MpEntry?, h: Highlight?) {
                        val idx = e?.let { kotlin.math.round(it.x).toInt() }
                        onSelect(if (idx != null && idx in buckets.indices) idx else null)
                    }

                    override fun onNothingSelected() {
                        onSelect(null)
                    }
                })
                chart.invalidate()
            }
        )
    }
}

private val PiePalette = listOf(
    0xFF4F8CFF, 0xFFFF6B6B, 0xFF26A69A, 0xFFFFA726, 0xFFAB47BC,
    0xFF42A5F5, 0xFF66BB6A, 0xFFEC407A, 0xFF5C6BC0, 0xFF26C6DA
).map { Color(it) }

@Composable
private fun FundCategoryPieCard(
    filtered: List<FundEntry>,
    typeFilter: Int,
    symbol: String
) {
    // 0 流出, 1 流入；选择收入筛选时默认展示流入构成
    var flowTab by remember(typeFilter) { mutableIntStateOf(if (typeFilter == 2) 1 else 0) }
    val slices = remember(filtered, flowTab) {
        AccountFundLogCalculator.buildCategorySlices(filtered, flowTab == 1, 5)
    }
    var selectedLabel by remember(filtered, flowTab) { mutableStateOf<String?>(null) }

    if (slices.isEmpty()) return

    val totalAmount = remember(slices) { slices.sumOf { it.amount } }
    val selectedSlice = selectedLabel?.let { label -> slices.firstOrNull { it.label == label } }
    val onSurfaceArgb = MiuixTheme.colorScheme.onSurface.toArgb()

    MiuixSubPageCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "分类构成",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrendModePill(label = "流出构成", selected = flowTab == 0) { flowTab = 0 }
                    TrendModePill(label = "流入构成", selected = flowTab == 1) { flowTab = 1 }
                }
            }

            Text(
                text = if (selectedSlice != null) {
                    "${selectedSlice.label} · 占比 ${String.format(Locale.CHINA, "%.1f", selectedSlice.fraction * 100)}%"
                } else {
                    "点击圆环或分类可高亮查看 · 仅统计当前筛选流水"
                },
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )

            AndroidView(
                modifier = Modifier.fillMaxWidth().height(210.dp),
                factory = { ctx ->
                    PieChart(ctx).apply {
                        description.isEnabled = false
                        holeRadius = 60f
                        transparentCircleRadius = 64f
                        setTransparentCircleAlpha(22)
                        setHoleColor(AndroidColor.TRANSPARENT)
                        setDrawEntryLabels(false)
                        isRotationEnabled = false
                        setUsePercentValues(true)
                        setExtraOffsets(10f, 8f, 10f, 8f)
                        legend.isEnabled = false
                        setCenterTextSize(15f)
                    }
                },
                update = { chart ->
                    val entries = slices.map { PieEntry(it.amount.toFloat(), it.label) }
                    val colors = slices.mapIndexed { idx, slice ->
                        val argb = if (slice.label == "其他") {
                            AndroidColor.parseColor("#8A8F99")
                        } else {
                            PiePalette[idx % PiePalette.size].toArgb()
                        }
                        argb
                    }
                    val set = PieDataSet(entries, "").apply {
                        this.colors = colors
                        sliceSpace = 2.5f
                        valueTextSize = 11f
                        valueTextColor = AndroidColor.WHITE
                        yValuePosition = PieDataSet.ValuePosition.INSIDE_SLICE
                        xValuePosition = PieDataSet.ValuePosition.INSIDE_SLICE
                        valueFormatter = object : ValueFormatter() {
                            override fun getFormattedValue(value: Float): String {
                                return if (value < 5f) "" else String.format(Locale.CHINA, "%.0f%%", value)
                            }
                        }
                    }
                    chart.setCenterTextColor(onSurfaceArgb)
                    chart.data = PieData(set)
                    chart.centerText = if (selectedSlice != null) {
                        formatMoneyCompact(symbol, selectedSlice.amount)
                    } else {
                        formatMoneyCompact(symbol, totalAmount)
                    }
                    chart.setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: MpEntry?, h: Highlight?) {
                            val label = (e as? PieEntry)?.label
                            selectedLabel = if (label == selectedLabel) null else label
                        }

                        override fun onNothingSelected() {
                            selectedLabel = null
                        }
                    })
                    chart.invalidate()
                }
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                slices.forEachIndexed { idx, slice ->
                    val dotColor = if (slice.label == "其他") {
                        Color(0xFF8A8F99)
                    } else {
                        PiePalette[idx % PiePalette.size]
                    }
                    val isSelected = slice.label == selectedLabel
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                                else Color.Transparent
                            )
                            .clickable { selectedLabel = if (isSelected) null else slice.label }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                        Text(
                            text = slice.label,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = String.format(Locale.CHINA, "%.1f%%", slice.fraction * 100),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        Text(
                            text = formatSignedMoney(symbol, slice.amount, false),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FundLogRow(
    entry: FundEntry,
    symbol: String,
    onClick: () -> Unit
) {
    val deltaColor = if (entry.delta >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
    val iconVisual = remember(entry.transactionType, entry.title, entry.transaction.category) {
        if (entry.transactionType == 2) {
            Triple(QuickRecordVisuals.Coins, QuickRecordVisuals.visualFor("投资").background, true)
        } else {
            val v = QuickRecordVisuals.visualFor(entry.transaction.category.orEmpty())
            Triple(v.iconRes, v.background, true)
        }
    }
    val timeText = remember(entry.date) {
        Instant.ofEpochMilli(entry.date).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(iconVisual.second),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconVisual.first),
                contentDescription = null,
                tint = QuickRecordVisuals.Ink,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = entry.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                overflow = TextOverflow.Clip
            )
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    overflow = TextOverflow.Clip
                )
            }
            Text(
                text = "$timeText · 余额 ${formatSignedMoney(symbol, entry.balanceAfter, false)}",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.88f)
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatSignedMoney(symbol, entry.delta, true),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = deltaColor,
                overflow = TextOverflow.Clip
            )
        }
    }
}

private fun formatFundDayHeader(day: LocalDate): String {
    val today = LocalDate.now(ZoneId.systemDefault())
    val weekday = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[day.dayOfWeek.value - 1]
    val md = "${day.monthValue}月${day.dayOfMonth}日"
    return when (day) {
        today -> "今天 · $md"
        today.minusDays(1) -> "昨天 · $md"
        else -> if (day.year == today.year) "$md · $weekday" else "${day.year}年$md"
    }
}

private fun formatMoneyCompact(symbol: String, value: Double): String {
    return String.format(Locale.CHINA, "%s%.2f", symbol, abs(value))
}

private fun fundLogRangeStartMs(timeFilter: Int): Long {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val day: LocalDate = when (timeFilter) {
        1 -> today.minusDays(29)
        2 -> today.minusDays(89)
        3 -> LocalDate.of(today.year, 1, 1)
        else -> return Long.MIN_VALUE
    }
    return day.atStartOfDay(zone).toInstant().toEpochMilli()
}

private fun accountTypeLabel(type: Int): String = when (type) {
    0 -> "资产"
    1 -> "负债"
    2 -> "借出"
    3 -> "理财"
    4 -> "分期"
    else -> "账户"
}

private fun formatSignedMoney(symbol: String, value: Double, withSign: Boolean): String {
    val absText = String.format(Locale.CHINA, "%.2f", abs(value))
    val sign = when {
        withSign && value >= 0 -> "+"
        value < 0 -> "-"
        else -> ""
    }
    return "$sign$symbol$absText"
}
