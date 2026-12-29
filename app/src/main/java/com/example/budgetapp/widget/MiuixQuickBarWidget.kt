package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.budgetapp.R
import java.util.concurrent.Executors

/**
 * 桌面小组件 6：极简记账工具条（4×1 Miuix 磨砂风）
 */
class MiuixQuickBarWidget : AppWidgetProvider() {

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
                android.util.Log.w("MiuixWidget", "MiuixQuickBarWidget.kt update failed", t)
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
                val palette = MiuixWidgetEngine.resolveThemePalette(context)
                val todayText = MiuixWidgetEngine.formatExpenseSigned(snap.symbol, snap.todayExpense)

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_miuix_quick_bar)
                    MiuixWidgetEngine.applyFrostedBackdrop(context, views, MiuixWidgetEngine.BackdropShape.BAR_4X1)
                    views.setTextViewText(R.id.tv_bar_today_exp, todayText)
                    MiuixWidgetEngine.applyAccentButtonBg(views, R.id.btn_bar_add, palette.primary)
                    MiuixWidgetEngine.applyAccentImageTint(views, R.id.iv_bar_ai_icon, palette.primary)

                    views.setOnClickPendingIntent(
                        R.id.widget_root,
                        MiuixWidgetEngine.openMainTabIntent(context, R.id.nav_record, 6001)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_bar_add,
                        MiuixWidgetEngine.openQuickRecordIntent(context, 6002)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_bar_ai,
                        MiuixWidgetEngine.openAiChatIntent(context, 6003)
                    )
                    views.setOnClickPendingIntent(
                        R.id.btn_bar_report,
                        MiuixWidgetEngine.openFinancialReportIntent(context, 6004)
                    )
                    appWidgetManager.updateAppWidget(id, views)
                }
            
        } catch (t: Throwable) {
            android.util.Log.w("MiuixWidget", "MiuixQuickBarWidget renderNow failed", t)
        }
    }

    companion object {
        private val EXECUTOR = Executors.newSingleThreadExecutor()
    }
}
