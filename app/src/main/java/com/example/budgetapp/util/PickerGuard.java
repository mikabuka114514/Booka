package com.example.budgetapp.util;

import android.os.SystemClock;

/**
 * 系统文件选择器（SAF）挂起保护。
 *
 * <p>「后台隐藏与保活」开启时，{@code KeepAliveController.onActivityStopped} 会在应用退到后台
 * 260ms 后调用 {@code finishAndRemoveTask()} 把任务从最近任务里移除。打开系统文件选择器同样会让
 * 应用退到后台，于是设置页在选择器还没返回时就被销毁，{@code ActivityResult} 直接丢失——
 * 表现就是「点导入 → 选完文件 → 什么都没发生，还退回了账本首页」。</p>
 *
 * <p>因此凡是 {@code startActivityForResult} 发起的页面（文件选择、拍照、权限页），在发起前置位，
 * 结果回到 {@code onActivityResult} 时解除；保活逻辑在这段时间内不销毁任务。</p>
 */
public final class PickerGuard {

    /** 兜底超时：万一结果回调没来（进程被杀等），也不至于永久禁用隐藏任务。 */
    private static final long TIMEOUT_MS = 5 * 60 * 1000L;

    private static volatile long pendingUntilElapsed = 0L;

    private PickerGuard() {
    }

    public static void begin() {
        pendingUntilElapsed = SystemClock.elapsedRealtime() + TIMEOUT_MS;
    }

    public static void end() {
        pendingUntilElapsed = 0L;
    }

    public static boolean isActive() {
        long until = pendingUntilElapsed;
        return until > 0L && SystemClock.elapsedRealtime() < until;
    }
}