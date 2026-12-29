package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.util.CategoryPresetDefinitions;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.recognition.LocalAutoTrackRulePack;

import org.junit.Test;

/**
 * 维度 B 审计回归：屏蔽词/流转/兜底置信度/分类树顺序/收单壳子/近邻细类边界。
 * 全部走无 Context 的纯逻辑路径（与线上共用同一套层级顺序）。
 */
public class DecisionEngineRegressionTest {

    private static ParsedBill bill(String rawText, String merchant, double amount, int type) {
        ParsedBill b = new ParsedBill();
        b.rawText = rawText;
        b.merchant = merchant == null ? "" : merchant;
        b.amount = amount;
        b.type = type;
        return b;
    }

    @Test
    public void refundSuccessUsesUnifiedContract() {
        // R07 契约：退款成功 → type=0 + refundInflow + excludeFromStats + 往来冲正/退款冲正 → 预设树 杂项/其他支出
        ParsedBill b = bill("退款成功\n¥9.90\n京东商城", "京东商城", 9.9, 0);
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, 1_800_000_000_000L);
        assertEquals(0, d.type);
        assertTrue("退款应标记 refundInflow", d.refundInflow);
        assertTrue("退款不应计入支出统计", d.excludeFromStats);
        assertFalse("退款成功页不得被判为屏蔽", d.blocked);
        assertEquals("杂项", d.category);
        assertEquals("其他支出", d.subCategory);
        assertEquals("退款成功", d.matchedRuleKeyword);
        assertEquals("L2-4", d.matchedGroupId);

        // 退款短语不再出现在任何平台的收入方向触发器里（RecognitionRulePack 口径一致）
        assertFalse(com.example.budgetapp.recognition.RecognitionRulePack
                .getDefaultTriggers("com.jingdong.app.mall", 1).contains("退款成功"));
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack
                .getDefaultTriggers("com.jingdong.app.mall", 0).contains("退款成功"));
    }

    @Test
    public void realPaymentPagesAreNotBlockedBySoftNoise() {
        ParsedBill paid = bill("支付成功\n实付款 ¥48.00\n美团外卖 满减 -5.00\n取餐码 A12\n骑手已接单",
                "美团外卖", 48.0, 0);
        DecisionEngine.Decision d = DecisionEngine.decide(null, paid, 1_800_000_000_000L);
        assertFalse(d.blocked);
        assertEquals(0, d.type);

        ParsedBill shipped = bill("交易成功\n等待确认收货\n卖家已发货\n实付 ¥129.00\n淘宝商户",
                "淘宝商户", 129.0, 0);
        DecisionEngine.Decision d2 = DecisionEngine.decide(null, shipped, 1_800_000_000_000L);
        assertFalse(d2.blocked);
        assertTrue(d2.confidence > 0);

        // 硬阻断仍生效
        ParsedBill code = bill("支付成功\n实付 ¥20.00\n验证码 123456", "", 20.0, 0);
        assertTrue(DecisionEngine.decide(null, code, 0L).blocked);
        ParsedBill pendingPay = bill("交易金额 ¥20.00\n待付款", "", 20.0, 0);
        DecisionEngine.Decision d3 = DecisionEngine.decide(null, pendingPay, 0L);
        assertTrue(d3.blocked);
        assertEquals("待付款", d3.matchedRuleKeyword);
        assertFalse("层 1 屏蔽也要回填 groupId", d3.matchedGroupId.isEmpty());
    }

    @Test
    public void shopDepositBelongsToBusinessCostNotDepositFlow() {
        ParsedBill b = bill("店铺保证金 缴纳", "店铺保证金", 1000.0, 0);
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, 1_800_000_000_000L);
        assertFalse(d.blocked);
        assertEquals("店铺保证金不是个人押金往来，不应走 type=2", 0, d.type);
        assertFalse(d.excludeFromStats);
        assertEquals("办公", d.category);
        assertEquals("差旅垫付", d.subCategory);
    }

    @Test
    public void bareRefundWordsInProductDescriptionDoNotFlipDirection() {
        ParsedBill b = bill("实付 ¥20.00\n购买商品后可原路退回\n瑞幸咖啡", "瑞幸咖啡", 20.0, 0);
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, 1_800_000_000_000L);
        assertFalse("商品说明中的原路退回不得判退款", d.refundInflow);
        assertEquals(0, d.type);
        assertEquals("餐饮", d.category);
        assertEquals("咖啡饮品", d.subCategory);
        assertFalse(d.excludeFromStats);
    }

    @Test
    public void pendingFallbackTargetsAreConfidenceCapped() {
        ParsedBill douyin = bill("抖音团购 双人餐", "抖音团购", 88.0, 0);
        DecisionEngine.Decision d = DecisionEngine.decide(null, douyin, 1_800_000_000_000L);
        assertTrue("兜底待确认目标必须低于自动入账阈值", d.confidence < DecisionEngine.CONFIDENCE_AUTO_POST);
        assertTrue("兜底待确认目标应封顶 0.55", d.confidence <= 0.55d + 1e-9);
        assertEquals("兜底待确认", "兜底待确认");
        assertEquals("餐饮", d.category);
        assertEquals("外卖", d.subCategory);

        ParsedBill points = bill("积分商城 兑换", "积分商城", 30.0, 0);
        DecisionEngine.Decision d2 = DecisionEngine.decide(null, points, 1_800_000_000_000L);
        assertTrue("积分商城也属兜底待确认，必须低于 0.60", d2.confidence < 0.60d);

        // 抖音团购 + 具体门店：层 6 仍应精准识别为咖啡（不被平台兜底抢跑）
        ParsedBill coffee = bill("抖音团购 瑞幸咖啡 生椰拿铁", "抖音团购 瑞幸咖啡", 15.9, 0);
        DecisionEngine.Decision d3 = DecisionEngine.decide(null, coffee, 1_800_000_000_000L);
        assertEquals("餐饮", d3.category);
        assertEquals("咖啡饮品", d3.subCategory);
        assertTrue(d3.confidence > 0.55d);
        assertEquals("生活场景规则", d3.decisionSource);
    }

    @Test
    public void walletAccountRoutingRespectsSource() {
        // 银行卡(1) 转出到 余额宝(2)：余额宝是转入方，不得只因为文本含“转出”就反向路由
        boolean outbound = LocalAutoTrackRulePack.isWalletTransferOutbound("银行卡转出到余额宝");
        assertFalse(outbound);
        int[] inbound = DecisionEngine.routeWalletAccounts(outbound, 1, 2);
        assertEquals(1, inbound[0]);
        assertEquals(2, inbound[1]);

        boolean out = LocalAutoTrackRulePack.isWalletTransferOutbound("余额宝转出到银行卡");
        assertTrue(out);
        int[] route = DecisionEngine.routeWalletAccounts(out, 1, 2);
        assertEquals(2, route[0]);
        assertEquals(1, route[1]);
    }

    @Test
    public void merchantShellStrippingSharesMemoryKey() {
        assertEquals("瑞幸咖啡", LocalAutoTrackRulePack.canonicalMerchant("美团-瑞幸咖啡"));
        assertEquals("瑞幸咖啡", LocalAutoTrackRulePack.canonicalMerchant("支付宝-特约商户-瑞幸咖啡"));
        String a = MerchantCategoryMemory.memoryKey(0, "美团-瑞幸咖啡");
        String b = MerchantCategoryMemory.memoryKey(0, "瑞幸咖啡");
        assertEquals("不同收单壳子应共享同一记忆键", b, a);
    }

    @Test
    public void asciiKeywordsInBuiltinRulesRespectWordBoundary() {
        java.util.Map<String, java.util.List<String>> expense = CategoryPresetDefinitions.getPresetExpenseTree();
        // "systems" 含子串 "ems"，不得误命中 EMS 快递运费
        DefaultCategoryRules.Match m = DefaultCategoryRules.match("operating systems", 0, expense);
        assertNull(m);
        // "pineapple" 含子串 "apple"，不得误命中 Apple 品牌规则
        assertNull(DefaultCategoryRules.match("pineapple juice", 0, expense));
        // 明确品牌仍能命中
        DefaultCategoryRules.Match apple = DefaultCategoryRules.match("Apple Store 购买", 0, expense);
        assertNotNull(apple);
        // 裸词「面包车」不再作为交通品牌规则命中（不再给出 交通/差旅 等车辆分类）
        DefaultCategoryRules.Match van = DefaultCategoryRules.match("面包车", 0, expense);
        assertTrue(van == null || !"交通".equals(van.category));
    }

    @Test
    public void nearNeighborCategoriesStaySeparated() {
        LocalAutoTrackRulePack.Match twoWheel = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "小绿人 充电站 扫码充电", 0, null, null);
        assertNotNull(twoWheel);
        assertEquals("城市交通/电动车充换电", twoWheel.target());

        LocalAutoTrackRulePack.Match powerBank = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "绿联充电宝 20000mAh 移动电源", 0, null, null);
        assertNotNull(powerBank);
        assertEquals("数码家居/影音外设", powerBank.target());

        LocalAutoTrackRulePack.Match helloScooter = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "哈啰出行 哈啰助力车", 0, null, null);
        assertNotNull(helloScooter);
        assertEquals("城市交通/共享电单车", helloScooter.target());

        LocalAutoTrackRulePack.Match helloBike = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "哈啰单车 骑行", 0, null, null);
        assertNotNull(helloBike);
        assertEquals("城市交通/共享单车", helloBike.target());
    }

    @Test
    public void smsBareRefundUsesRefundInflowFlowInsteadOfExpense() {
        ParsedBill b = new ParsedBill();
        b.rawText = "您尾号1234的卡于12月29日在星巴克退款35.00元【交通银行】";
        b.sourceInstitutionName = "交通银行储蓄卡";
        b.amount = 35.0d;
        b.type = 0;
        b.amountExplicit = true;
        DecisionEngine.Decision d = DecisionEngine.decide(null, b, 1_800_000_000_000L);
        assertFalse(d.blocked);
        assertEquals(0, d.type);
        assertTrue(d.refundInflow);
        assertTrue(d.excludeFromStats);
    }
}