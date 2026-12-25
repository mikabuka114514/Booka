package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.recognition.LocalAutoTrackRulePack;
import com.example.budgetapp.recognition.RecognitionRulePack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * 离线自动记账规则引擎深度审查（P0 / P1 / P2）修复后的回归用例。
 * 纯逻辑路径（不依赖 Android Context）。
 */
public class AutoTrackAuditFixTest {

    /** 2026-12-18 15:00:00 +08:00，确保用例里的 2026-12-18 12:3x 不是“未来时间”。 */
    private static final long NOW = 1_797_577_200_000L;

    private static ChannelRule wechat() {
        return ChannelRouter.route("com.tencent.mm", null);
    }

    private static ChannelRule alipay() {
        return ChannelRouter.route("com.eg.android.AlipayGphone", null);
    }

    private static ParsedBill parse(ChannelRule rule, String text) {
        List<String> lines = Arrays.asList(text.split("\n"));
        return ParsedBill.Parser.parse(rule, text, lines);
    }

    // ==================== P0-1 / P1-1：方向三态与状态词锁定 ====================

    @Test
    public void p0_1_decideDoesNotOverrideParsedIncomeWithUnknownType() {
        ParsedBill bill = parse(wechat(), "你已收款\n¥100.00");
        assertTrue(bill.isValid());
        assertEquals(1, bill.type);

        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, NOW);
        assertEquals("收入账单不得被无类型分类结果翻回支出", 1, d.type);
    }

    @Test
    public void p1_1_stateLockedBillCannotBeFlippedByCategoryLayer() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 100.0;
        bill.type = 0;
        bill.matchedState = "支付成功";
        bill.rawText = "个税退税 100元";
        DecisionEngine.Decision locked = DecisionEngine.decide(null, bill, NOW);
        assertEquals("命中明确支出状态词时分类层不得翻转方向", 0, locked.type);

        bill.matchedState = "";
        DecisionEngine.Decision unlocked = DecisionEngine.decide(null, bill, NOW);
        assertEquals("无状态词时个税退税应纠正为收入", 1, unlocked.type);
        assertEquals("退款", unlocked.category);
        assertEquals("退税退费", unlocked.subCategory);
    }

    // ==================== P0-2：退款冲正走资金流转分类且透传 refundInflow ====================

    @Test
    public void p0_2_refundFlowSetsRefundInflowAndMapsToPresetTree() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 28.50;
        bill.type = 0;
        bill.matchedState = "退款成功";
        bill.rawText = "淘宝 退款成功 ￥28.50";

        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, NOW);
        assertTrue("退款流入需透传给入库层做资产加回", d.refundInflow);
        assertTrue("退款不计入收支统计", d.excludeFromStats);
        assertEquals("往来冲正/退款冲正应映射到预设树分类", "杂项", d.category);
        assertEquals("其他支出", d.subCategory);
    }

    @Test
    public void p0_2b_refundInflowIsNotSetForNormalExpense() {
        ParsedBill bill = parse(wechat(), "支付成功\n-¥28.50\n收款方 益禾堂");
        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, NOW);
        assertFalse(d.refundInflow);
        assertFalse(d.excludeFromStats);
    }

    // ==================== P0-3：退款入口页不得被层 1/层 2 误拦截 ====================

    @Test
    public void p0_3_refundUiPagesAreNotTreatedAsFlow() {
        assertNull(LocalAutoTrackRulePack.matchFlow("申请退款"));
        assertNull(LocalAutoTrackRulePack.matchFlow("退款详情\n退款说明\n申请时间 2026-12-18"));
        assertNull(LocalAutoTrackRulePack.matchFlow("退款原因 不喜欢\n退款规则 7天无理由"));

        LocalAutoTrackRulePack.Result real = LocalAutoTrackRulePack.matchFlow("退款成功 ￥28.50");
        assertNotNull(real);
        assertEquals(LocalAutoTrackRulePack.Kind.REFUND, real.kind);
    }

    @Test
    public void p0_3b_alipayXiaohebaoTransferIsInternalTransfer() {
        String raw = "支付宝小荷包(邓振轩的小荷包)\n-28.00\n交易成功\n创建时间\n2026-12-12 15:55:17\n"
                + "付款方式\n建设银行储蓄卡(4085)\n对方账户\n支付宝小荷包(邓振轩的小荷包)\n"
                + "服务详情\n支付宝小荷包-转入\n小荷包名称:邓振轩的小荷包";
        LocalAutoTrackRulePack.Result flow = LocalAutoTrackRulePack.matchFlow(raw);
        assertNotNull("支付宝小荷包-转入应命中内部转账规则", flow);
        assertEquals(LocalAutoTrackRulePack.Kind.TRANSFER, flow.kind);

        ParsedBill bill = new ParsedBill();
        bill.amount = 28.0;
        bill.type = 0;
        bill.merchant = "支付宝小荷包(邓振轩的小荷包)";
        bill.rawText = raw;
        bill.channel = alipay();
        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, NOW);
        assertEquals("小荷包转入不得按消费支出处理", 2, d.type);
        assertEquals("内部转账", d.category);
    }

    @Test
    public void p0_3b_genericTransferKeepsIncomeDirection() {
        // 普通支付宝转账/红包入账（闲鱼 +10.00）不能被当成内部资产互转
        String raw = "杭州闲鱼信息技术有限公司\n+10.00\n交易成功\n创建时间\n2026-12-18 19:03:53\n"
                + "转账备注\nbenefit_1263832001\n对方账户\n杭州闲鱼信息技术有限公司\n账单分类\n转账红包";
        assertNull(LocalAutoTrackRulePack.matchFlow(raw));

        ParsedBill bill = new ParsedBill();
        bill.amount = 10.0;
        bill.type = 1;
        bill.merchant = "杭州闲鱼信息技术有限公司";
        bill.rawText = raw;
        bill.transferEvidence = true;
        bill.channel = alipay();
        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, NOW);
        assertEquals("普通转账入账应保持收入方向", 1, d.type);
    }

    @Test
    public void p0_3b_xiaohebaoPaymentIsNotTransfer() {
        // 用「小荷包」付款给商户仍是普通消费，不能因为出现“小荷包”就误判成内部转账
        assertNull(LocalAutoTrackRulePack.matchFlow(
                "支付成功\n-5.00\n收款方 蜜雪冰城\n付款方式 支付宝小荷包"));
    }

    @Test
    public void p1_6_blockWordLineAware() {
        assertNotNull("短标题行仍应命中泛屏蔽词", LocalAutoTrackRulePack.matchBlockWord("限时抢购"));
        assertNull("长促销正文不得被泛屏蔽词误杀",
                LocalAutoTrackRulePack.matchBlockWord("限时抢购 全场5折 满199减100 点击查看详情 立即参与活动 不要错过好价"));
        assertNotNull("强屏蔽词在长行中仍须拦截",
                LocalAutoTrackRulePack.matchBlockWord("温馨提示：您的订单支付失败，请更换支付方式重新付款，详情查看订单页面"));
    }

    @Test
    public void p1_6b_balanceInsufficientAutoSwitchCompletedNotBlocked() {
        String wechatSingleLine = "三明学院-南区第一食堂\n-7.00\n当前状态 支付成功\n"
                + "支付方式 招商银行储蓄卡(0056)\n"
                + "支付说明 优先支付方式零钱余额不足，已自动更换支付方式完成支付";
        assertNull("已自动更换支付方式完成支付不应被余额不足硬阻断",
                LocalAutoTrackRulePack.matchBlockWord(wechatSingleLine));

        String wechatWrappedTwoLines = "三明学院-南区第一食堂\n-7.00\n当前状态 支付成功\n"
                + "支付方式 招商银行储蓄卡(0056)\n"
                + "支付说明 优先支付方式零钱余额不足，已自动更换\n支付方式完成支付";
        assertNull("折行后的自动更换支付方式完成支付不应被误杀",
                LocalAutoTrackRulePack.matchBlockWord(wechatWrappedTwoLines));

        String alipaySwitched = "交易详情\n-18.50\n交易成功\n"
                + "付款方式 招商银行储蓄卡(0056)\n"
                + "支付说明 余额不足，已自动切换付款方式完成支付";
        assertNull("支付宝自动切换付款方式完成支付不应被误杀",
                LocalAutoTrackRulePack.matchBlockWord(alipaySwitched));

        assertEquals("无成交事实词的余额不足仍须拦截", "余额不足",
                LocalAutoTrackRulePack.matchBlockWord("优先支付方式零钱余额不足"));
        assertEquals("余额不足且未完成更换仍须拦截", "余额不足",
                LocalAutoTrackRulePack.matchBlockWord("支付成功 10.00\n您的零钱余额不足，请充值"));
        assertNotNull("真正的余额不足支付失败仍须拦截",
                LocalAutoTrackRulePack.matchBlockWord("支付成功 10.00\n零钱余额不足，支付失败，请更换支付方式重新付款"));
    }

    // ==================== P0-4 / P1-1：三态状态词解析（收入 / 支出 / 流转） ====================

    @Test
    public void p0_4_stateWordsMapToThreeStates() {
        ParsedBill income = parse(wechat(), "你已收款\n¥100.00");
        assertTrue(income.isValid());
        assertEquals("收款应为收入", 1, income.type);

        ParsedBill transfer = parse(wechat(), "充值成功\n-¥50.00");
        assertTrue(transfer.isValid());
        assertEquals("充值成功应为资金流转（不计收支）", 2, transfer.type);

        ParsedBill flow = parse(wechat(), "提现成功\n-¥100.00");
        assertTrue(flow.isValid());
        assertEquals("提现成功应为资金流转", 2, flow.type);

        ParsedBill expense = parse(alipay(), "支付成功\n-¥28.50");
        assertTrue(expense.isValid());
        assertEquals("支付成功应为支出", 0, expense.type);
    }

    @Test
    public void p1_1_twoStateWordsPrefersStrongerState() {
        ParsedBill bill = parse(wechat(), "支付成功\n退款成功\n-¥28.50");
        assertTrue(bill.isValid());
        assertEquals("同行同时出现支付成功与退款成功时按更高优先级词判为收入", 1, bill.type);
    }

    // ==================== P0-5 / P1-2：时间精度与指纹 ====================

    @Test
    public void p0_5_timeRulesPrecision() {
        long[] none = TimeRules.parseBillTimeWithPrecision(Arrays.asList("支付成功", "¥28.50"), NOW);
        assertEquals(TimeRules.PRECISION_NONE, none[1]);

        long[] date = TimeRules.parseBillTimeWithPrecision(Arrays.asList("交易时间 2026-12-18"), NOW);
        assertEquals(TimeRules.PRECISION_DATE, date[1]);
        assertTrue(date[0] > 0);

        long[] minute = TimeRules.parseBillTimeWithPrecision(Arrays.asList("支付时间 2026-12-18 12:30"), NOW);
        assertEquals(TimeRules.PRECISION_MINUTE, minute[1]);

        long[] second = TimeRules.parseBillTimeWithPrecision(Arrays.asList("支付时间 2026-12-18 12:30:45"), NOW);
        assertEquals(TimeRules.PRECISION_SECOND, second[1]);
    }

    @Test
    public void p1_2_parseBillWithDateOnlyCannotBeStaleKilled() {
        ParsedBill bill = parse(wechat(), "支付成功\n-¥28.50\n支付时间 2026-12-18");
        assertTrue(bill.isValid());
        assertEquals(TimeRules.PRECISION_DATE, bill.timePrecision);
        assertFalse("日期级时间不得被 10 分钟陈旧熔断误杀",
                DecisionEngine.isStaleBill(bill.time, bill.time + 60_000L, bill.timePrecision >= TimeRules.PRECISION_MINUTE));

        ParsedBill second = parse(wechat(), "支付成功\n-¥28.50\n支付时间 2026-12-18 12:30:45");
        assertEquals(TimeRules.PRECISION_SECOND, second.timePrecision);
        assertTrue(DecisionEngine.isStaleBill(second.time, second.time + 11 * 60_000L, true));
        assertFalse(DecisionEngine.isStaleBill(second.time, second.time + 5 * 60_000L, true));
    }

    // ==================== P1-4：聚合支付多层壳剥离 ====================

    @Test
    public void p1_4_stripMerchantShellsHandlesMultiLayer() {
        assertEquals("某某药房",
                LocalAutoTrackRulePack.stripMerchantShells(LocalAutoTrackRulePack.normalize("支付宝-美团-某某药房")));
        assertEquals("乡村基",
                LocalAutoTrackRulePack.stripMerchantShells(LocalAutoTrackRulePack.normalize("微信支付-美团外卖-乡村基")));
        assertEquals("张三便利店",
                LocalAutoTrackRulePack.stripMerchantShells(LocalAutoTrackRulePack.normalize("微信支付-收钱吧-张三便利店")));
        assertEquals("瑞幸咖啡",
                LocalAutoTrackRulePack.stripMerchantShells(LocalAutoTrackRulePack.normalize("支付宝中国-瑞幸咖啡")));
    }

    // ==================== P1-5：重复判定区分方向 / 账户 ====================

    @Test
    public void p1_5_isDuplicateDistinguishesTypeAndAsset() {
        assertTrue(DecisionEngine.isDuplicate(28.5, NOW, 0, 1, 28.5, NOW - 3000L, 0, 1));
        assertFalse("相反方向不算重复", DecisionEngine.isDuplicate(28.5, NOW, 1, 1, 28.5, NOW - 3000L, 0, 1));
        assertFalse("不同账户不算重复", DecisionEngine.isDuplicate(28.5, NOW, 0, 2, 28.5, NOW - 3000L, 0, 1));
        // 旧 4 参仍保持金额+时间语义
        assertTrue(DecisionEngine.isDuplicate(28.5, NOW, 28.5, NOW - 3000L));
        assertFalse(DecisionEngine.isDuplicate(28.5, NOW, 28.5, NOW - 120_000L));
    }

    // ==================== P1-8：两轮电动车 / 共享电单车 / 汽车充电分流 ====================

    @Test
    public void p1_8_electricBikeChargingAndSharingPriority() {
        LocalAutoTrackRulePack.Match bikeCharge = LocalAutoTrackRulePack.matchLayer5("特来电 电动车扫码充电", 0, null, null);
        assertNotNull(bikeCharge);
        assertEquals("城市交通", bikeCharge.category);
        assertEquals("电动车充换电", bikeCharge.subCategory);

        LocalAutoTrackRulePack.Match carCharge = LocalAutoTrackRulePack.matchLayer5("特来电 充电桩 停车", 0, null, null);
        assertNotNull(carCharge);
        assertEquals("私家车", carCharge.category);
        assertEquals("新能源充换电", carCharge.subCategory);

        LocalAutoTrackRulePack.Match sharedBike = LocalAutoTrackRulePack.matchLayer6OrFallback("哈啰出行 助力车 骑行", 0, null, null);
        assertNotNull(sharedBike);
        assertEquals("城市交通", sharedBike.category);
        assertEquals("共享电单车", sharedBike.subCategory);

        // B-09：哈啰出行已从层 4 下沉到层 6，由上下文词细分共享电单车 / 电动车充换电。
        LocalAutoTrackRulePack.Match bikeSwap = LocalAutoTrackRulePack.matchLayer6OrFallback("哈啰出行 电动车 换电 套餐", 0, null, null);
        assertNotNull(bikeSwap);
        assertEquals("城市交通", bikeSwap.category);
        assertEquals("电动车充换电", bikeSwap.subCategory);
    }

    // ==================== P1-9：NBSP / 零宽字符 ====================

    @Test
    public void p1_9_nbspAndZeroWidthDoNotBreakAmountOrState() {
        String text = "支付成功\n\u200B¥\u00A028.50\n商户名称\uFF1A益禾堂";
        List<String> lines = Arrays.asList(text.split("\n"));
        ParsedBill bill = ParsedBill.Parser.parse(wechat(), text, lines);
        assertTrue(bill.isValid());
        assertEquals(28.50d, bill.amount, 0.001d);
        assertEquals(0, bill.type);
    }

    // ==================== P2-2：金额符号与长数字 ====================

    @Test
    public void p2_2_amountKeepsNegativeSignAndAcceptsLongYuanAmounts() {
        List<AmountRules.AmountCandidate> negative = AmountRules.findAmountCandidates(Arrays.asList("-28.50元"));
        assertFalse(negative.isEmpty());
        assertTrue(negative.get(0).negativeSign);
        assertEquals(28.50d, negative.get(0).value, 0.001d);

        List<AmountRules.AmountCandidate> plainNegative = AmountRules.findAmountCandidates(Arrays.asList("-¥28.50"));
        assertFalse(plainNegative.isEmpty());
        assertTrue(plainNegative.get(0).negativeSign);

        List<AmountRules.AmountCandidate> longAmount = AmountRules.findAmountCandidates(Arrays.asList("实付 1000000元"));
        assertFalse(longAmount.isEmpty());
        assertEquals(1000000d, longAmount.get(0).value, 0.001d);
    }

    // ==================== P2-3：余额字段行 / 售后入口行不进入分类信号 ====================

    @Test
    public void p2_3_categorySignalDropsBalanceAndRefundEntryLines() {
        String signal = RecognitionRulePack.buildCategorySignalText(
                "余额宝\n余额：100.00\n申请退款\n退款详情\n瑞幸咖啡");
        assertTrue("钱包名余额宝必须保留", signal.contains("余额宝"));
        assertFalse("余额字段行不得进入分类信号", signal.contains("余额："));
        assertFalse("退款入口行不得进入分类信号", signal.contains("申请退款"));
        assertTrue(signal.contains("瑞幸咖啡"));
    }

    // ==================== P2-6：短信规则默认方向未知 ====================

    @Test
    public void p2_6_smsRuleDefaultsToUnknownDirectionAndCachesSegments() {
        SmsRuleEngine.Rule rule = new SmsRuleEngine.Rule();
        assertEquals("未标注方向的规则不得默认为支出", -1, rule.direction);
        rule.bank = "测试银行";
        rule.fieldCodes = "b;1";
        rule.template = "您尾号1234的账户#x;支出人民币#x;元";

        List<String> segs1 = rule.segments();
        List<String> segs2 = rule.segments();
        assertTrue("模板分段应惰性缓存复用", segs1 == segs2);

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(
                Arrays.asList(rule), "您尾号1234的账户支出人民币28.50元");
        assertNotNull(m);
        assertEquals(28.50d, m.amount, 0.001d);
        assertEquals(-1, m.direction);
    }

    // ==================== P2-7：商户重复段折叠 ====================

    @Test
    public void p2_7_merchantRepeatedSegmentCollapse() {
        assertEquals("禧邻安便利店-消费", MerchantNameFilter.sanitize("禧邻安便利店-禧邻安便利店-消费"));
        assertEquals("禧邻安便利店", MerchantNameFilter.sanitize("禧邻安便利店-禧邻安便利店"));
    }
}