package com.example.budgetapp.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.autotrack.AutoTrackConfirmItem;
import com.example.budgetapp.util.autotrack.SmsBookkeepingNotifier;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;
import com.google.gson.Gson;

/**
 * 银行短信记账通知栏的动作接收器：
 * - 点击「核对入账」/ 通知正文：取出 PendingIntent 自带的确认项，打开记账确认窗；
 * - 点击「忽略」：仅清除通知，不生成账单。
 */
public class SmsBillActionReceiver extends BroadcastReceiver {

    private static final String TAG = "SmsBillActionReceiver";
    private static final Gson GSON = new Gson();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        Context appContext = context.getApplicationContext();
        String action = intent.getAction();
        int notificationId = intent.getIntExtra(SmsBookkeepingNotifier.EXTRA_NOTIF_ID, -1);

        if (SmsBookkeepingNotifier.ACTION_SMS_IGNORE.equals(action)) {
            SmsBookkeepingNotifier.cancel(appContext, notificationId);
            log(appContext, "用户忽略待核对短信");
            return;
        }
        if (!SmsBookkeepingNotifier.ACTION_SMS_CONFIRM.equals(action)) return;

        SmsBookkeepingNotifier.cancel(appContext, notificationId);
        String json = intent.getStringExtra(SmsBookkeepingNotifier.EXTRA_ITEM_JSON);
        if (json == null || json.isEmpty()) return;
        AutoTrackConfirmItem item = null;
        try {
            item = GSON.fromJson(json, AutoTrackConfirmItem.class);
        } catch (Throwable t) {
            Log.w(TAG, "parse pending sms confirm item failed", t);
        }
        if (item == null || item.amount <= 0d) {
            log(appContext, "待核对短信内容已失效，已忽略");
            return;
        }
        SelectToSpeakService.openConfirmPopup(appContext, item);
    }

    private static void log(Context context, String message) {
        try {
            if (AutoTrackLogManager.isLogEnabled(context)) {
                AutoTrackLogManager.addLog("sms", message);
            }
        } catch (Throwable ignored) {
        }
    }
}
