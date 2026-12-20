package com.example.budgetapp.util;

import android.content.Context;
import android.provider.Settings;

/**
 * 统一动效降级策略：响应系统“移除动画 / 减弱动态效果”（ANIMATOR_DURATION_SCALE = 0）。
 */
public final class MotionPolicy {

    public static final int TOP_LEVEL_TAB_FADE_MS = 120;
    public static final int SHEET_ENTER_MS = 220;
    public static final int SHEET_EXIT_MS = 200;

    private MotionPolicy() {
    }

    public static boolean isReducedMotion(Context context) {
        if (context == null) {
            return false;
        }
        try {
            float scale = Settings.Global.getFloat(
                    context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f
            );
            return scale == 0f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int durationOrZero(Context context, int durationMs) {
        return isReducedMotion(context) ? 0 : Math.max(0, durationMs);
    }
}
