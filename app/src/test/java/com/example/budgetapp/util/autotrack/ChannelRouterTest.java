package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 路由与解析管道单元测试（不依赖 Android Context）。
 *
 * <p>渠道规则出处见 {@link ChannelRegistry} 各注册方法的注释
 * （附件1 R7 包名表、附件4 R2–R15 各 action 类门控）。</p>
 */
public class ChannelRouterTest {

    // ==================== 包名路由 ====================

    @Test
    public void route_wechat() {
        ChannelRule r = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(r);
        assertEquals("wechat", r.id);
        assertEquals("微信", r.displayName);
    }

    @Test
    public void route_alipay() {
        ChannelRule r = ChannelRouter.route("com.eg.android.AlipayGphone", null);
        assertNotNull(r);
        assertEquals("alipay", r.id);
    }

    @Test
    public void route_unionpay() {
        ChannelRule r = ChannelRouter.route("com.unionpay", null);
        assertNotNull(r);
        assertEquals("unionpay", r.id);
    }

    @Test
    public void route_returnsNullForUnsupportedPackage() {
        assertNull(ChannelRouter.route("com.example.unknown", null));
        assertNull(ChannelRouter.route(null, null));
        assertFalse(ChannelRouter.isSupported("com.example.unknown"));
    }

    @Test
    public void route_douyinLiteHasDedicatedChannel() {
        // 抖音极速版走独立渠道，不再和抖音主版共用一条规则
        ChannelRule main = ChannelRouter.route("com.ss.android.ugc.aweme", null);
        ChannelRule lite = ChannelRouter.route("com.ss.android.ugc.aweme.lite",
                "com.ss.android.ugc.aweme.main.MainActivity");
        assertNotNull(main);
        assertNotNull(lite);
        assertTrue(ChannelRouter.isSupported("com.ss.android.ugc.aweme.lite"));
        assertEquals("douyin", main.id);
        assertEquals("抖音", main.displayName);
        assertEquals("douyin_lite", lite.id);
        assertEquals("抖音极速版", lite.displayName);
        assertFalse(main.id.equals(lite.id));
    }

    @Test
    public void billEvidence_rejectsDouyinLiteVideoText() {
        ChannelRule lite = ChannelRouter.route("com.ss.android.ugc.aweme.lite", null);
        assertNotNull(lite);
        String videoText = "龙泡泡Wiki\n共507位角色\n收入\n+10.5";
        assertFalse("极速版视频文案不应命中账单信号", lite.hasBillSignal(videoText));
        ParsedBill noise = ParsedBill.Parser.parse(lite, videoText);
        assertFalse("缺少账单页证据的视频数字不能记账", noise.hasBillEvidence());

        // 极速版金币/签到任务页：即使出现「到账成功 + 金额」也必须整页跳过
        String coinTaskText = "金币到账成功\n+5000\n签到领金币";
        assertFalse("金币任务页不应命中账单信号", lite.hasBillSignal(coinTaskText));
        ParsedBill coin = ParsedBill.Parser.parse(lite, coinTaskText);
        assertFalse("金币任务页应判为无效账单", coin.isValid());
        // 主版规则不受极速版噪音词影响
        ChannelRule main = ChannelRouter.route("com.ss.android.ugc.aweme", null);
        assertNotNull(main);
        assertTrue(main.hasBillSignal("到账成功\n￥20.00"));
    }

    @Test
    public void billEvidence_rejectsVideoTextWithStrayAmount() {
        ChannelRule douyin = ChannelRouter.route("com.ss.android.ugc.aweme", null);
        assertNotNull(douyin);
        assertFalse("视频文案不应命中账单信号", douyin.hasBillSignal("龙泡泡Wiki\n共507位角色\n收入\n+10.5"));

        ParsedBill noise = ParsedBill.Parser.parse(douyin, "龙泡泡Wiki\n共507位角色\n收入\n+10.5");
        assertTrue("金额与方向本身能解析", noise.isValid());
        assertFalse("但缺少状态词/字段标签等账单页证据", noise.hasBillEvidence());

        String realPage = "支付成功\n￥10.50\n支付方式\n抖音支付\n交易时间\n2026-12-17 19:46";
        assertTrue(douyin.hasBillSignal(realPage));
        ParsedBill real = ParsedBill.Parser.parse(douyin, realPage);
        assertTrue(real.isValid());
        assertTrue(real.hasBillEvidence());
        assertEquals("支付成功", real.matchedState);
    }

    // ==================== 同包名多候选：按 Activity 择一 ====================

    @Test
    public void route_jdMallByActivityGate() {
        // 京东商城与京东金融同属 com.jd 前缀，靠 Activity 门控区分
        // 门控原串出处：附件4 R5（action/w 京东商城、action/i 京东金融）
        ChannelRule mall = ChannelRouter.route("com.jingdong.app.mall",
                "com.jd.lib.cashier.complete.view.CashierCompleteActivity");
        assertNotNull(mall);
        assertEquals("jd_mall", mall.id);

        ChannelRule finance = ChannelRouter.route("com.jd.jrapp",
                "com.jd.jrapp.bm.mainbox.main.MainActivity");
        assertNotNull(finance);
        assertEquals("jd_finance", finance.id);
    }

    @Test
    public void jdMall_containsOrderDetailKeywordsAndTerminalStates() {
        ChannelRule mall = ChannelRouter.route("com.jingdong.app.mall", null);
        assertNotNull(mall);
        assertEquals("jd_mall", mall.id);
        assertTrue(mall.isExpenseState("已完成"));
        assertTrue(mall.isExpenseState("交易完成"));
        assertTrue(mall.hasBillSignal("已完成\n实付款\n共减¥17.96\n合计 ¥15.04\n订单编号\n3701484012082585"));
        assertTrue(mall.hasBillSignal("交易完成\n先享后付\n合计 ¥0.01\n支付方式\n临近还款 京东白条\n支付时间\n下单时间"));
    }

    @Test
    public void pinduoduo_containsOrderDetailKeywordsAndStatuses() {
        ChannelRule pdd = ChannelRouter.route("com.xunmeng.pinduoduo", null);
        assertNotNull(pdd);
        assertEquals("pinduoduo", pdd.id);
        assertTrue(pdd.isExpenseState("已签收"));
        assertTrue(pdd.isExpenseState("待收货"));
        assertTrue(pdd.isExpenseState("待发货"));
        assertTrue(pdd.isExpenseState("已发货"));
        assertTrue(pdd.isExpenseState("已付款"));
        assertTrue(pdd.isExpenseState("交易完成"));
        assertTrue(pdd.hasBillSignal("已签收\n共优惠¥45\n实付：¥0.01 (免运费)\n订单编号： 261227-100000000000001"));
        assertFalse("预优惠价格标签不应作为强账单字段",
                pdd.hasBillSignal("合计拼单价\n¥45.01\n支付方式\n支付宝"));
    }

    @Test
    public void taobao_containsOrderDetailKeywordsAndStatuses() {
        ChannelRule taobao = ChannelRouter.route("com.taobao.taobao", null);
        assertNotNull(taobao);
        assertEquals("taobao", taobao.id);
        assertTrue(taobao.isExpenseState("交易成功"));
        assertTrue(taobao.isExpenseState("已签收,待确认收货"));
        assertTrue(taobao.isExpenseState("卖家已发货"));
        assertTrue(taobao.isExpenseState("买家已付款"));
        assertFalse(taobao.isExpenseState("待发货"));
        assertFalse(taobao.isExpenseState("已发货"));
        assertFalse(taobao.isExpenseState("运输中"));
        assertFalse(taobao.isExpenseState("待收货"));
        assertFalse(taobao.isExpenseState("部分退款成功"));
        assertFalse(taobao.hasBillSignal("我的淘宝\n待付款\n待发货\n待收货\n待评价\n退款/售后"));
        assertTrue(taobao.hasBillSignal("交易成功\n商品总价 共1件\n¥68.6\n店铺优惠\n-¥47\n实付款\n共减¥49.99\n¥18.61\n订单信息 共8项\n1000000000000000001"));
        ChannelRule tmall = ChannelRouter.route("com.tmall.wireless", null);
        assertNotNull(tmall);
        assertEquals("taobao", tmall.id);
    }

    @Test
    public void meituan_containsGroupBuyOrderDetailKeywordsAndStatuses() {
        ChannelRule meituan = ChannelRouter.route("com.sankuai.meituan", null);
        assertNotNull(meituan);
        assertEquals("meituan", meituan.id);
        assertTrue(meituan.isExpenseState("已使用"));
        assertTrue(meituan.isExpenseState("已核销"));
        assertFalse("待使用不应作为通用渠道状态词，避免误命中美团「我的」页",
                meituan.isExpenseState("待使用"));
        assertTrue(meituan.hasBillSignal("已使用\n实付 ¥4.33>\n团购详情\n1190 家适用门店>"));
        assertFalse("我的/个人页不含团购详情账单字段不应命中强账单信号",
                meituan.hasBillSignal("我的\n待付款\n待使用\n待评价\n退款/售后"));

        ChannelRule waimai = ChannelRouter.route("com.sankuai.meituan.takeoutnew", null);
        assertNotNull(waimai);
        assertEquals("meituan", waimai.id);
        assertTrue(waimai.isExpenseState("订单已完成"));
        assertTrue(waimai.isExpenseState("已送达"));
        assertTrue(waimai.isExpenseState("配送中"));
        assertTrue(waimai.hasBillSignal("订单已完成\n实付 ¥29.00\n配送费 ¥4.00\n打包费 ¥2.00\n订单号码 4012345678901234"));
        assertFalse("美团外卖我的页不应命中强账单信号",
                waimai.hasBillSignal("我的\n待付款\n待使用\n待评价\n退款/售后"));
    }

    @Test
    public void route_multipleCandidatesFallBackToFirst() {
        // 同一包名注册多个渠道且 Activity 不匹配时，退化为第一个候选
        ChannelRule r = ChannelRouter.route("com.jingdong.app.mall",
                "com.example.UnknownActivity");
        assertNotNull(r);
        assertEquals("jd_mall", r.id);
    }

    // ==================== 精确匹配（移除宽泛前缀兜底） ====================

    @Test
    public void route_prefixMatchForMultiPackageChannel() {
        // 建行生活正式包名显式注册命中；未知子包不再通过 startsWith(key + ".") 宽泛放行。
        assertNotNull(ChannelRouter.route("com.ccb.longjiLife", null));
        assertNull(ChannelRouter.route("com.kuaishou.merchant.pagedy.page", null));
        assertNull(ChannelRouter.route("me.ele.newbooking.checkout", null));
        assertNull(ChannelRouter.route("com.ccb.other", null));
        assertNull(ChannelRouter.route("com.unionpay.fake", null));
    }

    // ==================== 状态词匹配（equals/contains 双模式，附件4 B4-0b） ====================

    @Test
    public void channelRule_incomeStateDetected() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertTrue("「你已收款」应判为收入", wechat.isIncomeState("你已收款，资金已存入零钱"));
        assertTrue("「已存入零钱」应判为收入", wechat.isIncomeState("已存入零钱"));
        assertFalse("「支付成功」不应判为收入", wechat.isIncomeState("支付成功"));
    }

    @Test
    public void channelRule_expenseStateDetected() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertTrue(wechat.isExpenseState("当前状态\n支付成功"));
        assertTrue(wechat.isExpenseState("付款成功"));
        assertFalse(wechat.isExpenseState("你已收款"));
    }

    @Test
    public void channelRule_activityGateMatches() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertTrue(wechat.matchesActivity("com.tencent.mm.ui.LauncherUI"));
        assertTrue(wechat.matchesActivity("com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI"));
        assertFalse(wechat.matchesActivity("com.example.OtherActivity"));
    }

    // ==================== 解析管道 ====================

    @Test
    public void parser_wechatIncomePage() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        String text = "微信支付\n你已收款\n￥66.00\n收款时间\n2024年12月08日 21:04:33\n"
                + "转账说明\nAA收款";
        ParsedBill bill = ParsedBill.Parser.parse(wechat, text);
        assertTrue("应解析成功", bill.isValid());
        assertEquals(66.00d, bill.amount, 0.001d);
        assertEquals("应判为收入", 1, bill.type);
        assertEquals("缺少明确商户字段时不以支付应用名代替商户", "", bill.merchant);
        assertTrue("应解析出时间", bill.time > 0);
    }

    @Test
    public void parser_wechatExpensePage() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        String text = "微信支付\n当前状态\n支付成功\n￥-28.50\n付款方式\n零钱\n"
                + "商户全称\n益禾堂\n支付时间\n2024-12-08 21:04:33";
        ParsedBill bill = ParsedBill.Parser.parse(wechat, text);
        assertTrue(bill.isValid());
        assertEquals(28.50d, bill.amount, 0.001d);
        assertEquals("应判为支出", 0, bill.type);
    }

    @Test
    public void parser_returnsInvalidWhenNoAmount() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        ParsedBill bill = ParsedBill.Parser.parse(wechat, "聊天记录\n你好\n再见");
        assertFalse("无金额应判为无效", bill.isValid());
    }

    @Test
    public void parser_matchesEarliestStateWord() {
        // 状态词取文本中最先出现者（页面首屏状态通常在最上方）
        ChannelRule alipay = ChannelRouter.route("com.eg.android.AlipayGphone", null);
        String text = "收款成功\n￥100.00\n收款方\n张三";
        ParsedBill bill = ParsedBill.Parser.parse(alipay, text);
        assertEquals(1, bill.type);
        assertEquals("收款成功", bill.matchedState);
    }

    @Test
    public void channelRule_confirmPageWordsAreNotExpenseState() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertFalse("「确认付款」是确认页字段，不是成功状态词", wechat.isExpenseState("确认付款"));
        assertFalse("「付款方式」是确认页字段，不是成功状态词", wechat.isExpenseState("付款方式"));
        assertFalse("「付款方式」不是收入状态词", wechat.isIncomeState("付款方式"));
    }

    @Test
    public void parser_confirmPageIsNotBill() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        ParsedBill bill = ParsedBill.Parser.parse(wechat, "确认付款\n¥28.50\n付款方式\n零钱");
        assertFalse("只有确认页字段、没有成功状态词的页面不应判为有效账单", bill.isValid());
    }
}
