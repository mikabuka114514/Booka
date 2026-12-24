package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.assets.AccountFundLogCalculator
import com.example.budgetapp.assets.AccountFundLogCalculator.Entry
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * P2-1 账户资金明细页：不新增数据表，由账户当前余额 + 交易记录（含资产互转对方）派生。
 * 列表按最新在前展示，滚动余额按时间正序计算；点击流水进入账单详情编辑。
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

@Composable
private fun MiuixAccountFundLogScreen(accountId: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val db = remember(appContext) { AppDatabase.getDatabase(appContext) }
    val accounts by db.assetAccountDao().getAllAssets().observeAsState(emptyList())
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
        val displayEntries = remember(filtered) { filtered.reversed() }
        val dateTimeFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA) }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SmallTitle(text = "账户概览")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = account.name ?: "未命名账户",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = accountTypeLabel(account.type),
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "当前余额 ${formatSignedMoney(symbol, ledger.currentBalance, false)}",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FundSummaryCell(
                                label = "期初余额（倒推）",
                                value = formatSignedMoney(symbol, ledger.openingBalance, false),
                                modifier = Modifier.weight(1f)
                            )
                            FundSummaryCell(
                                label = "全部净变化",
                                value = formatSignedMoney(symbol, ledger.netChange, ledger.netChange >= 0),
                                valueColor = if (ledger.netChange >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen,
                                modifier = Modifier.weight(1f)
                            )
                            FundSummaryCell(
                                label = "流水笔数",
                                value = ledger.entries.size.toString(),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "期初余额 = 当前余额 - 全部流水净变化；账户初始金额、手动调账、未生成流水的计息等会体现在期初余额中。",
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (account.type == 3 && account.hasInvestmentPosition()) {
                            Text(
                                text = "该账户有投资持仓：此处按账户金额计算，持仓市值浮动以资产页为准。",
                                fontSize = 11.5.sp,
                                lineHeight = 17.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "筛选")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChipRow(
                            label = "时间",
                            options = listOf("全部", "近30天", "近90天", "今年"),
                            selected = timeFilter,
                            onSelected = { timeFilter = it }
                        )
                        FilterChipRow(
                            label = "类型",
                            options = listOf("全部", "支出", "收入", "转账"),
                            selected = typeFilter,
                            onSelected = { typeFilter = it }
                        )
                        Text(
                            text = String.format(
                                Locale.CHINA,
                                "筛选结果 %d 笔 · 净变动 %s",
                                filtered.size,
                                formatSignedMoney(symbol, selectedNet, selectedNet >= 0)
                            ),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            if (displayEntries.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (ledger.entries.isEmpty()) "该账户暂无资金流水" else "当前筛选条件下暂无流水",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(displayEntries, key = { "${it.transactionId}-${it.transferIn}" }) { entry ->
                    FundLogRow(
                        entry = entry,
                        symbol = symbol,
                        dateText = Instant.ofEpochMilli(entry.date)
                            .atZone(ZoneId.systemDefault())
                            .format(dateTimeFmt),
                        onClick = {
                            MiuixRecordEditorActivity.startForEdit(context, entry.transactionId)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FundSummaryCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = MiuixTheme.colorScheme.onSurface
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FilterChipRow(
    label: String,
    options: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEachIndexed { index, text ->
                val active = index == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                        )
                        .clickable { onSelected(index) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = text,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun FundLogRow(
    entry: Entry,
    symbol: String,
    dateText: String,
    onClick: () -> Unit
) {
    val deltaColor = if (entry.delta >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatSignedMoney(symbol, entry.delta, entry.delta >= 0),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = deltaColor
                )
            }
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = dateText,
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "变动后余额 ${formatSignedMoney(symbol, entry.balanceAfter, false)}",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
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