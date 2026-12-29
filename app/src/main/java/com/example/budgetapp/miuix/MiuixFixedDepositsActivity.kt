package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 定期存款台账：只读聚合现有 type=3 && isFixedTerm 的资产账户，
 * 提供在存本金/预计收益/到期倒计时与到期结息入口。
 *
 * 不新建表：定期存款仍以 AssetAccount 的定期字段为唯一数据源。
 */
class MiuixFixedDepositsActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            startFromBounds(context, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, bounds: CardSourceBounds?) {
            CardSourceBounds.startActivity(
                context,
                Intent(context, MiuixFixedDepositsActivity::class.java),
                bounds
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                MiuixFixedDepositsScreen(
                    onBack = { controller.dismiss() },
                    onSettle = { account ->
                        // 结息走 ViewModel 事务：幂等查重 + 更新理财账户余额 + 记利息收入一次完成。
                        viewModel.settleFixedDeposit(account.id) { outcome ->
                            val message = outcome?.message
                            if (!message.isNullOrBlank()) {
                                MiuixToastHelper.showShort(
                                    this@MiuixFixedDepositsActivity,
                                    message
                                )
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun MiuixFixedDepositsScreen(onBack: () -> Unit, onSettle: (AssetAccount) -> Unit) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    val assetsLiveData = remember(db) { db.assetAccountDao().getAllAssets() }
    val assets by assetsLiveData.observeAsState(emptyList())
    val deposits = assets.filter { it.type == 3 && it.isFixedTerm }
    val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA) }
    val today = LocalDate.now()
    val totalPrincipal = deposits.sumOf { it.amount }
    val totalExpected = deposits.sumOf { it.expectedReturn }
    val totalInterest = deposits.sumOf { (it.expectedReturn - it.amount).coerceAtLeast(0.0) }

    MiuixAdaptiveScaffold(title = "定期存款", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "汇总")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("在存本金  ${formatMoney(totalPrincipal)}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("预计总收益  ${formatMoney(totalExpected)}", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text("预计利息  ${formatMoney(totalInterest)}  ·  ${deposits.size} 笔", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text("在存明细", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(text = "理财台账", onClick = {
                            MiuixInvestmentActivity.start(context)
                        })
                        TextButton(text = "新增定期存款", onClick = {
                            MiuixAssetEditorActivity.startForNew(context, 3)
                        })
                    }
                }
            }
            if (deposits.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "还没有定期存款记录，点右上角「新增定期存款」创建。",
                            modifier = Modifier.padding(16.dp),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                items(deposits, key = { it.id }) { account ->
                    val depositDate = if (account.depositDate > 0L) {
                        Instant.ofEpochMilli(account.depositDate).atZone(ZoneId.systemDefault()).toLocalDate()
                    } else null
                    val maturityDate = depositDate?.plusMonths(account.durationMonths.toLong())
                    val remainingDays = maturityDate?.let { ChronoUnit.DAYS.between(today, it) }
                    val interest = (account.expectedReturn - account.amount).coerceAtLeast(0.0)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(account.name ?: "未命名定期", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(formatMoney(account.amount), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "年利率 ${String.format(Locale.CHINA, "%.2f%%", account.interestRate)}  ·  存期 ${account.durationMonths} 个月  ·  预计利息 ${formatMoney(interest)}",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                if (depositDate != null && maturityDate != null) {
                                    val dayText = when {
                                        remainingDays == null -> ""
                                        remainingDays > 0 -> "剩余 $remainingDays 天"
                                        remainingDays == 0L -> "今天到期"
                                        else -> "已到期 ${-remainingDays} 天"
                                    }
                                    "存入 ${depositDate.format(dateFmt)}  ·  到期 ${maturityDate.format(dateFmt)}  ·  $dayText"
                                } else "尚未填写存入时间",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(text = "编辑", onClick = {
                                    MiuixAssetEditorActivity.startForEdit(context, account.id)
                                })
                                val due = maturityDate != null && !maturityDate.isAfter(today)
                                if (due && interest > 0.005) {
                                    TextButton(text = "到期结息", onClick = { onSettle(account) })
                                } else if (due) {
                                    Text(
                                        text = "已结息",
                                        fontSize = 12.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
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

private fun formatMoney(value: Double): String =
    String.format(Locale.CHINA, "¥%.2f", value)
