package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * P2-8 防抖合并执行器回归测试（纯 JVM，真实后台调度线程）。
 */
public class DebouncedTaskRunnerTest {

    @Test
    public void rapidBurstsCollapseIntoSingleExecutionOnBackgroundThread() throws Exception {
        DebouncedTaskRunner runner = new DebouncedTaskRunner(200L);
        AtomicInteger count = new AtomicInteger(0);
        AtomicInteger threadId = new AtomicInteger(-1);

        for (int i = 0; i < 15; i++) {
            runner.request(() -> {
                count.incrementAndGet();
                threadId.set((int) Thread.currentThread().getId());
            });
            assertTrue(runner.hasPendingTask());
            Thread.sleep(15L);
        }
        // 仍在防抖窗口内时不应立即执行
        assertEquals(0, count.get());

        Thread.sleep(600L);
        assertEquals("15 rapid requests within debounce window must collapse to 1 execution", 1, count.get());
        assertFalse(runner.hasPendingTask());
        assertTrue(threadId.get() != Thread.currentThread().getId());

        // 间隔超过防抖窗口的两次请求各自执行一次
        runner.request(count::incrementAndGet);
        Thread.sleep(350L);
        runner.request(count::incrementAndGet);
        Thread.sleep(350L);
        assertEquals(3, count.get());
    }

    @Test
    public void cancelPendingPreventsExecution() throws Exception {
        DebouncedTaskRunner runner = new DebouncedTaskRunner(150L);
        AtomicInteger count = new AtomicInteger(0);
        runner.request(count::incrementAndGet);
        assertTrue(runner.hasPendingTask());
        runner.cancelPending();
        Thread.sleep(300L);
        assertEquals(0, count.get());
        assertFalse(runner.hasPendingTask());
    }
}
