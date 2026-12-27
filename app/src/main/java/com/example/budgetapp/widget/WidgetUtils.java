package com.example.budgetapp.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import com.example.budgetapp.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WidgetUtils {
    /**
     * 小组件刷新共用单线程执行器：串行执行各组件刷新任务，避免每次 onUpdate 都新建线程池导致线程频繁创建/销毁，
     * 也避免 5 个组件并发查库互相争抢。
     */
    public static final ExecutorService WIDGET_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "widget-update");
        t.setDaemon(true);
        return t;
    });

    /** 全部 18 个桌面小组件 Provider 目录（6 个经典 + 12 个 Miuix），供统一刷新与回归测试核对。 */
    public static final Class<?>[] ALL_WIDGET_PROVIDER_CLASSES = {
            TodaySummaryWidget.class,
            MonthSummaryWidget.class,
            CombinedSummaryWidget.class,
            OvertimeSummaryWidget.class,
            TodayBudgetWidget.class,
            EntryTemplateWidget.class,
            MiuixTodayCompactWidget.class,
            MiuixTodaySquareWidget.class,
            MiuixTodayBarWidget.class,
            MiuixTodayWideWidget.class,
            MiuixMonthSquareWidget.class,
            MiuixMonthBarWidget.class,
            MiuixBudgetRingWidget.class,
            MiuixQuickSpendWidget.class,
            MiuixQuickBarWidget.class,
            MiuixPanoramaWidget.class,
            MiuixAssetsReimburseWidget.class,
            MiuixRepaymentRenewalWidget.class
    };

    /**
     * 统一事件驱动刷新入口：委托 WidgetUpdateCoordinator 做 300ms 合并防抖、共享快照与全 18 组件直刷，
     * 不再对每个组件单独发送 ACTION_APPWIDGET_UPDATE 广播或遗漏 Miuix 组件。
     */
    public static void updateAllWidgets(Context context) {
        try {
            WidgetUpdateCoordinator.requestUpdate(context);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 把整个小组件（含外圈透明留白区域，id 统一为 widget_root）绑定为「打开 MainActivity 指定 Tab」。
     * 统一复用 MiuixWidgetEngine.openMainTabIntent：带 NEW_TASK|CLEAR_TOP|SINGLE_TOP 与目标 Tab extra，
     * 点击任意位置（包括卡片外留白）都会落到同一个 PendingIntent，避免留白区域没有点击事件被桌面默认处理。
     */
    public static void bindMainTabClick(Context context, android.widget.RemoteViews views, int tabResId, int reqCode) {
        views.setOnClickPendingIntent(R.id.widget_root,
                MiuixWidgetEngine.INSTANCE.openMainTabIntent(context, tabResId, reqCode));
    }
}