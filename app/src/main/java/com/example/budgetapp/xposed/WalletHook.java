package com.example.budgetapp.xposed;

import android.annotation.SuppressLint;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import io.github.libxposed.api.XposedModule;

/**
 * 小米钱包 (com.mipay.wallet) Hook（libxposed API 102）：
 * 1) 优先直接获取钱包全局已鉴权 OkHttpClient 单例（h8.r.f().g()，内置 XiaomiAccountCookieJar 与 X-Mifi-Key 签名拦截器）
 * 2) 同时通过 OkHttpClient.newCall(Request) + Request.toString() 作为跨版本动态捕获兜底
 * 收到 bill_id 信号后在后台静默请求 account/v1/detail/pageQuery，
 * 提取包含准确 note 备注与二级分类的完整账单并转发给 BudgetApp。
 */
public final class WalletHook {
    private static final String TAG = "BudgetAppXposed[Wallet]";
    private static final String PAGE_QUERY_BASE =
            "https://api.jr.airstarfinance.net/account/v1/detail/pageQuery?categoryHierarchy=2&pageSize=15&maxTime=";
    private static final String KNOWN_CLIENT_HOLDER = "h8.r";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final ExecutorService AUTO_BK_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean RECEIVER_REGISTERED = new AtomicBoolean(false);
    private static final AtomicLong LAST_AUTO_POLL_TRIGGER_MS = new AtomicLong(0L);
    private static volatile XposedModule sModule = null;
    private static volatile Object sAuthedOkHttpClient = null;
    private static volatile Context sAppContext = null;
    private static final java.util.Map<String, Long> RECENT_FETCHES = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Long>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
                    return size() > 30;
                }
            });
    private static final java.util.Map<String, Long> FORWARDED_AUTO_IDS = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Long>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> eldest) {
                    return size() > 60;
                }
            });

    private WalletHook() {}

    /** 最近一次从预算 App 配置 Provider 读到的广播校验令牌（进程内缓存，缺失时重新查询）。 */
    private static volatile String sBroadcastToken = "";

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

    private static String queryBroadcastToken(Context ctx) {
        try {
            Bundle res = ctx.getContentResolver().call(
                    Uri.parse("content://" + XiaoAiHookConfig.CONFIG_PROVIDER_AUTHORITY),
                    XiaoAiHookConfig.CONFIG_METHOD_GET,
                    null,
                    null
            );
            String token = res != null ? res.getString(XiaoAiHookConfig.CONFIG_KEY_BROADCAST_TOKEN, "") : "";
            if (token != null && !token.isEmpty()) {
                sBroadcastToken = token;
                return token;
            }
        } catch (Throwable t) {
            log("query broadcast token failed: " + t);
        }
        return sBroadcastToken != null ? sBroadcastToken : "";
    }

    private static boolean isValidIncomingToken(Context ctx, String provided) {
        if (ctx == null || provided == null || provided.isEmpty()) return false;
        String expected = sBroadcastToken;
        if (expected == null || expected.isEmpty()) {
            expected = queryBroadcastToken(ctx);
        }
        if (expected == null || expected.isEmpty()) return false;
        return java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                provided.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static void init(XposedModule module, ClassLoader classLoader) {
        sModule = module;
        hookOkHttpClientCapture(module, classLoader);
        hookMipayServiceOnBind(module, classLoader);
        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            module.hook(onCreate).intercept(chain -> {
                Object res = chain.proceed();
                Object thisObj = chain.getThisObject();
                if (thisObj instanceof Application) {
                    Application app = (Application) thisObj;
                    sAppContext = app.getApplicationContext();
                    registerFetchReceiver(app, classLoader);
                }
                return res;
            });
            log("hooked Application.onCreate");
        } catch (Throwable t) {
            log("init failed: " + t);
        }
    }

    /**
     * Hook 导出的 MipayService.onBind(Intent)：
     * 当小米钱包不在后台运行时，BudgetApp 通过 bindService 静默拉起钱包并携带 bill_id，
     * 一步到位触发后台拉取，彻底解决钱包被杀后台收不到动态广播的问题。
     */
    private static void hookMipayServiceOnBind(XposedModule module, ClassLoader classLoader) {
        try {
            Class<?> serviceCls = findClassIfExists("com.mipay.counter.MipayService", classLoader);
            if (serviceCls == null) {
                log("MipayService class not found");
                return;
            }
            Method onBind = serviceCls.getDeclaredMethod("onBind", Intent.class);
            module.hook(onBind).intercept(chain -> {
                try {
                    List<Object> args = chain.getArgs();
                    if (!args.isEmpty() && args.get(0) instanceof Intent) {
                        Intent intent = (Intent) args.get(0);
                        String billId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
                        long billTimeMs = intent.getLongExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, 0L);
                        String token = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BROADCAST_TOKEN);
                        if (!TextUtils.isEmpty(billId) && chain.getThisObject() instanceof android.app.Service) {
                            Context ctx = ((android.app.Service) chain.getThisObject()).getApplicationContext();
                            sAppContext = ctx;
                            EXECUTOR.execute(() -> {
                                if (!isValidIncomingToken(ctx, token)) {
                                    log("rejected unauthenticated MipayService.onBind fetch");
                                    return;
                                }
                                log("MipayService.onBind woke wallet for billId=" + billId + " time=" + billTimeMs);
                                fetchAndForwardBill(ctx, classLoader, billId, billTimeMs);
                            });
                        }
                    }
                } catch (Throwable t) {
                    log("MipayService.onBind hook error: " + t);
                }
                return chain.proceed();
            });
            log("hooked MipayService.onBind successfully");
        } catch (Throwable t) {
            log("failed to hook MipayService.onBind: " + t);
        }
    }

    /**
     * 跨版本兜底：通过 Request.toString() 捕获访问 api.jr.airstarfinance.net 的 OkHttpClient 实例
     */
    private static void hookOkHttpClientCapture(XposedModule module, ClassLoader classLoader) {
        try {
            Class<?> okHttpClientCls = findClassIfExists("okhttp3.OkHttpClient", classLoader);
            if (okHttpClientCls == null) {
                log("okhttp3.OkHttpClient not found");
                return;
            }
            int count = 0;
            for (Method m : okHttpClientCls.getDeclaredMethods()) {
                if (!"newCall".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    try {
                        Object thisObj = chain.getThisObject();
                        List<Object> args = chain.getArgs();
                        if (thisObj != null && !args.isEmpty() && args.get(0) != null) {
                            String reqStr = args.get(0).toString();
                            if (reqStr != null && reqStr.contains("api.jr.airstarfinance.net")) {
                                if (sAuthedOkHttpClient != thisObj) {
                                    sAuthedOkHttpClient = thisObj;
                                    log("captured authenticated OkHttpClient via newCall");
                                }
                                if (reqStr.contains("account/v1/ai/records")
                                        || reqStr.contains("account/v1/detail/getAutoChargeResult")) {
                                    scheduleAutoBookkeepingPoll(classLoader, reqStr);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                    return chain.proceed();
                });
                count++;
            }
            log("hooked OkHttpClient.newCall (" + count + " overload(s))");
        } catch (Throwable t) {
            log("failed to hook OkHttpClient.newCall: " + t);
        }
    }

    /** API 33+ 分支已显式传入 RECEIVER_EXPORTED（接收来自本应用记账进程的带令牌广播），低版本分支无 flag 参数。 */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void registerFetchReceiver(Context appContext, ClassLoader classLoader) {
        if (!RECEIVER_REGISTERED.compareAndSet(false, true)) return;

        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || !XiaoAiHookConfig.ACTION_WALLET_FETCH_BILL.equals(intent.getAction())) {
                    return;
                }
                final String billId = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BILL_ID);
                final long billTimeMs = intent.getLongExtra(XiaoAiHookConfig.EXTRA_BILL_TIME, 0L);
                final String token = intent.getStringExtra(XiaoAiHookConfig.EXTRA_BROADCAST_TOKEN);
                if (TextUtils.isEmpty(billId)) return;

                EXECUTOR.execute(() -> {
                    if (!isValidIncomingToken(appContext, token)) {
                        log("rejected unauthenticated wallet fetch broadcast");
                        return;
                    }
                    log("received fetch request for billId=" + billId + " time=" + billTimeMs);
                    fetchAndForwardBill(appContext, classLoader, billId, billTimeMs);
                });
            }
        };

        IntentFilter filter = new IntentFilter(XiaoAiHookConfig.ACTION_WALLET_FETCH_BILL);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                appContext.registerReceiver(receiver, filter);
            }
            log("registered wallet fetch receiver successfully");
        } catch (Throwable t) {
            RECEIVER_REGISTERED.set(false);
            log("failed to register fetch receiver: " + t);
        }
    }

    private static void fetchAndForwardBill(Context appContext, ClassLoader classLoader, String billId, long billTimeMs) {
        long now = System.currentTimeMillis();
        Long last = RECENT_FETCHES.get(billId);
        if (last != null && (now - last) < 15_000L) {
            return;
        }
        RECENT_FETCHES.put(billId, now);

        long anchoredMaxTime = (billTimeMs > 0) ? (billTimeMs + 180_000L) : 0L;

        for (int attempt = 1; attempt <= 4; attempt++) {
            try {
                long queryMaxTime = (anchoredMaxTime > 0 && (attempt % 2 == 1)) ? anchoredMaxTime : 0L;
                String body = requestPageQueryJson(classLoader, queryMaxTime);
                if (!TextUtils.isEmpty(body)) {
                    JSONObject detail = findDetailById(body, billId);
                    if (detail != null) {
                        log("found full bill detail on attempt " + attempt
                                + " (maxTime=" + queryMaxTime + ") idLen=" + billId.length());
                        sendDetailToBudgetApp(appContext, billId, detail.toString(), false);
                        return;
                    } else {
                        log("attempt " + attempt + " (maxTime=" + queryMaxTime
                                + ") got response len=" + body.length()
                                + " but billId=" + billId + " not present yet");
                    }
                }
            } catch (Throwable t) {
                log("fetch attempt " + attempt + " failed: " + t);
            }

            if (attempt < 4) {
                try {
                    Thread.sleep(350L);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }
        log("billId=" + billId + " not found in pageQuery after retries");
    }

    private static Object resolveAuthedOkHttpClient(ClassLoader classLoader) {
        if (sAuthedOkHttpClient != null) {
            return sAuthedOkHttpClient;
        }
        try {
            Class<?> holderCls = findClassIfExists(KNOWN_CLIENT_HOLDER, classLoader);
            Class<?> okHttpCls = findClassIfExists("okhttp3.OkHttpClient", classLoader);
            if (holderCls != null && okHttpCls != null) {
                Object holderInstance = null;
                for (Method m : holderCls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 0
                            && holderCls.isAssignableFrom(m.getReturnType())) {
                        m.setAccessible(true);
                        holderInstance = m.invoke(null);
                        if (holderInstance != null) break;
                    }
                }
                if (holderInstance != null) {
                    for (Method m : holderCls.getDeclaredMethods()) {
                        if (!Modifier.isStatic(m.getModifiers())
                                && m.getParameterCount() == 0
                                && okHttpCls.isAssignableFrom(m.getReturnType())) {
                            m.setAccessible(true);
                            Object client = m.invoke(holderInstance);
                            if (client != null) {
                                sAuthedOkHttpClient = client;
                                log("resolved authenticated OkHttpClient from " + KNOWN_CLIENT_HOLDER);
                                return client;
                            }
                        }
                    }
                    for (Field f : holderCls.getDeclaredFields()) {
                        if (okHttpCls.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            Object client = f.get(holderInstance);
                            if (client != null) {
                                sAuthedOkHttpClient = client;
                                log("resolved authenticated OkHttpClient field from " + KNOWN_CLIENT_HOLDER);
                                return client;
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            log("resolveAuthedOkHttpClient from holder failed: " + t);
        }
        return null;
    }

    private static void scheduleAutoBookkeepingPoll(ClassLoader classLoader, String reqStr) {
        long now = System.currentTimeMillis();
        long prev = LAST_AUTO_POLL_TRIGGER_MS.get();
        if (now - prev < 3_000L) {
            return;
        }
        if (!LAST_AUTO_POLL_TRIGGER_MS.compareAndSet(prev, now)) {
            return;
        }

        final long triggerTimeMs = now;
        final String sourceApi = reqStr.contains("ai/records") ? "ai/records" : "getAutoChargeResult";
        AUTO_BK_EXECUTOR.execute(() -> {
            Context ctx = sAppContext;
            if (ctx == null) {
                log("[AutoBK] skip (" + sourceApi + "): appContext not ready");
                return;
            }
            if (!isAutoBookkeepingHijackEnabled(ctx)) {
                return;
            }
            log("[AutoBK] triggered by " + sourceApi + ", polling pageQuery...");

            final long[] delaysMs = {1500L, 2200L, 3000L, 4000L};
            for (int i = 0; i < delaysMs.length; i++) {
                try {
                    Thread.sleep(delaysMs[i]);
                } catch (InterruptedException ignored) {
                    return;
                }
                try {
                    String body = requestPageQueryJson(classLoader, 0L);
                    if (TextUtils.isEmpty(body)) continue;
                    List<JSONObject> freshList = findFreshAutoBookkeepingDetails(body, triggerTimeMs);
                    if (!freshList.isEmpty()) {
                        for (JSONObject detail : freshList) {
                            String billId = detail.optString("id", "");
                            if (TextUtils.isEmpty(billId)) continue;
                            FORWARDED_AUTO_IDS.put(billId, System.currentTimeMillis());
                            log("[AutoBK] forwarded idLen=" + billId.length());
                            sendDetailToBudgetApp(ctx, billId, detail.toString(), true);
                        }
                        return;
                    }
                } catch (Throwable t) {
                    log("[AutoBK] poll attempt " + (i + 1) + " failed: " + t);
                }
            }
            log("[AutoBK] no fresh bill found after retries (" + sourceApi + ")");
        });
    }

    private static boolean isAutoBookkeepingHijackEnabled(Context ctx) {
        try {
            Bundle res = ctx.getContentResolver().call(
                    Uri.parse("content://" + XiaoAiHookConfig.CONFIG_PROVIDER_AUTHORITY),
                    XiaoAiHookConfig.CONFIG_METHOD_GET,
                    null,
                    null
            );
            if (res == null) return false;
            sBroadcastToken = res.getString(XiaoAiHookConfig.CONFIG_KEY_BROADCAST_TOKEN, "");
            return res.getBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, false)
                    && res.getBoolean(XiaoAiHookConfig.CONFIG_KEY_AUTO_BOOKKEEPING, false);
        } catch (Throwable t) {
            log("[AutoBK] query config failed: " + t);
            return false;
        }
    }

    private static List<JSONObject> findFreshAutoBookkeepingDetails(String responseBody, long triggerTimeMs) {
        List<JSONObject> result = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(responseBody);
            JSONObject value = root.optJSONObject("value");
            if (value == null) return result;
            JSONArray dayList = value.optJSONArray("list");
            if (dayList == null) return result;

            long minCreateTime = triggerTimeMs - 20_000L;
            for (int i = 0; i < dayList.length(); i++) {
                JSONObject day = dayList.optJSONObject(i);
                if (day == null) continue;
                JSONArray details = day.optJSONArray("details");
                if (details == null) continue;
                for (int j = 0; j < details.length(); j++) {
                    JSONObject detail = details.optJSONObject(j);
                    if (detail == null) continue;
                    String idStr = detail.optString("id", "");
                    if (TextUtils.isEmpty(idStr)) continue;
                    if (RECENT_FETCHES.containsKey(idStr) || FORWARDED_AUTO_IDS.containsKey(idStr)) {
                        continue;
                    }
                    long createTime = detail.optLong("createTime", 0L);
                    if (createTime >= minCreateTime) {
                        result.add(detail);
                    }
                }
            }
        } catch (Throwable t) {
            log("[AutoBK] parse pageQuery error: " + t);
        }
        return result;
    }

    private static String requestPageQueryJson(ClassLoader classLoader, long maxTime) throws Exception {
        return requestUrlJson(classLoader, PAGE_QUERY_BASE + maxTime);
    }

    private static String requestUrlJson(ClassLoader classLoader, String url) throws Exception {
        Object okHttpClient = resolveAuthedOkHttpClient(classLoader);
        if (okHttpClient == null) {
            throw new IllegalStateException("Authenticated OkHttpClient not ready yet");
        }

        Class<?> reqBuilderCls = Class.forName("okhttp3.Request$Builder", false, classLoader);
        Object builder = reqBuilderCls.getDeclaredConstructor().newInstance();
        reqBuilderCls.getMethod("url", String.class).invoke(builder, url);
        Object request = reqBuilderCls.getMethod("build").invoke(builder);

        Class<?> requestCls = Class.forName("okhttp3.Request", false, classLoader);
        Object call = okHttpClient.getClass().getMethod("newCall", requestCls).invoke(okHttpClient, request);
        Object response = call.getClass().getMethod("execute").invoke(call);
        if (response == null) return null;

        try {
            Object bodyObj = response.getClass().getMethod("body").invoke(response);
            if (bodyObj == null) return null;
            Object bodyStr = bodyObj.getClass().getMethod("string").invoke(bodyObj);
            return bodyStr instanceof String ? (String) bodyStr : null;
        } finally {
            try {
                Method closeMethod = response.getClass().getMethod("close");
                closeMethod.invoke(response);
            } catch (Throwable ignored) {}
        }
    }

    private static JSONObject findDetailById(String responseBody, String targetBillId) {
        try {
            JSONObject root = new JSONObject(responseBody);
            JSONObject value = root.optJSONObject("value");
            if (value == null) return null;
            JSONArray dayList = value.optJSONArray("list");
            if (dayList == null) return null;

            for (int i = 0; i < dayList.length(); i++) {
                JSONObject day = dayList.optJSONObject(i);
                if (day == null) continue;
                JSONArray details = day.optJSONArray("details");
                if (details == null) continue;
                for (int j = 0; j < details.length(); j++) {
                    JSONObject detail = details.optJSONObject(j);
                    if (detail == null) continue;
                    String idStr = detail.optString("id", "");
                    if (targetBillId.equals(idStr)) {
                        return detail;
                    }
                }
            }
        } catch (Throwable t) {
            log("parse pageQuery json error: " + t.getClass().getSimpleName() + " bodyLen=" + responseBody.length());
        }
        return null;
    }

    private static void sendDetailToBudgetApp(Context context, String billId, String detailJson, boolean fromAutoBookkeeping) {
        Intent intent = new Intent(XiaoAiHookConfig.ACTION_XIAOAI_BILL_DETAIL);
        intent.setComponent(new ComponentName(
                XiaoAiHookConfig.TARGET_BUDGET_PKG,
                "com.example.budgetapp.xiaoai.XiaoAiBillReceiver"
        ));
        intent.putExtra(XiaoAiHookConfig.EXTRA_BILL_ID, billId);
        intent.putExtra(XiaoAiHookConfig.EXTRA_DETAIL_JSON, detailJson);
        if (fromAutoBookkeeping) {
            intent.putExtra(XiaoAiHookConfig.EXTRA_SOURCE_AUTO_BOOKKEEPING, true);
        }
        String token = sBroadcastToken;
        if (token == null || token.isEmpty()) {
            token = queryBroadcastToken(context);
        }
        if (token != null && !token.isEmpty()) {
            intent.putExtra(XiaoAiHookConfig.EXTRA_BROADCAST_TOKEN, token);
        }
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        context.sendBroadcast(intent);
    }
}
