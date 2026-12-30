package com.example.budgetapp.util;

import android.Manifest;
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

import com.example.budgetapp.R;
import com.example.budgetapp.database.Transaction;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 记账成功后的提醒通知。
 * 在 HyperOS 3+ 且本应用已获得焦点通知权限时，以「小米超级岛」形式展示；
 * 其余情况降级为普通通知。
 */
public final class SuperIslandNotifier {

    public static final String MODE_FLOATING = "floating";
    public static final String MODE_SUPER_ISLAND = "super_island";
    public static final String MODE_OPPO_FLUID = "oppo_fluid";
    public static final String MODE_LIVE = "live";

    private static final String PREFS_NAME = "app_prefs";
    private static final String KEY_ENABLED = "super_island_reminder_enabled";
    private static final String KEY_MODE = "super_island_reminder_mode";
    private static final String CHANNEL_ID = "record_reminder";
    private static final String CHANNEL_ID_FLOATING = "record_reminder_floating";
    static final int NOTIFICATION_ID = 0x7A11;
    private static final String PIC_KEY = "miui.focus.pic_logo";
    private static final String ACTION_KEY = "miui.focus.action_open";
    private static final String ISLAND_URI = "content://miui.statusbar.notification.public";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private SuperIslandNotifier() {
    }

    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static String getMode(Context context) {
        if (context == null) return MODE_FLOATING;
        String fallback = canShowIsland(context) ? MODE_SUPER_ISLAND : MODE_FLOATING;
        String saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MODE, fallback);
        if (MODE_FLOATING.equals(saved)
                || MODE_SUPER_ISLAND.equals(saved)
                || MODE_OPPO_FLUID.equals(saved)
                || MODE_LIVE.equals(saved)) {
            return saved;
        }
        return fallback;
    }

    public static void setMode(Context context, String mode) {
        if (context == null || mode == null) return;
        if (!MODE_FLOATING.equals(mode)
                && !MODE_SUPER_ISLAND.equals(mode)
                && !MODE_OPPO_FLUID.equals(mode)
                && !MODE_LIVE.equals(mode)) {
            return;
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_MODE, mode).apply();
    }

    public static boolean isIslandAvailable(Context context) {
        return context != null && canShowIsland(context);
    }

    /** 是否支持任意实况通知通道（小米超级岛或 ColorOS 16+ 流体云）。 */
    public static boolean isLiveNoticeAvailable(Context context) {
        if (context == null) return false;
        if (isIslandAvailable(context)) return true;
        return OemLiveNoticeRouter.detectPlatform() == OemLiveNoticeAdapter.Platform.OPPO_COLOROS
                && canPostPromotedNotifications(context);
    }

    /** 是否处于 ColorOS 16+ 且尚未开启系统「实况通知」权限。 */
    public static boolean needsOppoLiveNoticePermission(Context context) {
        return context != null
                && Build.VERSION.SDK_INT >= 36
                && OemLiveNoticeRouter.detectPlatform() == OemLiveNoticeAdapter.Platform.OPPO_COLOROS
                && !canPostPromotedNotifications(context);
    }

    /** 是否支持 Android 16+ 原生实况更新（ColorOS 16+ 流体云等）。 */
    public static boolean canPostPromotedNotifications(Context context) {
        if (context == null || Build.VERSION.SDK_INT < 36) {
            return false;
        }
        try {
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            return manager != null && manager.canPostPromotedNotifications();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 构造跳转到系统「实况通知/提升通知」授权页的 Intent（API 36+）。 */
    public static Intent createPromotedNotificationSettingsIntent(Context context) {
        if (context == null || Build.VERSION.SDK_INT < 36) {
            return null;
        }
        return new Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private static boolean shouldUseOppoFluid(String mode) {
        return MODE_OPPO_FLUID.equals(mode)
                || (MODE_LIVE.equals(mode) && OemLiveNoticeRouter.detectPlatform() == OemLiveNoticeAdapter.Platform.OPPO_COLOROS);
    }

    /** 记账成功后调用；内部切到后台线程做能力探测与发送。 */
    public static void notifyRecordSaved(Context context, Transaction transaction) {
        if (context == null || transaction == null) return;
        final Context app = context.getApplicationContext();
        if (!isEnabled(app)) return;
        EXECUTOR.execute(() -> post(app, transaction));
    }

    /**
     * 记账成功后同步发送（请在后台线程调用）。
     * @return true 表示已按小米超级岛形式展示，调用方可据此跳过 Toast 等重复提醒
     */
    public static boolean notifyRecordSavedSync(Context context, Transaction transaction) {
        if (context == null || transaction == null) return false;
        final Context app = context.getApplicationContext();
        if (!isEnabled(app)) return false;
        return post(app, transaction);
    }

    /**
     * 在超级岛展示「识别中」进行态胶囊（复用同一通知 ID，后续成功/拦截/失败可无缝替换或关闭）。
     * @return true 表示已上岛展示
     */
    public static boolean showProgress(Context context, String shortLabel, String content) {
        if (context == null) return false;
        final Context app = context.getApplicationContext();
        if (!isEnabled(app)) {
            return false;
        }
        String mode = getMode(app);
        String label = (shortLabel == null || shortLabel.trim().isEmpty()) ? "识别中" : shortLabel.trim();
        String text = (content == null || content.trim().isEmpty()) ? "正在处理…" : content.trim();
        if (MODE_SUPER_ISLAND.equals(mode) && canShowIsland(app)) {
            return postIslandStatus(app, label, text, label, "", true, 0, 30_000L);
        }
        if (shouldUseOppoFluid(mode) && canPostPromotedNotifications(app)) {
            return postPromotedStatus(app, label, text, label, 30_000L);
        }
        return false;
    }

    /**
     * 在超级岛展示防重复拦截结果（无缝替换进行态胶囊）。
     * @return true 表示已上岛展示
     */
    public static boolean showDedupBlocked(Context context, String sourceTag, double amount, boolean mergedFields) {
        if (context == null) return false;
        final Context app = context.getApplicationContext();
        if (!isEnabled(app)) {
            return false;
        }
        String mode = getMode(app);
        String amtText = "¥" + String.format(Locale.CHINA, "%.2f", amount);
        String src = (sourceTag == null || sourceTag.trim().isEmpty()) ? "防重复" : sourceTag.trim();
        String detail = mergedFields ? (src + " · 已合并字段") : (src + " · 已跳过");
        if (MODE_SUPER_ISLAND.equals(mode) && canShowIsland(app)) {
            return postIslandStatus(app, "已拦截重复", detail, "已拦截 " + amtText, amtText, false, 4, 15_000L);
        }
        if (shouldUseOppoFluid(mode) && canPostPromotedNotifications(app)) {
            return postPromotedStatus(app, "已拦截重复", detail, amtText, 15_000L);
        }
        return false;
    }

    /** 关闭当前超级岛/记账通知（例如识别失败或改走手动确认窗时）。 */
    public static void dismiss(Context context) {
        if (context == null) return;
        try {
            NotificationManager manager = (NotificationManager) context.getApplicationContext()
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(NOTIFICATION_ID);
            }
        } catch (Exception ignored) {
        }
    }

    private static boolean postIslandStatus(
            Context context,
            String title,
            String content,
            String islandTitle,
            String hintAmount,
            boolean ongoing,
            int islandTimeoutSec,
            long timeoutAfterMs
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return false;

        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "记账提醒", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("记账成功后的提醒通知");
        manager.createNotificationChannel(channel);

        Intent openIntent = AppIconManager.createLaunchIntent(context)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setLargeIcon(AppIconManager.getNotificationLargeIcon(context))
                .setContentTitle(title)
                .setContentText(content)
                .setAutoCancel(!ongoing)
                .setOngoing(ongoing)
                .setContentIntent(contentIntent)
                .setTimeoutAfter(timeoutAfterMs);

        try {
            JSONObject textInfo = new JSONObject()
                    .put("title", islandTitle)
                    .put("content", content)
                    .put("showHighlightColor", false);
            JSONObject logoPic = new JSONObject()
                    .put("type", 1)
                    .put("pic", PIC_KEY);
            JSONObject paramIsland = new JSONObject()
                    .put("islandProperty", 1)
                    .put("bigIslandArea", new JSONObject()
                            .put("imageTextInfoLeft", new JSONObject()
                                    .put("type", 1)
                                    .put("picInfo", logoPic)
                                    .put("textInfo", textInfo)))
                    .put("smallIslandArea", new JSONObject().put("picInfo", logoPic));
            if (islandTimeoutSec > 0) {
                paramIsland.put("islandTimeout", islandTimeoutSec);
            }

            JSONObject paramV2 = new JSONObject()
                    .put("protocol", 1)
                    .put("business", "ledger")
                    .put("enableFloat", !ongoing)
                    .put("updatable", ongoing)
                    .put("timeout", 1)
                    .put("ticker", title)
                    .put("aodTitle", title)
                    .put("param_island", paramIsland)
                    .put("baseInfo", new JSONObject()
                            .put("title", title)
                            .put("content", content)
                            .put("colorTitle", "#006EFF")
                            .put("type", 2));
            if (hintAmount != null && !hintAmount.isEmpty()) {
                paramV2.put("hintInfo", new JSONObject()
                        .put("type", 1)
                        .put("title", hintAmount)
                        .put("actionInfo", new JSONObject().put("action", ACTION_KEY)));
            }

            Bundle pics = new Bundle();
            pics.putParcelable(PIC_KEY, Icon.createWithResource(context, AppIconManager.getCurrentIconRes(context)));
            Bundle actions = new Bundle();
            actions.putParcelable(ACTION_KEY, new Notification.Action
                    .Builder(Icon.createWithResource(context, R.drawable.ic_stat_booka), "查看", contentIntent)
                    .build());

            Bundle extras = new Bundle();
            extras.putString("miui.focus.param", new JSONObject().put("param_v2", paramV2).toString());
            extras.putBundle("miui.focus.pics", pics);
            extras.putBundle("miui.focus.actions", actions);
            builder.addExtras(extras);

            manager.notify(NOTIFICATION_ID, builder.build());
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean postPromotedStatus(
            Context context,
            String title,
            String content,
            String shortCriticalText,
            long timeoutAfterMs
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return false;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID_FLOATING, "记账提醒（悬浮/实况）", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("记账成功后的提醒通知");
        manager.createNotificationChannel(channel);

        Intent openIntent = AppIconManager.createLaunchIntent(context)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID_FLOATING)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setLargeIcon(AppIconManager.getNotificationLargeIcon(context))
                .setContentTitle(title)
                .setContentText(content)
                .setContentIntent(contentIntent)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(timeoutAfterMs);

        boolean promoted = OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeAdapter.Platform.OPPO_COLOROS, builder, title, content, shortCriticalText, true);
        if (!promoted) {
            return false;
        }
        try {
            manager.notify(NOTIFICATION_ID, builder.build());
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean post(Context context, Transaction transaction) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return false;

        String mode = getMode(context);
        boolean useFloatingChannel = MODE_FLOATING.equals(mode)
                || MODE_OPPO_FLUID.equals(mode)
                || MODE_LIVE.equals(mode);
        String channelId = useFloatingChannel ? CHANNEL_ID_FLOATING : CHANNEL_ID;
        int importance = useFloatingChannel ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_DEFAULT;
        String channelName = useFloatingChannel ? "记账提醒（悬浮/实况）" : "记账提醒";
        NotificationChannel channel = new NotificationChannel(channelId, channelName, importance);
        channel.setDescription("记账成功后的提醒通知");
        manager.createNotificationChannel(channel);

        String typeLabel = typeLabel(transaction.type);
        String amountText = amountText(transaction);
        String categoryText = categoryText(transaction);
        String title = "已记账 · " + typeLabel;
        String content = categoryText.isEmpty() ? amountText : amountText + " · " + categoryText;

        Intent openIntent = AppIconManager.createLaunchIntent(context)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setLargeIcon(AppIconManager.getNotificationLargeIcon(context))
                .setContentTitle(title)
                .setContentText(content)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setTimeoutAfter(60_000L);

        if (useFloatingChannel) {
            builder.setPriority(Notification.PRIORITY_HIGH);
        }

        if (transaction.id > 0) {
            Intent undoIntent = new Intent(context, RecordUndoReceiver.class)
                    .setAction(RecordUndoReceiver.ACTION_UNDO_RECORD)
                    .putExtra(RecordUndoReceiver.EXTRA_TX_ID, transaction.id);
            PendingIntent undoPendingIntent = PendingIntent.getBroadcast(
                    context, transaction.id, undoIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_stat_booka),
                    "撤销",
                    undoPendingIntent).build());
        }

        boolean islandShown = false;
        if (MODE_SUPER_ISLAND.equals(mode) && canShowIsland(context)) {
            islandShown = attachIslandParams(context, builder, contentIntent, typeLabel, amountText, categoryText, title);
        } else if (shouldUseOppoFluid(mode)) {
            if (canPostPromotedNotifications(context)) {
                // 流体云（Android 16+ Live Updates）要求 ongoing；缩短 timeoutAfter 让记账结果自动收起
                islandShown = OemLiveNoticeRouter.attachExtrasForPlatform(
                        OemLiveNoticeAdapter.Platform.OPPO_COLOROS, builder, title, content, amountText, true);
                if (islandShown) {
                    builder.setTimeoutAfter(15_000L);
                }
            }
        } else if (MODE_LIVE.equals(mode)) {
            // 非小米机型尝试厂商实况协议；不支持时直接降级为普通高优先级弹出通知
            OemLiveNoticeRouter.attachNonXiaomiLiveExtras(builder, title, content, amountText, false);
        }

        try {
            manager.notify(NOTIFICATION_ID, builder.build());
        } catch (Exception e) {
            return false;
        }
        return islandShown;
    }

    private static boolean attachIslandParams(Context context,
                                           Notification.Builder builder,
                                           PendingIntent contentIntent,
                                           String typeLabel,
                                           String amountText,
                                           String categoryText,
                                           String title) {
        String categoryDisplay = categoryText.isEmpty() ? "未分类" : categoryText;
        // 大岛 A 区（摘要态）：大字为「支出 ¥23.80」，后置小字显示分类；
        // 只保留两段文本，避免系统截断分类。
        // 展开态：标题为「已记账 · 类型」，副文本为分类，金额放到下方 hintInfo，避免重复。
        return attachLiveIslandExtras(
                context,
                builder,
                contentIntent,
                "查看",
                typeLabel + " " + amountText,
                categoryDisplay,
                title,
                categoryDisplay,
                amountText,
                5,
                false);
    }

    /**
     * 为任意通知附加小米焦点通知 / 超级岛参数（实况通知）。
     *
     * @param actionLabel  岛上操作按钮文案
     * @param islandTitle  大岛摘要态主文本
     * @param islandContent 大岛摘要态副文本
     * @param baseTitle    展开态标题
     * @param baseContent  展开态副文本
     * @param hintAmount   展开态下方金额提示，空表示不展示
     * @param islandTimeoutSec 岛上停留秒数，&lt;=0 表示不写超时
     * @param updatable    是否允许后续更新同一条实况通知
     * @return true 表示已附加岛参数（调用方可据此判定实况通知可用）
     */
    public static boolean attachLiveIslandExtras(Context context,
                                                 Notification.Builder builder,
                                                 PendingIntent actionIntent,
                                                 String actionLabel,
                                                 String islandTitle,
                                                 String islandContent,
                                                 String baseTitle,
                                                 String baseContent,
                                                 String hintAmount,
                                                 int islandTimeoutSec,
                                                 boolean updatable) {
        if (context == null || builder == null) return false;
        try {
            JSONObject textInfo = new JSONObject()
                    .put("title", islandTitle == null ? "" : islandTitle)
                    .put("content", islandContent == null ? "" : islandContent)
                    .put("showHighlightColor", false);

            JSONObject logoPic = new JSONObject()
                    .put("type", 1)
                    .put("pic", PIC_KEY);

            // B 区留空，不再重复展示应用图标
            JSONObject bigIslandArea = new JSONObject()
                    .put("imageTextInfoLeft", new JSONObject()
                            .put("type", 1)
                            .put("picInfo", logoPic)
                            .put("textInfo", textInfo));

            JSONObject paramIsland = new JSONObject()
                    .put("islandProperty", 1)
                    .put("bigIslandArea", bigIslandArea)
                    .put("smallIslandArea", new JSONObject().put("picInfo", logoPic));
            if (islandTimeoutSec > 0) {
                paramIsland.put("islandTimeout", islandTimeoutSec);
            }

            String ticker = baseTitle == null ? "" : baseTitle;
            JSONObject paramV2 = new JSONObject()
                    .put("protocol", 1)
                    .put("business", "ledger")
                    .put("enableFloat", !updatable)
                    .put("updatable", updatable)
                    .put("timeout", 1)
                    .put("ticker", ticker)
                    .put("aodTitle", ticker)
                    .put("param_island", paramIsland)
                    .put("baseInfo", new JSONObject()
                            .put("title", ticker)
                            .put("content", baseContent == null ? "" : baseContent)
                            .put("colorTitle", "#006EFF")
                            .put("type", 2));
            if (hintAmount != null && !hintAmount.isEmpty()) {
                paramV2.put("hintInfo", new JSONObject()
                        .put("type", 1)
                        .put("title", hintAmount)
                        .put("actionInfo", new JSONObject().put("action", ACTION_KEY)));
            }

            Bundle pics = new Bundle();
            pics.putParcelable(PIC_KEY, Icon.createWithResource(context, AppIconManager.getCurrentIconRes(context)));
            Bundle actions = new Bundle();
            actions.putParcelable(ACTION_KEY, new Notification.Action
                    .Builder(
                            Icon.createWithResource(context, R.drawable.ic_stat_booka),
                            actionLabel == null || actionLabel.isEmpty() ? "查看" : actionLabel,
                            actionIntent)
                    .build());

            Bundle extras = new Bundle();
            extras.putString("miui.focus.param",
                    new JSONObject().put("param_v2", paramV2).toString());
            extras.putBundle("miui.focus.pics", pics);
            extras.putBundle("miui.focus.actions", actions);
            builder.addExtras(extras);
            return true;
        } catch (Exception ignored) {
            // 岛参数构建失败时退回普通通知
            return false;
        }
    }

    // =========================================================================
    // 能力探测
    // =========================================================================

    private static boolean canShowIsland(Context context) {
        return isIslandSupported() && focusProtocolVersion(context) >= 3 && hasFocusPermission(context);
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

    // =========================================================================
    // 文案
    // =========================================================================

    private static String typeLabel(int type) {
        switch (type) {
            case 1:
                return "收入";
            case 2:
                return "转账";
            case 3:
                return "负债";
            case 4:
                return "借出";
            default:
                return "支出";
        }
    }

    private static String amountText(Transaction transaction) {
        String symbol = transaction.currencySymbol;
        if (symbol == null || symbol.isEmpty()) symbol = "¥";
        return symbol + String.format(Locale.getDefault(), "%.2f", transaction.amount);
    }

    private static String categoryText(Transaction transaction) {
        String category = transaction.category == null ? "" : transaction.category;
        String sub = transaction.subCategory == null ? "" : transaction.subCategory;
        if (category.isEmpty()) return sub;
        if (sub.isEmpty()) return category;
        return category + " · " + sub;
    }
}
