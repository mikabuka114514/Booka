package com.example.budgetapp.util.autotrack;

import android.content.SharedPreferences;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
    public void perRecordIdentifiersKeepOneExactKeyEachAndAcceptShortNumericSerials() {
        TransactionFingerprintStore.Fingerprint both =
                TransactionFingerprintStore.buildWithIdentifiers(
                        12.34d, 0, "便利店", "", "", 0, 0L,
                        TimeRules.PRECISION_NONE,
                        "ORDERABC123456", "12345678", "¥");

        assertEquals(2, both.exactKeys.size());

        TransactionFingerprintStore.Fingerprint transactionOnly =
                TransactionFingerprintStore.buildWithIdentifiers(
                        12.34d, 0, "便利店", "", "", 0, 0L,
                        TimeRules.PRECISION_NONE,
                        "", "12345678", "¥");
        assertTrue(transactionOnly.hasExact());
        assertEquals(1, transactionOnly.exactKeys.size());
        assertEquals("12345678", transactionOnly.orderId);

        TransactionFingerprintStore.Fingerprint dateLikeSerial =
                TransactionFingerprintStore.buildWithIdentifiers(
                        12.34d, 0, "便利店", "", "", 0, 0L,
                        TimeRules.PRECISION_NONE,
                        "", "20261223", "¥");
        assertFalse(dateLikeSerial.hasExact());
        TransactionFingerprintStore.Fingerprint orderLabel =
                TransactionFingerprintStore.buildWithIdentifiers(
                        12.34d, 0, "便利店", "", "", 0, 0L,
                        TimeRules.PRECISION_NONE,
                        "PAYMENTABC123456", "", "¥");
        TransactionFingerprintStore.Fingerprint transactionLabel =
                TransactionFingerprintStore.buildWithIdentifiers(
                        12.34d, 0, "便利店", "", "", 0, 0L,
                        TimeRules.PRECISION_NONE,
                        "", "PAYMENTABC123456", "¥");
        assertEquals(orderLabel.exactKey, transactionLabel.exactKey);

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

    @Test
    public void remarkEmptyKeepsMerchantInExactKey() {
        long t = 1_797_000_000_000L;
        TransactionFingerprintStore.Fingerprint luckin = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_SECOND, "");
        TransactionFingerprintStore.Fingerprint starbucks = TransactionFingerprintStore.build(
                28.50, 0, "星巴克", "", "零钱", 0, t, TimeRules.PRECISION_SECOND, "");
        assertTrue(luckin.hasExact());
        assertTrue(starbucks.hasExact());
        assertNotEquals("remark 为空时不能丢失商户维度", luckin.exactKey, starbucks.exactKey);
    }

    @Test
    public void extractOrderIdSkipsInvalidFirstMatch() {
        assertEquals("202612141601350001", TransactionFingerprintStore.extractOrderId(
                "订单号 20261218\n交易订单号 202612141601350001"));
        assertEquals("", TransactionFingerprintStore.extractOrderId("订单号 20261218"));
    }

    @Test
    public void orderIdAndTimeKeysAreBothKept() {
        long t = 1_797_000_000_000L;
        TransactionFingerprintStore.Fingerprint timeOnly = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_SECOND, "");
        TransactionFingerprintStore.Fingerprint withOrder = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_SECOND,
                "交易订单号 ORDER123456");
        assertEquals(2, withOrder.exactKeys.size());
        assertTrue("带单号交易的精确键集合应包含秒级时间键",
                withOrder.exactKeys.contains(timeOnly.exactKey));
        assertEquals(withOrder.exactKey, withOrder.exactKeySpec().split(",")[0]);
    }

    @Test
    public void negativeClockDifferenceDoesNotCountAsAlive() {
        long t = 1_700_000_000_000L;
        assertFalse(TransactionFingerprintStore.isShortWindowHit(t, t - 1L));
        assertFalse(TransactionFingerprintStore.isExactAlive(t, t - 1L));
        assertFalse(TransactionFingerprintStore.isExactAlive(t, 0L));
    }

    @Test
    public void shortEntryConflictsOnDifferentOrderOrCounterparty() {
        TransactionFingerprintStore.Fingerprint orderA = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_A");
        TransactionFingerprintStore.Fingerprint orderB = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_B");
        assertTrue(TransactionFingerprintStore.shortEntryConflicts("ORDER_A", "瑞幸咖啡", orderB));
        assertFalse(TransactionFingerprintStore.shortEntryConflicts("ORDER_A", "瑞幸咖啡", orderA));
        TransactionFingerprintStore.Fingerprint otherShop = TransactionFingerprintStore.build(
                18.00, 0, "便利店", "", "", 3, 0L, "");
        assertTrue(TransactionFingerprintStore.shortEntryConflicts("", "瑞幸咖啡", otherShop));
        // 与 Room 口径统一：规范化精确相等才视为同一交易对方
        TransactionFingerprintStore.Fingerprint sameBrand = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡万达店", "", "", 3, 0L, "");
        assertTrue(TransactionFingerprintStore.shortEntryConflicts("", "瑞幸咖啡", sameBrand));
    }

    @Test
    public void recordWithDifferentOrderIdIsNotDuplicateWithinWindow() {
        SharedPreferences sp = new FakePrefs();
        long t = 1_797_000_000_000L;
        long e = 50_000L;
        TransactionFingerprintStore.Fingerprint orderA = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_A");
        TransactionFingerprintStore.Fingerprint orderB = TransactionFingerprintStore.build(
                18.00, 0, "便利店", "", "", 3, 0L, "交易订单号 ORDER_B");
        TransactionFingerprintStore.record(sp, orderA, t, e);
        assertTrue("同一笔再次到达应视为重复",
                TransactionFingerprintStore.isDuplicate(sp, orderA, t + 5_000L, e + 5_000L));
        assertFalse("同额但单号/商户不同的连刷不得被短窗口合并",
                TransactionFingerprintStore.isDuplicate(sp, orderB, t + 5_000L, e + 5_000L));
    }

    @Test
    public void timeOnlyThenOrderIdWithSecondTimeIsDuplicate() {
        SharedPreferences sp = new FakePrefs();
        long t = 1_797_000_000_000L;
        long e = 80_000L;
        TransactionFingerprintStore.Fingerprint timeOnly = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_SECOND, "");
        TransactionFingerprintStore.Fingerprint withOrder = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_SECOND,
                "交易订单号 ORDER123456");
        TransactionFingerprintStore.record(sp, timeOnly, t, e);
        assertTrue("先无单号后有单号（超 15 秒）仍应识别为同一笔",
                TransactionFingerprintStore.isDuplicate(sp, withOrder, t + 60_000L, e + 60_000L));
    }

    @Test
    public void reservationExcludesSelfAndSeesOtherChannel() {
        SharedPreferences sp = new FakePrefs();
        long t = 1_797_000_000_000L;
        long e = 20_000L;
        TransactionFingerprintStore.Fingerprint fp = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_A");
        assertTrue(TransactionFingerprintStore.reserve(sp, fp, t, e));
        assertFalse("已占位的同一笔再次 reserve 应判重",
                TransactionFingerprintStore.reserve(sp, fp, t + 1L, e + 1L));
        assertFalse("确认窗复核应排除本次自占位",
                TransactionFingerprintStore.isDuplicateExcludingReservation(sp, fp, t, t + 2_000L, e + 2_000L));
        TransactionFingerprintStore.release(sp, fp, t);
        assertFalse("释放后同笔可再次占位",
                TransactionFingerprintStore.isDuplicate(sp, fp, t + 3_000L, e + 3_000L));
    }

    @Test
    public void roomShortFingerprintStorageKeepsDifferentSameAmountMerchantsSeparate() {
        TransactionFingerprintStore.Fingerprint luckin = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "");
        TransactionFingerprintStore.Fingerprint convenience = TransactionFingerprintStore.build(
                18.00, 0, "便利店", "", "", 3, 0L, "");
        TransactionFingerprintStore.Fingerprint sameLuckin = TransactionFingerprintStore.build(
                18.00, 0, " 瑞幸咖啡 ", "", "", 3, 0L, "");

        assertEquals(luckin.shortKey, convenience.shortKey);
        assertNotEquals(
                TransactionFingerprintStore.shortFingerprintStorageKey(luckin),
                TransactionFingerprintStore.shortFingerprintStorageKey(convenience));
        assertEquals(
                TransactionFingerprintStore.shortFingerprintStorageKey(luckin),
                TransactionFingerprintStore.shortFingerprintStorageKey(sameLuckin));
    }

    @Test
    public void roomMetadataDigestsRejectDifferentOrderOrCounterparty() {
        String storedOrder = TransactionFingerprintStore.digestOrderId("ORDER_A");
        String storedCounterparty = TransactionFingerprintStore.digestCounterparty("瑞幸咖啡");

        TransactionFingerprintStore.Fingerprint same = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_A");
        TransactionFingerprintStore.Fingerprint otherOrder = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_B");
        TransactionFingerprintStore.Fingerprint otherMerchant = TransactionFingerprintStore.build(
                18.00, 0, "便利店", "", "", 3, 0L, "交易订单号 ORDER_A");

        assertFalse(TransactionFingerprintStore.shortEntryConflictsDigests(
                storedOrder, storedCounterparty, same));
        assertTrue(TransactionFingerprintStore.shortEntryConflictsDigests(
                storedOrder, storedCounterparty, otherOrder));
        assertTrue(TransactionFingerprintStore.shortEntryConflictsDigests(
                storedOrder, storedCounterparty, otherMerchant));
    }

    @Test
    public void finalEditedAmountAndAssetProduceNewShortFingerprint() {
        TransactionFingerprintStore.Fingerprint original = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "");
        TransactionFingerprintStore.Fingerprint changedAmount = TransactionFingerprintStore.build(
                18.50, 0, "瑞幸咖啡", "", "", 3, 0L, "");
        TransactionFingerprintStore.Fingerprint changedAsset = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 4, 0L, "");

        assertNotEquals(original.shortKey, changedAmount.shortKey);
        assertNotEquals(original.shortKey, changedAsset.shortKey);
    }

    @Test
    public void joinedExactKeySpecRestoresMultipleKeys() {
        TransactionFingerprintStore.Fingerprint fp =
                new TransactionFingerprintStore.Fingerprint("keyA,keyB", "short");
        assertEquals(2, fp.exactKeys.size());
        assertEquals("keyA", fp.exactKey);
        assertEquals("keyA,keyB", fp.exactKeySpec());
    }

    @Test
    public void shortEntriesPersistHashedMetadataAndPruneExpiredRows() {
        SharedPreferences sp = new FakePrefs();
        long t = 1_797_000_000_000L;
        long e = 50_000L;
        TransactionFingerprintStore.Fingerprint orderA = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_A");
        TransactionFingerprintStore.Fingerprint orderB = TransactionFingerprintStore.build(
                18.00, 0, "星巴克", "", "", 3, 0L, "交易订单号 ORDER_B");

        TransactionFingerprintStore.record(sp, orderA, t, e);
        String stored = sp.getString("short_entries", "");
        assertFalse("SP 不得明文存储订单号", stored.contains("ORDER_A"));
        assertFalse("SP 不得明文存储商户名", stored.contains("瑞幸咖啡"));
        assertTrue("SP 短窗口元数据应带 h: 摘要前缀", stored.contains("|h:"));

        long laterWall = t + TransactionFingerprintStore.SHORT_WINDOW_MS + 1_000L;
        long laterElapsed = e + TransactionFingerprintStore.SHORT_WINDOW_MS + 1_000L;
        TransactionFingerprintStore.record(sp, orderB, laterWall, laterElapsed);
        String updated = sp.getString("short_entries", "");
        assertEquals("过期短窗口条目应被清理", 1, updated.split("\\n").length);
    }

    @Test
    public void handlesInvalidAmountsCurrencyPrecisionSourceScopeDualLookupAndExpiredRefresh() {
        assertFalse(TransactionFingerprintStore.buildWithIdentifiers(
                Double.NaN, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "ORDER12345", "", "¥").isUsable());
        assertFalse(TransactionFingerprintStore.buildWithIdentifiers(
                Double.POSITIVE_INFINITY, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "ORDER12345", "", "¥").isUsable());
        assertFalse(TransactionFingerprintStore.buildWithIdentifiers(
                -5.0, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "ORDER12345", "", "¥").isUsable());

        TransactionFingerprintStore.Fingerprint jpyA = TransactionFingerprintStore.buildWithIdentifiers(
                100.0, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "ORDERABC123", "", "JPY");
        TransactionFingerprintStore.Fingerprint jpyB = TransactionFingerprintStore.buildWithIdentifiers(
                101.0, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "ORDERABC123", "", "円");
        assertNotEquals(jpyA.exactKey, jpyB.exactKey);

        TransactionFingerprintStore.Fingerprint bankA = TransactionFingerprintStore.buildWithIdentifiers(
                10.0, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "", "123456", "¥", "com.bank.a");
        TransactionFingerprintStore.Fingerprint bankB = TransactionFingerprintStore.buildWithIdentifiers(
                10.0, 0, "店", "", "", 0, 0L, TimeRules.PRECISION_NONE, "", "123456", "¥", "com.bank.b");
        assertNotEquals(bankA.exactKey, bankB.exactKey);

        TransactionFingerprintStore.Fingerprint cnyYuan = TransactionFingerprintStore.buildWithIdentifiers(
                18.0, 0, "瑞幸咖啡", "", "", 3, 0L, TimeRules.PRECISION_NONE, "ORDER_CNY_1", "", "¥");
        TransactionFingerprintStore.Fingerprint cnyIso = TransactionFingerprintStore.buildWithIdentifiers(
                18.0, 0, "瑞幸咖啡", "", "", 3, 0L, TimeRules.PRECISION_NONE, "ORDER_CNY_1", "", "CNY");
        TransactionFingerprintStore.Fingerprint cnyEmpty = TransactionFingerprintStore.buildWithIdentifiers(
                18.0, 0, "瑞幸咖啡", "", "", 3, 0L, TimeRules.PRECISION_NONE, "ORDER_CNY_1", "", "");
        assertEquals(cnyYuan.exactKey, cnyIso.exactKey);
        assertEquals(cnyYuan.exactKey, cnyEmpty.exactKey);
        assertEquals(cnyYuan.shortKey, cnyIso.shortKey);
        assertEquals(cnyYuan.shortKey, cnyEmpty.shortKey);

        // 过渡期双查：旧版无盐 SHA-256 摘要仍可被短窗口冲突检查正确识别
        String legacyOrder = TransactionFingerprintStore.sha256("order-id|order_a");
        String legacyCp = TransactionFingerprintStore.sha256("counterparty|瑞幸咖啡");
        TransactionFingerprintStore.Fingerprint same = TransactionFingerprintStore.build(
                18.00, 0, "瑞幸咖啡", "", "", 3, 0L, "交易订单号 ORDER_A");
        TransactionFingerprintStore.Fingerprint other = TransactionFingerprintStore.build(
                18.00, 0, "星巴克", "", "", 3, 0L, "交易订单号 ORDER_A");
        assertFalse(TransactionFingerprintStore.shortEntryConflictsDigests(legacyOrder, legacyCp, same));
        assertTrue(TransactionFingerprintStore.shortEntryConflictsDigests(legacyOrder, legacyCp, other));

        // 跨重启 bootCount 不一致时回退墙钟比较
        long t = 1_797_000_000_000L;
        assertFalse(TransactionFingerprintStore.isExactAlive(
                t, 10_000L, 1, t + TransactionFingerprintStore.EXACT_TTL_MS + 1L, 20_000L, 2));

        // 过期精确键重入时刷新时间戳并重新存活
        SharedPreferences sp = new FakePrefs();
        TransactionFingerprintStore.record(sp, same, t, 10_000L);
        long expired = t + TransactionFingerprintStore.EXACT_TTL_MS + 10_000L;
        assertFalse(TransactionFingerprintStore.isDuplicate(sp, same, expired, 20_000L));
        TransactionFingerprintStore.record(sp, same, expired, 20_000L);
        assertTrue(TransactionFingerprintStore.isDuplicate(sp, same, expired + 1_000L, 21_000L));

        // 10 秒内同额同店连刷两笔（订单号不同）不得被短窗口误合并
        TransactionFingerprintStore.Fingerprint tap1 = TransactionFingerprintStore.buildWithIdentifiers(
                2.00, 0, "北京公交", "", "", 5, t, TimeRules.PRECISION_MINUTE, "BUS_ORDER_0001", "", "¥");
        TransactionFingerprintStore.Fingerprint tap2 = TransactionFingerprintStore.buildWithIdentifiers(
                2.00, 0, "北京公交", "", "", 5, t + 10_000L, TimeRules.PRECISION_MINUTE, "BUS_ORDER_0002", "", "¥");
        TransactionFingerprintStore.record(sp, tap1, t, 30_000L);
        assertFalse("10秒内不同订单号的公交连刷不得被短窗口误吞",
                TransactionFingerprintStore.isDuplicate(sp, tap2, t + 10_000L, 40_000L));
    }

    @Test
    public void exactIndexCacheHandlesBatchInsertAndDirectPrefsClear() {
        SharedPreferences sp = new FakePrefs();
        long t = 1_797_000_000_000L;
        TransactionFingerprintStore.Fingerprint fp = TransactionFingerprintStore.build(
                28.50, 0, "瑞幸咖啡", "", "零钱", 0, t, TimeRules.PRECISION_SECOND,
                "交易订单号 ORDER_CACHE_01");
        assertEquals(2, fp.exactKeys.size());
        TransactionFingerprintStore.record(sp, fp, t, 10_000L);
        assertTrue(TransactionFingerprintStore.isDuplicate(sp, fp, t + 1_000L, 11_000L));
        sp.edit().clear().commit();
        assertFalse(TransactionFingerprintStore.isDuplicate(sp, fp, t + 2_000L, 12_000L));
    }

    /** 测试用内存 SharedPreferences 实现。 */
    private static final class FakePrefs implements SharedPreferences {
        private final Map<String, Object> data = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
        @Override public String getString(String key, String defValue) {
            Object v = data.get(key);
            return v instanceof String ? (String) v : defValue;
        }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) {
            Object v = data.get(key);
            if (v instanceof Set) return new HashSet<>((Set<String>) v);
            return defValues;
        }
        @Override public int getInt(String key, int defValue) {
            Object v = data.get(key);
            return v instanceof Integer ? (Integer) v : defValue;
        }
        @Override public long getLong(String key, long defValue) {
            Object v = data.get(key);
            return v instanceof Long ? (Long) v : defValue;
        }
        @Override public float getFloat(String key, float defValue) {
            Object v = data.get(key);
            return v instanceof Float ? (Float) v : defValue;
        }
        @Override public boolean getBoolean(String key, boolean defValue) {
            Object v = data.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }
        @Override public boolean contains(String key) { return data.containsKey(key); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }

        @Override public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private boolean cleared = false;
                @Override public Editor putString(String key, String value) { pending.put(key, value); return this; }
                @Override public Editor putStringSet(String key, Set<String> values) { pending.put(key, values); return this; }
                @Override public Editor putInt(String key, int value) { pending.put(key, value); return this; }
                @Override public Editor putLong(String key, long value) { pending.put(key, value); return this; }
                @Override public Editor putFloat(String key, float value) { pending.put(key, value); return this; }
                @Override public Editor putBoolean(String key, boolean value) { pending.put(key, value); return this; }
                @Override public Editor remove(String key) { pending.put(key, null); return this; }
                @Override public Editor clear() { cleared = true; return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() {
                    if (cleared) data.clear();
                    for (Map.Entry<String, Object> e : pending.entrySet()) {
                        if (e.getValue() == null) data.remove(e.getKey());
                        else data.put(e.getKey(), e.getValue());
                    }
                }
            };
        }
    }
}