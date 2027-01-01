package com.example.budgetapp.util.autotrack;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.RequiresApi;

import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.automation.AutoAccountingEngine;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.HapticUtils;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 无感记账 AI 兜底：仅在「页面节点为空」或「本地 OCR 兜底失败」时自动截屏并交给云端 AI 识别。
 *
 * <p>硬约束：</p>
 * <ul>
 *   <li>只做触发与震动反馈，不展示任何悬浮球/悬浮窗；未识别出账单时静默结束。</li>
 *   <li>结果统一走 {@link AutoAccountingEngine} 的实时确认链路，仍 100% 弹出确认窗，绝不静默入账。</li>
 *   <li>触发前调用方已完成敏感页校验；结果弹出前再次校验当前页未切换且非敏感页（fail-closed）。</li>
 * </ul>
 */
public final class SeamlessAiFallback {

    private static final String TAG = "SeamlessAiFallback";

    /** 同一页面两次 AI 兜底触发的最小间隔。 */
    public static final long SAME_PAGE_COOLDOWN_MS = 20_000L;
    /** 同页面 AI 兜底未识别出有效账单后的退避时长。 */
    public static final long EMPTY_RESULT_BACKOFF_MS = 60_000L;
    /** 同包名主链路刚弹出确认窗后，抑制无感 AI 兜底追触发的窗口。 */
    public static final long RECENT_CONFIRM_SUPPRESS_MS = 10_000L;
    /** 同包名不同页面类名（如 hidden_root 与 ocr_failed）连续触发 AI 兜底的最小间隔。 */
    public static final long PACKAGE_MIN_COOLDOWN_MS = 10_000L;
    private static final int MAX_TRACKED_PAGES = 12;
    private static final long IN_FLIGHT_TIMEOUT_MS = 25_000L;
    private static final int MAX_IMAGE_SIDE = 1280;
    private static final int JPEG_QUALITY = 65;

    private static final ExecutorService SCREENSHOT_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "seamless-ai-shot");
        t.setDaemon(true);
        return t;
    });

    private static final Object LOCK = new Object();
    private static boolean sInFlight = false;
    private static long sInFlightSince = 0L;
    private static final LinkedHashMap<String, Long> sPageTimes =
            new LinkedHashMap<String, Long>(MAX_TRACKED_PAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };
    private static final LinkedHashMap<String, Long> sPageCooldownUntil =
            new LinkedHashMap<String, Long>(MAX_TRACKED_PAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };
    private static final LinkedHashMap<String, Long> sRecentConfirmByPackage =
            new LinkedHashMap<String, Long>(MAX_TRACKED_PAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };
    private static final LinkedHashMap<String, Long> sRecentTriggerByPackage =
            new LinkedHashMap<String, Long>(MAX_TRACKED_PAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };

    private SeamlessAiFallback() {
    }

    /** 功能总开关（默认关闭）。 */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        return new com.example.budgetapp.util.AssistantConfig(context).isSeamlessAiFallbackEnabled();
    }

    /** AI 文本或视觉模型是否已配置可用。 */
    public static boolean isAiReady(Context context) {
        if (context == null) return false;
        try {
            AiConfig config = AiConfig.load(context);
            return config != null && config.enabled && config.isTextReady();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 纯函数：门控判断（便于单测）。 */
    static boolean shouldAttempt(boolean featureEnabled,
                                 boolean aiReady,
                                 boolean sensitiveClear,
                                 boolean inFlight,
                                 long nowElapsed,
                                 long lastAttemptElapsed,
                                 long cooldownMs) {
        if (!featureEnabled || !aiReady || !sensitiveClear || inFlight) return false;
        if (lastAttemptElapsed <= 0L) return true;
        if (nowElapsed < lastAttemptElapsed) return true;
        return nowElapsed - lastAttemptElapsed >= cooldownMs;
    }

    /** 记录某包名刚已命中并请求弹出确认窗，短窗内抑制无感 AI 兜底追触发。 */
    public static void notePackageConfirmed(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return;
        long now = SystemClock.elapsedRealtime();
        synchronized (LOCK) {
            sRecentConfirmByPackage.put(packageName.trim(), now);
        }
    }

    /** 纯函数：同包名刚命中确认窗或刚触发过无感 AI 兜底时抑制重复触发。 */
    static boolean shouldSuppressForPackage(long nowElapsed,
                                            long lastConfirmElapsed,
                                            long lastTriggerElapsed,
                                            long confirmWindowMs,
                                            long pkgCooldownMs) {
        if (lastConfirmElapsed > 0L && nowElapsed >= lastConfirmElapsed
                && nowElapsed - lastConfirmElapsed < confirmWindowMs) {
            return true;
        }
        return lastTriggerElapsed > 0L && nowElapsed >= lastTriggerElapsed
                && nowElapsed - lastTriggerElapsed < pkgCooldownMs;
    }

    static String normalizeKey(String packageName, String pageKey) {
        String pkg = packageName == null ? "" : packageName.trim();
        String page = pageKey == null ? "" : pageKey.trim();
        return pkg + "|" + page;
    }

    /**
     * 尝试触发一次无感 AI 兜底。
     *
     * @return true 表示已接管（已发起截屏或处于冷却中，调用方无需再走旧兜底）；false 表示不可用/未开启。
     */
    public static boolean trigger(final AccessibilityService service,
                                  final String packageName,
                                  final String appName,
                                  final String pageKey,
                                  final String triggerSource) {
        if (service == null || packageName == null || packageName.isEmpty()) return false;
        final Context app = service.getApplicationContext();
        if (com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(app)) return false;
        if (!isEnabled(app)) return false;
        if (!isAiReady(app)) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        if (!ScreenOcrFallback.canCaptureScreen(service)) return false;

        final String pkgKey = packageName.trim();
        final String key = normalizeKey(packageName, pageKey);
        final long now = SystemClock.elapsedRealtime();
        final long inFlightSince;
        synchronized (LOCK) {
            if (sInFlight && sInFlightSince > 0L && now - sInFlightSince >= IN_FLIGHT_TIMEOUT_MS) {
                sInFlight = false;
                sInFlightSince = 0L;
            }
            Long lastConfirm = sRecentConfirmByPackage.get(pkgKey);
            Long lastPkgTrigger = sRecentTriggerByPackage.get(pkgKey);
            if (shouldSuppressForPackage(now,
                    lastConfirm == null ? 0L : lastConfirm,
                    lastPkgTrigger == null ? 0L : lastPkgTrigger,
                    RECENT_CONFIRM_SUPPRESS_MS,
                    PACKAGE_MIN_COOLDOWN_MS)) {
                Log.d(TAG, "AI 兜底因同包名刚已确认或刚触发而跳过：" + pkgKey);
                return true;
            }
            Long cooldownUntil = sPageCooldownUntil.get(key);
            if (cooldownUntil != null && now < cooldownUntil) {
                Log.d(TAG, "AI 兜底空结果退避中：" + key);
                return true;
            }
            Long last = sPageTimes.get(key);
            if (!shouldAttempt(true, true, true, sInFlight, now,
                    last == null ? 0L : last, SAME_PAGE_COOLDOWN_MS)) {
                Log.d(TAG, "AI 兜底冷却或已有任务在途：" + key);
                return true;
            }
            if (!ScreenOcrFallback.tryAcquireScreenshotSlot(now)) {
                Log.d(TAG, "AI 兜底等待共享截屏冷却：" + key);
                return true;
            }
            sInFlight = true;
            sInFlightSince = now;
            sPageTimes.put(key, now);
            sRecentTriggerByPackage.put(pkgKey, now);
            inFlightSince = now;
        }
        performHaptic(app);
        logIfEnabled(app, packageName, "无感 AI 兜底触发（" + triggerSource + "）");

        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY,
                    SCREENSHOT_EXECUTOR,
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
                            byte[] bytes = null;
                            try {
                                bytes = encodeScreenshot(screenshot);
                            } catch (Throwable t) {
                                Log.w(TAG, "AI 兜底截屏编码失败", t);
                            }
                            releaseInFlight(inFlightSince);
                            if (bytes == null || bytes.length == 0) {
                                logIfEnabled(app, packageName, "无感 AI 兜底截屏失败，静默放弃");
                                return;
                            }
                            submitToEngine(service, app, packageName, appName, key, bytes, triggerSource);
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            releaseInFlight(inFlightSince);
                            logIfEnabled(app, packageName, "无感 AI 兜底截屏失败 errorCode=" + errorCode);
                        }
                    });
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "无感 AI 兜底发起截屏异常", t);
            releaseInFlight(inFlightSince);
            return false;
        }
    }

    private static void releaseInFlight(long since) {
        synchronized (LOCK) {
            if (sInFlight && sInFlightSince == since) {
                sInFlight = false;
                sInFlightSince = 0L;
            }
        }
    }

    /** 仅在 API 30+ 的 takeScreenshot 回调里调用（调用前已校验 Build.VERSION.SDK_INT >= R）。 */
    @RequiresApi(Build.VERSION_CODES.R)
    private static byte[] encodeScreenshot(AccessibilityService.ScreenshotResult screenshot) {
        if (screenshot == null) return null;
        HardwareBuffer buffer = null;
        Bitmap wrapped = null;
        Bitmap bitmap = null;
        try {
            buffer = screenshot.getHardwareBuffer();
            if (buffer == null) return null;
            wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
            if (wrapped == null) return null;
            bitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false);
            if (bitmap == null) return null;
            Bitmap scaled = scaleDown(bitmap);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) return null;
                return out.toByteArray();
            } finally {
                if (scaled != bitmap) {
                    try {
                        scaled.recycle();
                    } catch (Throwable ignored) {
                    }
                }
            }
        } finally {
            if (bitmap != null) {
                try {
                    bitmap.recycle();
                } catch (Throwable ignored) {
                }
            }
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
    }

    private static Bitmap scaleDown(Bitmap source) {
        int w = source.getWidth();
        int h = source.getHeight();
        int max = Math.max(w, h);
        if (max <= MAX_IMAGE_SIDE || max <= 0) return source;
        float ratio = (float) MAX_IMAGE_SIDE / (float) max;
        int nw = Math.max(1, Math.round(w * ratio));
        int nh = Math.max(1, Math.round(h * ratio));
        return Bitmap.createScaledBitmap(source, nw, nh, true);
    }

    private static void submitToEngine(final AccessibilityService service,
                                       final Context app,
                                       final String packageName,
                                       final String appName,
                                       final String pageKey,
                                       final byte[] imageBytes,
                                       final String triggerSource) {
        try {
            AutoAccountingEngine.Request req = new AutoAccountingEngine.Request();
            req.sourceKind = AutoAccountingEngine.SOURCE_ACCESSIBILITY;
            req.sourceName = "无感AI兜底·" + (triggerSource == null ? "" : triggerSource);
            req.packageName = packageName;
            req.appName = appName == null ? "" : appName;
            req.imageBytes = imageBytes;
            req.imageMime = "image/jpeg";
            req.allowAiClassification = true;
            req.skipLocalFallbackWhenAiEmpty = true;
            req.singleBillOnly = true;
            req.realtime = true;
            req.showNotification = false;
            req.receivedAt = System.currentTimeMillis();
            AutoAccountingEngine.processAsync(app, req, new AutoAccountingEngine.Callback() {
                @Override
                public void onFinished(List<AutoAccountingEngine.Result> results) {
                    final List<AutoTrackConfirmItem> items = new ArrayList<>();
                    boolean aiFailed = false;
                    String reason = "";
                    if (results != null) {
                        for (AutoAccountingEngine.Result r : results) {
                            if (r == null) continue;
                            if (r.confirmItem != null) {
                                items.add(r.confirmItem);
                            } else if ("FAILED".equals(r.action)) {
                                aiFailed = true;
                                if (r.reason != null && !r.reason.isEmpty()) reason = r.reason;
                            }
                        }
                    }
                    final boolean failed = aiFailed;
                    final String failReason = reason;
                    if (items.isEmpty()) {
                        synchronized (LOCK) {
                            sPageCooldownUntil.put(pageKey, SystemClock.elapsedRealtime() + EMPTY_RESULT_BACKOFF_MS);
                        }
                        // 未识别出有效账单：静默收起，不打扰用户
                        logIfEnabled(app, packageName,
                                "无感 AI 兜底未识别到有效账单，已静默结束"
                                        + (failed ? "（" + failReason + "）" : ""));
                        return;
                    }
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (!isPageStillCurrentAndSafe(service, packageName)) {
                            logIfEnabled(app, packageName, "无感 AI 兜底结果到达时页面已切换或已敏感，丢弃");
                            return;
                        }
                        for (AutoTrackConfirmItem item : items) {
                            try {
                                item.sourceText = item.sourceText == null ? "" : item.sourceText;
                                com.google.android.accessibility.selecttospeak.SelectToSpeakService
                                        .openConfirmPopup(app, item);
                            } catch (Throwable t) {
                                Log.w(TAG, "无感 AI 兜底弹确认窗失败", t);
                            }
                        }
                        logIfEnabled(app, packageName,
                                "无感 AI 兜底命中 " + items.size() + " 笔，已交确认窗（不静默入账）");
                    });
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "无感 AI 兜底提交引擎失败", t);
        }
    }

    /** 结果弹窗前再次确认当前前台页未切走且非敏感页（fail-closed）。 */
    private static boolean isPageStillCurrentAndSafe(AccessibilityService service, String packageName) {
        if (service == null) return false;
        AccessibilityNodeInfo root = null;
        try {
            root = service.getRootInActiveWindow();
            if (root == null) return false;
            SensitivePageGuard.Analysis analysis = SensitivePageGuard.analyzeSensitiveNode(root);
            if (analysis.verdict != SensitivePageGuard.Verdict.CLEAR) return false;
            CharSequence pkg = root.getPackageName();
            if (pkg == null) return false;
            String current = pkg.toString();
            String selfPkg = service.getPackageName();
            return packageName.equals(current) || (selfPkg != null && selfPkg.equals(current));
        } catch (Throwable t) {
            return false;
        } finally {
            if (root != null) {
                try {
                    root.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void performHaptic(Context context) {
        if (context == null) return;
        try {
            if (!HapticUtils.isEnabled(context)) return;
            Vibrator vib;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vib = vm == null ? null : vm.getDefaultVibrator();
            } else {
                vib = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vib == null || !vib.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(18L, 180));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void logIfEnabled(Context context, String packageName, String message) {
        try {
            if (AutoTrackLogManager.isLogEnabled(context)) {
                AutoTrackLogManager.addLog(packageName == null ? "" : packageName, LogRedactor.redact(message));
            }
        } catch (Throwable ignored) {
        }
    }
}
