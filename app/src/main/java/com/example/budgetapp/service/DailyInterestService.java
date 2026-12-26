package com.example.budgetapp.service;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.BuildConfig;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.util.LedgerManager;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.List;

/**
 * 活期理财每日计息服务
 * 每天凌晨自动计算活期理财的利息，更新资产余额并生成交易记录。
 */
public class DailyInterestService extends BroadcastReceiver {
    private static final String ACTION_DAILY_INTEREST = BuildConfig.APPLICATION_ID + ".action.DAILY_INTEREST";
    private static final String PREFS_NAME = "daily_interest_prefs";
    private static final String KEY_LAST_DATE_PREFIX = "last_interest_date_";
    private static final String KEY_ALARM_SCHEDULED = "daily_interest_alarm_scheduled";
    private static final String KEY_ENABLED = "daily_interest_enabled";
    // 仅进程内幂等标记：同一进程内目标时刻未变化不重复 setRepeating；手机重启后进程重建标志归零必重设，防止重启后闹钟丢失。
    private static volatile String processAlarmSignature = null;
    private static volatile boolean processAlarmScheduled = false;

    /** 每日活期计息开关，默认开启（保持老用户行为不变）。 */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    /**
     * 设置每日活期计息开关：
     * - 关闭时取消每日计息闹钟；
     * - 重新开启时以当天为基准日，避免把关闭期间漏掉的天数一次性补记利息。
     */
    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean wasEnabled = prefs.getBoolean(KEY_ENABLED, true);
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        if (!enabled) {
            cancelAlarm(context);
            return;
        }
        scheduleAlarm(context);
        if (wasEnabled) return;

        final Context appContext = context.getApplicationContext();
        final long todayStart = getTodayStartMillisStatic();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                List<AssetAccount> deposits = AppDatabase.getDatabase(appContext)
                        .assetAccountDao().getCurrentDepositAssetsSync();
                if (deposits == null || deposits.isEmpty()) return;
                SharedPreferences.Editor editor = appContext
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
                for (AssetAccount asset : deposits) {
                    if (asset.interestRate > 0) {
                        editor.putLong(KEY_LAST_DATE_PREFIX + asset.id, todayStart);
                    }
                }
                editor.apply();
            } catch (Throwable ignored) {
            }
        });
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_DAILY_INTEREST.equals(intent.getAction())) {
            return;
        }

        final Context appContext = context.getApplicationContext();
        final SharedPreferences prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_ENABLED, true)) {
            return;
        }

        final PendingResult pendingResult = goAsync();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                boolean anyUpdated = calculateAndApplyDailyInterest(appContext, prefs);
                if (anyUpdated) {
                    BackupManager.triggerAutoUploadIfEnabled(appContext);
                }
            } catch (Throwable t) {
                android.util.Log.e("DailyInterestService", "Daily interest calculation failed", t);
            } finally {
                pendingResult.finish();
            }
        });
    }

    private boolean calculateAndApplyDailyInterest(Context appContext, SharedPreferences prefs) {
        final AppDatabase database = AppDatabase.getDatabase(appContext);
        final AssetAccountDao assetDao = database.assetAccountDao();
        final TransactionDao transactionDao = database.transactionDao();
        final long todayStart = getTodayStartMillis();
        final boolean[] anyUpdated = new boolean[]{false};

        database.runInTransaction(() -> {
            List<AssetAccount> currentDeposits = assetDao.getCurrentDepositAssetsSync();
            if (currentDeposits == null || currentDeposits.isEmpty()) {
                return;
            }
            long defaultLedgerId = LedgerManager.getDefaultLedgerIdSync(appContext);
            SharedPreferences.Editor editor = prefs.edit();
            boolean prefsDirty = false;

            for (AssetAccount asset : currentDeposits) {
                if (asset.interestRate <= 0 || asset.amount <= 0) continue;

                long lastDate = prefs.getLong(KEY_LAST_DATE_PREFIX + asset.id, 0L);
                if (lastDate >= todayStart) {
                    continue;
                }

                long daysToCalculate;
                if (lastDate == 0) {
                    long depositStart = asset.depositDate > 0 ? asset.depositDate : asset.updateTime;
                    daysToCalculate = daysBetween(depositStart, todayStart);
                } else {
                    daysToCalculate = daysBetween(lastDate, todayStart);
                }
                if (daysToCalculate <= 0) continue;

                double dailyRate = asset.interestRate / 100.0 / 365.0;
                double totalInterest = 0.0;
                if (asset.isCompoundInterest) {
                    double currentPrincipal = asset.amount;
                    for (long day = 0; day < daysToCalculate; day++) {
                        double dayInterest = currentPrincipal * dailyRate;
                        totalInterest += dayInterest;
                        currentPrincipal += dayInterest;
                    }
                } else {
                    totalInterest = asset.amount * dailyRate * daysToCalculate;
                }

                double roundedInterest = Math.round(totalInterest * 100.0) / 100.0;
                if (roundedInterest <= 0.004) {
                    // 金额不足 0.01 元时不入账也不推进基准日，待后续自然日累计
                    continue;
                }

                asset.amount = Math.round((asset.amount + roundedInterest) * 100.0) / 100.0;
                asset.updateTime = System.currentTimeMillis();
                assetDao.update(asset);

                Transaction transaction = new Transaction(
                        System.currentTimeMillis(),
                        1,
                        "理财收益",
                        roundedInterest,
                        asset.name + " 活期利息"
                );
                transaction.assetId = asset.id;
                transaction.ledgerId = defaultLedgerId;
                transaction.excludeFromBudget = true;
                transaction.subCategory = "";
                transactionDao.insert(transaction);

                editor.putLong(KEY_LAST_DATE_PREFIX + asset.id, todayStart);
                prefsDirty = true;
                anyUpdated[0] = true;
            }

            if (prefsDirty) {
                editor.commit();
            }
        });

        return anyUpdated[0];
    }

    private long getTodayStartMillis() {
        return getTodayStartMillisStatic();
    }

    private static long getTodayStartMillisStatic() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private long daysBetween(long startMillis, long endMillis) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate startDate = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate();
        LocalDate endDate = Instant.ofEpochMilli(endMillis).atZone(zone).toLocalDate();
        return Math.max(0, ChronoUnit.DAYS.between(startDate, endDate));
    }

    /**
     * 安排每日计息闹钟（凌晨 1 点执行）
     */
    public static synchronized void scheduleAlarm(Context context) {
        if (!isEnabled(context)) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, DailyInterestService.class);
        intent.setAction(ACTION_DAILY_INTEREST);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(System.currentTimeMillis());
        calendar.set(Calendar.HOUR_OF_DAY, 1);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        if (calendar.getTimeInMillis() <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_MONTH, 1);
        }

        String targetSignature = calendar.getTimeInMillis() + "@01:00";
        if (!com.example.budgetapp.util.SchedulingGate.shouldScheduleInterestAlarm(
                true, processAlarmScheduled, processAlarmSignature, targetSignature)) {
            return;
        }

        alarmManager.setRepeating(
                AlarmManager.RTC_WAKEUP,
                calendar.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY,
                pendingIntent
        );

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ALARM_SCHEDULED, true)
                .apply();
        processAlarmSignature = targetSignature;
        processAlarmScheduled = true;
    }

    /**
     * 检查计息闹钟是否已安排
     */
    public static boolean isAlarmScheduled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ALARM_SCHEDULED, false);
    }

    /**
     * 取消每日计息闹钟
     */
    public static synchronized void cancelAlarm(Context context) {
        processAlarmSignature = null;
        processAlarmScheduled = false;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            Intent intent = new Intent(context, DailyInterestService.class);
            intent.setAction(ACTION_DAILY_INTEREST);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                    context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            alarmManager.cancel(pendingIntent);
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ALARM_SCHEDULED, false)
                .apply();
    }
}
