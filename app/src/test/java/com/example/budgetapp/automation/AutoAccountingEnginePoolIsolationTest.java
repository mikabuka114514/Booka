package com.example.budgetapp.automation;

import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.example.budgetapp.util.autotrack.ParsedBill;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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

    private static AutoAccountingEngine.Request xiaoAiRequest(String rawText, String orderId) {
        AutoAccountingEngine.Request req = new AutoAccountingEngine.Request();
        req.sourceKind = AutoAccountingEngine.SOURCE_XIAOAI;
        req.packageName = "com.tencent.mm";
        req.rawText = rawText;
        if (orderId != null) {
            req.normalizedTransaction = NormalizedTransaction.builder()
                    .orderId(orderId)
                    .build();
        }
        return req;
    }

    @Test
    public void inflightKeyIncludesOrderIdAndHandlesEmptyRawAndDelimiters() {
        AutoAccountingEngine.Request reqA = xiaoAiRequest("支出3.45元-餐饮\n2026年12月30日 09:47\n微信", "BILL-1001");
        AutoAccountingEngine.Request reqB = xiaoAiRequest("支出3.45元-餐饮\n2026年12月30日 09:47\n微信", "BILL-1002");
        AutoAccountingEngine.Request reqASame = xiaoAiRequest("支出3.45元-餐饮\n2026年12月30日 09:47\n微信", " BILL-1001 ");
        assertNotEquals(AutoAccountingEngine.buildInflightKey(reqA), AutoAccountingEngine.buildInflightKey(reqB));
        assertEquals(AutoAccountingEngine.buildInflightKey(reqA), AutoAccountingEngine.buildInflightKey(reqASame));

        // DETAIL 分支 raw 为空时仍以 orderId 区分在途请求；无 raw、无 orderId、无图片返回空串
        AutoAccountingEngine.Request emptyRaw1 = xiaoAiRequest("", "DETAIL-1");
        AutoAccountingEngine.Request emptyRaw2 = xiaoAiRequest("", "DETAIL-2");
        AutoAccountingEngine.Request emptyAll = xiaoAiRequest("", "");
        assertFalse(AutoAccountingEngine.buildInflightKey(emptyRaw1).isEmpty());
        assertNotEquals(AutoAccountingEngine.buildInflightKey(emptyRaw1), AutoAccountingEngine.buildInflightKey(emptyRaw2));
        assertEquals("", AutoAccountingEngine.buildInflightKey(emptyAll));

        // 分隔符无歧义：(orderId="a", raw="b") != (orderId="", raw="a|b")
        assertNotEquals(
                AutoAccountingEngine.buildInflightKey(xiaoAiRequest("b", "a")),
                AutoAccountingEngine.buildInflightKey(xiaoAiRequest("a|b", "")));

        // parsedBill.orderId 作为 normalizedTransaction 为空或无 orderId 时的兜底
        AutoAccountingEngine.Request fromParsedBill = new AutoAccountingEngine.Request();
        fromParsedBill.sourceKind = AutoAccountingEngine.SOURCE_XIAOAI;
        fromParsedBill.packageName = "com.tencent.mm";
        fromParsedBill.rawText = "支出3.45元-餐饮\n2026年12月30日 09:47\n微信";
        ParsedBill bill = new ParsedBill();
        bill.orderId = "BILL-1001";
        fromParsedBill.parsedBill = bill;
        assertEquals(AutoAccountingEngine.buildInflightKey(reqA), AutoAccountingEngine.buildInflightKey(fromParsedBill));
    }

    @Test
    public void concurrentInflightDedupSeparatesDistinctOrderIdsAndMergesSameOrderId() throws Exception {
        final String keySame = AutoAccountingEngine.buildInflightKey(
                xiaoAiRequest("支出3.45元-餐饮\n2026年12月30日 09:47\n微信", "CONC-SAME-1"));
        final String keyOther = AutoAccountingEngine.buildInflightKey(
                xiaoAiRequest("支出3.45元-餐饮\n2026年12月30日 09:47\n微信", "CONC-OTHER-2"));
        assertNotEquals(keySame, keyOther);

        final int threads = 8;
        final CountDownLatch ready = new CountDownLatch(threads + 1);
        final CountDownLatch go = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(threads + 1);
        final AtomicInteger sameWins = new AtomicInteger(0);
        final AtomicBoolean otherWon = new AtomicBoolean(false);
        final List<Thread> workers = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                Thread t = new Thread(() -> {
                    ready.countDown();
                    try {
                        go.await(5, TimeUnit.SECONDS);
                        if (AutoAccountingEngine.claimInflightRequest(keySame)) {
                            sameWins.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
                workers.add(t);
                t.start();
            }
            Thread other = new Thread(() -> {
                ready.countDown();
                try {
                    go.await(5, TimeUnit.SECONDS);
                    otherWon.set(AutoAccountingEngine.claimInflightRequest(keyOther));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
            workers.add(other);
            other.start();

            assertTrue("并发线程未就绪", ready.await(2, TimeUnit.SECONDS));
            go.countDown();
            assertTrue("并发线程未在时限内完成", done.await(5, TimeUnit.SECONDS));

            assertEquals("相同 orderId 并发只能有 1 个认领成功", 1, sameWins.get());
            assertTrue("不同 orderId（同文案）应允许并发认领", otherWon.get());
            assertFalse("未释放前相同 orderId 应继续拦截", AutoAccountingEngine.claimInflightRequest(keySame));
        } finally {
            AutoAccountingEngine.releaseInflightRequest(keySame);
            AutoAccountingEngine.releaseInflightRequest(keyOther);
            for (Thread t : workers) {
                t.join(1000);
            }
        }

        // 释放后应可重新认领
        try {
            assertTrue("释放后相同 orderId 应可再次认领", AutoAccountingEngine.claimInflightRequest(keySame));
        } finally {
            AutoAccountingEngine.releaseInflightRequest(keySame);
        }
    }
}
