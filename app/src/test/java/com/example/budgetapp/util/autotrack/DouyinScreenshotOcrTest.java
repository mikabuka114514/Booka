package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/**
 * 抖音截图 OCR 回归：订单支付结果页应正常入账，直播间/评论区噪点行不得被识别成账单。
 */
public class DouyinScreenshotOcrTest {

    private static ChannelRule douyin() {
        return ChannelRouter.route("com.ss.android.ugc.aweme", null);
    }

    @Test
    public void douyinOrderSuccessPage_parsedAsExpense() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(douyin(), Arrays.asList(
                "订单支付成功",
                "实付款 ¥59.90",
                "商品总价 ¥69.90",
                "平台优惠 -¥10.00",
                "订单编号 20261228000123456789",
                "支付方式 抖音月付",
                "抖音商城"
        ));
        assertTrue("应识别为有效账单", bill.isValid());
        assertEquals("应为支出", 0, bill.type);
        assertEquals("应取实付 59.90，不能取商品总价 69.90", 59.90d, bill.amount, 0.001d);
    }

    @Test
    public void douyinLiveRoomScreenshot_isIgnored() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(douyin(), Arrays.asList(
                "说点什么...",
                "在线观众 1.2万",
                "加入粉丝团",
                "直播间",
                "主播推荐 ¥99.00",
                "礼物 点赞 分享",
                "人正在看"
        ));
        assertFalse("直播间画面不得识别成账单", bill.isValid());
    }

    @Test
    public void douyinLiveUiLinesAreFilteredFromOrderPage() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(douyin(), Arrays.asList(
                "订单支付成功",
                "实付款 ¥19.90",
                "说点什么...",
                "加入粉丝团",
                "立即购买",
                "订单编号 20261228000123456789"
        ));
        assertTrue(bill.isValid());
        assertEquals(19.90d, bill.amount, 0.001d);
    }
}
