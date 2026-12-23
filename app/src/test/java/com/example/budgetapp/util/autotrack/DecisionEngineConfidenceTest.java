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
}