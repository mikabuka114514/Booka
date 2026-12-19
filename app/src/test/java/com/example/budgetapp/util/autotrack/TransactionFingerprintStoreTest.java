package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** 持久化交易指纹去重（跨通道）纯逻辑单元测试。 */
public class TransactionFingerprintStoreTest {

    @Test
    public void extractOrderIdSupportsCommonLabels() {
        assertEquals("202612141601350001",
                TransactionFingerprintStore.extractOrderId("交易订单号 202612141601350001\n金额 ¥10.41"));
        assertEquals("ABC-123456",
                TransactionFingerprintStore.extractOrderId("商家订单号：ABC-123456"));
        assertEquals("20261214160135",
                TransactionFingerprintStore.extractOrderId("订单号：20261214160135"));
        assertEquals("", TransactionFingerprintStore.extractOrderId("订单号 12345"));
        assertEquals("", TransactionFingerprintStore.extractOrderId("支付宝账单详情 余额宝-单次转入"));
    }

    @Test
    public void exactFingerprintUsesOrderIdAmountAndType() {
        TransactionFingerprintStore.Fingerprint a = TransactionFingerprintStore.build(
                10.41, 2, "余额宝-单次转入", "", "建设银行储蓄卡(4085)", 0,
                0L, "交易订单号 202612141601350001");
        TransactionFingerprintStore.Fingerprint b = TransactionFingerprintStore.build(
                10.41, 2, "别的摘要", "", "", 0,
                0L, "交易订单号 202612141601350001");
        assertTrue(a.hasExact());
        assertEquals(a.exactKey, b.exactKey);

        TransactionFingerprintStore.Fingerprint diffAmount = TransactionFingerprintStore.build(
                10.42, 2, "余额宝-单次转入", "", "", 0,
                0L, "交易订单号 202612141601350001");
        assertNotEquals(a.exactKey, diffAmount.exactKey);
    }

    @Test
    public void exactFingerprintUsesTimeAmountAndCounterparty() {
        long t = 1_797_000_000_000L; // 精确到秒的时间戳
        TransactionFingerprintStore.Fingerprint a = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "生椰拿铁", "零钱", 0, t, TimeRules.PRECISION_SECOND, "瑞幸咖啡 28.50");
        TransactionFingerprintStore.Fingerprint b = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "生椰拿铁", "零钱", 0, t, TimeRules.PRECISION_SECOND, "瑞幸咖啡 28.50");
        assertTrue(a.hasExact());
        assertEquals(a.exactKey, b.exactKey);

        TransactionFingerprintStore.Fingerprint nextSecond = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "生椰拿铁", "零钱", 0, t + 1000L, TimeRules.PRECISION_SECOND, "瑞幸咖啡 28.50");
        assertNotEquals("不同秒的交易必须区分", a.exactKey, nextSecond.exactKey);

        TransactionFingerprintStore.Fingerprint otherMerchant = TransactionFingerprintStore.build(
                28.50, 0, "星巴克", "", "零钱", 0, t, TimeRules.PRECISION_SECOND, "星巴克 28.50");
        assertNotEquals("不同交易对方必须区分", a.exactKey, otherMerchant.exactKey);

        TransactionFingerprintStore.Fingerprint otherType = TransactionFingerprintStore.build(
                28.50, 1, "瑞幸咖啡", "生椰拿铁", "零钱", 0, t, TimeRules.PRECISION_SECOND, "瑞幸咖啡 28.50");
        assertNotEquals("不同收支方向必须区分", a.exactKey, otherType.exactKey);
    }

    @Test
    public void minuteAndDatePrecisionDoNotProduceExactFingerprint() {
        long t = 1_797_000_000_000L;
        TransactionFingerprintStore.Fingerprint minute = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_MINUTE, "瑞幸咖啡 28.50");
        assertFalse("分钟级（秒=00 填充）不得生成精确指纹", minute.hasExact());
        TransactionFingerprintStore.Fingerprint date = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_DATE, "瑞幸咖啡 28.50");
        assertFalse("日期级（00:00:00 填充）不得生成精确指纹", date.hasExact());
        // 但两者都保留短窗口指纹，可走 15 秒跨通道合并
        assertTrue(minute.isUsable());
        assertTrue(date.isUsable());

        // 同一分钟内同金额同商户的两笔消费：分钟级无精确指纹，不会被永久键吞单
        TransactionFingerprintStore.Fingerprint second = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t + 30_000L, TimeRules.PRECISION_MINUTE, "瑞幸咖啡 28.50");
        assertEquals("", second.exactKey);
    }

    @Test
    public void exactFingerprintTtlIsSevenDays() {
        long t = 1_797_000_000_000L;
        assertTrue(TransactionFingerprintStore.isExactAlive(t, t));
        assertTrue(TransactionFingerprintStore.isExactAlive(t, t + TransactionFingerprintStore.EXACT_TTL_MS));
        assertFalse(TransactionFingerprintStore.isExactAlive(t, t + TransactionFingerprintStore.EXACT_TTL_MS + 1L));
        assertEquals(7L * 24L * 60L * 60L * 1000L, TransactionFingerprintStore.EXACT_TTL_MS);
    }

    @Test
    public void extractOrderIdRejectsDateLikeIds() {
        assertEquals("", TransactionFingerprintStore.extractOrderId("订单号 2026-12-18"));
        assertEquals("", TransactionFingerprintStore.extractOrderId("订单号：20261218"));
        assertEquals("202612141601350001",
                TransactionFingerprintStore.extractOrderId("交易订单号 202612141601350001"));
    }

    @Test
    public void noTimeBillFallsBackToShortWindowKey() {
        TransactionFingerprintStore.Fingerprint a = TransactionFingerprintStore.build(
                10.41, 2, "余额宝-单次转入", "", "", 7, 0L, "余额宝-单次转入");
        TransactionFingerprintStore.Fingerprint b = TransactionFingerprintStore.build(
                10.41, 2, "另一条摘要", "", "别的账户文本", 7, 0L, "不一样页面文本");
        TransactionFingerprintStore.Fingerprint diffType = TransactionFingerprintStore.build(
                10.41, 0, "余额宝-单次转入", "", "", 7, 0L, "余额宝-单次转入");
        TransactionFingerprintStore.Fingerprint diffAsset = TransactionFingerprintStore.build(
                10.41, 2, "余额宝-单次转入", "", "", 8, 0L, "余额宝-单次转入");

        assertFalse(a.hasExact());
        assertTrue(a.isUsable());
        assertEquals("同金额+同账户+同方向应生成相同短指纹", a.shortKey, b.shortKey);
        assertNotEquals(diffType.shortKey, a.shortKey);
        assertNotEquals(diffAsset.shortKey, a.shortKey);
    }

    @Test
    public void shortWindowIsFifteenSeconds() {
        assertEquals(15_000L, TransactionFingerprintStore.SHORT_WINDOW_MS);
        long t = 1_700_000_000_000L;
        assertTrue(TransactionFingerprintStore.isShortWindowHit(t, t));
        assertTrue(TransactionFingerprintStore.isShortWindowHit(t, t + 15_000L));
        assertFalse(TransactionFingerprintStore.isShortWindowHit(t, t + 15_001L));
        assertFalse(TransactionFingerprintStore.isShortWindowHit(0L, t));
        assertFalse(TransactionFingerprintStore.isShortWindowHit(-1L, t));
    }

    @Test
    public void counterpartyNormalizationIgnoresCaseSpaceAndPunctuation() {
        TransactionFingerprintStore.Fingerprint a = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡（万达店）", "", "", 0, 1_797_000_000_000L,
                TimeRules.PRECISION_SECOND, "");
        TransactionFingerprintStore.Fingerprint b = TransactionFingerprintStore.build(
                28.50, 0, " 瑞幸咖啡 万达店 ", "", "", 0, 1_797_000_000_000L,
                TimeRules.PRECISION_SECOND, "");
        assertTrue(a.hasExact());
        assertEquals(a.exactKey, b.exactKey);
    }
}