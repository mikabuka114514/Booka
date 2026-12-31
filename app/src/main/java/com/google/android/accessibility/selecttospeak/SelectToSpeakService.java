package com.google.android.accessibility.selecttospeak;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;


import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.recognition.RecognitionRulePack;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.AppIconManager;
import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.autotrack.AutoTrackConfirmQueue;
import com.example.budgetapp.util.KeywordManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SelectToSpeakService extends AccessibilityService {

    private static final String TAG = "AutoTrackService";
    private static final int NOTIFICATION_ID = 1001;
    private static final String CHANNEL_ID = "monitor_channel";

    private TransactionDao dao;
    private AssistantConfig config;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static volatile boolean isWindowShowing = false;
    private static volatile boolean isConfirmActivityVisible = false;
    private static volatile long lastWindowLaunchTime = 0L;
    private static volatile long lastMinimizeCallElapsed = 0L;
    private static volatile boolean confirmLaunchConfirmed = false;
    private static volatile boolean confirmLaunchBlocked = false;
    private static final long CONFIRM_LAUNCH_VERIFY_DELAY_MS = 1200L;
    private static final long NO_OVERLAY_REOPEN_COOLDOWN_MS = 5000L;
    private static final java.util.concurrent.atomic.AtomicLong CONFIRM_LAUNCH_SEQ =
            new java.util.concurrent.atomic.AtomicLong(0L);
    private static volatile Runnable pendingLaunchWatchdog;

    // Live confirmation prompts are queued in memory so SMS/notification events never replace
    // the draft currently being reviewed (including a minimized confirmation sheet).
    private static final Object PENDING_CONFIRM_LOCK = new Object();
    private static final AutoTrackConfirmQueue PENDING_CONFIRM_QUEUE = new AutoTrackConfirmQueue();
    private static volatile Handler confirmQueueHandler;
    private static final long CONFIRM_QUEUE_DISPATCH_DELAY_MS = 180L;

    private static Handler confirmQueueHandler() {
        Handler h = confirmQueueHandler;
        if (h == null) {
            synchronized (PENDING_CONFIRM_LOCK) {
                h = confirmQueueHandler;
                if (h == null) {
                    h = new Handler(Looper.getMainLooper());
                    confirmQueueHandler = h;
                }
            }
        }
        return h;
    }
    private static volatile String activeConfirmPromptSignature = "";
    private static volatile com.example.budgetapp.util.autotrack.AutoTrackConfirmItem activeConfirmItem;
    private static volatile Context pendingConfirmContext;
    private volatile boolean scanPending = false;
    /** 统一管道整页文本解析专用后台线程：避免主线程做长文本正则解析时卡死（ANR）。 */
    private static final java.util.concurrent.ExecutorService UNIFIED_PARSE_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "booka-unified-parse");
                t.setDaemon(true);
                return t;
            });
    private final java.util.concurrent.atomic.AtomicBoolean unifiedParseInFlight =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean unifiedParseSkippedWhileInFlight = false;
    private long lastRecordTime = 0;
    private static volatile String lastContentSignature = "";

    private static volatile long lastWindowDismissTime = 0;

    // 微信支付确认页（输密码/指纹前）静默缓存的付款方式，供后续“支付成功”页复用
    private static final long WECHAT_PAYMENT_CACHE_TTL_MS = 60_000L;
    private static final long WECHAT_RED_PACKET_VERIFY_TTL_MS = 30_000L;
    private String lastWeChatPaymentMethod = "";
    private String lastWeChatPaymentDetail = "";
    private double lastWeChatPaymentAmount = -1;
    private long lastWeChatPaymentTime = 0;

    // 微信红包：先在确认弹窗静默记录金额与付款方式，仅在进入指纹/密码验证并完成离开弹窗后触发记账
    private double pendingRedPacketAmount = -1;
    private String pendingRedPacketAssetPrimary = "";
    private String pendingRedPacketAssetDetail = "";
    private long pendingRedPacketTime = 0;
    private volatile boolean redPacketVerifyStarted = false;
    private volatile long redPacketVerifyTime = 0;

    private String selectedSubCategory = null;

    private List<AssetAccount> loadedAssets = new ArrayList<>();

    private static final Pattern SCAN_INLINE_PATTERN_1 = Pattern.compile("^[+-]?\\d+(\\.\\d+)?元$");
    private static final Pattern SCAN_INLINE_PATTERN_2 = Pattern.compile("^[-+]?\\d+(\\.\\d{1,2})?$");
    private static final Pattern SCAN_INLINE_PATTERN_3 = Pattern.compile(".*\\d{4}.*");
    private static final Pattern SCAN_INLINE_PATTERN_4 = Pattern.compile("^[-+]?\\d+(?:\\.\\d{1,2})?$");
    private static final Pattern SCAN_INLINE_PATTERN_5 = Pattern.compile("^[-+]?[0-9,]+\\.\\d{2}$");
    private static final Pattern SCAN_INLINE_PATTERN_6 = Pattern.compile("^[0-9.,]+\\s*元\\s*[-—–_ ]*(?:购买|付款|支付|消费|订单)?$");
    private static final Pattern SCAN_INLINE_PATTERN_7 = Pattern.compile("^[+-]?[0-9,]+(\\.\\d{1,2})?元$");
    private static final Pattern SCAN_INLINE_PATTERN_8 = Pattern.compile("^[¥￥]?\\d{1,3}(,\\d{3})*(\\.\\d{1,2})?元?$");
    private static final Pattern SCAN_INLINE_PATTERN_9 = Pattern.compile("^\\d+\\.\\d{1,2}$");
    private static final Pattern SCAN_INLINE_PATTERN_10 = Pattern.compile("^\\d+(\\.\\d{1,2})?$");
    private static final Pattern SCAN_INLINE_PATTERN_11 = Pattern.compile(".*\\d.*");
    private static final Pattern SCAN_INLINE_PATTERN_12 = Pattern.compile("^[-+]?\\d+\\.\\d{2}$");
    private static final Pattern SCAN_INLINE_PATTERN_13 = Pattern.compile("^[-+]¥\\d+\\.\\d{2}$");
    private static final Pattern SCAN_INLINE_PATTERN_14 = Pattern.compile("^[-+]?¥?\\d+\\.\\d{2}$");
    private static final Pattern SCAN_INLINE_PATTERN_15 = Pattern.compile("^\\d+\\.\\d{2}$");
    private static final Pattern SCAN_INLINE_PATTERN_16 = Pattern.compile("(.*?)(?:付款|支付)[¥￥](\\d+(?:\\.\\d{1,2})?)");
    private static final Pattern SCAN_INLINE_PATTERN_17 = Pattern.compile("[¥￥](\\d+(?:\\.\\d{1,2})?)");
    private static final Pattern SCAN_INLINE_PATTERN_18 = Pattern.compile("支付金额(\\d+(?:\\.\\d{1,2})?)元");
    private final Pattern amountPattern = Pattern.compile("(\\d+(\\.\\d{1,2})?)");
    private final Pattern quantityPattern = Pattern.compile("\\[?\\d+\\s*[件个笔条单]\\s*\\]?");

    // 更新金额匹配正则：捕获金额前的1-3位非数字符号，强制合法千分位与小数尾边界
    private final Pattern amountWithSymbolPattern = Pattern.compile("([^0-9\\s]{1,3})?\\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(\\.\\d{1,2})?)(?![\\d.]|,\\d)");

    // 分层扫描节流：已注册支付渠道保持 80ms/180ms 快响应，其他放行 App 放宽以降低日常耗电
    private static final long MIN_SCAN_INTERVAL_MS = 180L;
    private static final long OTHER_PKG_MIN_SCAN_INTERVAL_MS = 500L;
    private static final long FAST_SCAN_DEBOUNCE_MS = 80L;
    private static final long OTHER_PKG_SCAN_DEBOUNCE_MS = 200L;
    private long lastScanStartTime = 0L;

    /** 最近一分钟窗口内的事件回调数与实际扫描次数（仅用于诊断统计，无额外存储）。 */
    private static final long RATE_WINDOW_MS = 60_000L;
    private static final long SKIP_LOG_THROTTLE_MS = 5_000L;
    private static final java.util.Map<String, Long> SKIP_LOG_LAST_TIMES = new java.util.HashMap<>();
    private android.content.BroadcastReceiver screenWakeReceiver;
    private boolean screenWakeReceiverRegistered = false;
    private final java.util.concurrent.atomic.AtomicInteger eventCountMinute =
            new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger scanCountMinute =
            new java.util.concurrent.atomic.AtomicInteger();
    private long rateWindowStartMs = 0L;

    private void countEventForRate() {
        eventCountMinute.incrementAndGet();
        maybeFlushRate(false);
    }

    private void countScanForRate() {
        scanCountMinute.incrementAndGet();
        maybeFlushRate(false);
    }

    private void maybeFlushRate(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (rateWindowStartMs <= 0L) {
            rateWindowStartMs = now;
            return;
        }
        if (!force && now - rateWindowStartMs < RATE_WINDOW_MS) return;
        int ev = eventCountMinute.getAndSet(0);
        int sc = scanCountMinute.getAndSet(0);
        rateWindowStartMs = now;
        if (ev > 0 || sc > 0) {
            try {
                com.example.budgetapp.metrics.AutoTrackDiagnostics.recordMinuteRate(this, ev, sc);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 渠道专属 Parser 注册表（懒初始化，见 buildParserRegistry）。 */
    private com.example.budgetapp.util.autotrack.ParserRegistry<AccessibilityNodeInfo> parserRegistry;
    /** 仅在本轮主线程扫描执行期间非空：本轮敏感守卫通过后采集一次的共享页面快照，finally 中清空。 */
    private volatile com.example.budgetapp.util.autotrack.PageSnapshot activeScanSnapshot;

    /**
     * 构建渠道专属 Parser 注册表。
     *
     * <p>注册顺序必须与历史 if 分支顺序保持一致（先注册先匹配）：
     * 支付宝 → 微信 → 拼多多 → 抖音 → 美团 → 京东 → 通义千问 → 云闪付 → 抖省省。</p>
     */
    private com.example.budgetapp.util.autotrack.ParserRegistry<AccessibilityNodeInfo> buildParserRegistry() {
        com.example.budgetapp.util.autotrack.ParserRegistry<AccessibilityNodeInfo> registry =
                new com.example.budgetapp.util.autotrack.ParserRegistry<>();

        // 支付宝：0 转账账单详情（最高） → 1 历史账单详情/免密支付 → 2 支付成功页 → 3 隐藏根节点 OCR 兜底
        registry.register("alipay",
                pkg -> "com.eg.android.AlipayGphone".equals(pkg),
                null,
                this::handleAlipayTransferBillDetailPage,
                this::handleAlipayBillDetailPage,
                this::handleAlipayPaySuccessPage,
                this::handleAlipayHiddenRootOcrFallback);

        // 微信：先静默缓存支付方式，再按“防误杀优先”的既有顺序执行
        registry.register("wechat",
                pkg -> "com.tencent.mm".equals(pkg),
                this::cacheWeChatPaymentMethodFromConfirmPage,
                this::ignoreWeChatNonBillListPage,
                this::handleWeChatRedPacketSpecialPage,
                this::handleWeChatTransferReceivedPage,
                this::handleWeChatTransferPendingPage,
                this::handleWeChatQRCodeTransferPage,
                this::handleWeChatMerchantAppPaySuccessPage,
                this::handleWeChatRedPacketPage,
                this::handleWeChatPaySuccessPage,
                this::handleWeChatMerchantTransferPage,
                this::handleWeChatBillDetailPage,
                this::handleWeChatRefundDetailPage);

        // 拼多多：订单详情/支付成功 → 多多钱包支付弹窗
        registry.register("pinduoduo",
                pkg -> "com.xunmeng.pinduoduo".equals(pkg),
                null,
                this::handlePinduoduoOrderDetailPage,
                this::handlePinduoduoPaymentPage);

        // 抖音（含极速版）
        registry.register("douyin",
                pkg -> "com.ss.android.ugc.aweme".equals(pkg)
                        || "com.ss.android.ugc.aweme.lite".equals(pkg),
                null,
                this::handleDouyinPaymentPage);

        // 美团：支付成功页 → 外卖订单详情页 → 团购订单详情页（精确包名或受控子包前缀）
        registry.register("meituan",
                com.example.budgetapp.util.autotrack.MeituanTakeoutOrderDetailParser::isMeituanPackage,
                null,
                this::handleMeituanPaySuccessPage,
                this::handleMeituanTakeoutOrderDetailPage,
                this::handleMeituanOrderDetailPage);

        // 京东：支付成功页 → 订单详情页
        registry.register("jd",
                pkg -> "com.jingdong.app.mall".equals(pkg),
                null,
                this::handleJDPaySuccessPage,
                this::handleJdOrderDetailPage);

        // 通义千问：代下单「确认付款」页
        registry.register("qwen",
                pkg -> "com.aliyun.tongyi".equals(pkg),
                null,
                this::handleQwenPaymentConfirmPage);

        // 云闪付：支付成功 → 历史交易详情
        registry.register("unionpay",
                pkg -> "com.unionpay".equals(pkg),
                null,
                this::handleUnionPayPaySuccessPage,
                this::handleUnionPayBillDetailPage);

        // 抖省省
        registry.register("doushengsheng",
                pkg -> "com.ss.android.ugc.lifeservices".equals(pkg),
                null,
                this::handleDouShengShengPaymentPage);

        // 淘宝 / 天猫：收银台与支付成功页 → 订单详情页（经 PaymentVisitTracker 去重、交确认窗处理）
        registry.register("taobao",
                com.example.budgetapp.util.autotrack.TaobaoCashierParser::isTaobaoPackage,
                null,
                this::handleTaobaoCashierPage,
                this::handleTaobaoOrderDetailPage);

        return registry;
    }

    private long lastAlipayHiddenRootOcrAt = 0L;

    private boolean handleWeChatRefundDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new java.util.ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.WechatChangeLedgerRefundParser.Result parsed =
                com.example.budgetapp.util.autotrack.WechatChangeLedgerRefundParser.parse(lines);
        if (parsed == null) return false;
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                new com.example.budgetapp.util.autotrack.AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0; // 退款冲正：不计收支但资产方向入账（+），避免重复计为收入
        item.refundInflow = true;
        item.excludeFromStats = true;
        item.excludeFromBudget = true;
        item.category = "退款";
        item.merchant = parsed.merchant;
        item.summary = parsed.merchant.isEmpty() ? "微信退款" : ("微信退款 · " + parsed.merchant);
        item.remark = item.summary;
        item.appName = "微信";
        item.note = parsed.note;
        item.packageName = "com.tencent.mm";
        item.transactionTime = System.currentTimeMillis();
        item.sourceText = String.join("\n", lines);
        item.confidence = parsed.confidence;
        openConfirmPopup(this, item);
        return true;
    }

    private boolean isOcrResultPageStillSafeAndCurrent(String expectedPackage,
                                                       String capturedClassName,
                                                       String sceneLabel) {
        String currentPackage = "";
        AccessibilityNodeInfo currentRoot = null;
        try {
            currentRoot = getRootInActiveWindow();
            if (currentRoot != null) {
                com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                        com.example.budgetapp.util.autotrack.SensitivePageGuard
                                .analyzeSensitiveNode(currentRoot);
                if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                    if (sa.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                        logOcrFallback(expectedPackage.isEmpty() ? "manual_notif" : expectedPackage,
                                sceneLabel + "到达时当前页已变敏感页（" + sa.reason + "），丢弃结果");
                    } else {
                        Log.d(TAG, sceneLabel + "到达时当前页节点暂不可完整读取，安全丢弃（非敏感标记）");
                    }
                    return false;
                }
                if (currentRoot.getPackageName() != null) {
                    currentPackage = currentRoot.getPackageName().toString();
                }
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            recycleQuietly(currentRoot);
        }
        boolean confirmOverlayOnTop = isBookaConfirmOverlayOnTop(currentPackage);
        if (!expectedPackage.isEmpty() && !expectedPackage.equals(currentPackage) && !confirmOverlayOnTop) {
            logOcrFallback(expectedPackage, sceneLabel + "到达时页面已切换（当前=" + currentPackage + "），丢弃结果");
            return false;
        }
        String currentClassName = lastScanClassName == null ? "" : lastScanClassName;
        if (!expectedPackage.isEmpty() && !confirmOverlayOnTop
                && !isCompatibleOcrResultClass(expectedPackage, capturedClassName, currentClassName)) {
            logOcrFallback(expectedPackage, sceneLabel + "到达时 Activity 已切换（当前=" + currentClassName + "），丢弃结果");
            return false;
        }
        return true;
    }

    private boolean handleAlipayHiddenRootOcrFallback(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new java.util.ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        if (!lines.isEmpty()) return false;
        long now = SystemClock.elapsedRealtime();
        if (now - lastAlipayHiddenRootOcrAt < 15_000L) return false;
        lastAlipayHiddenRootOcrAt = now;
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(
                        "com.eg.android.AlipayGphone",
                        "当前系统版本不支持无障碍截屏，可改用分享截图识别");
            }
            return false;
        }
        // 稳定 pageKey（包名 + 当前 Activity 类名，不再拼时间戳）：让 ScreenOcrFallback 的
        // 8s 同页冷却 / 30s 失败退避 / 重启后持久化退避真正生效，避免停在隐藏根节点页时每 15s 重复截屏 OCR。
        String capturedClassName = lastScanClassName == null ? "" : lastScanClassName;
        String pageKey = "alipay_hidden_root|" + capturedClassName;
        if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
            com.example.budgetapp.util.AutoTrackLogManager.addLog(
                    "com.eg.android.AlipayGphone",
                    "检测到支付宝隐藏根节点，触发无障碍截屏 OCR 兜底");
        }
        com.example.budgetapp.util.autotrack.ChannelRule channel = findAlipayChannelRule();
        return com.example.budgetapp.util.autotrack.ScreenOcrFallback.requestOcrFallback(
                this, channel, "com.eg.android.AlipayGphone", pageKey,
                new com.example.budgetapp.util.autotrack.ScreenOcrFallback.Callback() {
                    @Override
                    public void onResult(com.example.budgetapp.util.autotrack.ParsedBill bill,
                                         String engineLabel, long elapsedMs) {
                        handler.post(() -> {
                            if (bill == null) return;
                            if (config == null || !config.isEnabled()) return;
                            if (!isOcrResultPageStillSafeAndCurrent(
                                    "com.eg.android.AlipayGphone", capturedClassName,
                                    "支付宝隐藏根节点 OCR")) return;
                            try {
                                // 隐藏根节点 OCR 补签：无障碍缺失方向词时按 OCR 强方向短语补齐收支方向
                                com.example.budgetapp.util.autotrack.AlipayTransferOcrRules
                                        .applyDirectionSign(bill, bill.rawText);
                                deliverUnifiedBill(channel, "com.eg.android.AlipayGphone",
                                        bill, "alipay_hidden_root_ocr",
                                        "支付宝隐藏根节点 OCR (" + engineLabel + ")", bill.rawText);
                            } catch (Throwable t) {
                                Log.w(TAG, "alipay hidden root OCR deliverUnifiedBill failed", t);
                            }
                        });
                    }

                    @Override
                    public void onFailure(String reason) {
                        handler.post(() -> {
                            if (config == null || !config.isEnabled()) return;
                            maybeTriggerSeamlessAiFallback(channel, "com.eg.android.AlipayGphone",
                                    lastScanClassName == null ? "" : lastScanClassName,
                                    "hidden_root_ocr_failed");
                        });
                    }
                });
    }

    private boolean handleTaobaoCashierPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new java.util.ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.TaobaoCashierParser.Result parsed =
                com.example.budgetapp.util.autotrack.TaobaoCashierParser.parse(lines);
        if (parsed == null) return false;
        String pkg = root.getPackageName() == null ? "com.taobao.taobao" : root.getPackageName().toString();
        String remark = parsed.title.isEmpty() ? "淘宝购物" : parsed.title;
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                new com.example.budgetapp.util.autotrack.AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0;
        item.category = "购物";
        item.merchant = parsed.title;
        item.summary = remark;
        item.remark = remark;
        item.appName = com.example.budgetapp.util.autotrack.TaobaoOrderDetailParser.resolveAppName(pkg);
        item.note = "";
        item.payMethodRaw = parsed.account == null ? "" : parsed.account;
        if (!item.payMethodRaw.isEmpty()) {
            item.assetId = AutoAssetManager.matchAsset(this, pkg, item.payMethodRaw);
        }
        item.transactionTime = System.currentTimeMillis();
        item.packageName = pkg;
        item.sourceText = String.join("\n", lines);
        item.confidence = parsed.confidence;
        openConfirmPopup(this, item);
        return true;
    }

    /**
     * 适配淘宝 / 天猫「订单详情」页（交易成功 / 已签收 / 部分退款成功 / 已付款履约中），复用 PageSnapshot 并走确认窗。
     * 若识别为单笔淘宝订单详情页但处于待付款 / 交易关闭 / 全额退款或金额冲突，直接返回 true 阻止兜底误抓。
     */
    private boolean handleTaobaoOrderDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new java.util.ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.TaobaoOrderDetailParser.Result parsed =
                com.example.budgetapp.util.autotrack.TaobaoOrderDetailParser.parse(lines);
        if (parsed == null) {
            if (com.example.budgetapp.util.autotrack.TaobaoOrderDetailParser.looksLikeOrderDetailPage(lines)) {
                Log.i(TAG, "淘宝订单详情未满足状态或唯一实付金额条件，跳过记账候选");
                return true;
            }
            return false;
        }
        String pkg = root.getPackageName() == null
                ? com.example.budgetapp.util.autotrack.TaobaoOrderDetailParser.PKG_TAOBAO
                : root.getPackageName().toString();
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                com.example.budgetapp.util.autotrack.TaobaoOrderDetailParser.buildConfirmItem(
                        parsed, lines, pkg, System.currentTimeMillis());
        if (item == null) return false;
        if (!item.payMethodRaw.isEmpty()) {
            item.assetId = AutoAssetManager.matchAsset(this, pkg, item.payMethodRaw);
        }
        openConfirmPopup(this, item);
        return true;
    }

    /**
     * 适配美团外卖「订单详情」页（已完成 / 已送达 / 已取餐 / 商家已接单 / 骑手已接单 / 配送中），
     * 复用 PageSnapshot 并走确认窗。若命中退款 / 实付 ¥0 / 金额冲突 / 待付款 / 已取消等非目标态，
     * 直接返回 true 阻止团购解析器或通用兜底误抓。
     */
    private boolean handleMeituanTakeoutOrderDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new java.util.ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.MeituanTakeoutOrderDetailParser.Result parsed =
                com.example.budgetapp.util.autotrack.MeituanTakeoutOrderDetailParser.parse(lines);
        if (parsed == null) {
            if (com.example.budgetapp.util.autotrack.MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(lines)) {
                Log.i(TAG, "美团外卖订单详情未满足状态或唯一实付金额条件，跳过记账候选");
                return true;
            }
            return false;
        }
        String pkg = root.getPackageName() == null
                ? com.example.budgetapp.util.autotrack.MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI
                : root.getPackageName().toString();
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                com.example.budgetapp.util.autotrack.MeituanTakeoutOrderDetailParser.buildConfirmItem(
                        parsed, lines, pkg, System.currentTimeMillis());
        if (item == null) return false;
        if (!item.payMethodRaw.isEmpty()) {
            item.assetId = AutoAssetManager.matchAsset(this, pkg, item.payMethodRaw);
        }
        openConfirmPopup(this, item);
        return true;
    }

    /**
     * 适配美团团购「订单详情」页（已使用 / 待使用），复用 PageSnapshot 并走确认窗。
     * 若识别为单笔美团团购详情页但处于参团失败 / 退款成功 / 实付 ¥0 / 金额冲突等非目标态，
     * 直接返回 true 阻止后续通用兜底误抓商品标价或菜单价。
     */
    private boolean handleMeituanOrderDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new java.util.ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.MeituanOrderDetailParser.Result parsed =
                com.example.budgetapp.util.autotrack.MeituanOrderDetailParser.parse(lines);
        if (parsed == null) {
            if (com.example.budgetapp.util.autotrack.MeituanOrderDetailParser.looksLikeOrderDetailPage(lines)) {
                Log.i(TAG, "美团团购订单详情未满足状态或唯一实付金额条件，跳过记账候选");
                return true;
            }
            return false;
        }
        String pkg = root.getPackageName() == null
                ? com.example.budgetapp.util.autotrack.MeituanOrderDetailParser.PKG_MEITUAN
                : root.getPackageName().toString();
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                com.example.budgetapp.util.autotrack.MeituanOrderDetailParser.buildConfirmItem(
                        parsed, lines, pkg, System.currentTimeMillis());
        if (item == null) return false;
        if (!item.payMethodRaw.isEmpty()) {
            item.assetId = AutoAssetManager.matchAsset(this, pkg, item.payMethodRaw);
        }
        openConfirmPopup(this, item);
        return true;
    }

    private void collectVisibleNodeTexts(AccessibilityNodeInfo node, java.util.List<String> out) {
        if (node == null || out == null || out.size() >= 200) return;
        final int maxDepth = 32;
        final int maxVisited = 800;
        java.util.ArrayList<Object[]> stack = new java.util.ArrayList<>();
        stack.add(new Object[]{node, Integer.valueOf(0)});
        int visited = 0;
        try {
            while (!stack.isEmpty() && out.size() < 200) {
                if (visited >= maxVisited) break;
                Object[] top = stack.remove(stack.size() - 1);
                AccessibilityNodeInfo cur = (AccessibilityNodeInfo) top[0];
                int depth = (Integer) top[1];
                if (cur == null) continue;
                visited++;
                boolean isRoot = (cur == node);
                try {
                    try {
                        CharSequence text = cur.getText();
                        if (text != null && text.length() > 0) {
                            String t = text.toString().trim();
                            if (!t.isEmpty()) out.add(t);
                        }
                        CharSequence desc = cur.getContentDescription();
                        if (desc != null && desc.length() > 0) {
                            String d = desc.toString().trim();
                            if (!d.isEmpty()) out.add(d);
                        }
                    } catch (Throwable ignored) {
                    }
                    java.util.ArrayList<AccessibilityNodeInfo> children = null;
                    if (depth < maxDepth) {
                        int count = 0;
                        try {
                            count = cur.getChildCount();
                        } catch (Throwable ignored) {
                        }
                        children = new java.util.ArrayList<>();
                        for (int i = 0; i < count && visited + stack.size() + children.size() < maxVisited; i++) {
                            try {
                                AccessibilityNodeInfo child = cur.getChild(i);
                                if (child != null && child != cur) children.add(child);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    // All getChild() calls on cur are complete before cur is recycled (non-root).
                    if (!isRoot) recycleQuietly(cur);
                    if (children != null) {
                        // Push in reverse so stack pop order matches original recursive DFS pre-order.
                        for (int i = children.size() - 1; i >= 0; i--) {
                            stack.add(new Object[]{children.get(i), Integer.valueOf(depth + 1)});
                        }
                    }
                } catch (Throwable t) {
                    if (!isRoot) recycleQuietly(cur);
                }
            }
        } finally {
            // Recycle every still-queued child node that was not processed (e.g. on budget/line cap exit).
            for (Object[] item : stack) {
                if (item == null || item[0] == null) continue;
                AccessibilityNodeInfo pending = (AccessibilityNodeInfo) item[0];
                if (pending != node) recycleQuietly(pending);
            }
            stack.clear();
        }
    }

    private final Runnable scanRunnable = new Runnable() {
        @Override
        public void run() {
            scanPending = false;
            lastScanStartTime = SystemClock.elapsedRealtime();
            countScanForRate();
            AccessibilityNodeInfo rootNode = null;
            try {
                if (config != null && !config.isEnabled()) return;
                // 通话中跳过识屏：语音/视频通话页面的金额、时间文本极易被误识别为账单。
                if (com.example.budgetapp.util.autotrack.CallStateGuard.isInVoiceOrVideoCall(
                        SelectToSpeakService.this, lastScanClassName)) {
                    return;
                }

                rootNode = com.example.budgetapp.util.autotrack.AccessibilityRootSelector
                        .pickBestRoot(SelectToSpeakService.this, getPackageName());
                if (rootNode == null) return;

                String packageName = rootNode.getPackageName() != null ? rootNode.getPackageName().toString() : "";

                // A-01：运行期按「智能白名单 / 全部第三方应用」动态过滤（默认智能白名单）；
                // 系统界面、选择器、桌面与本应用始终跳过。
                if (!com.example.budgetapp.util.autotrack.AutoTrackPackagePolicy.shouldMonitorPackage(
                        SelectToSpeakService.this, packageName, config, getPackageName(), SKIP_SYSTEM_PACKAGES)) {
                    return;
                }
                com.example.budgetapp.util.autotrack.PaymentSourceAppTracker
                        .markForegroundPackage(packageName, System.currentTimeMillis());

                // ======= 敏感页硬中止（必须先于节点树日志捕获，防止密码/验证码落盘）=======
                // 明确密码 / 验证码 / 安全键盘等敏感页与读取异常跳过：均不进入任何页面处理器，不抓取节点日志，也不触发 OCR；后者不标入口页冷却。
                // 覆盖所有应用，避免银行 App 等未注册渠道绕过敏感页保护。
                com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sensitiveAnalysis =
                        com.example.budgetapp.util.autotrack.SensitivePageGuard.analyzeSensitiveNode(rootNode);
                if (sensitiveAnalysis.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                    // 明确进入密码 / 验证码 / 安全键盘等支付入口页 = 新的支付访问开始
                    try {
                        com.example.budgetapp.util.autotrack.PaymentVisitTracker
                                .markEntryPageSeen(packageName, System.currentTimeMillis());
                    } catch (Throwable ignored) {
                    }
                    if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(SelectToSpeakService.this)) {
                        com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                                "敏感页面，已中止识别（" + sensitiveAnalysis.reason + "）");
                    }
                    return;
                }
                if (sensitiveAnalysis.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SKIP_RETRY) {
                    // 节点瞬时读取异常或超出节点/深度安全预算：本轮 fail-closed 安全跳过（不解析、不弹窗），
                    // 但不标记支付入口页（不调用 markEntryPageSeen）、不写敏感页日志与入口冷却，避免污染支付会话。
                    Log.d(TAG, "敏感预检节点暂不可完整读取，本轮安全跳过（非敏感入口页）：" + sensitiveAnalysis.reason);
                    return;
                }

                // ======= 全局节点树日志捕获 =======
                // 只有在日志页面的“开启抓取”被打开时才会进行记录；覆盖所有应用（系统界面与敏感页除外），
                // 且节点文本在写入前统一经 LogRedactor 脱敏。
                if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(SelectToSpeakService.this)) {
                    // 历史日志由日志页按需后台加载，loadLogsIfNeeded 会把磁盘旧日志排在内存新日志之前，主扫描无需同步读盘
                    String appName = getAppNameReadable(packageName);
                    logNodeTreeSnapshot(rootNode, packageName, appName);
                    com.example.budgetapp.util.AutoTrackLogManager.saveLogsToDisk(SelectToSpeakService.this);
                }
                // =====================================

                // A-06：微信付款方式缓存已统一注册在 ParserRegistry.preScan，此处不再重复遍历整棵节点树。

                // ======= 单次共享页面快照（敏感页守卫 CLEAR 且日志捕获完成后采集）=======
                // 渠道 Handler、统一管道与 findAmountRecursive 共用这一份纯数据快照，避免多轮 Binder IPC 遍历。
                com.example.budgetapp.util.autotrack.PageSnapshot scanSnapshot =
                        com.example.budgetapp.util.autotrack.PageSnapshot.capture(rootNode);
                activeScanSnapshot = scanSnapshot;
                if (com.example.budgetapp.util.autotrack.PaymentSourceAppTracker.isTrackedSourcePackage(packageName)) {
                    com.example.budgetapp.util.autotrack.PaymentSourceAppTracker
                            .capturePreludeFromLines(packageName, scanSnapshot.collectVisibleLines(), System.currentTimeMillis());
                }

//                // ==========================================
//                // 【测试阶段临时添加】如果是微信，则打印整棵节点树
//                if ("com.tencent.mm".equals(packageName)) {
//                    debugWeChatNodeTree(rootNode);
//                }
//                // ==========================================
//
//                // ======= 支付宝调试入口 =======
//                if ("com.eg.android.AlipayGphone".equals(packageName)) {
//                    debugAlipayNodeTree(rootNode);
//                    // 如果已经写好了支付宝的特定适配方法，也可以在这里调用
//                    // if (handleAlipaySpecificPage(rootNode)) return;
//                }
//                // ============================

                // ======= 统一规则管道 =======
                // 注意：这里【不能】放在旧分支之前，否则会遮蔽微信/支付宝等 7 条已有优化分支
                //（旧分支含商户名提取与 showConfirmWindow 确认弹窗）。
                // 统一管道改为在旧分支全部未命中后、scanAndAnalyze 之前执行，见下方。

                // ======= 渠道专属 Parser 注册表（声明式，先于通用用户规则）=======
                // 先让精确渠道解析器校验页面状态、实付金额与商户字段，避免宽泛用户规则抢先截断。
                // 注册顺序与旧版 if 分支完全一致：支付宝 → 微信 → 拼多多 → 抖音 → 美团 → 京东 →
                // 通义千问 → 云闪付 → 抖省省。新增渠道只在 buildParserRegistry() 追加一项。
                if (parserRegistry == null) parserRegistry = buildParserRegistry();
                if (parserRegistry.dispatch(rootNode, packageName)) {
                    logHitSource(packageName, "渠道 Parser");
                    return;
                }

                // ======= 统一规则管道（专用 Parser 未命中后优先执行）=======
                // 先让 ChannelRouter / 通用 Parser 使用完整渠道字段；只有这些路径都未接管时，
                // 才允许用户自定义规则提供分类/账户提示，避免宽泛 selector 截断更强的渠道证据。
                if (tryUnifiedPipeline(rootNode, packageName)) {
                    // 命中来源日志（"统一管道"）由 tryUnifiedPipeline 按实际接管结果记录：
                    // 整页文本解析已异步化，命中结果在解析完成后才落定。
                    return;
                }

                // ======= 用户自定义无障碍规则（专用与通用 Parser 均未命中时兜底）=======
                if (tryCustomA11yRules(rootNode, packageName, true)) {
                    logHitSource(packageName, "自定义规则集(用户兜底)");
                    return;
                }

                // ======= 内置无障碍规则集（最终兜底）=======
                if (tryCustomA11yRules(rootNode, packageName, false)) {
                    logHitSource(packageName, "内置规则集(兜底)");
                    return;
                }

                scanAndAnalyze(rootNode, packageName);
            } catch (Exception e) {
                Log.e(TAG, "Scan error", e);
            } finally {
                activeScanSnapshot = null;
                recycleQuietly(rootNode);
            }
        }
    };

    private void logHitSource(String packageName, String source) {
        if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
            com.example.budgetapp.util.AutoTrackLogManager.addAppLog(
                    com.example.budgetapp.util.AutoTrackLogManager.LEVEL_INFO,
                    com.example.budgetapp.util.AutoTrackLogManager.MODULE_A11Y,
                    packageName,
                    "命中来源：" + source
            );
        }
    }

    /**
     * 系统界面 / 选择器 / 桌面 Launcher 包名：不属于业务 App，跳过自动扫描与日志抓取。
     * 桌面快捷方式菜单（长按图标的「智能记账 / 语音记账 / 模板记账 / 手动记账」等）不含账单信息，
     * 扫描它只会产生无意义节点日志，并在本应用 Compose 页面切换时触发 Compose 无障碍代理的
     * “Drawing order is not available” 噪声。
     */
    private static final Set<String> SKIP_SYSTEM_PACKAGES = new HashSet<>(Arrays.asList(
            "com.android.systemui",
            "com.android.intentresolver",
            "android",
            "com.miui.home",
            "com.android.launcher",
            "com.android.launcher3",
            "com.google.android.apps.nexuslauncher",
            "com.huawei.android.launcher",
            "com.hihonor.android.launcher",
            "com.oppo.launcher",
            "com.coloros.launcher",
            "com.vivo.launcher",
            "com.sec.android.app.launcher"
    ));

    /** 页面节点树快照日志的节流与截断上限，避免重复刷新刷屏与单条日志过大。 */
    private static final long DUPLICATE_SNAPSHOT_WINDOW_MS = 1500L;
    /** 与 SensitivePageGuard 的 64 层 / 2500 节点预算对齐，避免深层微信小程序页面在日志里被提前截断。 */
    private static final int MAX_LOG_TREE_DEPTH = 64;
    private static final int MAX_LOG_TREE_NODES = 1200;
    private static final int MAX_LOG_TREE_INDENT_LEVEL = 10;
    private static final int MAX_LOG_NODE_TEXT_LENGTH = 200;
    private String lastLoggedTreePkg = "";
    private int lastLoggedTreeHash = 0;
    private long lastLoggedTreeAtMs = 0L;

    private final java.util.Map<String, Long> customRuleCooldowns = new java.util.HashMap<>();

    private static String findTerminalStatusLine(List<String> lines) {
        if (lines == null) return "";
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            com.example.budgetapp.util.autotrack.NormalizedTransaction.Status status =
                    com.example.budgetapp.util.autotrack.TransactionStatusResolver.resolve(line);
            if (status == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.SUCCESS
                    || status == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.REFUND_SUCCESS) {
                return line.trim();
            }
        }
        return "";
    }

    private boolean tryCustomA11yRules(AccessibilityNodeInfo rootNode, String packageName, boolean userRulesOnly) {
        if (rootNode == null || packageName == null || packageName.isEmpty()) return false;
        try {
            if (!com.example.budgetapp.a11y.A11yRuleRepository.isRuleEngineEnabled(this)) {
                return false;
            }
            // O(1) 短路：当前包没有任何启用的无障碍规则时直接跳过，不抓快照、不遍历全量规则列表。
            if (!com.example.budgetapp.a11y.A11yRuleRepository.hasEnabledRuleForPackage(this, packageName)) {
                return false;
            }
            List<com.example.budgetapp.a11y.A11yRule> allRules =
                    com.example.budgetapp.a11y.A11yRuleRepository.loadRules(this);
            if (allRules == null || allRules.isEmpty()) return false;
            List<com.example.budgetapp.a11y.A11yRule> rules = new ArrayList<>();
            for (com.example.budgetapp.a11y.A11yRule rule : allRules) {
                if (rule == null) continue;
                boolean isUserRule = !rule.isBuiltIn();
                if (userRulesOnly ? isUserRule : !isUserRule) {
                    rules.add(rule);
                }
            }
            if (rules.isEmpty()) return false;

            String appName = getAppNameReadable(packageName);
            String activityName = lastScanClassName != null ? lastScanClassName : "";
            com.example.budgetapp.a11y.A11yNodeSnapshot snapshot =
                    com.example.budgetapp.a11y.A11yRuleEngine.captureSnapshot(
                            rootNode, packageName, appName, activityName);
            final long nowMs = System.currentTimeMillis();
            com.example.budgetapp.a11y.A11yRuleEngine.MatchResult match =
                    com.example.budgetapp.a11y.A11yRuleEngine.matchAndExtract(
                            snapshot,
                            rules,
                            (rule, amount) -> {
                                String key = rule.getId() + "|" + String.format(Locale.US, "%.2f", amount);
                                Long lastTs = customRuleCooldowns.get(key);
                                long cooldownMs = Math.max(1, rule.getCooldownSeconds()) * 1000L;
                                return lastTs != null && (nowMs - lastTs) < cooldownMs;
                            });
            if (match == null || match.getAmount() <= 0d) return false;

            // 自定义金额选择器只是候选来源；若共享金额解析器识别出不同的实付主金额，
            // 不允许宽泛正则/节点序号覆盖它，继续交给后续统一解析路径处理。
            List<String> amountLines = new ArrayList<>();
            for (com.example.budgetapp.a11y.CapturedNode node : snapshot.getNodes()) {
                if (node == null) continue;
                String value = node.getText() != null && !node.getText().trim().isEmpty()
                        ? node.getText().trim() : (node.getDesc() == null ? "" : node.getDesc().trim());
                if (!value.isEmpty()) amountLines.add(value);
            }
            int ruleType = match.getTxType();
            if (ruleType < 0 || ruleType > 2) {
                Log.i(TAG, "用户自定义规则未能确定收支方向，交由后续解析器处理");
                return false;
            }
            com.example.budgetapp.util.autotrack.NormalizedTransaction.Status ruleStatus =
                    com.example.budgetapp.util.autotrack.TransactionStatusResolver
                            .resolve(amountLines.toArray(new String[0]));
            if (ruleStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.PENDING
                    || ruleStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.PROCESSING
                    || ruleStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.FAILED
                    || ruleStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.CANCELLED
                    || ruleStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.REFUND_PENDING) {
                Log.i(TAG, "用户自定义规则命中非终态页面，跳过规则并继续统一解析");
                return false;
            }

            double finalAmount = match.getAmount();
            boolean amountReviewRequired = false;
            String amountReviewWarning = "";
            if (ruleType == 0 || ruleType == 1 || ruleType == 2) {
                com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction direction =
                        ruleType == 1
                                ? com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction.INCOME
                                : (ruleType == 2
                                    ? com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction.INTERNAL_TRANSFER
                                    : com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction.EXPENSE);
                com.example.budgetapp.util.autotrack.NormalizedTransaction.AmountBreakdown ruleAmounts =
                        com.example.budgetapp.util.autotrack.TransactionAmountResolver.resolve(
                                amountLines, ruleStatus, direction, "CNY", "custom_a11y_rule");
                com.example.budgetapp.util.autotrack.NormalizedTransaction.Money settled =
                        ruleType == 1 ? ruleAmounts.actualReceived : ruleAmounts.actualPaid;
                if (ruleAmounts.conflict || settled == null) {
                    Log.i(TAG, "用户自定义规则金额无法通过统一结算金额校验，跳过规则并继续解析");
                    return false;
                }
                finalAmount = Double.parseDouble(settled.toMajorString());
                if (Math.abs(finalAmount - match.getAmount()) > 0.011d) {
                    amountReviewRequired = true;
                    amountReviewWarning = String.format(Locale.CHINA,
                            "自定义规则金额 %.2f 元与页面结算金额 %.2f 元不一致，已按页面结算字段预填，请核对后再保存。",
                            match.getAmount(), finalAmount);
                }
            } else {
                com.example.budgetapp.util.autotrack.AmountRules.AmountCandidate primaryAmount =
                        com.example.budgetapp.util.autotrack.AmountRules.findPrimaryAmount(amountLines);
                if (primaryAmount == null || Math.abs(primaryAmount.value - match.getAmount()) > 0.011d) {
                    Log.i(TAG, "用户自定义规则金额缺少唯一主候选，跳过规则并继续解析");
                    return false;
                }
                finalAmount = primaryAmount.value;
            }

            String cooldownKey = match.getRule().getId() + "|"
                    + String.format(Locale.US, "%.2f", finalAmount);
            // The matcher cooldown runs before semantic amount resolution. Re-check with the
            // final settlement amount so a corrected amount cannot bypass duplicate suppression.
            long finalCooldownWindowMs = Math.max(1, match.getRule().getCooldownSeconds()) * 1000L;
            Long finalCooldownAt = customRuleCooldowns.get(cooldownKey);
            if (finalCooldownAt != null && nowMs - finalCooldownAt < finalCooldownWindowMs) {
                Log.i(TAG, "用户自定义规则命中结算金额冷却，跳过重复确认弹窗");
                return true;
            }
            if (customRuleCooldowns.size() > 64) {
                long expireBefore = nowMs - 3_600_000L;
                customRuleCooldowns.entrySet().removeIf(e -> e.getValue() == null || e.getValue() < expireBefore);
            }
            customRuleCooldowns.put(cooldownKey, nowMs);

            String fixedCat = match.getFixedCategory() != null ? match.getFixedCategory().trim() : "";
            String remark = match.getRemark() != null ? match.getRemark().trim() : "";
            // 备注缺失时保留空值；不能把“微信/支付宝/某银行”等应用名称伪装成商户或消费备注。
            StringBuilder sourceText = new StringBuilder();
            for (com.example.budgetapp.a11y.CapturedNode node : snapshot.getNodes()) {
                String t = node.getText();
                String desc = node.getDesc();
                String value = t != null && !t.isEmpty() ? t : desc;
                if (value != null && !value.isEmpty()) {
                    if (sourceText.length() > 0) sourceText.append('\n');
                    sourceText.append(value);
                    // The bounded A11y snapshot has already capped the node count; keep a larger
                    // transient text budget so settlement/status labels late in the tree are not
                    // silently cut off before shared amount and status resolution.
                    if (sourceText.length() > 8000) break;
                }
            }
            String capturedSource = sourceText.toString();
            List<String> merchantLines = new ArrayList<>();
            for (String line : capturedSource.split("\\r?\\n")) {
                if (line != null && !line.trim().isEmpty()) merchantLines.add(line.trim());
            }
            String resolvedMerchant = com.example.budgetapp.util.autotrack.LabelValueExtractor
                    .extractMerchantIdentity(merchantLines);
            if (resolvedMerchant.isEmpty()) {
                resolvedMerchant = com.example.budgetapp.util.autotrack.LabelValueExtractor
                        .extractStoreName(merchantLines);
            }
            String productTitle = com.example.budgetapp.util.autotrack.LabelValueExtractor
                    .extractProductTitle(merchantLines);
            if (resolvedMerchant.isEmpty()) {
                resolvedMerchant = com.example.budgetapp.util.autotrack.MerchantRules
                        .extractFromLines(merchantLines);
                if (productTitle.equals(resolvedMerchant)
                        || com.example.budgetapp.util.autotrack.MerchantNameFilter.isChannelName(resolvedMerchant)) {
                    resolvedMerchant = "";
                }
            }
            resolvedMerchant = com.example.budgetapp.util.autotrack.MerchantNameFilter
                    .sanitize(resolvedMerchant);

            int ruleAssetId = 0;
            if (!match.getAssetText().isEmpty()) {
                try {
                    ruleAssetId = AutoAssetManager.matchAsset(this, packageName, match.getAssetText());
                } catch (Throwable ignored) {
                }
            }

            long ruleTime = match.getTimeMillis() > 0L ? match.getTimeMillis() : nowMs;
            long[] extractedTime = com.example.budgetapp.util.autotrack.TimeRules
                    .parseBillTimeWithPrecision(merchantLines, nowMs);
            int ruleTimePrecision = match.getTimeRaw() != null && !match.getTimeRaw().trim().isEmpty()
                    ? (int) extractedTime[1]
                    : com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE;
            if (match.getTimeRaw() != null && !match.getTimeRaw().trim().isEmpty()
                    && extractedTime[0] > 0L) {
                ruleTime = extractedTime[0];
            }

            // Project the rule result directly to NormalizedTransaction and let the shared engine
            // perform normalized status/amount reconciliation, category validation,
            // cross-source fingerprinting and the only realtime confirmation handoff.
            String ruleMatchedState = ruleStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.SUCCESS
                    ? findTerminalStatusLine(merchantLines) : "";
            com.example.budgetapp.automation.AutoAccountingEngine.Request ruleRequest =
                    new com.example.budgetapp.automation.AutoAccountingEngine.Request();
            ruleRequest.sourceKind = "ACCESSIBILITY";
            ruleRequest.sourceName = "自定义规则·" + match.getRule().getName();
            ruleRequest.packageName = packageName;
            ruleRequest.appName = appName;
            ruleRequest.rawText = capturedSource;
            ruleRequest.normalizedTransaction = com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                    .fromRecognizedFields(
                            finalAmount,
                            ruleType,
                            resolvedMerchant,
                            remark,
                            ruleTime,
                            ruleTimePrecision,
                            capturedSource,
                            ruleRequest.sourceKind,
                            packageName,
                            ruleRequest.sourceName,
                            nowMs,
                            "",
                            "",
                            match.getAssetText() == null ? "" : match.getAssetText(),
                            "",
                            "",
                            ruleMatchedState);
            ruleRequest.realtime = true;
            ruleRequest.receivedAt = nowMs;
            ruleRequest.assetIdHint = Math.max(0, ruleAssetId);
            ruleRequest.fixedTypeHint = ruleType;
            ruleRequest.fixedCategoryHint = fixedCat;
            ruleRequest.fixedCategorySource = "用户分类规则·" + match.getRule().getName();
            ruleRequest.currencySymbol = getSharedPreferences("app_prefs", MODE_PRIVATE)
                    .getString("default_currency_symbol", "¥");
            ruleRequest.showNotification = false;

            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                        "自定义规则候选进入统一引擎：" + match.getRule().getName()
                                + " 金额=" + String.format(Locale.US, "%.2f", finalAmount));
            }
            final double selectorAmount = match.getAmount();
            final boolean selectorAmountReviewRequired = amountReviewRequired;
            final String selectorAmountWarning = amountReviewWarning;
            final String ruleName = match.getRule().getName();
            com.example.budgetapp.automation.AutoAccountingEngine.processAsync(this, ruleRequest, results -> {
                if (results == null || results.isEmpty()) return;
                for (com.example.budgetapp.automation.AutoAccountingEngine.Result result : results) {
                    if (result == null) continue;
                    if (result.confirmItem != null) {
                        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem confirmItem = result.confirmItem;
                        confirmItem.matchedRuleKeyword = ruleName;
                        if (selectorAmountReviewRequired) {
                            confirmItem.requiresAmountReview = true;
                            String selectorWarning = selectorAmountWarning == null ? "" : selectorAmountWarning.trim();
                            if (!TextUtils.isEmpty(selectorWarning)
                                    && (TextUtils.isEmpty(confirmItem.amountReviewWarning)
                                    || !confirmItem.amountReviewWarning.contains(selectorWarning))) {
                                confirmItem.amountReviewWarning = TextUtils.isEmpty(confirmItem.amountReviewWarning)
                                        ? selectorWarning
                                        : confirmItem.amountReviewWarning + "；" + selectorWarning;
                            }
                        }
                        if (Math.abs(selectorAmount - confirmItem.amount) > 0.011d) {
                            confirmItem.requiresAmountReview = true;
                            String mismatchWarning = String.format(Locale.CHINA,
                                    "自定义规则金额 %.2f 元与统一引擎结算金额 %.2f 元不一致，请核对后再保存。",
                                    selectorAmount, confirmItem.amount);
                            if (TextUtils.isEmpty(confirmItem.amountReviewWarning)) {
                                confirmItem.amountReviewWarning = mismatchWarning;
                            } else if (!confirmItem.amountReviewWarning.contains(mismatchWarning)) {
                                confirmItem.amountReviewWarning += "；" + mismatchWarning;
                            }
                        }
                        handler.post(() -> openConfirmPopup(SelectToSpeakService.this, confirmItem));
                    } else if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(
                            SelectToSpeakService.this)) {
                        com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                                "自定义规则统一校验结果：" + result.action + "（" + result.reason + "）");
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "tryCustomA11yRules failed", t);
            return false;
        }
    }

    private void logNodeTreeSnapshot(AccessibilityNodeInfo rootNode, String packageName, String appName) {
        if (rootNode == null) return;
        StringBuilder body = new StringBuilder();
        int[] counter = new int[]{0};
        int[] lineCount = new int[]{0};
        collectNodeTreeLines(rootNode, 0, body, counter, lineCount);
        if (lineCount[0] == 0) return;

        String bodyStr = body.toString();
        int hash = bodyStr.hashCode();
        long now = System.currentTimeMillis();
        if (packageName.equals(lastLoggedTreePkg)
                && hash == lastLoggedTreeHash
                && (now - lastLoggedTreeAtMs) < DUPLICATE_SNAPSHOT_WINDOW_MS) {
            return;
        }
        lastLoggedTreePkg = packageName;
        lastLoggedTreeHash = hash;
        lastLoggedTreeAtMs = now;

        String header = "►►► [" + appName + "] 页面刷新 (" + lineCount[0] + " 节点) ◄◄◄\n" + bodyStr;
        com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName, header);
    }

    private void collectNodeTreeLines(AccessibilityNodeInfo node, int depth, StringBuilder out, int[] counter, int[] lineCount) {
        if (node == null || depth > MAX_LOG_TREE_DEPTH || counter[0] >= MAX_LOG_TREE_NODES) return;
        counter[0]++;

        CharSequence rawText = node.getText();
        CharSequence rawDesc = node.getContentDescription();
        String text = rawText != null ? rawText.toString().trim() : "";
        String desc = rawDesc != null ? rawDesc.toString().trim() : "";
        String viewId = node.getViewIdResourceName() != null ? node.getViewIdResourceName().trim() : "";

        // 跳过既无有效文本、无有效描述、又无 ID 的纯容器/空节点
        if (!text.isEmpty() || !desc.isEmpty() || !viewId.isEmpty()) {
            if (lineCount[0] > 0) out.append('\n');
            int indentLevel = Math.min(depth, MAX_LOG_TREE_INDENT_LEVEL);
            for (int i = 0; i < indentLevel; i++) {
                out.append("  ");
            }
            String className = node.getClassName() != null ? node.getClassName().toString() : "View";
            String shortClass = className.contains(".") ? className.substring(className.lastIndexOf('.') + 1) : className;
            if (depth > 0) out.append("↳ ");
            out.append(shortClass);
            if (!text.isEmpty()) {
                // 仅截断拼接，由 AutoTrackLogManager.addEntryInternal 对整条日志统一执行一次 LogRedactor.redact 脱敏，
                // 避免每节点 text/desc 各跑一遍 8 步正则后又重复跑一次。
                out.append(" | T: [").append(truncateLogValue(text)).append(']');
            }
            if (!desc.isEmpty()) {
                out.append(" | D: [").append(truncateLogValue(desc)).append(']');
            }
            if (!viewId.isEmpty()) {
                String shortId = viewId.contains("/") ? viewId.substring(viewId.indexOf('/') + 1) : viewId;
                out.append(" | ID: ").append(shortId);
            }
            lineCount[0]++;
        }

        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_LOG_TREE_NODES) return;
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                collectNodeTreeLines(child, depth + 1, out, counter, lineCount);
            } finally {
                if (Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    /** 节点文本过长时截断并标注原始长度，防止单条日志过大 */
    private static String truncateLogValue(String value) {
        if (value == null || value.length() <= MAX_LOG_NODE_TEXT_LENGTH) return value;
        return value.substring(0, MAX_LOG_NODE_TEXT_LENGTH) + "…(已截断，原长 " + value.length() + " 字)";
    }

    private static volatile java.lang.ref.WeakReference<SelectToSpeakService> sInstance;

    /** 无障碍自动记账服务当前是否已连接（供设置页诊断面板展示）。 */
    public static boolean isRunning() {
        java.lang.ref.WeakReference<SelectToSpeakService> ref = sInstance;
        return ref != null && ref.get() != null;
    }

    /**
     * 快捷截屏 OCR 专用：返回当前主应用窗口之上的遮挡矩形（屏幕坐标）。
     * 快捷截屏没有前台包名与无障碍请求上下文，借主无障碍服务的窗口列表剔除小窗/悬浮窗文字，
     * 避免把闲鱼小窗等商品价格误识别成账单金额。
     */
    public static List<int[]> getCurrentScreenOverlayRects() {
        java.lang.ref.WeakReference<SelectToSpeakService> ref = sInstance;
        SelectToSpeakService service = ref != null ? ref.get() : null;
        if (service == null) return java.util.Collections.emptyList();
        try {
            List<android.graphics.Rect> rects =
                    com.example.budgetapp.util.autotrack.AccessibilityRootSelector
                            .getOverlayExclusionRectsForPrimaryApp(service, service.getPackageName());
            List<int[]> out = new ArrayList<>();
            if (rects != null) {
                for (android.graphics.Rect r : rects) {
                    if (r != null && !r.isEmpty()) {
                        out.add(new int[]{r.left, r.top, r.right, r.bottom});
                    }
                }
            }
            return out;
        } catch (Throwable ignored) {
            return java.util.Collections.emptyList();
        }
    }

    /** 快捷截屏同帧快照：遮挡框、主窗口节点与时间戳均来自同一次 getWindows() 调用。 */
    public static final class PrimaryScreenSnapshot {
        public final String packageName;
        public final List<int[]> overlayRects;
        public final List<com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox> nodeTextBoxes;
        public final long capturedAtMs;
        public final boolean sensitiveBlocked;

        public PrimaryScreenSnapshot(
                String packageName,
                List<int[]> overlayRects,
                List<com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox> nodeTextBoxes,
                long capturedAtMs,
                boolean sensitiveBlocked) {
            this.packageName = packageName == null ? "" : packageName;
            this.overlayRects = overlayRects == null ? java.util.Collections.emptyList() : overlayRects;
            this.nodeTextBoxes = nodeTextBoxes == null ? java.util.Collections.emptyList() : nodeTextBoxes;
            this.capturedAtMs = capturedAtMs;
            this.sensitiveBlocked = sensitiveBlocked;
        }
    }

    /**
     * 截屏瞬间调用：单次 {@code getWindows()} 同步取出主应用窗口、遮挡区与可见节点。
     * fail-closed：敏感页/待重试时禁用节点采集（sensitiveBlocked=true），仅保留遮挡框供纯 OCR 过滤。
     */
    public static PrimaryScreenSnapshot capturePrimaryScreenSnapshot() {
        long now = System.currentTimeMillis();
        java.lang.ref.WeakReference<SelectToSpeakService> ref = sInstance;
        SelectToSpeakService service = ref != null ? ref.get() : null;
        if (service == null) return null;
        com.example.budgetapp.util.autotrack.AccessibilityRootSelector.PrimaryWindowSelection sel = null;
        try {
            sel = com.example.budgetapp.util.autotrack.AccessibilityRootSelector
                    .pickPrimaryAppWindowAndOverlays(service, service.getPackageName());
            List<int[]> overlays = new ArrayList<>();
            for (android.graphics.Rect r : sel.overlayRects) {
                if (r != null && !r.isEmpty()) {
                    overlays.add(new int[]{r.left, r.top, r.right, r.bottom});
                }
            }
            if (sel.root == null) {
                return new PrimaryScreenSnapshot(sel.packageName, overlays,
                        java.util.Collections.emptyList(), now, false);
            }
            com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                    com.example.budgetapp.util.autotrack.SensitivePageGuard.analyzeSensitiveNode(sel.root);
            if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                return new PrimaryScreenSnapshot(sel.packageName, overlays,
                        java.util.Collections.emptyList(), now, true);
            }
            List<com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox> boxes = new ArrayList<>();
            collectNodeTextBoxes(sel.root, 0, boxes, new int[]{0});
            return new PrimaryScreenSnapshot(sel.packageName, overlays, boxes, now, false);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (sel != null && sel.root != null && android.os.Build.VERSION.SDK_INT < 33) {
                try {
                    sel.root.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * 兼容旧入口：与 {@link #capturePrimaryScreenSnapshot()} 同口径返回主窗口可见节点。
     */
    public static List<com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox>
    getCurrentScreenNodeTextBoxes() {
        PrimaryScreenSnapshot snapshot = capturePrimaryScreenSnapshot();
        return snapshot == null ? java.util.Collections.emptyList() : snapshot.nodeTextBoxes;
    }

    private static void collectNodeTextBoxes(
            AccessibilityNodeInfo node, int depth,
            List<com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox> out,
            int[] visited) {
        if (node == null || depth > 40 || visited[0] >= 800 || out.size() >= 200) return;
        visited[0]++;
        try {
            if (node.isVisibleToUser()) {
                CharSequence rawText = node.getText();
                String text = rawText == null ? "" : rawText.toString().trim();
                if (!text.isEmpty() && text.length() <= 120) {
                    android.graphics.Rect rect = new android.graphics.Rect();
                    node.getBoundsInScreen(rect);
                    if (rect.right > rect.left + 4 && rect.bottom > rect.top + 4) {
                        out.add(new com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox(
                                text, rect.left, rect.top, rect.right, rect.bottom));
                    }
                }
            }
            int count = node.getChildCount();
            for (int i = 0; i < count && visited[0] < 800 && out.size() < 200; i++) {
                AccessibilityNodeInfo child = null;
                try {
                    child = node.getChild(i);
                    if (child != null && !child.equals(node)) {
                        collectNodeTextBoxes(child, depth + 1, out, visited);
                    }
                } finally {
                    if (child != null && android.os.Build.VERSION.SDK_INT < 33) {
                        try {
                            child.recycle();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean requestManualScreenshotScan() {
        java.lang.ref.WeakReference<SelectToSpeakService> ref = sInstance;
        SelectToSpeakService service = ref != null ? ref.get() : null;
        if (service == null) return false;
        service.performManualScreenshotScan();
        return true;
    }

    private void performManualScreenshotScan() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            }
        } catch (Throwable ignored) {
        }
        handler.postDelayed(() -> {
            try {
                String currentPackage = "";
                AccessibilityNodeInfo root = null;
                try {
                    root = getRootInActiveWindow();
                    if (root != null) {
                        com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                                com.example.budgetapp.util.autotrack.SensitivePageGuard
                                        .analyzeSensitiveNode(root);
                        if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                            if (sa.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                                com.example.budgetapp.util.AutoTrackLogManager.addLog(
                                        "manual_notif",
                                        "手动截图记账拦截：当前为敏感页面（" + sa.reason + "）");
                            }
                            return;
                        }
                        if (root.getPackageName() != null) {
                            currentPackage = root.getPackageName().toString();
                        }
                    }
                } catch (Throwable ignored) {
                    return;
                } finally {
                    recycleQuietly(root);
                }
                final String pkg = currentPackage;
                final String capturedClassName = lastScanClassName == null ? "" : lastScanClassName;
                final String pageKey = "manual_notif|" + System.currentTimeMillis();
                com.example.budgetapp.util.AutoTrackLogManager.addLog(
                        pkg.isEmpty() ? "manual_notif" : pkg,
                        "手动截图记账触发，开始请求无障碍截屏 OCR");
                final java.util.List<com.example.budgetapp.util.autotrack.ChannelRule> matchedChannels =
                        pkg.isEmpty() ? java.util.Collections.emptyList()
                                : com.example.budgetapp.util.autotrack.ChannelRegistry.forPackage(pkg);
                final com.example.budgetapp.util.autotrack.ChannelRule channel =
                        matchedChannels.isEmpty() ? null : matchedChannels.get(0);
                boolean accepted = com.example.budgetapp.util.autotrack.ScreenOcrFallback.requestOcrFallback(
                        this, channel, pkg, pageKey,
                        new com.example.budgetapp.util.autotrack.ScreenOcrFallback.Callback() {
                            @Override
                            public void onResult(com.example.budgetapp.util.autotrack.ParsedBill bill,
                                                 String engineLabel, long elapsedMs) {
                                handler.post(() -> {
                                    if (bill == null) return;
                                    if (!isOcrResultPageStillSafeAndCurrent(
                                            pkg, capturedClassName, "手动截图记账 OCR")) return;
                                    try {
                                        deliverUnifiedBill(channel, pkg, bill, "manual_screenshot_ocr",
                                                "手动截图记账 (" + engineLabel + ")", bill.rawText);
                                    } catch (Throwable t) {
                                        Log.w(TAG, "manual screenshot deliverUnifiedBill failed", t);
                                    }
                                });
                            }
                        });
                if (!accepted) {
                    com.example.budgetapp.util.AutoTrackLogManager.addLog(
                            pkg.isEmpty() ? "manual_notif" : pkg,
                            "手动截图记账未执行：无障碍截屏能力不可用或离线 OCR 组件未安装");
                    android.widget.Toast.makeText(
                            getApplicationContext(),
                            "截图记账不可用：请确认已开启无障碍截屏并安装离线 OCR 组件",
                            android.widget.Toast.LENGTH_SHORT
                    ).show();
                }
            } catch (Throwable t) {
                Log.w(TAG, "performManualScreenshotScan failed", t);
            }
        }, 350L);
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        sInstance = new java.lang.ref.WeakReference<>(this);
        // A-16：服务重连时清理上一次会话残留的运行态，避免旧弹窗锁/旧签名/旧页面类名跨会话生效。
        resetRuntimeState();
        config = new AssistantConfig(this);
        KeywordManager.initDefaults(this);

        try {
            AppDatabase db = AppDatabase.getDatabase(getApplicationContext());
            dao = db.transactionDao();
            // 已移除常驻通知，改为可选的AI记账通知
            // startForegroundNotification();
        } catch (Exception e) {
            Log.e(TAG, "Service init failed", e);
        }
        restoreConfirmationRecovery(getApplicationContext());
        registerScreenWakeReceiver();
    }

    private void registerScreenWakeReceiver() {
        if (screenWakeReceiverRegistered) return;
        try {
            if (screenWakeReceiver == null) {
                screenWakeReceiver = new android.content.BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null) return;
                        String action = intent.getAction();
                        if (!Intent.ACTION_SCREEN_ON.equals(action)
                                && !Intent.ACTION_USER_PRESENT.equals(action)) {
                            return;
                        }
                        if (!isScreenReadyForConfirm(context)) return;
                        synchronized (PENDING_CONFIRM_LOCK) {
                            if (PENDING_CONFIRM_QUEUE.isEmpty()) return;
                        }
                        scheduleNextPendingConfirmation();
                    }
                };
            }
            android.content.IntentFilter filter = new android.content.IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenWakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenWakeReceiver, filter);
            }
            screenWakeReceiverRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "registerScreenWakeReceiver failed", t);
        }
    }

    private void unregisterScreenWakeReceiver() {
        if (!screenWakeReceiverRegistered || screenWakeReceiver == null) return;
        try {
            unregisterReceiver(screenWakeReceiver);
        } catch (Throwable ignored) {
        } finally {
            screenWakeReceiverRegistered = false;
        }
    }

    private static boolean isScreenReadyForConfirm(Context context) {
        if (context == null) return true;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) context.getApplicationContext()
                    .getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return false;
            android.app.KeyguardManager km = (android.app.KeyguardManager) context.getApplicationContext()
                    .getSystemService(Context.KEYGUARD_SERVICE);
            return km == null || !km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean shouldLogSkipThrottled(String key) {
        long now = SystemClock.elapsedRealtime();
        synchronized (SKIP_LOG_LAST_TIMES) {
            Long last = SKIP_LOG_LAST_TIMES.get(key);
            if (last != null && now >= last && now - last < SKIP_LOG_THROTTLE_MS) {
                return false;
            }
            SKIP_LOG_LAST_TIMES.put(key, now);
            return true;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) {
            return;
        }

        String packageName = event.getPackageName().toString();

        // 1. 自己的应用包名始终跳过（防止在自己 App 内无限循环或套娃）
        if (getPackageName().equals(packageName)) {
            return;
        }

        // 1.1 系统界面 / 选择器不属于业务 App，跳过（不是应用白名单，所有第三方 App 都监听）
        if (SKIP_SYSTEM_PACKAGES.contains(packageName)) {
            return;
        }

        if (config == null) config = new AssistantConfig(this);
        if (!config.isEnabled()) return;

        // 1.2 运行期动态监听范围判定（默认智能白名单，可随时切回全部第三方应用）
        if (!com.example.budgetapp.util.autotrack.AutoTrackPackagePolicy.shouldMonitorPackage(
                this, packageName, config, getPackageName(), SKIP_SYSTEM_PACKAGES)) {
            return;
        }

        // 诊断统计：只统计通过开关后真正被处理的事件回调数
        countEventForRate();

        if (isWindowShowing) {
            boolean hasActiveDraft = com.example.budgetapp.ui.AutoTrackConfirmState
                    .getInstance().active;
            boolean actuallyActive = hasActiveDraft || isConfirmActivityVisible
                    || com.example.budgetapp.ui.MinimizedAutoTrackHandle.isShowing()
                    || (SystemClock.elapsedRealtime() - lastWindowLaunchTime) < 1500L;
            if (actuallyActive) {
                return;
            }
            // Only clear a stale display lock when there is no live confirmation draft to recover.
            isWindowShowing = false;
        }

        // 记录窗口 Activity 类名，供统一管道做 Activity 级路由。
        // 只有 TYPE_WINDOW_STATE_CHANGED 的 className 才是 Activity；
        // 内容变化事件（如抖音视频流的 RecyclerView/FrameLayout/SeekBar）会把类名写成 View，
        // 若一并采纳会导致页面 key 抖动、冷却失效和「Activity 已切换」误判。
        // A-11：包名变化时丢弃上一次的 Activity 类名，避免跨应用复用陈旧 className 造成路由错误。
        if (!packageName.equals(lastEventPackageName)) {
            lastEventPackageName = packageName;
            lastScanClassName = "";
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            try {
                CharSequence cls = event.getClassName();
                lastScanClassName = cls != null ? cls.toString() : "";
            } catch (Exception ignored) {
                // 取不到类名时清空旧值，避免复用上一个页面的类名
                lastScanClassName = "";
            }
            // A-06：微信验证弹窗过渡检测只在窗口切换事件上执行，且内部遍历有深度/节点上限。
            // 该方法在 onAccessibilityEvent 内同步执行、不持有事件对象，无需拷贝快照；
            // 若后续改为异步处理，应在投递异步任务前再拷贝事件。
            if ("com.tencent.mm".equals(packageName) && !isWindowShowing) {
                try {
                    detectWeChatVerifyTransitionFromEvent(event);
                } catch (Throwable t) {
                    Log.w(TAG, "detectWeChatVerifyTransitionFromEvent failed", t);
                }
            }
        }

        // 通话中跳过识屏与确认触发（含来电/去电/微信语音视频/会议类页面）。
        if (com.example.budgetapp.util.autotrack.CallStateGuard.isInVoiceOrVideoCall(
                this, lastScanClassName)) {
            return;
        }

        if (!scanPending) {
            scanPending = true;
            boolean isFast = com.example.budgetapp.util.autotrack.AutoTrackPackagePolicy.isFastChannel(packageName);
            long minInterval = isFast ? MIN_SCAN_INTERVAL_MS : OTHER_PKG_MIN_SCAN_INTERVAL_MS;
            long delay = isFast ? FAST_SCAN_DEBOUNCE_MS : OTHER_PKG_SCAN_DEBOUNCE_MS;
            long sinceLast = SystemClock.elapsedRealtime() - lastScanStartTime;
            if (lastScanStartTime > 0 && sinceLast < minInterval) {
                delay = Math.max(delay, minInterval - sinceLast);
            }
            handler.postDelayed(scanRunnable, delay);
        }
    }

    // ==================== 统一规则管道 ====================

    // 不在 accessibility_service_config.xml / serviceInfo.packageNames 中写死包名列表：
    // 统一在运行时交由 AutoTrackPackagePolicy 动态放行（默认宽松智能白名单，可随时切回全部第三方应用）。

    /**
     * 最近一次无障碍事件的窗口类名（Activity）。
     *
     * <p>用于统一管道的 Activity 级路由：同一包名下注册了多个渠道时（如京东商城 / 京东金融），
     * 需要按 Activity 门控择一。AccessibilityNodeInfo 不暴露 Activity 名，
     * 只能从 {@link AccessibilityEvent#getClassName()} 取得。</p>
     *
     * <p>验证依据：改动清单 V8。</p>
     */
    private String lastScanClassName = "";
    private String lastEventPackageName = "";

    /** 统一管道的重复账单判定窗口（毫秒）。出处：附件2 base2_report.md B2-13「1 分钟以内」。 */
    private static final long AUTO_TRACK_DUPLICATE_WINDOW_MS =
            com.example.budgetapp.util.autotrack.DecisionEngine.DUPLICATE_WINDOW_MS;

    /** 上一条自动记账的金额/方向/账户（单调时钟窗口），用于重复账单判定，不受系统校时影响。 */
    private double lastAutoAmount = -1d;
    private long lastAutoElapsed = 0L;
    private int lastAutoType = -1;
    private int lastAutoAssetId = -1;

    private static final String PREF_PROMPT_SIG = "autotrack_prompt_sig";
    private static final String PREF_PROMPT_TIME = "autotrack_prompt_time";
    private static final int MAX_PROMPT_SUPPRESS_ENTRIES = 32;

    /** 有界 LRU 分级 TTL 展示后抑制表：替代原单槽内存签名记录，A/B 连续弹窗不再互相覆盖抑制记录。 */
    private static final com.example.budgetapp.util.autotrack.PromptSuppressTable PROMPT_SUPPRESS_TABLE =
            new com.example.budgetapp.util.autotrack.PromptSuppressTable(MAX_PROMPT_SUPPRESS_ENTRIES);

    /**
     * 计算确认项的稳定业务去重键与展示后抑制 TTL（去掉易抖动的全页文本哈希与粗粒度「金额|方向」跨源键）。
     * 批次项由 ConfirmDedupPolicy 自动保留独立身份；禁止把取消后的抑制持久化为跨重启长时黑名单。
     */
    private static com.example.budgetapp.util.autotrack.ConfirmDedupPolicy.Decision buildConfirmDedupDecision(
            com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item) {
        com.example.budgetapp.util.autotrack.ConfirmDedupPolicy.Input in =
                new com.example.budgetapp.util.autotrack.ConfirmDedupPolicy.Input();
        if (item != null) {
            in.packageName = item.packageName;
            in.amount = item.amount;
            in.type = item.type;
            in.counterparty = item.fingerprintCounterparty != null
                    && !item.fingerprintCounterparty.trim().isEmpty()
                    ? item.fingerprintCounterparty
                    : (item.merchant != null && !item.merchant.trim().isEmpty() ? item.merchant : item.note);
            in.transactionTime = item.transactionTime;
            in.timePrecision = item.fingerprintTimePrecision;
            in.orderId = item.fingerprintOrderId;
            in.transactionId = item.fingerprintTransactionId;
            in.currencySymbol = item.currencySymbol;
            in.batchIndex = item.batchIndex;
            in.disableFingerprint = item.disableFingerprint;
            in.sourceText = item.sourceText;
        }
        String pkg = item != null && item.packageName != null ? item.packageName : "";
        try {
            in.visitTag = com.example.budgetapp.util.autotrack.PaymentVisitTracker
                    .visitTag(pkg, System.currentTimeMillis());
        } catch (Throwable t) {
            in.visitTag = pkg;
        }
        return com.example.budgetapp.util.autotrack.ConfirmDedupPolicy.evaluate(in);
    }

    /**
     * 展示后防回弹抑制查询：先查内存有界 LRU 抑制表（支持多条并存与各自分级 TTL），
     * 再查 SharedPreferences 最后展示单条记录的墙钟兜底（覆盖进程重启后立即回到原页的场景）。
     */
    private static boolean isSamePagePromptSuppressed(Context ctx, String sig, long ttlMs, long nowElapsed) {
        if (sig == null || sig.isEmpty() || ttlMs <= 0L) return false;
        if (PROMPT_SUPPRESS_TABLE.isSuppressed(sig, nowElapsed)) return true;
        if (ctx == null) return false;
        try {
            SharedPreferences p = ctx.getApplicationContext()
                    .getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            if (sig.equals(p.getString(PREF_PROMPT_SIG, ""))) {
                long dt = System.currentTimeMillis() - p.getLong(PREF_PROMPT_TIME, 0L);
                if (dt >= 0L && dt < ttlMs) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void rememberPromptSignature(Context ctx, String sig, long ttlMs, long nowElapsed) {
        if (sig == null || sig.isEmpty()) return;
        PROMPT_SUPPRESS_TABLE.remember(sig, nowElapsed, ttlMs);
        if (ctx == null) return;
        try {
            ctx.getApplicationContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit()
                    .putString(PREF_PROMPT_SIG, sig)
                    .putLong(PREF_PROMPT_TIME, System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * 统一规则管道：触发 → 路由 → 解析 → 决策 → 落库。
     *
     * <p>命中并完成记账返回 true，未命中返回 false 交由原有逻辑兜底。</p>
     *
     * <p>当渠道命中但无障碍节点文本缺失/解析不出有效账单时，尝试走
     * {@link com.example.budgetapp.util.autotrack.ScreenOcrFallback} 的离线截图 OCR 兜底；
     * 若当前环境支持并已接管本次页面，返回 true 避免旧泛化逻辑重复弹窗。</p>
     *
     * <p>规则依据：apk_analysis/自动记账规则汇总报告.md 第三节；
     * 渠道规则见 util/autotrack/ChannelRegistry（逐字取自四份反编译报告的「已确认」项）。</p>
     */
    /**
     * 判断是否为「微信支付」公众号历史消息列表流页面（非单笔账单详情页）。
     * 底部固定菜单包含「我的账单」「支付服务」，并伴随「切换到发消息」或「优惠」。
     */
    private static boolean isWeChatPayMessageStream(String packageName, java.util.List<String> rawLines) {
        if (!"com.tencent.mm".equals(packageName) || rawLines == null || rawLines.isEmpty()) {
            return false;
        }
        boolean hasMyBills = false;
        boolean hasPayService = false;
        boolean hasSwitchToMsg = false;
        boolean hasOffers = false;
        for (String line : rawLines) {
            if (line == null) continue;
            String t = line.trim();
            if ("我的账单".equals(t)) {
                hasMyBills = true;
            } else if ("支付服务".equals(t)) {
                hasPayService = true;
            } else if ("切换到发消息".equals(t)) {
                hasSwitchToMsg = true;
            } else if ("优惠".equals(t)) {
                hasOffers = true;
            } else if (t.contains("优惠券即将过期") || t.contains("过期券数")) {
                return true;
            }
            if (hasMyBills && hasPayService && (hasSwitchToMsg || hasOffers)) {
                return true;
            }
        }
        return false;
    }

    private boolean ignoreWeChatNonBillListPage(AccessibilityNodeInfo rootNode) {
        if (rootNode == null) return false;
        java.util.List<String> rawLines = com.example.budgetapp.util.autotrack.NodeTextCollector
                .collectBoth(snapshotFor(rootNode)).allLines;
        if (isWeChatPayMessageStream("com.tencent.mm", rawLines)
                || isWeChatMainTabList("com.tencent.mm", rawLines)) {
            return true;
        }
        return com.example.budgetapp.util.autotrack.ParsedBill.isBillListPage(
                String.join("\n", rawLines));
    }

    /**
     * 判断是否为微信主界面底部 Tab 列表页（含「微信」「通讯录」「发现」「我」）。
     * 聊天列表中的「微信支付」会话摘要（如「已支付¥12.00」）是历史预览，不应触发自动记账。
     */
    /** 主线程逐行扫描时复用预编译 Pattern，避免每行 String.matches 重新编译正则。 */
    private static final java.util.regex.Pattern WECHAT_TAB_COUNT_PATTERN =
            java.util.regex.Pattern.compile("微信[（(]\\d+[)）]");

    public static boolean isWeChatMainTabList(String packageName, java.util.List<String> rawLines) {
        if (!"com.tencent.mm".equals(packageName) || rawLines == null || rawLines.isEmpty()) {
            return false;
        }
        boolean hasWeChat = false;
        boolean hasContacts = false;
        boolean hasDiscover = false;
        boolean hasMe = false;
        boolean hasListChrome = false;
        for (String line : rawLines) {
            if (line == null) continue;
            String t = line.trim();
            if ("微信".equals(t) || WECHAT_TAB_COUNT_PATTERN.matcher(t).matches()) {
                hasWeChat = true;
            } else if ("通讯录".equals(t)) {
                hasContacts = true;
            } else if ("发现".equals(t)) {
                hasDiscover = true;
            } else if ("我".equals(t)) {
                hasMe = true;
            } else if ("正在加载…".equals(t) || "正在加载...".equals(t)
                    || "更多功能".equals(t) || "搜索".equals(t)) {
                hasListChrome = true;
            }
            int tabCount = (hasWeChat ? 1 : 0) + (hasContacts ? 1 : 0)
                    + (hasDiscover ? 1 : 0) + (hasMe ? 1 : 0);
            // 主界面需四个 Tab 齐全，或至少 2 个 Tab + 列表页特征词（刷新瞬态）；
            // 避免把只含「微信/通讯录/我」的普通聊天页误判为主界面。
            if (tabCount >= 4 || (tabCount >= 2 && hasListChrome)) {
                return true;
            }
        }
        return false;
    }

    private boolean tryUnifiedPipeline(AccessibilityNodeInfo rootNode, String packageName) {
        if (rootNode == null || packageName == null || packageName.isEmpty()) return false;

        // 1. 路由：按包名 + Activity 类名选出渠道规则（V8：改为从事件取类名，不再只靠包名）。
        //    未注册渠道（如农行/建行等银行 App）返回 null，不按包名白名单拦截，
        //    继续以 channel=null 进入通用解析（银行交易详情规则）与 OCR 兜底。
        com.example.budgetapp.util.autotrack.ChannelRule channel =
                com.example.budgetapp.util.autotrack.ChannelRouter.route(packageName, lastScanClassName);

        // 2. 采集节点文本：一次遍历同时得到「text+desc」与「仅 text」两份行列表
        //    - rawLines（含 contentDescription）：用于列表页/状态词等页面级判定
        //    - valueLines（仅 text）：用于金额/商户/账户等字段提取，避免图标 desc 干扰
        com.example.budgetapp.util.autotrack.NodeTextCollector.CollectedLines collected =
                com.example.budgetapp.util.autotrack.NodeTextCollector.collectBoth(snapshotFor(rootNode));
        java.util.List<String> rawLines = collected.allLines;
        java.util.List<String> valueLines = collected.textOnlyLines;
        // 微信支付公众号消息流（底部菜单含「我的账单 / 支付服务 / 优惠 / 切换到发消息」）或
        // 微信主界面聊天列表（底部 Tab 含「微信 / 通讯录 / 发现 / 我」）只用于浏览历史消息/会话摘要，
        // 直接吞掉本次扫描，避免误弹确认窗或继续走 OCR / scanAndAnalyze。
        if (isWeChatPayMessageStream(packageName, rawLines)
                || isWeChatMainTabList(packageName, rawLines)
                || com.example.budgetapp.util.autotrack.ParsedBill.isBillListPage(
                        String.join("\n", rawLines))) {
            logHitSource(packageName, "统一管道");
            return true;
        }
        String text = com.example.budgetapp.util.autotrack.NodeTextCollector
                .joinCleaned(rawLines);
        com.example.budgetapp.metrics.AutoTrackDiagnostics.beginScan(
                this, packageName, text == null ? 0 : text.length(), rawLines.size());

        // 3. 解析：状态词判方向、金额、商户、时间（带 Context 以启用 TimeExp 全量正则兜底）
        //    传 lines 以启用「标签 → 值」配对（附件4 各 action 类的核心提取方式）。
        //    ⚠ 整页文本的正则解析耗时不可控（线上出现主线程 Matcher.find 卡死 5s+ 触发 ANR，进程被系统重启），
        //    因此节点文本非空时把 parse 投递到后台单线程执行，完成后回主线程继续确认/OCR/后续兜底链路。
        final String capturedClassName = lastScanClassName == null ? "" : lastScanClassName;
        if (text != null && !text.isEmpty()) {
            // 轻量账单信号预筛：完全不含账单线索的非账单页不提交整页正则解析，直接交给后续规则处理。
            if (!com.example.budgetapp.util.autotrack.UnifiedPipelinePrefilter
                    .shouldSubmitParse(channel, text, valueLines, rawLines)) {
                return false;
            }
            submitUnifiedParse(channel, packageName, text, rawLines, valueLines, capturedClassName);
            return true;
        }

        // 4. 节点文本缺失：保留原有的短时渐进重试与 OCR 兜底（轻量，不涉及整页正则解析）。
        return continueUnifiedPipelineWithoutText(channel, packageName, text, rawLines, valueLines,
                rootNode, capturedClassName);
    }

    /**
     * 后台执行统一管道的整页文本解析，完成后回主线程走确认 / OCR 兜底 / 后续规则。
     * 同一时刻只允许一个解析任务在途；在途期间到达的扫描事件只记跳过标记，结果回来后补扫一次。
     */
    private void submitUnifiedParse(final com.example.budgetapp.util.autotrack.ChannelRule channel,
                                    final String packageName,
                                    final String text,
                                    final java.util.List<String> rawLines,
                                    final java.util.List<String> valueLines,
                                    final String capturedClassName) {
        if (!unifiedParseInFlight.compareAndSet(false, true)) {
            unifiedParseSkippedWhileInFlight = true;
            return;
        }
        try {
            UNIFIED_PARSE_EXECUTOR.execute(() -> {
                com.example.budgetapp.util.autotrack.ParsedBill bill = null;
                try {
                    bill = com.example.budgetapp.util.autotrack.ParsedBill.Parser.parse(
                            this, channel, text, rawLines, valueLines);
                    // 安全阀：部分 WebView/自绘控件只在 contentDescription 提供文本（如招行交易详情把
                    // 「支出 / 收入」放在 Image 的 contentDescription 里），仅 text 行解析失败时，
                    // 只要 rawLines 有非图标/按钮噪声的新增行，就用含 desc 的完整行重解析一次。
                    // 门控不再猜增量行内容（金额/数字关键词白名单会漏掉方向词），详见 BillVocabulary。
                    boolean parsedOk = bill != null && bill.isValid() && bill.hasBillEvidence();
                    if (!parsedOk) {
                        boolean hasExtraRawLines =
                                com.example.budgetapp.util.autotrack.UnifiedPipelinePrefilter
                                        .shouldRetryWithRawLines(valueLines, rawLines);
                        if (hasExtraRawLines) {
                            com.example.budgetapp.util.autotrack.ParsedBill fallback =
                                    com.example.budgetapp.util.autotrack.ParsedBill.Parser.parse(
                                            this, channel, text, rawLines, null);
                            boolean fallbackOk = fallback != null && fallback.isValid()
                                    && fallback.hasBillEvidence();
                            com.example.budgetapp.metrics.AutoTrackDiagnostics
                                    .recordValueLinesFallback(this, packageName, fallbackOk);
                            if (fallbackOk) {
                                bill = fallback;
                                if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                                    com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                                            "统一管道：仅 text 行提取失败，已回退含 contentDescription 行重解析成功");
                                }
                            }
                        } else {
                            // 首轮失败、rawLines 又没有可用增量行：把「跳过回退」显式记下来，
                            // 避免像历史门控漏词那样整条失败链路在日志里完全无声。
                            com.example.budgetapp.metrics.AutoTrackDiagnostics
                                    .recordValueLinesFallbackSkipped(this, packageName);
                            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                                int extra = com.example.budgetapp.util.autotrack.UnifiedPipelinePrefilter
                                        .countExtraRawLines(valueLines, rawLines);
                                String sample = com.example.budgetapp.util.autotrack.UnifiedPipelinePrefilter
                                        .describeExtraRawLines(valueLines, rawLines);
                                com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                                        "统一管道：仅 text 行提取失败，含 desc 增量行 " + extra
                                                + " 条（去重后），有效增量行 0 条，跳过回退" + sample);
                            }
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "统一管道后台解析失败", t);
                }
                final com.example.budgetapp.util.autotrack.ParsedBill parsed = bill;
                handler.post(() -> {
                    unifiedParseInFlight.set(false);
                    boolean skipped = unifiedParseSkippedWhileInFlight;
                    unifiedParseSkippedWhileInFlight = false;
                    if (config == null || !config.isEnabled()) return;
                    finishUnifiedParse(parsed, channel, packageName, text, rawLines, valueLines,
                            capturedClassName, skipped);
                });
            });
        } catch (Throwable t) {
            unifiedParseInFlight.set(false);
            Log.w(TAG, "统一管道提交后台解析失败", t);
            finishUnifiedParse(null, channel, packageName, text, rawLines, valueLines,
                    capturedClassName, false);
        }
    }

    /** 后台解析完成（主线程）：按结果走确认、OCR 兜底，或交回后续规则继续扫描。 */
    private void finishUnifiedParse(com.example.budgetapp.util.autotrack.ParsedBill bill,
                                    com.example.budgetapp.util.autotrack.ChannelRule channel,
                                    String packageName,
                                    String text,
                                    java.util.List<String> rawLines,
                                    java.util.List<String> valueLines,
                                    String capturedClassName,
                                    boolean skippedWhileInFlight) {
        if (bill != null && bill.isValid() && bill.hasBillEvidence()) {
            // 异步解析完成时页面可能已切走或进入敏感页，投递确认前校验当前前台包名/类名并复查敏感守卫。
            if (!isUnifiedResultPageStillCurrent(packageName, capturedClassName)) {
                return;
            }
            com.example.budgetapp.metrics.AutoTrackDiagnostics
                    .recordParseResult(this, packageName, true);
            String multilineText = String.join("\n", rawLines);
            if (deliverUnifiedBill(channel, packageName, bill, "a11y_confirm", "统一管道", multilineText)) {
                logHitSource(packageName, "统一管道");
                return;
            }
            resumeTrailingScanAfterUnifiedPipeline(packageName, capturedClassName, skippedWhileInFlight);
            return;
        }

        // 账单列表/汇总页即使解析失败也不得转截屏 OCR 或无感 AI 兜底，避免误抓月度汇总金额。
        String rawMultiline = (rawLines == null || rawLines.isEmpty()) ? text : String.join("\n", rawLines);
        if (com.example.budgetapp.util.autotrack.ParsedBill.isBillListPage(rawMultiline)) {
            com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOutcome(
                    this, packageName, "SKIPPED", "账单列表页");
            return;
        }

        // 页面有可读文本却没有任何账单特征：不是账单页（如抖音视频流），
        // 不进入截屏 OCR，避免把视频画面里的数字误当成账单。
        if (channel != null) {
            if (!channel.hasBillSignal(text)) {
                resumeTrailingScanAfterUnifiedPipeline(packageName, capturedClassName, skippedWhileInFlight);
                return;
            }
        } else {
            // 未注册渠道（如银行 App）的通用路径：节点文本里已有「收支详情 / 交易详情」
            // 标题或交易字段线索，但金额/方向未解析完整时，允许进入 OCR 兜底补全。
            java.util.List<String> hintLines =
                    (valueLines != null && !valueLines.isEmpty()) ? valueLines : rawLines;
            com.example.budgetapp.util.autotrack.BankDetailRules.Evidence hint =
                    com.example.budgetapp.util.autotrack.BankDetailRules.detect(hintLines);
            if (!com.example.budgetapp.util.autotrack.BankDetailRules.hasOcrFallbackHint(hint)) {
                resumeTrailingScanAfterUnifiedPipeline(packageName, capturedClassName, skippedWhileInFlight);
                return;
            }
        }
        com.example.budgetapp.metrics.AutoTrackDiagnostics
                .recordParseResult(this, packageName, false);

        // 节点文本非空但解析失败：转截屏 OCR 兜底补全。
        final com.example.budgetapp.util.autotrack.ChannelRule routedChannel = channel;
        final String pageKey = packageName + "|" + capturedClassName;
        boolean ocrTakenOver = com.example.budgetapp.util.autotrack.ScreenOcrFallback.requestOcrFallback(
                this, routedChannel, packageName, pageKey,
                new com.example.budgetapp.util.autotrack.ScreenOcrFallback.Callback() {
                    @Override
                    public void onResult(com.example.budgetapp.util.autotrack.ParsedBill bill,
                                         String engineLabel, long elapsedMs) {
                        // 回调在 OCR 工作线程，切回主线程后再读当前窗口/状态并进入确认流程。
                        handler.post(() -> {
                            if (config == null || !config.isEnabled()) return;
                            // A confirmation sheet may already be open. Keep this OCR result;
                            // deliverUnifiedBill forwards it to the shared confirmation queue.
                            String currentPackage = "";
                            AccessibilityNodeInfo currentRoot = null;
                            try {
                                currentRoot = getRootInActiveWindow();
                                if (currentRoot != null) {
                                    // A-08：OCR 异步结果到达时页面可能已切到密码/验证码页，必须重新做敏感页校验。
                                    // 非 CLEAR（明确敏感或瞬时读取异常/超预算）均 fail-closed 丢弃本次 OCR 结果，不弹确认窗；
                                    // 但只有明确 SENSITIVE 才写敏感页日志，读取异常不写误导性“敏感页”日志。
                                    com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                                            com.example.budgetapp.util.autotrack.SensitivePageGuard
                                                    .analyzeSensitiveNode(currentRoot);
                                    if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                                        if (sa.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                                            logOcrFallback(packageName, "OCR 兜底结果到达时当前页已变敏感页（"
                                                    + sa.reason + "），丢弃结果");
                                        } else {
                                            Log.d(TAG, "OCR 兜底结果到达时当前页节点暂不可完整读取，安全丢弃（非敏感标记）");
                                        }
                                        return;
                                    }
                                    if (currentRoot.getPackageName() != null) {
                                        currentPackage = currentRoot.getPackageName().toString();
                                    }
                                }
                            } catch (Throwable ignored) {
                            } finally {
                                recycleQuietly(currentRoot);
                            }
                            boolean confirmOverlayOnTop = isBookaConfirmOverlayOnTop(currentPackage);
                            if (!packageName.equals(currentPackage) && !confirmOverlayOnTop) {
                                logOcrFallback(packageName, "OCR 兜底结果到达时页面已切换（当前="
                                        + currentPackage + "），丢弃结果");
                                return;
                            }
                            String currentClassName = lastScanClassName == null ? "" : lastScanClassName;
                            if (!confirmOverlayOnTop && !isCompatibleOcrResultClass(packageName, capturedClassName, currentClassName)) {
                                logOcrFallback(packageName, "OCR 兜底结果到达时 Activity 已切换（当前="
                                        + currentClassName + "），丢弃结果");
                                return;
                            }
                            if ("com.eg.android.AlipayGphone".equals(packageName)) {
                                com.example.budgetapp.util.autotrack.AlipayTransferOcrRules
                                        .applyDirectionSign(bill, bill.rawText);
                            }
                            logOcrFallback(packageName, "OCR 兜底记账（" + engineLabel + "，"
                                    + elapsedMs + "ms）：" + bill.amount + " 元 / "
                                    + (bill.type == 1 ? "收入" : "支出") + " / " + bill.merchant);
                            deliverUnifiedBill(routedChannel, packageName, bill,
                                    "a11y_ocr_confirm", "统一管道·OCR兜底", bill.rawText);
                        });
                    }
                });
        if (ocrTakenOver) {
            logHitSource(packageName, "统一管道");
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                        "统一管道：节点文本不足或解析失败，转 OCR 兜底（nodeChars="
                                + (text == null ? 0 : text.length()) + "）");
            }
        } else if (!(routedChannel != null
                && maybeTriggerSeamlessAiFallback(routedChannel, packageName, capturedClassName, "parse_failed"))) {
            resumeTrailingScanAfterUnifiedPipeline(packageName, capturedClassName, skippedWhileInFlight);
        }
    }

    /** 文本为空的统一管道分支：原逻辑（微信不可读短重试 / 节点渐进重试 / OCR 兜底），不涉及整页解析。 */
    private boolean continueUnifiedPipelineWithoutText(
            com.example.budgetapp.util.autotrack.ChannelRule channel,
            String packageName,
            String text,
            java.util.List<String> rawLines,
            java.util.List<String> valueLines,
            AccessibilityNodeInfo rootNode,
            String capturedClassName) {
        // 4. 节点文本缺失或解析失败：先做短时渐进重试（300/600/900ms），避免页面动画未完成就提前截屏 OCR。
        //    微信 8.0.81+ 页面节点被保护时「有子节点但全树无 text/desc」：
        //    保留一次 300ms 短重试防「页面加载中误判」，仍无可读文本再转截屏 OCR，避免白等 1.8s。
        final String pageKey = packageName + "|" + capturedClassName;
        boolean wechatUnreadable = false;
        if ((text == null || text.isEmpty()) && "com.tencent.mm".equals(packageName)) {
            int childCount = 0;
            try {
                childCount = rootNode.getChildCount();
            } catch (Throwable ignored) {
            }
            wechatUnreadable = childCount > 0
                    && !com.example.budgetapp.util.autotrack.NodeTextCollector.hasReadableText(snapshotFor(rootNode));
        }
        //    只在渠道命中后触发（未注册渠道仅当节点文本含银行详情线索时才允许进入），
        //    避免普通第三方 App 空文本过渡帧反复触发重试与离线 OCR。
        final com.example.budgetapp.util.autotrack.ChannelRule routedChannel = channel;
        if (routedChannel == null && (text == null || text.trim().isEmpty())) {
            return false;
        }
        if (wechatUnreadable) {
            if (scheduleWeChatUnreadableRetryIfEligible(pageKey)) {
                logHitSource(packageName, "统一管道");
                return true;
            }
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                        "统一管道：微信页面有子节点但无可读文本（疑似节点保护，短重试后仍无文本），转 OCR 兜底");
            }
        } else if ((text == null || text.isEmpty()) && scheduleNodeRetryIfEligible(pageKey)) {
            logHitSource(packageName, "统一管道");
            return true;
        }
        boolean ocrTakenOver = com.example.budgetapp.util.autotrack.ScreenOcrFallback.requestOcrFallback(
                this, routedChannel, packageName, pageKey,
                new com.example.budgetapp.util.autotrack.ScreenOcrFallback.Callback() {
                    @Override
                    public void onResult(com.example.budgetapp.util.autotrack.ParsedBill bill,
                                         String engineLabel, long elapsedMs) {
                        // 回调在 OCR 工作线程，切回主线程后再读当前窗口/状态并进入确认流程。
                        handler.post(() -> {
                            if (config == null || !config.isEnabled()) return;
                            String currentPackage = "";
                            AccessibilityNodeInfo currentRoot = null;
                            try {
                                currentRoot = getRootInActiveWindow();
                                if (currentRoot != null) {
                                    // A-08：OCR 异步结果到达时页面可能已切到密码/验证码页，必须重新做敏感页校验。
                                    // 非 CLEAR（明确敏感或瞬时读取异常/超预算）均 fail-closed 丢弃本次 OCR 结果，不弹确认窗；
                                    // 但只有明确 SENSITIVE 才写敏感页日志，读取异常不写误导性“敏感页”日志。
                                    com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                                            com.example.budgetapp.util.autotrack.SensitivePageGuard
                                                    .analyzeSensitiveNode(currentRoot);
                                    if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                                        if (sa.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                                            logOcrFallback(packageName, "OCR 兜底结果到达时当前页已变敏感页（"
                                                    + sa.reason + "），丢弃结果");
                                        } else {
                                            Log.d(TAG, "OCR 兜底结果到达时当前页节点暂不可完整读取，安全丢弃（非敏感标记）");
                                        }
                                        return;
                                    }
                                    if (currentRoot.getPackageName() != null) {
                                        currentPackage = currentRoot.getPackageName().toString();
                                    }
                                }
                            } catch (Throwable ignored) {
                            } finally {
                                recycleQuietly(currentRoot);
                            }
                            boolean confirmOverlayOnTop = isBookaConfirmOverlayOnTop(currentPackage);
                            if (!packageName.equals(currentPackage) && !confirmOverlayOnTop) {
                                logOcrFallback(packageName, "OCR 兜底结果到达时页面已切换（当前="
                                        + currentPackage + "），丢弃结果");
                                return;
                            }
                            String currentClassName = lastScanClassName == null ? "" : lastScanClassName;
                            if (!confirmOverlayOnTop && !isCompatibleOcrResultClass(packageName, capturedClassName, currentClassName)) {
                                logOcrFallback(packageName, "OCR 兜底结果到达时 Activity 已切换（当前="
                                        + currentClassName + "），丢弃结果");
                                return;
                            }
                            if ("com.eg.android.AlipayGphone".equals(packageName)) {
                                com.example.budgetapp.util.autotrack.AlipayTransferOcrRules
                                        .applyDirectionSign(bill, bill.rawText);
                            }
                            logOcrFallback(packageName, "OCR 兜底记账（" + engineLabel + "，"
                                    + elapsedMs + "ms）：" + bill.amount + " 元 / "
                                    + (bill.type == 1 ? "收入" : "支出") + " / " + bill.merchant);
                            deliverUnifiedBill(routedChannel, packageName, bill,
                                    "a11y_ocr_confirm", "统一管道·OCR兜底", bill.rawText);
                        });
                    }

                    @Override
                    public void onFailure(String reason) {
                        handler.post(() -> {
                            if (config == null || !config.isEnabled()) return;
                            maybeTriggerSeamlessAiFallback(routedChannel, packageName,
                                    capturedClassName, "ocr_failed");
                        });
                    }
                });
        if (ocrTakenOver) {
            logHitSource(packageName, "统一管道");
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                        "统一管道：节点文本不足或解析失败，转 OCR 兜底（nodeChars="
                                + (text == null ? 0 : text.length()) + "）");
            }
            return true;
        }
        if (routedChannel != null
                && maybeTriggerSeamlessAiFallback(routedChannel, packageName, capturedClassName, "empty_tree")) {
            return true;
        }
        return false;
    }

    /**
     * 无感 AI 兜底（仅空节点 / 本地 OCR 解析失败时触发）：先校验当前页仍未切换且非敏感页，
     * 再自动截屏交 AI 识别，结果仍走实时确认窗，绝不静默入账。返回 true 表示已接管本次兜底。
     */
    private boolean maybeTriggerSeamlessAiFallback(
            com.example.budgetapp.util.autotrack.ChannelRule channel,
            String packageName,
            String capturedClassName,
            String trigger) {
        if (channel == null || packageName == null || packageName.isEmpty()) return false;
        if (!com.example.budgetapp.util.autotrack.SeamlessAiFallback.isEnabled(this)) return false;

        final String cls = capturedClassName == null ? "" : capturedClassName;
        final String pageKey = packageName + "|" + cls;
        AccessibilityNodeInfo currentRoot = null;
        java.util.List<String> sceneLines = new java.util.ArrayList<>();
        try {
            currentRoot = getRootInActiveWindow();
            if (currentRoot == null) return false;
            com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                    com.example.budgetapp.util.autotrack.SensitivePageGuard.analyzeSensitiveNode(currentRoot);
            if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                return false;
            }
            CharSequence pkgSeq = currentRoot.getPackageName();
            String currentPkg = pkgSeq == null ? "" : pkgSeq.toString();
            if (!packageName.equals(currentPkg) && !isBookaConfirmOverlayOnTop(currentPkg)) return false;
            sceneLines = com.example.budgetapp.util.autotrack.NodeTextCollector
                    .collectBoth(snapshotFor(currentRoot)).allLines;
        } catch (Throwable t) {
            return false;
        } finally {
            recycleQuietly(currentRoot);
        }

        boolean inCall = com.example.budgetapp.util.autotrack.CallStateGuard
                .isInVoiceOrVideoCall(this, cls);
        com.example.budgetapp.util.autotrack.SeamlessScenePolicy.Evaluation evaluation =
                com.example.budgetapp.util.autotrack.SeamlessScenePolicy.evaluate(
                        packageName, cls, sceneLines, isImeWindowVisible(), inCall);
        switch (evaluation.mode) {
            case DENY:
                if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                    com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                            "无感AI兜底跳过：" + evaluation.reason);
                }
                return false;
            case TRANSITIONAL_RETRY:
                // 支付/加载过渡页：等待页面稳定后再由下一次扫描评估，不立即截屏。
                handler.postDelayed(scanRunnable,
                        com.example.budgetapp.util.autotrack.SeamlessScenePolicy.SETTLE_DELAY_MS);
                return false;
            case SILENT_PROBE:
                if (!com.example.budgetapp.util.autotrack.SeamlessScenePolicy.allowEmptyProbe(
                        pageKey, SystemClock.elapsedRealtime())) {
                    return false;
                }
                return triggerSeamlessNow(packageName, cls, trigger);
            case CONFIRMED_SCENE:
            default:
                com.example.budgetapp.util.autotrack.SeamlessScenePolicy.resetProbe(pageKey);
                // 强场景等待短暂稳定（动画/金额回填）后再截图，期间切页由 triggerSeamlessNow 再校验。
                handler.postDelayed(() -> {
                    if (config == null || !config.isEnabled()) return;
                    triggerSeamlessNow(packageName, cls, trigger);
                }, com.example.budgetapp.util.autotrack.SeamlessScenePolicy.SETTLE_DELAY_MS);
                return true;
        }
    }

    /** 实际发起无感 AI 兜底前再次校验当前页仍为原包且非敏感页（fail-closed）。 */
    private boolean triggerSeamlessNow(String packageName, String cls, String trigger) {
        if (!com.example.budgetapp.util.autotrack.SeamlessAiFallback.isEnabled(this)) return false;
        if (com.example.budgetapp.util.autotrack.CallStateGuard.isInVoiceOrVideoCall(this, cls)) {
            return false;
        }
        AccessibilityNodeInfo currentRoot = null;
        try {
            currentRoot = getRootInActiveWindow();
            if (currentRoot == null) return false;
            com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                    com.example.budgetapp.util.autotrack.SensitivePageGuard.analyzeSensitiveNode(currentRoot);
            if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                return false;
            }
            CharSequence pkgSeq = currentRoot.getPackageName();
            String currentPkg = pkgSeq == null ? "" : pkgSeq.toString();
            if (!packageName.equals(currentPkg) && !isBookaConfirmOverlayOnTop(currentPkg)) return false;
        } catch (Throwable t) {
            return false;
        } finally {
            recycleQuietly(currentRoot);
        }
        String pageKey = packageName + "|" + (cls == null ? "" : cls);
        boolean accepted = com.example.budgetapp.util.autotrack.SeamlessAiFallback.trigger(
                this, packageName, getAppNameReadable(packageName), pageKey, trigger);
        if (accepted) {
            logHitSource(packageName, "无感AI兜底");
        }
        return accepted;
    }

    /** 输入法窗口是否处于激活状态（避免在输入过程中截屏）。 */
    private boolean isImeWindowVisible() {
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (android.view.accessibility.AccessibilityWindowInfo window : windows) {
                    if (window != null
                            && window.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD
                            && window.isActive()) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 统一管道未接管时，按原顺序继续执行用户/内置无障碍规则与通用扫描（等价于原先同步 return false 后的链路）。
     * 异步解析期间若又有扫描事件被跳过，则补投一次扫描，避免快速切页时漏识别。
     */
    /** 统一管道异步解析完成时检查当前前台窗口是否仍停留在原页面（非敏感页且包名/类名兼容）。 */
    private boolean isUnifiedResultPageStillCurrent(String packageName, String capturedClassName) {
        String currentPackage = "";
        String currentClassName = lastScanClassName == null ? "" : lastScanClassName;
        AccessibilityNodeInfo currentRoot = null;
        try {
            currentRoot = getRootInActiveWindow();
            if (currentRoot != null) {
                com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                        com.example.budgetapp.util.autotrack.SensitivePageGuard.analyzeSensitiveNode(currentRoot);
                if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                    if (sa.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                        Log.i(TAG, "统一管道结果到达时当前页已为敏感页，丢弃结果（" + sa.reason + "）");
                    } else {
                        Log.d(TAG, "统一管道结果到达时当前页节点暂不可完整读取，安全丢弃");
                    }
                    return false;
                }
                if (currentRoot.getPackageName() != null) {
                    currentPackage = currentRoot.getPackageName().toString();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            recycleQuietly(currentRoot);
        }
        boolean confirmOverlayOnTop = isBookaConfirmOverlayOnTop(currentPackage);
        if (!com.example.budgetapp.util.autotrack.UnifiedPipelinePrefilter.isSamePageForResult(
                packageName, currentPackage, capturedClassName, currentClassName,
                confirmOverlayOnTop, SelectToSpeakService::isCompatibleOcrResultClass)) {
            logHitSource(packageName, "统一管道结果过期(已切页)，已丢弃");
            return false;
        }
        return true;
    }

    private void resumeTrailingScanAfterUnifiedPipeline(String packageName, String capturedClassName, boolean skippedWhileInFlight) {
        AccessibilityNodeInfo rootNode = null;
        try {
            if (config != null && config.isEnabled() && skippedWhileInFlight) {
                handler.removeCallbacks(scanRunnable);
                handler.postDelayed(scanRunnable, 120L);
            }
            if (config == null || !config.isEnabled()) return;
            rootNode = com.example.budgetapp.util.autotrack.AccessibilityRootSelector
                    .pickBestRoot(SelectToSpeakService.this, getPackageName());
            if (rootNode == null) return;
            String currentPackageName = rootNode.getPackageName() != null
                    ? rootNode.getPackageName().toString() : "";
            if (!packageName.equals(currentPackageName)) return;
            String currentClassName = lastScanClassName == null ? "" : lastScanClassName;
            if (!isBookaConfirmOverlayOnTop(currentPackageName)
                    && !isCompatibleOcrResultClass(packageName, capturedClassName, currentClassName)) {
                Log.d(TAG, "统一管道后续扫描：Activity 已切换（当前=" + currentClassName + "），丢弃过期扫描");
                return;
            }
            if (tryCustomA11yRules(rootNode, packageName, true)) {
                logHitSource(packageName, "自定义规则集(用户兜底)");
                return;
            }
            if (tryCustomA11yRules(rootNode, packageName, false)) {
                logHitSource(packageName, "内置规则集(兜底)");
                return;
            }
            scanAndAnalyze(rootNode, packageName);
        } catch (Throwable t) {
            Log.w(TAG, "统一管道后续扫描失败", t);
        } finally {
            recycleQuietly(rootNode);
        }
    }

    private static final long[] NODE_RETRY_DELAYS_MS = {300L, 600L, 900L};
    private String lastNodeRetryPageKey = "";
    private int nodeRetryCount = 0;
    private long lastNodeRetryAt = 0L;

    /** 微信「有子节点但无可读文本」时只允许一次 300ms 短重试，避免加载中页面被误判后提前 OCR。 */
    private static final long WECHAT_UNREADABLE_RETRY_DELAY_MS = 300L;
    private String lastWeChatUnreadablePageKey = "";
    private int weChatUnreadableRetryCount = 0;

    private boolean scheduleWeChatUnreadableRetryIfEligible(String pageKey) {
        if (pageKey == null) pageKey = "";
        if (!pageKey.equals(lastWeChatUnreadablePageKey)) {
            lastWeChatUnreadablePageKey = pageKey;
            weChatUnreadableRetryCount = 0;
        }
        if (weChatUnreadableRetryCount >= 1) {
            return false;
        }
        weChatUnreadableRetryCount++;
        handler.removeCallbacks(scanRunnable);
        handler.postDelayed(scanRunnable, WECHAT_UNREADABLE_RETRY_DELAY_MS);
        return true;
    }

    /** 对 nodeChars=0 的同一页面按 300/600/900ms 渐进重试，超过 3 次后才转入 OCR 兜底。 */
    private boolean scheduleNodeRetryIfEligible(String pageKey) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!pageKey.equals(lastNodeRetryPageKey) || now - lastNodeRetryAt > 4000L) {
            lastNodeRetryPageKey = pageKey;
            nodeRetryCount = 0;
        }
        if (nodeRetryCount >= NODE_RETRY_DELAYS_MS.length) {
            return false;
        }
        long delay = NODE_RETRY_DELAYS_MS[nodeRetryCount++];
        lastNodeRetryAt = now;
        handler.removeCallbacks(scanRunnable);
        handler.postDelayed(scanRunnable, delay);
        return true;
    }

    /** 公司/平台主体名：账单页常把这类抬头当商户，但摘要用转账备注更可读。 */
    private static boolean looksLikeOrganizationMerchant(String merchant) {
        if (merchant == null) return false;
        return merchant.contains("公司") || merchant.contains("集团");
    }

    /**
     * 组合确认窗的「商户 / 摘要」：
     * 存在简洁明确的转账备注/付款备注时优先使用；普通商户保留商户名，必要时与备注拼接。
     */
    private static String composeAutoTrackNote(String merchant, String remark) {
        // 统一过滤客服QQ、订单号、联系方式等噪声；噪声摘要直接丢弃，
        // 避免覆盖真实商户名或出现在确认窗标题中。
        String m = com.example.budgetapp.util.autotrack.MerchantNameFilter
                .sanitize(merchant == null ? "" : merchant.trim());
        String r = com.example.budgetapp.util.autotrack.MerchantNameFilter
                .sanitize(remark == null ? "" : remark.trim());
        if (r.isEmpty() || r.length() > 30
                || com.example.budgetapp.recognition.RecognitionRulePack.isOcrUiNoise(r)
                || r.contains("立即领取") || r.contains("点击领取") || r.contains("http")) {
            return m;
        }
        if (m.isEmpty() || m.equals(r) || r.contains(m)) return r;
        if (m.contains(r)) return m;
        if (looksLikeOrganizationMerchant(m)) return r;
        return m + " · " + r;
    }

    /**
     * 把统一管道解析出的有效账单送入既有决策/确认流程。
     *
     * @param accuracySource 准确率统计来源（a11y_confirm / a11y_ocr_confirm）
     * @param sourceLabel    日志前缀，用于区分节点管道与 OCR 兜底
     */
    private boolean deliverUnifiedBill(com.example.budgetapp.util.autotrack.ChannelRule channel,
                                       String packageName,
                                       com.example.budgetapp.util.autotrack.NormalizedTransaction tx,
                                       String accuracySource,
                                       String sourceLabel,
                                       String sourceText,
                                       com.example.budgetapp.util.autotrack.ParsedBill parsedBill) {
        if (tx == null) return false;
        com.example.budgetapp.util.autotrack.NormalizedTransaction.Money settlement = tx.suggestedSettlementAmount();
        if (settlement == null || settlement.getMinorUnits() <= 0L) return false;
        double amount;
        try {
            amount = Double.parseDouble(settlement.toMajorString());
        } catch (RuntimeException e) {
            return false;
        }
        int txType = -1;
        if (tx.direction != null) {
            switch (tx.direction) {
                case EXPENSE: txType = 0; break;
                case INCOME: txType = 1; break;
                case INTERNAL_TRANSFER: txType = 2; break;
                default: break;
            }
        }
        if (txType < 0) return false;

        String rawText = tx.rawText == null ? "" : tx.rawText;
        if (com.example.budgetapp.util.autotrack.ParsedBill.isBillListPage(rawText)) {
            Log.d(TAG, sourceLabel + "：账单列表/汇总页，不做单笔记账");
            com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOutcome(
                    this, packageName, "SKIPPED", "账单列表页");
            return true;
        }

        String effectiveSourceText = sourceText != null && !sourceText.trim().isEmpty()
                ? sourceText : rawText;
        // 高频同请求由 Engine 入口 4 秒请求防抖吸收；同笔弹窗去重与展示后防回弹统一由
        // openConfirmPopup 基于稳定业务键 ConfirmDedupPolicy 判定，避免多套 key 口径互相冲突。

        com.example.budgetapp.automation.AutoAccountingEngine.Request req =
                new com.example.budgetapp.automation.AutoAccountingEngine.Request();
        req.sourceKind = com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_ACCESSIBILITY;
        req.sourceName = sourceLabel;
        req.packageName = packageName;
        req.appName = getAppNameReadable(packageName);
        req.rawText = effectiveSourceText;
        req.normalizedTransaction = tx;
        req.parsedBill = parsedBill;
        req.realtime = true;
        req.receivedAt = System.currentTimeMillis();
        req.currencySymbol = getSharedPreferences("app_prefs", MODE_PRIVATE)
                .getString("default_currency_symbol", "¥");
        final String finalSourceLabel = sourceLabel;
        com.example.budgetapp.automation.AutoAccountingEngine.processAsync(this, req, results -> {
            if (results == null || results.isEmpty()) return;
            for (com.example.budgetapp.automation.AutoAccountingEngine.Result r : results) {
                if (r == null) continue;
                com.example.budgetapp.metrics.AutoTrackDiagnostics
                        .recordOutcome(SelectToSpeakService.this, packageName, r.action, r.reason);
                if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(SelectToSpeakService.this)) {
                    com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName,
                            finalSourceLabel + " → " + r.action + "（" + r.reason + "）"
                                    + ("AUTO_POSTED".equals(r.action) ? "：" + r.amount + " 元 / " + r.category : ""));
                }
                final com.example.budgetapp.util.autotrack.AutoTrackConfirmItem confirmItem = r.confirmItem;
                if (confirmItem != null) {
                    handler.post(() -> openConfirmPopup(SelectToSpeakService.this, confirmItem));
                }
            }
        });
        return true;
    }

    private boolean deliverUnifiedBill(com.example.budgetapp.util.autotrack.ChannelRule channel,
                                       String packageName,
                                       com.example.budgetapp.util.autotrack.ParsedBill bill,
                                       String accuracySource,
                                       String sourceLabel,
                                       String sourceText) {
        if (bill == null || !bill.isValid()) return false;
        com.example.budgetapp.util.autotrack.NormalizedTransaction tx =
                com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter.fromParsedBill(
                        bill,
                        com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_ACCESSIBILITY,
                        packageName,
                        sourceLabel,
                        System.currentTimeMillis());
        return deliverUnifiedBill(channel, packageName, tx, accuracySource, sourceLabel,
                sourceText != null && !sourceText.trim().isEmpty() ? sourceText : bill.rawText, bill);
    }

    /**
     * An already-open Booka confirmation Activity can become the active accessibility root
     * while an OCR callback for the underlying payment page is finishing. Treat that as the
     * same captured page only while the confirmation Activity is actually visible and active;
     * a minimized sheet does not suppress normal page-change checks.
     */
    private boolean isBookaConfirmOverlayOnTop(String currentPackage) {
        return getPackageName().equals(currentPackage)
                && isConfirmActivityVisible
                && com.example.budgetapp.ui.AutoTrackConfirmState.getInstance().active;
    }

    private void logOcrFallback(String packageName, String message) {
        Log.i(TAG, message);
        try {
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(this)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(packageName, message);
            }
        } catch (Throwable ignored) {
        }
    }

    private static com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint buildConfirmFingerprint(
            String exactKey, String shortKey, String orderId, String transactionId, String counterparty,
            double amount, int type, String note,
            int assetId, long transactionTime, int timePrecision,
            String currencySymbol, String sourceText,
            boolean disableFingerprint, boolean skipShortFingerprint) {
        if (disableFingerprint) {
            // The source text belongs to the whole batch, not to this item.
            return new com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                    "", "", "", "");
        }
        if ((orderId != null && !orderId.isEmpty())
                || (transactionId != null && !transactionId.isEmpty())) {
            com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint identified =
                    com.example.budgetapp.util.autotrack.TransactionFingerprintStore.buildWithIdentifiers(
                            amount, type, note, "", "", assetId, transactionTime, timePrecision,
                            orderId, transactionId, currencySymbol);
            return skipShortFingerprint
                    ? new com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                            identified.exactKeySpec(), "", identified.orderId, identified.counterparty)
                    : identified;
        }
        if ((exactKey != null && !exactKey.isEmpty()) || (shortKey != null && !shortKey.isEmpty())) {
            return new com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                    exactKey, shortKey, orderId, counterparty);
        }
        return com.example.budgetapp.util.autotrack.TransactionFingerprintStore.build(
                amount, type, note, "", "", assetId, transactionTime,
                timePrecision, sourceText, currencySymbol);
    }


    // ======================================================

    private boolean isKeywordStandaloneLine(String text, String keyword) {
        if (text == null || keyword == null || keyword.isEmpty()) return false;
        for (String part : text.split("\\r?\\n")) {
            String line = part.trim();
            if (line.isEmpty() || !line.contains(keyword)) continue;
            if (line.equals(keyword)) return true;
            // 只允许「整行就是关键词」或「关键词在行首/行尾且整行很短」（如「支付成功 ￥28.50」）；
            // 评论/聊天句子里顺带出现的关键词（「主播什么时候退款成功啊」）不算。
            int idx = line.indexOf(keyword);
            boolean atEdge = idx == 0 || idx + keyword.length() == line.length();
            if (atEdge && line.length() <= keyword.length() + 12) return true;
        }
        return false;
    }

    /** A-09：无障碍树遍历统一上限，防止异常/超大树导致主线程卡死或栈溢出。 */
    private static final int MAX_TRAVERSE_DEPTH = 30;
    private static final int MAX_TRAVERSE_NODES = 600;

    private static void recycleQuietly(AccessibilityNodeInfo node) {
        if (node == null) return;
        if (Build.VERSION.SDK_INT < 33) {
            try {
                node.recycle();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 回收扁平化列表中除调用方 root 之外的所有子节点实例（按实例去重、单个异常隔离）。 */
    private static void recycleFlattenedNodes(java.util.List<AccessibilityNodeInfo> nodes,
                                              AccessibilityNodeInfo excludeRoot) {
        com.example.budgetapp.util.autotrack.NodeRecycleBatch.recycleUniqueExcept(
                nodes, excludeRoot, SelectToSpeakService::recycleQuietly);
    }

    /** 获取本轮共享页面快照（若不在 scanRunnable 扫描轮内则现场对给定 root 采集一次）。 */
    private com.example.budgetapp.util.autotrack.PageSnapshot snapshotFor(AccessibilityNodeInfo root) {
        if (activeScanSnapshot != null) return activeScanSnapshot;
        return com.example.budgetapp.util.autotrack.PageSnapshot.capture(root);
    }

    /** 基于共享快照重放原 flattenNodes 视图（maxDepth/maxVisited 与原常量完全一致，纯内存零 IPC）。 */
    private java.util.List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> flattenSnapshotNodes(
            AccessibilityNodeInfo root) {
        return snapshotFor(root).flattenSubtree(MAX_TRAVERSE_DEPTH, MAX_TRAVERSE_NODES);
    }

    /** 基于共享快照重放原 collectVisibleNodeTexts 文本视图（纯内存零 IPC）。 */
    private void collectVisibleSnapshotLines(AccessibilityNodeInfo root, java.util.List<String> out) {
        if (out == null) return;
        out.addAll(snapshotFor(root).collectVisibleLines());
    }

    private void scanAndAnalyze(AccessibilityNodeInfo node, String currentPackageName) {
        if (node == null || currentPackageName == null || currentPackageName.isEmpty()) return;
        // 已注册渠道统一走 ChannelRegistry 规则管道，不再进入旧关键词兜底。
        if (com.example.budgetapp.util.autotrack.ChannelRegistry
                .isRegisteredPackage(currentPackageName)) {
            return;
        }
        // 未注册渠道只有用户显式配置了自定义关键词时才需要遍历旧兜底，避免对所有 App 做无效全树扫描。
        Set<String> expenseKeywords = KeywordManager.getKeywords(
                this, currentPackageName, KeywordManager.TYPE_EXPENSE);
        Set<String> incomeKeywords = KeywordManager.getKeywords(
                this, currentPackageName, KeywordManager.TYPE_INCOME);
        if ((expenseKeywords == null || expenseKeywords.isEmpty())
                && (incomeKeywords == null || incomeKeywords.isEmpty())) {
            return;
        }
        scanAndAnalyzeBounded(node, currentPackageName, 0, new int[]{0});
    }

    private void scanAndAnalyzeBounded(AccessibilityNodeInfo node, String currentPackageName,
                                       int depth, int[] counter) {
        if (node == null || depth > MAX_TRAVERSE_DEPTH || counter[0] >= MAX_TRAVERSE_NODES) return;
        counter[0]++;
        // 已注册渠道统一走 ChannelRegistry 的规则管道（有状态行/字段标签/金额格式校验）。
        // 不再对注册渠道执行旧的泛关键词兜底：旧逻辑只要页面任意文本包含关键词（例如直播间评论
        // 里的「退款成功」）+ 页面任意数字就会弹确认窗，是反复误识别的主要来源之一。
        if (com.example.budgetapp.util.autotrack.ChannelRegistry
                .isRegisteredPackage(currentPackageName)) {
            return;
        }
        String text = getTextOrDescription(node);
        if (text != null && !text.isEmpty()) {
            Set<String> expenseKeywords = KeywordManager.getKeywords(this, currentPackageName, KeywordManager.TYPE_EXPENSE);
            Set<String> incomeKeywords = KeywordManager.getKeywords(this, currentPackageName, KeywordManager.TYPE_INCOME);
            int autoAssetId = AutoAssetManager.matchAsset(this, currentPackageName, text);
            AccessibilityNodeInfo root = null;
            try {
                root = getRootInActiveWindow();
            } catch (Throwable ignored) {
            }
            if (root != null) {
                try {
                    for (String kw : expenseKeywords) {
                        if (isKeywordStandaloneLine(text, kw)) {
                            findAmountRecursive(root, 0, getAppNameReadable(currentPackageName), autoAssetId);
                            return;
                        }
                    }
                    for (String kw : incomeKeywords) {
                        if (isKeywordStandaloneLine(text, kw)) {
                            findAmountRecursive(root, 1, getAppNameReadable(currentPackageName), autoAssetId);
                            return;
                        }
                    }
                } finally {
                    recycleQuietly(root);
                }
            }
        }
        int count = 0;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_TRAVERSE_NODES) return;
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
            }
            if (child == null) continue;
            try {
                scanAndAnalyzeBounded(child, currentPackageName, depth + 1, counter);
            } finally {
                recycleQuietly(child);
            }
        }
    }

    private String getAppNameReadable(String packageName) {
        if (packageName == null) return "自动记账";
        String bankName = com.example.budgetapp.util.autotrack.BankAppCatalog.displayName(packageName);
        if (bankName != null) return bankName;
        String pkg = packageName.toLowerCase();
        if (pkg.contains("tencent.mm")) return "微信";
        if (pkg.contains("alipay")) return "支付宝";
        if (pkg.contains("taobao")) return "淘宝";
        if (pkg.equals("com.jingdong.app.mall")) return "京东"; // 【修改】：使用真实的京东全包名
        if (pkg.contains("pinduoduo")) return "拼多多";
        if (pkg.equals("com.ss.android.ugc.aweme.lite")) return "抖音极速版";
        if (pkg.equals("com.ss.android.ugc.aweme")) return "抖音";
        if (pkg.equals("com.sankuai.meituan.takeoutnew")) return "美团外卖";
        if (pkg.startsWith("com.sankuai.meituan")) return "美团";
        if (pkg.equals("com.taobao.taobao")) return "淘宝";
        if (pkg.equals("me.ele")) return "饿了么";
        if (pkg.equals("cn.gov.pbc.dcep")) return "数字人民币";
        if (pkg.equals("com.aliyun.tongyi")) return "通义千问";
        if (pkg.equals("com.unionpay")) return "云闪付";
        if (pkg.equals("com.ss.android.ugc.lifeservices")) return "抖省省";
        // 未列出的第三方应用优先取系统桌面/应用名，取不到再退回旧兜底文案
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo appInfo = pm.getApplicationInfo(packageName, 0);
            CharSequence label = pm.getApplicationLabel(appInfo);
            if (label != null && label.length() > 0) return label.toString();
        } catch (Throwable ignored) {
        }
        return "自动记账";
    }

    private void findAmountRecursive(AccessibilityNodeInfo root, int type, String defaultCategory, int matchedAssetId) {
        if (root == null) return;

        // 用与统一管道相同的行级金额候选：只认带货币符号/元/金额标签/整行金额特征的数字，
        // 不再用宽松正则取全屏第一个数字（会抓到件数、年份、直播间价格等）。
        // 仅用节点 text（不含 contentDescription），避免图标描述里的数字被当成金额。
        com.example.budgetapp.util.autotrack.NodeTextCollector.CollectedLines collectedAmountLines =
                com.example.budgetapp.util.autotrack.NodeTextCollector.collectBoth(snapshotFor(root));
        List<String> lines = collectedAmountLines.textOnlyLines;
        if (lines.isEmpty()) {
            lines = collectedAmountLines.allLines;
        }
        if (lines.isEmpty()) return;
        com.example.budgetapp.util.autotrack.AmountRules.AmountCandidate cand =
                com.example.budgetapp.util.autotrack.AmountRules.findPrimaryAmount(lines);
        if (cand == null) return;
        String fullText = com.example.budgetapp.util.autotrack.NodeTextCollector.joinCleaned(lines);

        String detectedSymbol = null;
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        detectedSymbol = prefs.getString("default_currency_symbol", "¥");

        final double finalAmount = cand.value;
        final String finalCurrency = detectedSymbol;
        final int finalType = type;
        final String finalCategory = defaultCategory;
        final int finalAssetId = matchedAssetId;

        long now = System.currentTimeMillis();
        if (now - lastWindowDismissTime < 2500) return;

        // 加上全屏文本指纹，防止不同页面但金额相同的账单被误杀
        String signature = finalAmount + "-" + finalType + "-" + fullText.hashCode();
        if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return;

        lastRecordTime = now;
        lastContentSignature = signature;

        SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
        final String timeNote = sdf.format(new Date(now));

        postConfirmWindow(finalAmount, finalType, finalCategory, timeNote, finalAssetId, finalCurrency, root);
    }

    // 新增：递归遍历节点树，并将所有文本无缝拼接成一整句话（有界 + 异常兜底）
    private String getAllTextFromNode(AccessibilityNodeInfo node) {
        StringBuilder sb = new StringBuilder();
        getAllTextFromNodeBounded(node, 0, new int[]{0}, sb);
        return sb.toString();
    }

    private void getAllTextFromNodeBounded(AccessibilityNodeInfo node, int depth, int[] counter, StringBuilder sb) {
        if (node == null || depth > MAX_TRAVERSE_DEPTH || counter[0] >= MAX_TRAVERSE_NODES) return;
        counter[0]++;
        String text = getTextOrDescription(node);
        if (text != null && !text.isEmpty()) {
            // 去除头尾空格后拼接，确保 "12" 和 ".34" 拼装成 "12.34"
            sb.append(text.trim());
        }
        int count = 0;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_TRAVERSE_NODES) return;
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
            }
            if (child == null) continue;
            try {
                getAllTextFromNodeBounded(child, depth + 1, counter, sb);
            } finally {
                recycleQuietly(child);
            }
        }
    }

    private void collectAllNumbers(AccessibilityNodeInfo node, List<AmountResult> list) {
        collectAllNumbersBounded(node, list, 0, new int[]{0});
    }

    private void collectAllNumbersBounded(AccessibilityNodeInfo node, List<AmountResult> list,
                                          int depth, int[] counter) {
        if (node == null || depth > MAX_TRAVERSE_DEPTH || counter[0] >= MAX_TRAVERSE_NODES) return;
        counter[0]++;
        String text = getTextOrDescription(node);
        if (text != null && !text.isEmpty()) {
            if (!text.contains(":")) {
                String cleanText = quantityPattern.matcher(text).replaceAll("");
                Matcher matcher = amountWithSymbolPattern.matcher(cleanText);
                while (matcher.find()) {
                    try {
                        String capturedSymbol = matcher.group(1); // 捕获到的符号部分
                        String numStr = matcher.group(2).replace(",", "");
                        double val = Double.parseDouble(numStr);

                        if (val > 0 && val < 200000 && !(val >= 2020 && val <= 2035 && val % 1 == 0)) {
                            String validSymbol = null;
                            if (capturedSymbol != null) {
                                // 遍历工具类中的货币符号列表进行匹配
                                for (String s : com.example.budgetapp.util.CurrencyUtils.CURRENCY_SYMBOLS) {
                                    if (capturedSymbol.trim().contains(s)) {
                                        validSymbol = s;
                                        break;
                                    }
                                }
                            }
                            list.add(new AmountResult(val, validSymbol));
                        }
                    } catch (Exception e) {}
                }
            }
        }
        int count = 0;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_TRAVERSE_NODES) return;
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
            }
            if (child == null) continue;
            try {
                collectAllNumbersBounded(child, list, depth + 1, counter);
            } finally {
                recycleQuietly(child);
            }
        }
    }

    private String getTextOrDescription(AccessibilityNodeInfo node) {
        if (node == null) return null;
        try {
            CharSequence t = node.getText();
            if (t != null) return t.toString();
            CharSequence d = node.getContentDescription();
            if (d != null) return d.toString();
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void triggerConfirmWindow(double amount, int type, String category, int assetId) {
        long now = System.currentTimeMillis();
        if (now - lastWindowDismissTime < 2500) return;

        SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
        final String timeNote = sdf.format(new Date(now));

        // 获取默认货币符号
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        final String defaultSymbol = prefs.getString("default_currency_symbol", "¥");

        postConfirmWindow(amount, type, category, timeNote, assetId, defaultSymbol, null);
    }

    // ===== 所有旧 Parser 的确认窗入口统一收口到自动记账引擎：不再直接弹窗，不再直接落库 =====
    // A-04：Parser 在主线程解析时同步采集 packageName / sourceText 快照，确认流程禁止异步回读当前窗口，
    // 避免 handler.post 排队期间用户切到别的页面导致跨页文本拼接污染（甚至把新页面文本发给云端 AI）。
    private void postConfirmWindow(double amount, int type, String category, String note,
                                   int matchedAssetId, String initialSymbol,
                                   AccessibilityNodeInfo sourceRoot) {
        captureConfirmWindowSnapshot(amount, type, category, "", note, matchedAssetId, initialSymbol,
                System.currentTimeMillis(), "a11y_confirm", sourceRoot);
    }

    private void postConfirmWindow(double amount, int type, String category, String note,
                                   int matchedAssetId, String initialSymbol, long transactionTime,
                                   AccessibilityNodeInfo sourceRoot) {
        captureConfirmWindowSnapshot(amount, type, category, "", note, matchedAssetId, initialSymbol,
                transactionTime, "a11y_confirm", sourceRoot);
    }

    private void captureConfirmWindowSnapshot(double amount, int type, String category,
                                              String suggestedSubCategory, String note,
                                              int matchedAssetId, String initialSymbol,
                                              long transactionTime, String accuracySource,
                                              AccessibilityNodeInfo sourceRoot) {
        String pkg = "";
        String src = "";
        try {
            if (sourceRoot != null) {
                CharSequence p = sourceRoot.getPackageName();
                if (p != null) pkg = p.toString();
                if (getPackageName().equals(pkg)) pkg = "";
                if (!pkg.isEmpty()) {
                    src = com.example.budgetapp.util.autotrack.NodeTextCollector
                            .collectCleaned(this, sourceRoot);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "采集确认窗快照失败，使用空来源", t);
        }
        // 同步采集时顺带做敏感文本兜底：含密码/验证码文案的页面不得进入确认流程。
        if (!src.isEmpty()
                && com.example.budgetapp.util.autotrack.SensitivePageGuard
                .detectSensitiveText(java.util.Arrays.asList(src.split("\\r?\\n"))) != null) {
            Log.i(TAG, "确认窗快照命中敏感页，已中止");
            return;
        }
        final String capturedPackage = pkg;
        final String capturedSource = src;
        handler.post(() -> showConfirmWindow(amount, type, category, suggestedSubCategory, note,
                matchedAssetId, initialSymbol, transactionTime, accuracySource,
                capturedSource, capturedPackage));
    }

    private void showConfirmWindow(double amount, int type, String category, String note, int matchedAssetId, String initialSymbol) {
        showConfirmWindow(amount, type, category, "", note, matchedAssetId, initialSymbol, System.currentTimeMillis(), "a11y_confirm", null, "");
    }

    private void showConfirmWindow(double amount, int type, String category, String note, int matchedAssetId, String initialSymbol, long transactionTime) {
        showConfirmWindow(amount, type, category, "", note, matchedAssetId, initialSymbol, transactionTime, "a11y_confirm", null, "");
    }

    private void showConfirmWindow(double amount, int type, String category, String suggestedSubCategory, String note, int matchedAssetId, String initialSymbol, long transactionTime) {
        showConfirmWindow(amount, type, category, suggestedSubCategory, note, matchedAssetId, initialSymbol, transactionTime, "a11y_confirm", null, "");
    }

    private void showConfirmWindow(double amount, int type, String category, String suggestedSubCategory, String note, int matchedAssetId, String initialSymbol, long transactionTime, String accuracySource) {
        showConfirmWindow(amount, type, category, suggestedSubCategory, note, matchedAssetId, initialSymbol, transactionTime, accuracySource, null, "");
    }

    /**
     * 旧渠道 Parser 已提取出金额/方向/摘要时，把页面文本与初判字段交给统一自动引擎；
     * 本地识别完成后再展示确认弹窗，AI 精确识别仅由用户在弹窗中手动触发。
     *
     * <p>packageName / sourceText 必须由 Parser 同步传入，本方法不再调用 getRootInActiveWindow()。</p>
     */
    private void showConfirmWindow(double amount, int type, String category, String suggestedSubCategory, String note, int matchedAssetId, String initialSymbol, long transactionTime, String accuracySource, String sourceText, String packageName) {
        final Context app = getApplicationContext();
        String cleanNote = note == null ? "" : com.example.budgetapp.util.ThemeConfig.INSTANCE.stripLeadingNoteTime(note);
        String captured = sourceText == null ? "" : sourceText.trim();
        if (packageName == null) packageName = "";
        if (getPackageName().equals(packageName)) packageName = "";
        if (captured.trim().isEmpty()) {
            captured = cleanNote + (category == null || category.isEmpty() ? "" : "\n" + category);
        }
        long time = transactionTime > 0L ? transactionTime : System.currentTimeMillis();

        // 所有旧渠道 Parser 进入统一引擎前必须通过共享终态/金额复核：
        // 待付款、密码、失败、取消与退款处理中页面不得产生记账候选；
        // 明确成功页的实付金额由统一解析器复核，旧 Parser 的首金额不能覆盖它。
        if (!captured.isEmpty()) {
            List<String> capturedLines = new ArrayList<>();
            for (String line : captured.split("\\r?\\n")) {
                if (line != null && !line.trim().isEmpty()) capturedLines.add(line.trim());
            }
            com.example.budgetapp.util.autotrack.NormalizedTransaction.Status semanticStatus =
                    com.example.budgetapp.util.autotrack.TransactionStatusResolver
                            .resolve(capturedLines.toArray(new String[0]));
            if (semanticStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.PENDING
                    || semanticStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.PROCESSING
                    || semanticStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.FAILED
                    || semanticStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.CANCELLED
                    || semanticStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.REFUND_PENDING) {
                Log.i(TAG, "旧渠道 Parser 命中非终态页面，已阻止确认候选：" + semanticStatus);
                return;
            }
            if (semanticStatus == com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.SUCCESS
                    && (type == 0 || type == 1)) {
                com.example.budgetapp.util.autotrack.NormalizedTransaction.AmountBreakdown semanticAmounts =
                        com.example.budgetapp.util.autotrack.TransactionAmountResolver.resolve(
                                capturedLines,
                                semanticStatus,
                                type == 1
                                        ? com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction.INCOME
                                        : com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction.EXPENSE,
                                "CNY",
                                "legacy_channel_parser");
                com.example.budgetapp.util.autotrack.NormalizedTransaction.Money settled =
                        type == 1 ? semanticAmounts.actualReceived : semanticAmounts.actualPaid;
                if (semanticAmounts.conflict || settled == null) {
                    Log.i(TAG, "旧渠道 Parser 未找到唯一明确实付/实收金额，已阻止确认候选："
                            + semanticAmounts.resolutionReason);
                    return;
                }
                double resolvedAmount = Double.parseDouble(settled.toMajorString());
                if (Math.abs(resolvedAmount - amount) > 0.011d) {
                    Log.i(TAG, "旧渠道 Parser 金额已由统一语义解析器校正：旧="
                            + amount + "，实付/实收=" + resolvedAmount);
                }
                amount = resolvedAmount;
            }
        }

        com.example.budgetapp.automation.AutoAccountingEngine.Request req =
                new com.example.budgetapp.automation.AutoAccountingEngine.Request();
        req.sourceKind = com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_ACCESSIBILITY;
        req.sourceName = "无障碍·" + (accuracySource == null ? "页面" : accuracySource);
        req.packageName = packageName;
        req.appName = packageName.isEmpty() ? "自动记账" : getAppNameReadable(packageName);
        req.rawText = captured;
        req.normalizedTransaction = com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                .fromRecognizedFields(
                        amount,
                        type,
                        cleanNote,
                        cleanNote,
                        time,
                        transactionTime > 0L
                                ? com.example.budgetapp.util.autotrack.TimeRules.PRECISION_MINUTE
                                : com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE,
                        captured,
                        req.sourceKind,
                        packageName,
                        req.sourceName,
                        System.currentTimeMillis());
        req.realtime = true;
        req.assetIdHint = matchedAssetId;
        req.currencySymbol = initialSymbol == null || initialSymbol.isEmpty() ? "¥" : initialSymbol;
        req.receivedAt = System.currentTimeMillis();
        final String finalPackage = packageName;
        com.example.budgetapp.automation.AutoAccountingEngine.processAsync(app, req, results -> {
            if (results == null) return;
            for (com.example.budgetapp.automation.AutoAccountingEngine.Result r : results) {
                if (r == null) continue;
                com.example.budgetapp.metrics.AutoTrackDiagnostics
                        .recordOutcome(SelectToSpeakService.this, finalPackage, r.action, r.reason);
                if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(SelectToSpeakService.this)) {
                    String logTag = finalPackage.isEmpty() ? TAG : finalPackage;
                    com.example.budgetapp.util.AutoTrackLogManager.addLog(logTag,
                            "自动引擎 → " + r.action + "（" + r.reason + "）");
                } else {
                    Log.i(TAG, "自动引擎结果：" + r.action + " / " + r.reason);
                }
                if (r.confirmItem != null) {
                    final com.example.budgetapp.util.autotrack.AutoTrackConfirmItem confirmItem = r.confirmItem;
                    handler.post(() -> openConfirmPopup(SelectToSpeakService.this, confirmItem));
                }
            }
        });
    }

    public static void showMinimizedHandle(Context context) {
        if (context == null) return;
        lastMinimizeCallElapsed = SystemClock.elapsedRealtime();
        Context appContext = context.getApplicationContext();
        com.example.budgetapp.ui.AutoTrackConfirmState state = com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
        String amt = state.amountText != null ? state.amountText.trim() : "";
        String amountDisplay = "";
        if (!amt.isEmpty()) {
            SharedPreferences prefs = appContext.getSharedPreferences("app_prefs", MODE_PRIVATE);
            boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
            String sym = isCurrencyEnabled ? state.currencySymbol : "¥";
            amountDisplay = sym + amt;
        }
        persistConfirmationRecovery();
        String leafCategory = state.type == 2
                ? "转账"
                : (!android.text.TextUtils.isEmpty(state.subCategory)
                    ? state.subCategory.trim()
                    : (!android.text.TextUtils.isEmpty(state.category) ? state.category.trim() : ""));
        if (!leafCategory.isEmpty()) {
            amountDisplay = amountDisplay.isEmpty()
                    ? leafCategory
                    : (amountDisplay + " · " + leafCategory);
        }
        int queuedCount = PENDING_CONFIRM_QUEUE.size();
        if (queuedCount > 0) {
            amountDisplay = amountDisplay.isEmpty()
                    ? ("待确认 " + queuedCount + " 笔")
                    : (amountDisplay + " · 待确认 " + queuedCount + " 笔");
        }
        com.example.budgetapp.ui.MinimizedAutoTrackHandle.show(
                appContext,
                amountDisplay,
                () -> {
                    Intent intent = new Intent(appContext, com.example.budgetapp.ui.AutoTrackConfirmActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                    intent.putExtra("extra_from_peek", true);
                    appContext.startActivity(intent);
                },
                SelectToSpeakService::dismissAutoTrackSession
        );
    }

    public static void dismissMinimizedHandle() {
        com.example.budgetapp.ui.MinimizedAutoTrackHandle.dismiss();
    }

    /** Called by the Compose confirmation screen after syncing its editable fields to state. */
    public static void persistActiveConfirmationRecovery() {
        persistConfirmationRecovery();
    }

    private static void persistConfirmationRecovery() {
        Context context = pendingConfirmContext;
        if (context == null) return;
        try {
            String activeKey;
            com.example.budgetapp.util.autotrack.AutoTrackConfirmItem active;
            java.util.List<AutoTrackConfirmQueue.Entry> pendingSnapshot;
            synchronized (PENDING_CONFIRM_LOCK) {
                activeKey = activeConfirmPromptSignature;
                active = activeConfirmItem;
                pendingSnapshot = PENDING_CONFIRM_QUEUE.snapshot();
            }
            // save 内部同步拷贝纯字段后投递后台加密落盘，主线程不做 Gson / Keystore / commit。
            com.example.budgetapp.util.autotrack.AutoTrackConfirmRecoveryStore.save(
                    context,
                    activeKey,
                    active,
                    com.example.budgetapp.ui.AutoTrackConfirmState.getInstance(),
                    pendingSnapshot);
        } catch (Throwable t) {
            Log.w(TAG, "persistConfirmationRecovery failed", t);
        }
    }

    /** Public app-entry hook: recovery remains available even when AccessibilityService is disabled. */
    public static void restorePendingConfirmations(Context context) {
        restoreConfirmationRecovery(context);
    }

    /**
     * Restores encrypted, sanitized prompts after a cold process start. If the singleton already
     * contains an active draft, this is only a service reconnection and must not replace it.
     */
    private static final java.util.concurrent.atomic.AtomicBoolean RECOVERY_LOAD_IN_FLIGHT =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private static long beginConfirmLaunchAttemptLocked() {
        long seq = CONFIRM_LAUNCH_SEQ.incrementAndGet();
        confirmLaunchConfirmed = false;
        confirmLaunchBlocked = false;
        cancelConfirmLaunchWatchdogLocked();
        return seq;
    }

    private static void cancelConfirmLaunchWatchdogLocked() {
        Runnable existing = pendingLaunchWatchdog;
        pendingLaunchWatchdog = null;
        if (existing != null) {
            confirmQueueHandler().removeCallbacks(existing);
        }
    }

    private static void scheduleConfirmLaunchWatchdog(Context appContext, long launchSeq) {
        if (appContext == null) return;
        final Runnable watchdog = () -> {
            boolean shouldShowFallback = false;
            synchronized (PENDING_CONFIRM_LOCK) {
                if (launchSeq != CONFIRM_LAUNCH_SEQ.get()) return;
                pendingLaunchWatchdog = null;
                com.example.budgetapp.ui.AutoTrackConfirmState state =
                        com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
                if (isConfirmActivityVisible || confirmLaunchConfirmed
                        || !state.active || activeConfirmItem == null) {
                    return;
                }
                // Activity 启动请求发出后超时仍未进入前台，视为被系统后台启动限制静默拦截。
                isWindowShowing = false;
                confirmLaunchBlocked = true;
                shouldShowFallback = true;
            }
            if (shouldShowFallback) {
                Log.w(TAG, "openConfirmPopup: 确认弹窗拉起超时未可见（疑似被后台限制拦截），改为显示最小化入口");
                showMinimizedHandle(appContext);
            }
        };
        synchronized (PENDING_CONFIRM_LOCK) {
            if (launchSeq != CONFIRM_LAUNCH_SEQ.get()) return;
            cancelConfirmLaunchWatchdogLocked();
            pendingLaunchWatchdog = watchdog;
        }
        confirmQueueHandler().postDelayed(watchdog, CONFIRM_LAUNCH_VERIFY_DELAY_MS);
    }

    private static void restoreConfirmationRecovery(Context context) {
        if (context == null) return;
        final Context appContext = context.getApplicationContext();
        boolean reopenActiveDraft = false;
        boolean reshowMinimizedHandle = false;
        long reopenLaunchSeq = 0L;
        synchronized (PENDING_CONFIRM_LOCK) {
            pendingConfirmContext = appContext;
            com.example.budgetapp.ui.AutoTrackConfirmState state =
                    com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
            if (state.active) {
                // Accessibility service reconnect / MainActivity resume in the same process:
                // keep the live draft, and recover visibility if it was blocked or lost its handle.
                if (isConfirmActivityVisible) {
                    isWindowShowing = true;
                    return;
                }
                long nowElapsed = SystemClock.elapsedRealtime();
                long sinceLaunch = nowElapsed - lastWindowLaunchTime;
                long sinceMinimize = nowElapsed - lastMinimizeCallElapsed;
                boolean handleShowing = com.example.budgetapp.ui.MinimizedAutoTrackHandle.isShowing();
                boolean canOverlay = android.provider.Settings.canDrawOverlays(appContext);
                if (confirmLaunchBlocked) {
                    reopenLaunchSeq = beginConfirmLaunchAttemptLocked();
                    isWindowShowing = true;
                    lastWindowLaunchTime = nowElapsed;
                    reopenActiveDraft = true;
                } else if (!handleShowing
                        && sinceLaunch >= CONFIRM_LAUNCH_VERIFY_DELAY_MS
                        && sinceMinimize >= 1000L) {
                    if (canOverlay) {
                        isWindowShowing = false;
                        reshowMinimizedHandle = true;
                    } else if (lastMinimizeCallElapsed == 0L
                            || sinceMinimize >= NO_OVERLAY_REOPEN_COOLDOWN_MS) {
                        reopenLaunchSeq = beginConfirmLaunchAttemptLocked();
                        isWindowShowing = true;
                        lastWindowLaunchTime = nowElapsed;
                        reopenActiveDraft = true;
                    } else {
                        isWindowShowing = false;
                    }
                } else {
                    isWindowShowing = handleShowing || sinceLaunch < CONFIRM_LAUNCH_VERIFY_DELAY_MS;
                }
            }
        }
        if (reopenActiveDraft) {
            try {
                Intent intent = new Intent(appContext,
                        com.example.budgetapp.ui.AutoTrackConfirmActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                appContext.startActivity(intent);
                Log.i(TAG, "restoreConfirmationRecovery: 重新拉起未显示的活动确认弹窗（seq="
                        + reopenLaunchSeq + "）");
                scheduleConfirmLaunchWatchdog(appContext, reopenLaunchSeq);
            } catch (Throwable t) {
                Log.e(TAG, "Unable to reopen active confirmation", t);
                synchronized (PENDING_CONFIRM_LOCK) {
                    CONFIRM_LAUNCH_SEQ.incrementAndGet();
                    cancelConfirmLaunchWatchdogLocked();
                    confirmLaunchBlocked = true;
                    isWindowShowing = false;
                    isConfirmActivityVisible = false;
                }
                showMinimizedHandle(appContext);
            }
            return;
        }
        if (reshowMinimizedHandle) {
            Log.i(TAG, "restoreConfirmationRecovery: 活动确认草稿无可见入口，重新显示最小化浮条");
            showMinimizedHandle(appContext);
            return;
        }
        if (com.example.budgetapp.ui.AutoTrackConfirmState.getInstance().active) {
            return;
        }
        if (!RECOVERY_LOAD_IN_FLIGHT.compareAndSet(false, true)) return;

        // Keystore 解密与 SP 读取放在后台恢复 IO 线程执行，回主线程后在锁内合并恢复，避免主线程阻塞与覆盖新草稿。
        com.example.budgetapp.util.autotrack.AutoTrackConfirmRecoveryStore.loadAsync(
                appContext, snapshot -> {
                    boolean launchRecoveredActive = false;
                    boolean shouldScheduleNext = false;
                    long recoveredLaunchSeq = 0L;
                    synchronized (PENDING_CONFIRM_LOCK) {
                        try {
                            com.example.budgetapp.ui.AutoTrackConfirmState state =
                                    com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
                            if (snapshot != null && snapshot.pending != null) {
                                // 合并而非清空：异步加载期间新产生的待确认项不会被旧快照覆盖，队列按稳定 key 去重。
                                PENDING_CONFIRM_QUEUE.restore(snapshot.pending);
                            }

                            boolean hasLiveDraft = state.active || activeConfirmItem != null || isWindowShowing;
                            if (snapshot != null && snapshot.activeItem != null && !hasLiveDraft) {
                                activeConfirmItem = snapshot.activeItem;
                                activeConfirmPromptSignature = snapshot.activeKey == null
                                        ? "" : snapshot.activeKey;
                                if (snapshot.activeDraft != null) {
                                    snapshot.activeDraft.apply(state);
                                } else {
                                    state.reset(snapshot.activeItem.amount, snapshot.activeItem.type,
                                            snapshot.activeItem.category, snapshot.activeItem.note,
                                            snapshot.activeItem.assetId, snapshot.activeItem.currencySymbol,
                                            snapshot.activeItem.transactionTime);
                                }
                                state.confirmationReviewWarning = snapshot.activeItem.requiresAmountReview
                                        && snapshot.activeItem.amountReviewWarning != null
                                        ? snapshot.activeItem.amountReviewWarning.trim() : "";
                                state.disableFingerprint = snapshot.activeItem.disableFingerprint;
                                state.batchIndex = snapshot.activeItem.batchIndex;
                                state.payMethodRaw = snapshot.activeItem.payMethodRaw == null
                                        ? "" : snapshot.activeItem.payMethodRaw;
                                state.fingerprintTransactionId = snapshot.activeItem.fingerprintTransactionId == null
                                        ? "" : snapshot.activeItem.fingerprintTransactionId;
                                state.active = true;
                                isWindowShowing = true;
                                isConfirmActivityVisible = false;
                                lastWindowLaunchTime = SystemClock.elapsedRealtime();
                                recoveredLaunchSeq = beginConfirmLaunchAttemptLocked();
                                launchRecoveredActive = true;
                            } else if (snapshot != null && snapshot.activeItem != null && hasLiveDraft) {
                                // 异步恢复期间已有新弹窗/活动草稿：恢复的账单安全合入待确认队列末尾，不覆盖新草稿也不漏单。
                                AutoTrackConfirmQueue.EnqueueResult r =
                                        PENDING_CONFIRM_QUEUE.enqueue(
                                                buildConfirmDedupDecision(snapshot.activeItem).bizKey,
                                                snapshot.activeItem);
                                Log.i(TAG, "异步恢复账单遇到当前新草稿，已合入待确认队列: " + r);
                            } else if (!state.active && !isWindowShowing) {
                                isWindowShowing = false;
                                isConfirmActivityVisible = false;
                            }
                            shouldScheduleNext = !launchRecoveredActive;
                        } finally {
                            RECOVERY_LOAD_IN_FLIGHT.set(false);
                        }
                    }

                    if (launchRecoveredActive) {
                        try {
                            Intent intent = new Intent(appContext,
                                    com.example.budgetapp.ui.AutoTrackConfirmActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                            appContext.startActivity(intent);
                            scheduleConfirmLaunchWatchdog(appContext, recoveredLaunchSeq);
                            Toast.makeText(appContext,
                                    "已恢复上次未完成的账单，请重新核对后确认",
                                    Toast.LENGTH_LONG).show();
                        } catch (Throwable t) {
                            Log.e(TAG, "Unable to reopen recovered confirmation", t);
                            // Keep the encrypted active draft intact and expose the minimized handle so
                            // the user can reopen it manually instead of silently losing the transaction.
                            synchronized (PENDING_CONFIRM_LOCK) {
                                CONFIRM_LAUNCH_SEQ.incrementAndGet();
                                cancelConfirmLaunchWatchdogLocked();
                                confirmLaunchBlocked = true;
                                isConfirmActivityVisible = false;
                                isWindowShowing = false;
                            }
                            showMinimizedHandle(appContext);
                            persistConfirmationRecovery();
                        }
                    } else if (shouldScheduleNext) {
                        persistConfirmationRecovery();
                        scheduleNextPendingConfirmation();
                    }
                });
    }

    public static void setConfirmActivityVisible(boolean visible) {
        com.example.budgetapp.ui.AutoTrackConfirmState state =
                com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
        synchronized (PENDING_CONFIRM_LOCK) {
            isConfirmActivityVisible = visible;
            if (visible) {
                isWindowShowing = true;
                confirmLaunchConfirmed = true;
                confirmLaunchBlocked = false;
                cancelConfirmLaunchWatchdogLocked();
                return;
            }
            if (state.active) {
                // The Activity may have been minimized or backgrounded. The current draft remains
                // active, so queued prompts must wait until the user saves or dismisses it.
                isWindowShowing = false;
                return;
            }
            isWindowShowing = false;
        }
        scheduleNextPendingConfirmation();
    }

    /**
     * Receives every live prompt. When a confirmation draft is already active, the new prompt
     * is appended instead of resetting the singleton state and overwriting the user's edits.
     */
    private static void applyHistoricalContextWarning(
            com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item) {
        if (item == null || item.batchIndex >= 0 || TextUtils.isEmpty(item.sourceText)) return;
        if (item.amountReviewWarning != null && item.amountReviewWarning.contains("疑似历史账单")) {
            return;
        }
        long explicitTime = item.fingerprintTimePrecision
                != com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE
                ? item.transactionTime : 0L;
        com.example.budgetapp.util.autotrack.TransactionContextClassifier.Classification ctx =
                com.example.budgetapp.util.autotrack.TransactionContextClassifier.classify(
                        item.sourceText, explicitTime, System.currentTimeMillis());
        if (!ctx.isHistorical) return;
        item.requiresAmountReview = true;
        String historyWarning = "疑似历史账单（" + ctx.reason + "），请确认并非重复记录后再保存。";
        if (TextUtils.isEmpty(item.amountReviewWarning)) {
            item.amountReviewWarning = historyWarning;
        } else {
            item.amountReviewWarning = historyWarning + "；" + item.amountReviewWarning;
        }
    }

    static boolean isCompatibleOcrResultClass(
            String packageName, String capturedClassName, String currentClassName) {
        if (capturedClassName == null || capturedClassName.isEmpty()
                || currentClassName == null || currentClassName.isEmpty()
                || capturedClassName.equals(currentClassName)) {
            return true;
        }
        return "com.eg.android.AlipayGphone".equals(packageName)
                && currentClassName.startsWith("com.alipay.mobile.antcardsdk.");
    }

    private static void logConfirmFlow(
            Context appContext,
            com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item,
            String message) {
        if (appContext == null || !com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(appContext)) {
            return;
        }
        String logTag = (item != null && !android.text.TextUtils.isEmpty(item.packageName))
                ? item.packageName : TAG;
        com.example.budgetapp.util.AutoTrackLogManager.addLog(logTag, message);
    }

    public static void openConfirmPopup(
            Context context, com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item) {
        if (context == null || item == null) return;
        com.example.budgetapp.util.autotrack.SeamlessAiFallback.notePackageConfirmed(item.packageName);
        if (!"NOTIFICATION".equalsIgnoreCase(item.sourceKind)) {
            String channelHint = ((item.payMethodRaw == null ? "" : item.payMethodRaw)
                    + " " + (item.appName == null ? "" : item.appName)).trim();
            com.example.budgetapp.util.autotrack.NotificationPaymentRules
                    .recordNonNotificationConfirm(item.packageName, channelHint, item.amount, item.type, System.currentTimeMillis());
        }
        applyHistoricalContextWarning(item);
        Context appContext = context.getApplicationContext();
        long nowElapsed = SystemClock.elapsedRealtime();
        com.example.budgetapp.util.autotrack.ConfirmDedupPolicy.Decision dedup = buildConfirmDedupDecision(item);
        final String promptSig = dedup.bizKey;
        final long suppressTtlMs = dedup.suppressTtlMs;

        AutoTrackConfirmQueue.EnqueueResult enqueueResult = null;
        boolean slotBusy = false;
        boolean stateActiveSnapshot = false;
        boolean activityVisibleSnapshot = false;
        boolean windowShowingSnapshot = false;
        boolean launchBlockedSnapshot = false;
        long sinceLaunchSnapshot = 0L;
        int pendingCount = 0;
        boolean suppressed = false;
        boolean screenReady = isScreenReadyForConfirm(appContext);
        synchronized (PENDING_CONFIRM_LOCK) {
            if (isSamePagePromptSuppressed(appContext, promptSig, suppressTtlMs, nowElapsed)) {
                suppressed = true;
            } else {
                pendingConfirmContext = appContext;
                com.example.budgetapp.ui.AutoTrackConfirmState state =
                        com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
                stateActiveSnapshot = state.active;
                activityVisibleSnapshot = isConfirmActivityVisible;
                windowShowingSnapshot = isWindowShowing;
                launchBlockedSnapshot = confirmLaunchBlocked;
                sinceLaunchSnapshot = nowElapsed - lastWindowLaunchTime;
                slotBusy = stateActiveSnapshot || activityVisibleSnapshot || windowShowingSnapshot;
                boolean currentDraftActive = slotBusy || !PENDING_CONFIRM_QUEUE.isEmpty() || !screenReady;
                if (currentDraftActive) {
                    if (promptSig.equals(activeConfirmPromptSignature)
                            || PENDING_CONFIRM_QUEUE.contains(promptSig)) {
                        Log.i(TAG, "openConfirmPopup: 当前或待确认队列中已存在相同交易，跳过重复提示");
                        logConfirmFlow(appContext, item, "openConfirmPopup 跳过：当前或待确认队列中已存在相同交易");
                        return;
                    }
                    enqueueResult = PENDING_CONFIRM_QUEUE.enqueue(promptSig, item);
                    pendingCount = PENDING_CONFIRM_QUEUE.size();
                } else {
                    activeConfirmPromptSignature = promptSig;
                    // Reserve the current slot before leaving the lock. A concurrent callback will
                    // enqueue behind this item instead of opening a second Activity.
                    isWindowShowing = true;
                }
            }
        }
        if (suppressed) {
            Log.i(TAG, "openConfirmPopup: 该笔已在展示后防回弹窗口内（" + dedup.reasonCode + "），跳过");
            logConfirmFlow(appContext, item, "openConfirmPopup 跳过：展示后防回弹窗口内（" + dedup.reasonCode + "）");
            return;
        }

        if (enqueueResult != null) {
            if (enqueueResult == AutoTrackConfirmQueue.EnqueueResult.ENQUEUED) {
                // 队列本身以稳定 bizKey 为键去重；不再按「金额|方向」粗键拦截，避免误杀稍后真实同额消费。
                persistConfirmationRecovery();
                boolean handleShowing = com.example.budgetapp.ui.MinimizedAutoTrackHandle.isShowing();
                boolean canOverlay = android.provider.Settings.canDrawOverlays(appContext);
                Log.i(TAG, "自动记账确认项已加入队列，待处理 " + pendingCount
                        + " 笔（stateActive=" + stateActiveSnapshot
                        + ", activityVisible=" + activityVisibleSnapshot
                        + ", windowShowing=" + windowShowingSnapshot
                        + ", handleShowing=" + handleShowing
                        + ", launchBlocked=" + launchBlockedSnapshot
                        + ", canOverlay=" + canOverlay + "）");
                logConfirmFlow(appContext, item, "openConfirmPopup 入队：待处理 " + pendingCount + " 笔");
                if (!slotBusy) {
                    if (screenReady) {
                        // 防止无活动弹窗时队列被残留项永久堵死，立即调度消费队头。
                        Log.i(TAG, "openConfirmPopup: 当前无活动弹窗，立即调度消费待确认队列");
                        scheduleNextPendingConfirmation();
                    } else {
                        Log.i(TAG, "openConfirmPopup: 当前息屏或锁屏，账单已入队待亮屏解锁后展示");
                    }
                } else {
                    boolean needHandleRestore = stateActiveSnapshot
                            && !activityVisibleSnapshot
                            && !handleShowing
                            && sinceLaunchSnapshot >= CONFIRM_LAUNCH_VERIFY_DELAY_MS;
                    if (needHandleRestore && canOverlay) {
                        showMinimizedHandle(appContext);
                    }
                    final int queuedDisplay = pendingCount;
                    final String toastMsg;
                    if (activityVisibleSnapshot || handleShowing) {
                        toastMsg = "已加入待确认队列（待处理 " + queuedDisplay + " 笔），请先处理当前账单";
                    } else if (needHandleRestore && canOverlay) {
                        toastMsg = "已加入待确认队列（待处理 " + queuedDisplay + " 笔），可点底部浮条处理";
                    } else {
                        toastMsg = "前方有未处理账单，请打开布卡记账处理（已排队 " + queuedDisplay + " 笔）";
                    }
                    confirmQueueHandler().post(() ->
                            Toast.makeText(appContext, toastMsg, Toast.LENGTH_SHORT).show());
                }
            } else if (enqueueResult == AutoTrackConfirmQueue.EnqueueResult.FULL) {
                Log.w(TAG, "自动记账待确认队列已满，拒绝继续堆积");
                logConfirmFlow(appContext, item, "openConfirmPopup 拒绝：待确认队列已满");
                if (!slotBusy) {
                    scheduleNextPendingConfirmation();
                }
                confirmQueueHandler().post(() ->
                        Toast.makeText(appContext,
                                "待确认队列已满（最多 " + AutoTrackConfirmQueue.DEFAULT_MAX_ITEMS
                                        + " 笔），请先处理现有账单",
                                Toast.LENGTH_LONG).show());
            }
            return;
        }

        rememberPromptSignature(appContext, promptSig, suppressTtlMs, nowElapsed);
        presentConfirmPopup(appContext, item, promptSig);
    }

    /** Dispatches the next queued item only after the previous Activity has fully left. */
    private static void scheduleNextPendingConfirmation() {
        confirmQueueHandler().postDelayed(
                SelectToSpeakService::dispatchNextPendingConfirmation,
                CONFIRM_QUEUE_DISPATCH_DELAY_MS);
    }

    private static void dispatchNextPendingConfirmation() {
        Context ctxCheck;
        synchronized (PENDING_CONFIRM_LOCK) {
            ctxCheck = pendingConfirmContext;
        }
        if (ctxCheck != null && !isScreenReadyForConfirm(ctxCheck)) {
            Log.d(TAG, "dispatchNextPendingConfirmation: 当前息屏或锁屏，暂缓拉起确认弹窗");
            return;
        }
        Context appContext;
        AutoTrackConfirmQueue.Entry entry;
        synchronized (PENDING_CONFIRM_LOCK) {
            com.example.budgetapp.ui.AutoTrackConfirmState state =
                    com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
            if (isConfirmActivityVisible || isWindowShowing || state.active) return;
            appContext = pendingConfirmContext;
            if (appContext == null) return;
            entry = PENDING_CONFIRM_QUEUE.poll();
            if (entry == null) return;
            activeConfirmPromptSignature = entry.key;
            activeConfirmItem = entry.item;
            isWindowShowing = true;
        }

        // Another channel may have reported the same payment while the first confirmation
        // was visible. Check both the compatibility preference ledger and the durable Room
        // fingerprint table on a worker thread; never perform a Room query from this handler.
        final com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fp =
                buildConfirmFingerprint(entry.item.fingerprintExact,
                        entry.item.fingerprintShort,
                        entry.item.fingerprintOrderId,
                        entry.item.fingerprintTransactionId,
                        entry.item.fingerprintCounterparty,
                        entry.item.amount,
                        entry.item.type,
                        entry.item.note != null ? entry.item.note : "",
                        entry.item.assetId,
                        entry.item.transactionTime,
                        entry.item.fingerprintTimePrecision,
                        entry.item.currencySymbol,
                        entry.item.sourceText != null ? entry.item.sourceText : "",
                        entry.item.disableFingerprint, entry.item.batchIndex >= 0);
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            boolean duplicate = false;
            try {
                long now = System.currentTimeMillis();
                duplicate = com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                        .isDuplicate(appContext, fp, now)
                        || com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                        .isPersistedDuplicate(appContext, fp, now);
            } catch (Throwable t) {
                Log.w(TAG, "queued confirmation fingerprint recheck failed; keep item for user review", t);
            }
            final boolean shouldDrop = duplicate;
            confirmQueueHandler().post(() -> {
                if (shouldDrop) {
                    Log.i(TAG, "待确认队列中的交易已由其他渠道入账，跳过重复确认");
                    synchronized (PENDING_CONFIRM_LOCK) {
                        if (entry.key.equals(activeConfirmPromptSignature)) {
                            activeConfirmPromptSignature = "";
                            activeConfirmItem = null;
                            isWindowShowing = false;
                        }
                    }
                    persistConfirmationRecovery();
                    scheduleNextPendingConfirmation();
                    return;
                }
                long nowElapsed = SystemClock.elapsedRealtime();
                // The queue key is the same-page prompt signature. Persist it only when this item
                // is actually presented, not when it is initially enqueued.
                long suppressTtlMs = buildConfirmDedupDecision(entry.item).suppressTtlMs;
                rememberPromptSignature(appContext, entry.key, suppressTtlMs, nowElapsed);
                presentConfirmPopup(appContext, entry.item, entry.key);
            });
        });
    }

    private static void presentConfirmPopup(
            Context appContext,
            com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item,
            String promptSig) {
        if (appContext == null || item == null) return;
        int type = item.type >= 0 ? item.type : 0;
        activeConfirmItem = item;
        com.example.budgetapp.ui.AutoTrackConfirmState confirmState =
                com.example.budgetapp.ui.AutoTrackConfirmState.getInstance();
        String cat = item.category != null ? item.category : "";
        String sub = (item.subCategory == null || item.subCategory.trim().isEmpty())
                ? null : item.subCategory.trim();
        String symbol = (item.currencySymbol != null && !item.currencySymbol.isEmpty())
                ? item.currencySymbol : "¥";
        confirmState.reset(item.amount, type, cat, item.note != null ? item.note : "",
                item.assetId, symbol, item.transactionTime);
        confirmState.confirmationReviewWarning = item.requiresAmountReview
                && item.amountReviewWarning != null ? item.amountReviewWarning.trim() : "";
        confirmState.disableFingerprint = item.disableFingerprint;
        confirmState.batchIndex = item.batchIndex;
        confirmState.fingerprintTransactionId = item.fingerprintTransactionId == null
                ? "" : item.fingerprintTransactionId;
        confirmState.ledgerId = item.ledgerId;
        if (sub != null) confirmState.subCategory = sub;
        if (item.remark != null) confirmState.remark = item.remark;
        if (item.excludeFromBudget) confirmState.excludeFromBudget = true;
        if (item.excludeFromStats) confirmState.excludeFromStats = true;
        if (item.refundInflow) confirmState.refundInflow = true;
        confirmState.payMethodRaw = item.payMethodRaw == null ? "" : item.payMethodRaw;
        try {
            confirmState.freezeSuggested(cat, sub, item.aiUsed,
                    item.decisionSource == null ? "" : item.decisionSource);
        } catch (Throwable ignored) {
        }
        confirmState.setSourceContext(item.sourceText != null ? item.sourceText : "",
                item.packageName != null ? item.packageName : "",
                item.appName != null ? item.appName : "");
        try {
            com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fp =
                    buildConfirmFingerprint(item.fingerprintExact, item.fingerprintShort,
                            item.fingerprintOrderId, item.fingerprintTransactionId,
                            item.fingerprintCounterparty,
                            item.amount, type, item.note != null ? item.note : "",
                            item.assetId, item.transactionTime,
                            item.fingerprintTimePrecision, item.currencySymbol,
                            item.sourceText != null ? item.sourceText : "",
                            item.disableFingerprint, item.batchIndex >= 0);
            confirmState.fingerprintExact = fp.exactKeySpec();
            confirmState.fingerprintShort = fp.shortKey;
            confirmState.fingerprintOrderId = fp.orderId;
            confirmState.fingerprintCounterparty = fp.counterparty;
            confirmState.fingerprintTimePrecision = item.fingerprintTimePrecision;
            // 未真正调用 reserve() 预留 SP，禁止伪造时间戳导致同毫秒其他通道被误排除
            confirmState.fingerprintReservedAt = 0L;
        } catch (Throwable ignored) {
        }

        final long launchSeq;
        synchronized (PENDING_CONFIRM_LOCK) {
            isWindowShowing = true;
            lastWindowLaunchTime = SystemClock.elapsedRealtime();
            launchSeq = beginConfirmLaunchAttemptLocked();
        }
        persistConfirmationRecovery();
        try {
            Intent intent = new Intent(appContext,
                    com.example.budgetapp.ui.AutoTrackConfirmActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            appContext.startActivity(intent);
            Log.i(TAG, "openConfirmPopup: 已请求拉起确认弹窗（seq=" + launchSeq + "）");
            logConfirmFlow(appContext, item, "已拉起确认弹窗");
            scheduleConfirmLaunchWatchdog(appContext, launchSeq);
        } catch (Exception e) {
            Log.e(TAG, "openConfirmPopup failed; keep the prompt recoverable", e);
            logConfirmFlow(appContext, item,
                    "拉起确认弹窗失败：" + e.getClass().getSimpleName() + ": " + e.getMessage());
            // Activity launch failure is not a user dismissal. Keep the current item active,
            // preserve its encrypted snapshot, and offer the minimized handle as a retry path.
            synchronized (PENDING_CONFIRM_LOCK) {
                CONFIRM_LAUNCH_SEQ.incrementAndGet();
                cancelConfirmLaunchWatchdogLocked();
                activeConfirmItem = item;
                if (promptSig != null) activeConfirmPromptSignature = promptSig;
                isWindowShowing = false;
                isConfirmActivityVisible = false;
                confirmLaunchBlocked = true;
            }
            persistConfirmationRecovery();
            showMinimizedHandle(appContext);
            Toast.makeText(appContext,
                    "确认窗口暂时无法打开，账单已保留，可从最小化入口重新打开",
                    Toast.LENGTH_LONG).show();
        }
    }

    public static void clearLastContentSignature() {
        lastContentSignature = "";
    }

    public static void dismissAutoTrackSession() {
        dismissMinimizedHandle();
        boolean activityStillVisible = isConfirmActivityVisible;
        com.example.budgetapp.ui.AutoTrackConfirmState.getInstance().clear();
        synchronized (PENDING_CONFIRM_LOCK) {
            CONFIRM_LAUNCH_SEQ.incrementAndGet();
            cancelConfirmLaunchWatchdogLocked();
            activeConfirmPromptSignature = "";
            activeConfirmItem = null;
            isWindowShowing = false;
            confirmLaunchConfirmed = false;
            confirmLaunchBlocked = false;
            lastMinimizeCallElapsed = 0L;
        }
        persistConfirmationRecovery();
        // Do not mark the Activity invisible here. The Activity's onDestroy callback owns that
        // transition; dispatching before it finishes could overlap two confirmation sheets.
        lastWindowDismissTime = System.currentTimeMillis();
        if (!activityStillVisible) scheduleNextPendingConfirmation();
    }

    // 内部类，用于同时记录数值和识别到的符号
    private static class AmountResult {
        double value;
        String symbol;
        AmountResult(double value, String symbol) {
            this.value = value;
            this.symbol = symbol;
        }
    }
    private void startForegroundNotification() {
        try {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID, "自动记账服务监控", NotificationManager.IMPORTANCE_LOW);
                if (manager != null) manager.createNotificationChannel(channel);
            }
            Intent intent = AppIconManager.createLaunchIntent(this);
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    this, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder builder = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ?
                    new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
            Notification notification = builder.setSmallIcon(R.drawable.ic_stat_booka)
                    .setLargeIcon(AppIconManager.getNotificationLargeIcon(this))
                    .setContentTitle("布卡记账").setContentText("招财进宝 财源广进").setContentIntent(pendingIntent).setOngoing(true).build();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Exception e) { Log.e(TAG, "Foreground service failed", e); }
    }

    // 兼容方法 1：无交易时间，无对方资产对象
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark, assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType, excludeFromBudget, 0L, 0, null, null);
    }

    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark, assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType, excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub, false, "", false);
    }

    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark, assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType, excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub, excludeFromStats, tags, pendingReimburse, false);
    }

    /**
     * 核心入库重载：refundInflow=true 表示 type=0（不计收支）的退款/押金退回，资产方向按入账处理
     * （储蓄/现金类 +amount，信用负债类 -amount 减少欠款），不再默认按支出扣减。
     */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow) {
        Context appContext = context.getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                persistTransactionSync(appContext, amount, type, category, subCategory, note, remark,
                        assetId, currencySymbol, photoPath, transactionTime, targetObject,
                        liabilityLoanType, excludeFromBudget, ledgerId, learnSource, suggestedCat,
                        suggestedSub, excludeFromStats, tags, pendingReimburse, refundInflow);
            } catch (Throwable t) {
                Log.e("AutoTrackService", "saveTransactionToDatabase failed", t);
            }
        });
    }

    /** 带成功回调的异步入口：仅在数据库事务真正提交成功后回调（主线程）。 */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, Runnable onSaved) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow, onSaved, null);
    }

    /** 带成功/失败回调的异步写入；失败时保留确认草稿，允许用户重试。 */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, Runnable onSaved, Runnable onFailed) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow, onSaved, onFailed, null);
    }

    /** 保留旧调用签名；没有传入指纹时仅使用传统持久化路径。 */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, Runnable onSaved, Runnable onFailed, Runnable onCommitted) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow,
                onSaved, onFailed, onCommitted, null);
    }

    /** 保留旧的原子保存签名；没有重复回调时沿用失败回调作为兼容兜底。 */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, Runnable onSaved, Runnable onFailed, Runnable onCommitted, com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow,
                onSaved, onFailed, null, onCommitted, fingerprint);
    }

    /** 最终查重在 Room 写事务中执行，避免两个确认窗并发提交同一笔交易。 */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, Runnable onSaved, Runnable onFailed, Runnable onDuplicate, Runnable onCommitted, com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint) {
        saveTransactionToDatabase(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow,
                onSaved, onFailed, onDuplicate, onCommitted, fingerprint, "");
    }

    /** 带独立「位置」栏的确认窗保存入口：location 写入 Transaction.location，不再混入备注。 */
    public static void saveTransactionToDatabase(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, Runnable onSaved, Runnable onFailed, Runnable onDuplicate, Runnable onCommitted, com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint, String location) {
        Context appContext = context.getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                Transaction saved = persistTransactionSync(appContext, amount, type, category, subCategory, note, remark,
                        assetId, currencySymbol, photoPath, transactionTime, targetObject,
                        liabilityLoanType, excludeFromBudget, ledgerId, learnSource, suggestedCat,
                        suggestedSub, excludeFromStats, tags, pendingReimburse, refundInflow, fingerprint, location);
                if (saved != null) {
                    try {
                        if (onCommitted != null) onCommitted.run();
                    } catch (Throwable callbackError) {
                        Log.w("AutoTrackService", "post-commit callback failed", callbackError);
                    }
                    if (onSaved != null) new Handler(Looper.getMainLooper()).post(onSaved);
                } else if (onFailed != null) {
                    new Handler(Looper.getMainLooper()).post(onFailed);
                }
            } catch (com.example.budgetapp.util.autotrack.DuplicateFingerprintException duplicate) {
                Log.i("AutoTrackService", "ordinary save rejected by Room fingerprint gate", duplicate);
                Runnable callback = onDuplicate != null ? onDuplicate : onFailed;
                if (callback != null) new Handler(Looper.getMainLooper()).post(callback);
            } catch (Throwable t) {
                Log.e("AutoTrackService", "saveTransactionToDatabase failed", t);
                if (onFailed != null) new Handler(Looper.getMainLooper()).post(onFailed);
            }
        });
    }

    /**
     * 同步落库核心：供自动记账引擎在后台线程调用，以便确认提交成功后再更新指纹/待确认队列。
     * 与异步入口共用同一事务、资产余额更新、向量学习与同步逻辑。
     */
    public static Transaction persistTransactionSync(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow) {
        return persistTransactionSyncInternal(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow, null, "");
    }

    public static Transaction persistTransactionSync(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint) {
        return persistTransactionSyncInternal(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow, fingerprint, "");
    }

    public static Transaction persistTransactionSync(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint, String location) {
        return persistTransactionSyncInternal(context, amount, type, category, subCategory, note, remark,
                assetId, currencySymbol, photoPath, transactionTime, targetObject, liabilityLoanType,
                excludeFromBudget, ledgerId, learnSource, suggestedCat, suggestedSub,
                excludeFromStats, tags, pendingReimburse, refundInflow, fingerprint, location);
    }

    private static Transaction persistTransactionSyncInternal(Context context, double amount, int type, String category, String subCategory, String note, String remark, int assetId, String currencySymbol, String photoPath, long transactionTime, String targetObject, int liabilityLoanType, boolean excludeFromBudget, long ledgerId, int learnSource, String suggestedCat, String suggestedSub, boolean excludeFromStats, String tags, boolean pendingReimburse, boolean refundInflow, com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint, String location) {
        Context appContext = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(appContext);
            if (ledgerId > 0L) {
                com.example.budgetapp.database.LedgerEntity targetLedger = db.ledgerDao().getLedgerByIdSync(ledgerId);
                if (targetLedger != null && targetLedger.isAaMode()) {
                    if (type == 0 && !refundInflow) {
                        com.example.budgetapp.aa.AaQuickRecordHelper.QuickAaInsertResult res =
                                com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                                        appContext,
                                        ledgerId,
                                        amount,
                                        category,
                                        subCategory,
                                        note,
                                        remark,
                                        transactionTime,
                                        fingerprint
                                );
                        Transaction aaTx = new Transaction();
                        aaTx.date = transactionTime;
                        aaTx.type = type;
                        aaTx.category = category;
                        aaTx.subCategory = subCategory;
                        aaTx.amount = amount;
                        aaTx.note = note;
                        aaTx.currencySymbol = currencySymbol;
                        aaTx.ledgerId = ledgerId;
                        if (res != null) {
                            com.example.budgetapp.events.LedgerChangeBus.publish(
                                    com.example.budgetapp.events.LedgerChangeEvent.AA);
                            com.example.budgetapp.events.LedgerChangeBus.publish(
                                    com.example.budgetapp.events.LedgerChangeEvent.TRANSACTION);
                            boolean notified = false;
                            try {
                                notified = com.example.budgetapp.util.SuperIslandNotifier
                                        .notifyRecordSavedSync(appContext, aaTx);
                            } catch (Throwable notifierError) {
                                Log.w("AutoTrackService", "AA save notification failed after commit", notifierError);
                            }
                            if (!notified) {
                                String tip = String.format(
                                        Locale.CHINA,
                                        "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                                        res.getLedgerName(), amount, res.getPayerName(), res.getMemberCount()
                                );
                                new Handler(Looper.getMainLooper()).post(() ->
                                        Toast.makeText(appContext, tip, Toast.LENGTH_SHORT).show());
                            }
                            return aaTx;
                        }
                        return null;
                    }
                }
            }

            // 账单写入与资产余额更新必须在同一 Room 事务内完成，避免中途异常或并发写入留下“账单在、余额未改”的半成品
            final int bootCount = com.example.budgetapp.util.autotrack.TransactionFingerprintStore.readBootCount(appContext);
            final Transaction[] insertedHolder = new Transaction[1];
            db.runInTransaction(() -> {
                if (fingerprint != null
                        && com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                        .isPersistedDuplicate(db, fingerprint, System.currentTimeMillis(), bootCount)) {
                    throw new com.example.budgetapp.util.autotrack.DuplicateFingerprintException();
                }
                Transaction t = new Transaction();
                t.date = transactionTime;
                t.type = type;
                t.category = category;
                t.subCategory = subCategory;
                t.amount = amount;
                t.note = note;
                t.remark = remark;
                t.location = location == null ? "" : location.trim();
                t.assetId = assetId;
                t.currencySymbol = currencySymbol;
                t.photoPath = photoPath;
                t.targetObject = targetObject;
                t.excludeFromBudget = excludeFromBudget;
                t.excludeFromStats = excludeFromStats && (type == 0 || type == 1);
                t.tags = tags != null ? tags : "";
                if (type == 0 && pendingReimburse) {
                    t.reimburseStatus = Transaction.REIMBURSE_PENDING;
                }
                t.ledgerId = ledgerId > 0L
                        ? ledgerId
                        : com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(appContext);
                // 自动通道禁止「时间相近即合并」：同店同额两笔真实消费必须各自新增入账并各自同步资产。
                // 重复拦截交由上方精确指纹门禁（DuplicateFingerprintException）与用户确认弹窗负责。
                // 使用返回主键的插入：后续向量样本按 t.id 关联（void insert 不会回填自增 id）
                long newTxId = db.transactionDao().insertAndReturnId(t);
                if (newTxId > 0L && newTxId <= Integer.MAX_VALUE) {
                    t.id = (int) newTxId;
                }
                insertedHolder[0] = t;

                // 1. 同步目标资产(如存在)
                if (targetObject != null && !targetObject.isEmpty() && liabilityLoanType != -1) {
                    // 负债借入或借出：增加对应账户金额
                    List<AssetAccount> targets = db.assetAccountDao().getAssetsByTypeSync(liabilityLoanType);
                    AssetAccount existingTarget = null;
                    if (targets != null) {
                        for (AssetAccount a : targets) {
                            if (a.name.equals(targetObject)) {
                                existingTarget = a;
                                break;
                            }
                        }
                    }
                    if (existingTarget != null) {
                        existingTarget.amount += amount;
                        db.assetAccountDao().update(existingTarget);
                    } else {
                        AssetAccount newTarget = new AssetAccount(targetObject, 0, liabilityLoanType);
                        newTarget.amount = amount;
                        db.assetAccountDao().insert(newTarget);
                    }
                } else if (type == 0 && !refundInflow && remark != null && !remark.isEmpty()) {
                    // 支出还款：检查备注是否匹配负债账户名称
                    AssetAccount liabilityAccount = db.assetAccountDao().getAssetByNameAndType(remark, 1);
                    if (liabilityAccount != null) {
                        liabilityAccount.amount -= amount;
                        if (liabilityAccount.amount <= 0) {
                            liabilityAccount.amount = 0;
                        }
                        db.assetAccountDao().update(liabilityAccount);
                    }
                } else if (type == 1 && remark != null && !remark.isEmpty()) {
                    // 收入收款：检查备注是否匹配借出账户名称
                    AssetAccount lentAccount = db.assetAccountDao().getAssetByNameAndType(remark, 2);
                    if (lentAccount != null) {
                        lentAccount.amount -= amount;
                        if (lentAccount.amount <= 0) {
                            lentAccount.amount = 0;
                        }
                        db.assetAccountDao().update(lentAccount);
                    }
                }

                // 2. 同步己方资产
                if (assetId != 0) {
                    AssetAccount asset = db.assetAccountDao().getAssetByIdSync(assetId);
                    if (asset != null) {
                        if (asset.type == 0) {
                            if (type == 1 || refundInflow) asset.amount += amount;
                            else asset.amount -= amount;
                        } else if (asset.type == 1 || asset.type == 2) {
                            if (type == 1 || refundInflow) asset.amount -= amount;
                            else asset.amount += amount;
                        }
                        db.assetAccountDao().update(asset);
                    }
                }
                if (fingerprint != null) {
                    com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                            .recordInDatabase(db, fingerprint, System.currentTimeMillis(), t.id, bootCount);
                }
            });

            Transaction t = insertedHolder[0];
            if (t == null) return null;
            com.example.budgetapp.events.LedgerChangeBus.publish(
                    com.example.budgetapp.events.LedgerChangeEvent.TRANSACTION);
            com.example.budgetapp.events.LedgerChangeBus.publish(
                    com.example.budgetapp.events.LedgerChangeEvent.ASSET);

            // 商户/摘要历史记忆：只记住用户最终确认的分类（learnSource < 0 表示未经确认的静默入账，不学习）
            try {
                if (learnSource >= 0) {
                    com.example.budgetapp.util.autotrack.MerchantCategoryMemory.remember(
                            appContext, type, note, category, subCategory);
                }
            } catch (Throwable ignored) {
            }

            try {
                if (t.tags != null && !t.tags.isEmpty()) {
                    com.example.budgetapp.util.TagManager.recordUsedTags(
                            appContext,
                            com.example.budgetapp.util.TagManager.parseTags(t.tags));
                }
            } catch (Throwable ignored) {
            }

            // 【向量分类】保存即学习（FR-5.5）：异步入队，失败静默，不影响记账
            try {
                if (learnSource >= 0) {
                    com.example.budgetapp.vector.VectorLearningQueue.get(appContext)
                            .enqueueSaved(note, type, category, subCategory, learnSource, t.id,
                                    suggestedCat, suggestedSub);
                }
            } catch (Throwable e) {
                Log.w("AutoTrackService", "enqueue vector sample failed", e);
            }

            // 👇👇👇 一键刷新所有桌面小组件 👇👇👇
            try {
                com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
            } catch (Throwable sideEffectError) {
                Log.w("AutoTrackService", "widget refresh failed after transaction commit", sideEffectError);
            }
            try {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(appContext);
            } catch (Throwable sideEffectError) {
                Log.w("AutoTrackService", "backup trigger failed after transaction commit", sideEffectError);
            }
            try {
                com.example.budgetapp.util.SuperIslandNotifier.notifyRecordSaved(appContext, t);
            } catch (Throwable sideEffectError) {
                Log.w("AutoTrackService", "save notification failed after transaction commit", sideEffectError);
            }
        return t;
    }

    /**
     * 自动记账确认窗的「转账」模式落库：从 fromAssetId 转入 toAssetId。
     * 与 FinanceViewModel.transferAsset 保持一致：生成 type=2 / category=资产互转 的记录，
     * 同时扣减转出账户、增加转入账户余额（负债账户方向相反）。
     */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags) {
        saveTransferToDatabase(context, amount, fromAssetId, toAssetId, remark, transactionTime,
                currencySymbol, excludeFromBudget, excludeFromStats, tags, null);
    }

    /** 带成功回调的转账写入：仅在双边余额与交易同一事务提交后回调（主线程）。 */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags,
                                              Runnable onSaved) {
        saveTransferToDatabase(context, amount, fromAssetId, toAssetId, remark, transactionTime,
                currencySymbol, excludeFromBudget, excludeFromStats, tags, onSaved, null);
    }

    /** 转账失败也回调主线程；账户读取、余额更新与交易写入全部在同一 Room 事务内。 */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags,
                                              Runnable onSaved, Runnable onFailed) {
        saveTransferToDatabase(context, amount, fromAssetId, toAssetId, remark, transactionTime,
                currencySymbol, excludeFromBudget, excludeFromStats, tags, onSaved, onFailed, null);
    }

    /** 在主线程成功回调之前先同步提交持久化去重指纹；旧调用默认使用默认账本。 */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags,
                                              Runnable onSaved, Runnable onFailed, Runnable onCommitted) {
        saveTransferToDatabase(context, amount, fromAssetId, toAssetId, remark, transactionTime,
                currencySymbol, excludeFromBudget, excludeFromStats, tags, 0L,
                onSaved, onFailed, onCommitted);
    }

    /** 保留旧转账调用签名；未传 Room 指纹时仍支持默认行为。 */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags,
                                              long ledgerId, Runnable onSaved, Runnable onFailed,
                                              Runnable onCommitted) {
        saveTransferToDatabase(context, amount, fromAssetId, toAssetId, remark, transactionTime,
                currencySymbol, excludeFromBudget, excludeFromStats, tags, ledgerId,
                onSaved, onFailed, onCommitted, null);
    }

    /** 保留旧转账原子保存签名；未提供重复回调时沿用失败回调。 */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags,
                                              long ledgerId, Runnable onSaved, Runnable onFailed,
                                              Runnable onCommitted,
                                              com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint) {
        saveTransferToDatabase(context, amount, fromAssetId, toAssetId, remark, transactionTime,
                currencySymbol, excludeFromBudget, excludeFromStats, tags, ledgerId,
                onSaved, onFailed, null, onCommitted, fingerprint);
    }

    /** 转账最终查重、双边余额、交易记录和指纹同事务提交。 */
    public static void saveTransferToDatabase(Context context, double amount, int fromAssetId, int toAssetId,
                                              String remark, long transactionTime, String currencySymbol,
                                              boolean excludeFromBudget, boolean excludeFromStats, String tags,
                                              long ledgerId, Runnable onSaved, Runnable onFailed,
                                              Runnable onDuplicate, Runnable onCommitted,
                                              com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint fingerprint) {
        Context appContext = context.getApplicationContext();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appContext);
                final int bootCount = com.example.budgetapp.util.autotrack.TransactionFingerprintStore.readBootCount(appContext);
                final Transaction[] savedHolder = new Transaction[1];
                db.runInTransaction(() -> {
                    if (fingerprint != null
                            && com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                            .isPersistedDuplicate(db, fingerprint, System.currentTimeMillis(), bootCount)) {
                        throw new com.example.budgetapp.util.autotrack.DuplicateFingerprintException();
                    }
                    AssetAccount from = db.assetAccountDao().getAssetByIdSync(fromAssetId);
                    AssetAccount to = db.assetAccountDao().getAssetByIdSync(toAssetId);
                    if (from == null || to == null || from.id == to.id) {
                        throw new IllegalStateException("转账账户不存在或不能相同，请重新选择账户");
                    }
                    if (!com.example.budgetapp.transfer.TransferBalanceRules.isValidTransferLink(from.id, to.id, amount)) {
                        throw new IllegalStateException("转账金额必须大于0");
                    }

                    Transaction t = new Transaction();
                    t.date = transactionTime > 0L ? transactionTime : System.currentTimeMillis();
                    t.type = 2;
                    t.category = "资产互转";
                    t.subCategory = "";
                    t.amount = amount;
                    t.note = (from.name != null ? from.name : "") + " -> "
                            + (to.name != null ? to.name : "");
                    t.remark = remark != null ? remark : "";
                    t.assetId = from.id;
                    t.targetAssetId = to.id;
                    t.targetAmount = amount;
                    t.transferBalanceApplied = true;
                    t.currencySymbol = currencySymbol != null ? currencySymbol : "¥";
                    t.excludeFromBudget = excludeFromBudget;
                    t.excludeFromStats = excludeFromStats;
                    t.tags = tags != null ? tags : "";
                    t.ledgerId = ledgerId > 0L
                            ? ledgerId
                            : com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(appContext);

                    if (from.type == 1) from.amount += amount;
                    else from.amount -= amount;
                    if (to.type == 1) to.amount -= amount;
                    else to.amount += amount;
                    db.assetAccountDao().update(from);
                    db.assetAccountDao().update(to);
                    long newId = db.transactionDao().insertAndReturnId(t);
                    if (newId > 0L && newId <= Integer.MAX_VALUE) t.id = (int) newId;
                    savedHolder[0] = t;
                    if (fingerprint != null) {
                        com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                                .recordInDatabase(db, fingerprint, System.currentTimeMillis(), t.id, bootCount);
                    }
                });

                Transaction saved = savedHolder[0];
                if (saved == null) throw new IllegalStateException("转账未写入数据库");
                // The transaction is committed. Write the idempotency fingerprint before
                // non-critical UI/backup side effects and before posting success to the Activity.
                try {
                    if (onCommitted != null) onCommitted.run();
                } catch (Throwable callbackError) {
                    Log.w("AutoTrackService", "transfer post-commit fingerprint failed", callbackError);
                }
                try {
                    if (saved.tags != null && !saved.tags.isEmpty()) {
                        com.example.budgetapp.util.TagManager.recordUsedTags(
                                appContext,
                                com.example.budgetapp.util.TagManager.parseTags(saved.tags));
                    }
                } catch (Throwable ignored) {
                }
                com.example.budgetapp.events.LedgerChangeBus.publish(
                        com.example.budgetapp.events.LedgerChangeEvent.TRANSACTION);
                com.example.budgetapp.events.LedgerChangeBus.publish(
                        com.example.budgetapp.events.LedgerChangeEvent.ASSET);
                try {
                    com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
                } catch (Throwable sideEffectError) {
                    Log.w("AutoTrackService", "transfer widget refresh failed after commit", sideEffectError);
                }
                try {
                    com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(appContext);
                } catch (Throwable sideEffectError) {
                    Log.w("AutoTrackService", "transfer backup trigger failed after commit", sideEffectError);
                }
                try {
                    com.example.budgetapp.util.SuperIslandNotifier.notifyRecordSaved(appContext, saved);
                } catch (Throwable sideEffectError) {
                    Log.w("AutoTrackService", "transfer notification failed after commit", sideEffectError);
                }
                if (onSaved != null) new Handler(Looper.getMainLooper()).post(onSaved);
            } catch (com.example.budgetapp.util.autotrack.DuplicateFingerprintException duplicate) {
                Log.i("AutoTrackService", "transfer save rejected by Room fingerprint gate", duplicate);
                Runnable callback = onDuplicate != null ? onDuplicate : onFailed;
                if (callback != null) new Handler(Looper.getMainLooper()).post(callback);
            } catch (Throwable e) {
                Log.e("AutoTrackService", "saveTransferToDatabase failed", e);
                if (onFailed != null) new Handler(Looper.getMainLooper()).post(onFailed);
            }
        });
    }

    /**
     * 专门适配支付宝“账单详情”页面 (包含常规账单与免密支付/外卖账单/二手交易收款/淘宝订单)
     * 提取实际的交易时间、商品说明/收款方、付款方式(资产)，并自动识别支出/收入，将账单记录在实际发生的时间
     */
    private boolean handleAlipayBillDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        List<String> pageLines = new ArrayList<>();
        boolean isBillDetail = false;
        boolean hasBillDetailTitle = false;
        boolean hasOrderNoField = false;
        boolean hasPaymentMethodField = false;
        boolean hasTimeField = false;
        boolean hasMerchantField = false;
        String merchantInfo = "";
        String fallbackTitle = "";
        String timeString = "";
        String paymentMethod = "";
        double amount = -1;
        int type = 0; // 默认 0 为支出，1 为收入
        boolean typeExplicit = false; // 金额节点带显式 +/- 符号或「支出/收入」前缀
        StringBuilder pageText = new StringBuilder();

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;
            if (!content.isEmpty()) {
                if (pageText.length() > 0) pageText.append('\n');
                pageText.append(content);
                pageLines.add(content);
            }

            // 1. 识别页面特征（A-07：单独的「订单号/交易详情」不足以证明是账单详情页）
            if ("账单详情".equals(content)) {
                isBillDetail = true;
                hasBillDetailTitle = true;
            } else if ("商家订单号".equals(content) || "订单号".equals(content) || "交易订单号".equals(content)) {
                isBillDetail = true;
                hasOrderNoField = true;
            } else if ("交易详情".equals(content)) {
                isBillDetail = true;
            }

            // 2. 提取金额和收支类型（只取第一个金额，避免多金额页面后值覆盖前值）
            boolean amountFoundThisTurn = false;
            if (amount == -1 && content.startsWith("支出") && content.endsWith("元")) {
                try {
                    String cleanAmount = content.replace("支出", "").replace("元", "").replace(",", "").trim();
                    amount = Double.parseDouble(cleanAmount);
                    type = 0;
                    typeExplicit = true;
                    amountFoundThisTurn = true;
                } catch (Exception e) {}
            } else if (amount == -1 && content.startsWith("收入") && content.endsWith("元")) {
                try {
                    String cleanAmount = content.replace("收入", "").replace("元", "").replace(",", "").trim();
                    amount = Double.parseDouble(cleanAmount);
                    type = 1;
                    typeExplicit = true;
                    amountFoundThisTurn = true;
                } catch (Exception e) {}
            } else if (SCAN_INLINE_PATTERN_1.matcher(content).matches() && amount == -1) {
                try {
                    String cleanAmount = content.replace("元", "").replace("+", "").trim();
                    amount = Double.parseDouble(cleanAmount);
                    type = content.startsWith("+") ? 1 : 0;
                    if (amount < 0) {
                        amount = Math.abs(amount);
                        type = 0;
                    }
                    typeExplicit = content.startsWith("+") || content.startsWith("-");
                    amountFoundThisTurn = true;
                } catch (Exception e) {}
            } else if (SCAN_INLINE_PATTERN_2.matcher(content).matches() && amount == -1 && !content.equals("1") && !content.equals("0")) {
                if (content.startsWith("+") || content.startsWith("-") || content.contains(".")) {
                    try {
                        String cleanAmount = content.replace("+", "").replace("-", "").replace(",", "").trim();
                        amount = Double.parseDouble(cleanAmount);
                        type = content.startsWith("+") ? 1 : 0;
                        typeExplicit = content.startsWith("+") || content.startsWith("-");
                        amountFoundThisTurn = true;
                    } catch (Exception e) {}
                }
            }

            // 【核心补丁 1】：抓取金额正上方的节点作为兜底标题 (如 "裕华**店")
            if (amountFoundThisTurn && i > 0 && fallbackTitle.isEmpty()) {
                com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                String prevContent = !prevText.isEmpty() ? prevText : prevDesc;
                if (!prevContent.isEmpty() && !prevContent.contains("账单详情") && !prevContent.contains("返回")) {
                    fallbackTitle = prevContent;
                }
            }

            // 3. 提取支付方式 (用于模糊匹配资产)
            if ("付款方式".equals(content) || "支付方式".equals(content)) {
                hasPaymentMethodField = true;
                String val = findNextNonEmptyValue(allNodes, i);
                if (!val.isEmpty()) paymentMethod = val;
            } else if (content.startsWith("付款方式：") || content.startsWith("付款方式:")
                    || content.startsWith("支付方式：") || content.startsWith("支付方式:")) {
                hasPaymentMethodField = true;
                int colonIdx = Math.max(content.indexOf('：'), content.indexOf(':'));
                if (colonIdx >= 0 && colonIdx + 1 < content.length()) {
                    paymentMethod = content.substring(colonIdx + 1).trim();
                }
            }

            // 4. 提取商品说明/交易详情
            // 【核心补丁 2】：过滤淘宝图片乱码；「交易详情」只是可展开的元信息分区标题，
            // 其值通常是订单号/UUID 等编号，不再作为商户名来源，避免把编号顶到确认窗标题。
            if ("商品说明".equals(content) || "收款方全称".equals(content) || "管理自动扣款".equals(content) || "交易说明".equals(content)) {
                hasMerchantField = true;
                for (int j = i + 1; j < Math.min(allNodes.size(), i + 5); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;

                    if (!nextContent.isEmpty()) {
                        // 屏蔽淘宝图片ID特征码，防止抓到 "O1CN019h..." 这种乱码
                        if (nextContent.contains("!!") || nextContent.startsWith("O1CN")) {
                            continue;
                        }
                        // 「商品说明」常被写成客服QQ、订单号等，跳过并继续向下找真正的商户名
                        if (com.example.budgetapp.util.autotrack.MerchantNameFilter.isNoise(nextContent)) {
                            continue;
                        }
                        if (merchantInfo.isEmpty() || "商品说明".equals(content) || "交易说明".equals(content)) {
                            merchantInfo = nextContent;
                        }
                        break;
                    }
                }
            }

            // 5. 提取支付时间
            if ("支付时间".equals(content) || "创建时间".equals(content) || "收款时间".equals(content)) {
                hasTimeField = true;
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty() && nextContent.contains("-") && nextContent.contains(":")) {
                        timeString = nextContent;
                        break;
                    }
                }
            }

            // 兜底：免密支付按钮
            if (content.endsWith("免密支付") && merchantInfo.isEmpty()) {
                merchantInfo = content;
            }
        }

        // 判定：确认是账单详情页且金额提取成功（A-07：要求模板强特征，排除物流/订单/营销弹窗）
        // 有「账单详情」标题时至少还需一个真实字段；没有标题时必须同时具备单号 + 时间 + 付款方式。
        boolean strongBillTemplate = hasBillDetailTitle
                ? (hasOrderNoField || hasPaymentMethodField || hasTimeField || hasMerchantField)
                : (hasOrderNoField && hasTimeField && hasPaymentMethodField);
        if (isBillDetail && amount > 0 && strongBillTemplate) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 【核心补丁 3】：确定最终商户名 (优先使用商品长说明，如果没有则使用店名兜底)
            merchantInfo = com.example.budgetapp.util.autotrack.MerchantNameFilter
                    .sanitize(merchantInfo == null ? "" : merchantInfo);
            if (merchantInfo.isEmpty() && !fallbackTitle.isEmpty()) {
                merchantInfo = com.example.budgetapp.util.autotrack.MerchantNameFilter
                        .sanitize(fallbackTitle);
            }
            if (merchantInfo.isEmpty()) {
                merchantInfo = "支付宝账单";
            }

            // 【方向兜底】部分账单（如余额宝「体验金奖励发放」）的金额节点没有 +/- 符号，
            // 上面的解析会默认成支出；此时用强收支关键词再判一次，命中收入线索才翻转。
            if (!typeExplicit && type == 0
                    && (RecognitionRulePack.looksLikeStrongIncome(merchantInfo)
                    || RecognitionRulePack.looksLikeStrongIncome(pageText.toString()))) {
                type = 1;
            }

            // 防重复录入签名
            String signature = "alipay_bill-" + amount + "-" + type + "-" + merchantInfo + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 解析真实时间
            long parsedTimestamp = now;
            String displayTime = "";
            if (!timeString.isEmpty()) {
                try {
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                        SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        displayTime = displayFormat.format(date);
                    }
                } catch (Exception e) {}
            }

            if (displayTime.isEmpty()) {
                SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                displayTime = displayFormat.format(new java.util.Date(now));
            }

            // 备注字段：转账备注/付款备注等。它通常比「杭州闲鱼信息技术有限公司」这类平台抬头更能说明这笔钱。
            String remarkValue = com.example.budgetapp.util.autotrack.LabelValueExtractor.extractRemark(pageLines);

            // 交给统一决策/确认管道：层 1 屏蔽词、层 2 内部转账（type=2 + 双向账户路由）、
            // 重复检查与确认窗都由 deliverUnifiedBill 统一处理，避免「内部转账」分类被旧弹窗兜底成餐饮。
            com.example.budgetapp.util.autotrack.ChannelRule alipayChannel = null;
            List<com.example.budgetapp.util.autotrack.ChannelRule> alipayRules =
                    com.example.budgetapp.util.autotrack.ChannelRegistry.forPackage("com.eg.android.AlipayGphone");
            if (alipayRules != null) {
                for (com.example.budgetapp.util.autotrack.ChannelRule r : alipayRules) {
                    if (r != null && "alipay".equals(r.id)) {
                        alipayChannel = r;
                        break;
                    }
                }
            }
            com.example.budgetapp.util.autotrack.NormalizedTransaction decisionTx =
                    com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter.fromRecognizedFields(
                            amount,
                            type,
                            merchantInfo,
                            remarkValue,
                            parsedTimestamp,
                            parsedTimestamp > 0L
                                    ? com.example.budgetapp.util.autotrack.TimeRules.PRECISION_MINUTE
                                    : com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE,
                            pageText.toString(),
                            com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_ACCESSIBILITY,
                            "com.eg.android.AlipayGphone",
                            "支付宝账单详情",
                            System.currentTimeMillis(),
                            "",
                            "",
                            paymentMethod,
                            "",
                            "",
                            "");
            return deliverUnifiedBill(alipayChannel, "com.eg.android.AlipayGphone", decisionTx,
                    "a11y_confirm", "支付宝账单详情", pageText.toString(), null);
        }

        return false;
    }

    // ================= 微信适配测试代码 开始 =================
    private void debugWeChatNodeTree(AccessibilityNodeInfo root) {
        if (root == null) return;
        // 确保只处理微信
        if (root.getPackageName() == null || !"com.tencent.mm".equals(root.getPackageName().toString())) {
            return;
        }

        Log.d("WeChatDebug", "========== 开始打印微信节点树 ==========");
        printNodeRecursive(root, 0);
        Log.d("WeChatDebug", "========== 结束打印微信节点树 ==========");
    }

    private void printNodeRecursive(AccessibilityNodeInfo node, int depth) {
        if (node == null) return;

        // 生成缩进以体现层级关系
        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            indent.append("----");
        }

        // 提取节点关键信息
        String text = node.getText() != null ? node.getText().toString() : "null";
        String desc = node.getContentDescription() != null ? node.getContentDescription().toString() : "null";
        String className = node.getClassName() != null ? node.getClassName().toString() : "null";
        String viewId = node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "null";

        // 过滤掉完全没有实质内容的布局节点，减少日志噪音（可视情况注释掉这一步）
        if (!"null".equals(text) || !"null".equals(desc) || !"null".equals(viewId)) {
            Log.d("WeChatDebug", indent.toString()
                    + " Class: " + className.substring(className.lastIndexOf('.') + 1) // 简写类名
                    + " | Text: [" + text + "]"
                    + " | Desc: [" + desc + "]"
                    + " | ViewId: " + viewId);
        }

        // 递归遍历子节点
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            printNodeRecursive(node.getChild(i), depth + 1);
        }
    }
    // ================= 微信适配测试代码 结束 =================

    // 展平节点树，方便我们通过前后节点关系寻找数据（例如找 "元" 前面的数字）
    private void flattenNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> list) {
        flattenNodesBounded(node, list, 0, new int[]{0});
    }

    private void flattenNodesBounded(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> list,
                                     int depth, int[] counter) {
        if (node == null || depth > MAX_TRAVERSE_DEPTH || counter[0] >= MAX_TRAVERSE_NODES) return;
        counter[0]++;
        list.add(node);
        int count = 0;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_TRAVERSE_NODES) return;
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
            }
            if (child == null) continue;
            flattenNodesBounded(child, list, depth + 1, counter);
        }
    }

    /**
     * 专门适配微信红包领取详情页
     * 识别“已存入零钱”特征并自动记账，分类自动设为“红包”
     */
    private boolean handleWeChatRedPacketPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isRedPacketPage = false;
        boolean hasRedPacketContext = false;
        String redPacketName = "微信红包";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString() : "";

            // 1. 识别红包领取成功的核心标志（同时要求具备红包页上下文，避免普通零钱文案误触）
            if (desc.contains("已存入零钱")) {
                isRedPacketPage = true;
            }
            if (text.endsWith("的红包") || desc.endsWith("的红包")
                    || text.contains("红包记录") || desc.contains("红包记录")
                    || text.contains("红包详情") || desc.contains("红包详情")
                    || text.contains("微信红包") || desc.contains("微信红包")) {
                hasRedPacketContext = true;
            }

            // 2. 提取“xxx的红包”作为标识
            if (text.endsWith("的红包")) {
                redPacketName = text;
            }

            // 3. 提取金额（寻找“元”字前面的数字节点）
            if ("元".equals(text) && i > 0) {
                com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                if (prevNode.getText() != null) {
                    try {
                        amount = Double.parseDouble(prevNode.getText().toString());
                    } catch (Exception e) {
                        // 忽略解析错误
                    }
                }
            }
        }

        // 判定：如果是收红包页面且成功识别到金额
        if (isRedPacketPage && hasRedPacketContext && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 解决 Lambda 变量 final 要求
            final double finalAmount = amount;
            final String finalIdentifier = redPacketName;

            String signature = amount + "-1-" + finalIdentifier; // type=1 为收入
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造记录标识：时间 + 红包名 (如: 03-19 14:35 丰的红包)
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String timeNote = sdf.format(new Date(now)) + " " + finalIdentifier;

            // 自动匹配资产账户
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", "红包已存入零钱");

            // 【核心修改点】：将分类参数从 "微信" 改为 "红包"
            // type=1 代表收入
            postConfirmWindow(finalAmount, 1, "红包", timeNote, autoAssetId, "¥", root);

            return true;
        }

        return false;
    }

    /**
     * 专门适配微信支付成功页面
     * 提取商户/收款人信息作为记录标识
     */
    private static boolean isSameMerchantAuxiliaryField(String merchant, String auxiliary) {
        if (merchant == null || auxiliary == null) return false;
        String m = merchant.trim().replaceAll("\\s+", "");
        String a = auxiliary.trim().replaceAll("\\s+", "");
        if (m.isEmpty() || a.isEmpty()) return false;
        return m.equalsIgnoreCase(a) || (a.length() >= 6 && (a.contains(m) || m.contains(a)));
    }

    private boolean handleWeChatPaySuccessPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccessPage = false;
        String merchantInfo = "";
        double amount = -1;
        List<String> merchantLines = new ArrayList<>();

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            if (!text.isEmpty()) merchantLines.add(text);
            if (!desc.isEmpty() && !desc.equals(text)) merchantLines.add(desc);

            // 1. 识别“支付成功”标志
            if ("支付成功".equals(text) || "支付成功".equals(desc)) {
                isPaySuccessPage = true;

                // 商户不在状态词之后按阅读顺序猜测；循环结束后统一按明确字段标签解析。
            }

                    // 3. 提取金额（兼容日志中的全角 ￥ / 半角 ¥，以及 desc 或符号与数字拆分为相邻节点的情况）
            String amountCheckContent = !text.isEmpty() ? text : desc;
            if (amountCheckContent.contains("¥") || amountCheckContent.contains("￥")) {
                try {
                    String cleanAmount = amountCheckContent.replace("¥", "").replace("￥", "").replace(",", "").trim();
                    if (cleanAmount.isEmpty()) {
                        cleanAmount = findNextNonEmptyValue(allNodes, i).replace(",", "").trim();
                    }
                    double parsedAmount = Double.parseDouble(cleanAmount);
                    if (parsedAmount > 0) {
                        amount = parsedAmount;
                    }
                } catch (Exception e) {
                    // 解析失败则忽略，继续寻找下一个
                }
            }
        }

        // 使用统一语义金额解析器区分实付/应付/原价/优惠/退款等角色；
        // 不再用“最后一个货币金额”覆盖实付，也不把普通应付金额当成已支付金额。
        com.example.budgetapp.util.autotrack.NormalizedTransaction.AmountBreakdown wechatAmounts =
                com.example.budgetapp.util.autotrack.TransactionAmountResolver.resolve(
                        merchantLines,
                        com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.SUCCESS,
                        com.example.budgetapp.util.autotrack.NormalizedTransaction.Direction.EXPENSE,
                        "CNY",
                        "wechat_success_page");
        if (wechatAmounts.conflict || !wechatAmounts.hasActualPaid()) {
            amount = -1d;
        } else {
            amount = Double.parseDouble(wechatAmounts.actualPaid.toMajorString());
        }

        // 先使用“商户简称/商户名称/收款方”等明确标签；再回退到主金额附近且通过噪声校验的标题。
        // 不把微信支付通道名、收单机构或付款方式当成商户。
        merchantInfo = com.example.budgetapp.util.autotrack.LabelValueExtractor
                .extractMerchantIdentity(merchantLines);
        if (merchantInfo.isEmpty()) {
            merchantInfo = com.example.budgetapp.util.autotrack.LabelValueExtractor
                    .extractStoreName(merchantLines);
        }
        String wechatProductTitle = com.example.budgetapp.util.autotrack.LabelValueExtractor
                .extractProductTitle(merchantLines);
        String wechatAcquirer = com.example.budgetapp.util.autotrack.LabelValueExtractor
                .extractAcquirerName(merchantLines);
        String wechatPaymentInstrument = com.example.budgetapp.util.autotrack.LabelValueExtractor
                .extractPaymentInstrument(merchantLines);
        if (merchantInfo.isEmpty()) {
            merchantInfo = com.example.budgetapp.util.autotrack.MerchantRules
                    .extractFromLines(merchantLines);
            if (isSameMerchantAuxiliaryField(merchantInfo, wechatProductTitle)
                    || isSameMerchantAuxiliaryField(merchantInfo, wechatAcquirer)
                    || isSameMerchantAuxiliaryField(merchantInfo, wechatPaymentInstrument)
                    || com.example.budgetapp.util.autotrack.MerchantNameFilter.isChannelName(merchantInfo)) {
                merchantInfo = "";
            }
        }

        // 4. 判定：确认是支付成功页且识别到合法金额
        if (isPaySuccessPage && amount > 0) {
            long now = System.currentTimeMillis();
            // 防抖
            if (now - lastWindowDismissTime < 2500) return true;

            // 商户未知时保留空值；统一引擎仍可从原始页面文本尝试字段级提取，不伪造“微信支付”为商户。

            // 防重复录入标识
            String signature = amount + "-0-" + merchantInfo;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 【核心处理】：解决 Lambda 变量 final 限制，并构造记录标识
            final double finalAmount = amount;

            // 拼接时间戳与商户名，如：03-20 17:59 广东轻工职业技术大学
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = merchantInfo.isEmpty()
                    ? sdf.format(new Date(now))
                    : sdf.format(new Date(now)) + " " + merchantInfo;

            // 自动匹配资产账户（优先提取当前页支付方式，其次复用确认弹窗缓存的付款方式）
            int autoAssetId = resolveWeChatPaySuccessAssetId(allNodes, amount);

            // 触发记账弹窗（type=0 为支出，默认分类这里设为“购物”或“餐饮”）
            postConfirmWindow(finalAmount, 0, "购物", recordIdentifier, autoAssetId, "¥", root);

            return true;
        }

        return false;
    }

    /**
     * 快速检测输入 6 位密码末段 / 指纹弹窗事件，避免快速按键被 300ms scanRunnable 防抖吞掉。
     */
    private void detectWeChatVerifyTransitionFromEvent(AccessibilityEvent event) {
        if (event == null) return;
        long now = System.currentTimeMillis();
        if (pendingRedPacketAmount <= 0 || (now - pendingRedPacketTime) > WECHAT_PAYMENT_CACHE_TTL_MS) {
            return;
        }

        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            AccessibilityNodeInfo src = event.getSource();
            if (src != null) {
                try {
                    String content = getNodeTextOrDesc(src);
                    if ("关闭".equals(content) || "返回".equals(content)) {
                        redPacketVerifyStarted = false;
                        return;
                    }
                } finally {
                    src.recycle();
                }
            }
        }

        CharSequence eventDesc = event.getContentDescription();
        if (matchesVerifyTransitionText(eventDesc != null ? eventDesc.toString() : "")) {
            redPacketVerifyStarted = true;
            redPacketVerifyTime = now;
            return;
        }
        if (event.getText() != null) {
            for (CharSequence cs : event.getText()) {
                if (cs != null && matchesVerifyTransitionText(cs.toString())) {
                    redPacketVerifyStarted = true;
                    redPacketVerifyTime = now;
                    return;
                }
            }
        }
        AccessibilityNodeInfo source = event.getSource();
        if (source != null) {
            try {
                String desc = source.getContentDescription() != null ? source.getContentDescription().toString() : "";
                String text = source.getText() != null ? source.getText().toString() : "";
                if (matchesVerifyTransitionText(desc) || matchesVerifyTransitionText(text)) {
                    redPacketVerifyStarted = true;
                    redPacketVerifyTime = now;
                    return;
                }
            } finally {
                source.recycle();
            }
        }

        // 在数字键盘快速点击时，event.getSource() 是按键本身，直接轻量扫描当前窗口的密码框/指纹节点
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            try {
                if (containsVerifyTransitionNode(root, 0, new int[]{0})) {
                    redPacketVerifyStarted = true;
                    redPacketVerifyTime = now;
                }
            } finally {
                recycleQuietly(root);
            }
        }
    }

    private static boolean containsVerifyTransitionNode(AccessibilityNodeInfo node, int depth, int[] counter) {
        if (node == null || depth > MAX_TRAVERSE_DEPTH || counter[0] >= MAX_TRAVERSE_NODES) return false;
        counter[0]++;
        try {
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString() : "";
            String text = node.getText() != null ? node.getText().toString() : "";
            if (matchesVerifyTransitionText(desc) || matchesVerifyTransitionText(text)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        int count = 0;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_TRAVERSE_NODES) return false;
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
            }
            if (child == null) continue;
            try {
                if (containsVerifyTransitionNode(child, depth + 1, counter)) return true;
            } finally {
                recycleQuietly(child);
            }
        }
        return false;
    }

    private static boolean matchesVerifyTransitionText(String s) {
        if (s == null || s.isEmpty()) return false;
        if (s.contains("密码框") && (s.contains("已输入5位") || s.contains("已输入6位"))) {
            return true;
        }
        return s.contains("请验证指纹") || s.contains("请验证面容");
    }

    /**
     * 在微信“支付确认 / 输密码 / 指纹”弹窗静默提取并缓存付款方式与金额，不主动弹窗。
     */
    private void cacheWeChatPaymentMethodFromConfirmPage(AccessibilityNodeInfo root) {
        if (root == null) return;
        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root));

        boolean hasPaymentMethodLabel = false;
        boolean hasConfirmAction = false;
        boolean hasPaySuccessOrBillDetail = false;
        boolean hasRedPacket = false;
        boolean hasPasswordBox = false;
        boolean hasPasswordVerifyProgress = false;
        boolean hasFingerprintPrompt = false;
        boolean hasPayActionButton = false;
        String paymentMethod = "";
        String paymentDetail = "";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;
            if (content.isEmpty()) continue;

            if ("支付成功".equals(content) || "交易单号".equals(content) || "商户单号".equals(content) || "转账单号".equals(content)) {
                hasPaySuccessOrBillDetail = true;
            }
            if ("微信红包".equals(text) || "微信红包".equals(desc)) {
                hasRedPacket = true;
                hasConfirmAction = true;
            }
            if ("支付".equals(desc) || "支付".equals(text)) {
                hasPayActionButton = true;
                hasConfirmAction = true;
            }
            if ("使用密码".equals(content) || "使用指纹".equals(content) || "更改".equals(content)) {
                hasConfirmAction = true;
            }
            if (desc.contains("密码框") || text.contains("密码框")) {
                hasPasswordBox = true;
                hasConfirmAction = true;
                if (desc.contains("已输入5位") || desc.contains("已输入6位")) {
                    hasPasswordVerifyProgress = true;
                }
            }
            if ("请验证指纹".equals(content) || "请验证面容".equals(content)
                    || content.contains("验证指纹") || content.contains("面容支付")) {
                hasFingerprintPrompt = true;
            }

            if (desc.contains("付款方式") && desc.contains("已选择")) {
                hasPaymentMethodLabel = true;
                String cleanedDesc = cleanWeChatCardText(desc);
                if (paymentDetail.isEmpty()) {
                    paymentDetail = cleanedDesc;
                }
                if (paymentMethod.isEmpty()) {
                    for (String part : desc.split(",")) {
                        if (part.startsWith("已选择")) {
                            paymentMethod = cleanWeChatCardText(part.replace("已选择", ""));
                            break;
                        }
                    }
                }
            }

            if ("付款方式".equals(content)) {
                hasPaymentMethodLabel = true;
                String candidate = findNextNonEmptyValue(allNodes, i, "更改", "更换", "使用", "付款方式", "支付方式");
                if (!candidate.isEmpty()) {
                    paymentMethod = cleanWeChatCardText(candidate);
                    // 紧随卡名后的卡号/别名行（如 **** **** **** 0056 银联陈睿花嫁）
                    String extraLine = findNextNonEmptyValue(allNodes, i + 1, "更改", "更换", paymentMethod);
                    if (!extraLine.isEmpty() && (extraLine.contains("*") || SCAN_INLINE_PATTERN_3.matcher(extraLine).matches())) {
                        paymentDetail = cleanWeChatCardText(paymentMethod + " " + extraLine);
                    }
                }
            } else if (content.startsWith("付款方式：") || content.startsWith("付款方式:")) {
                hasPaymentMethodLabel = true;
                int colonIdx = Math.max(content.indexOf('：'), content.indexOf(':'));
                if (colonIdx >= 0 && colonIdx + 1 < content.length()) {
                    paymentMethod = cleanWeChatCardText(content.substring(colonIdx + 1).trim());
                }
            }

            if (amount < 0 && (content.contains("¥") || content.contains("￥"))) {
                Double parsed = parseWeChatBillAmount(content, true);
                if (parsed != null && parsed > 0) {
                    amount = parsed;
                }
            }
        }

        long now = System.currentTimeMillis();
        // 仅在确认是微信收银台弹窗时才更新付款方式缓存，避免被商户 H5 页或账单页字段污染
        if (!hasPaySuccessOrBillDetail && hasPaymentMethodLabel && hasConfirmAction && !paymentMethod.isEmpty()) {
            lastWeChatPaymentMethod = paymentMethod;
            lastWeChatPaymentDetail = paymentDetail;
            lastWeChatPaymentAmount = amount;
            lastWeChatPaymentTime = now;

            if (hasRedPacket && amount > 0) {
                pendingRedPacketAmount = amount;
                pendingRedPacketAssetPrimary = paymentMethod;
                pendingRedPacketAssetDetail = paymentDetail;
                pendingRedPacketTime = now;

                if (hasPasswordVerifyProgress) {
                    redPacketVerifyStarted = true;
                    redPacketVerifyTime = now;
                }
            }
        }

        if (hasFingerprintPrompt && !hasPayActionButton
                && pendingRedPacketAmount > 0 && (now - pendingRedPacketTime) <= WECHAT_PAYMENT_CACHE_TTL_MS) {
            redPacketVerifyStarted = true;
            redPacketVerifyTime = now;
        }
    }

    private static String cleanWeChatCardText(String raw) {
        if (raw == null) return "";
        return raw.replace("\u2060", "").replaceAll("\\s+", " ").trim();
    }

    private int matchWeChatAsset(String primaryKeyword, String detailKeyword) {
        if (primaryKeyword != null && !primaryKeyword.isEmpty()) {
            int id = AutoAssetManager.matchAsset(this, "com.tencent.mm", primaryKeyword);
            if (id != -1) return id;
        }
        if (detailKeyword != null && !detailKeyword.isEmpty()) {
            String compact = detailKeyword.replace(" ", "");
            int id = AutoAssetManager.matchAsset(this, "com.tencent.mm", detailKeyword);
            if (id != -1) return id;
            return AutoAssetManager.matchAsset(this, "com.tencent.mm", compact);
        }
        return -1;
    }

    private int resolveWeChatPaySuccessAssetId(List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes, double amount) {
        for (int i = 0; i < allNodes.size(); i++) {
            String content = getNodeTextOrDesc(allNodes.get(i));
            if ("支付方式".equals(content) || "付款方式".equals(content)) {
                String val = cleanWeChatCardText(findNextNonEmptyValue(allNodes, i));
                if (!val.isEmpty()) {
                    int id = matchWeChatAsset(val, "");
                    return id != -1 ? id : AutoAssetManager.matchAsset(this, "com.tencent.mm", val);
                }
            } else if (content.startsWith("支付方式：") || content.startsWith("支付方式:")
                    || content.startsWith("付款方式：") || content.startsWith("付款方式:")) {
                int colonIdx = Math.max(content.indexOf('：'), content.indexOf(':'));
                if (colonIdx >= 0 && colonIdx + 1 < content.length()) {
                    String val = cleanWeChatCardText(content.substring(colonIdx + 1).trim());
                    if (!val.isEmpty()) {
                        int id = matchWeChatAsset(val, "");
                        return id != -1 ? id : AutoAssetManager.matchAsset(this, "com.tencent.mm", val);
                    }
                }
            }
        }

        long now = System.currentTimeMillis();
        if (!lastWeChatPaymentMethod.isEmpty()
                && (now - lastWeChatPaymentTime) <= WECHAT_PAYMENT_CACHE_TTL_MS
                && (lastWeChatPaymentAmount <= 0 || Math.abs(lastWeChatPaymentAmount - amount) < 0.01)) {
            return matchWeChatAsset(lastWeChatPaymentMethod, lastWeChatPaymentDetail);
        }
        return AutoAssetManager.matchAsset(this, "com.tencent.mm", "支付成功");
    }

    private static String getNodeTextOrDesc(AccessibilityNodeInfo node) {
        if (node == null) return "";
        CharSequence t = node.getText();
        String text = t != null ? t.toString().trim() : "";
        if (!text.isEmpty()) return text;
        CharSequence d = node.getContentDescription();
        return d != null ? d.toString().trim() : "";
    }

    private static String getNodeTextOrDesc(com.example.budgetapp.util.autotrack.PageSnapshot.Node node) {
        if (node == null) return "";
        CharSequence t = node.getText();
        String text = t != null ? t.toString().trim() : "";
        if (!text.isEmpty()) return text;
        CharSequence d = node.getContentDescription();
        return d != null ? d.toString().trim() : "";
    }

    private static String findNextNonEmptyValue(List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> nodes, int startIndex, String... skipValues) {
        for (int j = startIndex + 1; j < nodes.size() && j <= startIndex + 6; j++) {
            String next = getNodeTextOrDesc(nodes.get(j));
            if (next.isEmpty()) continue;
            boolean skip = false;
            for (String s : skipValues) {
                if (s.equals(next)) {
                    skip = true;
                    break;
                }
            }
            if (!skip) return next;
        }
        return "";
    }

    private static Double parseWeChatBillAmount(String content, boolean requireCurrencyOrSign) {
        if (content == null) return null;
        String trimmed = content.trim();
        if (trimmed.isEmpty()) return null;
        boolean hasCurrency = trimmed.contains("¥") || trimmed.contains("￥");
        boolean hasSign = trimmed.startsWith("+") || trimmed.startsWith("-");
        if (requireCurrencyOrSign && !hasCurrency && !hasSign) {
            return null;
        }
        String normalized = trimmed.replace("¥", "").replace("￥", "").replace(",", "").trim();
        if (!SCAN_INLINE_PATTERN_4.matcher(normalized).matches()) {
            return null;
        }
        try {
            return Double.parseDouble(normalized);
        } catch (Exception e) {
            return null;
        }
    }
    /**
     * 【专版专杀】专门适配微信“待确认收款”页面
     * 提取“待xxx确认收款”作为记录标识，并自动匹配微信资产
     */
    private boolean handleWeChatTransferPendingPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPendingPage = false;
        boolean hasTransferDetailContext = false;
        String pendingInfo = "";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 仅匹配转账详情页的「待xxx确认收款」独立行，并要求具备详情页特征，避免聊天页气泡/句子误触发
            if (content.startsWith("待") && content.endsWith("确认收款")
                    && content.length() >= 6 && content.length() <= 24) {
                isPendingPage = true;
                pendingInfo = content;
            }
            if ("转账时间".equals(content) || "转账单号".equals(content)
                    || "转账说明".equals(content) || "收款说明".equals(content)
                    || content.contains("重发转账消息") || content.contains("退还")) {
                hasTransferDetailContext = true;
            }

            // 2. 提取金额（格式通常为 ￥0.01）
            if ((content.contains("￥") || content.contains("¥")) && amount == -1) {
                try {
                    String cleanAmount = content.replace("￥", "").replace("¥", "").replace(",", "").trim();
                    double parsed = Double.parseDouble(cleanAmount);
                    if (parsed > 0) {
                        amount = parsed;
                    }
                } catch (Exception e) {
                    // 解析失败继续寻找
                }
            }
        }

        // 3. 判定：必须同时满足转账详情页特征、独立「待xxx确认收款」状态行与有效金额
        if (isPendingPage && hasTransferDetailContext && amount > 0 && !pendingInfo.isEmpty()) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 防抖签名：加入 5分钟(300000ms)屏蔽
            String signature = "wx_transfer_pending-" + amount + "-" + pendingInfo;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造记录标识：时间 + 待...确认收款
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " " + pendingInfo;

            final double finalAmount = amount;
            final String finalCategory = "转账"; // 明确为转账行为，默认分类锁定为"转账"

            // 该页面未提供具体银行卡信息，统一使用"微信"作为关键词进行资产模糊匹配
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", "微信");

            // 触发记账（支出类型 0）
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", root);

            return true;
        }

        return false;
    }

    /**
     * 专门适配微信“普通历史账单详情页”及“各种交易详情变体页”
     * 增加对金额正下方商户名（如拼多多平台商户）的向下嗅探捕获，并过滤无效商品标签
     */
    private boolean handleWeChatBillDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isBillDetailPage = false;
        String note = "";
        String fallbackNote = "";
        String directBelowNote = ""; // 新增：金额正下方的紧邻文本
        String productNote = "";
        String merchantNote = "";
        String timeString = "";
        String paymentMethod = "";
        double amount = -1;
        int type = 0; // 0代表支出, 1代表收入

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面特征
            if ("交易单号".equals(content) || "商户单号".equals(content)) {
                isBillDetailPage = true;
            }

            // 2. 提取真实金额与收支状态（账单详情金额为 [-+]?1,234.56 格式，不带 ¥，避免误匹配收银台底部页）
            if (amount == -1 && SCAN_INLINE_PATTERN_5.matcher(content).matches()) {
                Double parsedObj = parseWeChatBillAmount(content, false);
                if (parsedObj != null && Math.abs(parsedObj) > 0) {
                    try {
                        double parsedAmount = parsedObj;
                        if (parsedAmount < 0) {
                            type = 0;
                            amount = Math.abs(parsedAmount);
                        } else if (parsedAmount > 0) {
                            type = 1;
                            amount = parsedAmount;
                        }

                    // A. 向上寻找兜底备注 (跨越空节点)
                    for (int j = i - 1; j >= 0; j--) {
                        com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(j);
                        String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                        String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                        String prevContent = !prevText.isEmpty() ? prevText : prevDesc;

                        if (!prevContent.isEmpty() && !prevContent.contains("支出") && !prevContent.contains("收入")) {
                            fallbackNote = prevContent;
                            break;
                        }
                    }

                    // B. 【核心修复】：向下寻找紧跟在金额后面的备注 (如：拼多多平台商户)
                    for (int j = i + 1; j < allNodes.size(); j++) {
                        com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                        String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                        String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                        String nextContent = !nextText.isEmpty() ? nextText : nextDesc;

                        // 找到第一个有内容的节点，只要不是"原价"、"优惠"等干扰项，就当做商户名
                        if (!nextContent.isEmpty()) {
                            if (!nextContent.contains("原价") && !nextContent.contains("优惠")
                                    && !nextContent.contains("￥") && !nextContent.contains("¥")
                                    && !com.example.budgetapp.util.autotrack.MerchantNameFilter.isNoise(nextContent)) {
                                directBelowNote = nextContent;
                            }
                            break; // 只看第一个实质节点，看完就撤
                        }
                    }
                } catch (Exception e) {}
                }
            }

            // 3. 定向提取 [商品] 后面的明细
            if ("商品".equals(content) || "商品名称".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        productNote = nextContent;
                        break;
                    }
                }
            }

            // 4. 定向提取 [商户全称 / 商户简称 / 收款方]
            if ("商户全称".equals(content) || "商户简称".equals(content) || "收款方".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        merchantNote = nextContent;
                        break;
                    }
                }
            }

            // 5. 提取支付方式（兼容“付款方式”及单节点冒号拼接）
            if ("支付方式".equals(content) || "付款方式".equals(content) || "收款方式".equals(content) || "退款方式".equals(content)) {
                String val = findNextNonEmptyValue(allNodes, i);
                if (!val.isEmpty()) {
                    paymentMethod = val;
                }
            } else if (content.startsWith("支付方式：") || content.startsWith("支付方式:")
                    || content.startsWith("付款方式：") || content.startsWith("付款方式:")) {
                int colonIdx = Math.max(content.indexOf('：'), content.indexOf(':'));
                if (colonIdx >= 0 && colonIdx + 1 < content.length()) {
                    paymentMethod = content.substring(colonIdx + 1).trim();
                }
            }

            // 6. 提取支付时间
            if ("支付时间".equals(content) || "交易时间".equals(content) || "退款时间".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        timeString = nextContent;
                        break;
                    }
                }
            }
        }

        // 7. 最终判定并触发
        if (isBillDetailPage && amount >= 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 【核心决策树】：层层递进，防忽悠拦截
            boolean validProductNote = !productNote.isEmpty()
                    && !productNote.contains("商户单号")
                    && !productNote.contains("交易单号")
                    && !productNote.contains("订单号")
                    && !productNote.contains("订单编号")
                    && !com.example.budgetapp.util.autotrack.MerchantNameFilter.isNoise(productNote)
                    && !SCAN_INLINE_PATTERN_6.matcher(productNote).matches();
            boolean validDirectBelow = !directBelowNote.isEmpty()
                    && !directBelowNote.contains("交易详情")
                    && !directBelowNote.contains("账单详情")
                    && !com.example.budgetapp.util.autotrack.MerchantNameFilter.isNoise(directBelowNote);
            boolean validFallback = !fallbackNote.isEmpty()
                    && !fallbackNote.contains("交易详情")
                    && !fallbackNote.contains("账单详情")
                    && !com.example.budgetapp.util.autotrack.MerchantNameFilter.isNoise(fallbackNote)
                    && !com.example.budgetapp.util.autotrack.MerchantNameFilter.isUiLabel(fallbackNote);
            boolean corporateMerchant = com.example.budgetapp.util.autotrack.ParsedBill.Parser
                    .isCorporateEntityName(merchantNote);

            // 如果商品备注存在且有语义（排除单号与「10.01元--购买」这类占位文案），则首选它
            if (validProductNote) {
                note = productNote;
            }
            // 否则，优先选用金额正下方的名称 (如：拼多多)
            else if (validDirectBelow) {
                note = directBelowNote;
            }
            // 当「商户全称」只是营业执照公司主体（如「杭州网兰科技有限公司」）且页面上方有展示商户名（如「车点点」）时，优先展示商户名
            else if (validFallback && (merchantNote.isEmpty() || corporateMerchant)) {
                note = fallbackNote;
            }
            // 兜底方案
            else if (!merchantNote.isEmpty()) {
                note = merchantNote;
            } else if (validFallback) {
                note = fallbackNote;
            }

            if (note.isEmpty()) note = "微信账单";
            if (note.length() > 50) note = note.substring(0, 48) + "...";

            // 防重复签名
            String signature = "wx_bill_detail-" + amount + "-" + note + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 解析真实的微信时间戳
            long parsedTimestamp = now;
            String displayTime = "";
            if (!timeString.isEmpty()) {
                try {
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy年M月d日 HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                        SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        displayTime = displayFormat.format(date);
                    }
                } catch (Exception e) {}
            }
            if (displayTime.isEmpty()) {
                SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                displayTime = displayFormat.format(new java.util.Date(now));
            }

            // 构造记录标识
            final String recordIdentifier = displayTime + " " + note;
            final double finalAmount = amount;
            final int finalType = type;
            final long finalTimestamp = parsedTimestamp;

            // 智能分类
            String defaultCategory = "购物";
            if (note.contains("烧烤") || note.contains("餐饮") || note.contains("面") || note.contains("饭") || note.contains("吃") || note.contains("汉堡") || note.contains("外卖")) {
                defaultCategory = "餐饮";
            } else if (note.contains("拼多多") || note.contains("淘宝") || note.contains("京东") || note.contains("超市")) {
                defaultCategory = "购物";
            }

            String assetKeyword = paymentMethod.isEmpty() ? "微信" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", assetKeyword);

            final String finalCategory = defaultCategory;
            postConfirmWindow(finalAmount, finalType, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 专门适配微信“支付确认”弹窗（输入密码前）
     * 提取商户名、金额，并将“付款方式”（如：零钱）作为关联资产的模糊搜索关键词
     */
    private boolean handleWeChatPaymentConfirmPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaymentConfirm = false;
        String merchantInfo = "";
        String paymentMethod = "";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";

            // 1. 识别页面特征：包含“付款方式”文本
            if ("付款方式".equals(text)) {
                isPaymentConfirm = true;
            }

            // 2. 提取付款方式（资产名称），规律：紧跟在“更改”节点之后
            if ("更改".equals(text)) {
                if (i + 1 < allNodes.size()) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(i + 1);
                    if (nextNode.getText() != null) {
                        paymentMethod = nextNode.getText().toString().trim();
                    }
                }
            }

            // 3. 提取金额和商户名
            if (text.contains("￥") || text.contains("¥")) {
                try {
                    String cleanAmount = text.replace("￥", "").replace("¥", "").replace(",", "").trim();
                    double parsedAmount = Double.parseDouble(cleanAmount);

                    // 确保金额合法，并且只抓取一次
                    if (parsedAmount > 0 && amount == -1) {
                        amount = parsedAmount;

                        // 4. 商户名（或交易标题）通常在金额的上一个节点
                        if (i > 0) {
                            com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                            if (prevNode.getText() != null) {
                                merchantInfo = prevNode.getText().toString().trim();
                            }
                        }
                    }
                } catch (Exception e) {
                    // 解析失败忽略
                }
            }
        }

        // 判定：确认是支付确认页且金额提取成功
        if (isPaymentConfirm && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 兜底值
            if (merchantInfo.isEmpty()) merchantInfo = "微信支付";

            // 防止在这个界面停留时重复弹出
            String signature = "confirm-" + amount + "-" + merchantInfo;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造记录标识，如："03-20 18:30 微信红包"
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " " + merchantInfo;

            // 解决 Lambda 变量 final 限制
            final double finalAmount = amount;

            // 【核心资产匹配】：使用提取到的付款方式（如“零钱”）去模糊匹配资产
            String assetKeyword = paymentMethod.isEmpty() ? "微信支付" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", assetKeyword);

            // 弹出记账确认窗口（type=0 为支出，默认分类这里设为“购物”）
            postConfirmWindow(finalAmount, 0, "购物", recordIdentifier, autoAssetId, "¥", root);

            return true;
        }

        return false;
    }

    /**
     * 专门适配微信发红包流程：
     * 1. 在付款方式选择/确认页、密码输入页、指纹验证页期间绝不抢弹（返回 true 阻止后续通用扫描误触）；
     * 2. 仅当经过指纹验证或输完密码并离开验证弹窗后，再弹出红包支出记账窗。
     */
    private boolean handleWeChatRedPacketSpecialPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root));

        boolean hasPaymentMethod = false;
        boolean hasConfirmAction = false;
        boolean hasPasswordBox = false;
        boolean hasFingerprintPrompt = false;
        boolean hasCardSelectionSheet = false;
        boolean hasPaySuccessOrBillDetail = false;
        boolean hasRedPacketComposePage = false;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;
            if (content.isEmpty()) continue;

            if ("支付成功".equals(content) || "交易单号".equals(content) || "商户单号".equals(content) || "转账单号".equals(content)) {
                hasPaySuccessOrBillDetail = true;
            }
            if ("塞钱进红包".equals(content)) {
                hasRedPacketComposePage = true;
            }
            if ("付款方式".equals(text) || "付款方式".equals(desc) || desc.contains("付款方式,已选择")) {
                hasPaymentMethod = true;
            }
            if ("支付".equals(desc) || "支付".equals(text) || "使用密码".equals(content)
                    || "使用指纹".equals(content) || "更改".equals(content) || "微信红包".equals(content)) {
                hasConfirmAction = true;
            }
            if (desc.contains("密码框") || text.contains("密码框")) {
                hasPasswordBox = true;
            }
            if ("请验证指纹".equals(content) || "请验证面容".equals(content)
                    || content.contains("验证指纹") || content.contains("面容支付")) {
                hasFingerprintPrompt = true;
            }
            if (content.contains("选择付款方式") || content.contains("选择支付方式")
                    || content.contains("优先使用") || "使用新卡付款".equals(content)) {
                hasCardSelectionSheet = true;
            }
        }

        // 只要当前仍处于微信支付选卡/输密码/指纹验证界面（且不是支付成功/账单详情页），直接拦截，绝不打断支付操作
        boolean isActivePaymentConfirmSheet = !hasPaySuccessOrBillDetail && hasPaymentMethod && hasConfirmAction;
        if (isActivePaymentConfirmSheet || hasPasswordBox || hasFingerprintPrompt || hasCardSelectionSheet) {
            return true;
        }

        // 如果退回到了“塞钱进红包”编辑页，说明用户取消了发送，清空待触发标记
        if (hasRedPacketComposePage) {
            redPacketVerifyStarted = false;
            pendingRedPacketAmount = -1;
            pendingRedPacketAssetPrimary = "";
            pendingRedPacketAssetDetail = "";
            return false;
        }

        long now = System.currentTimeMillis();
        if (redPacketVerifyStarted
                && pendingRedPacketAmount > 0
                && (now - redPacketVerifyTime) <= WECHAT_RED_PACKET_VERIFY_TTL_MS) {
            double finalAmount = pendingRedPacketAmount;
            String primaryAsset = pendingRedPacketAssetPrimary;
            String detailAsset = pendingRedPacketAssetDetail;

            redPacketVerifyStarted = false;
            pendingRedPacketAmount = -1;
            pendingRedPacketAssetPrimary = "";
            pendingRedPacketAssetDetail = "";

            // 仅在退出验证弹窗且页面存在明确成功证据时才允许继续；否则直接清空状态，避免污染 lastRecordTime 或误造红包弹窗。
            if (!hasPaySuccessOrBillDetail) {
                return false;
            }

            if (now - lastWindowDismissTime < 2500) return true;

            String signature = "confirm-" + finalAmount + "-0-微信红包-" + primaryAsset;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String timeNote = sdf.format(new Date(now)) + " 微信红包";

            int autoAssetId = matchWeChatAsset(primaryAsset, detailAsset);
            if (autoAssetId == -1) {
                autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", primaryAsset.isEmpty() ? "微信支付" : primaryAsset);
            }
            final int finalAssetId = autoAssetId;

            Log.i("AutoTrackService", "WeChat red packet triggered after verify: amount=" + finalAmount + ", asset=" + primaryAsset + ", assetId=" + finalAssetId);
            postConfirmWindow(finalAmount, 0, "红包", timeNote, finalAssetId, "¥", root);
            return true;
        }

        return false;
    }

    // ================= 支付宝适配测试代码 开始 =================
    private void debugAlipayNodeTree(AccessibilityNodeInfo root) {
        if (root == null) return;
        // 校验是否为支付宝页面
        if (root.getPackageName() == null || !"com.eg.android.AlipayGphone".equals(root.getPackageName().toString())) {
            return;
        }

        Log.d("AlipayDebug", "========== 开始打印支付宝节点树 ==========");
        printNodeRecursiveForAlipay(root, 0);
        Log.d("AlipayDebug", "========== 结束打印支付宝节点树 ==========");
    }

    private void printNodeRecursiveForAlipay(AccessibilityNodeInfo node, int depth) {
        if (node == null) return;

        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            indent.append("----");
        }

        String text = node.getText() != null ? node.getText().toString() : "null";
        String desc = node.getContentDescription() != null ? node.getContentDescription().toString() : "null";
        String className = node.getClassName() != null ? node.getClassName().toString() : "null";
        String viewId = node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "null";

        // 过滤无意义的空节点，只打印有信息的节点
        if (!"null".equals(text) || !"null".equals(desc) || !"null".equals(viewId)) {
            Log.d("AlipayDebug", indent.toString()
                    + " Class: " + className.substring(className.lastIndexOf('.') + 1)
                    + " | Text: [" + text + "]"
                    + " | Desc: [" + desc + "]"
                    + " | ViewId: " + viewId);
        }

        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            printNodeRecursiveForAlipay(node.getChild(i), depth + 1);
        }
    }

    // ================= 支付宝适配测试代码 结束 =================

    /**
     * 【专版专杀】专门适配支付宝“转账账单详情”页面 (如：转账给个人)
     * 提取实际的交易时间、对方账户、付款方式(资产)
     */
    private boolean handleAlipayTransferBillDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        List<String> pageLines = new ArrayList<>();
        StringBuilder pageText = new StringBuilder();
        boolean isBillDetail = false;
        boolean isTransferPage = false; // 专属页面锁：必须含有"对方账户"
        String targetAccount = "";
        String timeString = "";
        String paymentMethod = "";
        double amount = -1;
        int type = 0; // 默认 0 为支出，1 为收入

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;
            if (!content.isEmpty()) {
                if (pageText.length() > 0) pageText.append('\n');
                pageText.append(content);
                pageLines.add(content);
            }

            // 1. 识别页面基础特征
            if ("账单详情".equals(content) || "交易详情".equals(content)) {
                isBillDetail = true;
            }

            // 2. 核心特征：识别“对方账户”并向下抓取 (如：酷到爆 136******39)
            if ("对方账户".equals(content)) {
                isTransferPage = true;
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        targetAccount = nextContent;
                        break;
                    }
                }
            }

            // 3. 提取金额 (兼容 "支出0.01元" / "-10.00" / "+10.00" / "10.00元" / 带千分位逗号)
            if (content.startsWith("支出") && content.endsWith("元")) {
                try {
                    String cleanAmount = content.replace("支出", "").replace("元", "").replace(",", "").trim();
                    amount = Double.parseDouble(cleanAmount);
                    type = 0; // 支出
                } catch (Exception e) {}
            } else if (content.startsWith("收入") && content.endsWith("元")) {
                try {
                    String cleanAmount = content.replace("收入", "").replace("元", "").replace(",", "").trim();
                    amount = Double.parseDouble(cleanAmount);
                    type = 1; // 收入
                } catch (Exception e) {}
            } else if (amount == -1 && SCAN_INLINE_PATTERN_7.matcher(content).matches()) {
                try {
                    String cleanAmount = content.replace("元", "").replace("+", "").replace(",", "").trim();
                    double parsed = Double.parseDouble(cleanAmount);
                    type = (parsed < 0) ? 0 : (content.startsWith("+") ? 1 : 0);
                    amount = Math.abs(parsed);
                } catch (Exception e) {}
            } else if (amount == -1 && SCAN_INLINE_PATTERN_5.matcher(content).matches()) {
                try {
                    String cleanAmount = content.replace("+", "").replace(",", "").trim();
                    double parsed = Double.parseDouble(cleanAmount);
                    type = (parsed < 0) ? 0 : (content.startsWith("+") ? 1 : 0);
                    amount = Math.abs(parsed);
                } catch (Exception e) {}
            }

            // 4. 提取支付方式
            if ("付款方式".equals(content) || "支付方式".equals(content)) {
                String val = findNextNonEmptyValue(allNodes, i);
                if (!val.isEmpty()) {
                    paymentMethod = val;
                }
            } else if (content.startsWith("付款方式：") || content.startsWith("付款方式:")
                    || content.startsWith("支付方式：") || content.startsWith("支付方式:")) {
                int colonIdx = Math.max(content.indexOf('：'), content.indexOf(':'));
                if (colonIdx >= 0 && colonIdx + 1 < content.length()) {
                    paymentMethod = content.substring(colonIdx + 1).trim();
                }
            }

            // 5. 提取交易时间 (如：2026-03-30 00:13:28)
            if ("创建时间".equals(content) || "支付时间".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        timeString = nextContent;
                        break;
                    }
                }
            }
        }

        // 判定：既是账单页，又存在“对方账户”，且抓到了金额
        if (isBillDetail && isTransferPage && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            if (targetAccount.isEmpty()) targetAccount = "支付宝转账";

            // A-03：补充 5 分钟同页防抖，避免停留在转账详情页时反复进入统一管道。
            String signature = "alipay_transfer-" + amount + "-" + type + "-" + targetAccount + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;
            lastRecordTime = now;
            lastContentSignature = signature;

            // 解析真实时间戳
            long parsedTimestamp = now;
            if (!timeString.isEmpty()) {
                try {
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                    }
                } catch (Exception e) {}
            }

            com.example.budgetapp.util.autotrack.ChannelRule alipayChannel = null;
            List<com.example.budgetapp.util.autotrack.ChannelRule> alipayRules =
                    com.example.budgetapp.util.autotrack.ChannelRegistry.forPackage("com.eg.android.AlipayGphone");
            if (alipayRules != null) {
                for (com.example.budgetapp.util.autotrack.ChannelRule r : alipayRules) {
                    if (r != null && "alipay".equals(r.id)) {
                        alipayChannel = r;
                        break;
                    }
                }
            }
            String rawPage = pageText.toString();
            String extractedRemark = com.example.budgetapp.util.autotrack.LabelValueExtractor.extractRemark(pageLines);
            // 含「转账备注」或「还款」的支付宝转账详情页，默认选中「转账」(type=2)
            boolean explicitTransferRemark = rawPage.contains("转账备注")
                    || (extractedRemark != null && extractedRemark.contains("还款"));
            int resolvedTransferType = explicitTransferRemark ? 2 : type;
            com.example.budgetapp.util.autotrack.NormalizedTransaction decisionTx =
                    com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter.fromRecognizedFields(
                            amount,
                            resolvedTransferType,
                            targetAccount,
                            extractedRemark,
                            parsedTimestamp,
                            parsedTimestamp > 0L
                                    ? com.example.budgetapp.util.autotrack.TimeRules.PRECISION_MINUTE
                                    : com.example.budgetapp.util.autotrack.TimeRules.PRECISION_NONE,
                            rawPage,
                            com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_ACCESSIBILITY,
                            "com.eg.android.AlipayGphone",
                            "支付宝转账详情",
                            System.currentTimeMillis(),
                            "",
                            "",
                            paymentMethod,
                            "",
                            "",
                            "");
            return deliverUnifiedBill(alipayChannel, "com.eg.android.AlipayGphone", decisionTx,
                    "a11y_confirm", "支付宝转账详情", pageText.toString(), null);
        }

        return false;
    }

    /**
     * 专门适配支付宝支付成功页面（基于最新节点树结构）
     * 提取实际支付金额、收款方（作为记录标识），以及付款方式（模糊匹配资产）
     * 【升级版】：修复无“收款方”标签时抓取失败的问题，直接从金额下方拦截商户名
     */
    private boolean handleAlipayPaySuccessPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccess = false;
        boolean isTransferSuccess = false;
        String payeeName = "";
        String paymentMethod = "";
        double amount = -1;
        int moneyNodeCount = 0;
        int amountNodeIndex = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";

            String content = !text.isEmpty() ? text : desc;
            String normalizedStatus = content.replaceAll("[!！。\\s]+$", "");

            // 统计页面里的独立金额节点数量，用于排除多金额营销/消息汇总页。
            if (SCAN_INLINE_PATTERN_8.matcher(content).matches()
                    && (content.contains("¥") || content.contains("￥") || content.contains("元")
                    || content.contains("."))) {
                moneyNodeCount++;
            }

            // 1. 识别“支付成功 / 转账成功 / 付款成功”页面特征
            // A-07：只接受整行精确匹配（可带尾部感叹号/句号），不再接受 startsWith，
            // 防止消息列表「支付成功通知」预览气泡或聊天文本误命中。
            if ("支付成功".equals(normalizedStatus) || "付款成功".equals(normalizedStatus)) {
                isPaySuccess = true;
            } else if ("转账成功".equals(normalizedStatus)) {
                isPaySuccess = true;
                isTransferSuccess = true;
            }

            // 2. 提取金额（兼容 "4.83" / "¥4.83" / "1,200.00元"）
            // A-07：必须是明确金额格式（带货币符号/元，或带小数点的纯金额），且排除优惠/抵扣项。
            if (isPaySuccess && amount == -1 && !content.startsWith("-")
                    && !content.contains("优惠") && !content.contains("立减") && !content.contains("抵扣")) {
                boolean explicitMoney = content.contains("¥") || content.contains("￥")
                        || content.contains("元") || SCAN_INLINE_PATTERN_9.matcher(content).matches();
                String normalizedAmt = content.replace("¥", "").replace("￥", "").replace("元", "").replace(",", "").trim();
                if (explicitMoney && SCAN_INLINE_PATTERN_10.matcher(normalizedAmt).matches()) {
                    try {
                        amount = Double.parseDouble(normalizedAmt);
                        amountNodeIndex = i;

                        // 【核心修复】：没有“收款方”标签时，商户名紧跟在纯数字金额的后面
                        for (int j = i + 1; j < allNodes.size(); j++) {
                            com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                            String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                            String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                            String nextContent = !nextText.isEmpty() ? nextText : nextDesc;

                            // 排除空节点、标签节点、以及带有 ￥、¥ 或 - 符号的优惠券金额干扰项
                            if (!nextContent.isEmpty() && !nextContent.contains("￥") && !nextContent.contains("¥")
                                    && !nextContent.startsWith("-") && !"元".equals(nextContent)
                                    && !"收款方".equals(nextContent) && !"付款方式".equals(nextContent)
                                    && !"支付方式".equals(nextContent) && !"完成".equals(nextContent)
                                    && !"查看账单".equals(nextContent) && !"查看详情".equals(nextContent)
                                    && !"账单详情".equals(nextContent) && !"返回".equals(nextContent)
                                    && !"关闭".equals(nextContent) && !"分享".equals(nextContent)) {
                                payeeName = nextContent;
                                break; // 抓到商户名立刻跳出
                            }
                        }
                    } catch (Exception e) {
                        // 解析失败继续找
                    }
                }
            }

            // 3. 提取资产来源 (付款方式/支付方式)
            if ("付款方式".equals(content) || "支付方式".equals(content)) {
                String val = findNextNonEmptyValue(allNodes, i);
                if (!val.isEmpty()) {
                    paymentMethod = val;
                }
            } else if (content.startsWith("付款方式：") || content.startsWith("付款方式:")
                    || content.startsWith("支付方式：") || content.startsWith("支付方式:")) {
                int colonIdx = Math.max(content.indexOf('：'), content.indexOf(':'));
                if (colonIdx >= 0 && colonIdx + 1 < content.length()) {
                    paymentMethod = content.substring(colonIdx + 1).trim();
                }
            }

            // 4. 兼容老版本提取收款方 (如果页面有明确的“收款方”标签)
            if ("收款方".equals(content) && payeeName.isEmpty()) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        payeeName = nextContent;
                        break;
                    }
                }
            }
        }

        // 支付宝新版支付成功页把商户名放在金额上方（如「浈江区禧邻安便利店（个体工商户）」在
        // 「¥ 6.00」之上），只向后找会抓不到商户并退化成「支付宝支付」。此时向上回看最多 3 个节点，
        // 用与统一管道一致的商户名清洗/UI 噪声过滤挑出候选。
        if (payeeName.isEmpty() && amountNodeIndex > 0) {
            int floor = Math.max(0, amountNodeIndex - 3);
            for (int k = amountNodeIndex - 1; k >= floor; k--) {
                try {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(k);
                    String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                    String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                    String prevContent = !prevText.isEmpty() ? prevText : prevDesc;
                    if (prevContent.isEmpty()
                            || prevContent.contains("¥") || prevContent.contains("￥")
                            || prevContent.startsWith("-") || prevContent.startsWith("+")
                            || SCAN_INLINE_PATTERN_11.matcher(prevContent).matches()) {
                        continue;
                    }
                    String cleanedPayee = com.example.budgetapp.util.autotrack.MerchantNameFilter
                            .sanitize(prevContent);
                    if (cleanedPayee.length() < 2) continue;
                    if (com.example.budgetapp.util.autotrack.MerchantNameFilter
                            .isChannelName(cleanedPayee)) continue;
                    if (com.example.budgetapp.recognition.RecognitionRulePack
                            .isOcrUiNoise(cleanedPayee)) continue;
                    payeeName = cleanedPayee;
                    break;
                } catch (Throwable ignored) {
                }
            }
        }

        // 判定：识别到支付成功且金额合法（A-07：整行状态词 + 明确金额 + 排除多金额汇总页）
        if (isPaySuccess && amount > 0 && moneyNodeCount <= 4) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 确定备注内容（如果没抓到收款方，兜底使用"支付宝转账"/"支付宝支付"）
            final String finalPayee = payeeName.isEmpty() ? (isTransferSuccess ? "支付宝转账" : "支付宝支付") : payeeName;
            final double finalAmount = amount;

            // 防止在页面停留时重复触发弹窗 (5分钟防抖)
            String signature = "alipay_success-" + amount + "-" + finalPayee;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 【构造记录标识】：如 "04-08 14:17 佛山市南海区仙溪村麻辣烫店"
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " " + finalPayee;

            // 智能分类：转账页默认为“转账”，带有餐饮相关字眼的自动判定为"餐饮"
            String defaultCategory = isTransferSuccess ? "转账" : "购物";
            // 注意：不能用裸「店」判断餐饮——便利店/药店/书店也会被误判成餐饮。
            if (!isTransferSuccess && (finalPayee.contains("麻辣烫") || finalPayee.contains("餐饮")
                    || finalPayee.contains("饭店") || finalPayee.contains("餐馆") || finalPayee.contains("餐厅")
                    || finalPayee.contains("小吃") || finalPayee.contains("面馆") || finalPayee.contains("食堂")
                    || finalPayee.contains("咖啡") || finalPayee.contains("奶茶") || finalPayee.contains("茶饮")
                    || finalPayee.contains("吃") || finalPayee.contains("食") || finalPayee.contains("外卖"))) {
                defaultCategory = "餐饮";
            }

            // 【资产匹配】：使用抓取到的付款方式去模糊匹配
            String assetKeyword = paymentMethod.isEmpty() ? "支付宝" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.eg.android.AlipayGphone", assetKeyword);

            // 触发记账弹窗 (type: 0 代表支出)
            final String finalCategory = defaultCategory;
            final int finalAutoAssetId = autoAssetId;
            final long finalTimestamp = now;
            final AccessibilityNodeInfo snapshotRoot = root;
            final String capturedClassName = lastScanClassName == null ? "" : lastScanClassName;

            // 支付宝支付成功页的大字实付金额、立减券和付款方式常由自绘/受保护控件渲染，
            // 无障碍节点里可能只有商户右侧的原价（如 ¥6.00），会把实付 3.22 记成 6.00。
            // 优先用截屏 OCR 补全整页文本并重新解析；OCR 不可用或识别失败时再回退
            // 旧的无障碍解析结果，保证仍能弹出确认窗。
            final com.example.budgetapp.util.autotrack.ChannelRule alipayChannel = findAlipayChannelRule();
            if (alipayChannel != null) {
                boolean ocrTakenOver = com.example.budgetapp.util.autotrack.ScreenOcrFallback.requestOcrFallback(
                        this, alipayChannel, "com.eg.android.AlipayGphone",
                        "com.eg.android.AlipayGphone|" + capturedClassName,
                        new com.example.budgetapp.util.autotrack.ScreenOcrFallback.Callback() {
                            @Override
                            public void onResult(com.example.budgetapp.util.autotrack.ParsedBill bill,
                                                 String engineLabel, long elapsedMs) {
                                handler.post(() -> {
                                    if (config == null || !config.isEnabled()) return;
                                    String currentPackage = "";
                                    AccessibilityNodeInfo currentRoot = null;
                                    try {
                                        currentRoot = getRootInActiveWindow();
                                        if (currentRoot != null) {
                                            com.example.budgetapp.util.autotrack.SensitivePageGuard.Analysis sa =
                                                    com.example.budgetapp.util.autotrack.SensitivePageGuard
                                                            .analyzeSensitiveNode(currentRoot);
                                            if (sa.verdict != com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.CLEAR) {
                                                if (sa.verdict == com.example.budgetapp.util.autotrack.SensitivePageGuard.Verdict.SENSITIVE) {
                                                    logOcrFallback("com.eg.android.AlipayGphone",
                                                            "支付宝支付成功页 OCR 结果到达时页面已敏感（"
                                                                    + sa.reason + "），丢弃");
                                                }
                                                return;
                                            }
                                            if (currentRoot.getPackageName() != null) {
                                                currentPackage = currentRoot.getPackageName().toString();
                                            }
                                        }
                                    } catch (Throwable ignored) {
                                    } finally {
                                        recycleQuietly(currentRoot);
                                    }
                                    boolean confirmOverlayOnTop = isBookaConfirmOverlayOnTop(currentPackage);
                                    if (!"com.eg.android.AlipayGphone".equals(currentPackage)
                                            && !confirmOverlayOnTop) {
                                        logOcrFallback("com.eg.android.AlipayGphone",
                                                "支付宝支付成功页 OCR 结果到达时页面已切换（当前="
                                                        + currentPackage + "），丢弃");
                                        return;
                                    }
                                    String currentClassName = lastScanClassName == null ? "" : lastScanClassName;
                                    if (!confirmOverlayOnTop && !isCompatibleOcrResultClass("com.eg.android.AlipayGphone", capturedClassName, currentClassName)) {
                                        logOcrFallback("com.eg.android.AlipayGphone",
                                                "支付宝支付成功页 OCR 结果到达时 Activity 已切换（当前="
                                                        + currentClassName + "），丢弃");
                                        return;
                                    }
                                    logOcrFallback("com.eg.android.AlipayGphone",
                                            "支付宝支付成功页 OCR 兜底（" + engineLabel + "，" + elapsedMs
                                                    + "ms）：" + bill.amount + " 元 / " + bill.merchant);
                                    deliverUnifiedBill(alipayChannel, "com.eg.android.AlipayGphone", bill,
                                            "a11y_ocr_confirm", "支付宝支付成功·OCR兜底", bill.rawText);
                                });
                            }

                            @Override
                            public void onFailure(String reason) {
                                handler.post(() -> {
                                    if (config == null || !config.isEnabled()) return;
                                    if (!isOcrResultPageStillSafeAndCurrent(
                                            "com.eg.android.AlipayGphone", capturedClassName,
                                            "支付宝支付成功页 OCR 失败回退")) return;
                                    logOcrFallback("com.eg.android.AlipayGphone",
                                            "支付宝支付成功页 OCR 失败（" + reason + "），回退无障碍解析");
                                    postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier,
                                            finalAutoAssetId, "¥", finalTimestamp, snapshotRoot);
                                });
                            }
                        });
                if (ocrTakenOver) return true;
            }

            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, finalAutoAssetId,
                    "¥", finalTimestamp, snapshotRoot);
            return true;
        }

        return false;
    }

    /** 查找支付宝渠道规则（用于支付成功页 OCR 兜底按统一管道重新解析）。 */
    private static com.example.budgetapp.util.autotrack.ChannelRule findAlipayChannelRule() {
        java.util.List<com.example.budgetapp.util.autotrack.ChannelRule> rules =
                com.example.budgetapp.util.autotrack.ChannelRegistry.forPackage("com.eg.android.AlipayGphone");
        if (rules != null) {
            for (com.example.budgetapp.util.autotrack.ChannelRule r : rules) {
                if (r != null && "alipay".equals(r.id)) return r;
            }
        }
        return null;
    }
    /**
     * 【专版专杀】专门适配拼多多“多多钱包”支付密码弹窗页面
     * 提取实际支付金额、付款方式(将拆分的银行卡和尾号拼接)
     */
    private boolean handlePinduoduoPaymentPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root));

        StringBuilder evidence = new StringBuilder();
        boolean looksLikePrePayment = false;
        for (com.example.budgetapp.util.autotrack.PageSnapshot.Node node : allNodes) {
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null
                    ? node.getContentDescription().toString().trim() : "";
            String value = !text.isEmpty() ? text : desc;
            if (value.isEmpty()) continue;
            if (evidence.length() > 0) evidence.append('\n');
            evidence.append(value);

            if (value.contains("请输入多多钱包密码")
                    || value.contains("多多钱包密码")
                    || value.contains("密码输入框")
                    || value.contains("确认支付")
                    || value.contains("立即支付")
                    || value.contains("去支付")
                    || value.contains("使用密码")
                    || value.contains("指纹支付")
                    || value.contains("待付款")
                    || value.contains("待支付")) {
                looksLikePrePayment = true;
            }
        }

        if (!looksLikePrePayment) return false;

        com.example.budgetapp.util.autotrack.NormalizedTransaction.Status status =
                com.example.budgetapp.util.autotrack.TransactionStatusResolver.resolve(evidence.toString());
        if (!com.example.budgetapp.util.autotrack.TransactionStatusResolver.isTerminalSuccess(status)) {
            // 支付密码 / 确认付款页只证明用户正在付款，不能当成已完成的交易。
            if (shouldLogSkipThrottled("pdd_prepay")) {
                Log.i(TAG, "拼多多付款确认页未出现终态成功，跳过记账候选");
            }
            return true;
        }
        return false;
    }

    /**
     * 【专版专杀】专门适配微信“扫二维码付款”或“个人转账”的账单详情页
     * 核心特征为含有“转账单号”、“收款方备注”等标签
     */
    private boolean handleWeChatQRCodeTransferPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isTargetPage = false;
        String targetAccount = "";
        String timeString = "";
        String paymentMethod = "";
        double amount = -1;
        int type = 0; // 默认 0 为支出，1 为收入

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面特征：包含“转账单号” (扫个人码或者转账都会有这个)
            if ("转账单号".equals(content)) {
                isTargetPage = true;
            }

            // 2. 提取金额和收支类型 (精准锁定格式如 "-2.00")
            if (SCAN_INLINE_PATTERN_12.matcher(content).matches() && amount == -1) {
                try {
                    double parsedAmount = Double.parseDouble(content);
                    if (parsedAmount < 0) {
                        type = 0;
                        amount = Math.abs(parsedAmount);
                    } else if (parsedAmount > 0) {
                        type = 1;
                        amount = parsedAmount;
                    }

                    // 3. 提取交易对象 (就在金额节点的正上方，例如 "扫二维码付款-给郭宝生")
                    if (i > 0) {
                        com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                        String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                        String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                        String prevContent = !prevText.isEmpty() ? prevText : prevDesc;

                        if (!prevContent.isEmpty() && !SCAN_INLINE_PATTERN_12.matcher(prevContent).matches()) {
                            targetAccount = prevContent;
                        }
                    }
                } catch (Exception e) {}
            }

            // 4. 提取支付方式 (例如：零钱、某某银行卡)
            if ("支付方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }

            // 5. 提取转账时间 (格式如：2026年3月29日 11:12:16)
            if ("转账时间".equals(content) || "支付时间".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        timeString = nextContent;
                        break;
                    }
                }
            }
        }

        // 判定：确认是目标账单详情页且金额提取成功
        if (isTargetPage && amount >= 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 兜底默认值
            if (targetAccount.isEmpty()) targetAccount = "微信扫码付款";

            // 防重复录入签名
            String signature = "wx_qr_transfer-" + amount + "-" + targetAccount + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 核心：解析抓取到的微信真实时间
            long parsedTimestamp = now;
            String displayTime = "";
            if (!timeString.isEmpty()) {
                try {
                    // 按照微信时间格式解析
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy年M月d日 HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                        SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        displayTime = displayFormat.format(date);
                    }
                } catch (Exception e) {}
            }
            if (displayTime.isEmpty()) {
                SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                displayTime = displayFormat.format(new java.util.Date(now));
            }

            // 构造记录标识，如："03-29 11:12 扫二维码付款-给郭宝生"
            final String recordIdentifier = displayTime + " " + targetAccount;

            final double finalAmount = amount;
            final int finalType = type;
            final long finalTimestamp = parsedTimestamp;

            // 动态选择分类：针对个人的扫码通常发生在小摊贩/餐饮店，默认给"餐饮"或"购物"
            String defaultCategory = targetAccount.contains("付款") ? "购物" : "转账";

            // 使用抓取到的支付方式（如“零钱”）去模糊匹配资产
            String assetKeyword = paymentMethod.isEmpty() ? "微信" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", assetKeyword);

            // 触发弹窗
            postConfirmWindow(finalAmount, finalType, defaultCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配微信“商家转账/提现”账单详情页 (如：QQ音乐金币提现)
     * 核心特征为含有“付款单号”、“收款方式”和“付款备注”等标签
     */
    private boolean handleWeChatMerchantTransferPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isTargetPage = false;
        String note = "";
        String fallbackTitle = "";
        String timeString = "";
        String paymentMethod = "";
        double amount = -1;
        int type = 1; // 通常这种页面是提现/收入，默认设为1

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面特征：包含“付款单号” (商家转账特有标签)
            if ("付款单号".equals(content) || "商家单号".equals(content)) {
                isTargetPage = true;
            }

            // 2. 提取金额和收支类型 (精准锁定格式如 "+0.50" 或 "-0.50")
            if (SCAN_INLINE_PATTERN_12.matcher(content).matches() && amount == -1) {
                try {
                    double parsedAmount = Double.parseDouble(content);
                    if (parsedAmount < 0) {
                        type = 0; // 支出
                        amount = Math.abs(parsedAmount);
                    } else if (parsedAmount > 0) {
                        type = 1; // 收入
                        amount = parsedAmount;
                    }

                    // 顺便抓一下金额上方的标题作为兜底备注 (例如："商家转账-来自QQ音乐")
                    if (i > 0) {
                        com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                        String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                        String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                        String prevContent = !prevText.isEmpty() ? prevText : prevDesc;
                        if (!prevContent.isEmpty() && !SCAN_INLINE_PATTERN_12.matcher(prevContent).matches()) {
                            fallbackTitle = prevContent;
                        }
                    }
                } catch (Exception e) {}
            }

            // 3. 提取收款/付款方式 (作为资产名，如："零钱")
            if ("收款方式".equals(content) || "退款方式".equals(content) || "支付方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }

            // 4. 提取转账/到账时间 (格式如：2026年3月27日 12:56:00)
            if ("转账时间".equals(content) || "到账时间".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        timeString = nextContent;
                        break;
                    }
                }
            }

            // 5. 提取最高优先级的详细备注 (如："QQ音乐金币提现")
            if ("付款备注".equals(content) || "退款原因".equals(content) || "收款理由".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        note = nextContent;
                        break;
                    }
                }
            }
        }

        // 判定：确认是目标页面，且提取到了有效的金额
        if (isTargetPage && amount >= 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 确定最终备注：如果有"付款备注"优先用，没有就用标题兜底
            String finalNote = note.isEmpty() ? fallbackTitle : note;
            if (finalNote.isEmpty()) finalNote = "微信商家转账";

            // 防重复签名
            String signature = "wx_merchant_transfer-" + amount + "-" + finalNote + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 解析真实微信时间戳
            long parsedTimestamp = now;
            String displayTime = "";
            if (!timeString.isEmpty()) {
                try {
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy年M月d日 HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                        SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        displayTime = displayFormat.format(date);
                    }
                } catch (Exception e) {}
            }
            if (displayTime.isEmpty()) {
                SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                displayTime = displayFormat.format(new java.util.Date(now));
            }

            // 构造记录标识，如："03-27 12:56 QQ音乐金币提现"
            final String recordIdentifier = displayTime + " " + finalNote;

            final double finalAmount = amount;
            final int finalType = type;
            final long finalTimestamp = parsedTimestamp;

            // 动态选择分类：针对提现、退款等操作通常默认分配到"其他"或"理财"等类目
            String defaultCategory = "其他";
            if (finalNote.contains("提现") || finalNote.contains("退款") || finalNote.contains("返现")) {
                defaultCategory = (finalType == 1) ? "退款" : "其他";
            }

            // 使用抓取到的收款方式（如“零钱”）去模糊匹配资产
            String assetKeyword = paymentMethod.isEmpty() ? "微信" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", assetKeyword);

            // 【核心修复】：增加 final 关键字进行定格，满足 Lambda 表达式的语法要求
            final String finalCategory = defaultCategory;
            postConfirmWindow(finalAmount, finalType, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);
            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配云闪付的“交易详情”页面
     * 提取金额(如 -¥10.02)、商户名、付款方式以及准确的交易时间
     */
    private boolean handleUnionPayBillDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isTargetPage = false;
        boolean isListPage = false;
        int signedAmountCount = 0;
        String note = "";
        String timeString = "";
        String paymentMethod = "";
        double amount = -1;
        int type = 0; // 0代表支出, 1代表收入

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 历史交易记录列表页包含多笔金额，禁止按单笔详情页解析。
            if ("交易记录".equals(content) || "账单列表".equals(content)) {
                isListPage = true;
            }
            if (SCAN_INLINE_PATTERN_13.matcher(content).matches()) {
                signedAmountCount++;
            }

            // 1. 识别页面核心特征：包含“云闪付交易详情”或“云闪付APP”
            if ("云闪付交易详情".equals(content) || "云闪付APP".equals(content)) {
                isTargetPage = true;
            }

            // 2. 提取金额和收支类型 (精准锁定格式，如 "-¥10.02" 或 "+¥10.02")
            if (SCAN_INLINE_PATTERN_14.matcher(content).matches() && amount == -1) {
                try {
                    // 去除可能的 ¥ 符号
                    String cleanAmount = content.replace("¥", "").trim();
                    double parsedAmount = Double.parseDouble(cleanAmount);
                    if (parsedAmount < 0) {
                        type = 0;
                        amount = Math.abs(parsedAmount);
                    } else if (parsedAmount > 0) {
                        type = 1;
                        amount = parsedAmount;
                    }

                    // 3. 提取交易商户 (云闪付的商户名正好就在大字金额的正上方一个节点)
                    if (i > 0) {
                        com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                        String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                        String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                        String prevContent = !prevText.isEmpty() ? prevText : prevDesc;

                        if (!prevContent.isEmpty() && !SCAN_INLINE_PATTERN_14.matcher(prevContent).matches()) {
                            note = prevContent;
                        }
                    }
                } catch (Exception e) {}
            }

            // 4. 提取付款方式 (如：广发银行银联信用卡[9620])
            if ("付款方式".equals(content) || "支付方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }

            // 5. 提取订单时间 (如：2026年3月29日 00:27:21)
            if ("订单时间".equals(content) || "交易时间".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        timeString = nextContent;
                        break;
                    }
                }
            }
        }

        // 判定：确认是单笔云闪付交易详情页，并且成功解析到了有效正金额
        if (isListPage || signedAmountCount >= 2) {
            return false;
        }
        if (isTargetPage && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 兜底值
            if (note.isEmpty()) note = "云闪付交易";

            // 防重复录入签名
            String signature = "unionpay-" + amount + "-" + note + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 解析真实的时间戳
            long parsedTimestamp = now;
            String displayTime = "";
            if (!timeString.isEmpty()) {
                try {
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy年M月d日 HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                        SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        displayTime = displayFormat.format(date);
                    }
                } catch (Exception e) {}
            }
            if (displayTime.isEmpty()) {
                SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                displayTime = displayFormat.format(new java.util.Date(now));
            }

            // 构造记录标识，例如："03-29 00:27 拼多多平台商户"
            final String recordIdentifier = displayTime + " " + note;
            final double finalAmount = amount;
            final int finalType = type;
            final long finalTimestamp = parsedTimestamp;

            // 动态选择默认分类
            String defaultCategory = note.contains("拼多多") || note.contains("淘宝") || note.contains("京东") ? "购物" : "云闪付";

            // 资产模糊匹配，用“广发银行银联信用卡[9620]”这种全称去撞击用户的数据库
            String assetKeyword = paymentMethod.isEmpty() ? "云闪付" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.unionpay", assetKeyword);

            // 触发弹窗
            postConfirmWindow(finalAmount, finalType, defaultCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配第三方应用/小程序调用微信支付后的“支付成功”页面
     * 针对该页面信息全在 ContentDescription (Desc) 中，且带有“原价/优惠”干扰项的特征进行抓取
     */
    private boolean handleWeChatMerchantAppPaySuccessPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccessPage = false;
        boolean isBillDetailPage = false;
        String merchantName = "";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);

            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !desc.isEmpty() ? desc : text;

            // 账单详情页（含交易单号/商户单号/交易详情/账单详情/当前状态）交由 handleWeChatBillDetailPage 精确提取实付金额与时间
            if ("交易单号".equals(content) || "商户单号".equals(content)
                    || "交易详情".equals(content) || "账单详情".equals(content)
                    || "当前状态".equals(content)) {
                isBillDetailPage = true;
            }

            // 1. 识别“支付成功”标志
            if ("支付成功".equals(content)) {
                isPaySuccessPage = true;
            }

            // 2. 提取金额（寻找带有 ￥ 或 ¥ 的节点）
            // 【过滤干扰】：排除当前节点或紧邻上一节点为"原价"、"优惠"、"立减"等的节点，只抓取真正的实付金额
            if ((content.contains("￥") || content.contains("¥"))
                    && !content.contains("原价") && !content.contains("优惠")
                    && !content.contains("立减") && !content.contains("减免")
                    && !content.contains("已省") && !content.contains("节省")) {
                String prevNonEmpty = "";
                int prevNonEmptyIdx = -1;
                for (int j = i - 1; j >= 0; j--) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(j);
                    String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                    String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                    String prevContent = !prevDesc.isEmpty() ? prevDesc : prevText;
                    if (!prevContent.isEmpty()) {
                        prevNonEmpty = prevContent.replaceAll("[:：]+$", "").trim();
                        prevNonEmptyIdx = j;
                        break;
                    }
                }
                if ("原价".equals(prevNonEmpty) || "优惠".equals(prevNonEmpty)
                        || "优惠金额".equals(prevNonEmpty) || "已优惠".equals(prevNonEmpty)
                        || "立减".equals(prevNonEmpty) || "立减金".equals(prevNonEmpty)
                        || "减免".equals(prevNonEmpty) || "折扣".equals(prevNonEmpty)
                        || "满减".equals(prevNonEmpty) || "已省".equals(prevNonEmpty)
                        || "节省".equals(prevNonEmpty) || "抵扣".equals(prevNonEmpty)) {
                    continue;
                }
                try {
                    String cleanAmount = content.replace("￥", "").replace("¥", "").replace(",", "").trim();
                    double parsedAmount = Double.parseDouble(cleanAmount);

                    // 确保金额有效，且只抓取第一次出现的有效金额
                    if (parsedAmount > 0 && amount == -1) {
                        amount = parsedAmount;

                        // 3. 提取商户名（中国移动）
                        // 【核心修复】：向上倒序遍历，跨过所有不可见的排版空节点，寻找真正的商户名称
                        for (int j = prevNonEmptyIdx >= 0 ? prevNonEmptyIdx : i - 1; j >= 0; j--) {
                            com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(j);
                            String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                            String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                            String prevContent = !prevDesc.isEmpty() ? prevDesc : prevText;

                            // 排除掉空节点和“支付成功”这个标题节点，剩下的就是完美商户名
                            if (!prevContent.isEmpty() && !"支付成功".equals(prevContent)) {
                                merchantName = prevContent;
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    // 解析失败忽略
                }
            }
        }

        if (isBillDetailPage) {
            return false;
        }

        // 4. 判定：如果是支付成功页，且成功避开干扰项抓取到真实金额
        if (isPaySuccessPage && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            if (merchantName.isEmpty()) merchantName = "微信支付";

            // 防抖，防止界面停留时重复弹窗
            String signature = "merchant_app_pay-" + amount + "-" + merchantName;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造记录标识，例如："03-21 16:21 中国移动"
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " " + merchantName;

            final double finalAmount = amount;
            final long finalTimestamp = now;

            // 智能分类
            String defaultCategory = "购物";
            if (merchantName.contains("移动") || merchantName.contains("联通") || merchantName.contains("电信") || merchantName.contains("话费")) {
                defaultCategory = "通讯";
            } else if (merchantName.contains("美团") || merchantName.contains("外卖")) {
                defaultCategory = "餐饮";
            }

            int autoAssetId = resolveWeChatPaySuccessAssetId(allNodes, amount);

            final String finalCategory = defaultCategory;
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配京东“支付成功”页面
     * 从合并节点 (如 "京东白条付款¥7.7") 中同时剥离出付款方式和金额
     */
    private boolean handleJDPaySuccessPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccess = false;
        double amount = -1;
        String paymentMethod = "";

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面核心特征
            if ("支付成功".equals(content)) {
                isPaySuccess = true;
            }

            // 2. 核心拆解：提取“京东白条付款¥7.7”或“微信支付￥12.00”这类组合结构
            if ((content.contains("付款¥") || content.contains("付款￥") || content.contains("支付¥") || content.contains("支付￥")) && amount == -1) {
                try {
                    // 正则手术刀：匹配前面任意字符(组1) + 付款/支付 + ¥/￥ + 数字或小数(组2)
                    java.util.regex.Matcher m = SCAN_INLINE_PATTERN_16.matcher(content);
                    if (m.find()) {
                        paymentMethod = m.group(1).trim(); // 剥离出 "京东白条"
                        amount = Double.parseDouble(m.group(2)); // 剥离出 "7.7"
                    }
                } catch (Exception e) {
                    // 解析失败忽略
                }
            }
        }

        // 3. 判定：确认是支付成功页，并且成功剖析出了金额
        if (isPaySuccess && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 防重复录入签名
            String signature = "jd_pay-" + amount + "-" + paymentMethod;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造统一备注
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " 京东购物";

            final double finalAmount = amount;
            final long finalTimestamp = now;
            final String finalCategory = "购物";

            // 资产模糊匹配：自动拿着刚才切出来的“京东白条”去找你的数据库资产
            String assetKeyword = paymentMethod.isEmpty() ? "京东" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.jingdong.app.mall", assetKeyword);

            // 触发记账弹窗（type: 0 为支出）
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 适配京东「订单详情」页（已完成 / 先享后付已完成 / 白条分期），复用 PageSnapshot 并走确认窗。
     * 若识别为单笔京东订单详情页但缺少终态、处于待付款/已取消或存在金额冲突，直接返回 true 阻止兜底误抓。
     */
    private boolean handleJdOrderDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.JdOrderDetailParser.Result parsed =
                com.example.budgetapp.util.autotrack.JdOrderDetailParser.parse(lines);
        if (parsed == null) {
            if (com.example.budgetapp.util.autotrack.JdOrderDetailParser.looksLikeOrderDetailPage(lines)
                    || com.example.budgetapp.util.autotrack.JdOrderDetailParser.isOrderListPage(lines)) {
                Log.i(TAG, "京东订单页/订单列表未满足终态或唯一实付金额条件，跳过记账候选");
                return true;
            }
            return false;
        }
        String remark = parsed.merchant.isEmpty() ? "京东购物" : parsed.merchant;
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                new com.example.budgetapp.util.autotrack.AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0;
        item.category = "购物";
        item.merchant = parsed.merchant;
        item.summary = remark;
        item.remark = remark;
        item.appName = "京东";
        item.note = "";
        item.payMethodRaw = parsed.paymentMethod;
        if (!item.payMethodRaw.isEmpty()) {
            item.assetId = AutoAssetManager.matchAsset(
                    this, com.example.budgetapp.util.autotrack.JdOrderDetailParser.PKG_JD, item.payMethodRaw);
        }
        item.fingerprintOrderId = parsed.orderId;
        item.transactionTime = parsed.transactionTime > 0L ? parsed.transactionTime : System.currentTimeMillis();
        item.fingerprintTimePrecision = parsed.timePrecision;
        item.packageName = com.example.budgetapp.util.autotrack.JdOrderDetailParser.PKG_JD;
        item.sourceText = com.example.budgetapp.util.autotrack.JdOrderDetailParser.sanitizeSourceText(lines);
        item.confidence = parsed.confidence;
        openConfirmPopup(this, item);
        return true;
    }

    /**
     * 【专版专杀】专门适配抖音支付确认弹窗页面 (如: 输入支付密码)
     * 精准提取金额，并将“付款方式”传递给底层资产引擎
     */
    private boolean handleDouyinPaymentPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaymentPage = false;
        boolean hasTerminalSuccess = false;
        String paymentMethod = "";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 仅允许支付终态进入确认窗，拦截“输入支付密码/免密支付协议”等未完成预支付页
            if ("输入支付密码".equals(content) || content.contains("免密支付协议")) {
                isPaymentPage = true;
            }
            if (content.contains("支付成功") || content.contains("付款成功")
                    || content.contains("支付完成") || content.contains("交易成功")) {
                hasTerminalSuccess = true;
            }

            // 2. 提取金额：精准锁定带有两位小数的纯数字格式 (如 "16.90")
            if (SCAN_INLINE_PATTERN_15.matcher(content).matches() && amount == -1) {
                try {
                    amount = Double.parseDouble(content);
                } catch (Exception e) {}
            }

            // 3. 提取支付方式：寻找 "支付方式" 节点，紧接着的下一个有效节点就是银行卡信息
            if ("支付方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }
        }

        // 4. 判定：必须同时具备终态成功证据与有效金额，避免预支付页/密码页误弹
        if (isPaymentPage && hasTerminalSuccess && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 防重复录入签名 (采用刚更新的 5分钟/300000ms 防抖)
            String signature = "douyin_pay-" + amount + "-" + paymentMethod;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造统一备注
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " 抖音购物";

            final double finalAmount = amount;
            final long finalTimestamp = now;
            final String finalCategory = "购物";

            // 资产模糊匹配
            String assetKeyword = paymentMethod.isEmpty() ? "抖音" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.ss.android.ugc.aweme", assetKeyword);

            // 触发记账确认窗口（type: 0 为支出）
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配美团“支付成功”页面
     * 解决金额与标题合并 (如 "支付成功 ¥25.38") 的问题，并精准提取支付方式
     */
    private boolean handleMeituanPaySuccessPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccess = false;
        double amount = -1;
        String paymentMethod = "";

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 仅接受整行「支付成功」或短合并节点「支付成功 ¥25.38」，拒绝消息/订单列表长句误命中
            String normMt = content.replaceAll("[!！。\\s]+$", "");
            boolean mergedPaySuccess = normMt.startsWith("支付成功")
                    && normMt.length() <= 24
                    && SCAN_INLINE_PATTERN_17.matcher(normMt).find();
            if ("支付成功".equals(normMt) || mergedPaySuccess) {
                isPaySuccess = true;

                // 尝试从该节点直接剥离金额
                if (content.contains("¥") || content.contains("￥")) {
                    try {
                        java.util.regex.Matcher m = SCAN_INLINE_PATTERN_17.matcher(content);
                        if (m.find()) {
                            amount = Double.parseDouble(m.group(1));
                        }
                    } catch (Exception e) {}
                }
            }

            // 2. 提取支付方式：寻找 "支付方式" 节点，紧接着的下一个节点就是资产名
            if ("支付方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;

                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }
        }

        // 3. 判定：确认是美团支付成功页且成功抓取到金额
        if (isPaySuccess && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 防重复录入签名 (使用 5分钟/300000ms 防抖)
            String signature = "meituan_pay-" + amount + "-" + paymentMethod;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造统一备注
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " 美团消费";

            final double finalAmount = amount;
            final long finalTimestamp = now;
            // 美团消费大概率是吃饭、外卖或买菜，分类默认打上"餐饮"
            final String finalCategory = "餐饮";

            // 资产模糊匹配
            String assetKeyword = paymentMethod.isEmpty() ? "美团" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.sankuai.meituan", assetKeyword);

            // 触发记账确认窗口（type: 0 为支出）
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 适配拼多多「订单详情 / 已签收 / 待收货 / 待发货」页面，复用 PageSnapshot 并走确认窗。
     * 若识别为单笔拼多多订单详情页但缺少允许状态、处于待付款/已取消/退款或存在金额冲突，
     * 直接返回 true 阻止兜底误抓优惠价或底部推荐流价格。
     */
    private boolean handlePinduoduoOrderDetailPage(AccessibilityNodeInfo root) {
        if (root == null) return false;
        java.util.List<String> lines = new ArrayList<>();
        collectVisibleSnapshotLines(root, lines);
        com.example.budgetapp.util.autotrack.PinduoduoOrderDetailParser.Result parsed =
                com.example.budgetapp.util.autotrack.PinduoduoOrderDetailParser.parse(lines);
        if (parsed == null) {
            if (com.example.budgetapp.util.autotrack.PinduoduoOrderDetailParser.looksLikeOrderDetailPage(lines)) {
                if (shouldLogSkipThrottled("pdd_order_detail")) {
                    Log.i(TAG, "拼多多订单详情未满足状态或唯一实付金额条件，跳过记账候选");
                }
                return true;
            }
            return false;
        }
        String remark = parsed.merchant.isEmpty() ? "拼多多购物" : parsed.merchant;
        com.example.budgetapp.util.autotrack.AutoTrackConfirmItem item =
                new com.example.budgetapp.util.autotrack.AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0;
        item.category = "购物";
        item.merchant = parsed.merchant;
        item.summary = remark;
        item.remark = remark;
        item.appName = "拼多多";
        item.note = "";
        item.payMethodRaw = parsed.paymentMethod;
        if (!item.payMethodRaw.isEmpty()) {
            item.assetId = AutoAssetManager.matchAsset(
                    this, com.example.budgetapp.util.autotrack.PinduoduoOrderDetailParser.PKG_PINDUODUO, item.payMethodRaw);
        }
        item.fingerprintOrderId = parsed.orderId;
        item.transactionTime = parsed.transactionTime > 0L ? parsed.transactionTime : System.currentTimeMillis();
        item.fingerprintTimePrecision = parsed.timePrecision;
        item.packageName = com.example.budgetapp.util.autotrack.PinduoduoOrderDetailParser.PKG_PINDUODUO;
        item.sourceText = String.join("\n", lines);
        item.confidence = parsed.confidence;
        openConfirmPopup(this, item);
        return true;
    }

    /**
     * 【专版专杀】专门适配微信“个人转账已收款”页面
     * 提取存入零钱的金额(收入)、转账说明以及真实的收款时间
     */
    private boolean handleWeChatTransferReceivedPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isTransferReceived = false;
        double amount = -1;
        String timeString = "";
        String note = "";

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面特征：你已收款，资金已存入零钱
            if (content.contains("你已收款") && content.contains("已存入零钱")) {
                isTransferReceived = true;
            }

            // 2. 提取金额 (如：¥12.00)
            if ((content.startsWith("¥") || content.startsWith("￥")) && amount == -1) {
                try {
                    String cleanAmount = content.replace("¥", "").replace("￥", "").replace(",", "").trim();
                    amount = Double.parseDouble(cleanAmount);
                } catch (Exception e) {}
            }

            // 3. 提取转账说明 (如：房租)
            if ("转账说明".equals(content) || "收款备注".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        note = nextContent;
                        break;
                    }
                }
            }

            // 4. 提取收款时间 (如：2026年04月08日 20:42:01)
            if ("收款时间".equals(content) || "转账时间".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;

                    // 避免抓到无关文本，时间格式必然带有 "年" 和 "月"
                    if (!nextContent.isEmpty() && nextContent.contains("年") && nextContent.contains("月")) {
                        timeString = nextContent;
                        break;
                    }
                }
            }
        }

        // 5. 判定触发
        if (isTransferReceived && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 兜底备注
            if (note.isEmpty()) note = "微信转账收款";

            // 防抖
            String signature = "wx_transfer_received-" + amount + "-" + note + "-" + timeString;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 解析真实的微信时间戳
            long parsedTimestamp = now;
            String displayTime = "";
            if (!timeString.isEmpty()) {
                try {
                    SimpleDateFormat parseFormat = new SimpleDateFormat("yyyy年MM月dd日 HH:mm:ss", Locale.getDefault());
                    java.util.Date date = parseFormat.parse(timeString);
                    if (date != null) {
                        parsedTimestamp = date.getTime();
                        SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                        displayTime = displayFormat.format(date);
                    }
                } catch (Exception e) {}
            }
            if (displayTime.isEmpty()) {
                SimpleDateFormat displayFormat = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                displayTime = displayFormat.format(new java.util.Date(now));
            }

            // 构造记录标识，如："04-08 20:42 房租"
            final String recordIdentifier = displayTime + " " + note;
            final double finalAmount = amount;
            final long finalTimestamp = parsedTimestamp;
            final String finalCategory = "转账"; // 收入类的默认分类可以设为转账或红包

            // 明确是存入零钱，自动匹配微信/零钱资产
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.tencent.mm", "零钱");

            // 注意：type = 1 代表这是“收入”
            postConfirmWindow(finalAmount, 1, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配云闪付“支付成功”页面
     * 锁定首个带 ¥ 的有效金额，向上抓取商户名，向下跳过原价/优惠等干扰项
     */
    private boolean handleUnionPayPaySuccessPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccess = false;
        String merchantName = "";
        String paymentMethod = "";
        double amount = -1;

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面特征
            if ("支付成功".equals(content)) {
                isPaySuccess = true;
            }

            // 2. 提取实付金额（锁定第一个带有 ¥ 或 ￥ 的节点，避开负数）
            if ((content.contains("¥") || content.contains("￥")) && !content.contains("-") && !content.contains("优惠") && amount == -1) {
                try {
                    String cleanAmount = content.replace("¥", "").replace("￥", "").replace(",", "").trim();
                    amount = Double.parseDouble(cleanAmount);

                    // 3. 顺藤摸瓜提取商户名 (商户名通常紧挨在金额的上方一个节点)
                    if (i > 0) {
                        com.example.budgetapp.util.autotrack.PageSnapshot.Node prevNode = allNodes.get(i - 1);
                        String prevText = prevNode.getText() != null ? prevNode.getText().toString().trim() : "";
                        String prevDesc = prevNode.getContentDescription() != null ? prevNode.getContentDescription().toString().trim() : "";
                        String prevContent = !prevText.isEmpty() ? prevText : prevDesc;

                        // 只要上面的节点不是空，且不是"支付成功"这四个字，就认为是商户名
                        if (!prevContent.isEmpty() && !"支付成功".equals(prevContent)) {
                            merchantName = prevContent;
                        }
                    }
                } catch (Exception e) {
                    // 解析失败忽略
                }
            }

            // 4. 提取支付方式 (例如：广发银行银联信用卡 [9620])
            if ("付款方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }
        }

        // 5. 判定触发条件
        if (isPaySuccess && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 兜底默认值
            if (merchantName.isEmpty()) merchantName = "云闪付消费";

            // 5分钟防重复录入防抖
            String signature = "unionpay_success-" + amount + "-" + merchantName;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造记录标识，如："04-08 20:20 中国联通APP"
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " " + merchantName;

            final double finalAmount = amount;
            final long finalTimestamp = now;

            // 智能分类
            String defaultCategory = "购物";
            if (merchantName.contains("联通") || merchantName.contains("移动") || merchantName.contains("电信") || merchantName.contains("话费") || merchantName.contains("充值")) {
                defaultCategory = "通讯";
            } else if (merchantName.contains("餐饮") || merchantName.contains("饭") || merchantName.contains("外卖")) {
                defaultCategory = "餐饮";
            }

            // 资产模糊匹配，用“广发银行银联信用卡 [9620]”去撞击你的本地数据库配置
            String assetKeyword = paymentMethod.isEmpty() ? "云闪付" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.unionpay", assetKeyword);

            // 【防止编译报错】：将类别提取为 final 变量以供 Lambda 使用
            final String finalCategory = defaultCategory;

            // 触发记账弹窗（type = 0 为支出）
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配抖省省支付成功页面
     * 捕获金额及紧跟在“支付方式”后的资产名称
     */
    private boolean handleDouShengShengPaymentPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isPaySuccess = false;
        double amount = -1;
        String paymentMethod = "";

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别页面特征：存在“支付成功”文本
            if ("支付成功".equals(content)) {
                isPaySuccess = true;
            }

            // 2. 提取金额：锁定带两位小数的纯数字格式 (如 "4.30")
            if (SCAN_INLINE_PATTERN_15.matcher(content).matches() && amount == -1) {
                try {
                    amount = Double.parseDouble(content);
                } catch (Exception e) {}
            }

            // 3. 提取支付方式：寻找 "支付方式" 节点，紧接着的下一个有效节点就是资产名
            if ("支付方式".equals(content)) {
                for (int j = i + 1; j < allNodes.size(); j++) {
                    com.example.budgetapp.util.autotrack.PageSnapshot.Node nextNode = allNodes.get(j);
                    String nextText = nextNode.getText() != null ? nextNode.getText().toString().trim() : "";
                    String nextDesc = nextNode.getContentDescription() != null ? nextNode.getContentDescription().toString().trim() : "";
                    String nextContent = !nextText.isEmpty() ? nextText : nextDesc;
                    if (!nextContent.isEmpty()) {
                        paymentMethod = nextContent;
                        break;
                    }
                }
            }
        }

        // 4. 判定并触发弹窗
        if (isPaySuccess && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 防抖签名 (5分钟屏蔽期)
            String signature = "doushengsheng_pay-" + amount + "-" + paymentMethod;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造备注
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            final String recordIdentifier = sdf.format(new Date(now)) + " 抖省省消费";

            final double finalAmount = amount;
            final long finalTimestamp = now;
            final String finalCategory = "购物";

            // 资产模糊匹配：将提取出的付款方式送入引擎匹配
            String assetKeyword = paymentMethod.isEmpty() ? "抖音支付" : paymentMethod;
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.ss.android.ugc.lifeservices", assetKeyword);

            // 弹出确认窗口
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    /**
     * 【专版专杀】专门适配通义千问“确认付款”代下单页面
     * 从 Desc 提取 [支付金额5.20元]，并自动剥离代下单商户名作为备注
     */
    private boolean handleQwenPaymentConfirmPage(AccessibilityNodeInfo root) {
        if (root == null) return false;

        List<com.example.budgetapp.util.autotrack.PageSnapshot.Node> allNodes = new ArrayList<>();
        allNodes.addAll(flattenSnapshotNodes(root)); // 展平节点树

        boolean isQwenConfirm = false;
        boolean hasTerminalSuccess = false;
        double amount = -1;
        String note = "千问代下单";

        for (int i = 0; i < allNodes.size(); i++) {
            com.example.budgetapp.util.autotrack.PageSnapshot.Node node = allNodes.get(i);
            String text = node.getText() != null ? node.getText().toString().trim() : "";
            String desc = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            // 优先检查 text，如果为空再检查 desc
            String content = !text.isEmpty() ? text : desc;

            // 1. 识别核心特征：仅在存在支付终态证据时放行，避免“确认付款”预支付页取消后产生假账单
            if ("确认付款".equals(content)) {
                isQwenConfirm = true;
            }
            if (content.contains("支付成功") || content.contains("付款成功")
                    || content.contains("支付完成") || content.contains("下单成功")) {
                hasTerminalSuccess = true;
            }

            // 2. 提取金额：精准锁定 Desc 中的“支付金额X.XX元”
            if (desc.contains("支付金额") && desc.contains("元") && amount == -1) {
                try {
                    // 正则提取：匹配“支付金额”和“元”中间的数字
                    java.util.regex.Matcher m = SCAN_INLINE_PATTERN_18.matcher(desc);
                    if (m.find()) {
                        amount = Double.parseDouble(m.group(1)); // 完美抓出 5.20
                    }
                } catch (Exception e) {}
            }

            // 3. 提取备注：剥离诸如“我正在 淘宝闪购帮你下单，请确认”中的商户名
            if (content.contains("帮你下单")) {
                try {
                    // 替换掉固定句式，只留下纯净的商户名
                    String cleanNote = content.replace("我正在", "")
                            .replace("帮你下单，请确认", "")
                            .replace("帮你下单", "")
                            .trim();
                    if (!cleanNote.isEmpty()) {
                        note = cleanNote; // 抓取出 "淘宝闪购"
                    }
                } catch (Exception e) {}
            }
        }

        // 4. 判定：必须同时具备终态成功证据与有效金额，避免预支付确认页误弹
        if (isQwenConfirm && hasTerminalSuccess && amount > 0) {
            long now = System.currentTimeMillis();
            if (now - lastWindowDismissTime < 2500) return true;

            // 防重复录入签名 (采用 5分钟/300000ms 防抖机制)
            String signature = "qwen_confirm-" + amount + "-" + note;
            if (now - lastRecordTime < 300000 && signature.equals(lastContentSignature)) return true;

            lastRecordTime = now;
            lastContentSignature = signature;

            // 构造记录标识，例如："04-17 15:44 淘宝闪购"
            SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            String displayTime = sdf.format(new Date(now));
            final String recordIdentifier = displayTime + " " + note;

            final double finalAmount = amount;
            final long finalTimestamp = now;

            // 默认分类分配为购物
            final String finalCategory = "购物";

            // 资产模糊匹配，用“通义千问”去匹配数据库资产
            int autoAssetId = AutoAssetManager.matchAsset(this, "com.aliyun.tongyi", "通义千问");

            // 触发记账确认窗口
            postConfirmWindow(finalAmount, 0, finalCategory, recordIdentifier, autoAssetId, "¥", finalTimestamp, root);

            return true;
        }

        return false;
    }

    @Override public void onInterrupt() {
        handler.removeCallbacks(scanRunnable);
        scanPending = false;
    }

    @Override public boolean onUnbind(Intent intent) {
        resetRuntimeState();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        sInstance = null;
        unregisterScreenWakeReceiver();
        try {
            maybeFlushRate(true);
            com.example.budgetapp.metrics.AutoTrackDiagnostics.flushNow(this);
        } catch (Throwable ignored) {
        }
        resetRuntimeState();
        super.onDestroy();
    }

    /**
     * 清理无障碍服务自身的扫描运行态（A-16）。
     * 当前确认草稿与待确认队列独立于 AccessibilityService 生命周期，不能在重连/解绑时清空。
     */
    private void resetRuntimeState() {
        try {
            if (handler != null) handler.removeCallbacks(scanRunnable);
        } catch (Throwable ignored) {
        }
        scanPending = false;
        lastScanStartTime = 0L;
        lastScanClassName = "";
        lastEventPackageName = "";
        lastRecordTime = 0L;
        lastContentSignature = "";
        lastWindowDismissTime = 0L;
        lastWindowLaunchTime = 0L;
        // A service reconnect/unbind is not a user dismissal. Keep the active draft and queued
        // prompts; they are independent of the AccessibilityService instance lifecycle.
        boolean hasActiveConfirmation =
                com.example.budgetapp.ui.AutoTrackConfirmState.getInstance().active;
        isWindowShowing = hasActiveConfirmation;
        if (!hasActiveConfirmation) isConfirmActivityVisible = false;
        PROMPT_SUPPRESS_TABLE.clear();
        lastAutoAmount = -1d;
        lastAutoElapsed = 0L;
        lastAutoType = -1;
        lastAutoAssetId = -1;
        lastNodeRetryPageKey = "";
        nodeRetryCount = 0;
        lastNodeRetryAt = 0L;
        lastWeChatPaymentMethod = "";
        lastWeChatPaymentDetail = "";
        lastWeChatPaymentAmount = -1d;
        lastWeChatPaymentTime = 0L;
        pendingRedPacketAmount = -1d;
        pendingRedPacketAssetPrimary = "";
        pendingRedPacketAssetDetail = "";
        pendingRedPacketTime = 0L;
        redPacketVerifyStarted = false;
        redPacketVerifyTime = 0L;
        lastLoggedTreePkg = "";
        lastLoggedTreeHash = 0;
        lastLoggedTreeAtMs = 0L;
        try {
            com.example.budgetapp.util.autotrack.PaymentVisitTracker.reset();
        } catch (Throwable ignored) {
        }
        // Do not clear AutoTrackConfirmState here. This method also runs on service unbind and
        // reconnect, neither of which means the user dismissed the confirmation.
    }
}
