package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class TransactionContextClassifierTest {

    private static final long NOW = 1_766_480_000_000L;

    @Test
    public void classifiesPrePaymentConfirmAndBlocksConfirmation() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("确认付款", "￥12.00", "立即支付", "请输入支付密码"),
                0L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.PRE_PAYMENT_CONFIRM, c.type);
        assertFalse(c.isHistorical);
        assertFalse(c.allowsConfirmation);
    }

    @Test
    public void classifiesPendingCollectionAndBlocksConfirmation() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("微信转账", "￥88.00", "待收款", "待对方收款"),
                0L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.PENDING_COLLECTION, c.type);
        assertFalse(c.isHistorical);
        assertFalse(c.allowsConfirmation);
    }

    @Test
    public void classifiesPromotionOnlyPageAndBlocksConfirmation() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("拼多多", "本单已省1.88元", "拼多多累计为你省1417.42元", "立即领取"),
                0L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.PROMOTION_PAGE, c.type);
        assertFalse(c.allowsConfirmation);
    }

    @Test
    public void classifiesHistoricalBillByDetailHeaderEvenWhenRecent() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("交易详情", "-4.45", "蜜雪冰城", "当前状态", "支付成功", "商品", "蜜雪冰城952494店"),
                NOW - 60_000L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.HISTORICAL_BILL, c.type);
        assertTrue(c.isHistorical);
        assertTrue(c.allowsConfirmation);
    }

    @Test
    public void classifiesHistoricalBillByOldTimestamp() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("支付成功", "￥12.00", "淘宝平台商户"),
                NOW - 2L * 60L * 60L * 1000L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.HISTORICAL_BILL, c.type);
        assertTrue(c.isHistorical);
        assertTrue(c.allowsConfirmation);
    }

    @Test
    public void classifiesRealtimeTerminalSuccess() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("支付成功", "1.13", "拼多多平台商户", "付款方式", "账户余额"),
                NOW - 30_000L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.REALTIME_TRANSACTION, c.type);
        assertFalse(c.isHistorical);
        assertTrue(c.allowsConfirmation);
    }

    @Test
    public void classifiesPostOrderPageWithoutTerminalReceipt() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("订单详情", "已发货", "查看物流", "申请售后"),
                0L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.POST_ORDER_PAGE, c.type);
        assertFalse(c.allowsConfirmation);
    }

    @Test
    public void terminalReceiptOverridesPromotionSavingsBanner() {
        TransactionContextClassifier.Classification c = TransactionContextClassifier.classify(
                Arrays.asList("支付成功", "￥1.13", "本单已省1.88元", "拼多多平台商户"),
                NOW - 5_000L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.REALTIME_TRANSACTION, c.type);
        assertTrue(c.allowsConfirmation);
    }

    @Test
    public void emptyOrShortUnrecognizedPageReturnsUnknown() {
        TransactionContextClassifier.Classification empty = TransactionContextClassifier.classify("", 0L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.UNKNOWN, empty.type);
        assertFalse(empty.allowsConfirmation);

        TransactionContextClassifier.Classification sparse = TransactionContextClassifier.classify("加载中...", 0L, NOW);
        assertEquals(TransactionContextClassifier.ContextType.UNKNOWN, sparse.type);
        assertFalse(sparse.allowsConfirmation);
    }
}
