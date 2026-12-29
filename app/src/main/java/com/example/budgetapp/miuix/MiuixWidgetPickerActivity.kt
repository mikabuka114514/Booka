package com.example.budgetapp.miuix

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.LayoutRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.R
import com.example.budgetapp.widget.CombinedSummaryWidget
import com.example.budgetapp.widget.EntryTemplateWidget
import com.example.budgetapp.widget.MiuixAssetsReimburseWidget
import com.example.budgetapp.widget.MiuixBudgetRingWidget
import com.example.budgetapp.widget.MiuixMonthBarWidget
import com.example.budgetapp.widget.MiuixMonthSquareWidget
import com.example.budgetapp.widget.MiuixPanoramaWidget
import com.example.budgetapp.widget.MiuixQuickBarWidget
import com.example.budgetapp.widget.MiuixQuickSpendWidget
import com.example.budgetapp.widget.MiuixRepaymentRenewalWidget
import com.example.budgetapp.widget.MiuixTodayBarWidget
import com.example.budgetapp.widget.MiuixTodayCompactWidget
import com.example.budgetapp.widget.MiuixTodaySquareWidget
import com.example.budgetapp.widget.MiuixTodayWideWidget
import com.example.budgetapp.widget.MonthSummaryWidget
import com.example.budgetapp.widget.OvertimeSummaryWidget
import com.example.budgetapp.widget.TodayBudgetWidget
import com.example.budgetapp.widget.TodaySummaryWidget
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

class MiuixWidgetPickerActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixWidgetPickerActivity::class.java))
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
                WidgetPickerScreen(onBack = { controller.dismiss() })
            }
        }
    }
}

private data class PinWidgetItem(
    val title: String,
    val size: String,
    val summary: String,
    val providerClass: Class<*>,
    @LayoutRes val layoutRes: Int
)

private val MIUIX_WIDGETS = listOf(
    PinWidgetItem(
        title = "今日可花 · 快捷记账",
        size = "4×2",
        summary = "查看今日剩余可花金额并一键记账",
        providerClass = MiuixQuickSpendWidget::class.java,
        layoutRes = R.layout.widget_miuix_quick_spend
    ),
    PinWidgetItem(
        title = "本月预算环形进度",
        size = "2×2",
        summary = "环形进度展示本月预算使用情况",
        providerClass = MiuixBudgetRingWidget::class.java,
        layoutRes = R.layout.widget_miuix_budget_ring
    ),
    PinWidgetItem(
        title = "信用还款 · 续费倒计时",
        size = "4×2",
        summary = "提醒近期信用卡还款与自动续费",
        providerClass = MiuixRepaymentRenewalWidget::class.java,
        layoutRes = R.layout.widget_miuix_repayment_renewal
    ),
    PinWidgetItem(
        title = "收支全景 · 近7天趋势",
        size = "4×2",
        summary = "展示近 7 天收支趋势与汇总",
        providerClass = MiuixPanoramaWidget::class.java,
        layoutRes = R.layout.widget_miuix_panorama
    ),
    PinWidgetItem(
        title = "净资产 · 待报销 · 大件",
        size = "4×2",
        summary = "总览净资产、待报销与大件折算",
        providerClass = MiuixAssetsReimburseWidget::class.java,
        layoutRes = R.layout.widget_miuix_assets_reimburse
    ),
    PinWidgetItem(
        title = "极简记账工具条",
        size = "4×1",
        summary = "桌面快捷记账与常用入口工具条",
        providerClass = MiuixQuickBarWidget::class.java,
        layoutRes = R.layout.widget_miuix_quick_bar
    ),
    PinWidgetItem(
        title = "今日收支 · 极简胶囊",
        size = "2×1",
        summary = "紧凑展示今日支出与收入",
        providerClass = MiuixTodayCompactWidget::class.java,
        layoutRes = R.layout.widget_miuix_today_compact
    ),
    PinWidgetItem(
        title = "今日收支 · 方形卡",
        size = "2×2",
        summary = "方形卡片展示今日收支",
        providerClass = MiuixTodaySquareWidget::class.java,
        layoutRes = R.layout.widget_miuix_today_square
    ),
    PinWidgetItem(
        title = "今日收支 · 横条",
        size = "4×1",
        summary = "横条布局展示今日收支",
        providerClass = MiuixTodayBarWidget::class.java,
        layoutRes = R.layout.widget_miuix_today_bar
    ),
    PinWidgetItem(
        title = "今日收支 · 详情卡",
        size = "4×2",
        summary = "大尺寸卡片展示今日收支详情",
        providerClass = MiuixTodayWideWidget::class.java,
        layoutRes = R.layout.widget_miuix_today_wide
    ),
    PinWidgetItem(
        title = "本月收支 · 方形卡",
        size = "2×2",
        summary = "方形卡片展示本月累计收支",
        providerClass = MiuixMonthSquareWidget::class.java,
        layoutRes = R.layout.widget_miuix_month_square
    ),
    PinWidgetItem(
        title = "本月收支 · 横条",
        size = "4×1",
        summary = "横条布局展示本月累计收支",
        providerClass = MiuixMonthBarWidget::class.java,
        layoutRes = R.layout.widget_miuix_month_bar
    )
)

private val CLASSIC_WIDGETS = listOf(
    PinWidgetItem(
        title = "今日财务概览",
        size = "2×2",
        summary = "快速查看今日支出与收入",
        providerClass = TodaySummaryWidget::class.java,
        layoutRes = R.layout.widget_today_summary
    ),
    PinWidgetItem(
        title = "本月财务汇总",
        size = "2×2",
        summary = "实时掌握本月累计收支与结余",
        providerClass = MonthSummaryWidget::class.java,
        layoutRes = R.layout.widget_month_summary
    ),
    PinWidgetItem(
        title = "财务全景仪表盘",
        size = "4×2",
        summary = "同屏展示今日与本月收支汇总",
        providerClass = CombinedSummaryWidget::class.java,
        layoutRes = R.layout.widget_combined_summary
    ),
    PinWidgetItem(
        title = "今日预算卡片",
        size = "2×1",
        summary = "一眼查看今日剩余可用预算",
        providerClass = TodayBudgetWidget::class.java,
        layoutRes = R.layout.widget_today_budget
    ),
    PinWidgetItem(
        title = "加班薪资统计",
        size = "2×2",
        summary = "统计当月加班时长与记录",
        providerClass = OvertimeSummaryWidget::class.java,
        layoutRes = R.layout.widget_overtime_summary
    ),
    PinWidgetItem(
        title = "模板快捷记账",
        size = "4×2",
        summary = "从桌面快速调用记账模板",
        providerClass = EntryTemplateWidget::class.java,
        layoutRes = R.layout.widget_entry_templates
    )
)

@Composable
internal fun WidgetPickerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    MiuixAdaptiveScaffold(title = "桌面小部件", onBack = onBack) { paddingValues, _ ->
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
                            text = "一键添加到桌面",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "点击下方任意小部件即可弹出系统确认窗，直接添加到当前桌面。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                Text(
                    text = "新版 Miuix 小部件",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 6.dp, top = 4.dp)
                )
            }

            MIUIX_WIDGETS.forEach { item ->
                item(key = item.providerClass.name) {
                    WidgetPreviewCard(
                        item = item,
                        onClick = { requestPinWidget(context, item) }
                    )
                }
            }

            item {
                Text(
                    text = "经典小部件",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 6.dp, top = 4.dp)
                )
            }

            CLASSIC_WIDGETS.forEach { item ->
                item(key = item.providerClass.name) {
                    WidgetPreviewCard(
                        item = item,
                        onClick = { requestPinWidget(context, item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetPreviewCard(
    item: PinWidgetItem,
    onClick: () -> Unit
) {
    val previewModifier = when (item.size) {
        "2×1" -> Modifier.width(220.dp).wrapContentHeight()
        "2×2" -> Modifier.width(216.dp).wrapContentHeight()
        else -> Modifier.fillMaxWidth().wrapContentHeight()
    }

    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(if (MiuixTheme.isCoui) com.itos.coui.layout.CouiPageDefaults.shape else RoundedCornerShape(16.dp))
                    .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = previewModifier) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().wrapContentHeight(),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                isClickable = false
                                isFocusable = false
                                val view = LayoutInflater.from(ctx).inflate(item.layoutRes, this, false)
                                addView(
                                    view,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT
                                    )
                                )
                            }
                        }
                    )
                    // 拦截子 View 点击事件，保证点击预览图也能触发添加
                    Box(modifier = Modifier.matchParentSize().clickable(onClick = onClick))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${item.title}（${item.size}）",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = item.summary,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

private fun requestPinWidget(context: Context, item: PinWidgetItem) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        MiuixToastHelper.showShort(context, "系统不支持一键添加，请在桌面小部件中手动添加")
        return
    }
    val manager = AppWidgetManager.getInstance(context)
    if (!manager.isRequestPinAppWidgetSupported) {
        MiuixToastHelper.showShort(context, "桌面不支持一键添加，请在「安卓小部件」中手动添加")
        return
    }
    val provider = ComponentName(context, item.providerClass)
    val accepted = manager.requestPinAppWidget(provider, null, null)
    if (!accepted) {
        MiuixToastHelper.showShort(context, "添加失败，请在桌面小部件中手动添加")
    }
}
