package com.example.budgetapp.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.util.Log;

import com.example.budgetapp.util.autotrack.SmsBillParser;
import com.example.budgetapp.util.autotrack.SmsIntakeDispatcher;

/**
 * 银行短信自动记账接收器。
 *
 * <p>规则依据：附件2 base2_report.md R9（SMS_RECEIVED 广播，本地按银行短信规则识别，
 * 符合才整理并通知）、R26（机型权限适配）。规则数据来自 {@code assets/sms_rules.json}
 * （921 条，877 解析 + 44 过滤）。</p>
 *
 * <p>处理链路与无障碍通道保持一致：解析 → 决策（分类/账户映射）→ 重复账单检查 → 落库。</p>
 *
 * <p>与既有功能的关系：本接收器为新增通道，默认关闭，
 * 需用户在设置中开启并授予 READ_SMS/RECEIVE_SMS 权限后才会生效；
 * 不改变现有无障碍自动记账的任何行为。</p>
 */
public class SmsBillReceiver extends BroadcastReceiver {

    private static final String TAG = "SmsBillReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!SmsBillParser.isEnabled(context)) return;
        if (!"android.provider.Telephony.SMS_RECEIVED".equals(intent.getAction())) return;

        final String body = extractBody(intent);
        if (body == null || body.isEmpty()) return;

        // 立刻转交后台线程做单次规则解析，避免在主线程同步扫描两遍 921 条规则
        final Context appContext = context.getApplicationContext();
        final PendingResult pending = goAsync();
        SmsIntakeDispatcher.submitAsync(appContext, body, "银行短信", "短信", () -> {
            try {
                pending.finish();
            } catch (Throwable ignored) {
            }
        });
    }

    /** 从短信广播中拼接正文（支持多段长短信）。 */
    private String extractBody(Intent intent) {
        try {
            Bundle bundle = intent.getExtras();
            if (bundle == null) return null;
            Object[] pdus = (Object[]) bundle.get("pdus");
            if (pdus == null || pdus.length == 0) return null;

            StringBuilder sb = new StringBuilder();
            String format = bundle.getString("format");
            for (Object pdu : pdus) {
                SmsMessage msg = format != null
                        ? SmsMessage.createFromPdu((byte[]) pdu, format)
                        : SmsMessage.createFromPdu((byte[]) pdu);
                if (msg == null) continue;
                String body = msg.getMessageBody();
                if (body != null) sb.append(body);
            }
            return sb.toString();
        } catch (Exception e) {
            Log.e(TAG, "extract sms body failed", e);
            return null;
        }
    }
}
