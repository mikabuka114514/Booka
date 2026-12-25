package com.example.budgetapp.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.util.Log;

import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.autotrack.SmsBillParser;
import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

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

    /** 重复账单判定用的持久化存储（进程可能被回收，不能只用静态字段）。 */
    private static final String PREF_DEDUP = "sms_bill_dedup_prefs";
    private static final String KEY_LAST_AMOUNT = "last_amount";
    private static final String KEY_LAST_TIME = "last_time";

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
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                if (SmsBillParser.isFiltered(appContext, body)) {
                    log(appContext, "短信命中过滤关键字，已跳过");
                    return;
                }
                NormalizedTransaction normalized = SmsBillParser.parseNormalized(appContext, body);
                if (normalized == null) {
                    log(appContext, "短信解析失败，金额或方向未识别");
                    return;
                }

                // 银行短信与读屏/截图共用本地分类与置信度门控，识别完成后弹确认窗，由用户确认是否入账。
                com.example.budgetapp.automation.AutoAccountingEngine.Request req =
                        new com.example.budgetapp.automation.AutoAccountingEngine.Request();
                req.sourceKind = com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_SMS;
                req.sourceName = "银行短信";
                req.packageName = "sms";
                req.appName = "短信";
                req.rawText = body;
                req.normalizedTransaction = normalized;
                req.realtime = true;
                req.receivedAt = System.currentTimeMillis();
                com.example.budgetapp.automation.AutoAccountingEngine.processAsync(appContext, req, results -> {
                    try {
                        if (results != null) {
                            for (com.example.budgetapp.automation.AutoAccountingEngine.Result r : results) {
                                if (r == null) continue;
                                log(appContext, "短信自动引擎：" + r.action + " / " + r.reason
                                        + ("AUTO_POSTED".equals(r.action) ? " / " + r.category : ""));
                                final com.example.budgetapp.util.autotrack.AutoTrackConfirmItem confirmItem = r.confirmItem;
                                if (confirmItem != null) {
                                    new android.os.Handler(android.os.Looper.getMainLooper()).post(
                                            () -> com.google.android.accessibility.selecttospeak.SelectToSpeakService
                                                    .openConfirmPopup(appContext, confirmItem));
                                }
                            }
                        }
                    } finally {
                        try { pending.finish(); } catch (Throwable ignored) {}
                    }
                });
            } catch (Throwable t) {
                Log.w(TAG, "SmsBillReceiver background parse failed", t);
                try { pending.finish(); } catch (Throwable ignored) {}
            }
        });
    }

    private static String typeLabel(int type) {
        switch (type) {
            case 1:
                return "收入";
            case 2:
                return "转账";
            default:
                return "支出";
        }
    }

    private static String amountLabel(double amount) {
        return String.format(java.util.Locale.ROOT, "%.2f", amount);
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

    private void log(Context ctx, String msg) {
        try {
            if (AutoTrackLogManager.isLogEnabled(ctx)) {
                AutoTrackLogManager.addLog("sms", msg);
            }
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }
}
