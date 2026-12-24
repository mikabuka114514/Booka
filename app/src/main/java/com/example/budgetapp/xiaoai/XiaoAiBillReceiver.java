package com.example.budgetapp.xiaoai;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.util.AutoTrackLogManager;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 接收来自超级小爱 / 小米钱包 LSPosed Hook 转发的 AI 记账广播，统一转交自动记账引擎。
 */
public class XiaoAiBillReceiver extends BroadcastReceiver {
    private static final String TAG = "XiaoAiBillReceiver";
    private static final ExecutorService FALLBACK_AI_EXECUTOR = Executors.newSingleThreadExecutor();

    // 匹配超级小爱卡片标题，例如 "支出38元-餐饮"、"收入120.5元-工资"
    private static final Pattern TITLE_PATTERN = Pattern.compile("(支出|收入)\\s*([0-9]+(?:\\.[0-9]+)?)\\s*元?(?:\\s*[-—:：]\\s*(.+))?");

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (!XiaoAiHookConfig.ACTION_XIAOAI_BILL_BASIC.equals(action)
                && !XiaoAiHookConfig.ACTION_XIAOAI_BILL_DETAIL.equals(action)
                && !XiaoAiHookConfig.ACTION_XIAOAI_SCREENSHOT_FALLBACK.equals(action)) {
            return;
        }

        // 广播是 exported 的，必须校验 Hook 附带的跨进程令牌，拒绝任意第三方 App 伪造账单/截图广播
        if (!XiaoAiHookConfig.isValidBroadcastToken(context.getApplicationContext(),
                intent.getStringExtra(XiaoAiHookConfig.EXTRA_BROADCAST_TOKEN))) {
            Log.w(TAG, "Rejected XiaoAi broadcast without valid token, action=" + action);
            return;
        }

        if (!XiaoAiHookConfig.isEnabled(context)) {
            Log.d(TAG, "XiaoAi hijack disabled in settings, ignoring action=" + action);
            return;
        }
        boolean fromAutoBookkeeping = intent.getBooleanExtra(XiaoAiHookConfig.EXTRA_SOURCE_AUTO_BOOKKEEPING, false);
        if (fromAutoBookkeeping && !XiaoAiHookConfig.isAutoBookkeepingEnabled(context)) {
            Log.d(TAG, "XiaoAi auto-bookkeeping hijack disabled in settings, ignoring");
            return;
        }

        final Context appContext = context.getApplicationContext();
        final PendingResult pendingResult = goAsync();
        FALLBACK_AI_EXECUTOR.execute(() -> {
            try {
                submitViaAutoEngine(appContext, intent, action);
            } catch (Throwable t) {
                Log.e(TAG, "Failed to process XiaoAi broadcast via auto engine", t);
                logTrack(appContext, "小爱自动记账异常: " + t.getMessage());
            } finally {
                pendingResult.finish();
            }
        });
    }

    /**
     * 小爱/钱包所有广播统一转交 AutoAccountingEngine：不再在此类直接 insert/update 交易或余额，
     * 不再弹浮窗逼用户保存。基础卡片、详情、兜底截图都走同一套 AI 分类与置信度门控。
     */
    private void submitViaAutoEngine(Context context, Intent intent, String action) {
        com.example.budgetapp.automation.AutoAccountingEngine.Request req =
                new com.example.budgetapp.automation.AutoAccountingEngine.Request();
        req.sourceKind = com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_XIAOAI;
        req.realtime = true;
        req.receivedAt = System.currentTimeMillis();
        String billId = "";

        if (XiaoAiHookConfig.ACTION_XIAOAI_SCREENSHOT_FALLBACK.equals(action)) {
            if (!XiaoAiHookConfig.isFallbackAiEnabled(context)) return;
            String path = intent.getStringExtra(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH);
            if (TextUtils.isEmpty(path)) return;
            java.io.File file = new java.io.File(path);
            if (!file.exists()) return;
            try {
                req.imageBytes = readFileBytes(file);
                req.imageMime = "image/jpeg";
                req.photoPath = path;
                req.sourceName = "小爱截图兜底";
                req.appName = "小爱";
                if (req.imageBytes == null || req.imageBytes.length == 0) return;
            } catch (Throwable t) {
                Log.w(TAG, "read XiaoAi fallback screenshot failed", t);
                return;
            }
        } else if (XiaoAiHookConfig.ACTION_XIAOAI_BILL_BASIC.equals(action)) {
            String billIdVal = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
            billId = billIdVal == null ? "" : billIdVal.trim();
            String title = intent.getStringExtra(XiaoAiHookConfig.EXTRA_TITLE);
            String subTitle = intent.getStringExtra(XiaoAiHookConfig.EXTRA_SUB_TITLE);
            String appName = intent.getStringExtra(XiaoAiHookConfig.EXTRA_APP_NAME);
            String rawPayload = intent.getStringExtra(XiaoAiHookConfig.EXTRA_RAW_PAYLOAD);
            int fromApp = intent.getIntExtra("fromApp", 0);
            if (TextUtils.isEmpty(title)) return;
            Matcher matcher = TITLE_PATTERN.matcher(title.trim());
            if (!matcher.find()) return;
            int txType = "收入".equals(matcher.group(1)) ? 1 : 0;
            double amount;
            try { amount = Double.parseDouble(matcher.group(2)); } catch (Exception e) { return; }
            if (amount <= 0d) return;
            String rawCategory = matcher.group(3) == null ? "" : matcher.group(3).trim();
            long timestamp = parseSubTitleTime(subTitle);
            long now = System.currentTimeMillis();
            boolean subtitleHasTime = subTitle != null && subTitle.matches(".*\\d.*");
            String raw = (title + "\n" + (subTitle == null ? "" : subTitle) + "\n"
                    + (appName == null ? "" : appName) + (TextUtils.isEmpty(billId) ? "" : "\n订单号：" + billId)).trim();
            String channel = detectChannel(fromApp, appName, rawPayload, title);
            String pkg = channelToPackage(channel, fromApp);
            String accountHint = channelToDisplayName(channel);
            req.normalizedTransaction = com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                    .fromRecognizedFields(
                            amount,
                            txType,
                            "",
                            "",
                            subtitleHasTime ? timestamp : now,
                            subtitleHasTime
                                    ? com.example.budgetapp.util.autotrack.TimeRules.PRECISION_MINUTE
                                    : com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE,
                            raw,
                            req.sourceKind,
                            pkg,
                            "小爱基础卡片",
                            now,
                            billId,
                            "",
                            accountHint,
                            "",
                            accountHint,
                            "");
            applyAlignedCategoryHint(context, req, txType, rawCategory, "");
            int uniqueAssetId = resolveUniqueChannelAssetId(context, channel);
            if (uniqueAssetId > 0) {
                req.assetIdHint = uniqueAssetId;
            }
            req.rawText = raw;
            req.packageName = pkg;
            req.appName = !TextUtils.isEmpty(accountHint)
                    ? accountHint
                    : (TextUtils.isEmpty(appName) ? "小爱" : appName);
            req.sourceName = "小爱基础卡片";
            if (txType == 0) req.ledgerId = com.example.budgetapp.aa.AaQuickRecordHelper.resolveActiveTakeoverLedgerIdSync(context);
        } else if (XiaoAiHookConfig.ACTION_XIAOAI_BILL_DETAIL.equals(action)) {
            String detailJsonStr = intent.getStringExtra(XiaoAiHookConfig.EXTRA_DETAIL_JSON);
            if (TextUtils.isEmpty(detailJsonStr)) return;
            try {
                JSONObject item = new JSONObject(detailJsonStr);
                billId = item.optString("id", "").trim();
                if (TextUtils.isEmpty(billId)) {
                    String extraId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
                    billId = extraId == null ? "" : extraId.trim();
                }
                long amountCents = item.optLong("amount", 0L);
                if (amountCents <= 0L) return;
                int txType = item.optInt("type", 2) == 1 ? 1 : 0;
                long timestamp = item.optLong("time", System.currentTimeMillis());
                if (timestamp <= 0L) timestamp = System.currentTimeMillis();
                String rawNote = item.optString("note", "").trim();
                String categoryName = item.optString("categoryName", "").trim();
                int fromApp = item.optInt("fromApp", 0);
                String raw = (rawNote + "\n" + categoryName + (TextUtils.isEmpty(billId) ? "" : "\n订单号：" + billId)).trim();
                String channel = detectChannel(fromApp, "", detailJsonStr, rawNote);
                String pkg = channelToPackage(channel, fromApp);
                String accountHint = channelToDisplayName(channel);
                req.normalizedTransaction = com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                        .fromRecognizedFields(
                                amountCents / 100.0,
                                txType,
                                rawNote,
                                "",
                                timestamp,
                                com.example.budgetapp.util.autotrack.TimeRules.PRECISION_MINUTE,
                                raw,
                                req.sourceKind,
                                pkg,
                                "小爱账单详情",
                                timestamp,
                                billId,
                                "",
                                accountHint,
                                "",
                                accountHint,
                                "");
                applyAlignedCategoryHint(context, req, txType, categoryName, rawNote);
                int uniqueAssetId = resolveUniqueChannelAssetId(context, channel);
                if (uniqueAssetId > 0) {
                    req.assetIdHint = uniqueAssetId;
                }
                req.rawText = raw;
                req.packageName = pkg;
                req.appName = !TextUtils.isEmpty(accountHint) ? accountHint : "小米钱包";
                req.sourceName = "小爱账单详情";
                if (txType == 0) req.ledgerId = com.example.budgetapp.aa.AaQuickRecordHelper.resolveActiveTakeoverLedgerIdSync(context);
            } catch (Throwable t) {
                Log.w(TAG, "parse XiaoAi detail json failed", t);
                return;
            }
        } else {
            return;
        }

        boolean fromAutoBookkeeping = intent.getBooleanExtra(XiaoAiHookConfig.EXTRA_SOURCE_AUTO_BOOKKEEPING, false);
        boolean deferConfirmToCardTap = !fromAutoBookkeeping
                && !XiaoAiHookConfig.ACTION_XIAOAI_SCREENSHOT_FALLBACK.equals(action)
                && !TextUtils.isEmpty(billId);

        java.util.List<com.example.budgetapp.automation.AutoAccountingEngine.Result> results =
                com.example.budgetapp.automation.AutoAccountingEngine.process(context, req);
        if (!TextUtils.isEmpty(billId) && results != null) {
            for (com.example.budgetapp.automation.AutoAccountingEngine.Result r : results) {
                if (r != null && r.isPosted() && r.transaction != null && r.transaction.id > 0) {
                    XiaoAiBillStore.bindBillId(context, billId, r.transaction.id);
                    break;
                }
            }
        }
        if (results != null) {
            for (com.example.budgetapp.automation.AutoAccountingEngine.Result r : results) {
                if (r != null) {
                    logTrack(context, "小爱 → " + r.action + " / " + r.reason);
                    final com.example.budgetapp.util.autotrack.AutoTrackConfirmItem confirmItem = r.confirmItem;
                    if (confirmItem != null) {
                        if (deferConfirmToCardTap) {
                            // 方案 A：小爱浮窗会盖住普通 Activity 确认窗，先按 billId 暂存，用户点「查看」时再弹
                            if (!XiaoAiBillStore.wasRecentlyPopped(billId)) {
                                XiaoAiBillStore.savePendingConfirmItem(context, billId, confirmItem);
                                logTrack(context, "小爱待确认草稿已暂存 billId=" + billId);
                            }
                        } else {
                            new Handler(Looper.getMainLooper()).post(
                                    () -> com.google.android.accessibility.selecttospeak.SelectToSpeakService
                                            .openConfirmPopup(context, confirmItem));
                        }
                    }
                }
            }
        }
    }

    /**
     * 第一段：超级小爱卡片基础信息（毫秒级到达，先保底落库）
     */
    private long parseSubTitleTime(String subTitle) {
        if (TextUtils.isEmpty(subTitle)) return System.currentTimeMillis();
        String[] patterns = {"yyyy年M月d日 HH:mm", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm"};
        for (String p : patterns) {
            try {
                Date d = new SimpleDateFormat(p, Locale.CHINA).parse(subTitle.trim());
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}
        }
        return System.currentTimeMillis();
    }

    private void applyAlignedCategoryHint(Context context,
                                          com.example.budgetapp.automation.AutoAccountingEngine.Request req,
                                          int txType,
                                          String xiaoAiCategory,
                                          String rawNote) {
        if (TextUtils.isEmpty(xiaoAiCategory) && TextUtils.isEmpty(rawNote)) return;
        try {
            XiaoAiCategoryMatcher.MatchResult matched =
                    XiaoAiCategoryMatcher.matchFast(context, txType, xiaoAiCategory, rawNote);
            if (matched != null && !TextUtils.isEmpty(matched.category)) {
                req.fixedCategoryHint = matched.category;
                req.fixedSubCategoryHint = matched.subCategory != null ? matched.subCategory : "";
                req.fixedCategorySource = "小爱分类对齐";
            }
        } catch (Throwable t) {
            Log.w(TAG, "align XiaoAi category failed: " + t.getMessage());
        }
    }

    private String detectChannel(int fromApp, String appName, String rawPayload, String title) {
        switch (fromApp) {
            case 1:
                return "alipay";
            case 2:
                return "wechat";
            case 7:
                return "meituan";
            case 10:
                return "taobao";
            default:
                break;
        }
        String combined = ((appName == null ? "" : appName) + " "
                + (title == null ? "" : title) + " "
                + (rawPayload == null ? "" : rawPayload));
        if (combined.contains("微信") || combined.contains("com.tencent.mm")) return "wechat";
        if (combined.contains("支付宝") || combined.contains("com.eg.android.AlipayGphone")) return "alipay";
        if (combined.contains("云闪付")) return "unionpay";
        if (combined.contains("美团")) return "meituan";
        if (combined.contains("抖音")) return "douyin";
        return "";
    }

    private String channelToPackage(String channel, int fromApp) {
        if ("alipay".equals(channel)) return "com.eg.android.AlipayGphone";
        if ("wechat".equals(channel)) return "com.tencent.mm";
        if ("meituan".equals(channel)) return "com.sankuai.meituan";
        if ("taobao".equals(channel)) return "com.taobao.taobao";
        if ("unionpay".equals(channel)) return "com.unionpay";
        if ("douyin".equals(channel)) return "com.ss.android.ugc.aweme";
        return mapFromAppToPackage(fromApp);
    }

    private String channelToDisplayName(String channel) {
        if ("wechat".equals(channel)) return "微信";
        if ("alipay".equals(channel)) return "支付宝";
        if ("unionpay".equals(channel)) return "云闪付";
        if ("meituan".equals(channel)) return "美团";
        if ("douyin".equals(channel)) return "抖音";
        return "";
    }

    /**
     * 仅在用户资产列表里该渠道「唯一命中」时自动预填，多个（例如同时有微信零钱和微信零钱通）时不乱猜。
     */
    private int resolveUniqueChannelAssetId(Context context, String channel) {
        if (context == null || TextUtils.isEmpty(channel)) return -1;
        try {
            java.util.List<com.example.budgetapp.database.AssetAccount> assets =
                    com.example.budgetapp.database.AppDatabase.getDatabase(context)
                            .assetAccountDao().getAllAssetsSync();
            if (assets == null || assets.isEmpty()) return -1;
            int matchedId = -1;
            int matchCount = 0;
            for (com.example.budgetapp.database.AssetAccount asset : assets) {
                if (asset == null || asset.id <= 0 || TextUtils.isEmpty(asset.name)) continue;
                String name = asset.name.trim();
                if (name.contains("&")) continue;
                if (matchesChannelAccount(name, channel)) {
                    matchedId = asset.id;
                    matchCount++;
                    if (matchCount > 1) return -1;
                }
            }
            return matchCount == 1 ? matchedId : -1;
        } catch (Throwable t) {
            Log.w(TAG, "resolveUniqueChannelAssetId failed: " + t.getMessage());
            return -1;
        }
    }

    private boolean matchesChannelAccount(String accountName, String channel) {
        if ("wechat".equals(channel)) {
            return accountName.contains("微信") || accountName.contains("零钱") || accountName.contains("分付");
        }
        if ("alipay".equals(channel)) {
            return accountName.contains("支付宝") || accountName.contains("余额宝")
                    || accountName.contains("花呗") || accountName.contains("借呗")
                    || accountName.contains("小荷包");
        }
        if ("unionpay".equals(channel)) {
            return accountName.contains("云闪付");
        }
        if ("meituan".equals(channel)) {
            return accountName.contains("美团");
        }
        if ("douyin".equals(channel)) {
            return accountName.contains("抖音");
        }
        return false;
    }

    private String mapFromAppToPackage(int fromApp) {
        switch (fromApp) {
            case 1:
                return "com.eg.android.AlipayGphone";
            case 2:
                return "com.tencent.mm";
            case 7:
                return "com.sankuai.meituan";
            case 10:
                return "com.taobao.taobao";
            default:
                return "";
        }
    }

    private byte[] readFileBytes(java.io.File file) {
        try (java.io.FileInputStream fis = new java.io.FileInputStream(file);
             java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) {
                baos.write(buf, 0, len);
            }
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private void logTrack(Context context, String msg) {
        Log.i(TAG, msg);
        AutoTrackLogManager.addLog(XiaoAiHookConfig.TARGET_VOICEASSIST_PKG, msg);
        AutoTrackLogManager.saveLogsToDisk(context);
    }
}
