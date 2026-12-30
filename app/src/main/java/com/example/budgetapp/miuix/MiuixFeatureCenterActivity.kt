package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AccountsSync
import top.yukonga.miuix.kmp.icon.symbol.BankCard
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.QuickNotes
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.icon.symbol.Years
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 四个新能力的统一备用入口：即使预算/资产模块入口隐藏，也能到达。
 * 各模块自己的自然入口仍然保留。
 */
class MiuixFeatureCenterActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixFeatureCenterActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixOs4SystemBars.apply(this)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                FeatureCenterScreen(onBack = { controller.dismiss() })
            }
        }
    }
}

@Composable
private fun Modifier.navTransitionSourceIf(enabled: Boolean, key: MiuixSettingsRoute): Modifier =
    if (enabled) this.navTransitionSource(key) else this

@Composable
internal fun FeatureCenterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val hasNavigator = navigator != null
    MiuixAdaptiveScaffold(title = "效率工具箱", onBack = onBack) { paddingValues, _ ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "少点重复操作，多留长期记录",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "全部数据继续保存在本机；模板与存钱计划都不会静默扣款。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "日常效率",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.EntryTemplateManager),
                            title = "记账模板",
                            summary = "预设分类、账户与标签，快速带出确认页",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.QuickNotes, Color(0xFF2F7BFF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.EntryTemplateManager)
                                    ?: MiuixEntryTemplateManagerActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.BatchEdit),
                            title = "批量编辑账单",
                            summary = "多选改分类、标签、备注或预算；简单账单可删除",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.SelectAll, Color(0xFF5B6DF6)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.BatchEdit)
                                    ?: MiuixBatchEditActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.ReimbursementClaims),
                            title = "报销单",
                            summary = "多张垫付归集报销，一次到账自动分摊并支持撤销",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Document, Color(0xFFFF8F1F)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.ReimbursementClaims)
                                    ?: MiuixReimbursementClaimsActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.ReimburseRefund),
                            title = "关联与对账",
                            summary = "集中查看待报销、已抵扣与退款冲抵净额",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccountsSync, Color(0xFF14B8A6)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.ReimburseRefund)
                                    ?: MiuixReimburseActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.FinancialReport),
                            title = "财务体检报告",
                            summary = "按月/年汇总收支结构、储蓄率与消费习惯",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Report, Color(0xFFEF4444)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.FinancialReport)
                                    ?: MiuixFinancialReportActivity.start(context)
                            }
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "资产与储蓄",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.AssetTrend),
                            title = "净资产趋势",
                            summary = "按日记录真实快照，查看资产、负债与净资产走势",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.DigitalStatistics, Color(0xFF24B54B)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AssetTrend)
                                    ?: MiuixAssetTrendActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.Investment),
                            title = "理财台账",
                            summary = "记录基金、股票等买入卖出，按移动加权成本统计浮盈与已实现盈亏",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Financial, Color(0xFF7B61FF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.Investment)
                                    ?: MiuixInvestmentActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.SavingPlan),
                            title = "存钱计划",
                            summary = "支持 365 天、52 周、存单法与灵活目标",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFFFF8F1F)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.SavingPlan)
                                    ?: MiuixSavingPlanActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.BudgetOverview),
                            title = "预算对比与年度视图",
                            summary = "对比本月预算、实际与上月，支持年度汇总与沿用",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Years, Color(0xFF2F7BFF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.BudgetOverview)
                                    ?: MiuixBudgetOverviewActivity.start(context)
                            }
                        )
                        MiuixArrowPreference(
                            modifier = Modifier.navTransitionSourceIf(hasNavigator, MiuixSettingsRoute.InterestFree),
                            title = "信用卡免息期速查",
                            summary = "按账单日与还款日计算今日消费免息天数",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.BankCard, Color(0xFF14B8A6)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.InterestFree)
                                    ?: MiuixInterestFreeActivity.start(context)
                            }
                        )
                    }
                }
            }
        }
    }
}
