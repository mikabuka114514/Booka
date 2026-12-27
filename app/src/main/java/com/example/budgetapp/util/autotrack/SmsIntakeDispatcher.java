package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.automation.AutoAccountingEngine;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 短信通道共用的解析、自动记账与核对分发链路。
 *
 * <p>银行短信广播（{@code SmsBillReceiver}）与剪贴板短信（{@link ClipboardSmsIntake}）
 * 共用同一套 {@link SmsBillParser} + {@link AutoAccountingEngine} 实时确认流程，
 * 避免两条入口的行为与核对方式分叉。</p>
 */
public final class SmsIntakeDispatcher {

    private static final String TAG = "SmsIntakeDispatcher";
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public interface Completion {
        void onComplete();
    }

    private SmsIntakeDispatcher() {
    }

    /**
     * 在后台线程解析短信文本并提交自动记账；完成时回调 {@code completion}（可为 null）。
     */
    public static void submitAsync(final Context context,
                                   final String rawText,
                                   final String sourceName,
                                   final String logPrefix,
                                   final Completion completion) {
        submitAsync(context, rawText, sourceName, logPrefix, true, completion);
    }

    /**
     * @param logParseFailure 未命中规则/过滤时是否写运行日志；剪贴板任意文本会频繁进入，
     *                        传 false 避免把普通复制文本刷进诊断日志
     */
    public static void submitAsync(final Context context,
                                   final String rawText,
                                   final String sourceName,
                                   final String logPrefix,
                                   final boolean logParseFailure,
                                   final Completion completion) {
        if (context == null || rawText == null || rawText.trim().isEmpty()) {
            finish(completion);
            return;
        }
        final Context appContext = context.getApplicationContext();
        final String body = rawText.trim();
        final String label = (logPrefix == null || logPrefix.isEmpty()) ? "短信" : logPrefix;
        final String resolvedSourceName = (sourceName == null || sourceName.isEmpty())
                ? "银行短信" : sourceName;
        final AtomicBoolean completed = new AtomicBoolean(false);
        final Completion onceCompletion = () -> {
            if (completed.compareAndSet(false, true)) {
                finish(completion);
            }
        };

        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                if (SmsBillParser.isFiltered(appContext, body)) {
                    if (logParseFailure) {
                        log(appContext, label + "命中过滤关键字，已跳过");
                    }
                    onceCompletion.onComplete();
                    return;
                }
                NormalizedTransaction normalized = SmsBillParser.parseNormalized(appContext, body);
                if (normalized == null) {
                    if (logParseFailure) {
                        log(appContext, label + "解析失败，金额或方向未识别");
                    }
                    onceCompletion.onComplete();
                    return;
                }

                AutoAccountingEngine.Request req = new AutoAccountingEngine.Request();
                req.sourceKind = AutoAccountingEngine.SOURCE_SMS;
                req.sourceName = resolvedSourceName;
                req.packageName = "sms";
                req.appName = "短信";
                req.rawText = body;
                req.normalizedTransaction = normalized;
                req.realtime = true;
                req.receivedAt = System.currentTimeMillis();
                AutoAccountingEngine.processAsync(appContext, req, results -> {
                    try {
                        deliverResults(appContext, label, normalized, results);
                    } finally {
                        onceCompletion.onComplete();
                    }
                });
            } catch (Throwable t) {
                Log.w(TAG, label + " background parse failed", t);
                onceCompletion.onComplete();
            }
        });
    }

    private static void deliverResults(Context appContext,
                                       String label,
                                       NormalizedTransaction normalized,
                                       java.util.List<AutoAccountingEngine.Result> results) {
        if (results == null) return;
        for (AutoAccountingEngine.Result r : results) {
            if (r == null) continue;
            log(appContext, label + "自动引擎：" + r.action + " / " + r.reason
                    + ("AUTO_POSTED".equals(r.action) ? " / " + r.category : ""));
            final AutoTrackConfirmItem confirmItem = r.confirmItem;
            if (confirmItem != null) {
                final int deliveryMode = SmsBillParser.getDeliveryMode(appContext);
                boolean notificationPosted = false;
                if (SmsBillParser.isNotificationDelivery(deliveryMode)) {
                    notificationPosted = SmsBookkeepingNotifier
                            .postPendingConfirm(appContext, confirmItem, deliveryMode);
                    if (notificationPosted) {
                        log(appContext, label + "已推送" + deliveryModeLabel(deliveryMode)
                                + "待核对："
                                + String.format(Locale.CHINA, "%.2f", confirmItem.amount));
                    }
                }
                if (!notificationPosted) {
                    // 选择了「直接弹窗核对」，或通知不可用（无权限/实况不支持）时退回直接弹窗
                    MAIN_HANDLER.post(
                            () -> SelectToSpeakService.openConfirmPopup(appContext, confirmItem));
                }
            } else if ("DUPLICATE".equals(r.action)) {
                String summary = duplicateSummary(normalized);
                boolean posted = SmsBookkeepingNotifier.postAlreadyBooked(appContext, summary);
                log(appContext, label + "对应账单已入账，已提示「该笔已记账」"
                        + (posted ? "" : "（通知不可用）"));
            }
        }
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
            if (normalized.merchant.shortName != null
                    && !normalized.merchant.shortName.trim().isEmpty()) {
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

    private static void finish(Completion completion) {
        if (completion == null) return;
        try {
            completion.onComplete();
        } catch (Throwable ignored) {
        }
    }

    private static void log(Context ctx, String msg) {
        try {
            if (AutoTrackLogManager.isLogEnabled(ctx)) {
                AutoTrackLogManager.addLog("sms", msg);
            }
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }
}
