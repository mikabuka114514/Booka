package com.example.budgetapp.xiaoai;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;

import com.example.budgetapp.BuildConfig;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 澎湃 OS 4 小爱 AI 记账劫持配置与状态检测
 */
public final class XiaoAiHookConfig {
    private static final String PREF_NAME = "xiaoai_hook_prefs";
    private static final String KEY_ENABLED = "xiaoai_hijack_enabled";
    private static final String KEY_AUTO_BOOKKEEPING_ENABLED = "xiaoai_auto_bookkeeping_enabled";
    private static final String KEY_FORCE_BOOKKEEPING = "xiaoai_force_bookkeeping";
    private static final String KEY_FALLBACK_AI_ENABLED = "xiaoai_fallback_ai_enabled";
    private static final String KEY_REDIRECT_THREE_FINGER_ENABLED = "xiaoai_redirect_three_finger_enabled";
    private static final String KEY_COLOROS_GLEANER_ENABLED = "coloros_gleaner_enabled";
    /** 跨进程广播校验令牌：随机生成，仅名单内的系统进程可经 Provider 读取，用于拒绝第三方伪造广播。 */
    private static final String KEY_BROADCAST_TOKEN = "xiaoai_broadcast_token";

    // 跨进程配置与截图传输 Provider（随 applicationId 动态生成）
    public static final String CONFIG_PROVIDER_AUTHORITY = BuildConfig.APPLICATION_ID + ".xiaoai.config";
    public static final String CONFIG_METHOD_GET = "getConfig";
    public static final String CONFIG_METHOD_SAVE_SCREENSHOT = "saveScreenshot";
    public static final String CONFIG_KEY_ENABLED = "enabled";
    public static final String CONFIG_KEY_AUTO_BOOKKEEPING = "auto_bookkeeping_enabled";
    public static final String CONFIG_KEY_FORCE_BOOKKEEPING = "force_bookkeeping";
    public static final String CONFIG_KEY_FALLBACK_AI = "fallback_ai_enabled";
    public static final String CONFIG_KEY_REDIRECT_THREE_FINGER = "redirect_three_finger_enabled";
    public static final String CONFIG_KEY_COLOROS_GLEANER = "coloros_gleaner_enabled";
    public static final String CONFIG_KEY_BROADCAST_TOKEN = "broadcast_token";
    public static final String EXTRA_BROADCAST_TOKEN = "broadcast_token";

    // 跨进程广播 Action
    public static final String ACTION_XIAOAI_BILL_BASIC = BuildConfig.APPLICATION_ID + ".ACTION_XIAOAI_BILL_BASIC";
    public static final String ACTION_XIAOAI_BILL_DETAIL = BuildConfig.APPLICATION_ID + ".ACTION_XIAOAI_BILL_DETAIL";
    public static final String ACTION_WALLET_FETCH_BILL = BuildConfig.APPLICATION_ID + ".ACTION_WALLET_FETCH_BILL";
    public static final String ACTION_XIAOAI_SCREENSHOT_FALLBACK = BuildConfig.APPLICATION_ID + ".ACTION_XIAOAI_SCREENSHOT_FALLBACK";
    public static final String ACTION_COLOROS_GLEANER_BILL = BuildConfig.APPLICATION_ID + ".ACTION_COLOROS_GLEANER_BILL";

    // 广播 Extra Key
    public static final String EXTRA_BILL_ID = "bill_id";
    public static final String EXTRA_BILL_TIME = "bill_time";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_SUB_TITLE = "sub_title";
    public static final String EXTRA_APP_NAME = "app_name";
    public static final String EXTRA_DETAIL_JSON = "detail_json";
    public static final String EXTRA_RAW_PAYLOAD = "raw_payload";
    public static final String EXTRA_SCREENSHOT_BYTES = "screenshot_bytes";
    public static final String EXTRA_SCREENSHOT_PATH = "screenshot_path";
    public static final String EXTRA_SOURCE_AUTO_BOOKKEEPING = "is_auto_bookkeeping";
    public static final String EXTRA_INDEX_DATA = "index_data";
    public static final String EXTRA_SCENE_DATA = "scene_data";

    public static final String TARGET_BUDGET_PKG = BuildConfig.APPLICATION_ID;
    public static final String TARGET_VOICEASSIST_PKG = "com.miui.voiceassist";
    public static final String TARGET_WALLET_PKG = "com.mipay.wallet";
    public static final String TARGET_GLEANER_PKG = "com.oplus.gleanerservice";
    public static final String TARGET_ANDROID_PKG = "android";

    private XiaoAiHookConfig() {}

    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    /** 是否接管小米钱包「自动记账」（微信/支付宝/短信/美团/抖音/滴滴/云闪付/小米支付） */
    public static boolean isAutoBookkeepingEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_AUTO_BOOKKEEPING_ENABLED, false);
    }

    public static void setAutoBookkeepingEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_BOOKKEEPING_ENABLED, enabled)
                .apply();
    }

    public static boolean isForceBookkeeping(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_FORCE_BOOKKEEPING, false);
    }

    public static void setForceBookkeeping(Context context, boolean force) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FORCE_BOOKKEEPING, force)
                .apply();
    }

    /** 三指上滑未触发小爱记账时，是否将截图重定向给项目内 AI（统一走确认弹窗，不静默入库） */
    public static boolean isFallbackAiEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FALLBACK_AI_ENABLED, false);
    }

    public static void setFallbackAiEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FALLBACK_AI_ENABLED, enabled)
                .apply();
    }

    /** 三指上滑直接重定向到 booka://ai-scan 截图识账（跳过小爱记忆界面） */
    public static boolean isRedirectThreeFingerEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_REDIRECT_THREE_FINGER_ENABLED, false);
    }

    public static void setRedirectThreeFingerEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_REDIRECT_THREE_FINGER_ENABLED, enabled)
                .apply();
    }

    /** 是否接管 ColorOS 智慧数据感知（com.oplus.gleanerservice）自动记账 */
    public static boolean isColorOsGleanerEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_COLOROS_GLEANER_ENABLED, false);
    }

    public static void setColorOsGleanerEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_COLOROS_GLEANER_ENABLED, enabled)
                .apply();
    }

    /**
     * 仅允许名单内的系统进程（小爱语音助手 / 小米钱包 / ColorOS 智慧数据感知 / 系统框架，LSPosed Hook 以宿主身份运行）访问跨进程配置 Provider。
     */
    public static boolean isTrustedConfigCaller(String callingPackage) {
        return TARGET_VOICEASSIST_PKG.equals(callingPackage)
                || TARGET_WALLET_PKG.equals(callingPackage)
                || TARGET_GLEANER_PKG.equals(callingPackage)
                || TARGET_ANDROID_PKG.equals(callingPackage);
    }

    /**
     * 读取（不存在时生成）跨进程广播校验令牌。令牌保存在应用私有偏好中，
     * 只经 Provider 暴露给 {@link #isTrustedConfigCaller(String)} 放行的宿主进程。
     */
    public static synchronized String getOrCreateBroadcastToken(Context context) {
        if (context == null) return "";
        String token = com.example.budgetapp.util.SecretStore.getSecret(context, PREF_NAME, KEY_BROADCAST_TOKEN);
        if (token != null && token.length() >= 32) return token;
        byte[] bytes = new byte[24];
        new java.security.SecureRandom().nextBytes(bytes);
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        token = sb.toString();
        com.example.budgetapp.util.SecretStore.putSecret(context, PREF_NAME, KEY_BROADCAST_TOKEN, token);
        return token;
    }

    /**
     * 校验广播是否携带正确的跨进程令牌：空值/错值一律拒绝，常量时间比较避免时序侧信道。
     */
    public static boolean isValidBroadcastToken(Context context, String provided) {
        if (context == null || provided == null || provided.isEmpty()) return false;
        String expected = getOrCreateBroadcastToken(context);
        if (expected.isEmpty()) return false;
        return java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                provided.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Hook 侧：从 Provider 返回的配置 Bundle 中取出令牌附到广播 Intent 上。 */
    public static void attachBroadcastToken(android.content.Intent intent, Bundle cfg) {
        if (intent == null || cfg == null) return;
        String token = cfg.getString(CONFIG_KEY_BROADCAST_TOKEN, "");
        if (token != null && !token.isEmpty()) {
            intent.putExtra(EXTRA_BROADCAST_TOKEN, token);
        }
    }

    /**
     * LSPosed 模块激活检测探针：
     * 默认返回 false；在 LSPosed 勾选本应用后，XposedEntry 会 Hook 此方法返回 true。
     */
    public static boolean isModuleActive() {
        return false;
    }

    /**
     * 读取系统属性 ro.mi.os.version.name（例如 OS4.0）
     */
    public static String getHyperOsVersion() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object val = sp.getMethod("get", String.class, String.class)
                    .invoke(null, "ro.mi.os.version.name", "");
            return val != null ? val.toString().trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isXiaomiHyperOs4() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase() : "";
        String brand = Build.BRAND != null ? Build.BRAND.toLowerCase() : "";
        boolean isXiaomi = manufacturer.contains("xiaomi") || brand.contains("xiaomi") || brand.contains("redmi");
        if (!isXiaomi) return false;
        String osVer = getHyperOsVersion().toUpperCase();
        return osVer.startsWith("OS4");
    }

    /**
     * 在后台线程检测当前环境是否具备 Root 权限（su）
     */
    public static boolean checkRootSync() {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                int exit = process.waitFor();
                return exit == 0 && line != null && line.contains("uid=0");
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {}
            }
        }
    }
}
