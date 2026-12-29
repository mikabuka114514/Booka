package com.example.budgetapp.events;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内账本变更广播。写入方可在任意线程调用 {@link #publish(LedgerChangeEvent)}，
 * 监听方默认在主线程收到回调。
 */
public final class LedgerChangeBus {

    public interface Listener {
        void onLedgerChanged(LedgerChangeEvent event);
    }

    public interface Dispatcher {
        void dispatch(Runnable action);
    }

    private static final CopyOnWriteArraySet<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    private static final AtomicLong REVISION = new AtomicLong(0L);
    private static volatile LedgerChangeEvent lastEvent;
    private static volatile Dispatcher dispatcher;

    private LedgerChangeBus() {
    }

    public static void addListener(@Nullable Listener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(@Nullable Listener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static void publish(@Nullable final LedgerChangeEvent event) {
        if (event == null) {
            return;
        }
        REVISION.incrementAndGet();
        lastEvent = event;
        if (LISTENERS.isEmpty()) {
            return;
        }
        dispatcher().dispatch(() -> {
            for (Listener listener : LISTENERS) {
                listener.onLedgerChanged(event);
            }
        });
    }

    public static long getRevision() {
        return REVISION.get();
    }

    @Nullable
    public static LedgerChangeEvent getLastEvent() {
        return lastEvent;
    }

    /** 仅供单元测试替换调度器；传 null 恢复默认主线程 Handler。 */
    static void setDispatcher(@Nullable Dispatcher custom) {
        synchronized (LedgerChangeBus.class) {
            dispatcher = custom;
        }
    }

    private static Dispatcher dispatcher() {
        Dispatcher current = dispatcher;
        if (current != null) {
            return current;
        }
        synchronized (LedgerChangeBus.class) {
            if (dispatcher == null) {
                final Handler mainHandler = new Handler(Looper.getMainLooper());
                dispatcher = mainHandler::post;
            }
            return dispatcher;
        }
    }
}
