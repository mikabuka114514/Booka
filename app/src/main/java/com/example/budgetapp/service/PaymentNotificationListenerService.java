package com.example.budgetapp.service;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import com.example.budgetapp.automation.AutoAccountingEngine;
import com.example.budgetapp.recognition.RecognitionRulePack;
import com.example.budgetapp.ui.AutoTrackConfirmState;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.autotrack.AutoTrackConfirmItem;
import com.example.budgetapp.util.autotrack.ParsedBill;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 支付/到账通知监听服务：实现“支付后 1–2 秒内触发记账确认”。
 *
 * <p>仅监听白名单支付/电商应用的单条通知（title + text），避免把整栏
 * {@code com.android.systemui} 文本送给云端 AI 造成超时、限流或误拒。</p>
 */
public class PaymentNotificationListenerService extends NotificationListenerService {

    private static final long DEDUP_WINDOW_MS = 60_000L;
    private static final int MAX_DEDUP_ENTRIES = 64;

    private static final Set<String> ALLOWED_PACKAGES = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList(
                    RecognitionRulePack.PKG_ALIPAY,
                    RecognitionRulePack.PKG_WECHAT,
                    RecognitionRulePack.PKG_IDLEFISH,
                    RecognitionRulePack.PKG_UNIONPAY
            ))
    );

    // 1. 明确带货币符号或“元”单位的金额
    private static final Pattern EXPLICIT_AMOUNT_PATTERN = Pattern.compile(
            "(?:[¥￥]|RMB|人民币)\\s*([0-9]{1,3}(?:[,，][0-9]{3})+|[0-9]+)(?:\\.([0-9]{1,2}))?"
                    + "|([0-9]{1,3}(?:[,，][0-9]{3})+|[0-9]+)(?:\\.([0-9]{1,2}))?\\s*元"
    );

    // 2. 兜底：无符号/单位时仅接受带小数的数字，避免把“1笔钱”“2条消息”等计数词误当成金额
    private static final Pattern DECIMAL_AMOUNT_PATTERN = Pattern.compile(
            "(?<![0-9])([0-9]{1,3}(?:[,，][0-9]{3})+|[0-9]+)\\.([0-9]{1,2})(?![0-9])"
    );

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

        // 本地规则快速过滤：仅处理包含明确收支/到账语义的通知
        int direction = detectDirection(pkg, combined);
        if (direction < 0) return;

        double amount = extractAmount(combined);
        if (amount <= 0d) return;

        long now = System.currentTimeMillis();
        String sig = pkg + "|" + title + "|" + body;
        if (isDuplicate(sig, now)) return;

        Context ctx = getApplicationContext();
        log(ctx, pkg, "通知监听命中：" + (direction == 1 ? "收入" : "支出") + " ¥" + amount);

        ParsedBill bill = new ParsedBill();
        bill.amount = amount;
        bill.type = direction;
        bill.merchant = extractMerchant(title, body);
        bill.rawText = combined;
        bill.time = now;
        bill.matchedState = direction == 1 ? "通知到账/收款" : "通知支付成功";

        AutoAccountingEngine.Request req = new AutoAccountingEngine.Request();
        req.sourceKind = "NOTIFICATION";
        req.sourceName = appLabel(pkg);
        req.packageName = pkg;
        req.appName = appLabel(pkg);
        req.rawText = combined;
        req.parsedBill = bill;
        req.realtime = true;
        req.receivedAt = now;

        AutoAccountingEngine.processAsync(ctx, req, results -> {
            if (results == null) return;
            for (AutoAccountingEngine.Result r : results) {
                if (r == null) continue;
                final AutoTrackConfirmItem confirmItem = r.confirmItem;
                if (confirmItem != null) {
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (!AutoTrackConfirmState.getInstance().active) {
                            SelectToSpeakService.openConfirmPopup(ctx, confirmItem);
                        }
                    });
                }
            }
        });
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
        if (text.contains("杭州闲鱼信息技术有限公司") || text.contains("闲鱼")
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
        return -1;
    }

    private static double extractAmount(String text) {
        Matcher explicit = EXPLICIT_AMOUNT_PATTERN.matcher(text);
        while (explicit.find()) {
            String intPart = explicit.group(1) != null ? explicit.group(1) : explicit.group(3);
            String decPart = explicit.group(1) != null ? explicit.group(2) : explicit.group(4);
            double val = parseAmountParts(intPart, decPart);
            if (val > 0d) return val;
        }
        Matcher decimal = DECIMAL_AMOUNT_PATTERN.matcher(text);
        while (decimal.find()) {
            double val = parseAmountParts(decimal.group(1), decimal.group(2));
            if (val > 0d) return val;
        }
        return 0d;
    }

    private static double parseAmountParts(String intPart, String decPart) {
        if (intPart == null) return 0d;
        String cleanInt = intPart.replace(",", "").replace("，", "");
        String num = decPart == null ? cleanInt : (cleanInt + "." + decPart);
        try {
            double val = Double.parseDouble(num);
            if (val > 0d && val < 1_000_000d) return val;
        } catch (NumberFormatException ignored) {
        }
        return 0d;
    }

    private static String extractMerchant(String title, String body) {
        if (body.contains("杭州闲鱼信息技术有限公司")) {
            return "杭州闲鱼信息技术有限公司";
        }
        return TextUtils.isEmpty(title) ? "" : title.trim();
    }

    private static String appLabel(String pkg) {
        if (RecognitionRulePack.PKG_ALIPAY.equals(pkg)) return "支付宝";
        if (RecognitionRulePack.PKG_WECHAT.equals(pkg)) return "微信";
        if (RecognitionRulePack.PKG_IDLEFISH.equals(pkg)) return "闲鱼";
        if (RecognitionRulePack.PKG_UNIONPAY.equals(pkg)) return "云闪付";
        return pkg;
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
