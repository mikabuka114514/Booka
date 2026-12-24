package com.example.budgetapp.miuix

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.widget.CombinedSummaryWidget
import com.example.budgetapp.widget.MonthSummaryWidget
import com.example.budgetapp.widget.OvertimeSummaryWidget
import com.example.budgetapp.widget.TodayBudgetWidget
import com.example.budgetapp.widget.TodaySummaryWidget
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

class MiuixWidgetPickerActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixWidgetPickerActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixWidgetPickerActivity, isOpen = false)
                }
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
    val providerClass: Class<*>
)

private val AVAILABLE_WIDGETS = listOf(
    PinWidgetItem(
        title = "今日财务概览",
        size = "2×2",
        summary = "快速查看今日支出与收入",
        providerClass = TodaySummaryWidget::class.java
    ),
    PinWidgetItem(
        title = "本月财务汇总",
        size = "2×2",
        summary = "实时掌握本月累计收支与结余",
        providerClass = MonthSummaryWidget::class.java
    ),
    PinWidgetItem(
        title = "财务全景仪",
        size = "4×2",
        summary = "同屏展示今日与本月收支汇总",
        providerClass = CombinedSummaryWidget::class.java
    ),
    PinWidgetItem(
        title = "今日预算",
        size = "2×1",
        summary = "一眼查看今日剩余可用预算",
        providerClass = TodayBudgetWidget::class.java
    ),
    PinWidgetItem(
        title = "加班汇总",
        size = "2×2",
        summary = "统计当月加班时长与记录",
        providerClass = OvertimeSummaryWidget::class.java
    )
)

@Composable
private fun WidgetPickerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    MiuixAdaptiveScaffold(title = "桌面小部件", onBack = onBack) { paddingValues, _ ->
        LazyColumn(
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
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    AVAILABLE_WIDGETS.forEach { item ->
                        MiuixArrowPreference(
                            title = "${item.title}（${item.size}）",
                            summary = item.summary,
                            onClick = { requestPinWidget(context, item) }
                        )
                    }
                }
            }
        }
    }
}

private fun requestPinWidget(context: Context, item: PinWidgetItem) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        Toast.makeText(context, "系统不支持一键添加，请在桌面小部件中手动添加", Toast.LENGTH_SHORT).show()
        return
    }
    val manager = AppWidgetManager.getInstance(context)
    if (!manager.isRequestPinAppWidgetSupported) {
        Toast.makeText(context, "桌面不支持一键添加，请在「安卓小部件」中手动添加", Toast.LENGTH_SHORT).show()
        return
    }
    val provider = ComponentName(context, item.providerClass)
    val accepted = manager.requestPinAppWidget(provider, null, null)
    if (!accepted) {
        Toast.makeText(context, "添加失败，请在桌面小部件中手动添加", Toast.LENGTH_SHORT).show()
    }
}
