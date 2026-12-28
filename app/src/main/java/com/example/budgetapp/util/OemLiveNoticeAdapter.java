package com.example.budgetapp.util;

import android.app.Notification;
import android.os.Build;
import android.os.Bundle;

/**
 * 多厂商实况通知协议适配接口。
 * <p>
 * 当前仅保留小米超级岛（见 {@link SuperIslandNotifier}）与 ColorOS 流体云（Android 16+ 原生 Live Updates），
 * 其余机型安全降级为普通通知。
 */
public interface OemLiveNoticeAdapter {

    enum Platform {
        XIAOMI_HYPEROS("小米 / Redmi（HyperOS）", "小米超级岛 / 焦点通知"),
        OPPO_COLOROS("OPPO / 一加 / 真我（ColorOS）", "流体云"),
        NONE("标准 Android", "普通通知");

        public final String displayName;
        public final String featureName;

        Platform(String displayName, String featureName) {
            this.displayName = displayName;
            this.featureName = featureName;
        }
    }

    Platform platform();

    boolean attachLiveExtras(Notification.Builder builder, String title, String content, String amountText, boolean ongoing);

    /**
     * OPPO / 一加 / 真我（ColorOS 16+ 流体云）。
     * 通过 Android 16（API 36+）原生 Live Updates（Promoted Ongoing Notifications）接入；
     * 低版本系统安全降级为普通高优先级通知，不再写入无效的私有 oplus.seedling.card.* 字段。
     */
    final class OppoColorOsAdapter implements OemLiveNoticeAdapter {
        static final String EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing";
        static final int MAX_SHORT_CRITICAL_TEXT_LEN = 12;

        @Override
        public Platform platform() {
            return Platform.OPPO_COLOROS;
        }

        @Override
        public boolean attachLiveExtras(Notification.Builder builder, String title, String content, String amountText, boolean ongoing) {
            if (builder == null || Build.VERSION.SDK_INT < 36) {
                return false;
            }
            try {
                // Android 16+ Live Updates / ColorOS 流体云要求通知为 ongoing 且声明提升标志
                builder.setOngoing(true);
                builder.setAutoCancel(false);
                Bundle extras = new Bundle();
                extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true);
                builder.addExtras(extras);

                String shortText = buildShortCriticalText(amountText, title);
                if (!shortText.isEmpty()) {
                    builder.setShortCriticalText(shortText);
                }
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        static String buildShortCriticalText(String amountText, String fallbackTitle) {
            String raw = amountText != null && !amountText.trim().isEmpty()
                    ? amountText.trim()
                    : (fallbackTitle == null ? "" : fallbackTitle.trim());
            if (raw.length() <= MAX_SHORT_CRITICAL_TEXT_LEN) {
                return raw;
            }
            return raw.substring(0, MAX_SHORT_CRITICAL_TEXT_LEN);
        }
    }
}
