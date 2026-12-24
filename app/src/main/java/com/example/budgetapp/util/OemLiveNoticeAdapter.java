package com.example.budgetapp.util;

import android.app.Notification;
import android.os.Bundle;

/**
 * 多厂商实况通知 / 灵动胶囊协议适配接口。
 * <p>
 * 仅通过 Notification Extras 附加厂商公开/常见字段，任何不支持的机型或异常都会
 * 安全降级为普通通知，不引入额外跨应用插件依赖。
 */
public interface OemLiveNoticeAdapter {

    enum Platform {
        XIAOMI_HYPEROS("小米 / Redmi（HyperOS）", "小米超级岛 / 焦点通知"),
        OPPO_COLOROS("OPPO / 一加 / 真我（ColorOS）", "流体云"),
        VIVO_ORIGINOS("vivo / iQOO（OriginOS）", "原子岛"),
        HONOR_MAGICOS("荣耀（MagicOS）", "灵动胶囊"),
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

    /** OPPO / 一加 / 真我（ColorOS 流体云 / SeedlingCard 扩展参数） */
    final class OppoColorOsAdapter implements OemLiveNoticeAdapter {
        @Override
        public Platform platform() {
            return Platform.OPPO_COLOROS;
        }

        @Override
        public boolean attachLiveExtras(Notification.Builder builder, String title, String content, String amountText, boolean ongoing) {
            if (builder == null) return false;
            try {
                Bundle extras = new Bundle();
                extras.putString("oplus.seedling.card.title", title);
                extras.putString("oplus.seedling.card.content", content);
                extras.putString("oplus.seedling.card.highlight", amountText);
                extras.putBoolean("oplus.seedling.card.ongoing", ongoing);
                extras.putInt("oplus.live.notice.type", ongoing ? 1 : 2);
                builder.addExtras(extras);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    /** vivo / iQOO（OriginOS 原子岛 / SuperX 实况扩展参数） */
    final class VivoOriginOsAdapter implements OemLiveNoticeAdapter {
        @Override
        public Platform platform() {
            return Platform.VIVO_ORIGINOS;
        }

        @Override
        public boolean attachLiveExtras(Notification.Builder builder, String title, String content, String amountText, boolean ongoing) {
            if (builder == null) return false;
            try {
                Bundle extras = new Bundle();
                extras.putBoolean("vivo.notification.superx.enable", true);
                extras.putString("vivo.notification.superx.title", title);
                extras.putString("vivo.notification.superx.content", content);
                extras.putString("vivo.notification.superx.shortText", amountText);
                extras.putBoolean("vivo.notification.superx.ongoing", ongoing);
                builder.addExtras(extras);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    /** 荣耀（MagicOS 灵动胶囊 / YOYO KitProvider 扩展参数） */
    final class HonorMagicOsAdapter implements OemLiveNoticeAdapter {
        @Override
        public Platform platform() {
            return Platform.HONOR_MAGICOS;
        }

        @Override
        public boolean attachLiveExtras(Notification.Builder builder, String title, String content, String amountText, boolean ongoing) {
            if (builder == null) return false;
            try {
                Bundle extras = new Bundle();
                extras.putBoolean("honor.capsule.enable", true);
                extras.putString("honor.capsule.title", title);
                extras.putString("honor.capsule.content", content);
                extras.putString("honor.capsule.highlight", amountText);
                extras.putString("honor.kit.provider", "yoyo_live_notice");
                extras.putBoolean("honor.capsule.ongoing", ongoing);
                builder.addExtras(extras);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }
}
