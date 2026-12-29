package com.example.budgetapp.util.autotrack;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * 支付访问标识回归：同一访问内稳定、入口页迁移才换新、过期自动更新。
 */
public class PaymentVisitTrackerTest {

    private static final String WECHAT = "com.tencent.mm";

    @Before
    public void setUp() {
        PaymentVisitTracker.resetForTest();
    }

    @Test
    public void visitIdIsStableWithinSameVisit() {
        long now = 1_000_000L;
        String a = PaymentVisitTracker.visitIdFor(WECHAT, now);
        String b = PaymentVisitTracker.visitIdFor(WECHAT, now + 5000L);
        assertEquals("同一访问内（未经过入口页）访问标识保持不变", a, b);
    }

    @Test
    public void entryPageStartsNewVisit() {
        long now = 1_000_000L;
        String first = PaymentVisitTracker.visitIdFor(WECHAT, now);
        // 4 秒后进入新的支付密码页 → 新访问
        PaymentVisitTracker.markEntryPageSeen(WECHAT, now + 4000L);
        String second = PaymentVisitTracker.visitIdFor(WECHAT, now + 8000L);
        assertNotEquals("经过入口页迁移后应开启新访问", first, second);
    }

    @Test
    public void repeatedEntryScansAreDebounced() {
        long now = 1_000_000L;
        PaymentVisitTracker.markEntryPageSeen(WECHAT, now);
        String v1 = PaymentVisitTracker.visitIdFor(WECHAT, now + 500L);
        // 同一入口页 1 秒内再次被扫描：不应再次开新访问
        PaymentVisitTracker.markEntryPageSeen(WECHAT, now + 1500L);
        String v2 = PaymentVisitTracker.visitIdFor(WECHAT, now + 1800L);
        assertEquals(v1, v2);
    }

    @Test
    public void visitExpiresAfterTtl() {
        long now = 1_000_000L;
        String first = PaymentVisitTracker.visitIdFor(WECHAT, now);
        String expired = PaymentVisitTracker.visitIdFor(WECHAT, now + PaymentVisitTracker.VISIT_TTL_MS + 1L);
        assertNotEquals(first, expired);
    }

    @Test
    public void separatePackagesHaveSeparateVisits() {
        long now = 1_000_000L;
        String wx = PaymentVisitTracker.visitIdFor(WECHAT, now);
        String ali = PaymentVisitTracker.visitIdFor("com.eg.android.AlipayGphone", now);
        assertNotEquals(wx, ali);
        assertFalse(PaymentVisitTracker.hasActiveVisit("com.unknown.app", now));
        assertTrue(PaymentVisitTracker.hasActiveVisit(WECHAT, now));
        assertFalse(PaymentVisitTracker.hasActiveVisit(WECHAT, now + PaymentVisitTracker.VISIT_TTL_MS + 1L));
    }

    @Test
    public void visitTagContainsPackageAndId() {
        String tag = PaymentVisitTracker.visitTag(WECHAT, 1_000_000L);
        assertTrue(tag.startsWith(WECHAT + "@"));
        assertEquals(tag, PaymentVisitTracker.visitTag(WECHAT, 1_000_500L));
    }

    @Test
    public void backwardClockJumpStartsFreshVisitInsteadOfReusingFutureVisit() {
        String future = PaymentVisitTracker.visitIdFor(WECHAT, 10_000_000L);
        String afterRollback = PaymentVisitTracker.visitIdFor(WECHAT, 1_000_000L);
        assertNotEquals(future, afterRollback);
    }
}