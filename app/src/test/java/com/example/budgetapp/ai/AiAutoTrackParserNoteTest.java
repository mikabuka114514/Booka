package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * 云端自动记账 note 字段清洗回归测试：
 * 云端 AI 曾把微信/支付宝账单页的页面标题「账单详情」直接写进 note，
 * 现应被过滤并回退到页面金额上方的真实商户标题。
 */
public class AiAutoTrackParserNoteTest {

    @Test
    public void wechatPageTitleNote_fallsBackToMerchantAboveAmount() {
        String page = "账单详情\n全部账单\nValve\n-64.50\n当前状态\n支付成功\n支付时间\n2026年12月18日 23:47:18";
        assertEquals("Valve", AiAutoTrackParser.sanitizeNote("账单详情", page));
    }

    @Test
    public void alipayTradeTitleNote_fallsBackToMerchant() {
        String page = "交易详情\n盒马鲜生\n-88.00\n交易成功";
        assertEquals("盒马鲜生", AiAutoTrackParser.sanitizeNote("交易详情", page));
    }

    @Test
    public void validMerchantNote_isKept() {
        String page = "账单详情\n全部账单\n星巴克\n-35.00\n支付成功";
        assertEquals("星巴克", AiAutoTrackParser.sanitizeNote("星巴克", page));
    }

    @Test
    public void contactNoiseNote_fallsBackToMerchant() {
        String page = "账单详情\n全部账单\n链动小铺\n-0.97\n交易成功\n商品说明\n客服QQ：12345678";
        assertEquals("链动小铺", AiAutoTrackParser.sanitizeNote("客服QQ：12345678", page));
    }

    @Test
    public void pageTitleOnlyText_resultIsEmptyNotTitle() {
        String page = "账单详情\n-0.01\n支付成功";
        assertEquals("", AiAutoTrackParser.sanitizeNote("账单详情", page));
    }

    @Test
    public void emptyNote_fallsBackToMerchant() {
        String page = "账单详情\n全部账单\n美团商家\n-25.00\n支付成功";
        assertEquals("美团商家", AiAutoTrackParser.sanitizeNote("", page));
        assertEquals("美团商家", AiAutoTrackParser.sanitizeNote(null, page));
    }

    @Test
    public void normalServiceNameNote_isKept() {
        String page = "账单详情\n自动续费\n-0.01\n支付成功";
        assertEquals("自动续费", AiAutoTrackParser.sanitizeNote("自动续费", page));
    }
}