package com.example.budgetapp.util.autotrack;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import androidx.annotation.RequiresApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;

import com.example.budgetapp.ai.OfflineScreenshotRecognizer;
import com.example.budgetapp.pack.FeaturePackManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 自动记账截屏 OCR 兜底通道。
 *
 * <p>设计依据：</p>
 * <ul>
 *   <li>附件4 base4_report.md R3.1 / 第三节 3.6：页面无节点文本时走截图 OCR，
 *       经行清洗后复用同一套字段解析规则。</li>
 *   <li>附件3 base3_report.md R1–R5：全屏截屏 + OCR，去抖 500ms，结果按表格列解析。</li>
 * </ul>
 *
 * <p>联动方式：无障碍统一管道在渠道命中、但节点文本缺失/解析不出有效账单时，
 * 通过 Android 11+ 的 {@link AccessibilityService#takeScreenshot} 取图，
 * 复用离线截图识别的取字链路（PP-OCRv6 Small 优先，ML Kit 兜底），再走
 * {@link #parseOcrLinesWithContext} 与既有 {@code DecisionEngine} 流程。
 * 本通道只做 fallback，不覆盖节点文本完整的页面，且不保存截图。</p>
 */
public final class ScreenOcrFallback {

    private static final String TAG = "ScreenOcrFallback";

    /**
     * 无障碍节点文本少于该字符数时视为不足，交由 OCR 兜底。
     * 仅在节点解析不出有效账单时实际触发，正常页面不会仅因文本短就被 OCR 替换。
     */
    public static final int OCR_TRIGGER_MIN_TEXT_LENGTH = 8;

    /** 系统无障碍截屏调用间隔：业务侧共享冷却放宽到 1500ms，避免 OCR 与无感 AI 接连截屏撞上 errorCode=3。 */
    private static final long MIN_REQUEST_INTERVAL_MS = 1500L;

    /** 同一页面（包名 + Activity）的兜底冷却，防止窗口内容频繁变化时反复 OCR。 */
    private static final long SAME_PAGE_COOLDOWN_MS = 8000L;

    /** 同一页面 OCR 未识别到有效账单后的退避时间，避免在视频流等非账单页反复截屏。 */
    private static final long SAME_PAGE_FAILURE_BACKOFF_MS = 30000L;

    /** OCR 行数上限：防止异常长页面/OCR 乱码把解析线程拖死。 */
    public static final int MAX_OCR_LINES = 200;
    /** OCR 文本总字符上限。 */
    public static final int MAX_OCR_CHARS = 8000;
    /** 单次截屏 OCR 占位超时：超时后视为回调丢失并自动复位 sInFlight。 */
    private static final long IN_FLIGHT_TIMEOUT_MS = 15_000L;

    private static final Object LOCK = new Object();
    private static final int MAX_TRACKED_PAGES = 16;
    private static boolean sInFlight = false;
    private static long sInFlightId = 0L;
    private static long sNextInFlightId = 1L;
    private static long sInFlightSince = 0L;
    /**
     * 同一时刻只有一次截屏 OCR。若 OCR 进行中又有页面处理器（如支付宝支付成功页）请求兜底，
     * 直接合并返回 true 会让后来的调用方拿不到成功/失败回调，失去无障碍回退机会；
     * 这里记录被合并的回调，OCR 出结果或失败时一并通知。
     */
    private static final java.util.List<Callback> sInFlightWaiters = new java.util.ArrayList<>();
    private static long sLastRequestTime = 0L;
    /** 跨通道共享的最近一次 takeScreenshot 尝试时间（OCR 兜底与无感 AI 兜底共用）。 */
    private static long sLastScreenshotAttemptElapsed = 0L;
    /** 按 pageKey 记录最近一次请求时间（有界），避免在两个非账单页之间来回切换时互相覆盖冷却槽位。 */
    private static final java.util.LinkedHashMap<String, Long> sPageTimes =
            new java.util.LinkedHashMap<String, Long>(MAX_TRACKED_PAGES + 1, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };
    /** 按 pageKey 记录最近一次失败时间（有界）。 */
    private static final java.util.LinkedHashMap<String, Long> sFailureTimes =
            new java.util.LinkedHashMap<String, Long>(MAX_TRACKED_PAGES + 1, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };
    /** 最近一次请求携带的 Application Context，用于持久化失败退避（进程被杀重启后仍生效）。 */
    private static volatile Context sAppCtx;
    private static final String PREF_OCR_FAIL = "autotrack_ocr_fallback";
    private static final String KEY_FAIL_PAGE = "fail_page";
    private static final String KEY_FAIL_WALL_MS = "fail_wall_ms";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "auto-track-ocr");
            t.setDaemon(true);
            return t;
        }
    });

    private static void toastIfManual(Context context, String pageKey, String message) {
        if (context == null || pageKey == null || !pageKey.startsWith("manual_notif|")) return;
        final Context appContext = context.getApplicationContext();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                android.widget.Toast.makeText(
                        appContext, message, android.widget.Toast.LENGTH_SHORT
                ).show();
            } catch (Throwable ignored) {
            }
        });
    }

    private ScreenOcrFallback() {
    }

    /** OCR 结果回调。始终在后台线程调用，调用方需自行切回主线程。 */
    public interface Callback {
        void onResult(ParsedBill bill, String engineLabel, long elapsedMs);

        /**
         * 本次 OCR 实际执行但未产出可用账单时回调（可选）。
         * 与正在进行的 OCR 合并的请求（同一次截屏）会收到该回调，以便回退无障碍解析；
         * 节流/同页冷却/失败退避导致的短路请求不会触发该回调。
         */
        default void onFailure(String reason) {
        }
    }

    /**
     * 判断节点文本是否不足（供调用方记录/门控使用）。
     */
    public static boolean needsFallback(String nodeText) {
        if (nodeText == null) return true;
        return nodeText.trim().length() < OCR_TRIGGER_MIN_TEXT_LENGTH;
    }

    /**
     * 当前设备是否已有可用的本地 OCR 引擎：已安装 PP-OCRv6 Small 组件，或保留旧版 ML Kit 组件的过渡用户。
     */
    public static boolean isLocalOcrAvailable(Context context) {
        if (context == null) return false;
        try {
            return FeaturePackManager.isOcrAvailable(context);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Android 11+ 且无障碍服务声明了 android:canTakeScreenshot="true" 才能直接截屏。
     */
    public static boolean canCaptureScreen(AccessibilityService service) {
        if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        try {
            AccessibilityServiceInfo info = service.getServiceInfo();
            return info != null
                    && (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT) != 0;
        } catch (Throwable t) {
            Log.w(TAG, "读取无障碍截屏能力失败", t);
            return false;
        }
    }

    /**
     * 请求一次异步截屏 OCR 兜底。
     *
     * @return true 表示本次已由 OCR 兜底接管（已发起，或处于节流/同页冷却中，
     *         调用方应跳过旧的泛化兜底避免重复弹窗）；false 表示当前环境不支持，可继续走旧逻辑。
     */
    public static boolean requestOcrFallback(AccessibilityService service,
                                             ChannelRule channel,
                                             String packageName,
                                             String pageKey,
                                             Callback callback) {
        if (service == null || callback == null) return false;
        if (!canCaptureScreen(service)) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        if (!isLocalOcrAvailable(service)) return false;

        try {
            sAppCtx = service.getApplicationContext();
        } catch (Throwable ignored) {
        }
        String key = pageKey == null ? "" : pageKey;
        long now = SystemClock.elapsedRealtime();
        Context appForCheck = sAppCtx;
        boolean persistedBackoff = !key.isEmpty() && appForCheck != null && sMayHavePersistedFailure
                && persistedFailureActive(appForCheck, key);
        java.util.List<Callback> expiredWaiters = null;
        final long requestId;
        synchronized (LOCK) {
            if (sInFlight) {
                // 超时自愈：系统截屏回调偶发丢失时不让 sInFlight 永久卡死
                if (sInFlightSince <= 0L || now - sInFlightSince >= IN_FLIGHT_TIMEOUT_MS) {
                    Log.w(TAG, "OCR 兜底占位超时，自动复位后重试");
                    sInFlight = false;
                    sInFlightId = 0L;
                    expiredWaiters = drainWaitersLocked();
                } else {
                    sInFlightWaiters.add(callback);
                    Log.d(TAG, "OCR 兜底已在进行中，合并本次请求");
                    return true;
                }
            }
            if (!isScreenshotIntervalSatisfied(now, sLastScreenshotAttemptElapsed, MIN_REQUEST_INTERVAL_MS)) {
                Log.d(TAG, "OCR 兜底节流中（间隔不足 " + MIN_REQUEST_INTERVAL_MS + "ms）");
                return true;
            }
            if (!key.isEmpty()) {
                Long pageTime = sPageTimes.get(key);
                if (pageTime != null && now >= pageTime && now - pageTime < SAME_PAGE_COOLDOWN_MS) {
                    Log.d(TAG, "OCR 兜底同页冷却中：" + key);
                    return true;
                }
                Long failureTime = sFailureTimes.get(key);
                if (failureTime != null && now >= failureTime
                        && now - failureTime < SAME_PAGE_FAILURE_BACKOFF_MS) {
                    Log.d(TAG, "OCR 兜底失败退避中：" + key);
                    return true;
                }
            }
            // P2-5：进程被杀重启后内存退避清空，用锁外预读的持久化记录兜底
            if (!key.isEmpty() && sFailureTimes.isEmpty() && persistedBackoff) {
                Log.d(TAG, "OCR 兜底重启后失败退避中：" + key);
                return true;
            }
            requestId = sNextInFlightId++;
            sInFlight = true;
            sInFlightId = requestId;
            sInFlightSince = now;
            sLastRequestTime = now;
            sLastScreenshotAttemptElapsed = now;
            if (!key.isEmpty()) sPageTimes.put(key, now);
        }
        if (expiredWaiters != null) {
            for (Callback waiter : expiredWaiters) {
                notifyFailure(waiter, "OCR 兜底超时，未返回结果");
            }
        }

        try {
            // 在请求线程（主线程）抓取遮挡窗口矩形与屏幕尺寸，供截屏回调里剔除悬浮窗/通知条文字。
            List<int[]> overlayRects = collectOverlayRects(service, packageName);
            int[] screenSize = resolveScreenSize(service);
            try {
                com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOcrTriggered(
                        service.getApplicationContext(), packageName);
            } catch (Throwable ignored) {
            }
            requestScreenshot(service, channel, packageName, key, callback, requestId,
                    overlayRects, screenSize[0], screenSize[1]);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "发起无障碍截屏失败，跳过 OCR 兜底", t);
            List<Callback> waiters = releaseInFlightAndDrain(requestId);
            notifyFailure(waiters, "发起无障碍截屏失败");
            return false;
        }
    }

    private static List<int[]> collectOverlayRects(AccessibilityService service, String packageName) {
        List<int[]> out = new ArrayList<>();
        if (service == null || packageName == null || packageName.isEmpty()) return out;
        try {
            List<android.graphics.Rect> rects =
                    AccessibilityRootSelector.getOverlayExclusionRects(service, packageName);
            if (rects != null) {
                for (android.graphics.Rect r : rects) {
                    if (r != null && !r.isEmpty()) {
                        out.add(new int[]{r.left, r.top, r.right, r.bottom});
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static volatile boolean sMayHavePersistedFailure = true;

    private static boolean sameOverlayRects(List<int[]> a, List<int[]> b) {
        int sa = a == null ? 0 : a.size();
        int sb = b == null ? 0 : b.size();
        if (sa != sb) return false;
        for (int i = 0; i < sa; i++) {
            int[] ra = a.get(i);
            int[] rb = b.get(i);
            if (!java.util.Arrays.equals(ra, rb)) return false;
        }
        return true;
    }

    private static int[] resolveScreenSize(AccessibilityService service) {
        try {
            if (service != null && service.getResources() != null
                    && service.getResources().getDisplayMetrics() != null) {
                android.util.DisplayMetrics dm = service.getResources().getDisplayMetrics();
                if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                    return new int[]{dm.widthPixels, dm.heightPixels};
                }
            }
        } catch (Throwable ignored) {
        }
        return new int[]{0, 0};
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private static void requestScreenshot(final AccessibilityService service,
                                          final ChannelRule channel,
                                          final String packageName,
                                          final String pageKey,
                                          final Callback callback,
                                          final long requestId,
                                          final List<int[]> overlayRects,
                                          final int screenW,
                                          final int screenH) {
        service.takeScreenshot(Display.DEFAULT_DISPLAY, EXECUTOR,
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
                        long started = SystemClock.elapsedRealtime();
                        Bitmap bitmap = null;
                        boolean finalized = false;
                        try {
                            HardwareBuffer buffer = null;
                            Bitmap wrapped = null;
                            try {
                                buffer = screenshot.getHardwareBuffer();
                                if (buffer == null) {
                                    Log.w(TAG, "截屏结果没有 HardwareBuffer");
                                    markFailureIfCurrent(requestId, pageKey);
                                    toastIfManual(service, pageKey, "截屏失败，请重试");
                                    finalized = true;
                                    notifyFailureAll(requestId, callback, "截屏结果没有 HardwareBuffer");
                                    return;
                                }
                                wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
                                if (wrapped != null) {
                                    bitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                                }
                            } finally {
                                if (wrapped != null) {
                                    try {
                                        wrapped.recycle();
                                    } catch (Throwable ignored) {
                                    }
                                }
                                if (buffer != null) {
                                    try {
                                        buffer.close();
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                            if (bitmap == null) {
                                Log.w(TAG, "截屏结果无法转换为 Bitmap");
                                markFailureIfCurrent(requestId, pageKey);
                                toastIfManual(service, pageKey, "截屏失败，请重试");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "截屏结果无法转换为 Bitmap");
                                return;
                            }

                            Context appContext = service.getApplicationContext();
                            List<int[]> currentOverlayRects = collectOverlayRects(service, packageName);
                            if (!sameOverlayRects(overlayRects, currentOverlayRects)) {
                                markSoftFailure(pageKey);
                                logIfEnabled(service, packageName, "OCR 截屏期间遮挡窗口发生变化，已中止");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "遮挡窗口变化已中止");
                                return;
                            }
                            OfflineScreenshotRecognizer.TextOutcome textOutcome =
                                    OfflineScreenshotRecognizer.extractTextBlocking(
                                            appContext, bitmap, currentOverlayRects, screenW, screenH);
                            if (!isCurrentInFlight(requestId)) {
                                // 请求已超时被新请求替换：丢弃过期结果，不污染新请求状态或 waiters。
                                return;
                            }
                            try {
                                com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOcrOverlay(
                                        appContext, packageName,
                                        textOutcome != null && textOutcome.overlayFiltered,
                                        textOutcome == null ? 0 : textOutcome.overlayFilteredOutLines);
                                if (textOutcome != null) {
                                    com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOverlayMethodDiff(
                                            appContext, packageName,
                                            textOutcome.overlayOverlapMore,
                                            textOutcome.overlayOverlapLess);
                                }
                            } catch (Throwable ignored) {
                            }
                            if (textOutcome == null || textOutcome.rawText == null
                                    || textOutcome.rawText.trim().isEmpty()) {
                                // 空结果不记 30s 失败退避：页面可能仍在渲染/节点保护刚生效，只保留 8s 同页冷却
                                markSoftFailure(pageKey);
                                try {
                                    com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOcrResult(
                                            appContext, packageName, false);
                                } catch (Throwable ignored) {
                                }
                                logIfEnabled(service, packageName, "OCR 兜底未提取到文字"
                                        + (textOutcome != null && textOutcome.error != null
                                        ? "：" + textOutcome.error : ""));
                                toastIfManual(service, pageKey, "截图未识别到文字");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "OCR 未提取到文字");
                                return;
                            }
                            logIfEnabled(service, packageName, "OCR 兜底取字完成：遮挡过滤="
                                    + (textOutcome.overlayFiltered ? "生效" : "未生效")
                                    + "，剔除行数=" + textOutcome.overlayFilteredOutLines
                                    + "，剩余字符=" + textOutcome.rawText.length());
                            String normalizedOcrText = com.example.budgetapp.recognition.RecognitionRulePack
                                    .normalizeOcrConfusables(textOutcome.rawText);
                            if (normalizedOcrText.length() > MAX_OCR_CHARS) {
                                markFailureIfCurrent(requestId, pageKey);
                                logIfEnabled(service, packageName, "OCR 兜底文本超出安全上限，已中止（len="
                                        + normalizedOcrText.length() + "）");
                                toastIfManual(service, pageKey, "页面内容过长，已中止识别");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "OCR 文本超出安全上限");
                                return;
                            }
                            List<String> rawLines = splitLines(normalizedOcrText);
                            if (SensitivePageGuard.detectSensitiveText(rawLines) != null) {
                                markFailureIfCurrent(requestId, pageKey);
                                logIfEnabled(service, packageName, "OCR 兜底命中敏感页，已中止");
                                toastIfManual(service, pageKey, "当前为敏感页面，已中止识别");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "OCR 命中敏感页");
                                return;
                            }
                            ParsedBill bill = parseOcrLinesWithContext(appContext, channel, rawLines);
                            if (bill == null || !bill.isValid()) {
                                markFailureIfCurrent(requestId, pageKey);
                                try {
                                    com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOcrResult(
                                            appContext, packageName, false);
                                } catch (Throwable ignored) {
                                }
                                logIfEnabled(service, packageName, "OCR 兜底未解析出有效账单（len="
                                        + textOutcome.rawText.length() + ", lines=" + rawLines.size() + "）");
                                toastIfManual(service, pageKey, "未识别出有效账单");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "OCR 未解析出有效账单");
                                return;
                            }
                            // 只认带有账单页证据（状态词/字段标签/账户词/互转）的 OCR 结果，
                            // 拒绝视频字幕、聊天内容里的零散数字。
                            if (!bill.hasBillEvidence()) {
                                markFailureIfCurrent(requestId, pageKey);
                                try {
                                    com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOcrResult(
                                            appContext, packageName, false);
                                } catch (Throwable ignored) {
                                }
                                logIfEnabled(service, packageName, "OCR 兜底结果缺少账单页特征，已忽略（amtIdx="
                                        + bill.amountLineIndex
                                        + " state=" + bill.matchedState + " stateIdx=" + bill.stateLineIndex
                                        + " strong=" + bill.strongFieldLabelCount
                                        + " bank=" + bill.bankDetailCoreLabelCount + "/" + bill.bankDetailLabelCount
                                        + " bankTitle=" + bill.bankDetailTitle
                                        + " label=" + bill.matchedLabel
                                        + " exp=" + bill.amountExplicit
                                        + " list=" + ParsedBill.isBillListPage(bill.rawText)
                                        + " noise=" + (channel != null && channel.hasNoiseKeyword(bill.rawText))
                                        + " len=" + textOutcome.rawText.length()
                                        + " lines=" + rawLines.size() + "）");
                                toastIfManual(service, pageKey, "当前页面未检测到账单特征");
                                finalized = true;
                                notifyFailureAll(requestId, callback, "OCR 结果缺少账单页特征");
                                return;
                            }
                            long elapsed = SystemClock.elapsedRealtime() - started;
                            try {
                                com.example.budgetapp.metrics.AutoTrackDiagnostics.recordOcrResult(
                                        appContext, packageName, true);
                            } catch (Throwable ignored) {
                            }
                            if (com.example.budgetapp.BuildConfig.DEBUG
                                    && com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(service)) {
                                Log.i(TAG, "OCR 兜底解析成功 engine=" + textOutcome.engineLabel
                                        + " elapsed=" + elapsed + "ms len=" + textOutcome.rawText.length());
                            }
                            String successMsg = "OCR 兜底解析成功 engine=" + textOutcome.engineLabel
                                    + " state=" + bill.matchedState
                                    + " label=" + bill.matchedFieldLabel
                                    + " elapsed=" + elapsed + "ms"
                                    + " len=" + textOutcome.rawText.length();
                            if (com.example.budgetapp.BuildConfig.DEBUG) {
                                String rawPreview = textOutcome.rawText.replace('\n', '|');
                                if (rawPreview.length() > 120) {
                                    rawPreview = rawPreview.substring(0, 120) + "...";
                                }
                                successMsg += " 预览：" + LogRedactor.redact(rawPreview);
                            }
                            logIfEnabled(service, packageName, successMsg);
                            finalized = true;
                            notifyResultAll(requestId, callback, bill, textOutcome.engineLabel, elapsed);
                        } catch (Throwable t) {
                            Log.w(TAG, "截屏 OCR 兜底处理失败", t);
                            markFailureIfCurrent(requestId, pageKey);
                            toastIfManual(service, pageKey, "截图识别失败，请重试");
                            finalized = true;
                            notifyFailureAll(requestId, callback, "OCR 处理异常");
                        } finally {
                            if (bitmap != null) {
                                try {
                                    bitmap.recycle();
                                } catch (Throwable ignored) {
                                }
                            }
                            if (!finalized) {
                                List<Callback> leftovers = releaseInFlightAndDrain(requestId);
                                notifyFailure(leftovers, "OCR 兜底已结束但未返回结果");
                            }
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        Log.w(TAG, "无障碍截屏失败 errorCode=" + errorCode);
                        if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                            // 系统截屏频控属于瞬时冷却，不误记 30s 页面失败退避。
                            markSoftFailure(pageKey);
                        } else {
                            // FLAG_SECURE 等截屏拒绝同样计入该页失败退避（30s），不能只走 8s 冷却反复重试。
                            markFailureIfCurrent(requestId, pageKey);
                        }
                        logIfEnabled(service, packageName, "OCR 兜底截屏失败 errorCode=" + errorCode);
                        notifyFailureAll(requestId, callback, "无障碍截屏失败 errorCode=" + errorCode);
                    }
                });
    }

    /** 纯函数：校验距离上一次任意无障碍截屏是否已满最小间隔。 */
    static boolean isScreenshotIntervalSatisfied(long nowElapsedMs, long lastElapsedMs, long minIntervalMs) {
        if (lastElapsedMs <= 0L || nowElapsedMs < lastElapsedMs) return true;
        return nowElapsedMs - lastElapsedMs >= minIntervalMs;
    }

    /** 供无感 AI 兜底等通道共享的无障碍截屏冷却占位，防止接连 takeScreenshot 撞上 errorCode=3。 */
    static boolean tryAcquireScreenshotSlot(long nowElapsedMs) {
        synchronized (LOCK) {
            if (!isScreenshotIntervalSatisfied(nowElapsedMs, sLastScreenshotAttemptElapsed, MIN_REQUEST_INTERVAL_MS)) {
                return false;
            }
            sLastScreenshotAttemptElapsed = nowElapsedMs;
            return true;
        }
    }

    /** 软失败：不记 30s 失败退避，仅依赖请求时写入的同页冷却（8s）。 */
    private static void markSoftFailure(String pageKey) {
        String k = pageKey == null ? "" : pageKey;
        Log.d(TAG, "OCR 兜底软失败（不记 30s 退避）：" + k);
    }

    private static void markFailure(String pageKey) {
        String k = pageKey == null ? "" : pageKey;
        long now = SystemClock.elapsedRealtime();
        synchronized (LOCK) {
            if (!k.isEmpty()) sFailureTimes.put(k, now);
        }
        Context app = sAppCtx;
        if (app != null) {
            sMayHavePersistedFailure = true;
            try {
                String hashedKey = hashPageKey(k);
                app.getSharedPreferences(PREF_OCR_FAIL, Context.MODE_PRIVATE).edit()
                        .putString(KEY_FAIL_PAGE, hashedKey)
                        .putLong(KEY_FAIL_WALL_MS, System.currentTimeMillis())
                        .apply();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String hashPageKey(String pageKey) {
        if (pageKey == null || pageKey.isEmpty()) return "";
        return TransactionFingerprintStore.sha256("ocr-fail-page|" + pageKey);
    }

    private static boolean persistedFailureActive(Context app, String key) {
        try {
            String hashedKey = hashPageKey(key);
            if (hashedKey.isEmpty()) return false;
            SharedPreferences sp = app.getSharedPreferences(PREF_OCR_FAIL, Context.MODE_PRIVATE);
            String saved = sp.getString(KEY_FAIL_PAGE, "");
            if (saved == null || saved.isEmpty()) {
                sMayHavePersistedFailure = false;
                return false;
            }
            long wall = sp.getLong(KEY_FAIL_WALL_MS, 0L);
            long delta = System.currentTimeMillis() - wall;
            if (delta < 0L || delta >= SAME_PAGE_FAILURE_BACKOFF_MS) {
                sMayHavePersistedFailure = false;
                return false;
            }
            return hashedKey.equals(saved);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isCurrentInFlight(long requestId) {
        synchronized (LOCK) {
            return sInFlight && sInFlightId == requestId;
        }
    }

    private static void markFailureIfCurrent(long requestId, String pageKey) {
        if (isCurrentInFlight(requestId)) {
            markFailure(pageKey);
        }
    }

    private static List<Callback> releaseInFlightAndDrain(long requestId) {
        synchronized (LOCK) {
            if (!sInFlight || sInFlightId != requestId) return null;
            sInFlight = false;
            sInFlightId = 0L;
            sInFlightSince = 0L;
            return drainWaitersLocked();
        }
    }

    /** 取出并清空被合并的等待回调；调用方须持有 LOCK。 */
    private static java.util.List<Callback> drainWaitersLocked() {
        if (sInFlightWaiters.isEmpty()) return null;
        java.util.List<Callback> waiters = new java.util.ArrayList<>(sInFlightWaiters);
        sInFlightWaiters.clear();
        return waiters;
    }

    /** 通知调用方本次 OCR 实际执行但未产出可用账单（供需要回退旧解析路径的调用方使用）。 */
    private static void notifyFailure(Callback callback, String reason) {
        if (callback == null) return;
        try {
            callback.onFailure(reason);
        } catch (Throwable t) {
            Log.w(TAG, "OCR 兜底失败回调异常", t);
        }
    }

    private static void notifyFailure(List<Callback> callbacks, String reason) {
        if (callbacks == null) return;
        for (Callback waiter : callbacks) {
            notifyFailure(waiter, reason);
        }
    }

    /** 先按代次释放状态并快照 waiters，再回调主请求与等待方，避免回调重入误伤状态。 */
    private static void notifyFailureAll(long requestId, Callback primary, String reason) {
        List<Callback> waiters = releaseInFlightAndDrain(requestId);
        notifyFailure(primary, reason);
        notifyFailure(waiters, reason);
    }

    /**
     * 先按代次释放状态并丢弃合并 waiters，再回调发起方。
     * 合并进来的等待方不重复消费成功结果，避免重复弹窗/记账。
     */
    private static void notifyResultAll(long requestId, Callback primary, ParsedBill bill,
                                        String engineLabel, long elapsedMs) {
        releaseInFlightAndDrain(requestId);
        if (primary != null) {
            try {
                primary.onResult(bill, engineLabel, elapsedMs);
            } catch (Throwable t) {
                Log.w(TAG, "OCR 兜底成功回调异常", t);
            }
        }
    }

    private static void logIfEnabled(Context context, String packageName, String message) {
        try {
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(context)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(
                        packageName == null ? "" : packageName, LogRedactor.redact(message));
            }
        } catch (Throwable ignored) {
        }
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        if (text == null) return lines;
        String[] parts = text.split("\\r?\\n");
        for (String part : parts) {
            if (part != null && !part.trim().isEmpty()) {
                lines.add(part);
            }
        }
        return lines;
    }

    /**
     * OCR 结果行 → 账单解析（无 Context 版本，供纯逻辑测试/无时间兜底场景）。
     *
     * <p>流程：原始 OCR 行 → {@link OcrLineCleaner#cleanLine} 清洗
     * → 拼接为文本并保留清洗后的行列表（用于标签→值配对）→ {@link ParsedBill.Parser} 解析。</p>
     */
    public static NormalizedTransaction parseOcrLinesNormalized(ChannelRule channel, List<String> rawLines) {
        return parseOcrLinesNormalizedWithContext(null, channel, rawLines, "", "OCR", System.currentTimeMillis());
    }

    public static NormalizedTransaction parseOcrLinesNormalizedWithContext(
            Context ctx, ChannelRule channel, List<String> rawLines,
            String sourcePackage, String sourceLabel, long capturedAtMillis) {
        ParsedBill bill = parseOcrLinesWithContext(ctx, channel, rawLines);
        if (bill == null || !bill.isValid()) return null;
        return NormalizedTransactionAdapter.fromParsedBill(
                bill, "OCR",
                sourcePackage == null ? "" : sourcePackage,
                sourceLabel == null ? "OCR" : sourceLabel,
                capturedAtMillis);
    }

    public static ParsedBill parseOcrLines(ChannelRule channel, List<String> rawLines) {
        return parseOcrLinesWithContext(null, channel, rawLines);
    }

    /**
     * OCR 结果行 → 账单解析（带 Context：启用 TimeExp 时间兜底与标签→值配对）。
     */
    public static ParsedBill parseOcrLinesWithContext(Context ctx, ChannelRule channel,
                                                       List<String> rawLines) {
        if (rawLines == null || rawLines.isEmpty()) {
            return new ParsedBill();
        }
        List<String> cleanedLines = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean douyinChannel = channel != null && channel.id != null
                && channel.id.toLowerCase(Locale.ROOT).startsWith("douyin");
        boolean douyinLivePage = douyinChannel && looksLikeDouyinLivePage(rawLines)
                && !looksLikeDouyinOrderPage(rawLines);
        if (douyinLivePage) {
            // 抖音直播间截屏：只过滤掉直播间画面，不把评论里的数字/价格当账单
            return new ParsedBill();
        }
        for (String line : rawLines) {
            if (line == null) continue;
            if (cleanedLines.size() >= MAX_OCR_LINES || sb.length() >= MAX_OCR_CHARS) break;
            String cleaned = OcrLineCleaner.cleanLine(line);
            if (cleaned.isEmpty()) continue;
            if (douyinChannel && isDouyinLiveUiLine(cleaned)) continue;
            // 订单号/流水号等长串噪点不进入账单解析，避免被当成金额或商户
            if (OcrLineCleaner.isNoiseId(cleaned)) continue;
            // 支付结果页营销活动/红包券广告行不进入账单解析，避免广告金额干扰主金额
            if (OcrLineCleaner.isPromoCouponLine(cleaned)) continue;
            int remain = MAX_OCR_CHARS - sb.length();
            if (remain <= 0) break;
            if (cleaned.length() > remain) cleaned = cleaned.substring(0, remain);
            cleanedLines.add(cleaned);
            if (sb.length() > 0) sb.append('\n');
            sb.append(cleaned);
        }
        if (sb.length() == 0) {
            return new ParsedBill();
        }
        String joined = sb.toString();
        if (ParsedBill.isBillListPage(joined)) {
            return new ParsedBill();
        }
        if (ctx != null) {
            return ParsedBill.Parser.parse(ctx, channel, joined, cleanedLines);
        }
        return ParsedBill.Parser.parse(channel, joined, cleanedLines);
    }

    // ================= 抖音截屏 OCR 专用规则 =================

    private static final String[] DOUYIN_ORDER_HINTS = {
            "订单支付成功", "支付成功", "付款成功", "交易成功", "实付款", "实付", "订单金额",
            "商品总价", "订单编号", "订单详情", "抖音商城", "确认收货", "待发货", "退款成功"
    };

    private static final String[] DOUYIN_LIVE_HINTS = {
            "说点什么", "在线观众", "连麦", "清屏", "加入粉丝团", "直播间", "点赞", "送礼",
            "小心心", "购物袋", "小黄车", "已售", "人正在看", "粉丝团", "关注主播"
    };

    private static final String[] DOUYIN_LIVE_UI_EXACT = {
            "发送", "礼物", "点赞", "分享", "收藏", "关注", "已关注", "购物车", "去购买",
            "立即购买", "查看商品", "商品详情", "抢购", "秒杀", "更多直播", "主播推荐"
    };

    private static boolean looksLikeDouyinOrderPage(List<String> rawLines) {
        if (rawLines == null) return false;
        for (String line : rawLines) {
            if (line == null) continue;
            for (String hint : DOUYIN_ORDER_HINTS) {
                if (line.contains(hint)) return true;
            }
        }
        return false;
    }

    private static boolean looksLikeDouyinLivePage(List<String> rawLines) {
        if (rawLines == null) return false;
        for (String line : rawLines) {
            if (line == null) continue;
            String clean = line.trim();
            if (clean.isEmpty()) continue;
            for (String hint : DOUYIN_LIVE_HINTS) {
                if (clean.contains(hint)) return true;
            }
        }
        return false;
    }

    private static boolean isDouyinLiveUiLine(String cleaned) {
        if (cleaned == null) return false;
        String line = cleaned.trim();
        if (line.isEmpty()) return false;
        for (String exact : DOUYIN_LIVE_UI_EXACT) {
            if (line.equals(exact)) return true;
        }
        return line.startsWith("说点什么") || line.startsWith("在线观众")
                || line.contains("加入粉丝团") || line.contains("人正在看")
                || line.startsWith("点赞 ") || line.startsWith("礼物 ")
                || line.matches("^\\d+(\\.\\d+)?[万wW]?\\s*点赞$")
                || line.matches("^\\d+(\\.\\d+)?[万wW]?\\s*人正在看$");
    }
}