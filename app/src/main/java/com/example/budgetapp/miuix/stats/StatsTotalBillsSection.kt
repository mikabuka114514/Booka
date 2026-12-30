package com.example.budgetapp.miuix.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.bookaVerticalScroll
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import java.util.Locale

/**
 * 统计页「总账单」卡片：总笔数 / 收支笔数 / 结余 / 最大单笔，
 * 附历年总账单对比入口与多维分析排行（分类、角色、标签、星期）。
 */
@Composable
internal fun StatsTotalBillsCard(
    snapshot: StatsSnapshot,
    onOpenAnnualCompare: () -> Unit
) {
    val summary = snapshot.billSummary ?: return
    val colors = MiuixTheme.colorScheme
    val groups = snapshot.dimensionGroups
    var selectedGroup by remember(snapshot) { mutableIntStateOf(0) }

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
                Column {
                    Text(
                        text = "总账单",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = "${snapshot.scopeStr} · ${snapshot.periodDate.year}",
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = 0.12f))
                        .clickable { onOpenAnnualCompare() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "历年对比 →",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BillMetricTile(
                    label = "总笔数",
                    value = "${summary.totalCount}",
                    sub = "支出 ${summary.expenseCount} · 收入 ${summary.incomeCount}",
                    valueColor = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                BillMetricTile(
                    label = "净结余",
                    value = String.format(
                        Locale.CHINA, "%s%.2f",
                        if (summary.balance >= 0) "+" else "", summary.balance
                    ),
                    sub = "日均 ${String.format(Locale.CHINA, "%.1f", summary.avgPerDay)} 笔",
                    valueColor = if (summary.balance >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BillMetricTile(
                    label = "总支出",
                    value = String.format(Locale.CHINA, "%.2f", summary.totalExpense),
                    sub = null,
                    valueColor = FinanceColors.expenseGreen,
                    modifier = Modifier.weight(1f)
                )
                BillMetricTile(
                    label = "总收入",
                    value = String.format(Locale.CHINA, "%.2f", summary.totalIncome),
                    sub = null,
                    valueColor = FinanceColors.incomeRed,
                    modifier = Modifier.weight(1f)
                )
            }

            if (summary.largestExpense > 0.01) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.onSurface.copy(alpha = 0.04f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "最大单笔支出",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                    Text(
                        text = "¥${String.format(Locale.CHINA, "%.2f", summary.largestExpense)}" +
                            if (summary.largestExpenseLabel.isNotBlank()) " · ${summary.largestExpenseLabel}" else "",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (groups.isNotEmpty()) {
                val safeIndex = selectedGroup.coerceIn(0, groups.size - 1)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groups.forEachIndexed { idx, group ->
                        val selected = idx == safeIndex
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (selected) colors.primary.copy(alpha = 0.16f)
                                    else colors.onSurface.copy(alpha = 0.05f)
                                )
                                .clickable { selectedGroup = idx }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = group.title,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colors.primary else colors.onSurfaceVariantSummary
                            )
                        }
                    }
                }
                DimensionRankingList(group = groups[safeIndex])
            }
        }
    }
}

@Composable
private fun BillMetricTile(
    label: String,
    value: String,
    sub: String?,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.onSurface.copy(alpha = 0.035f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = label, fontSize = 11.5.sp, color = colors.onSurfaceVariantSummary)
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (sub != null) {
            Text(
                text = sub,
                fontSize = 10.5.sp,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DimensionRankingList(group: StatsDimensionGroup) {
    val colors = MiuixTheme.colorScheme
    val barColors = listOf(
        colors.primary,
        FinanceColors.expenseGreen,
        FinanceColors.incomeRed,
        Color(0xFFF59E0B),
        Color(0xFF8B5CF6)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        group.items.forEachIndexed { idx, item ->
            val barColor = barColors[idx % barColors.size]
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(12.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(barColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = item.label,
                            fontSize = 12.5.sp,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.count > 0) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${item.count}笔",
                                fontSize = 10.5.sp,
                                color = colors.onSurfaceVariantSummary
                            )
                        }
                    }
                    Text(
                        text = String.format(Locale.CHINA, "%.2f (%.1f%%)", item.amount, item.percent),
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.onSurface.copy(alpha = 0.06f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((item.percent / 100.0).toFloat().coerceIn(0.02f, 1f))
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor.copy(alpha = 0.85f))
                    )
                }
            }
        }
    }
}

/**
 * 历年总账单对比弹窗：按年份展示支出、收入、结余、笔数与相对最大值的比例条。
 */
@Composable
internal fun AnnualBillsCompareDialog(
    show: Boolean,
    years: List<StatsAnnualBill>,
    loading: Boolean,
    onDismiss: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val summaryText = "全部有效账本年份的收支笔数与结余变化（已排除不计统计与资产互转）"
    val annualBody: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) {
                Text(
                    text = "正在统计历年账单…",
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else if (years.isEmpty()) {
                Text(
                    text = "暂无历史账单可对比",
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                val maxExpense = (years.maxOfOrNull { it.expense } ?: 0.0).coerceAtLeast(0.01)
                val maxIncome = (years.maxOfOrNull { it.income } ?: 0.0).coerceAtLeast(0.01)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (MiuixTheme.isCoui) Modifier else Modifier.heightIn(max = 400.dp).bookaVerticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    years.forEach { y ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.onSurface.copy(alpha = 0.04f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${y.year}年",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = "${y.count} 笔 · 结余 ${if (y.balance >= 0) "+" else ""}${String.format(Locale.CHINA, "%.2f", y.balance)}",
                                    fontSize = 11.5.sp,
                                    color = if (y.balance >= 0) FinanceColors.incomeRed else FinanceColors.expenseGreen
                                )
                            }
                            AnnualBarRow(
                                label = "支出",
                                amount = y.expense,
                                color = FinanceColors.expenseGreen,
                                fraction = (y.expense / maxExpense).toFloat()
                            )
                            AnnualBarRow(
                                label = "收入",
                                amount = y.income,
                                color = FinanceColors.incomeRed,
                                fraction = (y.income / maxIncome).toFloat()
                            )
                        }
                    }
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = show,
            title = "历年总账单对比",
            message = summaryText,
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "知道了",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = onDismiss
        ) {
            annualBody()
        }
    } else {
        WindowDialog(
            show = show,
            title = "历年总账单对比",
            summary = summaryText,
            onDismissRequest = onDismiss
        ) {
            annualBody()
        }
    }
}

@Composable
private fun AnnualBarRow(
    label: String,
    amount: Double,
    color: Color,
    fraction: Float
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier.width(28.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.onSurface.copy(alpha = 0.06f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color.copy(alpha = 0.85f))
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = String.format(Locale.CHINA, "%.2f", amount),
            fontSize = 11.sp,
            color = colors.onSurface,
            modifier = Modifier.width(76.dp)
        )
    }
}
