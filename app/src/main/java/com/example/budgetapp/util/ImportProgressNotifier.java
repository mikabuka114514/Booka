package com.example.budgetapp.util;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.example.budgetapp.MainActivity;
import com.example.budgetapp.R;

import org.json.JSONObject;

import java.lang.reflect.Method;

/**
 * 账单导入进度通知工具。
 * 支持两种模式：
 * 1) 安卓原生实况通知（低版本自动退化为普通进度通知）
 * 2) 小米超级岛（HyperOS 3+ 且具备焦点通知权限时启用，否则自动降级为原生进度通知）
 */
public final class ImportProgressNotifier {

    private static final String PREFS_NAME = "app_prefs";
    private static final String KEY_MODE = "import_progress_notify_mode";

    public static final String MODE_NATIVE = "native";
    public static final String MODE_SUPER_ISLAND = "super_island";

    private static final String CHANNEL_ID = "import_progress";
    private static final int NOTIFICATION_ID = 0x7A21;
    private static final String PIC_KEY = "miui.focus.pic_logo";
    private static final String ISLAND_URI = "content://miui.statusbar.notification.public";
    private static volatile Class<?> sReturnActivityClass;

    private ImportProgressNotifier() {
    }

    public static String getMode(Context context) {
        if (context == null) return MODE_NATIVE;
        return SuperIslandNotifier.MODE_SUPER_ISLAND.equals(SuperIslandNotifier.getMode(context))
                ? MODE_SUPER_ISLAND
                : MODE_NATIVE;
    }

    public static void setMode(Context context, String mode) {
        if (context == null) return;
        String target = MODE_SUPER_ISLAND.equals(mode)
                ? SuperIslandNotifier.MODE_SUPER_ISLAND
                : SuperIslandNotifier.MODE_LIVE;
        SuperIslandNotifier.setMode(context, target);
    }

    public static String getModeLabel(Context context) {
        return MODE_SUPER_ISLAND.equals(getMode(context)) ? "小米超级岛" : "安卓原生实况通知";
    }

    public static boolean isIslandAvailable(Context context) {
        if (context == null) return false;
        return isIslandSupported() && focusProtocolVersion(context) >= 3 && hasFocusPermission(context);
    }

    public static void start(Context context, String sourceLabel, String stageText) {
        post(context, sourceLabel, stageText, 0, 100, true, true, false);
    }

    public static void update(Context context, String sourceLabel, String stageText, int progress, int max) {
        int safeMax = Math.max(1, max);
        int safeProgress = Math.max(0, Math.min(progress, safeMax));
        post(context, sourceLabel, stageText, safeProgress, safeMax, false, true, false);
    }

    public static void finish(Context context, String sourceLabel, String summaryText) {
        post(context, sourceLabel, summaryText, 100, 100, false, false, false);
    }

    public static void fail(Context context, String sourceLabel, String errorText) {
        post(context, sourceLabel, errorText, 0, 0, false, false, true);
    }

    public static void cancel(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID);
        }
    }

    private static void post(
            Context context,
            String sourceLabel,
            String stageText,
            int progress,
            int max,
            boolean indeterminate,
            boolean ongoing,
            boolean failed
    ) {
        if (context == null) return;
        if (context instanceof Activity) {
            sReturnActivityClass = context.getClass();
        }
        Context app = context.getApplicationContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "账单导入进度", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("显示账单解析与导入进度");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);

        String title = sourceLabel == null || sourceLabel.isEmpty() ? "账单导入" : sourceLabel;
        if (ongoing) {
            title = "正在导入 · " + title;
        } else if (failed) {
            title = "导入失败 · " + title;
        } else {
            title = "导入完成 · " + title;
        }
        String content = stageText == null ? "" : stageText;

        Intent openIntent;
        Class<?> targetClass = sReturnActivityClass;
        if (targetClass != null) {
            openIntent = new Intent(app, targetClass);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        } else {
            openIntent = app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
            if (openIntent == null) {
                openIntent = new Intent(app, MainActivity.class);
            }
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                app, 1, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setLargeIcon(AppIconManager.getNotificationLargeIcon(app))
                .setContentTitle(title)
                .setContentText(content)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent);

        if (ongoing) {
            builder.setProgress(max, progress, indeterminate);
        } else {
            builder.setProgress(0, 0, false);
            builder.setTimeoutAfter(15_000L);
        }

        boolean useIsland = MODE_SUPER_ISLAND.equals(getMode(app)) && isIslandAvailable(app);
        if (useIsland) {
            boolean attached = attachIslandParams(app, builder, title, content, progress, max, indeterminate, ongoing, failed);
            if (!attached) {
                trySetPromotedOngoing(builder, ongoing);
            }
        } else {
            trySetPromotedOngoing(builder, ongoing);
        }

        try {
            manager.notify(NOTIFICATION_ID, builder.build());
        } catch (Exception ignored) {
        }
    }

    private static void trySetPromotedOngoing(Notification.Builder builder, boolean ongoing) {
        if (!ongoing || Build.VERSION.SDK_INT < 36) return;
        try {
            Method method = builder.getClass().getMethod("setRequestPromotedOngoing", boolean.class);
            method.invoke(builder, true);
        } catch (Throwable ignored) {
        }
    }

    private static boolean attachIslandParams(
            Context context,
            Notification.Builder builder,
            String title,
            String content,
            int progress,
            int max,
            boolean indeterminate,
            boolean ongoing,
            boolean failed
    ) {
        try {
            int percent = (max > 0 && !indeterminate) ? Math.max(0, Math.min(100, (int) (progress * 100L / max))) : 0;
            String rightLabel = ongoing ? (indeterminate ? "处理中" : (percent + "%")) : (failed ? "失败" : "完成");

            JSONObject logoPic = new JSONObject()
                    .put("type", 1)
                    .put("pic", PIC_KEY);

            JSONObject textInfo = new JSONObject()
                    .put("title", ongoing ? "账单导入" : (failed ? "导入失败" : "导入完成"))
                    .put("content", rightLabel)
                    .put("showHighlightColor", false);

            JSONObject bigIslandArea = new JSONObject()
                    .put("imageTextInfoLeft", new JSONObject()
                            .put("type", 1)
                            .put("picInfo", logoPic)
                            .put("textInfo", textInfo));

            JSONObject paramIsland = new JSONObject()
                    .put("islandProperty", 1)
                    .put("islandTimeout", ongoing ? 30 : 5)
                    .put("bigIslandArea", bigIslandArea)
                    .put("smallIslandArea", new JSONObject().put("picInfo", logoPic));

            JSONObject paramV2 = new JSONObject()
                    .put("protocol", 1)
                    .put("business", "ledger_import")
                    .put("enableFloat", !ongoing)
                    .put("updatable", true)
                    .put("timeout", ongoing ? 5 : 1)
                    .put("ticker", title)
                    .put("aodTitle", title)
                    .put("param_island", paramIsland)
                    .put("baseInfo", new JSONObject()
                            .put("title", title)
                            .put("content", content)
                            .put("colorTitle", failed ? "#E53935" : "#006EFF")
                            .put("type", 2));

            Bundle pics = new Bundle();
            pics.putParcelable(PIC_KEY, Icon.createWithResource(context, AppIconManager.getCurrentIconRes(context)));

            Bundle extras = new Bundle();
            extras.putString("miui.focus.param",
                    new JSONObject().put("param_v2", paramV2).toString());
            extras.putBundle("miui.focus.pics", pics);
            builder.addExtras(extras);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isIslandSupported() {
        try {
            Class<?> clazz = Class.forName("android.os.SystemProperties");
            Method method = clazz.getDeclaredMethod("getBoolean", String.class, boolean.class);
            Object value = method.invoke(null, "persist.sys.feature.island", false);
            return value instanceof Boolean && (Boolean) value;
        } catch (Exception e) {
            return false;
        }
    }

    private static int focusProtocolVersion(Context context) {
        try {
            return Settings.System.getInt(context.getContentResolver(), "notification_focus_protocol", 0);
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean hasFocusPermission(Context context) {
        try {
            ContentResolver resolver = context.getContentResolver();
            Bundle extras = new Bundle();
            extras.putString("package", context.getPackageName());
            Bundle result = resolver.call(Uri.parse(ISLAND_URI), "canShowFocus", null, extras);
            return result != null && result.getBoolean("canShowFocus", false);
        } catch (Exception e) {
            return false;
        }
    }
}
