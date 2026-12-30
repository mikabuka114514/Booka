package com.example.budgetapp.xposed;

import android.app.Application;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import com.example.budgetapp.xiaoai.GleanerBillParser;
import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedModule;

/**
 * ColorOS 智慧数据感知 (com.oplus.gleanerservice) Hook（libxposed API 102）：
 *
 * <p>在官方各层判重（避免「重复记账，不入账」吞单）<b>之前</b>截获原始账单字段并转发给布卡记账，
 * 由布卡自己的 {@code ConfirmDedupPolicy} 与 {@code TransactionFingerprintStore} 独立判重：</p>
 * <ul>
 *   <li>{@code CompletePageSnapshotHandler}（{@code parse.payment.c.b(ComponentName, j)}）</li>
 *   <li>{@code PreludeInfoHandler.p(Context, AutoFlashNotes, Map)}</li>
 *   <li>{@code BillCacheManager}（{@code parse.payment.utils.b.a(String, Map)}）</li>
 *   <li>{@code BillDeduplicationHelper}（{@code l(Map)} 通知 / {@code m(String, Map)} 页面）</li>
 * </ul>
 * <p>同时保留 {@code AiMemoryRepo.k} 观察钩子（前置 Hook 命中安装后仅打 {@code isBill}/长度诊断日志，
 * 不重复转发；若未来版本上述类全部失效则自动回退为转发通道）。</p>
 *
 * <p>仅转发结构化字段，不修改宿主返回值，接收侧强制走实时确认弹窗，绝不静默落库。</p>
 */
public final class GleanerHook {
    private static final String TAG = "BudgetAppXposed[Gleaner]";
    private static final String TARGET_SNAPSHOT_HANDLER_CLASS =
            "com.oplus.gleanerservice.feature.flashnotes.autonotes.parse.payment.c";
    private static final String TARGET_SNAPSHOT_CLASS =
            "com.oplus.gleanerservice.feature.flashnotes.autonotes.parse.payment.j";
    private static final String TARGET_PRELUDE_HANDLER_CLASS =
            "com.oplus.gleanerservice.feature.flashnotes.autonotes.parse.payment.PreludeInfoHandler";
    private static final String TARGET_BILL_CACHE_CLASS =
            "com.oplus.gleanerservice.feature.flashnotes.autonotes.parse.payment.utils.b";
    private static final String TARGET_DEDUP_CLASS =
            "com.oplus.gleanerservice.feature.flashnotes.autonotes.parse.payment.BillDeduplicationHelper";
    private static final String TARGET_REPO_CLASS =
            "com.oplus.gleanerservice.feature.flashnotes.infrastructure.persist.AiMemoryRepo";
    private static final Uri CONFIG_URI =
            Uri.parse("content://" + XiaoAiHookConfig.CONFIG_PROVIDER_AUTHORITY);
    private static final long DEDUP_WINDOW_MS = 15_000L;

    private static volatile XposedModule sModule = null;
    private static final Map<String, Long> RECENT_HASHES = Collections.synchronizedMap(
            new LinkedHashMap<String, Long>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > 40;
                }
            });

    private GleanerHook() {}

    public static void init(XposedModule module, ClassLoader classLoader) {
        sModule = module;
        int snapshotCount = hookCompleteSnapshotHandler(module, classLoader);
        int preludeCount = hookPreludeInfoHandler(module, classLoader);
        int cacheCount = hookBillCacheManager(module, classLoader);
        int dedupCount = hookBeforeDeduplication(module, classLoader);
        int totalPreDedup = snapshotCount + preludeCount + cacheCount + dedupCount;
        log("pre-dedup hooks total=" + totalPreDedup
                + " (snapshot=" + snapshotCount
                + ", prelude=" + preludeCount
                + ", cache=" + cacheCount
                + ", dedup=" + dedupCount + ")");
        // 始终挂载 AiMemoryRepo.k：有前置 Hook 时仅作只读观察日志，全部失效时自动回退为转发通道
        hookAiMemoryRepo(module, classLoader, totalPreDedup == 0);
    }

    private static void log(String message) {
        XposedModule m = sModule;
        if (m != null) {
            m.log(Log.INFO, TAG, message);
        }
    }

    /**
     * Hook CompletePageSnapshotHandler（parse.payment.c.b(ComponentName, j)）：
     * 在 l.c(l) 判「repeat collect」提前 return 之前截取 snapshot.a() Map。
     */
    private static int hookCompleteSnapshotHandler(XposedModule module, ClassLoader classLoader) {
        int count = 0;
        try {
            Class<?> handlerCls = Class.forName(TARGET_SNAPSHOT_HANDLER_CLASS, false, classLoader);
            for (Method m : handlerCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length != 2
                        || params[0] != ComponentName.class
                        || !TARGET_SNAPSHOT_CLASS.equals(params[1].getName())) {
                    continue;
                }
                if (!"b".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    try {
                        List<Object> args = chain.getArgs();
                        if (args.size() >= 2 && args.get(0) instanceof ComponentName && args.get(1) != null) {
                            ComponentName target = (ComponentName) args.get(0);
                            Object rawMap = invokeNoArg(args.get(1), "a");
                            if (rawMap instanceof Map) {
                                handleRawBillMap(target.getPackageName(), (Map<?, ?>) rawMap, "snapshot");
                            }
                        }
                    } catch (Throwable t) {
                        log("snapshot hook error: " + t.getClass().getSimpleName());
                    }
                    return chain.proceed();
                });
                count++;
            }
            log("hooked CompletePageSnapshotHandler.b (" + count + " method(s))");
        } catch (Throwable t) {
            log("hookCompleteSnapshotHandler failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        return count;
    }

    /**
     * Hook PreludeInfoHandler.p(Context, AutoFlashNotes, Map)：
     * 在 lastDataMap 判重与 BillCacheManager 判重之前截取原始账单 Map。
     */
    private static int hookPreludeInfoHandler(XposedModule module, ClassLoader classLoader) {
        int count = 0;
        try {
            Class<?> handlerCls = Class.forName(TARGET_PRELUDE_HANDLER_CLASS, false, classLoader);
            for (Method m : handlerCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length != 3
                        || !Context.class.isAssignableFrom(params[0])
                        || !params[1].getName().endsWith("AutoFlashNotes")
                        || !Map.class.isAssignableFrom(params[2])) {
                    continue;
                }
                module.hook(m).intercept(chain -> {
                    try {
                        List<Object> args = chain.getArgs();
                        if (args.size() >= 3 && args.get(2) instanceof Map) {
                            Object pkgObj = args.get(1) != null ? invokeNoArg(args.get(1), "getPackageName") : null;
                            String pkg = pkgObj instanceof String ? (String) pkgObj : "";
                            handleRawBillMap(pkg, (Map<?, ?>) args.get(2), "prelude");
                        }
                    } catch (Throwable t) {
                        log("prelude hook error: " + t.getClass().getSimpleName());
                    }
                    return chain.proceed();
                });
                count++;
            }
            log("hooked PreludeInfoHandler.p (" + count + " method(s))");
        } catch (Throwable t) {
            log("hookPreludeInfoHandler failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        return count;
    }

    /**
     * Hook BillCacheManager（parse.payment.utils.b.a(String, Map)）：
     * 在按 pageId 或跨包同价判「repeat collect」之前截取原始账单 Map。
     */
    private static int hookBillCacheManager(XposedModule module, ClassLoader classLoader) {
        int count = 0;
        try {
            Class<?> cacheCls = Class.forName(TARGET_BILL_CACHE_CLASS, false, classLoader);
            for (Method m : cacheCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length != 2
                        || params[0] != String.class
                        || !Map.class.isAssignableFrom(params[1])) {
                    continue;
                }
                if (!"a".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    try {
                        List<Object> args = chain.getArgs();
                        if (args.size() >= 2 && args.get(1) instanceof Map) {
                            String pkg = args.get(0) instanceof String ? (String) args.get(0) : "";
                            handleRawBillMap(pkg, (Map<?, ?>) args.get(1), "cache");
                        }
                    } catch (Throwable t) {
                        log("cache hook error: " + t.getClass().getSimpleName());
                    }
                    return chain.proceed();
                });
                count++;
            }
            log("hooked BillCacheManager.a (" + count + " method(s))");
        } catch (Throwable t) {
            log("hookBillCacheManager failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        return count;
    }

    /**
     * Hook BillDeduplicationHelper.l(Map)（通知）与 m(String, Map)（页面/WebView/OCR）：
     * 按方法签名匹配，在 chain.proceed() 执行判重之前转发给布卡记账，避免官方重复提示吞掉账单。
     */
    private static int hookBeforeDeduplication(XposedModule module, ClassLoader classLoader) {
        int count = 0;
        try {
            Class<?> dedupCls = Class.forName(TARGET_DEDUP_CLASS, false, classLoader);
            for (Method m : dedupCls.getDeclaredMethods()) {
                if (m.getReturnType() != boolean.class) continue;
                Class<?>[] params = m.getParameterTypes();
                boolean isNotifyCheck = params.length == 1 && Map.class.isAssignableFrom(params[0]);
                boolean isPageCheck = params.length == 2
                        && params[0] == String.class
                        && Map.class.isAssignableFrom(params[1]);
                if (!isNotifyCheck && !isPageCheck) continue;

                final boolean notifyPath = isNotifyCheck;
                module.hook(m).intercept(chain -> {
                    try {
                        List<Object> args = chain.getArgs();
                        if (notifyPath && !args.isEmpty() && args.get(0) instanceof Map) {
                            handleRawBillMap("", (Map<?, ?>) args.get(0), "notification");
                        } else if (!notifyPath && args.size() >= 2 && args.get(1) instanceof Map) {
                            String pkg = args.get(0) instanceof String ? (String) args.get(0) : "";
                            handleRawBillMap(pkg, (Map<?, ?>) args.get(1), "payment");
                        }
                    } catch (Throwable t) {
                        log("pre-dedup hook error: " + t.getClass().getSimpleName());
                    }
                    // 原样放行宿主自身判重逻辑与 UI 提示，不篡改返回值
                    return chain.proceed();
                });
                count++;
            }
            log("hooked BillDeduplicationHelper pre-dedup (" + count + " method(s))");
        } catch (Throwable t) {
            log("hookBeforeDeduplication failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        return count;
    }

    private static void handleRawBillMap(String argPkg, Map<?, ?> rawMap, String sourceTag) {
        if (rawMap == null || rawMap.isEmpty()) return;

        String pkg = firstNonEmpty(argPkg, mapStr(rawMap, "packageName"));
        String price = mapStr(rawMap, "price");
        String txType = mapStr(rawMap, "transactionType");
        String recipient = mapStr(rawMap, "recipient");
        String status = mapStr(rawMap, "paymentStatus");
        String method = mapStr(rawMap, "paymentMethod");
        String refundMethod = mapStr(rawMap, "refundMethod");
        String payTime = mapStr(rawMap, "paymentTime");
        String product = firstNonEmpty(mapStr(rawMap, "productName"), mapStr(rawMap, "productDescription"));
        String paymentSource = mapStr(rawMap, "paymentSource");
        String remark = firstNonEmpty(mapStr(rawMap, "remark"), mapStr(rawMap, "transRemark"));
        String category = mapStr(rawMap, "category");
        String orderNumber = mapStr(rawMap, "orderNumber");
        String groupKey = mapStr(rawMap, "groupCollectionKey");
        String pageId = mapStr(rawMap, "pageId");

        boolean hasAmount = !price.isEmpty();
        log("pre-dedup hit src=" + sourceTag + " hasPrice=" + hasAmount + " keys=" + rawMap.size());
        if (!hasAmount) return;

        long now = System.currentTimeMillis();
        // 仅合并同一笔账单在多个前置节点或极短轮询期内的重复调用（去掉 sourceTag，避免 prelude/cache/payment 连发三次）
        String shortDedupKey = !pageId.isEmpty()
                ? (pkg + "|" + pageId + "|" + price + "|" + txType)
                : sha256Short(pkg + "|" + price + "|" + txType + "|" + recipient + "|" + payTime + "|" + orderNumber);

        JSONObject billObj = new JSONObject();
        JSONObject sceneObj = new JSONObject();
        JSONObject indexObj = new JSONObject();
        try {
            boolean isIncome = "income".equalsIgnoreCase(txType)
                    || status.contains("退款成功")
                    || status.contains("已退款")
                    || status.contains("已全额退款")
                    || status.contains("收款成功")
                    || status.contains("已收款")
                    || status.contains("到账成功");
            billObj.put("amount", price);
            if (isIncome) {
                billObj.put("incomePrice", price);
                if (status.contains("退款")) {
                    billObj.put("backPrice", price);
                }
            } else {
                billObj.put("payPrice", price);
            }
            putIfNotEmpty(billObj, "merchantName", recipient);
            putIfNotEmpty(billObj, "productName", product);
            putIfNotEmpty(billObj, "paymentMethod", !method.isEmpty() ? method : refundMethod);
            putIfNotEmpty(billObj, "paymentSource", paymentSource);
            putIfNotEmpty(billObj, "transactionStatus", status);
            putIfNotEmpty(billObj, "transactionTime", payTime);
            putIfNotEmpty(billObj, "transactionType", txType);
            putIfNotEmpty(billObj, "category", category);
            putIfNotEmpty(billObj, "remarks", remark);
            putIfNotEmpty(billObj, "groupCollectionKey", firstNonEmpty(groupKey, orderNumber));
            putIfNotEmpty(billObj, "orderNumber", orderNumber);

            sceneObj.put("price", price);
            putIfNotEmpty(sceneObj, "recipient", recipient);
            putIfNotEmpty(sceneObj, "paymentStatus", status);
            putIfNotEmpty(sceneObj, "paymentChannel", paymentSource);
            putIfNotEmpty(sceneObj, "paymentTime", payTime);
            putIfNotEmpty(sceneObj, "orderNumber", orderNumber);

            JSONArray entities = new JSONArray();
            entities.put(billObj);
            putIfNotEmpty(indexObj, "packageName", pkg);
            String appName = GleanerBillParser.packageToDisplayName(pkg);
            putIfNotEmpty(indexObj, "appName", appName);
            indexObj.put("collectTimestamp", String.valueOf(now));
            indexObj.put("dataEntity", entities.toString());
        } catch (Throwable t) {
            log("build bill json error: " + t.getClass().getSimpleName());
            return;
        }

        forwardPayload(indexObj.toString(), sceneObj.toString(), shortDedupKey, "pre-dedup:" + sourceTag);
    }

    private static void hookAiMemoryRepo(XposedModule module, ClassLoader classLoader, boolean forwardEnabled) {
        try {
            Class<?> repoCls = Class.forName(TARGET_REPO_CLASS, false, classLoader);
            int count = 0;
            for (Method m : repoCls.getDeclaredMethods()) {
                if (m.getReturnType() != ContentValues.class) continue;
                Class<?>[] params = m.getParameterTypes();
                boolean matchesPayloadBuilder = params.length == 3
                        && params[1] == boolean.class
                        && params[2] == boolean.class;
                if (!matchesPayloadBuilder && !"k".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (res instanceof ContentValues) {
                            handleContentValues((ContentValues) res, forwardEnabled);
                        }
                    } catch (Throwable t) {
                        log("handleContentValues error: " + t.getClass().getSimpleName());
                    }
                    return res;
                });
                count++;
            }
            log("hooked AiMemoryRepo ContentValues builder (" + count + " method(s), mode="
                    + (forwardEnabled ? "fallback-forward" : "observe-only") + ")");
        } catch (Throwable t) {
            log("hookAiMemoryRepo failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static void handleContentValues(ContentValues values, boolean forwardEnabled) {
        String indexData = values.getAsString("indexData");
        String sceneData = values.getAsString("sceneData");
        int idxLen = indexData == null ? 0 : indexData.length();
        int sceneLen = sceneData == null ? 0 : sceneData.length();
        boolean isBill = GleanerBillParser.looksLikeBillPayload(indexData, sceneData);
        log("AiMemoryRepo.k observe isBill=" + isBill + " idxLen=" + idxLen + " sceneLen=" + sceneLen
                + " forward=" + forwardEnabled);
        if (!forwardEnabled || !isBill) {
            return;
        }
        String dedupKey = sha256Short((indexData == null ? "" : indexData) + "\n" + (sceneData == null ? "" : sceneData));
        forwardPayload(indexData == null ? "" : indexData, sceneData == null ? "" : sceneData, dedupKey, "AiMemoryRepo");
    }

    private static Object invokeNoArg(Object target, String methodName) {
        try {
            Method m = target.getClass().getMethod(methodName);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void forwardPayload(String indexData, String sceneData, String dedupKey, String via) {
        Context ctx = currentApplication();
        if (ctx == null) {
            log("currentApplication is null, skip bill forward");
            return;
        }

        // fail-closed：读取配置失败或用户未开启接管开关时一律不转发
        Bundle cfg = queryLiveConfig(ctx);
        if (cfg == null) {
            log("skip bill forward (" + via + "): config provider returned null");
            return;
        }
        if (!cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_COLOROS_GLEANER, false)) {
            log("skip bill forward (" + via + "): coloros_gleaner_enabled=false");
            return;
        }

        long now = System.currentTimeMillis();
        Long last = RECENT_HASHES.get(dedupKey);
        if (last != null && (now - last) < DEDUP_WINDOW_MS) {
            log("collapsed in-flight poll duplicate (" + via + ")");
            return;
        }
        RECENT_HASHES.put(dedupKey, now);

        Intent intent = new Intent(XiaoAiHookConfig.ACTION_COLOROS_GLEANER_BILL);
        intent.setComponent(new ComponentName(
                XiaoAiHookConfig.TARGET_BUDGET_PKG,
                "com.example.budgetapp.xiaoai.XiaoAiBillReceiver"
        ));
        intent.putExtra(XiaoAiHookConfig.EXTRA_INDEX_DATA, indexData);
        intent.putExtra(XiaoAiHookConfig.EXTRA_SCENE_DATA, sceneData);
        XiaoAiHookConfig.attachBroadcastToken(intent, cfg);
        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        ctx.sendBroadcast(intent);
        log("forwarded bill payload via=" + via + " idxLen=" + indexData.length()
                + " sceneLen=" + sceneData.length());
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

    private static String mapStr(Map<?, ?> map, String key) {
        Object val = map.get(key);
        if (val == null) return "";
        String s = String.valueOf(val).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static void putIfNotEmpty(JSONObject obj, String key, String value) throws Exception {
        if (value != null && !value.isEmpty()) {
            obj.put(key, value);
        }
    }

    private static String sha256Short(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8 && i < digest.length; i++) {
                sb.append(Character.forDigit((digest[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(digest[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return String.valueOf(input.hashCode());
        }
    }
}
