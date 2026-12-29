package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.budgetapp.R
import java.time.LocalDate
import java.util.concurrent.Executors

/**
 * 桌面小组件 1：今日可花 + 快捷记一笔 / AI 记账（4×2 Miuix 磨砂风）
 */
class MiuixQuickSpendWidget : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        EXECUTOR.execute {
            try {
                renderNow(context.applicationContext, appWidgetManager, appWidgetIds)
            } catch (t: Throwable) {
                android.util.Log.w("MiuixWidget", "MiuixQuickSpendWidget.kt update failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    /** 供 WidgetUpdateCoordinator 直接调用的内部渲染函数；参数 sharedSnap 非空时复用共享快照避免重复查询。 */
    internal fun renderNow(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray, sharedSnap: MiuixWidgetEngine.BudgetSnapshot? = null) {
        if (appWidgetIds.isEmpty()) return
        try {
                val snap = sharedSnap ?: MiuixWidgetEngine.loadBudgetSnapshot(context)
                val today = LocalDate.now()
                val dateBadge = "${today.monthValue}月${today.dayOfMonth}日"

                val primaryColor = ContextCompat.getColor(context, R.color.widget_text_primary)
                val dangerColor = ContextCompat.getColor(context, R.color.widget_danger)

                val titleText = if (snap.hasBudget) {
                    if (snap.todayExceeded) "今日已超支" else "今日可安心花"
                } else {
                    "今日净支出"
                }
                val heroText = when {
                    !snap.hasBudget -> MiuixWidgetEngine.formatMoney(snap.symbol, snap.todayExpense)
                    snap.todayExceeded -> MiuixWidgetEngine.formatMoney(snap.symbol, snap.todayExpense - snap.todayLimit)
                    else -> MiuixWidgetEngine.formatMoney(snap.symbol, snap.todaySafeSpend)
                }
                val subText = if (snap.hasBudget) {
                    "今日已花 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.todayExpense)} · 剩 ${snap.remainingDays} 天"
                } else {
                    "本月已花 ${MiuixWidgetEngine.formatCompact(snap.symbol, snap.monthExpense)} · 点此设预算"
                }
                val progress = if (snap.hasBudget && snap.todayLimit > 0.01) {
                    ((snap.todayExpense / snap.todayLimit) * 100.0).toInt().coerceIn(0, 100)
                } else {
                    0
                }
                val palette = com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(context)
                val barBitmap = MiuixWidgetEngine.renderCapsuleProgressBitmap(
                    progress = progress,
                    isExceeded = snap.todayExceeded,
                    isDark = palette.isDark,
                    accentColor = palette.primary
                )

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_quick_spend)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.WIDE_4X2)
                    views.setTextViewText(R.id.tv_quick_spend_title, titleText)
                    views.setTextViewText(R.id.tv_quick_spend_date, dateBadge)
                    MiuixWidgetEngine.applyAccentBadge(views, R.id.tv_quick_spend_date, palette.primary)
                    MiuixWidgetEngine.applyAccentButtonBg(views, R.id.btn_widget_quick_add, palette.primary)
                    MiuixWidgetEngine.applyAccentImageTint(views, R.id.iv_quick_spend_ai_icon, palette.primary)
                    views.setTextViewText(R.id.tv_quick_spend_hero, heroText)
                    views.setTextColor(R.id.tv_quick_spend_hero, if (snap.todayExceeded) dangerColor else primaryColor)
                    views.setTextViewText(R.id.tv_quick_spend_sub, subText)
                    views.setImageViewBitmap(R.id.iv_quick_spend_bar, barBitmap)

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, if (snap.hasBudget) R.id.nav_record else R.id.nav_budget, 1001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_widget_quick_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 1002)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_widget_quick_ai,
                        MiuixWidgetEngine.openAiChatIntent(context, 1003)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            
        } catch (t: Throwable) {
            android.util.Log.w("MiuixWidget", "MiuixQuickSpendWidget renderNow failed", t)
        }
    }

    companion object {
        private val EXECUTOR = Executors.newSingleThreadExecutor()
    }
}
