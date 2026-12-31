package com.example.budgetapp.hyperai;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Process;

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
    private static final String KEY_LAST_OCR_TRANSPORT = "hyper_ai_last_ocr_transport";
    private static final String KEY_LAST_OCR_FUSED = "hyper_ai_last_ocr_fused";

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

    /** 仅在小米/HyperOS 设备上默认开启澎湃 AI OCR，其他品牌默认关闭以减少攻击面。 */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, isXiaomiDevice());
    }

    private static boolean isXiaomiDevice() {
        String brand = Build.BRAND == null ? "" : Build.BRAND.toLowerCase(java.util.Locale.ROOT);
        String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT);
        return brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")
                || manufacturer.contains("xiaomi");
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
        recordOcrResult(context, engine, lines, elapsedMs, error, "", 0);
    }

    /** 记录一次截图 OCR 的结果（含传输通道与无障碍节点融合行数）。 */
    public static void recordOcrResult(Context context, String engine, int lines,
                                       long elapsedMs, String error,
                                       String transport, int fusedNodes) {
        if (context == null) return;
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_OCR_ENGINE, engine == null ? "" : engine)
                .putInt(KEY_LAST_OCR_LINES, lines)
                .putLong(KEY_LAST_OCR_MS, elapsedMs)
                .putLong(KEY_LAST_OCR_AT, System.currentTimeMillis())
                .putString(KEY_LAST_OCR_ERROR, error == null ? "" : error)
                .putString(KEY_LAST_OCR_TRANSPORT, transport == null ? "" : transport)
                .putInt(KEY_LAST_OCR_FUSED, Math.max(0, fusedNodes))
                .apply();
    }

    /** 设置页摘要：上次识图使用的引擎、传输模式、行数、融合节点与耗时。 */
    public static String getOcrSummary(Context context) {
        if (context == null) return "尚无识图记录";
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String engine = prefs.getString(KEY_LAST_OCR_ENGINE, "");
        long at = prefs.getLong(KEY_LAST_OCR_AT, 0L);
        if (engine == null || engine.isEmpty() || at <= 0L) return "尚无识图记录";
        int lines = prefs.getInt(KEY_LAST_OCR_LINES, 0);
        long ms = prefs.getLong(KEY_LAST_OCR_MS, 0L);
        String error = prefs.getString(KEY_LAST_OCR_ERROR, "");
        String transport = prefs.getString(KEY_LAST_OCR_TRANSPORT, "");
        int fused = prefs.getInt(KEY_LAST_OCR_FUSED, 0);
        StringBuilder sb = new StringBuilder("上次：").append(engine);
        if (transport != null && !transport.isEmpty()) {
            sb.append("（").append(transport).append("）");
        }
        sb.append(" · ").append(lines).append(" 行");
        if (fused > 0) sb.append(" · 校对 ").append(fused);
        sb.append(" · ").append(ms).append(" ms");
        if (error != null && !error.isEmpty()) sb.append(" · 降级：").append(error);
        return sb.toString();
    }

    /** 仅放行 com.xiaomi.aicr / com.xiaomi.aiservice 的 LSPosed Hook 访问桥接 Provider。 */
    public static boolean isTrustedCaller(String callingPackage) {
        return TARGET_AICR_PKG.equals(callingPackage) || TARGET_AISERVICE_PKG.equals(callingPackage);
    }

    /** 校验 callingPackage 命中白名单且调用 UID 为预装系统应用，防止非小米设备同名包名抢注。 */
    public static boolean isTrustedSystemCaller(Context context, String callingPackage) {
        if (context == null || !isTrustedCaller(callingPackage)) return false;
        int uid = Binder.getCallingUid();
        if (uid == Process.SYSTEM_UID) return true;
        try {
            PackageManager pm = context.getPackageManager();
            String[] pkgs = pm.getPackagesForUid(uid);
            if (pkgs == null) return false;
            boolean match = false;
            for (String p : pkgs) {
                if (callingPackage.equals(p)) {
                    match = true;
                    break;
                }
            }
            if (!match) return false;
            ApplicationInfo info = pm.getApplicationInfo(callingPackage, 0);
            int sysFlags = ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
            return (info.flags & sysFlags) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
