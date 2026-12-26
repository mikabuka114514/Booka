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
                                    final int deliveryMode = SmsBillParser.getDeliveryMode(appContext);
                                    boolean notificationPosted = false;
                                    if (SmsBillParser.isNotificationDelivery(deliveryMode)) {
                                        notificationPosted = com.example.budgetapp.util.autotrack.SmsBookkeepingNotifier
                                                .postPendingConfirm(appContext, confirmItem, deliveryMode);
                                        if (notificationPosted) {
                                            log(appContext, "短信已推送"
                                                    + deliveryModeLabel(deliveryMode) + "待核对："
                                                    + String.format(java.util.Locale.CHINA, "%.2f", confirmItem.amount));
                                        }
                                    }
                                    if (!notificationPosted) {
                                        // 选择了「直接弹窗核对」，或通知不可用（无权限/实况不支持）时退回直接弹窗
                                        new android.os.Handler(android.os.Looper.getMainLooper()).post(
                                                () -> com.google.android.accessibility.selecttospeak.SelectToSpeakService
                                                        .openConfirmPopup(appContext, confirmItem));
                                    }
                                } else if ("DUPLICATE".equals(r.action)) {
                                    String summary = duplicateSummary(normalized);
                                    boolean posted = com.example.budgetapp.util.autotrack.SmsBookkeepingNotifier
                                            .postAlreadyBooked(appContext, summary);
                                    log(appContext, "短信对应账单已入账，已提示「该笔已记账」"
                                            + (posted ? "" : "（通知不可用）"));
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

    /** 已入账重复提示的摘要：金额 + 商户/摘要。 */
    private static String duplicateSummary(NormalizedTransaction normalized) {
        if (normalized == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            NormalizedTransaction.Money money = normalized.suggestedSettlementAmount();
            if (money != null) {
                sb.append("¥").append(money.toMajorString());
            }
        } catch (Throwable ignored) {
        }
        String merchant = "";
        if (normalized.merchant != null) {
            if (normalized.merchant.shortName != null && !normalized.merchant.shortName.trim().isEmpty()) {
                merchant = normalized.merchant.shortName.trim();
            } else if (normalized.merchant.displayName != null
                    && !normalized.merchant.displayName.trim().isEmpty()) {
                merchant = normalized.merchant.displayName.trim();
            } else if (normalized.merchant.raw != null) {
                merchant = normalized.merchant.raw.trim();
            }
        }
        if (!merchant.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(merchant);
        }
        return sb.toString();
    }

    /** 短信核对方式的日志文案。 */
    private static String deliveryModeLabel(int mode) {
        switch (SmsBillParser.normalizeDeliveryMode(mode)) {
            case SmsBillParser.DELIVERY_HEADS_UP:
                return "弹出式通知";
            case SmsBillParser.DELIVERY_LIVE:
                return "实况通知";
            case SmsBillParser.DELIVERY_POPUP:
                return "弹窗";
            default:
                return "通知栏";
        }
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
