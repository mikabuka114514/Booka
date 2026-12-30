package com.example.budgetapp.xiaoai;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GleanerBillParserTest {

    @Test
    public void parsesMeituanTakeoutExpenseFromBillInfoDataEntity() {
        String indexData = "{"
                + "\"packageName\":\"com.sankuai.meituan.takeoutnew\","
                + "\"appName\":\"美团外卖\","
                + "\"collectTimestamp\":\"1798610400000\","
                + "\"dataEntity\":\"[{"
                + "\\\"merchantName\\\":\\\"黄焖鸡米饭\\\","
                + "\\\"productName\\\":\\\"招牌黄焖鸡\\\","
                + "\\\"payPrice\\\":\\\"26.80\\\","
                + "\\\"paymentMethod\\\":\\\"美团月付\\\","
                + "\\\"paymentSource\\\":\\\"美团外卖\\\","
                + "\\\"transactionStatus\\\":\\\"支付成功\\\","
                + "\\\"transactionTime\\\":\\\"2026-12-30T14:00:00\\\","
                + "\\\"transactionType\\\":\\\"expenses\\\","
                + "\\\"category\\\":\\\"meals\\\","
                + "\\\"groupCollectionKey\\\":\\\"MT_ORDER_987654\\\""
                + "}]\""
                + "}";
        String sceneData = "{\"price\":\"26.80\",\"recipient\":\"黄焖鸡米饭\",\"paymentStatus\":\"支付成功\"}";

        assertTrue(GleanerBillParser.looksLikeBillPayload(indexData, sceneData));
        GleanerBillParser.ParsedGleanerBill bill = GleanerBillParser.parse(indexData, sceneData, 1798610400000L);
        assertNotNull(bill);
        assertEquals(26.80, bill.amount, 0.001);
        assertEquals(0, bill.txType);
        assertFalse(bill.isRefund);
        assertEquals("黄焖鸡米饭", bill.merchant);
        assertEquals("招牌黄焖鸡", bill.product);
        assertEquals("美团月付", bill.paymentMethod);
        assertEquals("com.sankuai.meituan.takeoutnew", bill.packageName);
        assertEquals("餐饮", bill.category);
        assertEquals("MT_ORDER_987654", bill.billId);
        assertFalse(bill.rawText.contains("MT_ORDER_987654"));
    }

    @Test
    public void parsesRefundAsIncomeUsingBackPrice() {
        String indexData = "{"
                + "\"packageName\":\"com.dianping.v1\","
                + "\"appName\":\"大众点评\","
                + "\"dataEntity\":\"[{"
                + "\\\"merchantName\\\":\\\"某团购餐厅\\\","
                + "\\\"payPrice\\\":\\\"99.00\\\","
                + "\\\"backPrice\\\":\\\"50.00\\\","
                + "\\\"transactionStatus\\\":\\\"退款成功\\\","
                + "\\\"transactionType\\\":\\\"income\\\","
                + "\\\"paymentSource\\\":\\\"大众点评\\\""
                + "}]\""
                + "}";

        GleanerBillParser.ParsedGleanerBill bill = GleanerBillParser.parse(indexData, "", 1798610400000L);
        assertNotNull(bill);
        assertTrue(bill.isRefund);
        assertEquals(1, bill.txType);
        assertEquals(50.00, bill.amount, 0.001);
        assertEquals("大众点评", bill.appName);
    }

    @Test
    public void parsesPayActionOnlySceneData() {
        String indexData = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"appName\":\"支付宝\",\"collectTimestamp\":\"1798610400000\"}";
        String sceneData = "{\"price\":\"¥12.50\",\"recipient\":\"瑞幸咖啡\",\"paymentChannel\":\"支付宝\",\"paymentStatus\":\"支付成功\",\"paymentTime\":\"2026-12-30 14:15:20\"}";

        GleanerBillParser.ParsedGleanerBill bill = GleanerBillParser.parse(indexData, sceneData, 1798610400000L);
        assertNotNull(bill);
        assertEquals(12.50, bill.amount, 0.001);
        assertEquals(0, bill.txType);
        assertEquals("瑞幸咖啡", bill.merchant);
        assertEquals("支付宝", bill.paymentSource);
    }

    @Test
    public void ignoresNonBillArticleAndFailedOrClosedStatuses() {
        String articleIndex = "{\"packageName\":\"com.sankuai.meituan\",\"dataTitle\":\"美食攻略\",\"dataText\":\"收藏一家店\"}";
        assertFalse(GleanerBillParser.looksLikeBillPayload(articleIndex, "{}"));
        assertNull(GleanerBillParser.parse(articleIndex, "{}", 1798610400000L));

        String failedBill = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"dataEntity\":\"[{\\\"merchantName\\\":\\\"信用卡\\\",\\\"payPrice\\\":\\\"100.00\\\",\\\"transactionStatus\\\":\\\"还款失败\\\"}]\"}";
        assertNull(GleanerBillParser.parse(failedBill, "", 1798610400000L));

        String closedBill = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"dataEntity\":\"[{\\\"merchantName\\\":\\\"某店\\\",\\\"payPrice\\\":\\\"10.00\\\",\\\"transactionStatus\\\":\\\"交易关闭\\\"}]\"}";
        assertNull(GleanerBillParser.parse(closedBill, "", 1798610400000L));

        String zeroBill = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"dataEntity\":\"[{\\\"merchantName\\\":\\\"某店\\\",\\\"payPrice\\\":\\\"0.00\\\",\\\"transactionStatus\\\":\\\"支付成功\\\"}]\"}";
        assertNull(GleanerBillParser.parse(zeroBill, "", 1798610400000L));

        String yuebaoBill = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"dataEntity\":\"[{\\\"productName\\\":\\\"余额宝-自动转入\\\",\\\"payPrice\\\":\\\"500.00\\\",\\\"transactionStatus\\\":\\\"支付成功\\\"}]\"}";
        assertNull(GleanerBillParser.parse(yuebaoBill, "", 1798610400000L));
    }

    @Test
    public void cleansBalanceSuffixAndClassifiesMaskedRecipientAsTransfer() {
        String indexData = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"dataEntity\":\"[{"
                + "\\\"merchantName\\\":\\\"*三\\\","
                + "\\\"payPrice\\\":\\\"20.00\\\","
                + "\\\"paymentMethod\\\":\\\"余额宝 321.45\\\","
                + "\\\"remarks\\\":\\\"发普通红包\\\","
                + "\\\"transactionStatus\\\":\\\"支付成功\\\"}]\"}";
        GleanerBillParser.ParsedGleanerBill bill = GleanerBillParser.parse(indexData, "", 1798610400000L);
        assertNotNull(bill);
        assertEquals("余额宝", bill.paymentMethod);
        assertEquals("", bill.remark);
        assertEquals("转账", bill.category);
    }

    @Test
    public void parsesPreDedupSyntheticPayloadWithOrderNumber() {
        String indexData = "{\"packageName\":\"com.eg.android.AlipayGphone\",\"appName\":\"支付宝\",\"collectTimestamp\":\"1798610400000\",\"dataEntity\":\"[{"
                + "\\\"amount\\\":\\\"15.60\\\","
                + "\\\"payPrice\\\":\\\"15.60\\\","
                + "\\\"merchantName\\\":\\\"便利蜂\\\","
                + "\\\"transactionStatus\\\":\\\"支付成功\\\","
                + "\\\"transactionType\\\":\\\"expenses\\\","
                + "\\\"groupCollectionKey\\\":\\\"20261230001\\\","
                + "\\\"orderNumber\\\":\\\"20261230001\\\""
                + "}]\"}";
        String sceneData = "{\"price\":\"15.60\",\"recipient\":\"便利蜂\",\"paymentStatus\":\"支付成功\",\"orderNumber\":\"20261230001\"}";
        GleanerBillParser.ParsedGleanerBill bill = GleanerBillParser.parse(indexData, sceneData, 1798610400000L);
        assertNotNull(bill);
        assertEquals(15.60, bill.amount, 0.001);
        assertEquals("便利蜂", bill.merchant);
        assertEquals("20261230001", bill.billId);
        assertFalse(bill.rawText.contains("20261230001"));
    }
}
