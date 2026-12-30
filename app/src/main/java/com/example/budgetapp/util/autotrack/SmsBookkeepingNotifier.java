package com.example.budgetapp.util.autotrack;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;

import androidx.core.content.ContextCompat;

import com.example.budgetapp.R;
import com.example.budgetapp.service.SmsBillActionReceiver;
import com.example.budgetapp.util.AppIconManager;
import com.example.budgetapp.util.OemLiveNoticeAdapter;
import com.example.budgetapp.util.OemLiveNoticeRouter;
import com.example.budgetapp.util.SuperIslandNotifier;
import com.google.gson.Gson;

import java.util.Locale;

/**
 * 银行短信自动记账的通知栏提醒：
 * 1. 通知栏核对：展示「待记账 · 金额 + 摘要」，提供「核对入账 / 忽略」动作，点击后进入记账确认窗；
 * 2. 弹出式通知：同样的内容走高优先级渠道，以横幅短暂浮出；
 * 3. 实况通知：在支持小米超级岛等实况通知的设备上以岛上胶囊常驻展示，不支持时退回弹出式通知；
 * 4. 已记账提示：同一笔短信对应的交易已经入账时，提示「该笔已记账」，不重复入账。
 *
 * <p>待核对内容通过 PendingIntent 的 extras 自带，不落盘也不依赖进程存活；
 * 用户点击通知时由 {@link SmsBillActionReceiver} 取出并打开确认窗。</p>
 */
public final class SmsBookkeepingNotifier {

    public static final String CHANNEL_ID = "sms_bookkeeping";
    /** 弹出式（横幅）通知渠道，高优先级。 */
    public static final String CHANNEL_ID_HEADS_UP = "sms_bookkeeping_banner";
    /** 实况通知渠道，用于承载超级岛等实况通知。 */
    public static final String CHANNEL_ID_LIVE = "sms_bookkeeping_live";
    public static final String ACTION_SMS_CONFIRM = "com.example.budgetapp.action.SMS_CONFIRM";
    public static final String ACTION_SMS_IGNORE = "com.example.budgetapp.action.SMS_IGNORE";
    public static final String EXTRA_ITEM_JSON = "extra_item_json";
    public static final String EXTRA_NOTIF_ID = "extra_notif_id";

    private static final int PENDING_BASE_ID = 7300;
    private static final int PENDING_ID_RANGE = 400;
    private static final int IGNORE_REQUEST_OFFSET = 5000;
    private static final int ALREADY_BOOKED_ID = 7299;
    private static final Gson GSON = new Gson();

    private SmsBookkeepingNotifier() {
    }

    public static boolean canPostNotifications(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return true;
    }

    /** 通知栏提示待核对账单；返回 false 表示通知不可用（调用方应回退为直接弹窗）。 */
    public static boolean postPendingConfirm(Context context, AutoTrackConfirmItem item) {
        return postPendingConfirm(context, item, SmsBillParser.DELIVERY_NOTIFICATION);
    }

    /**
     * 按所选核对方式推送待核对通知。
     *
     * @param deliveryMode {@link SmsBillParser#DELIVERY_NOTIFICATION} 通知栏核对、
     *                     {@link SmsBillParser#DELIVERY_HEADS_UP} 弹出式通知、
     *                     {@link SmsBillParser#DELIVERY_LIVE} 实况通知（不支持时退回弹出式）
     * @return false 表示通知无法展示（调用方应回退为直接弹窗）
     */
    public static boolean postPendingConfirm(Context context, AutoTrackConfirmItem item, int deliveryMode) {
        if (context == null || item == null || item.amount <= 0d) return false;
        Context appContext = context.getApplicationContext();
        if (!canPostNotifications(appContext)) return false;
        NotificationManager manager = (NotificationManager) appContext
                .getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return false;
        ensureChannels(manager);

        int mode = SmsBillParser.normalizeDeliveryMode(deliveryMode);
        if (mode == SmsBillParser.DELIVERY_POPUP) mode = SmsBillParser.DELIVERY_NOTIFICATION;
        boolean useXiaomiIsland = mode == SmsBillParser.DELIVERY_LIVE
                && SuperIslandNotifier.isIslandAvailable(appContext);
        boolean useOppoFluid = !useXiaomiIsland
                && mode == SmsBillParser.DELIVERY_LIVE
                && OemLiveNoticeRouter.detectPlatform() == OemLiveNoticeAdapter.Platform.OPPO_COLOROS
                && SuperIslandNotifier.canPostPromotedNotifications(appContext);
        boolean useLive = useXiaomiIsland || useOppoFluid;
        String channelId;
        if (useLive) {
            channelId = CHANNEL_ID_LIVE;
        } else if (mode == SmsBillParser.DELIVERY_HEADS_UP || mode == SmsBillParser.DELIVERY_LIVE) {
            // 实况通知不支持时退回弹出式通知
            channelId = CHANNEL_ID_HEADS_UP;
        } else {
            channelId = CHANNEL_ID;
        }

        int notificationId = pendingNotificationId(item);
        String itemJson = GSON.toJson(item);

        Intent confirmIntent = new Intent(appContext, SmsBillActionReceiver.class)
                .setAction(ACTION_SMS_CONFIRM)
                .putExtra(EXTRA_ITEM_JSON, itemJson)
                .putExtra(EXTRA_NOTIF_ID, notificationId);
        PendingIntent confirmPi = PendingIntent.getBroadcast(
                appContext,
                notificationId,
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent ignoreIntent = new Intent(appContext, SmsBillActionReceiver.class)
                .setAction(ACTION_SMS_IGNORE)
                .putExtra(EXTRA_NOTIF_ID, notificationId);
        PendingIntent ignorePi = PendingIntent.getBroadcast(
                appContext,
                notificationId + IGNORE_REQUEST_OFFSET,
                ignoreIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String symbol = (item.currencySymbol == null || item.currencySymbol.trim().isEmpty())
                ? "¥" : item.currencySymbol.trim();
        String sign = item.type == 1 ? "+" : "";
        String amountText = sign + symbol + String.format(Locale.CHINA, "%.2f", item.amount);
        String title = "待记账 · " + amountText;
        String detail = buildDetail(item);
        String contentText = detail.isEmpty() ? "银行短信识别到一笔动账，点击核对入账" : detail;
        String raw = oneLine(item.sourceText);
        if (raw.length() > 90) raw = raw.substring(0, 90) + "…";
        String bigText = raw.isEmpty() ? contentText : contentText + "\n原文摘要：" + raw;

        Notification.Action confirmAction = new Notification.Action.Builder(
                Icon.createWithResource(appContext, R.drawable.ic_stat_booka), "核对入账", confirmPi).build();
        Notification.Action ignoreAction = new Notification.Action.Builder(
                Icon.createWithResource(appContext, R.drawable.ic_stat_booka), "忽略", ignorePi).build();

        Notification.Builder builder = new Notification.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setLargeIcon(AppIconManager.getNotificationLargeIcon(appContext))
                .setContentTitle(title)
                .setContentText(contentText)
                .setStyle(new Notification.BigTextStyle().bigText(bigText))
                .setContentIntent(confirmPi)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .addAction(confirmAction)
                .addAction(ignoreAction);

        if (useXiaomiIsland) {
            SuperIslandNotifier.attachLiveIslandExtras(
                    appContext,
                    builder,
                    confirmPi,
                    "核对入账",
                    title,
                    contentText,
                    title,
                    contentText,
                    amountText,
                    30,
                    false);
        } else if (useOppoFluid) {
            builder.setOnlyAlertOnce(true)
                    .setTimeoutAfter(5 * 60 * 1000L);
            boolean promoted = OemLiveNoticeRouter.attachExtrasForPlatform(
                    OemLiveNoticeAdapter.Platform.OPPO_COLOROS,
                    builder,
                    title,
                    contentText,
                    amountText,
                    true);
            if (!promoted) {
                builder.setPriority(Notification.PRIORITY_HIGH);
            }
        } else if (!CHANNEL_ID.equals(channelId)) {
            builder.setPriority(Notification.PRIORITY_HIGH);
        }

        try {
            manager.notify(notificationId, builder.build());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 同一笔短信对应的交易已在账本中时提示「该笔已记账」，不重复入账。 */
    public static boolean postAlreadyBooked(Context context, String summary) {
        if (context == null) return false;
        Context appContext = context.getApplicationContext();
        if (!canPostNotifications(appContext)) return false;
        NotificationManager manager = (NotificationManager) appContext
                .getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return false;
        ensureChannels(manager);
        String clean = oneLine(summary);
        String content = clean.isEmpty()
                ? "这条短信对应的交易已经记过账，未重复入账"
                : clean + " · 已入账，未重复记录";
        Intent openIntent = AppIconManager.createLaunchIntent(appContext)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                appContext,
                ALREADY_BOOKED_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setLargeIcon(AppIconManager.getNotificationLargeIcon(appContext))
                .setContentTitle("该笔已记账")
                .setContentText(content)
                .setStyle(new Notification.BigTextStyle().bigText(content))
                .setContentIntent(contentPi)
                .setAutoCancel(true)
                .setTimeoutAfter(10_000L)
                .build();
        try {
            manager.notify(ALREADY_BOOKED_ID, notification);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void cancel(Context context, int notificationId) {
        if (context == null || notificationId <= 0) return;
        try {
            NotificationManager manager = (NotificationManager) context.getApplicationContext()
                    .getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) manager.cancel(notificationId);
        } catch (Throwable ignored) {
        }
    }

    private static void ensureChannels(NotificationManager manager) {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "短信记账提醒", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("银行或支付动账短信识别后的待核对与已记账提醒");
        manager.createNotificationChannel(channel);

        NotificationChannel banner = new NotificationChannel(
                CHANNEL_ID_HEADS_UP, "短信记账提醒（弹出式）", NotificationManager.IMPORTANCE_HIGH);
        banner.setDescription("动账短信识别后以横幅弹出，提示核对入账");
        manager.createNotificationChannel(banner);

        NotificationChannel live = new NotificationChannel(
                CHANNEL_ID_LIVE, "短信记账提醒（实况）", NotificationManager.IMPORTANCE_DEFAULT);
        live.setDescription("动账短信识别后以实况通知（小米超级岛等）展示，提示核对入账");
        manager.createNotificationChannel(live);
    }

    private static int pendingNotificationId(AutoTrackConfirmItem item) {
        String key = item.transactionTime + "|" + item.amount + "|" + item.note
                + "|" + item.merchant + "|" + item.fingerprintExact + "|" + item.fingerprintShort;
        return PENDING_BASE_ID + (Math.abs(key.hashCode()) % PENDING_ID_RANGE);
    }

    private static String buildDetail(AutoTrackConfirmItem item) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, item.category);
        appendPart(sb, item.subCategory);
        String merchant = item.merchant != null && !item.merchant.trim().isEmpty()
                ? item.merchant.trim()
                : (item.note != null ? item.note.trim() : "");
        appendPart(sb, merchant);
        if (sb.length() == 0) appendPart(sb, item.summary);
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part == null) return;
        String clean = part.trim();
        if (clean.isEmpty()) return;
        if (sb.indexOf(clean) >= 0) return;
        if (sb.length() > 0) sb.append(" · ");
        sb.append(clean);
    }

    private static String oneLine(String raw) {
        if (raw == null) return "";
        return raw.replace('\n', ' ').replace('\r', ' ').trim();
    }
}
