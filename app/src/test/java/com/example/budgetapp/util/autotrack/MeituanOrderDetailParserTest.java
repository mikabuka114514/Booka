package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@link MeituanOrderDetailParser} 单元测试（覆盖 4 张真实美团团购订单详情页样本与边界场景）。
 */
public class MeituanOrderDetailParserTest {

    @Test
    public void parse_usedOrderSample1_wallaceCentDeal_ignoresMenuPriceAndPromo() {
        List<String> lines = Arrays.asList(
                "已使用",
                "【限时秒】黑椒鸡块3粒",
                "¥0.01",
                "x1",
                "周一至周日 · 到店吃",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥0.01>",
                "已使用 (1)",
                "查看详情>",
                "普通会员",
                "本单成长值+0",
                "当前成长值 149，差 51 点亮普通 3 星",
                "详情>",
                "评价有礼 写评价赢红包或抵现积分",
                "评分",
                "很槽", "较差", "一般", "还行", "很棒",
                "华莱士·全鸡汉堡（黄金村店）",
                "营业中 10:00-23:30",
                "距你 1.4km | 黄金村路1号曲仁园花坪居...",
                "导航",
                "联系商家",
                "17789 家适用门店>",
                "团购详情",
                "小食",
                "· 黑椒鸡块（3块装）",
                "(1份)",
                "¥5",
                "100减50",
                "备注",
                "评审赚币",
                "写评价"
        );

        assertTrue(MeituanOrderDetailParser.looksLikeOrderDetailPage(lines));
        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(0.01d, result.amount, 0.0001d);
        assertEquals("", result.orderId);
        assertEquals("华莱士·全鸡汉堡（黄金村店）", result.merchant);
        assertEquals(0L, result.transactionTime);
        assertEquals(0, result.timePrecision);
        assertEquals(0.80d, result.confidence, 0.0001d);

        AutoTrackConfirmItem item = MeituanOrderDetailParser.buildConfirmItem(
                result, lines, MeituanOrderDetailParser.PKG_MEITUAN, 123456L);
        assertNotNull(item);
        assertEquals(0, item.type);
        assertEquals("餐饮", item.category);
        assertEquals("美团", item.appName);
        assertEquals("华莱士·全鸡汉堡（黄金村店）", item.remark);
        assertEquals(123456L, item.transactionTime);
        assertFalse("sourceText 不得保留距你位置信息", item.sourceText.contains("距你"));
        assertFalse("sourceText 不得保留门店门牌地址", item.sourceText.contains("黄金村路1号"));
        assertTrue("sourceText 应保留店名", item.sourceText.contains("华莱士·全鸡汉堡（黄金村店）"));
    }

    @Test
    public void parse_groupBuyFailedSample2_zeroPaid_interceptedAndSkipped() {
        List<String> lines = Arrays.asList(
                "参团失败",
                "钱款已退回至原支付方 查看进度>",
                "【使用限制】该订单为特惠订单，不支持叠加使用，有效期为7天，请尽快到店使用",
                "【必喝榜】奶茶&果茶(10选1>",
                "¥9.99",
                "x1",
                "周一至周日 · 到店吃",
                "过期自动退 · 免预约",
                "实付 ¥0>",
                "茶百道（风采楼店）",
                "营业中 10:00-23:00",
                "距你 5.0km | 风采楼(风采路)1-15号",
                "导航",
                "联系商家",
                "7155 家适用门店>",
                "团购详情",
                "果茶/奶茶 12 选 1",
                "· 西瓜啵啵", "(1 中杯)", "¥14",
                "· 百香凤梨", "(1 中杯)", "¥12",
                "· 豆乳玉麒麟", "(1 中杯)", "¥14",
                "· 鲜奶茉莉奶绿/牛乳", "(1 中杯)", "¥14",
                "· 黑糖珍珠奶茶Pro", "(1 大杯)",
                "华莱士免配",
                "查看更多",
                "使用须知",
                "有效日期",
                "2026.11.28 23:59到期",
                "使用时间",
                "营业时间内可用"
        );

        assertTrue("参团失败页应识别为单笔团购详情以阻断兜底误抓",
                MeituanOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull("参团失败且实付 ¥0 必须跳过", MeituanOrderDetailParser.parse(lines));
    }

    @Test
    public void parse_usedOrderSample3_discountedActualPaid_ignoresListAndMenuPrices() {
        List<String> lines = Arrays.asList(
                "已使用",
                "M165【随心选】人气爆款6>",
                "¥4.9",
                "x1",
                "周一至周日 · 到店吃",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥4.33>",
                "已使用 (1)",
                "查看详情>",
                "普通会员",
                "本单成长值+4",
                "当前成长值 149，差 51 点亮普通 3 星",
                "详情>",
                "评价有礼 写评价赢红包或抵现积分",
                "评分",
                "很槽", "较差", "一般", "还行", "很棒",
                "快乐番薯（曲仁园店）",
                "营业中 09:00-23:00",
                "距你 1.4km | 新韶镇黄金村路1号曲仁园...",
                "导航",
                "联系商家",
                "1190 家适用门店>",
                "团购详情",
                "饮品 6 选 1",
                "· 超长杯冰鲜柠檬水", "(1 大杯)", "¥10",
                "· 霸王桶柠檬红茶", "(1 大杯)", "¥10",
                "手瓦联名",
                "评审赚币",
                "写评价",
                "再来一单"
        );

        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(4.33d, result.amount, 0.0001d);
        assertEquals("快乐番薯（曲仁园店）", result.merchant);
    }

    @Test
    public void parse_refundSuccessSample4_interceptedAndSkipped() {
        List<String> lines = Arrays.asList(
                "退款成功",
                "券码已过期，已为你自动退款 查看详情>",
                "【7周年】饿了吃鸡柳1份(>",
                "¥4.9",
                "x1",
                "周一至周日 · 到店吃",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥0.01>",
                "已退款 (1)",
                "查看详情>",
                "喜姐炸串（保利广场店）",
                "营业中 11:00-23:30",
                "距你 13.7km | 百旺中路16号保利中宇...",
                "导航",
                "联系商家",
                "1869 家适用门店>",
                "团购详情",
                "单品",
                "· 饿了吃鸡柳（小份）", "(1套，1份)", "¥7.49",
                "备注",
                "· 套餐内容：饿了吃鸡柳（小份）",
                "使用须知",
                "有效日期",
                "2026.11.19 23:59到期",
                "再来一单"
        );

        assertTrue("退款成功页应识别为单笔团购详情以阻断兜底误抓",
                MeituanOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull("退款成功必须跳过", MeituanOrderDetailParser.parse(lines));
    }

    @Test
    public void parse_unusedOrder_allowed() {
        List<String> lines = Arrays.asList(
                "待使用",
                "双人烤肉套餐",
                "¥128",
                "x1",
                "周一至周日 · 到店吃",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥88.50>",
                "待使用 (1)",
                "某烤肉店（万达店）",
                "营业中 11:00-22:00",
                "距你 2.1km",
                "万达广场2层201室",
                "导航",
                "联系商家",
                "12 家适用门店>",
                "团购详情",
                "· 精品五花肉", "(1份)", "¥48"
        );

        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(88.50d, result.amount, 0.0001d);
        assertEquals("某烤肉店（万达店）", result.merchant);

        AutoTrackConfirmItem item = MeituanOrderDetailParser.buildConfirmItem(
                result, lines, MeituanOrderDetailParser.PKG_MEITUAN, 999L);
        assertNotNull(item);
        assertFalse("紧随距你的分拆地址行也应过滤", item.sourceText.contains("万达广场2层201室"));
        assertFalse(item.sourceText.contains("距你"));
    }

    @Test
    public void parse_scrolledWithOrderInfo_extractsOrderIdTimeAndPaymentMethod() {
        List<String> lines = Arrays.asList(
                "已使用",
                "单人午餐套餐",
                "实付",
                "¥",
                "19",
                ".90>",
                "已使用 (1)",
                "测试餐饮店（科技园店）",
                "营业中 10:00-21:00",
                "1 家适用门店>",
                "团购详情",
                "· 主食", "¥35",
                "使用须知",
                "有效日期",
                "2027.01.31 23:59到期",
                "订单信息",
                "订单编号：401234567890123456",
                "下单时间：2026-12-30 13:55:10",
                "支付时间：2026-12-30 13:55:42",
                "支付方式：美团月付"
        );

        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(19.90d, result.amount, 0.0001d);
        assertEquals("401234567890123456", result.orderId);
        assertEquals("美团月付", result.paymentMethodRaw);
        assertEquals("美团月付", result.paymentMethod);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, result.timePrecision);
        assertEquals(0.85d, result.confidence, 0.0001d);

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(result.transactionTime);
        assertEquals(2026, cal.get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH));
        assertEquals(30, cal.get(Calendar.DAY_OF_MONTH));
        assertEquals(13, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(55, cal.get(Calendar.MINUTE));
        assertEquals(42, cal.get(Calendar.SECOND));
    }

    @Test
    public void parse_ignoresExpiryDateAndBusinessHoursWhenNoOrderTime() {
        List<String> lines = Arrays.asList(
                "已使用",
                "饮品券",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥9.9>",
                "茶饮店",
                "营业中 09:00-22:00",
                "导航",
                "联系商家",
                "100 家适用门店>",
                "团购详情",
                "使用须知",
                "有效日期",
                "2026.11.28 23:59到期",
                "使用时间",
                "2026.11.28 23:59到期"
        );

        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(9.9d, result.amount, 0.0001d);
        assertEquals(0L, result.transactionTime);
        assertEquals(0, result.timePrecision);
    }

    @Test
    public void parse_rejectsDealPreviewPageWithoutOrderSignals() {
        List<String> dealPreview = Arrays.asList(
                "【限时秒】黑椒鸡块3粒",
                "¥0.01",
                "周一至周日 · 到店吃",
                "随时退 · 过期自动退 · 免预约",
                "华莱士·全鸡汉堡（黄金村店）",
                "营业中 10:00-23:30",
                "距你 1.4km | 黄金村路1号",
                "导航",
                "联系商家",
                "17789 家适用门店>",
                "团购详情",
                "· 黑椒鸡块（3块装）", "¥5",
                "使用须知",
                "立即抢购"
        );

        assertFalse(MeituanOrderDetailParser.looksLikeOrderDetailPage(dealPreview));
        assertNull(MeituanOrderDetailParser.parse(dealPreview));
    }

    @Test
    public void parse_rejectsConflictingActualPaidMultipleOrderIdsAndPasswordPage() {
        List<String> conflictingAmount = Arrays.asList(
                "已使用",
                "实付 ¥4.33>",
                "实付 ¥5.00>",
                "快乐番薯",
                "营业中 09:00-23:00",
                "1190 家适用门店>",
                "团购详情"
        );
        assertTrue(MeituanOrderDetailParser.looksLikeOrderDetailPage(conflictingAmount));
        assertNull(MeituanOrderDetailParser.parse(conflictingAmount));

        List<String> multiOrderList = Arrays.asList(
                "已使用",
                "实付 ¥4.33>",
                "订单编号：100000000001",
                "实付 ¥9.90>",
                "订单编号：100000000002",
                "团购详情"
        );
        assertFalse(MeituanOrderDetailParser.looksLikeOrderDetailPage(multiOrderList));
        assertNull(MeituanOrderDetailParser.parse(multiOrderList));

        List<String> passwordPage = Arrays.asList(
                "已使用",
                "请输入支付密码",
                "实付 ¥4.33>",
                "快乐番薯",
                "营业中 09:00-23:00",
                "1190 家适用门店>",
                "团购详情"
        );
        assertNull(MeituanOrderDetailParser.parse(passwordPage));
    }

    @Test
    public void parse_missingActualPaidDoesNotFallbackToMenuPrice() {
        List<String> lines = Arrays.asList(
                "已使用",
                "【限时秒】黑椒鸡块3粒",
                "¥0.01",
                "随时退 · 过期自动退 · 免预约",
                "华莱士·全鸡汉堡（黄金村店）",
                "营业中 10:00-23:30",
                "17789 家适用门店>",
                "团购详情",
                "· 黑椒鸡块（3块装）",
                "¥5"
        );
        assertTrue(MeituanOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull(MeituanOrderDetailParser.parse(lines));
    }

    @Test
    public void parse_supportsVoucherCountOnlyStatusAndSubpackageCheck() {
        assertTrue(MeituanOrderDetailParser.isMeituanPackage("com.sankuai.meituan"));
        assertTrue(MeituanOrderDetailParser.isMeituanPackage("com.sankuai.meituan.takeoutnew"));
        assertFalse(MeituanOrderDetailParser.isMeituanPackage("com.sankuai.meituanfake"));

        List<String> scrolledVoucher = Arrays.asList(
                "【限时秒】黑椒鸡块3粒",
                "实付 ¥0.01>",
                "已使用 (1)",
                "查看详情>",
                "华莱士·全鸡汉堡（黄金村店）",
                "营业中 10:00-23:30",
                "17789 家适用门店>",
                "团购详情",
                "· 黑椒鸡块", "¥5"
        );
        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(scrolledVoucher);
        assertNotNull(result);
        assertEquals(0.01d, result.amount, 0.0001d);
        assertEquals("华莱士·全鸡汉堡（黄金村店）", result.merchant);
    }

    @Test
    public void parse_rejectsPartialRefundAndZeroPaidStatusEdge() {
        List<String> partialVoucher = Arrays.asList(
                "已使用",
                "实付 ¥19.90>",
                "已使用 (1)",
                "已退款 (1)",
                "测试门店",
                "营业中 10:00-22:00",
                "50 家适用门店>",
                "团购详情"
        );
        assertTrue(MeituanOrderDetailParser.looksLikeOrderDetailPage(partialVoucher));
        assertNull(MeituanOrderDetailParser.parse(partialVoucher));

        List<String> usedZeroPaid = Arrays.asList(
                "已使用",
                "实付 ¥0>",
                "已使用 (1)",
                "测试门店",
                "营业中 10:00-22:00",
                "50 家适用门店>",
                "团购详情"
        );
        assertTrue(MeituanOrderDetailParser.looksLikeOrderDetailPage(usedZeroPaid));
        assertNull(MeituanOrderDetailParser.parse(usedZeroPaid));
    }

    @Test
    public void parse_ignoresPhoneNumbersInSourceText() {
        List<String> lines = Arrays.asList(
                "已使用",
                "实付 ¥12.00>",
                "已使用 (1)",
                "联系电话：13812345678",
                "某餐厅（南山店）",
                "营业中 10:00-22:00",
                "距你 0.8km | 科苑南路100号",
                "3 家适用门店>",
                "团购详情"
        );
        MeituanOrderDetailParser.Result result = MeituanOrderDetailParser.parse(lines);
        assertNotNull(result);
        AutoTrackConfirmItem item = MeituanOrderDetailParser.buildConfirmItem(
                result, lines, MeituanOrderDetailParser.PKG_MEITUAN, 1L);
        assertNotNull(item);
        assertFalse(item.sourceText.contains("13812345678"));
        assertFalse(item.sourceText.contains("科苑南路100号"));
        assertTrue(item.sourceText.contains("某餐厅（南山店）"));
    }
}
