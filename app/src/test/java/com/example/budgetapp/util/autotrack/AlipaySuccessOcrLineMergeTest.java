package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 用户日志回归：支付宝支付成功页自动 OCR 把「支付成功」与右上角「完成」识别成同一行
 * 「支付成功 完成」，旧状态词匹配要求状态词后只能跟标点/金额，导致 matchedState 为空、
 * type=-1、整单判无效，自动记账静默失败。
 */
public class AlipaySuccessOcrLineMergeTest {

    private static ChannelRule alipay() {
        return ChannelRouter.route("com.eg.android.AlipayGphone", null);
    }

    @Test
    public void ocrStatusMergedWithDone_stillParsedAsExpense() {
        List<String> lines = new ArrayList<>(Arrays.asList(
                "支付成功 完成",
                "¥3.12",
                "拼多多平台商户 ¥3.12",
                "付款方式 账户余额(个人余额)",
                "支付有礼",
                "碰友节进行中",
                "1.12元 碰一下支付红包 仅限今日碰一下支付可用 已领取",
                "+2 支付宝积分",
                "领2积分，去兑森林保护罩 立即领",
                "完成"));
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(alipay(), lines);
        assertTrue("应识别为有效账单", bill.isValid());
        assertTrue("应有账单页证据", bill.hasBillEvidence());
        assertEquals("应为支出", 0, bill.type);
        assertEquals("支付成功", bill.matchedState);
        assertEquals("应取实付 3.12，不能被红包 1.12 干扰", 3.12d, bill.amount, 0.001d);
        assertEquals("拼多多平台商户", bill.merchant);
    }

    @Test
    public void statusFollowedByNotificationPreviewWord_notMatched() {
        assertEquals("", ChannelRule.matchStateWordInLine(alipay(), "支付成功通知"));
        assertEquals("", ChannelRule.matchStateWordInLine(alipay(), "支付成功 通知"));
    }

    @Test
    public void statusWithTrailingActionWords_stillMatched() {
        assertEquals("支付成功", ChannelRule.matchStateWordInLine(alipay(), "支付成功 完成"));
        assertEquals("支付成功", ChannelRule.matchStateWordInLine(alipay(), "支付成功 完成 关闭"));
    }
}