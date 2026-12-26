package com.example.budgetapp.util;

import android.app.Notification;
import android.os.Build;

import java.util.Locale;

/**
 * 多厂商实况通知 / 灵动胶囊路由器。
 * 根据 {@link Build#MANUFACTURER} 与 {@link Build#BRAND} 检测当前平台并分发扩展参数。
 * 小米 / Redmi（HyperOS）继续复用 {@link SuperIslandNotifier} 既有的 miui.focus.param 实现。
 */
public final class OemLiveNoticeRouter {

    private static final OemLiveNoticeAdapter OPPO_ADAPTER = new OemLiveNoticeAdapter.OppoColorOsAdapter();
    private static final OemLiveNoticeAdapter VIVO_ADAPTER = new OemLiveNoticeAdapter.VivoOriginOsAdapter();
    private static final OemLiveNoticeAdapter HONOR_ADAPTER = new OemLiveNoticeAdapter.HonorMagicOsAdapter();

    private OemLiveNoticeRouter() {
    }

    public static OemLiveNoticeAdapter.Platform detectPlatform() {
        String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.ROOT);
        String brand = Build.BRAND == null ? "" : Build.BRAND.toLowerCase(Locale.ROOT);
        String combined = manufacturer + " " + brand;
        if (combined.contains("xiaomi") || combined.contains("redmi") || combined.contains("poco")) {
            return OemLiveNoticeAdapter.Platform.XIAOMI_HYPEROS;
        }
        if (combined.contains("oppo") || combined.contains("oneplus") || combined.contains("realme")) {
            return OemLiveNoticeAdapter.Platform.OPPO_COLOROS;
        }
        if (combined.contains("vivo") || combined.contains("iqoo")) {
            return OemLiveNoticeAdapter.Platform.VIVO_ORIGINOS;
        }
        if (combined.contains("honor")) {
            return OemLiveNoticeAdapter.Platform.HONOR_MAGICOS;
        }
        return OemLiveNoticeAdapter.Platform.NONE;
    }

    public static String platformSummary() {
        OemLiveNoticeAdapter.Platform platform = detectPlatform();
        return platform.displayName + " · " + platform.featureName;
    }

    /**
     * 为非小米厂商附加尽力适配的实况通知/胶囊扩展参数。
     * @return true 表示已附加对应厂商参数
     */
    public static boolean attachNonXiaomiLiveExtras(
            Notification.Builder builder,
            String title,
            String content,
            String amountText,
            boolean ongoing
    ) {
        return attachExtrasForPlatform(detectPlatform(), builder, title, content, amountText, ongoing);
    }

    /**
     * 为指定厂商附加实况通知/胶囊扩展参数。
     * @return true 表示已附加对应厂商参数
     */
    public static boolean attachExtrasForPlatform(
            OemLiveNoticeAdapter.Platform platform,
            Notification.Builder builder,
            String title,
            String content,
            String amountText,
            boolean ongoing
    ) {
        if (platform == null) {
            return false;
        }
        switch (platform) {
            case OPPO_COLOROS:
                return OPPO_ADAPTER.attachLiveExtras(builder, title, content, amountText, ongoing);
            case VIVO_ORIGINOS:
                return VIVO_ADAPTER.attachLiveExtras(builder, title, content, amountText, ongoing);
            case HONOR_MAGICOS:
                return HONOR_ADAPTER.attachLiveExtras(builder, title, content, amountText, ongoing);
            default:
                return false;
        }
    }
}
