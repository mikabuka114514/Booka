package com.example.budgetapp.util;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 纯 Java 防抖合并执行器：在指定时间窗内连续多次触发只保留最后一次执行。
 * 用于小组件刷新合并（默认 300ms），避免一次操作连写多次数据库时每个组件反复刷新。
 */
public final class DebouncedTaskRunner {

    private final Object lock = new Object();
    private final ScheduledExecutorService executor;
    private final long delayMs;
    private ScheduledFuture<?> pendingFuture;

    public DebouncedTaskRunner(long delayMs) {
        this(Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "debounced-task-runner");
            t.setDaemon(true);
            return t;
        }), delayMs, true);
    }

    public DebouncedTaskRunner(ScheduledExecutorService executor, long delayMs) {
        this(executor, delayMs, false);
    }

    private DebouncedTaskRunner(ScheduledExecutorService executor, long delayMs, boolean ownedExecutor) {
        this.executor = executor;
        this.delayMs = Math.max(0L, delayMs);
    }

    /** 请求执行任务：取消尚未执行的旧任务并重新计时 delayMs，实现静默期合并。 */
    public void request(Runnable task) {
        if (task == null) return;
        synchronized (lock) {
            if (pendingFuture != null && !pendingFuture.isDone()) {
                pendingFuture.cancel(false);
            }
            pendingFuture = executor.schedule(task, delayMs, TimeUnit.MILLISECONDS);
        }
    }

    /** 立即取消尚未执行的任务（例如组件全部移除或测试收尾）。 */
    public void cancelPending() {
        synchronized (lock) {
            if (pendingFuture != null) {
                pendingFuture.cancel(false);
                pendingFuture = null;
            }
        }
    }

    /** 是否有排队等待执行的任务。 */
    public boolean hasPendingTask() {
        synchronized (lock) {
            return pendingFuture != null && !pendingFuture.isDone();
        }
    }
}
