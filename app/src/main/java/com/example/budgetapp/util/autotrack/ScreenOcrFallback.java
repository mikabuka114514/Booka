package com.example.budgetapp.util.autotrack;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.util.Log;
import android.view.Display;

import com.example.budgetapp.BuildConfig;
import com.example.budgetapp.ai.OfflineScreenshotRecognizer;
import com.example.budgetapp.pack.FeaturePackManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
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
 * 复用离线截图识别的取字链路（PaddleOCR 优先，ML Kit 兜底），再走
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

    /** 系统无障碍截屏调用间隔约 333ms；业务侧放宽到 600ms，避免短时间重复截屏。 */
    private static final long MIN_REQUEST_INTERVAL_MS = 600L;

    /** 同一页面（包名 + Activity）的兜底冷却，防止窗口内容频繁变化时反复 OCR。 */
    private static final long SAME_PAGE_COOLDOWN_MS = 5000L;

    private static final Object LOCK = new Object();
    private static boolean sInFlight = false;
    private static long sLastRequestTime = 0L;
    private static String sLastPageKey = "";
    private static long sLastPageTime = 0L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "auto-track-ocr");
            t.setDaemon(true);
            return t;
        }
    });

    private ScreenOcrFallback() {
    }

    /** OCR 结果回调。始终在后台线程调用，调用方需自行切回主线程。 */
    public interface Callback {
        void onResult(ParsedBill bill, String engineLabel, long elapsedMs);
    }

    /**
     * 判断节点文本是否不足（供调用方记录/门控使用）。
     */
    public static boolean needsFallback(String nodeText) {
        if (nodeText == null) return true;
        return nodeText.trim().length() < OCR_TRIGGER_MIN_TEXT_LENGTH;
    }

    /**
     * 当前构建/设备是否至少有可用的本地 OCR 引擎：
     * NPU 版 arm64 优先 PaddleOCR（按需组件包），否则要求已安装 ML Kit OCR 组件。
     */
    public static boolean isLocalOcrAvailable(Context context) {
        if (context == null) return false;
        try {
            Context app = context.getApplicationContext();
            if (BuildConfig.HAS_QNN_RUNTIME
                    && Build.SUPPORTED_ABIS.length > 0
                    && "arm64-v8a".equals(Build.SUPPORTED_ABIS[0])
                    && FeaturePackManager.isInstalled(app, FeaturePackManager.Pack.PADDLE)) {
                return true;
            }
            File lib = new File(
                    FeaturePackManager.getPackDir(app, FeaturePackManager.Pack.OCR),
                    "lib/arm64-v8a/libmlkit_google_ocr_pipeline.so");
            return lib.isFile() && lib.length() > 0;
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
        if (service == null || channel == null || callback == null) return false;
        if (!canCaptureScreen(service)) return false;
        if (!isLocalOcrAvailable(service)) return false;

        String key = pageKey == null ? "" : pageKey;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (sInFlight) {
                Log.d(TAG, "OCR 兜底已在进行中，合并本次请求");
                return true;
            }
            if (now - sLastRequestTime < MIN_REQUEST_INTERVAL_MS) {
                Log.d(TAG, "OCR 兜底节流中（间隔不足 " + MIN_REQUEST_INTERVAL_MS + "ms）");
                return true;
            }
            if (!key.isEmpty() && key.equals(sLastPageKey) && now - sLastPageTime < SAME_PAGE_COOLDOWN_MS) {
                Log.d(TAG, "OCR 兜底同页冷却中：" + key);
                return true;
            }
            sInFlight = true;
            sLastRequestTime = now;
            sLastPageKey = key;
            sLastPageTime = now;
        }

        try {
            requestScreenshot(service, channel, packageName, callback);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "发起无障碍截屏失败，跳过 OCR 兜底", t);
            synchronized (LOCK) {
                sInFlight = false;
            }
            return false;
        }
    }

    @TargetApi(Build.VERSION_CODES.R)
    private static void requestScreenshot(final AccessibilityService service,
                                          final ChannelRule channel,
                                          final String packageName,
                                          final Callback callback) {
        service.takeScreenshot(Display.DEFAULT_DISPLAY, EXECUTOR,
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
                        long started = System.currentTimeMillis();
                        Bitmap bitmap = null;
                        try {
                            HardwareBuffer buffer = null;
                            try {
                                buffer = screenshot.getHardwareBuffer();
                                if (buffer == null) {
                                    Log.w(TAG, "截屏结果没有 HardwareBuffer");
                                    return;
                                }
                                Bitmap wrapped = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
                                if (wrapped != null) {
                                    bitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                                }
                            } finally {
                                if (buffer != null) {
                                    try {
                                        buffer.close();
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                            if (bitmap == null) {
                                Log.w(TAG, "截屏结果无法转换为 Bitmap");
                                return;
                            }

                            Context appContext = service.getApplicationContext();
                            OfflineScreenshotRecognizer.TextOutcome textOutcome =
                                    OfflineScreenshotRecognizer.extractTextBlocking(appContext, bitmap);
                            if (textOutcome == null || textOutcome.rawText == null
                                    || textOutcome.rawText.trim().isEmpty()) {
                                logIfEnabled(service, packageName, "OCR 兜底未提取到文字"
                                        + (textOutcome != null && textOutcome.error != null
                                        ? "：" + textOutcome.error : ""));
                                return;
                            }
                            List<String> rawLines = splitLines(textOutcome.rawText);
                            ParsedBill bill = parseOcrLinesWithContext(appContext, channel, rawLines);
                            if (bill == null || !bill.isValid()) {
                                logIfEnabled(service, packageName, "OCR 兜底未解析出有效账单："
                                        + textOutcome.rawText.replace('\n', '|'));
                                return;
                            }
                            long elapsed = System.currentTimeMillis() - started;
                            Log.i(TAG, "OCR 兜底解析成功 engine=" + textOutcome.engineLabel
                                    + " amount=" + bill.amount + " elapsed=" + elapsed + "ms");
                            callback.onResult(bill, textOutcome.engineLabel, elapsed);
                        } catch (Throwable t) {
                            Log.w(TAG, "截屏 OCR 兜底处理失败", t);
                        } finally {
                            if (bitmap != null) {
                                try {
                                    bitmap.recycle();
                                } catch (Throwable ignored) {
                                }
                            }
                            releaseInFlight();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        Log.w(TAG, "无障碍截屏失败 errorCode=" + errorCode);
                        logIfEnabled(service, packageName, "OCR 兜底截屏失败 errorCode=" + errorCode);
                        releaseInFlight();
                    }
                });
    }

    private static void releaseInFlight() {
        synchronized (LOCK) {
            sInFlight = false;
        }
    }

    private static void logIfEnabled(Context context, String packageName, String message) {
        try {
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(context)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog(
                        packageName == null ? "" : packageName, message);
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
        for (String line : rawLines) {
            if (line == null) continue;
            String cleaned = OcrLineCleaner.cleanLine(line);
            if (cleaned.isEmpty()) continue;
            cleanedLines.add(cleaned);
            if (sb.length() > 0) sb.append('\n');
            sb.append(cleaned);
        }
        if (sb.length() == 0) {
            return new ParsedBill();
        }
        if (ctx != null) {
            return ParsedBill.Parser.parse(ctx, channel, sb.toString(), cleanedLines);
        }
        return ParsedBill.Parser.parse(channel, sb.toString(), cleanedLines);
    }
}