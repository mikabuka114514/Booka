package com.example.budgetapp.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.example.budgetapp.util.DebouncedTaskRunner

/**
 * 全量 18 个桌面小组件统一刷新协调器（OPT-P2-8）：
 * 1. 覆盖全部 12 个 Miuix 组件与 6 个经典 Java 组件（原 WidgetUtils.updateAllWidgets 只覆盖 6 个经典组件）；
 * 2. 300ms 静默期合并防抖：连续记账、批量导入、资产批量变动只触发一次最终刷新；
 * 3. 桌面无任何组件实例时零 SQL、零快照加载、零渲染直接返回；
 * 4. 共享公共快照：6 个 Summary 系列共用 1 次 TodaySummarySnapshot，3 个预算系列共用 1 次 BudgetSnapshot；
 * 5. 全程在单一后台调度线程直接调 renderNow/updateNow，不走广播、不走多次 goAsync、不改变任何 provider/布局/PendingIntent。
 * 注意：各组件 widget_info XML 的 updatePeriodMillis 保持原值不变，跨午夜与系统周期兜底照常生效。
 */
object WidgetUpdateCoordinator {

    private val runner = DebouncedTaskRunner(300L)

    private val allProviderClasses: List<Class<*>> = listOf(
        MiuixTodayCompactWidget::class.java,
        MiuixTodaySquareWidget::class.java,
        MiuixTodayBarWidget::class.java,
        MiuixTodayWideWidget::class.java,
        MiuixMonthSquareWidget::class.java,
        MiuixMonthBarWidget::class.java,
        MiuixBudgetRingWidget::class.java,
        MiuixQuickSpendWidget::class.java,
        MiuixQuickBarWidget::class.java,
        MiuixPanoramaWidget::class.java,
        MiuixAssetsReimburseWidget::class.java,
        MiuixRepaymentRenewalWidget::class.java,
        TodaySummaryWidget::class.java,
        MonthSummaryWidget::class.java,
        CombinedSummaryWidget::class.java,
        OvertimeSummaryWidget::class.java,
        TodayBudgetWidget::class.java,
        EntryTemplateWidget::class.java,
    )

    @JvmStatic
    fun requestUpdate(context: Context?) {
        if (context == null) return
        val appContext = context.applicationContext ?: return
        runner.request {
            try {
                refreshAllOnWorker(appContext)
            } catch (t: Throwable) {
                android.util.Log.w("WidgetUpdate", "refreshAllOnWorker failed", t)
            }
        }
    }

    /** 立即在调用方线程（须为后台线程）同步执行一次协调刷新，跳过防抖等待。 */
    @JvmStatic
    fun refreshImmediatelyBlocking(context: Context) {
        val appContext = context.applicationContext ?: return
        refreshAllOnWorker(appContext)
    }

    private fun refreshAllOnWorker(appContext: Context) {
        val manager = AppWidgetManager.getInstance(appContext) ?: return

        // 1. 先查全部 18 个 provider 的桌面实例 ID；任何实例都没有时直接零 IO 返回
        val idsMap = HashMap<Class<*>, IntArray>(allProviderClasses.size)
        var totalCount = 0
        for (cls in allProviderClasses) {
            val ids = providerIds(appContext, manager, cls)
            idsMap[cls] = ids
            totalCount += ids.size
        }
        if (totalCount == 0) return

        fun ids(cls: Class<*>): IntArray = idsMap[cls] ?: IntArray(0)

        // 2. Miuix Summary 系列：共享一次 TodaySummarySnapshot（6 次重复快照查询降为最多 1 次）
        val summaryClasses = listOf(
            MiuixTodayCompactWidget::class.java,
            MiuixTodaySquareWidget::class.java,
            MiuixTodayBarWidget::class.java,
            MiuixTodayWideWidget::class.java,
            MiuixMonthSquareWidget::class.java,
            MiuixMonthBarWidget::class.java,
        )
        if (summaryClasses.any { ids(it).isNotEmpty() }) {
            val snap = MiuixWidgetEngine.loadTodaySummarySnapshot(appContext)
            if (ids(MiuixTodayCompactWidget::class.java).isNotEmpty()) {
                MiuixTodayCompactWidget().renderNow(appContext, manager, ids(MiuixTodayCompactWidget::class.java), snap)
            }
            if (ids(MiuixTodaySquareWidget::class.java).isNotEmpty()) {
                MiuixTodaySquareWidget().renderNow(appContext, manager, ids(MiuixTodaySquareWidget::class.java), snap)
            }
            if (ids(MiuixTodayBarWidget::class.java).isNotEmpty()) {
                MiuixTodayBarWidget().renderNow(appContext, manager, ids(MiuixTodayBarWidget::class.java), snap)
            }
            if (ids(MiuixTodayWideWidget::class.java).isNotEmpty()) {
                MiuixTodayWideWidget().renderNow(appContext, manager, ids(MiuixTodayWideWidget::class.java), snap)
            }
            if (ids(MiuixMonthSquareWidget::class.java).isNotEmpty()) {
                MiuixMonthSquareWidget().renderNow(appContext, manager, ids(MiuixMonthSquareWidget::class.java), snap)
            }
            if (ids(MiuixMonthBarWidget::class.java).isNotEmpty()) {
                MiuixMonthBarWidget().renderNow(appContext, manager, ids(MiuixMonthBarWidget::class.java), snap)
            }
        }

        // 3. Miuix Budget 系列：共享一次 BudgetSnapshot（3 次重复预算快照查询降为最多 1 次）
        val budgetClasses = listOf(
            MiuixBudgetRingWidget::class.java,
            MiuixQuickSpendWidget::class.java,
            MiuixQuickBarWidget::class.java,
        )
        if (budgetClasses.any { ids(it).isNotEmpty() }) {
            val budget = MiuixWidgetEngine.loadBudgetSnapshot(appContext)
            if (ids(MiuixBudgetRingWidget::class.java).isNotEmpty()) {
                MiuixBudgetRingWidget().renderNow(appContext, manager, ids(MiuixBudgetRingWidget::class.java), budget)
            }
            if (ids(MiuixQuickSpendWidget::class.java).isNotEmpty()) {
                MiuixQuickSpendWidget().renderNow(appContext, manager, ids(MiuixQuickSpendWidget::class.java), budget)
            }
            if (ids(MiuixQuickBarWidget::class.java).isNotEmpty()) {
                MiuixQuickBarWidget().renderNow(appContext, manager, ids(MiuixQuickBarWidget::class.java), budget)
            }
        }

        // 4. 其余 Miuix 组件：仅在对应类型有桌面实例时才各自加载快照与渲染
        if (ids(MiuixPanoramaWidget::class.java).isNotEmpty()) {
            MiuixPanoramaWidget().renderNow(appContext, manager, ids(MiuixPanoramaWidget::class.java))
        }
        if (ids(MiuixAssetsReimburseWidget::class.java).isNotEmpty()) {
            MiuixAssetsReimburseWidget().renderNow(appContext, manager, ids(MiuixAssetsReimburseWidget::class.java))
        }
        if (ids(MiuixRepaymentRenewalWidget::class.java).isNotEmpty()) {
            MiuixRepaymentRenewalWidget().renderNow(appContext, manager, ids(MiuixRepaymentRenewalWidget::class.java))
        }

        // 5. 经典 Java 组件：仅对有实例的组件直接调用静态 updateNow，不发送广播
        if (ids(TodaySummaryWidget::class.java).isNotEmpty()) {
            TodaySummaryWidget.updateNow(appContext, manager, ids(TodaySummaryWidget::class.java))
        }
        if (ids(MonthSummaryWidget::class.java).isNotEmpty()) {
            MonthSummaryWidget.updateNow(appContext, manager, ids(MonthSummaryWidget::class.java))
        }
        if (ids(CombinedSummaryWidget::class.java).isNotEmpty()) {
            CombinedSummaryWidget.updateNow(appContext, manager, ids(CombinedSummaryWidget::class.java))
        }
        if (ids(OvertimeSummaryWidget::class.java).isNotEmpty()) {
            OvertimeSummaryWidget.updateNow(appContext, manager, ids(OvertimeSummaryWidget::class.java))
        }
        if (ids(TodayBudgetWidget::class.java).isNotEmpty()) {
            TodayBudgetWidget.updateNow(appContext, manager, ids(TodayBudgetWidget::class.java))
        }
        if (ids(EntryTemplateWidget::class.java).isNotEmpty()) {
            EntryTemplateWidget.updateNow(appContext, manager, ids(EntryTemplateWidget::class.java))
        }
    }

    private fun providerIds(context: Context, manager: AppWidgetManager, cls: Class<*>): IntArray {
        return try {
            manager.getAppWidgetIds(ComponentName(context, cls)) ?: IntArray(0)
        } catch (_: Throwable) {
            IntArray(0)
        }
    }
}
