package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 用户反馈的 4 张微信账单截图回归：
 * 1) 零钱提现页面不识别；
 * 2) 一卡通充值 / 京东快递把「原价」当实付金额和商户名，时间回落到当天；
 * 3) 链动小铺正常金额/时间，但摘要取到客服QQ。
 *
 * <p>行列表按 PaddleOCR 常见输出模拟：同一行左右两列的标签和值会被识别为上下两行。</p>
 */
public class WechatScreenshotRegressionTest {

    private static ChannelRule wechat() {
        return ChannelRouter.route("com.tencent.mm", null);
    }

    private static ParsedBill parse(String... text) {
        List<String> lines = new ArrayList<>(Arrays.asList(text));
        return ParsedBill.Parser.parse(wechat(), String.join("\n", lines), lines);
    }

    private static int dayOfMonth(long ts) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ts);
        return c.get(Calendar.DAY_OF_MONTH);
    }

    @Test
    public void wechatWithdrawalToBankCard_isRecognizedAsTransfer() {
        String[] lines = {
                "账单详情", "全部账单",
                "零钱提现-到建设银行储蓄卡(4085)",
                "201.43",
                "当前状态",
                "发起提现 2026年12月13日 15:11:04",
                "银行处理中",
                "银行告知已到账 2026年12月13日 15:11:05",
                "提现金额",
                "¥201.43",
                "服务费",
                "¥0.00",
                "申请时间",
                "2026年12月13日 15:11:04",
                "到账时间",
                "2026年12月13日 15:11:05",
                "提现银行",
                "建设银行储蓄卡(4085)",
                "提现单号",
                "207261213189905332022545212871",
                "本服务由财付通提供"
        };
        ParsedBill bill = parse(lines);
        assertTrue("提现页面应被识别为有效账单", bill.isValid());
        assertEquals(201.43d, bill.amount, 0.001d);
        assertEquals("提现应识别为转账", 2, bill.type);
        assertTrue("提现页面应有账单证据", bill.hasBillEvidence());
        assertEquals("应取到账时间所属日期", 13, dayOfMonth(bill.time));
        assertEquals("提现标题应取页面顶部标题", "零钱提现", bill.merchant);
        assertEquals("应识别到账银行卡", "建设银行储蓄卡(4085)", bill.account);
        String subject = bill.merchant + " "
                + com.example.budgetapp.recognition.RecognitionRulePack.buildCategorySignalText(bill.rawText);
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Result flow =
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchFlow(subject);
        assertNotNull("应命中本地规则总库的零钱提现流转规则", flow);
        assertEquals("零钱提现应判为内部转账", com.example.budgetapp.recognition.LocalAutoTrackRulePack.Kind.TRANSFER, flow.kind);
        assertEquals("内部转账", flow.category);
    }

    @Test
    public void oneCardRecharge_usesActualPaidAmountNotOriginalPrice() {
        String[] lines = {
                "01:20:57", "广东松山职业技术学院", "-2.00",
                "原价", "¥7.00",
                "优惠", "农行借记卡5元优惠¥5.00",
                "当前状态", "支付成功",
                "支付时间", "2026年12月8日 17:14:01",
                "商品", "一卡通充值，充值学工号：", "20260303205",
                "商户全称", "广东松山职业技术学院",
                "收单机构", "财付通支付科技有限公司",
                "支付方式", "农业银行储蓄卡(4407)",
                "交易单号", "450000039420261208313813723",
                "商户单号", "261208171352259160w2020081100",
                "商家小程序", "完美校园"
        };
        ParsedBill bill = parse(lines);
        assertTrue("应识别为有效账单", bill.isValid());
        assertEquals("实付 2.00，不能取原价 7.00", 2.00d, bill.amount, 0.001d);
        assertEquals("商户应为学校名称，不能是「原价」", "广东松山职业技术学院", bill.merchant);
        assertEquals("应取支付日期 12 月 8 日", 8, dayOfMonth(bill.time));
    }

    @Test
    public void jdExpress_usesActualPaidAmountNotOriginalPrice() {
        String[] lines = {
                "01:21:21", "京东快递", "-1.00",
                "原价", "¥2.00",
                "优惠", "省钱卡1元立减金借A优惠¥1.00",
                "当前状态", "支付成功",
                "支付时间", "2026年12月06日 11:14:13",
                "商品", "商品",
                "商户全称", "北京京邦达贸易有限公司",
                "收单机构", "网银在线(北京)支付科技有限公司",
                "支付方式", "建设银行储蓄卡(4085)",
                "交易单号", "4500000386202612062032647239",
                "商户单号", "202612061158711403727107"
        };
        ParsedBill bill = parse(lines);
        assertTrue("应识别为有效账单", bill.isValid());
        assertEquals("实付 1.00，不能取原价 2.00", 1.00d, bill.amount, 0.001d);
        assertEquals("商户应为京东快递，不能是「原价」", "京东快递", bill.merchant);
        assertEquals("应取支付日期 12 月 6 日", 6, dayOfMonth(bill.time));
    }

    @Test
    public void liandongShop_skipsCustomerServiceQqAndKeepsRealMerchant() {
        String[] lines = {
                "01:20:05", "链动小铺", "-8.03",
                "当前状态", "支付成功",
                "支付时间", "2026年12月13日 00:16:33",
                "商品", "客服QQ：800000957；订单号：", "LD261213LVBAGA",
                "商户全称", "四川链动万商科技有限公司",
                "收单机构", "财付通支付科技有限公司",
                "支付方式", "数字人民币-农业银行钱包(1277)",
                "交易单号", "4500000386202612132356355635",
                "商户单号", "LD261213LVBAGA"
        };
        ParsedBill bill = parse(lines);
        assertTrue("应识别为有效账单", bill.isValid());
        assertEquals(8.03d, bill.amount, 0.001d);
        assertEquals("链动小铺", bill.merchant);
        assertEquals("应取支付日期 12 月 13 日", 13, dayOfMonth(bill.time));
        assertEquals("支付方式应识别数字人民币钱包", "数字人民币-农业银行钱包(1277)", bill.account);
    }

    /** 用户反馈：微信「账单」列表页把月度汇总 270.88 当成一笔转账弹出确认窗。 */
    @Test
    public void wechatBillListPage_isNotASingleTransaction() {
        String[] lines = {
                "账单", "查找交易", "收支统计", "支出¥270.88 收入¥214.77",
                "蜜雪冰城", "12月17日 09:49", "-4.45",
                "转账-来自黄涛", "12月16日 20:11", "+3.00",
                "韶关市湘小悦6", "12月16日 18:12", "-14.52",
                "零钱提现-到建设银行(4085)", "-201.43"
        };
        ParsedBill bill = parse(lines);
        assertTrue("账单列表页应被识别为列表页", ParsedBill.isBillListPage(bill.rawText));
        assertFalse("账单列表页不能当作单笔账单入账", bill.hasBillEvidence());
    }

    /** 详情页的时间带年份且不在行首，不能被误判成列表页。 */
    @Test
    public void billDetailPageWithYearTime_isNotListPage() {
        String[] lines = {
                "账单详情", "全部账单",
                "零钱提现-到建设银行储蓄卡(4085)",
                "201.43",
                "当前状态", "发起提现 2026年12月13日 15:11:04", "银行处理中",
                "银行告知已到账 2026年12月13日 15:11:05",
                "提现金额", "¥201.43", "服务费", "¥0.00",
                "申请时间", "2026年12月13日 15:11:04",
                "到账时间", "2026年12月13日 15:11:05",
                "提现银行", "建设银行储蓄卡(4085)"
        };
        ParsedBill bill = parse(lines);
        assertFalse("详情页不是列表页", ParsedBill.isBillListPage(bill.rawText));
        assertTrue("详情页仍应保留账单证据", bill.hasBillEvidence());
    }

    /** 用户反馈：微信群收款页面应识别个人已支付金额 30.00，而非总金额 240.00。 */
    @Test
    public void wechatGroupCollection_usesPaidShareAmountNotTotal() {
        String[] lines = {
                "黄景科发起的群收款",
                "共¥240.00，均摊为8份，每份金额¥30.00",
                "活动收款",
                "已支付¥30.00",
                "4人未支付，3人已支付",
                "潘奕博",
                "待支付 ¥30.00",
                "胡锦坤",
                "已支付 ¥30.00"
        };
        ParsedBill bill = parse(lines);
        assertTrue("群收款页面应被识别为有效账单", bill.isValid());
        assertEquals("应取个人已支付金额 30.00，不能取总金额 240.00", 30.00d, bill.amount, 0.001d);
    }

    /** 用户反馈：微信账单详情「当前状态 已全额退款」应识别为退款，而不是普通购物支出。 */
    @Test
    public void wechatFullyRefundedBill_isRecognizedAsRefund() {
        String[] lines = {
                "全部账单", "淘宝平台商户", "-4.70",
                "原价", "￥9.70", "优惠", "共优惠¥5.00",
                "退款记录", "已退款4.7元", "2026年11月4日 17:55:34",
                "当前状态", "已全额退款",
                "支付时间", "2026年11月4日 17:49:05",
                "商户简称", "淘宝平台商户",
                "收单机构", "财付通支付科技有限公司",
                "支付方式", "农业银行储蓄卡(4407)",
                "交易单号", "4500000394202611041730123456",
                "商户单号", "20261104174905672",
                "账单服务", "对订单有疑惑", "在此商户的交易", "申请电子凭证", "本服务由财付通提供"
        };
        ParsedBill bill = parse(lines);
        assertTrue("已退款账单应识别为有效账单", bill.isValid());
        assertEquals(4.70d, bill.amount, 0.001d);
        assertEquals("已全额退款应判为退款收入方向", 1, bill.type);
        assertEquals("已全额退款", bill.matchedState);
        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, 1_800_000_000_000L);
        assertEquals(1, d.type);
        assertEquals("退款", d.category);
        assertEquals("网购退款", d.subCategory);
        assertFalse("退款页不得被判为屏蔽", d.blocked);
    }

    /** 截图一回归：微信聊天页转账气泡（「算了我怕没钱吃早饭」+「¥65.00 / 已收款 / 转账」）不得误识别为收入账单。 */
    @Test
    public void wechatChatTransferBubble_isNotBillEvidence() {
        List<String> lines = Arrays.asList(
                "叶子",
                "11:57",
                "算了我怕没钱吃早饭",
                "¥65.00",
                "已收款",
                "转账"
        );
        ParsedBill bill = ParsedBill.Parser.parse(wechat(), String.join("\n", lines), lines);
        assertFalse("聊天页裸「已收款」转账气泡缺乏详情字段，不应判为有效账单证据", bill.hasBillEvidence());

        ParsedBill ocrBill = ScreenOcrFallback.parseOcrLines(wechat(), lines);
        assertFalse("OCR 兜底同样不得把聊天页转账气泡判为有效账单证据", ocrBill.hasBillEvidence());
    }

    /** 正向回归：真实转账收款详情页带「收款时间」等强字段时，即使状态词为「已收款」也仍保留证据。 */
    @Test
    public void wechatReceivedDetailWithStrongLabel_stillHasBillEvidence() {
        String[] lines = {
                "微信转账",
                "已收款",
                "¥65.00",
                "收款时间",
                "2026年12月30日 11:57:10",
                "转账说明",
                "早饭钱"
        };
        ParsedBill bill = parse(lines);
        assertTrue(bill.isValid());
        assertEquals(1, bill.type);
        assertTrue("带强字段标签的真实收款详情页应保留账单证据", bill.hasBillEvidence());
    }

    /** 截图二/三回归：账单列表页在 OCR 漏掉「收支统计」或误认「收人」时仍应拦截。 */
    @Test
    public void wechatBillListPartialOcr_isStillDetectedAndBlocked() {
        List<String> ocrMissingStats = Arrays.asList(
                "账单",
                "筛选交易",
                "查找交易",
                "2026年12月",
                "支出¥386.44 收人¥232.34",
                "蜜雪冰城",
                "-3.45"
        );
        assertTrue(ParsedBill.isBillListPage(String.join("\n", ocrMissingStats)));
        ParsedBill ocrBill = ScreenOcrFallback.parseOcrLines(wechat(), ocrMissingStats);
        assertFalse("OCR 账单列表页不应产出有效账单", ocrBill.isValid());
        assertFalse("OCR 账单列表页不应具备账单证据", ocrBill.hasBillEvidence());

        List<String> ocrSingleSummary = Arrays.asList(
                "账单",
                "筛选交易",
                "2026年12月",
                "支出¥386.44",
                "蜜雪冰城",
                "-3.45"
        );
        assertTrue(ParsedBill.isBillListPage(String.join("\n", ocrSingleSummary)));
    }

    /** 全面加固回归：聊天/列表常见裸状态词在缺乏强字段标签时均不得放行，且单词「优惠」「还款」不得绕过门禁。 */
    @Test
    public void ambiguousBareStatesWithoutFieldLabels_areNotBillEvidence() {
        assertFalse("裸「已支付」不应判为账单证据",
                parse("已支付", "¥30.00").hasBillEvidence());
        assertFalse("裸「已退款」不应判为账单证据",
                parse("已退款", "¥18.00").hasBillEvidence());
        assertFalse("裸「已转出」不应判为账单证据",
                parse("已转出", "¥100.00").hasBillEvidence());
        assertFalse("聊天页单字词「优惠」不得绕过裸「已收款」门禁",
                parse("优惠", "¥65.00", "已收款", "转账").hasBillEvidence());
        assertFalse("聊天页单字词「还款」不得绕过裸「已收款」门禁",
                parse("还款", "¥65.00", "已收款", "转账").hasBillEvidence());

        ChannelRule pdd = ChannelRouter.route("com.xunmeng.pinduoduo", null);
        assertFalse("拼多多裸「拼单成功」不应判为账单证据",
                ParsedBill.Parser.parse(pdd, "拼单成功\n¥29.90").hasBillEvidence());
        assertFalse("拼多多裸「下单成功」不应判为账单证据",
                ParsedBill.Parser.parse(pdd, "下单成功\n¥29.90").hasBillEvidence());
        assertFalse("拼多多「退款-」不应再作为状态词触发账单证据",
                ParsedBill.Parser.parse(pdd, "退款-\n¥29.90").hasBillEvidence());
    }
}