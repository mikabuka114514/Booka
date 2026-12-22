package com.example.budgetapp.hyperai;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.BuildConfig;

/**
 * 澎湃 AI 系统识图引擎配置与跨进程约定。
 *
 * <p>链路：Tally 进程通过 {@link HyperAiBridgeProvider} 拿到运行在
 * {@code com.xiaomi.aicr} 进程内的 LSPosed 桥接 Binder，由桥接在系统进程内部
 * 调用 {@code AiCrCoreService}（IVisionService V2）完成 OCR。</p>
 */
public final class HyperAiConfig {
    public static final String PREF_NAME = "hyper_ai_prefs";
    private static final String KEY_ENABLED = "hyper_ai_ocr_enabled";
    private static final String KEY_LAST_STATUS = "hyper_ai_last_status";
    private static final String KEY_LAST_OCR_ENGINE = "hyper_ai_last_ocr_engine";
    private static final String KEY_LAST_OCR_LINES = "hyper_ai_last_ocr_lines";
    private static final String KEY_LAST_OCR_MS = "hyper_ai_last_ocr_ms";
    private static final String KEY_LAST_OCR_AT = "hyper_ai_last_ocr_at";
    private static final String KEY_LAST_OCR_ERROR = "hyper_ai_last_ocr_error";

    /** 系统 OCR 引擎所在包 */
    public static final String TARGET_AICR_PKG = "com.xiaomi.aicr";
    /** 系统端侧大模型所在包（后续阶段使用） */
    public static final String TARGET_AISERVICE_PKG = "com.xiaomi.aiservice";
    public static final String AICR_SERVICE_CLASS = "com.xiaomi.aicr.access.AiCrCoreService";

    /** 桥接 Provider（位于 Tally 进程，供 aicr 进程 Hook 注册 Binder） */
    public static final String BRIDGE_PROVIDER_AUTHORITY = BuildConfig.APPLICATION_ID + ".hyperai.bridge";
    public static final String METHOD_REGISTER_BRIDGE = "registerBridge";

    public static final String KEY_BRIDGE_BINDER = "bridge_binder";
    public static final String KEY_STATUS = "status";
    public static final String KEY_PROTOCOL_VERSION = "protocol_version";

    public static final int PROTOCOL_VERSION = 1;

    private HyperAiConfig() {
    }

    /** 默认开启：只要 LSPosed 作用域已勾选 com.xiaomi.aicr 且桥接注册成功，就优先走澎湃 AI OCR。 */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    public static String getLastStatus(Context context) {
        if (context == null) return "";
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LAST_STATUS, "");
    }

    public static void setLastStatus(Context context, String status) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_STATUS, status == null ? "" : status)
                .apply();
    }

    /** 记录一次截图 OCR 的结果，供设置页展示当前实际使用的引擎。 */
    public static void recordOcrResult(Context context, String engine, int lines,
                                       long elapsedMs, String error) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_OCR_ENGINE, engine == null ? "" : engine)
                .putInt(KEY_LAST_OCR_LINES, lines)
                .putLong(KEY_LAST_OCR_MS, elapsedMs)
                .putLong(KEY_LAST_OCR_AT, System.currentTimeMillis())
                .putString(KEY_LAST_OCR_ERROR, error == null ? "" : error)
                .apply();
    }

    /** 设置页摘要：上次识图使用的引擎、行数与耗时。 */
    public static String getOcrSummary(Context context) {
        if (context == null) return "尚无识图记录";
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String engine = prefs.getString(KEY_LAST_OCR_ENGINE, "");
        long at = prefs.getLong(KEY_LAST_OCR_AT, 0L);
        if (engine == null || engine.isEmpty() || at <= 0L) return "尚无识图记录";
        int lines = prefs.getInt(KEY_LAST_OCR_LINES, 0);
        long ms = prefs.getLong(KEY_LAST_OCR_MS, 0L);
        String error = prefs.getString(KEY_LAST_OCR_ERROR, "");
        StringBuilder sb = new StringBuilder("上次：").append(engine)
                .append(" · ").append(lines).append(" 行")
                .append(" · ").append(ms).append(" ms");
        if (error != null && !error.isEmpty()) sb.append(" · 降级：").append(error);
        return sb.toString();
    }

    /** 仅放行 com.xiaomi.aicr / com.xiaomi.aiservice 的 LSPosed Hook 访问桥接 Provider。 */
    public static boolean isTrustedCaller(String callingPackage) {
        return TARGET_AICR_PKG.equals(callingPackage) || TARGET_AISERVICE_PKG.equals(callingPackage);
    }
}
