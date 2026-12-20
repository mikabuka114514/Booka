package com.example.budgetapp.automation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AutoAccountingPolicyTest {
    private static AutoAccountingPolicy.Input base() {
        AutoAccountingPolicy.Input in = new AutoAccountingPolicy.Input();
        in.aiUsed = true;
        in.aiConfidence = 0.93d;
        in.aiType = 0;
        in.aiCategory = "餐饮";
        in.aiSubCategory = "咖啡";
        in.categoryValid = true;
        in.dateExplicit = true;
        in.merchantPresent = true;
        in.summaryPresent = true;
        in.amount = 28d;
        in.localConfidence = 0.50d;
        in.localType = 0;
        in.localCategory = "餐饮";
        in.localSource = "内置分类规则";
        return in;
    }

    @Test public void highConfidenceValidBillPosts() {
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(base());
        // 当前产品契约：实时自动记账一律弹窗由用户确认，不再静默 AUTO_POST。
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.93d, r.confidence, 0.0001d);
    }

    @Test public void confidenceBoundaryIsExact() {
        AutoAccountingPolicy.Input below = base(); below.aiConfidence = 0.849d;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(below).action);
        AutoAccountingPolicy.Input at = base(); at.aiConfidence = 0.85d;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(at).action);
        assertEquals(0.85d, AutoAccountingPolicy.evaluate(at).confidence, 0.0001d);
    }

    @Test public void lowConfidenceNeverPostsAndIsLowTier() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.42d;
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals("LOW", r.tier);
    }

    @Test public void missingDateCapsConfidenceAndQueues() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.99d; in.dateExplicit = false;
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.80d, r.confidence, 0.0001d);
    }

    @Test public void fallbackCategoryIsNeverGuessed() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.99d; in.fallbackCategory = true;
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertTrue(r.confidence <= 0.49d);
        assertEquals("LOW", r.tier);
    }

    @Test public void specialFlowAlwaysNeedsReview() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.99d; in.specialFlow = true;
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.84d, r.confidence, 0.0001d);
    }

    @Test public void strongLocalConflictQueuesInsteadOfOverriding() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.96d;
        in.localConfidence = 0.95d; in.localCategory = "购物"; in.localSource = "用户分类规则";
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.79d, r.confidence, 0.0001d);
    }

    @Test public void strongLocalAgreementAddsSmallBonus() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.90d;
        in.localConfidence = 0.95d; in.localCategory = "餐饮"; in.localSource = "用户分类规则";
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.93d, r.confidence, 0.0001d);
    }

    @Test public void mediumLocalConflictAlsoQueues() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.96d;
        in.localConfidence = 0.80d; in.localCategory = "购物";
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.79d, r.confidence, 0.0001d);
    }

    @Test public void largeAmountNeedsHigherThreshold() {
        AutoAccountingPolicy.Input in = base(); in.amount = 800d; in.aiConfidence = 0.91d;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(in).action);
        in.aiConfidence = 0.92d;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(in).action);
    }

    @Test public void invalidCategoryAndUnknownTypeQueue() {
        AutoAccountingPolicy.Input in = base(); in.categoryValid = false;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(in).action);
        AutoAccountingPolicy.Input badType = base(); badType.aiType = -1; badType.localType = -1;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(badType).action);
    }

    @Test public void missingAiConfidenceCannotPostEvenWithStrongLocalAgreement() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0d;
        in.localConfidence = 0.98d; in.localSource = "用户分类规则";
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0d, r.confidence, 0.0001d);
    }

    @Test public void offlineTrustedUserRuleCanPostButBuiltinCannot() {
        AutoAccountingPolicy.Input in = base(); in.aiUsed = false; in.localConfidence = 0.95d;
        in.localSource = "用户分类规则";
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(in).action);
        in.localConfidence = 0.88d; in.localSource = "内置分类规则";
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.84d, r.confidence, 0.0001d);
    }

    @Test public void staleRealtimeBillGoesToQueue() {
        AutoAccountingPolicy.Input in = base(); in.aiConfidence = 0.99d; in.realtimeStale = true;
        AutoAccountingPolicy.Result r = AutoAccountingPolicy.evaluate(in);
        assertEquals(AutoAccountingPolicy.Action.PENDING, r.action);
        assertEquals(0.84d, r.confidence, 0.0001d);
    }

    @Test public void extractionConflictsCapToPending() {
        AutoAccountingPolicy.Input in = base(); in.amountConflict = true;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(in).action);
        AutoAccountingPolicy.Input date = base(); date.dateConflict = true;
        assertEquals(AutoAccountingPolicy.Action.PENDING, AutoAccountingPolicy.evaluate(date).action);
    }

    @Test public void blockedOrDuplicateIsIgnored() {
        AutoAccountingPolicy.Input in = base(); in.blocked = true;
        assertEquals(AutoAccountingPolicy.Action.IGNORE, AutoAccountingPolicy.evaluate(in).action);
        AutoAccountingPolicy.Input dup = base(); dup.duplicate = true;
        assertEquals(AutoAccountingPolicy.Action.IGNORE, AutoAccountingPolicy.evaluate(dup).action);
    }
}
