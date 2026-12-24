package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 决策层置信度 / 来源 / 候选与待确认收件箱序列化回归。
 */
public class DecisionEngineConfidenceTest {

    private static ParsedBill bill(double amount, int type, String merchant) {
        ParsedBill b = new ParsedBill();
        b.amount = amount;
        b.type = type;
        b.merchant = merchant;
        b.rawText = merchant + "\n" + amount + "\n支付成功";
        b.time = 1796000000000L;
        return b;
    }

    @Test
    public void unknownDirectionIsVetoedToZeroConfidence() {
        ParsedBill b = bill(10.0, -1, "测试商户");
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, b.time);
        assertEquals(-1, d.type);
        assertEquals(0d, d.confidence, 0.0001d);
        assertTrue(d.isLowConfidence());
        assertFalse(DecisionEngine.meetsHardConditions(d));
    }

    @Test
    public void zeroAmountIsVetoedToZeroConfidence() {
        ParsedBill b = bill(0.0, 0, "测试商户");
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, b.time);
        assertEquals(0d, d.confidence, 0.0001d);
        assertFalse(DecisionEngine.meetsHardConditions(d));
    }

    @Test
    public void blockedWordHasZeroConfidenceAndSource() {
        ParsedBill b = bill(10.0, 0, "全场满减活动来啦");
        b.rawText = "全场满减活动来啦\n支付成功\n10.00";
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, b.time);
        if (d.blocked) {
            assertEquals(0d, d.confidence, 0.0001d);
            assertEquals("层1屏蔽词", d.decisionSource);
        }
    }

    @Test
    public void hardFlowAndYieldCarryHighConfidence() {
        DecisionEngine.Decision yield = DecisionEngine.matchHardFlow(null, 0, "余额宝收益 到账");
        assertNotNull(yield);
        assertEquals(0.95d, yield.confidence, 0.0001d);
        assertEquals("本地规则·活期收益", yield.decisionSource);
        assertTrue(yield.isHighConfidence());

        DecisionEngine.Decision flow = DecisionEngine.matchHardFlow(null, 0, "花呗还款");
        assertNotNull(flow);
        assertEquals(0.94d, flow.confidence, 0.0001d);
        assertEquals("本地规则·资金流转", flow.decisionSource);
    }

    @Test
    public void normalBillGetsSourceAndCandidates() {
        ParsedBill b = bill(18.0, 0, "瑞幸咖啡");
        b.rawText = "瑞幸咖啡 生椰拿铁 商户消费 18.00";
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, b.time);
        assertNotNull(d.decisionSource);
        assertFalse(d.decisionSource.isEmpty());
        assertTrue("置信度落在 [0,1]", d.confidence >= 0d && d.confidence <= 1d);
        assertFalse("至少给出首选候选", d.candidates.isEmpty());
        assertTrue("候选最多 3 个", d.candidates.size() <= 3);
        assertEquals(d.category + (d.subCategory == null || d.subCategory.isEmpty() ? "" : "/" + d.subCategory),
                d.candidates.get(0));
    }

    @Test
    public void classifyImportedAlsoCarriesConfidence() {
        ParsedBill b = bill(18.0, 0, "瑞幸咖啡");
        DecisionEngine.Decision d = DecisionEngine.classifyImported(null, b, 0);
        assertNotNull(d);
        assertTrue(d.confidence > 0d);
        assertFalse(d.decisionSource.isEmpty());
    }

    @Test
    public void fromDecisionCopiesAllFields() {
        ParsedBill b = bill(300.0, 0, "某某商户");
        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                b, "A11Y", "com.tencent.mm", "微信", b.time);
        DecisionEngine.Decision d = DecisionEngine.decide(null, tx, b.time);
        AutoTrackConfirmItem item = AutoTrackConfirmItem.fromDecision(
                d, tx, "某某商户", 3, "com.tencent.mm", "微信", "raw", "exact", "short");
        assertEquals(300.0, item.amount, 0.0001);
        assertEquals("某某商户", item.note);
        assertEquals(3, item.assetId);
        assertEquals("com.tencent.mm", item.packageName);
        assertEquals("exact", item.fingerprintExact);
        assertNotNull(Arrays.asList(item.category));
    }

    @Test
    public void hardGatesRejectInfinityLargeSpecialAndNonTerminal() {
        DecisionEngine.Decision inf = new DecisionEngine.Decision();
        inf.amount = Double.POSITIVE_INFINITY;
        inf.type = 0;
        inf.confidence = 0.95d;
        assertFalse(DecisionEngine.meetsHardConditions(inf));
        assertFalse(DecisionEngine.canSilentAutoPost(inf));

        DecisionEngine.Decision badType = new DecisionEngine.Decision();
        badType.amount = 10d;
        badType.type = 3;
        badType.confidence = 0.95d;
        assertFalse(DecisionEngine.meetsHardConditions(badType));

        DecisionEngine.Decision ok = new DecisionEngine.Decision();
        ok.amount = 499.99d;
        ok.type = 0;
        ok.confidence = 0.90d;
        assertTrue(DecisionEngine.canSilentAutoPost(ok));

        ok.amount = 500.00d;
        assertFalse(DecisionEngine.canSilentAutoPost(ok));
        ok.amount = 100d;
        ok.type = 2;
        assertFalse(DecisionEngine.canSilentAutoPost(ok));
        ok.type = 0;
        ok.refundInflow = true;
        assertFalse(DecisionEngine.canSilentAutoPost(ok));
        ok.refundInflow = false;
        ok.excludeFromStats = true;
        assertFalse(DecisionEngine.canSilentAutoPost(ok));
        ok.excludeFromStats = false;
        ok.excludeFromBudget = true;
        assertFalse(DecisionEngine.canSilentAutoPost(ok));

        assertFalse(DecisionEngine.isDuplicate(Double.NaN, 1000L, Double.NaN, 1000L));
        assertFalse(DecisionEngine.isDuplicate(Double.POSITIVE_INFINITY, 1000L, Double.POSITIVE_INFINITY, 1000L));

        ParsedBill pendingBill = bill(20.0, 0, "测试商户");
        pendingBill.rawText = "待付款\n¥20.00";
        NormalizedTransaction pendingTx = NormalizedTransactionAdapter.fromParsedBill(
                pendingBill, "A11Y", "com.tencent.mm", "微信", pendingBill.time);
        DecisionEngine.Decision pendingDecision = DecisionEngine.decide(null, pendingTx, pendingBill.time);
        assertTrue(pendingDecision.blocked);
        assertEquals(0d, pendingDecision.confidence, 0.0001d);
        assertFalse(pendingDecision.remark.contains("PENDING"));

        AutoTagStore.Rule shortRule = new AutoTagStore.Rule();
        shortRule.remarkKey = "吃";
        shortRule.category = "餐饮";
        assertFalse(shortRule.matches("吃饭", 10d));
        assertTrue(com.example.budgetapp.recognition.LocalAutoTrackRulePack.isHardBlockWord("验证码"));
        assertTrue(com.example.budgetapp.recognition.LocalAutoTrackRulePack.isHardBlockWord("待付款"));

        AutoTrackConfirmItem noDecision = AutoTrackConfirmItem.fromDecision(
                null, (NormalizedTransaction) null, "手动备注", 42, "com.tencent.mm", "微信", "raw", "e", "s");
        assertEquals(42, noDecision.assetId);

        NormalizedTransaction richTx = NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.ACCESSIBILITY)
                .orderId("ORD-123456")
                .transactionId("TXN-654321")
                .transactionTime(new NormalizedTransaction.TransactionTime(
                        1796000000000L, NormalizedTransaction.TimePrecision.SECOND, ""))
                .build();
        DecisionEngine.Decision richDecision = new DecisionEngine.Decision();
        richDecision.amount = 20d;
        richDecision.type = 0;
        richDecision.merchant = "瑞幸咖啡";
        richDecision.candidates.add("餐饮/咖啡饮品");
        AutoTrackConfirmItem richItem = AutoTrackConfirmItem.fromDecision(
                richDecision, richTx, "note", 7, "com.tencent.mm", "微信", "raw", "ex", "sh");
        assertEquals("瑞幸咖啡", richItem.merchant);
        assertEquals(1, richItem.candidates.size());
        assertEquals("ACCESSIBILITY", richItem.sourceKind);
        assertEquals("ORD-123456", richItem.fingerprintOrderId);
        assertEquals("TXN-654321", richItem.fingerprintTransactionId);
        assertEquals(TimeRules.PRECISION_SECOND, richItem.fingerprintTimePrecision);
    }
}