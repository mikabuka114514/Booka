package com.example.budgetapp.hyperai;

import android.os.IBinder;

/**
 * Tally 进程内的桥接 Binder 持有者：由 {@link HyperAiBridgeProvider} 在收到
 * com.xiaomi.aicr 进程 Hook 的注册调用时写入，OCR 引擎直接读取。
 */
public final class HyperAiBridgeHolder {
    private static volatile IBinder sBridge;
    private static volatile String sStatus = "";
    private static volatile long sRegisteredAtMs = 0L;

    private HyperAiBridgeHolder() {
    }

    public static void register(IBinder bridge, String status) {
        sBridge = bridge;
        sStatus = status == null ? "" : status;
        sRegisteredAtMs = System.currentTimeMillis();
    }

    public static IBinder getBridge() {
        return sBridge;
    }

    public static String getStatus() {
        return sStatus;
    }

    public static long getRegisteredAtMs() {
        return sRegisteredAtMs;
    }

    /** Binder 已失效（宿主进程被杀/重启）时清理，等待下次注册。 */
    public static void clearIfDead() {
        IBinder b = sBridge;
        if (b != null && !b.isBinderAlive()) {
            sBridge = null;
        }
    }
}
