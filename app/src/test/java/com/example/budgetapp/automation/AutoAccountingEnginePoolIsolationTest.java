package com.example.budgetapp.automation;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * OPT-P1-5 单元测试：验证 Engine 快慢队列物理隔离、有界队列拒绝策略（无 CallerRuns）、路由纯函数与图片配额上限。
 */
public class AutoAccountingEnginePoolIsolationTest {

    @Test
    public void pureTextRealtimeRoutingSeparatesSlowTasks() {
        AutoAccountingEngine.Request plainRealtime = new AutoAccountingEngine.Request();
        plainRealtime.rawText = "微信支付成功，金额 12.50 元";
        plainRealtime.realtime = true;
        plainRealtime.allowAiClassification = false;
        assertTrue(AutoAccountingEngine.isPureTextRealtimeRequest(plainRealtime));

        AutoAccountingEngine.Request withImage = new AutoAccountingEngine.Request();
        withImage.rawText = "截图附带识别文本";
        withImage.realtime = true;
        withImage.imageBytes = new byte[]{1, 2, 3};
        assertFalse(AutoAccountingEngine.isPureTextRealtimeRequest(withImage));

        AutoAccountingEngine.Request aiFirstPass = new AutoAccountingEngine.Request();
        aiFirstPass.rawText = "账单详情文本";
        aiFirstPass.realtime = true;
        aiFirstPass.allowAiClassification = true;
        assertFalse(AutoAccountingEngine.isPureTextRealtimeRequest(aiFirstPass));

        AutoAccountingEngine.Request nonRealtime = new AutoAccountingEngine.Request();
        nonRealtime.rawText = "手动导入文本";
        nonRealtime.realtime = false;
        assertFalse(AutoAccountingEngine.isPureTextRealtimeRequest(nonRealtime));

        AutoAccountingEngine.Request blankText = new AutoAccountingEngine.Request();
        blankText.rawText = "   ";
        blankText.realtime = true;
        assertFalse(AutoAccountingEngine.isPureTextRealtimeRequest(blankText));
        assertFalse(AutoAccountingEngine.isPureTextRealtimeRequest(null));
    }

    @Test
    public void poolsAreBoundedAndNeverUseCallerRuns() {
        assertTrue(AutoAccountingEngine.REALTIME_EXECUTOR.getQueue().remainingCapacity() <= 128);
        assertTrue(AutoAccountingEngine.REALTIME_EXECUTOR.getQueue().size() >= 0);
        assertTrue(AutoAccountingEngine.BACKGROUND_EXECUTOR.getQueue().remainingCapacity() <= 32);
        assertTrue(AutoAccountingEngine.REALTIME_EXECUTOR.getRejectedExecutionHandler()
                instanceof ThreadPoolExecutor.AbortPolicy);
        assertTrue(AutoAccountingEngine.BACKGROUND_EXECUTOR.getRejectedExecutionHandler()
                instanceof ThreadPoolExecutor.AbortPolicy);
        assertEquals(2, AutoAccountingEngine.REALTIME_EXECUTOR.getMaximumPoolSize());
        assertEquals(2, AutoAccountingEngine.BACKGROUND_EXECUTOR.getMaximumPoolSize());
    }

    @Test
    public void imageTaskQuotaPureFunctionGuardsQueueGrowth() {
        assertTrue(AutoAccountingEngine.canAcceptImageTask(false, 100));
        assertTrue(AutoAccountingEngine.canAcceptImageTask(true, 0));
        assertTrue(AutoAccountingEngine.canAcceptImageTask(true, 3));
        assertFalse(AutoAccountingEngine.canAcceptImageTask(true, 4));
        assertFalse(AutoAccountingEngine.canAcceptImageTask(true, 10));
    }

    @Test
    public void realtimePoolKeepsRunningWhenBackgroundWorkersAreBlocked() throws Exception {
        final CountDownLatch bgStarted = new CountDownLatch(2);
        final CountDownLatch bgRelease = new CountDownLatch(1);
        final AtomicBoolean bgCompleted = new AtomicBoolean(false);

        // 用阻塞任务占满 BACKGROUND_EXECUTOR 的全部 2 个 worker（模拟慢图片 OCR / AI 网络请求）
        for (int i = 0; i < 2; i++) {
            AutoAccountingEngine.BACKGROUND_EXECUTOR.execute(() -> {
                bgStarted.countDown();
                try {
                    bgRelease.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        assertTrue("后台阻塞任务未按时启动", bgStarted.await(2, TimeUnit.SECONDS));
        assertFalse(bgCompleted.get());

        try {
            // 在后台两个 worker 仍被占死的情况下，投递实时纯文本任务，验证独立池仍能立即执行
            final CountDownLatch realtimeDone = new CountDownLatch(1);
            AutoAccountingEngine.REALTIME_EXECUTOR.execute(realtimeDone::countDown);
            assertTrue("后台阻塞时实时池任务未能立即执行（快慢队列未隔离）",
                    realtimeDone.await(300, TimeUnit.MILLISECONDS));
        } finally {
            // 释放后台任务并等其全部退出，避免跨测试污染共享执行器
            bgRelease.countDown();
        }
    }
}
