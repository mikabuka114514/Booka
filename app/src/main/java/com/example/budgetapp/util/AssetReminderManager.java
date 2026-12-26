package com.example.budgetapp.util;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import com.example.budgetapp.R;
import com.example.budgetapp.assets.AssetReminderRules;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.miuix.MiuixFixedDepositsActivity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 资产余额与定期存款到期提醒：设置读写、通知发送与按账户去重。
 *
 * 去重口径：
 * - 余额提醒：同一账户每天最多提醒一次（记录最近提醒的 epochDay）；
 * - 到期提醒：同一账户同一到期日只提醒一次（续存/改期后到期日变化可重新提醒）。
 */
public final class AssetReminderManager {

    public static final String PREFS_NAME = "asset_reminder_prefs";
    public static final String KEY_BALANCE_ENABLED = "balance_reminder_enabled";
    public static final String KEY_BALANCE_THRESHOLD = "balance_threshold";
    public static final String KEY_EXPIRY_ENABLED = "expiry_reminder_enabled";
    public static final String KEY_EXPIRY_DAYS_BEFORE = "expiry_days_before";

    public static final String CHANNEL_ID = "asset_reminders";
    private static final String CHANNEL_NAME = "资产提醒";
    private static final int NOTIFICATION_ID_BALANCE = 0x7A21;
    private static final int NOTIFICATION_ID_EXPIRY = 0x7A22;
    private static final int REQUEST_CODE_BALANCE = 0x7A23;
    private static final int REQUEST_CODE_EXPIRY = 0x7A24;

    private AssetReminderManager() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isBalanceEnabled(Context context) {
        return context != null && prefs(context).getBoolean(KEY_BALANCE_ENABLED, false);
    }

    public static void setBalanceEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_BALANCE_ENABLED, enabled).apply();
    }

    public static double getBalanceThreshold(Context context) {
        if (context == null) return AssetReminderRules.DEFAULT_THRESHOLD;
        double value = prefs(context).getFloat(KEY_BALANCE_THRESHOLD, (float) AssetReminderRules.DEFAULT_THRESHOLD);
        if (Double.isNaN(value) || value < 0.0) return AssetReminderRules.DEFAULT_THRESHOLD;
        return value;
    }

    public static void setBalanceThreshold(Context context, double threshold) {
        if (context == null) return;
        if (Double.isNaN(threshold) || threshold < 0.0) threshold = AssetReminderRules.DEFAULT_THRESHOLD;
        prefs(context).edit().putFloat(KEY_BALANCE_THRESHOLD, (float) threshold).apply();
    }

    public static boolean isExpiryEnabled(Context context) {
        return context != null && prefs(context).getBoolean(KEY_EXPIRY_ENABLED, false);
    }

    public static void setExpiryEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_EXPIRY_ENABLED, enabled).apply();
    }

    public static int getExpiryDaysBefore(Context context) {
        if (context == null) return AssetReminderRules.DEFAULT_DAYS_BEFORE;
        int value = prefs(context).getInt(KEY_EXPIRY_DAYS_BEFORE, AssetReminderRules.DEFAULT_DAYS_BEFORE);
        if (value < 1) return AssetReminderRules.DEFAULT_DAYS_BEFORE;
        if (value > 30) return 30;
        return value;
    }

    public static void setExpiryDaysBefore(Context context, int daysBefore) {
        if (context == null) return;
        int clamped = Math.max(1, Math.min(30, daysBefore));
        prefs(context).edit().putInt(KEY_EXPIRY_DAYS_BEFORE, clamped).apply();
    }

    public static boolean hasAnyEnabled(Context context) {
        return isBalanceEnabled(context) || isExpiryEnabled(context);
    }

    public static boolean canPostNotifications(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
        return ContextCompat.checkSelfPermission(
                context.getApplicationContext(),
                Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED;
    }

    /** 一次检查的结果，供 Worker 日志与调试使用。 */
    public static final class CheckResult {
        public final int balanceAlerts;
        public final int expiryAlerts;
        public final boolean skippedNoPermission;

        public CheckResult(int balanceAlerts, int expiryAlerts, boolean skippedNoPermission) {
            this.balanceAlerts = balanceAlerts;
            this.expiryAlerts = expiryAlerts;
            this.skippedNoPermission = skippedNoPermission;
        }
    }

    /**
     * 执行一次检查与通知发送（同步方法，请在后台线程调用）。
     */
    public static CheckResult runCheck(Context context, List<AssetAccount> accounts, LocalDate today) {
        if (context == null || today == null) return new CheckResult(0, 0, false);
        Context app = context.getApplicationContext();
        if (!hasAnyEnabled(app)) return new CheckResult(0, 0, false);
        if (!canPostNotifications(app)) return new CheckResult(0, 0, true);

        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return new CheckResult(0, 0, false);
        ensureChannel(manager);

        SharedPreferences sp = prefs(app);
        int balanceCount = 0;
        int expiryCount = 0;

        if (isBalanceEnabled(app)) {
            String defaultSymbol = AssetReminderRules.normalizeCurrencySymbol(
                    app.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                            .getString("default_currency_symbol", "¥")
            );
            double threshold = getBalanceThreshold(app);
            List<AssetAccount> low = AssetReminderRules.findLowBalanceAccounts(accounts, threshold, defaultSymbol);
            List<AssetAccount> fresh = new ArrayList<>();
            long todayEpochDay = today.toEpochDay();
            for (AssetAccount account : low) {
                long lastDay = sp.getLong("balance_alert_day_" + account.id, Long.MIN_VALUE);
                if (lastDay != todayEpochDay) fresh.add(account);
            }
            if (!fresh.isEmpty()) {
                List<String> lines = new ArrayList<>();
                for (AssetAccount account : fresh) {
                    String name = account.name == null || account.name.trim().isEmpty()
                            ? "未命名账户" : account.name.trim();
                    String symbol = AssetReminderRules.normalizeCurrencySymbol(account.currencySymbol);
                    lines.add(String.format(
                            Locale.CHINA,
                            "%s 余额 %s%.2f，低于提醒阈值 %s%.2f",
                            name, symbol, account.amount, symbol, threshold
                    ));
                }
                boolean posted = post(
                        app,
                        manager,
                        NOTIFICATION_ID_BALANCE,
                        "资产余额提醒",
                        lines.get(0) + (lines.size() > 1 ? String.format(Locale.CHINA, " 等 %d 个账户", lines.size()) : ""),
                        joinLines(lines),
                        AppIconManager.createLaunchIntent(app)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        REQUEST_CODE_BALANCE
                );
                if (posted) {
                    SharedPreferences.Editor editor = sp.edit();
                    for (AssetAccount account : fresh) {
                        editor.putLong("balance_alert_day_" + account.id, todayEpochDay);
                    }
                    editor.apply();
                    balanceCount = fresh.size();
                }
            }
        }

        if (isExpiryEnabled(app)) {
            int daysBefore = getExpiryDaysBefore(app);
            List<AssetReminderRules.ExpiryAlert> expiring =
                    AssetReminderRules.findExpiringDeposits(accounts, today, daysBefore);
            List<AssetReminderRules.ExpiryAlert> fresh = new ArrayList<>();
            for (AssetReminderRules.ExpiryAlert alert : expiring) {
                long maturityDay = alert.maturityDate.toEpochDay();
                long lastMaturity = sp.getLong("expiry_alert_" + alert.account.id, Long.MIN_VALUE);
                if (lastMaturity != maturityDay) fresh.add(alert);
            }
            if (!fresh.isEmpty()) {
                List<String> lines = new ArrayList<>();
                for (AssetReminderRules.ExpiryAlert alert : fresh) {
                    String name = alert.account.name == null || alert.account.name.trim().isEmpty()
                            ? "未命名定期" : alert.account.name.trim();
                    lines.add(String.format(
                            Locale.CHINA,
                            "%s：%s（%s）",
                            name,
                            AssetReminderRules.expiryCountdownText(alert.daysLeft),
                            alert.maturityDate.toString()
                    ));
                }
                boolean posted = post(
                        app,
                        manager,
                        NOTIFICATION_ID_EXPIRY,
                        "定期存款到期提醒",
                        lines.get(0) + (lines.size() > 1 ? String.format(Locale.CHINA, " 等 %d 笔", lines.size()) : ""),
                        joinLines(lines),
                        new Intent(app, MiuixFixedDepositsActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        REQUEST_CODE_EXPIRY
                );
                if (posted) {
                    SharedPreferences.Editor editor = sp.edit();
                    for (AssetReminderRules.ExpiryAlert alert : fresh) {
                        editor.putLong("expiry_alert_" + alert.account.id, alert.maturityDate.toEpochDay());
                    }
                    editor.apply();
                    expiryCount = fresh.size();
                }
            }
        }

        return new CheckResult(balanceCount, expiryCount, false);
    }

    private static String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private static void ensureChannel(NotificationManager manager) {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
        );
        channel.setDescription("资产账户余额不足与定期存款到期提醒");
        manager.createNotificationChannel(channel);
    }

    private static boolean post(
            Context context,
            NotificationManager manager,
            int notificationId,
            String title,
            String contentText,
            String bigText,
            Intent openIntent,
            int requestCode
    ) {
        try {
            PendingIntent contentIntent = PendingIntent.getActivity(
                    context,
                    requestCode,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_booka)
                    .setLargeIcon(AppIconManager.getNotificationLargeIcon(context))
                    .setContentTitle(title)
                    .setContentText(contentText)
                    .setStyle(new Notification.BigTextStyle().bigText(bigText))
                    .setAutoCancel(true)
                    .setContentIntent(contentIntent);
            manager.notify(notificationId, builder.build());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}