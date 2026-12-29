package com.example.budgetapp.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.view.View;
import android.widget.RemoteViews;
import androidx.core.content.ContextCompat;
import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.util.MonthlyBudget;
import java.time.YearMonth;
import java.util.Calendar;
import java.util.Locale;

public class TodayBudgetWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        final PendingResult pendingResult = goAsync();

        WidgetUtils.WIDGET_EXECUTOR.execute(() -> {
            try {
                updateNow(context.getApplicationContext(), appWidgetManager, appWidgetIds);
            } catch (Exception e) {
                android.util.Log.e("TodayBudgetWidget", "Widget update failed", e);
            } finally {
                pendingResult.finish();
            }
        });
    }

    /** 供 WidgetUpdateCoordinator 直接调用的同步刷新入口（不重复走广播与 goAsync）。 */
    public static void updateNow(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (appWidgetIds == null || appWidgetIds.length == 0) return;
        try {

                AppDatabase db = AppDatabase.getDatabase(context.getApplicationContext());

                Calendar cal = Calendar.getInstance();
                int daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);

                // 预算口径统一走 MonthlyBudget.resolve：包含预算总开关、预算生效起始月与详细分类预算，
                // 与应用内预算页保持完全一致，不再绕过总开关直接读 prefs。
                float monthlyBudget = MonthlyBudget.resolve(context, YearMonth.now());
                boolean hasBudget = monthlyBudget > 0.01f;

                // 静态计算：今日预算限额 = 月预算 / 月总天数
                double staticDailyLimit = (daysInMonth > 0) ? (monthlyBudget / daysInMonth) : 0;

                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
                long startOfToday = cal.getTimeInMillis();
                cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59); cal.set(Calendar.SECOND, 59); cal.set(Calendar.MILLISECOND, 999);
                long endOfToday = cal.getTimeInMillis();

                // 查询今日支出（数据库已自动排除“资产互转”与不计入预算的账单）
                Double todayExpRaw = db.transactionDao().getBudgetAmountByTypeSync(startOfToday, endOfToday, 0);
                double tExp = (todayExpRaw == null) ? 0.0 : todayExpRaw;

                // 判断是否超支并计算进度（未设置预算时不再判超支，避免「未设预算却标红」）
                boolean isExceeded = hasBudget && tExp > staticDailyLimit;
                int progress = (hasBudget && staticDailyLimit > 0) ? (int) ((tExp / staticDailyLimit) * 100) : 0;
                if (progress > 100) progress = 100;

                // 颜色资源适配
                int colorGreen = ContextCompat.getColor(context, R.color.widget_expense);
                int colorRed = ContextCompat.getColor(context, R.color.widget_danger);
                int colorTertiary = ContextCompat.getColor(context, R.color.widget_text_tertiary);
                int themeColor = isExceeded ? colorRed : colorGreen;

                int accent = MiuixWidgetEngine.resolveThemePalette(context).getPrimary();
                for (int id : appWidgetIds) { // <--- 修正这一行
                    RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_today_budget);
                    MiuixWidgetEngine.applyProgressTint(views, R.id.pb_widget_budget_safe, accent);
                    MiuixWidgetEngine.applyProgressTint(views, R.id.pb_widget_budget_exceed, colorRed);

                    if (hasBudget) {
                        // 中间大字：显示今日固定额度 (例如 40.00)
                        views.setTextViewText(R.id.tv_widget_budget_amount, String.format(Locale.CHINA, "¥%.2f", staticDailyLimit));

                        // 右上角小字：仅显示金额数字，颜色随状态变
                        views.setTextViewText(R.id.tv_widget_budget_status, String.format(Locale.CHINA, "¥%.2f", tExp));
                        views.setTextColor(R.id.tv_widget_budget_status, themeColor);
                        views.setViewVisibility(R.id.layout_widget_budget_progress, View.VISIBLE);

                        // 根据状态切换显示对应的进度条
                        if (isExceeded) {
                            views.setViewVisibility(R.id.pb_widget_budget_safe, View.GONE);
                            views.setViewVisibility(R.id.pb_widget_budget_exceed, View.VISIBLE);
                            views.setProgressBar(R.id.pb_widget_budget_exceed, 100, progress, false);
                        } else {
                            views.setViewVisibility(R.id.pb_widget_budget_safe, View.VISIBLE);
                            views.setViewVisibility(R.id.pb_widget_budget_exceed, View.GONE);
                            views.setProgressBar(R.id.pb_widget_budget_safe, 100, progress, false);
                        }
                    } else {
                        // 未开启预算或尚未设置预算：不再展示「¥0.00 + 红色超支金额 + 空进度条」的错误状态，
                        // 改为明确提示「未设置预算」，并隐藏进度条，引导点击进入预算页设置。
                        views.setTextViewText(R.id.tv_widget_budget_amount, "未设置预算");
                        views.setTextViewText(R.id.tv_widget_budget_status, "点此设置");
                        views.setTextColor(R.id.tv_widget_budget_status, colorTertiary);
                        views.setViewVisibility(R.id.layout_widget_budget_progress, View.GONE);
                    }

                    // 整块（含外圈留白）统一打开预算页；Tab extra 由 MainActivity 消费
                    views.setOnClickPendingIntent(R.id.widget_root,
                            MiuixWidgetEngine.INSTANCE.openMainTabIntent(context, R.id.nav_budget, 13002));
                    appWidgetManager.updateAppWidget(id, views);
                }

        } catch (Throwable t) {
            android.util.Log.e("WidgetError", "TodayBudgetWidget updateNow failed", t);
        }
    }
}