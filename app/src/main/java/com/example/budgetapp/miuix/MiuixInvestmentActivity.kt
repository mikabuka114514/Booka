package com.example.budgetapp.miuix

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.InvestmentTrade
import com.example.budgetapp.investment.InvestmentCostEngine
import com.example.budgetapp.miuix.record.QuickRecordVisuals
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.SimpleXlsxWriter
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import org.json.JSONObject
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.Text
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 理财台账（买入 / 卖出）：按账户汇总持仓数量、移动加权成本、市值、浮盈与已实现盈亏，
 * 支持补记买卖、删除台账与导出 Excel。
 *
 * 账户持仓仍写回 AssetAccount.investmentHoldingJson，与资产页/净资产口径保持一致。
 */
class MiuixInvestmentActivity : ComponentActivity() {

    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixInvestmentActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        setContent {
            MiuixInvestmentScreen(
                viewModel = viewModel,
                onBack = { finish() },
                onExport = { accounts, trades -> exportInvestmentTrades(this, accounts, trades) }
            )
        }
    }
}

/** 导出全部理财买卖台账为 xlsx，并唤出系统分享。设置页内嵌路由与独立 Activity 共用。 */
internal fun exportInvestmentTrades(
    context: Context,
    accounts: List<AssetAccount>,
    trades: List<InvestmentTrade>
) {
    if (trades.isEmpty()) {
        MiuixToastHelper.showShort(context, "还没有买卖记录可导出")
        return
    }
    val appContext = context.applicationContext
    val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    Thread {
        val message = runCatching {
            val accountNames = accounts.associate { it.id to (it.name ?: "理财账户") }
            val holdingSymbols = accounts.associate { it.id to holdingSymbol(it) }
            val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
            val headers = listOf("账户", "标的", "成交时间", "方向", "数量", "单价", "金额", "费用", "已实现盈亏", "币种", "备注")
            val rows = ArrayList<List<SimpleXlsxWriter.CellValue>>()
            rows.add(headers.map { SimpleXlsxWriter.CellValue.str(it) })
            for (trade in trades.sortedWith(compareBy({ it.tradeTime }, { it.id }))) {
                rows.add(
                    listOf(
                        SimpleXlsxWriter.CellValue.str(accountNames[trade.accountId] ?: "理财账户"),
                        SimpleXlsxWriter.CellValue.str(holdingSymbols[trade.accountId] ?: ""),
                        SimpleXlsxWriter.CellValue.str(dateFmt.format(Date(trade.tradeTime))),
                        SimpleXlsxWriter.CellValue.str(if (trade.isBuy) "买入" else "卖出"),
                        SimpleXlsxWriter.CellValue.num(trade.quantity),
                        SimpleXlsxWriter.CellValue.num(trade.price),
                        SimpleXlsxWriter.CellValue.num(trade.amount),
                        SimpleXlsxWriter.CellValue.num(trade.fee),
                        SimpleXlsxWriter.CellValue.num(trade.realizedPnl),
                        SimpleXlsxWriter.CellValue.str(trade.currencySymbol),
                        SimpleXlsxWriter.CellValue.str(trade.note)
                    )
                )
            }
            val file = File(appContext.cacheDir, "buka_investment_trades_${UUID.randomUUID().toString().take(8)}.xlsx")
            FileOutputStream(file).use { out ->
                SimpleXlsxWriter.write(
                    out,
                    listOf(
                        SimpleXlsxWriter.SheetSpec(
                            "理财台账",
                            rows,
                            intArrayOf(16, 16, 18, 8, 12, 12, 12, 10, 14, 8, 24),
                            true
                        )
                    )
                )
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            mainHandler.post {
                val intent = if (context is android.app.Activity) {
                    Intent.createChooser(share, "导出理财台账")
                } else {
                    Intent.createChooser(share, "导出理财台账").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(intent)
            }
            ""
        }.getOrElse { "导出失败：${it.message}" }
        if (message.isNotEmpty()) {
            mainHandler.post { MiuixToastHelper.showShort(context, message) }
        }
    }.start()
}

private fun holdingSymbol(account: AssetAccount): String {
    return runCatching {
        val json = account.investmentHoldingJson
        if (json.isNullOrBlank()) "" else JSONObject(json).optString("symbol", "")
    }.getOrDefault("")
}

private fun holdingLatestPrice(account: AssetAccount): Double {
    return runCatching {
        val json = account.investmentHoldingJson
        if (json.isNullOrBlank()) 0.0 else JSONObject(json).optDouble("latestPrice", 0.0)
    }.getOrDefault(0.0)
}

@Composable
internal fun MiuixInvestmentScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    onExport: (List<AssetAccount>, List<InvestmentTrade>) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val db = remember { AppDatabase.getDatabase(context) }
    val accounts by remember(db) { db.assetAccountDao().getAllAssets() }.observeAsState(emptyList())
    val trades by remember(db) { db.investmentTradeDao().getAllTradesLive() }.observeAsState(emptyList())
    val investAccounts = remember(accounts) { accounts.filter { it.type == 3 } }
    val tradesByAccount = remember(trades) { trades.groupBy { it.accountId } }

    var dialogAccountId by remember { mutableIntStateOf(0) }
    var dialogDirection by remember { mutableIntStateOf(InvestmentTrade.DIRECTION_BUY) }
    var quantityText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var feeText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<InvestmentTrade?>(null) }

    val totals = remember(investAccounts, tradesByAccount) {
        var marketValue = 0.0
        var cost = 0.0
        var realized = 0.0
        for (account in investAccounts) {
            val accountTrades = tradesByAccount[account.id].orEmpty()
            val snapshot = InvestmentCostEngine.compute(accountTrades)
            if (snapshot.hasPosition()) {
                marketValue += account.investmentMarketValue()
                cost += snapshot.totalCost
            }
            realized += snapshot.realizedPnl
        }
        Triple(marketValue, cost, realized)
    }

    MiuixAdaptiveScaffold(title = "理财台账", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SmallTitle(text = "理财总览")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "持仓市值  ${formatMoney(totals.first)}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "持仓成本  ${formatMoney(totals.second)}  ·  浮动盈亏  ${formatSigned(totals.first - totals.second)}",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = "已实现盈亏  ${formatSigned(totals.third)}",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "导出 Excel",
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    onExport(investAccounts, trades)
                                }
                            )
                        }
                        Text(
                            text = "买卖记录只影响该理财账户自身的持仓与金额，不会改动其他账户余额。市值为「持仓数量 × 最新价 + 盈亏偏差」，请在账户编辑页维护最新价。",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            if (investAccounts.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "还没有理财账户，先在资产页新增类型为「理财」的账户。",
                            modifier = Modifier.padding(16.dp),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                items(investAccounts, key = { it.id }) { account ->
                    val accountTrades = remember(tradesByAccount, account.id) {
                        tradesByAccount[account.id].orEmpty().sortedWith(compareBy({ it.tradeTime }, { it.id }))
                    }
                    val snapshot = remember(accountTrades) { InvestmentCostEngine.compute(accountTrades) }
                    val symbol = account.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
                    val latestPrice = holdingLatestPrice(account)
                    val marketValue = if (snapshot.hasPosition()) account.investmentMarketValue() else account.amount
                    val costValue = if (snapshot.hasPosition()) snapshot.totalCost else account.amount
                    val unrealized = if (snapshot.hasPosition()) {
                        snapshot.unrealizedPnl(if (latestPrice > 0.0) latestPrice else 0.0)
                    } else 0.0
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = account.name ?: "理财账户",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val label = holdingSymbol(account)
                                    if (label.isNotBlank()) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                                Text(
                                    text = "$symbol${String.format(Locale.CHINA, "%.2f", marketValue)}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "持仓 ${formatQuantity(snapshot.quantity)}  ·  成本 ${formatMoney(costValue)}  ·  均价 $symbol${String.format(Locale.CHINA, "%.4f", snapshot.averageCost)}",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "浮盈 ${formatSigned(unrealized)}  ·  已实现 ${formatSigned(snapshot.realizedPnl)}",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    text = "买入",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        dialogAccountId = account.id
                                        dialogDirection = InvestmentTrade.DIRECTION_BUY
                                        quantityText = ""
                                        priceText = ""
                                        amountText = ""
                                        feeText = ""
                                        noteText = ""
                                    }
                                )
                                TextButton(
                                    text = "卖出",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        dialogAccountId = account.id
                                        dialogDirection = InvestmentTrade.DIRECTION_SELL
                                        quantityText = ""
                                        priceText = ""
                                        amountText = ""
                                        feeText = ""
                                        noteText = ""
                                    }
                                )
                            }
                            if (accountTrades.isEmpty()) {
                                Text(
                                    text = "暂无买卖记录",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            } else {
                                accountTrades.asReversed().take(20).forEach { trade ->
                                    TradeRow(
                                        trade = trade,
                                        onDelete = {
                                            HapticUtils.longPress(hostView)
                                            deleteTarget = trade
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

    // 买入 / 卖出录入
    val isBuy = dialogDirection == InvestmentTrade.DIRECTION_BUY
    val quantity = quantityText.trim().toDoubleOrNull() ?: 0.0
    val price = priceText.trim().toDoubleOrNull() ?: 0.0
    val amount = amountText.trim().toDoubleOrNull() ?: (quantity * price)
    val tradeTitle = if (isBuy) "记录买入" else "记录卖出"
    val tradeSummary = if (isBuy) {
        "买入会按移动加权平均法更新持仓单位成本；账户金额增加「成交金额 + 费用」。"
    } else {
        "卖出会按当前单位成本结转，并计算已实现盈亏；账户金额扣除「成交金额 - 费用」。"
    }
    val tradeFields: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = quantityText,
                    onValueChange = { quantityText = sanitizeDecimal(it) },
                    label = "数量",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                TextField(
                    value = priceText,
                    onValueChange = { priceText = sanitizeDecimal(it) },
                    label = "单价",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = amountText,
                    onValueChange = { amountText = sanitizeDecimal(it) },
                    label = "成交金额（默认数量×单价）",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                TextField(
                    value = feeText,
                    onValueChange = { feeText = sanitizeDecimal(it) },
                    label = "费用",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            TextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = "备注（选填）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    val onSaveTrade: () -> Unit = {
        val trade = InvestmentTrade().apply {
            accountId = dialogAccountId
            direction = dialogDirection
            tradeTime = System.currentTimeMillis()
            this.quantity = quantity
            this.price = price
            this.amount = amount
            fee = feeText.trim().toDoubleOrNull() ?: 0.0
            note = noteText.trim()
        }
        viewModel.recordInvestmentTrade(trade) { outcome ->
            if (outcome?.ok == true) {
                dialogAccountId = 0
                HapticUtils.confirm(hostView)
                MiuixToastHelper.showShort(context, "已记录")
            } else {
                HapticUtils.reject(hostView)
                MiuixToastHelper.showShort(context, outcome?.message ?: "记录失败")
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = dialogAccountId > 0,
            title = tradeTitle,
            message = tradeSummary,
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { dialogAccountId = 0 },
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "保存",
                        onClick = onSaveTrade,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { dialogAccountId = 0 }
        ) {
            tradeFields()
        }
    } else {
        WindowDialog(
            show = dialogAccountId > 0,
            title = tradeTitle,
            summary = tradeSummary,
            onDismissRequest = { dialogAccountId = 0 }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tradeFields()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { dialogAccountId = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "保存",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onSaveTrade,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // 删除台账确认
    var lastDeleteTarget by remember { mutableStateOf(deleteTarget) }
    LaunchedEffect(deleteTarget) {
        if (deleteTarget != null) lastDeleteTarget = deleteTarget
    }
    val activeDeleteTrade = deleteTarget ?: lastDeleteTarget
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = deleteTarget != null,
            title = "删除这笔台账",
            message = "删除后会按剩余台账重算持仓数量、单位成本与账户金额，已实现盈亏也会一并回退。",
            confirmText = "删除",
            cancelText = "取消",
            isDestructive = true,
            onConfirm = {
                val tradeId = activeDeleteTrade?.id ?: return@CouiConfirmDialog
                deleteTarget = null
                viewModel.deleteInvestmentTrade(tradeId) { outcome ->
                    if (outcome?.ok == true) {
                        MiuixToastHelper.showShort(context, "已删除")
                    } else {
                        MiuixToastHelper.showShort(context, outcome?.message ?: "删除失败")
                    }
                }
            },
            onDismissRequest = { deleteTarget = null }
        )
    } else {
        WindowDialog(
            show = deleteTarget != null,
            title = "删除这笔台账",
            summary = "删除后会按剩余台账重算持仓数量、单位成本与账户金额，已实现盈亏也会一并回退。",
            onDismissRequest = { deleteTarget = null }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { deleteTarget = null },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "删除",
                    colors = ButtonDefaults.textButtonColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        textColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    onClick = {
                        val tradeId = activeDeleteTrade?.id ?: return@TextButton
                        deleteTarget = null
                        viewModel.deleteInvestmentTrade(tradeId) { outcome ->
                            if (outcome?.ok == true) {
                                MiuixToastHelper.showShort(context, "已删除")
                            } else {
                                MiuixToastHelper.showShort(context, outcome?.message ?: "删除失败")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TradeRow(trade: InvestmentTrade, onDelete: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val dateText = remember(trade.tradeTime) {
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(trade.tradeTime))
    }
    val symbol = trade.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiuixTagBadge(
            text = if (trade.isBuy) "买" else "卖",
            color = colors.onSurface,
            backgroundColor = if (trade.isBuy) QuickRecordVisuals.Ink.copy(alpha = 0.12f)
            else colors.onSurface.copy(alpha = 0.08f),
            cornerRadius = 6.dp,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            fontSize = 11.sp
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${formatQuantity(trade.quantity)} @ $symbol${String.format(Locale.CHINA, "%.4f", trade.price)}",
                fontSize = 12.5.sp,
                color = colors.onSurface
            )
            Text(
                text = buildString {
                    append(dateText)
                    append(" · ")
                    append(symbol)
                    append(String.format(Locale.CHINA, "%.2f", trade.amount))
                    if (trade.fee > 0.004) append(" · 费 $symbol${String.format(Locale.CHINA, "%.2f", trade.fee)}")
                    if (!trade.isBuy) append(" · 已实现 ${formatSigned(trade.realizedPnl)}")
                    if (trade.note.isNotBlank()) append(" · ${trade.note}")
                },
                fontSize = 11.5.sp,
                color = colors.onSurfaceVariantSummary
            )
        }
        Text(
            text = "删除",
            fontSize = 11.5.sp,
            color = colors.error,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onDelete() }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun sanitizeDecimal(raw: String): String {
    val filtered = raw.filter { it.isDigit() || it == '.' }
    val firstDot = filtered.indexOf('.')
    return if (firstDot < 0) filtered else {
        filtered.substring(0, firstDot + 1) + filtered.substring(firstDot + 1).replace(".", "")
    }
}

private fun formatMoney(value: Double): String = String.format(Locale.CHINA, "¥%.2f", value)

private fun formatSigned(value: Double): String =
    String.format(Locale.CHINA, "%s¥%.2f", if (value < 0) "-" else "", kotlin.math.abs(value))

private fun formatQuantity(value: Double): String =
    if (value == 0.0) "0" else String.format(Locale.CHINA, "%.4f", value).trimEnd('0').trimEnd('.')
