package com.example.budgetapp.service;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import com.example.budgetapp.automation.AutoAccountingEngine;
import com.example.budgetapp.recognition.RecognitionRulePack;
import com.example.budgetapp.ui.AutoTrackConfirmState;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.autotrack.AutoTrackConfirmItem;
import com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter;
import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.example.budgetapp.util.autotrack.TransactionAmountResolver;
import com.example.budgetapp.util.autotrack.TransactionStatusResolver;
import com.example.budgetapp.util.autotrack.LabelValueExtractor;
import com.example.budgetapp.util.autotrack.MerchantRules;
import com.example.budgetapp.util.autotrack.MerchantNameFilter;
import com.example.budgetapp.util.autotrack.NotificationPaymentRules;
import com.example.budgetapp.util.autotrack.PaymentSourceAppTracker;
import com.example.budgetapp.util.autotrack.BankAppCatalog;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 支付/到账通知监听服务：实现“支付后 1–2 秒内触发记账确认”。
 *
 * <p>仅监听白名单支付/电商应用的单条通知（title + text），避免把整栏
 * {@code com.android.systemui} 文本送给云端 AI 造成超时、限流或误拒。</p>
 */
public class PaymentNotificationListenerService extends NotificationListenerService {

    private static final String TAG = "PaymentNotifyListener";

    /** 仅吸收同一条系统通知实例的极短重复回调（2 秒）；不同新通知按 sbn.getKey() 区分，不再用 60 秒文案键吞单。 */
    private static final long DEDUP_WINDOW_MS = 2_000L;
    private static final int MAX_DEDUP_ENTRIES = 64;

    private static final Set<String> ALLOWED_PACKAGES;
    static {
        Set<String> packages = new LinkedHashSet<>(Arrays.asList(
                RecognitionRulePack.PKG_ALIPAY,
                RecognitionRulePack.PKG_WECHAT,
                RecognitionRulePack.PKG_IDLEFISH,
                RecognitionRulePack.PKG_UNIONPAY,
                com.example.budgetapp.util.autotrack.ChannelRegistry.PKG_UNIONPAY_TSM,
                RecognitionRulePack.PKG_JD,
                RecognitionRulePack.PKG_PINDUODUO,
                RecognitionRulePack.PKG_DOUYIN,
                RecognitionRulePack.PKG_TAOBAO,
                RecognitionRulePack.PKG_MEITUAN,
                RecognitionRulePack.PKG_MEITUAN_WAIMAI,
                RecognitionRulePack.PKG_DOUSHENGSHENG,
                RecognitionRulePack.PKG_ELEME,
                RecognitionRulePack.PKG_DIGITAL_RMB
        ));
        // 复用应用内官方银行包名目录，覆盖国有行、股份制银行和已收录城商行通知。
        packages.addAll(BankAppCatalog.all().keySet());
        ALLOWED_PACKAGES = Collections.unmodifiableSet(packages);
    }

    private static final ScheduledExecutorService DELAYED_NOTIFY_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "booka-notify-delay");
                t.setDaemon(true);
                return t;
            });

    private final Map<String, Long> recentMap = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_DEDUP_ENTRIES;
                }
            }
    );

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        boolean a11yEnabled = new com.example.budgetapp.util.AssistantConfig(this).isEnabled();
        boolean gleanerEnabled = com.example.budgetapp.xiaoai.XiaoAiHookConfig.isColorOsGleanerEnabled(this);
        boolean xiaoAiEnabled = com.example.budgetapp.xiaoai.XiaoAiHookConfig.isEnabled(this)
                && com.example.budgetapp.xiaoai.XiaoAiHookConfig.isAutoBookkeepingEnabled(this);
        if (!a11yEnabled && !gleanerEnabled && !xiaoAiEnabled) return;
        final String pkg = sbn.getPackageName();
        if (pkg == null || !ALLOWED_PACKAGES.contains(pkg)) return;

        Notification notification = sbn.getNotification();
        if (notification == null || notification.extras == null) return;
        Bundle extras = notification.extras;

        String title = safeString(extras.getCharSequence(Notification.EXTRA_TITLE));
        String text = safeString(extras.getCharSequence(Notification.EXTRA_TEXT));
        String bigText = safeString(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        String body = !bigText.isEmpty() ? bigText : text;
        if (title.isEmpty() && body.isEmpty()) return;

        String combined = (title + "\n" + body).trim();
        if (combined.length() < 4) return;
        // 余额宝内部转入/转出、余额充值、实时提现等资金搬砖噪音直接跳过
        if (NotificationPaymentRules.isInternalBalanceTransfer(combined)) return;

        // 本地规则快速过滤：仅处理包含明确收支/到账语义的通知
        int direction = detectDirection(pkg, combined);
        if (direction < 0) {
            direction = NotificationPaymentRules.detectDirection(pkg, title, body);
        }
        if (direction < 0) return;

        List<String> notificationLines = new ArrayList<>();
        for (String line : combined.split("\\r?\\n")) {
            if (line != null && !line.trim().isEmpty()) notificationLines.add(line.trim());
        }
        NormalizedTransaction.Status status =
                TransactionStatusResolver.resolve(notificationLines.toArray(new String[0]));
        if (status == NormalizedTransaction.Status.PENDING
                || status == NormalizedTransaction.Status.PROCESSING
                || status == NormalizedTransaction.Status.FAILED
                || status == NormalizedTransaction.Status.CANCELLED
                || status == NormalizedTransaction.Status.REFUND_PENDING) {
            return;
        }
        boolean refundSuccess = status == NormalizedTransaction.Status.REFUND_SUCCESS;
        // Some bank/wallet notifications contain a labelled settlement amount and a clear
        // direction but omit a terminal-success phrase. Keep those as explicitly unverified
        // candidates for user review; never upgrade UNKNOWN to SUCCESS here.
        boolean statusNeedsReview = status == NormalizedTransaction.Status.UNKNOWN;

        NormalizedTransaction.Direction txDirection = refundSuccess || direction == 1
                ? NormalizedTransaction.Direction.INCOME
                : NormalizedTransaction.Direction.EXPENSE;
        NormalizedTransaction.AmountBreakdown amounts = TransactionAmountResolver.resolve(
                notificationLines, status, txDirection, "CNY", "payment_notification");
        if (amounts.conflict) return;
        NormalizedTransaction.Money resolvedAmount = refundSuccess
                ? amounts.refund
                : (direction == 1 ? amounts.actualReceived : amounts.actualPaid);
        double amount;
        if (resolvedAmount != null && resolvedAmount.getMinorUnits() > 0L) {
            amount = Double.parseDouble(resolvedAmount.toMajorString());
        } else {
            amount = NotificationPaymentRules.extractAmount(pkg, title, body);
            if (amount <= 0d) return;
        }

        long now = System.currentTimeMillis();
        // 优先使用系统通知实例唯一 key：新来的一条同额同文案通知 key 不同，不会被误吞；
        // 同一条通知的重复 post 回调 key 相同，仅在 3 秒短窗内合并。
        String notificationKey = sbn.getKey();
        String sig = notificationKey != null && !notificationKey.isEmpty()
                ? "nk|" + notificationKey
                : "txt|" + pkg + "|" + title + "|" + body;
        if (isDuplicate(sig, now)) return;

        Context ctx = getApplicationContext();
        log(ctx, pkg, "通知监听命中：" + (refundSuccess ? "退款" : (direction == 1 ? "收入" : "支出"))
                + " ¥" + amount + (statusNeedsReview ? "（状态未知，待人工核实）" : ""));

        int txType = refundSuccess ? 1 : direction;
        String bankName = BankAppCatalog.displayName(pkg);
        String merchant = extractMerchant(notificationLines, bankName);
        if (merchant.isEmpty()) {
            merchant = NotificationPaymentRules.extractMerchant(pkg, title, body);
        }
        String productTitle = LabelValueExtractor.extractProductTitle(notificationLines);
        String categoryHint = "";
        boolean usedGenericSourceFallback = false;
        boolean isAlipayOrUnionPay = RecognitionRulePack.PKG_ALIPAY.equals(pkg)
                || RecognitionRulePack.PKG_UNIONPAY.equals(pkg)
                || com.example.budgetapp.util.autotrack.ChannelRegistry.PKG_UNIONPAY_TSM.equals(pkg);
        if (merchant.isEmpty() && txType == 0 && isAlipayOrUnionPay) {
            usedGenericSourceFallback = true;
            String actualChannel = PaymentSourceAppTracker.channelFromPackage(pkg);
            PaymentSourceAppTracker.SourceAttribution src =
                    PaymentSourceAppTracker.resolveRecentSourceForChannel(actualChannel, now);
            if (src != null) {
                merchant = src.fallbackRecipient;
                categoryHint = src.category;
                if (productTitle.isEmpty()) {
                    if (!src.productName.isEmpty() && !src.skuName.isEmpty()) {
                        productTitle = src.productName + " " + src.skuName;
                    } else if (!src.productName.isEmpty()) {
                        productTitle = src.productName;
                    } else if (!src.skuName.isEmpty()) {
                        productTitle = src.skuName;
                    }
                }
            }
        }
        if (categoryHint.isEmpty()) {
            if (NotificationPaymentRules.shouldClassifyAsTransfer(
                    matchedStateForHint(refundSuccess, statusNeedsReview, direction),
                    merchant,
                    productTitle,
                    "")
                    || NotificationPaymentRules.isWechatRedPacketOrGroupCollect(combined)) {
                categoryHint = "转账";
            }
        }
        String acquirerName = LabelValueExtractor.extractAcquirerName(notificationLines);
        String sourceInstitutionName = bankName == null ? "" : bankName;
        String account = LabelValueExtractor.extractPaymentInstrument(notificationLines);
        if (account.isEmpty()) {
            account = NotificationPaymentRules.extractPaymentMethod(pkg, title, body);
        }
        long[] parsedTime = com.example.budgetapp.util.autotrack.TimeRules
                .parseBillTimeWithPrecision(notificationLines, now);
        if (parsedTime[1] == com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE) {
            long fallbackTime = NotificationPaymentRules.extractTimeMs(pkg, title, body, now);
            if (fallbackTime > 0L) {
                parsedTime = new long[]{fallbackTime, com.example.budgetapp.util.autotrack.TimeRules.PRECISION_MINUTE};
            }
        }
        String matchedState = refundSuccess
                ? "退款成功"
                : (statusNeedsReview ? "" : (direction == 1 ? "通知到账/收款成功" : "通知支付成功"));

        AutoAccountingEngine.Request req = new AutoAccountingEngine.Request();
        req.sourceKind = "NOTIFICATION";
        req.sourceName = appLabel(pkg);
        req.packageName = pkg;
        req.appName = appLabel(pkg);
        req.rawText = combined;
        if (!categoryHint.isEmpty()) {
            req.fixedCategoryHint = categoryHint;
            req.fixedCategorySource = usedGenericSourceFallback ? "来源应用归因" : "规则分类";
        }
        req.normalizedTransaction = NormalizedTransactionAdapter.fromRecognizedFields(
                amount,
                txType,
                merchant,
                productTitle,
                parsedTime[0],
                (int) parsedTime[1],
                combined,
                req.sourceKind,
                req.packageName,
                req.sourceName,
                now,
                "",
                "",
                account,
                acquirerName,
                sourceInstitutionName,
                matchedState);
        req.realtime = true;
        req.receivedAt = now;

        final boolean isBankPkg = BankAppCatalog.isBankApp(pkg);
        final boolean deferForPrimary = usedGenericSourceFallback
                || ((gleanerEnabled || xiaoAiEnabled) && !isBankPkg);
        final double checkAmount = amount;
        final int checkTxType = txType;
        final boolean isRefundNotify = refundSuccess;
        final String notifyCombined = combined;
        Runnable dispatch = () -> {
            long checkNow = System.currentTimeMillis();
            if (shouldSkipByCoordination(ctx, pkg, isBankPkg, notifyCombined,
                    checkAmount, checkTxType, deferForPrimary, checkNow, false)) {
                return;
            }
            AutoAccountingEngine.processAsync(ctx, req, results -> {
                if (results == null) return;
                for (AutoAccountingEngine.Result r : results) {
                    if (r == null) continue;
                    final AutoTrackConfirmItem confirmItem = r.confirmItem;
                    if (confirmItem != null) {
                        if (statusNeedsReview) {
                            confirmItem.requiresAmountReview = true;
                            confirmItem.amountReviewWarning =
                                    "通知中没有明确的交易成功状态，但方向与结算金额已通过校验。请确认该笔交易确实已完成后再保存。";
                        }
                        new Handler(Looper.getMainLooper()).post(() -> {
                            long postNow = System.currentTimeMillis();
                            if (shouldSkipByCoordination(ctx, pkg, isBankPkg, notifyCombined,
                                    checkAmount, checkTxType, deferForPrimary, postNow, true)) {
                                return;
                            }
                            NotificationPaymentRules.recordChannelNotificationConfirm(
                                    pkg, checkAmount, checkTxType, isRefundNotify, postNow);
                            SelectToSpeakService.openConfirmPopup(ctx, confirmItem);
                        });
                    }
                }
            });
        };
        if (deferForPrimary) {
            DELAYED_NOTIFY_EXECUTOR.schedule(dispatch, NotificationPaymentRules.DELAY_WAIT_MS, TimeUnit.MILLISECONDS);
        } else {
            dispatch.run();
        }
    }

    private static boolean shouldSkipByCoordination(Context ctx,
                                                    String pkg,
                                                    boolean isBankPkg,
                                                    String notifyCombined,
                                                    double checkAmount,
                                                    int checkTxType,
                                                    boolean deferForPrimary,
                                                    long nowMs,
                                                    boolean beforePopup) {
        String phase = beforePopup ? " (pre-popup)" : "";
        if (!isBankPkg) {
            NotificationPaymentRules.CoordinationHit hit =
                    NotificationPaymentRules.matchRecentNonNotificationConfirm(
                            pkg, checkAmount, checkTxType, nowMs);
            if (hit != null) {
                long ageMs = nowMs - hit.seenMs;
                android.util.Log.i(TAG, "skip notification via coord" + phase + ": notifyPkg=" + pkg
                        + ", originPkg=" + hit.originPackage
                        + ", crossChannel=" + hit.viaChannel
                        + ", deferred=" + deferForPrimary
                        + ", txType=" + checkTxType
                        + ", ageMs=" + ageMs);
                log(ctx, pkg, hit.viaChannel
                        ? "通知跨通道协同跳过" + phase + "：来源 " + hit.originPackage + " 已受理同通道同额确认"
                        : "通知协同跳过" + phase + "：主模式已弹出同通道同额确认窗");
                return true;
            }
            return false;
        }
        NotificationPaymentRules.CoordinationHit bankHit =
                NotificationPaymentRules.matchRecentChannelNotificationForBank(
                        notifyCombined, checkAmount, checkTxType, nowMs);
        if (bankHit != null) {
            long ageMs = nowMs - bankHit.seenMs;
            android.util.Log.i(TAG, "skip bank notification via wallet coord" + phase + ": notifyPkg=" + pkg
                    + ", originPkg=" + bankHit.originPackage
                    + ", txType=" + checkTxType
                    + ", ageMs=" + ageMs);
            log(ctx, pkg, "银行通知跨渠道协同跳过" + phase + "：来源 " + bankHit.originPackage + " 刚已通知同额交易");
            return true;
        }
        return false;
    }

    private static String matchedStateForHint(boolean refundSuccess, boolean statusNeedsReview, int direction) {
        if (refundSuccess) return "退款成功";
        if (statusNeedsReview) return "";
        return direction == 1 ? "通知到账/收款成功" : "通知支付成功";
    }

    private boolean isDuplicate(String sig, long now) {
        synchronized (recentMap) {
            Long last = recentMap.get(sig);
            if (last != null && now - last < DEDUP_WINDOW_MS) {
                return true;
            }
            recentMap.put(sig, now);
            return false;
        }
    }

    /** 基于本地强触发词判定收支方向；返回 0=支出，1=收入，-1=非账单/未知。 */
    private static int detectDirection(String pkg, String text) {
        if (text.contains("退款成功") || text.contains("退款到账")
                || text.contains("钱款已退回") || text.contains("已退款")) {
            return 1;
        }
        if ((text.contains("杭州闲鱼信息技术有限公司") || text.contains("闲鱼"))
                && (text.contains("到账") || text.contains("转账") || text.contains("收款"))) {
            return 1;
        }
        Set<String> incomeTriggers = RecognitionRulePack.getDefaultTriggers(pkg, 1);
        for (String kw : incomeTriggers) {
            if (text.contains(kw)) return 1;
        }
        if (RecognitionRulePack.looksLikeStrongIncome(text)) return 1;

        Set<String> expenseTriggers = RecognitionRulePack.getDefaultTriggers(pkg, 0);
        for (String kw : expenseTriggers) {
            if (text.contains(kw)) return 0;
        }

        if (BankAppCatalog.isBankApp(pkg)) {
            String[] bankIncome = {
                    "到账", "入账", "转入", "收款", "收入", "存入",
                    "工资入账", "利息入账", "退款到账", "资金转入"
            };
            for (String kw : bankIncome) if (text.contains(kw)) return 1;

            String[] bankExpense = {
                    "消费", "扣款", "支出", "支付", "付款", "转出",
                    "提现", "缴费", "还款", "扣费"
            };
            for (String kw : bankExpense) if (text.contains(kw)) return 0;
        }
        return -1;
    }

    private static String extractMerchant(List<String> lines, String sourceInstitution) {
        String merchant = LabelValueExtractor.extractMerchantIdentity(lines);
        if (merchant.isEmpty()) merchant = LabelValueExtractor.extractStoreName(lines);
        String product = LabelValueExtractor.extractProductTitle(lines);
        String acquirer = LabelValueExtractor.extractAcquirerName(lines);
        String instrument = LabelValueExtractor.extractPaymentInstrument(lines);
        if (merchant.isEmpty()) {
            merchant = MerchantRules.extractFromLines(lines);
            if (sameAuxiliaryField(merchant, product)
                    || sameAuxiliaryField(merchant, acquirer)
                    || sameAuxiliaryField(merchant, instrument)
                    || sameAuxiliaryField(merchant, sourceInstitution)
                    || MerchantNameFilter.isChannelName(merchant)) {
                merchant = "";
            }
        }
        return MerchantNameFilter.sanitize(merchant);
    }

    private static boolean sameAuxiliaryField(String candidate, String auxiliary) {
        if (candidate == null || auxiliary == null) return false;
        String a = candidate.trim().replaceAll("\\s+", "");
        String b = auxiliary.trim().replaceAll("\\s+", "");
        return !a.isEmpty() && a.equalsIgnoreCase(b);
    }

    private static String appLabel(String pkg) {
        if (RecognitionRulePack.PKG_ALIPAY.equals(pkg)) return "支付宝";
        if (RecognitionRulePack.PKG_WECHAT.equals(pkg)) return "微信";
        if (RecognitionRulePack.PKG_IDLEFISH.equals(pkg)) return "闲鱼";
        if (RecognitionRulePack.PKG_UNIONPAY.equals(pkg)
                || com.example.budgetapp.util.autotrack.ChannelRegistry.PKG_UNIONPAY_TSM.equals(pkg)) return "云闪付";
        String bankName = BankAppCatalog.displayName(pkg);
        return bankName == null ? pkg : bankName;
    }

    private static String safeString(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static void log(Context ctx, String pkg, String msg) {
        try {
            if (AutoTrackLogManager.isLogEnabled(ctx)) {
                AutoTrackLogManager.addLog(pkg, msg);
            }
        } catch (Throwable ignored) {
        }
    }
}
