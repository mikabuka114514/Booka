package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * 自动记账误识别回归测试。
 *
 * <p>覆盖用户反馈的两张确认窗截图（直播间/列表页被识别成 +46.00 礼金、+6.18 其他收入）
 * 以及排查中发现的几类典型误判：评论句子里的状态词、页面裸日期、OCR 形近字清洗破坏正常词。</p>
 */
public class AutoTrackMisrecognitionRegressionTest {

    private static ChannelRule douyin() {
        return ChannelRouter.route("com.ss.android.ugc.aweme", null);
    }

    private static long now2026_12_17() {
        return ZonedDateTime.of(2026, 12, 17, 22, 30, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
    }

    // ==================== 截图场景 ====================

    @Test
    public void douyinLiveRoomWithPullRefreshText_isNotBill() {
        // 模拟截图一：某列表/直播页含「下拉刷新」、+46.0、裸月日和礼金标签
        String text = "下拉刷新\n+46.0\n礼金\n节日红包\n12月15日，周二\n说点什么\n在线观众";
        ChannelRule douyin = douyin();
        assertFalse("无状态行、无金额字段标签的页面不应被当成账单",
                douyin.hasBillSignal(text));
        ParsedBill bill = ParsedBill.Parser.parse(douyin, text);
        assertFalse("「下拉刷新」+ 裸日期 + 礼物文案不能作为账单证据", bill.hasBillEvidence());
        assertTrue("商户不能取成下拉刷新", !"下拉刷新".equals(bill.merchant));
    }

    @Test
    public void douyinWaterColorLiveRoom_isNotBill() {
        // 模拟截图二：抖音直播间卖马利水彩颜料，画面里有 24 色、6.18、测评、裸日期
        String text = "马利牌水彩颜料\nWATER COLOUR 24色\n测评\n6.18\n12月18日，周五\n"
                + "直播讲解\n卖点\n说点什么\n在线观众\n连麦\n清屏";
        ChannelRule douyin = douyin();
        assertFalse("直播间商品页不含账单状态/标签", douyin.hasBillSignal(text));
        ParsedBill bill = ParsedBill.Parser.parse(douyin, text);
        assertFalse("直播间页面不能被识别为账单", bill.hasBillEvidence());
        assertEquals("裸日期 12月18日不能作为交易时间", -1L, bill.time);
        assertNotEquals("测评", bill.merchant);
    }

    @Test
    public void liveCommentMentioningRefundSuccess_isNotStateLine() {
        String text = "主播什么时候退款成功啊\n￥46.00\n12月15日，周二";
        ChannelRule douyin = douyin();
        assertFalse(douyin.hasBillSignal(text));
        assertFalse(ParsedBill.Parser.parse(douyin, text).hasBillEvidence());
    }

    @Test
    public void singleStrongLabelOnNonBillPage_isNotEnough() {
        String text = "商品详情\n支付方式\n说点什么\n￥46.00";
        assertFalse("单个字段标签不足以证明是账单", douyin().hasBillSignal(text));
    }

    // ==================== 金额提取 ====================

    @Test
    public void amountIgnoredWhenPageHasOnlyPlainNumbers() {
        // 直播间人数、色数、页码等裸整数不该被当成金额
        assertEquals(-1d, AmountRules.firstAmount("共507位角色\n24色水彩\n2024\n第12页"), 0.001d);
    }

    @Test
    public void amountAcceptsExplicitCurrencyAndSign() {
        assertEquals(28.50d, AmountRules.firstAmount("￥28.50"), 0.001d);
        assertEquals(46.0d, AmountRules.firstAmount("下拉刷新\n+46.0"), 0.001d);
        assertEquals(6.18d, AmountRules.firstAmount("测评\n6.18"), 0.001d);
    }

    // ==================== 时间提取 ====================

    @Test
    public void parseBillTime_rejectsBareFutureMonthDay() {
        long now = now2026_12_17();
        assertEquals(-1L, TimeRules.parseBillTime(Arrays.asList("12月18日，周五"), now));
        assertEquals(-1L, TimeRules.parseBillTime(Arrays.asList("下拉刷新", "12月15日，周二"), now));
    }

    @Test
    public void parseBillTime_acceptsLabeledFullDateTime() {
        long now = now2026_12_17();
        assertTrue(TimeRules.parseBillTime(Arrays.asList("交易时间", "2026-12-17 19:46"), now) > 0);
    }

    @Test
    public void parseBillTime_rejectsFutureFullDateTime() {
        long now = now2026_12_17();
        assertEquals(-1L, TimeRules.parseBillTime(
                Arrays.asList("交易时间", "2026-12-18 10:00"), now));
    }

    // ==================== OCR 清洗 ====================

    @Test
    public void cleanLine_keepsNormalWordsIntact() {
        // 修复前形近字表会把「信/文/什/己/季/颜/洋」无条件删掉
        assertEquals("微信支付", OcrLineCleaner.cleanLine("微信支付"));
        assertEquals("自己", OcrLineCleaner.cleanLine("自己"));
        assertEquals("文字", OcrLineCleaner.cleanLine("文字"));
        assertEquals("什么", OcrLineCleaner.cleanLine("什么"));
        assertEquals("水彩颜料", OcrLineCleaner.cleanLine("水彩颜料"));
    }

    // ==================== 微信主界面拦截 ====================

    @Test
    public void wechatMainTabList_blocksOnlyWhenAllFourTabsPresent() {
        assertTrue(com.google.android.accessibility.selecttospeak.SelectToSpeakService.isWeChatMainTabList(
                "com.tencent.mm",
                Arrays.asList("微信支付", "昨天", "已支付¥12.00", "微信", "通讯录", "发现", "我")));
    }

    @Test
    public void wechatMainTabList_blocksWhenWeChatTitleHasUnreadBadge() {
        assertTrue(com.google.android.accessibility.selecttospeak.SelectToSpeakService.isWeChatMainTabList(
                "com.tencent.mm",
                Arrays.asList("微信(2)", "微信支付", "昨天", "已支付¥12.00", "通讯录", "发现", "我")));
    }

    @Test
    public void wechatMainTabList_doesNotBlockWhenMissingDiscoverTab() {
        assertFalse(com.google.android.accessibility.selecttospeak.SelectToSpeakService.isWeChatMainTabList(
                "com.tencent.mm",
                Arrays.asList("微信支付", "已支付¥12.00", "微信", "通讯录", "我")));
    }

    // ==================== 商户提取 ====================

    @Test
    public void merchant_doesNotPickUiLabelsAboveAmount() {
        assertEquals("", MerchantRules.extractFromLines(Arrays.asList("下拉刷新", "测评", "￥28.50")));
        ParsedBill bill = ParsedBill.Parser.parse(douyin(),
                "支付成功\n收款方：益禾堂\n￥28.50\n支付方式\n抖音支付");
        assertEquals("益禾堂", bill.merchant);
    }

    @Test
    public void validDouyinBillStillHasEvidenceAfterTightening() {
        String text = "支付成功\n￥10.50\n支付方式\n抖音支付\n交易时间\n2026-12-17 19:46";
        ChannelRule douyin = douyin();
        assertTrue(douyin.hasBillSignal(text));
        ParsedBill bill = ParsedBill.Parser.parse(douyin, text);
        assertTrue(bill.isValid());
        assertTrue(bill.hasBillEvidence());
        assertEquals(10.50d, bill.amount, 0.001d);
    }
}
