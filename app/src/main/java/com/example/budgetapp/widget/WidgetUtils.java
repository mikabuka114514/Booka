package com.example.budgetapp.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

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

    // 一键刷新全家桶（今日、本月、双拼组合组件）
    public static void updateAllWidgets(Context context) {
        try {
            Class<?>[] widgetClasses = {
                    TodaySummaryWidget.class,
                    MonthSummaryWidget.class,
                    CombinedSummaryWidget.class,
                    OvertimeSummaryWidget.class,
                    TodayBudgetWidget.class,
                    EntryTemplateWidget.class
            };

            for (Class<?> cls : widgetClasses) {
                // 没有任何实例时跳过广播，避免每次记账都白跑一轮 onUpdate
                int[] ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
                        new ComponentName(context, cls));
                if (ids == null || ids.length == 0) continue;
                Intent intent = new Intent(context, cls);
                intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
                intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
                context.sendBroadcast(intent);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}