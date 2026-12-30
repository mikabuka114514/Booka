package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 弹窗稳定业务键与分级展示后抑制策略的纯 JVM 回归测试（PERF-002 / PERF-021）。
 * 全部使用参数注入时间戳驱动虚拟时间，不依赖 Android 运行时。
 */
public class ConfirmDedupPolicyTest {

    private static ConfirmDedupPolicy.Input baseInput() {
        ConfirmDedupPolicy.Input in = new ConfirmDedupPolicy.Input();
        in.packageName = "com.tencent.mm";
        in.amount = 20.0d;
        in.type = 0;
        in.counterparty = "瑞幸咖啡";
        in.visitTag = "visit-A";
        in.sourceText = "支付成功 20.00元 瑞幸咖啡";
        return in;
    }

    private static AutoTrackConfirmItem queueItem(double amount) {
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.amount = amount;
        return item;
    }

    @Test
    public void sameOrderAcrossPackagesAndCountdownChurnSharesOneBizKeyAndOneQueueSlot() {
        ConfirmDedupPolicy.Input a = baseInput();
        a.orderId = "4200001234567890123456";
        a.sourceText = "支付成功 20.00 剩余支付时间 09:59";

        ConfirmDedupPolicy.Input b = baseInput();
        b.packageName = "com.icbc.androidclient"; // 银行 App 扣款通道上报同一笔
        b.orderId = "4200001234567890123456";
        b.sourceText = "扣款成功 ¥20.00 倒计时 09:43";

        ConfirmDedupPolicy.Decision da = ConfirmDedupPolicy.evaluate(a);
        ConfirmDedupPolicy.Decision db = ConfirmDedupPolicy.evaluate(b);

        assertEquals("order_id", da.reasonCode);
        assertEquals(da.bizKey, db.bizKey);

        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(100);
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue(da.bizKey, queueItem(20.0d)));
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.DUPLICATE,
                queue.enqueue(db.bizKey, queueItem(20.0d)));
        assertEquals(1, queue.size());
    }

    @Test
    public void sixtyCountdownVariantsOfSamePageNeverOverflowQueue() {
        ConfirmDedupPolicy.Input in = baseInput();
        in.orderId = "202612261234567890";
        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(100);

        for (int i = 0; i < 60; i++) {
            in.sourceText = "支付成功 ¥20.00 自动关闭倒计时 " + (60 - i) + "s";
            ConfirmDedupPolicy.Decision d = ConfirmDedupPolicy.evaluate(in);
            AutoTrackConfirmQueue.EnqueueResult r = queue.enqueue(d.bizKey, queueItem(20.0d));
            if (i == 0) {
                assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED, r);
            } else {
                assertEquals(AutoTrackConfirmQueue.EnqueueResult.DUPLICATE, r);
            }
        }
        assertEquals(1, queue.size());
    }

    @Test
    public void differentOrdersWithEqualAmountAreBothPresented() {
        ConfirmDedupPolicy.Input first = baseInput();
        first.orderId = "ORDER-0001-ABCD";
        ConfirmDedupPolicy.Input second = baseInput();
        second.orderId = "ORDER-0002-EFGH";

        ConfirmDedupPolicy.Decision d1 = ConfirmDedupPolicy.evaluate(first);
        ConfirmDedupPolicy.Decision d2 = ConfirmDedupPolicy.evaluate(second);
        assertFalse(d1.bizKey.equals(d2.bizKey));

        PromptSuppressTable table = new PromptSuppressTable(32);
        table.remember(d1.bizKey, 0L, d1.suppressTtlMs);
        assertTrue(table.isSuppressed(d1.bizKey, 5_000L));
        // 5 秒后同额第二笔带新订单号：绝不被第一笔的防回弹抑制误伤。
        assertFalse(table.isSuppressed(d2.bizKey, 5_000L));
    }

    @Test
    public void secondPrecisionTimeSeparatesRealTransactionsSecondsApart() {
        ConfirmDedupPolicy.Input first = baseInput();
        first.orderId = "";
        first.transactionId = "";
        first.transactionTime = 1_800_000_000_000L;
        first.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_SECOND;

        ConfirmDedupPolicy.Input second = baseInput();
        second.orderId = "";
        second.transactionId = "";
        second.transactionTime = first.transactionTime + 5_000L; // 5 秒后真实第二笔同店同额
        second.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_SECOND;

        ConfirmDedupPolicy.Decision d1 = ConfirmDedupPolicy.evaluate(first);
        ConfirmDedupPolicy.Decision d2 = ConfirmDedupPolicy.evaluate(second);
        assertEquals("second_time", d1.reasonCode);
        assertFalse(d1.bizKey.equals(d2.bizKey));

        PromptSuppressTable table = new PromptSuppressTable(32);
        table.remember(d1.bizKey, 0L, d1.suppressTtlMs);
        assertFalse("不同秒的真实交易不得被第一笔抑制拦截", table.isSuppressed(d2.bizKey, 5_000L));
    }

    @Test
    public void sameSecondOrderlessPageChurnKeepsSinglePromptAndSuppressesImmediateRebounce() {
        ConfirmDedupPolicy.Input first = baseInput();
        first.orderId = "";
        first.transactionTime = 1_800_000_000_000L;
        first.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_SECOND;

        ConfirmDedupPolicy.Input second = baseInput();
        second.orderId = "";
        second.transactionTime = first.transactionTime + 350L; // 同秒毫秒尾数差异仍归一到同一秒桶
        second.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_SECOND;
        second.sourceText = "支付成功 ¥20.00 状态栏电量 67%";

        ConfirmDedupPolicy.Decision d1 = ConfirmDedupPolicy.evaluate(first);
        ConfirmDedupPolicy.Decision d2 = ConfirmDedupPolicy.evaluate(second);
        assertEquals(d1.bizKey, d2.bizKey);

        PromptSuppressTable table = new PromptSuppressTable(32);
        table.remember(d1.bizKey, 1_000L, d1.suppressTtlMs);
        assertTrue(table.isSuppressed(d2.bizKey, 20_000L));
        assertTrue("强身份抑制到 10 分钟边界前有效", table.isSuppressed(d2.bizKey, 1_000L + d1.suppressTtlMs - 1));
        assertFalse("超过 10 分钟后过期", table.isSuppressed(d2.bizKey, 1_000L + d1.suppressTtlMs));
    }

    @Test
    public void minutePrecisionOnlyUsesShortWeakTtlSoSameMinuteLaterPurchaseStillPops() {
        ConfirmDedupPolicy.Input in = baseInput();
        in.orderId = "";
        in.transactionTime = 1_800_000_000_000L; // 整秒但对齐到分钟桶
        in.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_MINUTE;

        ConfirmDedupPolicy.Decision d = ConfirmDedupPolicy.evaluate(in);
        assertEquals("minute_time", d.reasonCode);
        assertEquals(ConfirmDedupPolicy.WEAK_SUPPRESS_TTL_MS, d.suppressTtlMs);

        PromptSuppressTable table = new PromptSuppressTable(32);
        table.remember(d.bizKey, 0L, d.suppressTtlMs);
        assertTrue("展示/取消后 10 秒内抑制原页立即重弹", table.isSuppressed(d.bizKey, 9_000L));
        assertFalse("10 秒后同分钟桶放行，绝不 10 分钟误杀同店随后真实消费", table.isSuppressed(d.bizKey, 10_001L));
    }

    @Test
    public void minuteTimeIncludesMerchantAndCurrencyAndOrderIdsFoldCaseAndFilterDates() {
        ConfirmDedupPolicy.Input a = baseInput();
        a.orderId = "AB1234CD";
        a.currencySymbol = "¥";
        ConfirmDedupPolicy.Input b = baseInput();
        b.orderId = "ab1234cd";
        b.currencySymbol = "CNY";
        assertEquals(ConfirmDedupPolicy.evaluate(a).bizKey, ConfirmDedupPolicy.evaluate(b).bizKey);

        ConfirmDedupPolicy.Input usd = baseInput();
        usd.orderId = "ab1234cd";
        usd.currencySymbol = "$";
        assertFalse(ConfirmDedupPolicy.evaluate(a).bizKey.equals(ConfirmDedupPolicy.evaluate(usd).bizKey));

        ConfirmDedupPolicy.Input dateOrder = baseInput();
        dateOrder.orderId = "20261230";
        dateOrder.transactionTime = 1_800_000_000_000L;
        dateOrder.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_MINUTE;
        assertEquals("minute_time", ConfirmDedupPolicy.evaluate(dateOrder).reasonCode);

        ConfirmDedupPolicy.Input otherMerchant = baseInput();
        otherMerchant.counterparty = "星巴克";
        otherMerchant.transactionTime = 1_800_000_000_000L;
        otherMerchant.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_MINUTE;
        assertFalse(ConfirmDedupPolicy.evaluate(dateOrder).bizKey
                .equals(ConfirmDedupPolicy.evaluate(otherMerchant).bizKey));
    }

    @Test
    public void orderlessAndTimelessFallbackSeparatesVisitTagsAndExpiresQuickly() {
        ConfirmDedupPolicy.Input a = baseInput();
        a.orderId = "";
        a.transactionTime = 0L;
        a.timePrecision = 0;
        a.visitTag = "visit-1";

        ConfirmDedupPolicy.Decision da = ConfirmDedupPolicy.evaluate(a);
        assertEquals("fallback_visit", da.reasonCode);
        assertEquals(ConfirmDedupPolicy.WEAK_SUPPRESS_TTL_MS, da.suppressTtlMs);

        PromptSuppressTable table = new PromptSuppressTable(32);
        table.remember(da.bizKey, 100L, da.suppressTtlMs);
        assertTrue(table.isSuppressed(da.bizKey, 5_000L));

        // 不同支付访问 visitTag 不同，key 不同，立即放行。
        a.visitTag = "visit-2";
        ConfirmDedupPolicy.Decision db = ConfirmDedupPolicy.evaluate(a);
        assertFalse(da.bizKey.equals(db.bizKey));
        assertFalse(table.isSuppressed(db.bizKey, 5_000L));
    }

    @Test
    public void batchSiblingsKeepIndependentQueueIdentity() {
        ConfirmDedupPolicy.Input a = baseInput();
        a.orderId = "SAME-BATCH-ORDER-TAG-999"; // 批量页共享文本即使误带同单号也不能合并兄弟项
        a.batchIndex = 0;
        ConfirmDedupPolicy.Input b = baseInput();
        b.orderId = "SAME-BATCH-ORDER-TAG-999";
        b.batchIndex = 1;
        ConfirmDedupPolicy.Input c = baseInput();
        c.orderId = "SAME-BATCH-ORDER-TAG-999";
        c.batchIndex = 2;

        String k0 = ConfirmDedupPolicy.evaluate(a).bizKey;
        String k1 = ConfirmDedupPolicy.evaluate(b).bizKey;
        String k2 = ConfirmDedupPolicy.evaluate(c).bizKey;
        assertFalse(k0.equals(k1));
        assertFalse(k1.equals(k2));
        assertFalse(k0.equals(k2));

        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(100);
        queue.enqueue(k0, queueItem(20.0d));
        queue.enqueue(k1, queueItem(20.0d));
        queue.enqueue(k2, queueItem(20.0d));
        assertEquals(3, queue.size());
    }

    @Test
    public void shortOrderFragmentIsNotTreatedAsReliableOrderIdentity() {
        ConfirmDedupPolicy.Input in = baseInput();
        in.orderId = "12"; // 过短残片不可作为唯一身份
        in.transactionTime = 1_800_000_000_000L;
        in.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_SECOND;
        assertEquals("second_time", ConfirmDedupPolicy.evaluate(in).reasonCode);
    }

    @Test
    public void suppressTableDoesNotLetItemBOverwriteSuppressionOfItemA() {
        // 复现 A 页展示 -> B 页展示 -> 回到 A 页时 A 的原单槽记录被 B 覆盖导致 A 重弹的问题。
        PromptSuppressTable table = new PromptSuppressTable(32);
        table.remember("bizA", 0L, ConfirmDedupPolicy.STRONG_SUPPRESS_TTL_MS);
        table.remember("bizB", 2_000L, ConfirmDedupPolicy.STRONG_SUPPRESS_TTL_MS);

        assertTrue("A 的抑制不能被后展示的 B 覆盖", table.isSuppressed("bizA", 5_000L));
        assertTrue(table.isSuppressed("bizB", 5_000L));
    }

    @Test
    public void suppressTableIsBoundedAndEvictsLeastRecentlyUsed() {
        PromptSuppressTable table = new PromptSuppressTable(32);
        for (int i = 0; i < 40; i++) {
            table.remember("k" + i, i * 10L, ConfirmDedupPolicy.STRONG_SUPPRESS_TTL_MS);
        }
        assertTrue(table.size() <= 32);
        assertFalse("最久未访问的键应被 LRU 淘汰", table.isSuppressed("k0", 1_000L));
        assertTrue("最近写入的键仍在抑制表中", table.isSuppressed("k39", 1_000L));
    }

    @Test
    public void suppressTableHandlesClockSkewNonPositiveTtlAndClearSafely() {
        PromptSuppressTable table = new PromptSuppressTable(4);
        table.remember("x", 10_000L, 5_000L);
        assertFalse("单调时钟异常回拨不得造成永久抑制", table.isSuppressed("x", 5_000L));

        table.remember("y", 1_000L, 0L); // ttl <= 0 视为不抑制
        assertFalse(table.isSuppressed("y", 1_100L));

        assertFalse(table.isSuppressed("", 1_000L));
        assertFalse(table.isSuppressed(null, 1_000L));
        table.remember(null, 0L, 100L);

        table.remember("z", 0L, 10_000L);
        table.clear();
        assertEquals(0, table.size());
        assertFalse(table.isSuppressed("z", 1_000L));
    }

    @Test
    public void duplicateBizKeyNeverConsumesQueueCapacityFromDistinctTransactions() {
        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(100);
        ConfirmDedupPolicy.Input hot = baseInput();
        hot.orderId = "HOT-ORDER-1";
        String hotKey = ConfirmDedupPolicy.evaluate(hot).bizKey;

        for (int i = 0; i < 200; i++) {
            assertEquals(i == 0 ? AutoTrackConfirmQueue.EnqueueResult.ENQUEUED
                            : AutoTrackConfirmQueue.EnqueueResult.DUPLICATE,
                    queue.enqueue(hotKey, queueItem(20.0d)));
        }
        // 热点同键只占 1 个槽位，剩余 99 个不同业务键仍能正常入队（其余由容量上限 FULL 保护）。
        int extraEnqueued = 0;
        for (int i = 0; i < 150; i++) {
            ConfirmDedupPolicy.Input in = baseInput();
            in.orderId = String.format("UNIQUE-ORDER-%05d", i);
            String k = ConfirmDedupPolicy.evaluate(in).bizKey;
            AutoTrackConfirmQueue.EnqueueResult r = queue.enqueue(k, queueItem(20.0d));
            if (r == AutoTrackConfirmQueue.EnqueueResult.ENQUEUED) {
                extraEnqueued++;
            } else {
                assertEquals(AutoTrackConfirmQueue.EnqueueResult.FULL, r);
                assertEquals(100, queue.size());
            }
        }
        assertEquals(99, extraEnqueued);
        assertEquals(100, queue.size());
    }

    @Test
    public void latePrimaryBroadcastAfter3sWithoutOrderIdAndRapidRebounceBehavior() {
        NotificationPaymentRules.resetCoordinationForTest();
        long t0 = 1_800_000_000_000L; // 对齐分钟桶

        // t0 收到支付宝通知；t0 + 3s 检查时主模式广播尚未到达，不会取消通知兜底
        assertFalse(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 38.00d, 0, t0 + NotificationPaymentRules.DELAY_WAIT_MS));

        ConfirmDedupPolicy.Input notify = baseInput();
        notify.packageName = "com.eg.android.AlipayGphone";
        notify.amount = 38.00d;
        notify.counterparty = "美团外卖";
        notify.orderId = "";
        notify.transactionId = "";
        notify.transactionTime = t0;
        notify.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_MINUTE;
        ConfirmDedupPolicy.Decision dNotify = ConfirmDedupPolicy.evaluate(notify);

        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(100);
        PromptSuppressTable suppress = new PromptSuppressTable(32);
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue(dNotify.bizKey, queueItem(38.00d)));
        suppress.remember(dNotify.bizKey, t0 + 3_000L, dNotify.suppressTtlMs);

        // t0 + 4s 主模式广播晚到，此时才登记跨通道协同（美团 + 支付宝）
        NotificationPaymentRules.recordNonNotificationConfirm(
                "com.sankuai.meituan", "支付宝", 38.00d, 0, t0 + 4_000L);
        NotificationPaymentRules.CoordinationHit hit =
                NotificationPaymentRules.matchRecentNonNotificationConfirm(
                        "com.eg.android.AlipayGphone", 38.00d, 0, t0 + 4_500L);
        assertTrue(hit != null && hit.viaChannel && "com.sankuai.meituan".equals(hit.originPackage));

        // 1) 同源/同包名缺订单号且同分钟：ConfirmDedupPolicy 合并为 DUPLICATE，队列仍为 1 槽
        ConfirmDedupPolicy.Input samePkgLate = baseInput();
        samePkgLate.packageName = "com.eg.android.AlipayGphone";
        samePkgLate.amount = 38.00d;
        samePkgLate.counterparty = "美团外卖";
        samePkgLate.orderId = "";
        samePkgLate.transactionId = "";
        samePkgLate.transactionTime = t0 + 4_000L;
        samePkgLate.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_MINUTE;
        ConfirmDedupPolicy.Decision dSamePkg = ConfirmDedupPolicy.evaluate(samePkgLate);
        assertEquals(dNotify.bizKey, dSamePkg.bizKey);
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.DUPLICATE,
                queue.enqueue(dSamePkg.bizKey, queueItem(38.00d)));
        assertEquals(1, queue.size());

        // 2) 跨包名（通知=支付宝、主模式=美团）缺订单号且仅分钟级时间：按设计不跨包模糊合并（队列出现 2 槽）
        ConfirmDedupPolicy.Input crossPkgLate = baseInput();
        crossPkgLate.packageName = "com.sankuai.meituan";
        crossPkgLate.amount = 38.00d;
        crossPkgLate.counterparty = "美团外卖";
        crossPkgLate.orderId = "";
        crossPkgLate.transactionId = "";
        crossPkgLate.transactionTime = t0 + 4_000L;
        crossPkgLate.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_MINUTE;
        ConfirmDedupPolicy.Decision dCrossPkg = ConfirmDedupPolicy.evaluate(crossPkgLate);
        assertFalse(dNotify.bizKey.equals(dCrossPkg.bizKey));
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue(dCrossPkg.bizKey, queueItem(38.00d)));
        assertEquals(2, queue.size());

        // 3) 同一弹窗在弱 TTL (10s) 内连续触发/回弹被抑制，超过 10s 后放行真实新消费
        assertTrue(suppress.isSuppressed(dNotify.bizKey, t0 + 4_000L));
        assertFalse(suppress.isSuppressed(dNotify.bizKey, t0 + 3_000L + ConfirmDedupPolicy.WEAK_SUPPRESS_TTL_MS + 1L));
    }
}
