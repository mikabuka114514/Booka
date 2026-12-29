package com.example.budgetapp.xposed;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import io.github.libxposed.api.XposedModule;

/**
 * 超级小爱 (com.miui.voiceassist) Hook（libxposed API 102）：
 * 1) Hook VoiceService.triggerMemoryWithScreenshot()：当三指上滑且用户开启「强制走 AI 记账」时，
 *    动态扫描并 Hook 内部截屏处理器，若窗口期内未命中 BILL 卡片则转发截图给 BudgetApp 内置 AI 兜底。
 * 2) Hook InstructionAcceptJsModule.getPayload()：拦截 BILL 卡片 JSON，
 *    立即发兜底基础账单给 BudgetApp，并并行 bindService 拉起小米钱包抓取完整备注与二级分类，
 *    同时将卡片 deepLink 指向 BudgetApp（交互方式 A）。
 */
public final class VoiceAssistHook {
    private static final String TAG = "BudgetAppXposed[VA]";
    private static final String TARGET_JS_MODULE_CLASS =
            "com.xiaomi.voiceassistant.web.module.accept.InstructionAcceptJsModule";
    private static final String TARGET_VOICE_SERVICE_CLASS =
            "com.xiaomi.voiceassistant.VoiceService";
    private static final Uri CONFIG_URI =
            Uri.parse("content://" + XiaoAiHookConfig.CONFIG_PROVIDER_AUTHORITY);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService FALLBACK_EXECUTOR = Executors.newSingleThreadExecutor();
    // 给小爱云端 BILL 卡片留足返回时间，避免抢先误触发 AI 兜底导致双记账
    private static final long FALLBACK_TIMEOUT_MS = 6500L;
    private static final long SESSION_DEBOUNCE_MS = 1500L;
    private static final long FALLBACK_DISPATCH_COOLDOWN_MS = 8000L;

    // 三指上滑截屏兜底会话状态
    private static final Object SESSION_LOCK = new Object();
    private static final AtomicLong SESSION_SEQ = new AtomicLong(0L);
    private static volatile XposedModule sModule = null;
    private static volatile long activeSessionId = 0L;
    private static volatile long activeSessionStartMs = 0L;
    private static volatile long lastFallbackDispatchMs = 0L;
    private static volatile byte[] pendingScreenshotBytes = null;
    private static volatile boolean sessionBillMatched = false;
    private static volatile boolean sessionDispatched = false;
    private static volatile Runnable pendingTimeoutTask = null;
    private static volatile boolean screenshotHandlerHooked = false;

    private static final Map<String, Long> RECENT_BILLS = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > 50;
                }
            });

    private VoiceAssistHook() {}

    public static void init(XposedModule module, ClassLoader classLoader) {
        sModule = module;
        hookBillPayload(module, classLoader);
        hookMemoryScreenshotTrigger(module, classLoader);
    }

    private static void log(String message) {
        XposedModule m = sModule;
        if (m != null) {
            m.log(Log.INFO, TAG, message);
        }
    }

    private static Class<?> findClassIfExists(String className, ClassLoader classLoader) {
        try {
            return Class.forName(className, false, classLoader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Context currentApplication() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method m = at.getMethod("currentApplication");
            Object app = m.invoke(null);
            return app instanceof Application ? (Application) app : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Hook VoiceService.triggerMemoryWithScreenshot()：
     * 1) 标记三指上滑会话开始；
     * 2) 动态扫描并 Hook 内部 MemorySessionEffectHandler 的截屏方法，零延迟拿到干净 Bitmap；
     * 3) 若窗口期内未命中 BILL 卡片，将截图转发给 BudgetApp 内置 AI 兜底。
     */
    private static void hookMemoryScreenshotTrigger(XposedModule module, ClassLoader classLoader) {
        try {
            Class<?> voiceServiceCls = findClassIfExists(TARGET_VOICE_SERVICE_CLASS, classLoader);
            if (voiceServiceCls == null) {
                log("VoiceService not found");
                return;
            }
            int count = 0;
            for (Method m : voiceServiceCls.getDeclaredMethods()) {
                if (!"triggerMemoryWithScreenshot".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    try {
                        Context ctx = currentApplication();
                        if (ctx != null) {
                            Bundle cfg = queryLiveConfig(ctx);
                            if (cfg != null
                                    && cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, false)
                                    && !cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_REDIRECT_THREE_FINGER, false)
                                    && cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_FALLBACK_AI, false)) {
                                ensureScreenshotHandlerHooked(module, chain.getThisObject());

                                final long sid;
                                synchronized (SESSION_LOCK) {
                                    long now = System.currentTimeMillis();
                                    if (activeSessionId != 0L && (now - activeSessionStartMs) < SESSION_DEBOUNCE_MS) {
                                        log("debounced duplicate triggerMemoryWithScreenshot within " + (now - activeSessionStartMs) + "ms");
                                    } else {
                                        sid = SESSION_SEQ.incrementAndGet();
                                        activeSessionId = sid;
                                        activeSessionStartMs = now;
                                        pendingScreenshotBytes = null;
                                        sessionBillMatched = false;
                                        sessionDispatched = false;

                                        if (pendingTimeoutTask != null) {
                                            MAIN_HANDLER.removeCallbacks(pendingTimeoutTask);
                                        }
                                        Runnable timeoutTask = () -> {
                                            if (activeSessionId == sid && !sessionBillMatched && !sessionDispatched) {
                                                log("fallback timeout reached for session=" + sid);
                                                dispatchFallbackIfReady(ctx, sid);
                                            }
                                        };
                                        pendingTimeoutTask = timeoutTask;
                                        MAIN_HANDLER.postDelayed(timeoutTask, FALLBACK_TIMEOUT_MS);
                                        log("three-finger screenshot session started sid=" + sid);
                                    }
                                }
                            }
                        }
                    } catch (Throwable t) {
                        log("triggerMemoryWithScreenshot hook error: " + t);
                    }
                    return chain.proceed();
                });
                count++;
            }
            log("hooked VoiceService.triggerMemoryWithScreenshot (" + count + " overload(s))");
        } catch (Throwable t) {
            log("hookMemoryScreenshotTrigger failed: " + t);
        }
    }

    private static synchronized void ensureScreenshotHandlerHooked(XposedModule module, Object voiceService) {
        if (screenshotHandlerHooked || voiceService == null) return;
        try {
            Class<?> cls = voiceService.getClass();
            while (cls != null && cls != Object.class) {
                for (Field f : cls.getDeclaredFields()) {
                    f.setAccessible(true);
                    Object fieldVal = f.get(voiceService);
                    if (fieldVal == null) continue;
                    Class<?> fc = fieldVal.getClass();
                    if (hasMethodNamed(fc, "triggerMemoryWithScreenshot")) {
                        hookBitmapScreenshotMethods(module, fc);
                        screenshotHandlerHooked = true;
                        log("dynamically hooked screenshot handler class=" + fc.getName());
                        return;
                    }
                }
                cls = cls.getSuperclass();
            }
        } catch (Throwable t) {
            log("ensureScreenshotHandlerHooked error: " + t);
        }
    }

    private static boolean hasMethodNamed(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            if (name.equals(m.getName())) return true;
        }
        return false;
    }

    private static void hookBitmapScreenshotMethods(XposedModule module, Class<?> handlerClass) {
        for (Method m : handlerClass.getDeclaredMethods()) {
            if (m.getReturnType() != Bitmap.class) continue;
            module.hook(m).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    long now = System.currentTimeMillis();
                    if (activeSessionId == 0L || (now - activeSessionStartMs) > 10_000L || sessionBillMatched) {
                        return res;
                    }
                    if (!(res instanceof Bitmap)) return res;
                    Bitmap bmp = (Bitmap) res;
                    if (bmp.isRecycled() || bmp.getWidth() <= 0 || bmp.getHeight() <= 0) return res;

                    final long sid = activeSessionId;
                    byte[] jpeg = compressBitmapToJpeg(bmp);
                    if (jpeg != null && jpeg.length > 0 && activeSessionId == sid && !sessionBillMatched) {
                        pendingScreenshotBytes = jpeg;
                        log("captured screenshot bitmap for sid=" + sid + " bytes=" + jpeg.length);
                    }
                } catch (Throwable t) {
                    log("capture bitmap error: " + t);
                }
                return res;
            });
        }
    }

    private static byte[] compressBitmapToJpeg(Bitmap src) {
        try {
            int maxSide = 1200;
            Bitmap target = src;
            boolean created = false;
            if (src.getWidth() > maxSide || src.getHeight() > maxSide) {
                float ratio = Math.min((float) maxSide / src.getWidth(), (float) maxSide / src.getHeight());
                int w = Math.max(1, Math.round(src.getWidth() * ratio));
                int h = Math.max(1, Math.round(src.getHeight() * ratio));
                target = Bitmap.createScaledBitmap(src, w, h, true);
                created = (target != src);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            target.compress(Bitmap.CompressFormat.JPEG, 82, baos);
            if (created) {
                target.recycle();
            }
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void cancelFallbackSession() {
        synchronized (SESSION_LOCK) {
            sessionBillMatched = true;
            pendingScreenshotBytes = null;
            if (pendingTimeoutTask != null) {
                MAIN_HANDLER.removeCallbacks(pendingTimeoutTask);
                pendingTimeoutTask = null;
            }
        }
    }

    private static void dispatchFallbackIfReady(Context ctx, long sid) {
        final byte[] bytes;
        synchronized (SESSION_LOCK) {
            if (ctx == null || activeSessionId != sid || sessionBillMatched || sessionDispatched) return;
            long now = System.currentTimeMillis();
            if (now - lastFallbackDispatchMs < FALLBACK_DISPATCH_COOLDOWN_MS) {
                log("skip duplicate fallback dispatch within cooldown for sid=" + sid);
                sessionDispatched = true;
                pendingScreenshotBytes = null;
                return;
            }
            bytes = pendingScreenshotBytes;
            if (bytes == null || bytes.length == 0) {
                log("no screenshot bytes captured for sid=" + sid + ", skip fallback");
                return;
            }
            sessionDispatched = true;
            lastFallbackDispatchMs = now;
            pendingScreenshotBytes = null;
            if (pendingTimeoutTask != null) {
                MAIN_HANDLER.removeCallbacks(pendingTimeoutTask);
                pendingTimeoutTask = null;
            }
        }

        final Context appCtx = ctx.getApplicationContext();
        FALLBACK_EXECUTOR.execute(() -> {
            try {
                Bundle cfg = queryLiveConfig(appCtx);
                if (cfg == null
                        || !cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, false)
                        || !cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_FALLBACK_AI, false)) {
                    return;
                }
                Bundle req = new Bundle();
                req.putByteArray(XiaoAiHookConfig.EXTRA_SCREENSHOT_BYTES, bytes);
                Bundle saved = appCtx.getContentResolver().call(
                        CONFIG_URI,
                        XiaoAiHookConfig.CONFIG_METHOD_SAVE_SCREENSHOT,
                        null,
                        req
                );
                String path = saved != null ? saved.getString(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH, "") : "";
                if (TextUtils.isEmpty(path)) {
                    log("saveScreenshot via provider failed");
                    return;
                }
                Intent intent = new Intent(XiaoAiHookConfig.ACTION_XIAOAI_SCREENSHOT_FALLBACK);
                intent.setComponent(new ComponentName(
                        XiaoAiHookConfig.TARGET_BUDGET_PKG,
                        "com.example.budgetapp.xiaoai.XiaoAiBillReceiver"
                ));
                intent.putExtra(XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH, path);
                XiaoAiHookConfig.attachBroadcastToken(intent, cfg);
                intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                appCtx.sendBroadcast(intent);
                log("dispatched fallback screenshot to BudgetApp path=" + path);
            } catch (Throwable t) {
                log("dispatchFallbackIfReady error: " + t);
            }
        });
    }

    private static void hookBillPayload(XposedModule module, ClassLoader classLoader) {
        try {
            Class<?> targetCls = findClassIfExists(TARGET_JS_MODULE_CLASS, classLoader);
            if (targetCls == null) {
                log("target class not found: " + TARGET_JS_MODULE_CLASS);
                return;
            }

            int count = 0;
            for (Method m : targetCls.getDeclaredMethods()) {
                if (!"getPayload".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!(res instanceof String)) return res;
                        String payload = (String) res;
                        if (!payload.contains("\"BILL\"") || !payload.contains("\"bill_data\"")) {
                            return res;
                        }

                        // 命中原生小爱 BILL 卡片，立即取消兜底转发
                        cancelFallbackSession();

                        Context ctx = currentApplication();
                        if (ctx == null) {
                            log("currentApplication is null");
                            return res;
                        }

                        // 若配置读取失败或用户在设置页关闭了总开关，fail-closed 不修改 deepLink 也不转发
                        Bundle cfg = queryLiveConfig(ctx);
                        if (cfg == null || !cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, false)) {
                            return res;
                        }

                        JSONObject root = new JSONObject(payload);
                        if (!"BILL".equals(root.optString("param_type"))) {
                            return res;
                        }
                        JSONObject paramObj = root.optJSONObject("param");
                        if (paramObj == null) return res;
                        JSONObject billData = paramObj.optJSONObject("bill_data");
                        if (billData == null) return res;

                        String billId = billData.optString("bill_id", "");
                        String title = billData.optString("title", "");
                        String subTitle = billData.optString("sub_title", "");
                        String appName = billData.optString("app_name", "");
                        int fromApp = billData.optInt("from_app",
                                billData.optInt("fromApp",
                                        paramObj.optInt("from_app",
                                                paramObj.optInt("fromApp", 0))));

                        if (TextUtils.isEmpty(billId) && TextUtils.isEmpty(title)) return res;

                        // 将原生卡片的点击跳转改成 BudgetApp（交互方式 A）
                        String deepLink = "budgetapp://xiaoai/open?bill_id=" + Uri.encode(billId);
                        billData.put("deepLink", deepLink);
                        Object modifiedResult = root.toString();

                        // 防止同一张卡片多次 getPayload 重复分发
                        String dedupKey = !TextUtils.isEmpty(billId) ? billId : (title + "|" + subTitle);
                        long now = System.currentTimeMillis();
                        Long last = RECENT_BILLS.get(dedupKey);
                        if (last != null && (now - last) < 15_000L) {
                            return modifiedResult;
                        }
                        RECENT_BILLS.put(dedupKey, now);

                        log("intercepted BILL idLen=" + billId.length() + " hasTitle=" + !TextUtils.isEmpty(title));

                        // 1. 立即发送基础账单给 BudgetApp（毫秒级兜底）
                        Intent basicIntent = new Intent(XiaoAiHookConfig.ACTION_XIAOAI_BILL_BASIC);
                        basicIntent.setComponent(new ComponentName(
                                XiaoAiHookConfig.TARGET_BUDGET_PKG,
                                "com.example.budgetapp.xiaoai.XiaoAiBillReceiver"
                        ));
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_TITLE, title);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_SUB_TITLE, subTitle);
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_APP_NAME, appName);
                        if (fromApp > 0) {
                            basicIntent.putExtra("fromApp", fromApp);
                        }
                        basicIntent.putExtra(XiaoAiHookConfig.EXTRA_RAW_PAYLOAD, payload);
                        Bundle tokenCfg = cfg != null ? cfg : queryLiveConfig(ctx);
                        XiaoAiHookConfig.attachBroadcastToken(basicIntent, tokenCfg);
                        basicIntent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                        ctx.sendBroadcast(basicIntent);

                        // 2. 立即并行拉起/通知小米钱包进程拉取完整备注与二级分类
                        if (!TextUtils.isEmpty(billId)) {
                            long billTimeMs = parseSubTitleTime(subTitle);
                            Intent fetchIntent = new Intent(XiaoAiHookConfig.ACTION_WALLET_FETCH_BILL);
                            fetchIntent.setPackage(XiaoAiHookConfig.TARGET_WALLET_PKG);
                            fetchIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
                            fetchIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, billTimeMs);
                            XiaoAiHookConfig.attachBroadcastToken(fetchIntent, tokenCfg);
                            fetchIntent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                            ctx.sendBroadcast(fetchIntent);

                            wakeWalletServiceDirectly(ctx, billId, billTimeMs, tokenCfg);
                        }
                        return modifiedResult;
                    } catch (Throwable t) {
                        log("error in getPayload hook: " + t);
                        return res;
                    }
                });
                count++;
            }

            log("hooked InstructionAcceptJsModule.getPayload (" + count + " overload(s))");
        } catch (Throwable t) {
            log("init failed: " + t);
        }
    }

    private static Bundle queryLiveConfig(Context ctx) {
        try {
            return ctx.getContentResolver().call(
                    CONFIG_URI,
                    XiaoAiHookConfig.CONFIG_METHOD_GET,
                    null,
                    null
            );
        } catch (Throwable t) {
            log("queryLiveConfig failed: " + t.getMessage());
            return null;
        }
    }

    private static long parseSubTitleTime(String subTitle) {
        if (TextUtils.isEmpty(subTitle)) return 0L;
        String[] patterns = {"yyyy年M月d日 HH:mm", "yyyy-MM-dd HH:mm", "yyyy/MM/dd HH:mm"};
        for (String p : patterns) {
            try {
                java.util.Date d = new java.text.SimpleDateFormat(p, java.util.Locale.CHINA).parse(subTitle.trim());
                if (d != null) return d.getTime();
            } catch (Throwable ignored) {}
        }
        return 0L;
    }

    /**
     * 直接从超级小爱进程并行 bindService 拉起小米钱包，省掉等 BudgetApp 冷启动的 ~1s 串行延迟
     */
    private static void wakeWalletServiceDirectly(Context ctx, String billId, long billTimeMs, Bundle tokenCfg) {
        MAIN_HANDLER.post(() -> {
            try {
                Intent bindIntent = new Intent();
                bindIntent.setComponent(new ComponentName(
                        XiaoAiHookConfig.TARGET_WALLET_PKG,
                        "com.mipay.counter.MipayService"
                ));
                bindIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
                bindIntent.putExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, billTimeMs);
                XiaoAiHookConfig.attachBroadcastToken(bindIntent, tokenCfg);

                final ServiceConnection conn = new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder service) {}

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };

                boolean bound = ctx.bindService(bindIntent, conn, Context.BIND_AUTO_CREATE);
                if (bound) {
                    MAIN_HANDLER.postDelayed(() -> {
                        try {
                            ctx.unbindService(conn);
                        } catch (Throwable ignored) {}
                    }, 5000L);
                }
            } catch (Throwable t) {
                log("wakeWalletServiceDirectly failed: " + t);
            }
        });
    }
}
