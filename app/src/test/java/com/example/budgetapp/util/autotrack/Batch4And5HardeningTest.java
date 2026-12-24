package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Batch 4 & Batch 5 regression tests for strict parsing, filter precedence,
 * exact catalog lookup, registry lookup, and scientific-notation rejection.
 */
public class Batch4And5HardeningTest {

    @Test
    public void bankAppCatalogRequiresExactCase() {
        assertEquals("中国工商银行", BankAppCatalog.displayName("com.icbc"));
        assertNull(BankAppCatalog.displayName("COM.ICBC"));
        assertFalse(BankAppCatalog.isBankApp("Com.Icbc"));
    }

    @Test
    public void channelRegistryResolvesRuleIdToPackageInO1() {
        assertEquals(ChannelRegistry.PKG_WECHAT, ChannelRegistry.packageForRuleId("wechat"));
        assertEquals(ChannelRegistry.PKG_ALIPAY, ChannelRegistry.packageForRuleId("alipay"));
        assertNull(ChannelRegistry.packageForRuleId("nonexistent"));
        assertNull(ChannelRegistry.packageForRuleId(null));
    }

    @Test
    public void channelRuleRejectsReverseActivitySubstringAndDiscountStrongLabel() {
        ChannelRule wechat = ChannelRegistry.forPackage(ChannelRegistry.PKG_WECHAT).get(0);
        assertFalse(wechat.matchesActivity("UI"));
        assertFalse(ChannelRule.isStrongFieldLabel("优惠金额"));
        assertFalse(ChannelRule.isStrongFieldLabel("已优惠"));
    }

    @Test
    public void amountRulesRejectsScientificNotationAndMixedText() {
        assertEquals(-1d, AmountRules.parseAmount("1e3"), 0.001d);
        assertEquals(-1d, AmountRules.parseAmount("2026年12月"), 0.001d);
        assertEquals(-1d, AmountRules.parseAmount("50."), 0.001d);
        assertEquals(-50d, AmountRules.parseAmount("-50.00"), 0.001d);
    }

    @Test
    public void merchantRulesDoesNotTruncateAtChineseOne() {
        assertEquals("第一医院", MerchantRules.extract("第一医院¥25.00"));
        assertEquals("一点点", MerchantRules.extract("一点点-¥18.00"));
    }

    @Test
    public void smsRuleEngineRunsFilterRulesBeforeParseRulesAndRejectsTrailingDot() {
        SmsRuleEngine.Rule parse = new SmsRuleEngine.Rule();
        parse.bank = "测试银行";
        parse.direction = 0;
        parse.fieldCodes = "1;i";
        parse.template = "消费#x;元【测试银行】";

        SmsRuleEngine.Rule filter = new SmsRuleEngine.Rule();
        filter.fieldCodes = "";
        filter.template = "#x;退订#x;";

        SmsRuleEngine.Match filtered = SmsRuleEngine.matchWithRules(
                Arrays.asList(parse, filter), "消费12.00元【测试银行】回复T退订");
        assertNotNull(filtered);
        assertTrue(filtered.isFilter);

        SmsRuleEngine.Match trailingDot = SmsRuleEngine.matchWithRules(
                Collections.singletonList(parse), "消费10.元【测试银行】");
        assertNotNull(trailingDot);
        assertTrue(trailingDot.amount < 0d);
    }

    @Test
    public void timeRulesRejectsRolledOverDatesAndRollsBackFutureMonthDay() {
        assertEquals(-1L, TimeRules.parseTime("2026-02-30 12:00:00"));
        long jan2 = TimeRules.parseTime("2026-01-02 10:00:00");
        long[] parsed = TimeRules.parseTimeWithPrecision("12-30 23:00", jan2);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(parsed[0]);
        assertEquals(2025, cal.get(java.util.Calendar.YEAR));
    }

    @Test
    public void paymentVisitTrackerDoesNotShareEmptyPackageId() {
        PaymentVisitTracker.resetForTest();
        String a = PaymentVisitTracker.visitIdFor("", 1000L);
        String b = PaymentVisitTracker.visitIdFor(null, 1000L);
        assertNotEquals(a, b);
    }

    @Test
    public void transactionContextClassifierBlocksBillListAndSeparatesAutoPopup() {
        TransactionContextClassifier.Classification list = TransactionContextClassifier.classify(
                Arrays.asList("全部账单", "支付成功", "¥12.00"), 0L, 1_766_480_000_000L);
        assertEquals(TransactionContextClassifier.ContextType.HISTORICAL_BILL, list.type);
        assertFalse(list.allowsConfirmation);
        assertFalse(list.allowsAutoPopup);

        TransactionContextClassifier.Classification detail = TransactionContextClassifier.classify(
                Arrays.asList("交易详情", "支付成功", "¥12.00"), 0L, 1_766_480_000_000L);
        assertTrue(detail.allowsConfirmation);
        assertFalse(detail.allowsAutoPopup);

        TransactionContextClassifier.Classification live = TransactionContextClassifier.classify(
                Arrays.asList("支付成功", "¥12.00", "瑞幸咖啡"), 1_766_480_000_000L, 1_766_480_000_000L);
        assertTrue(live.allowsAutoPopup);
    }

    @Test(expected = IllegalArgumentException.class)
    public void normalizedMoneyRejectsScientificNotation() {
        NormalizedTransaction.Money.parseMajor("1e5", "CNY");
    }

    @Test
    public void sensitivePageGuardExpandsKeywordsAndCvv() {
        assertNotNull(SensitivePageGuard.detectSensitiveText(Collections.singletonList("请输入交易密码")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Collections.singletonList("安全码 CVV")));
        assertTrue(SensitivePageGuard.isPasswordOrKeyboardClass("com.bank.SecureKeyboardView"));
        assertTrue(SensitivePageGuard.isPasswordOrKeyboardClass("com.bank.PinPadDialog"));
    }

    @Test
    public void coreSystemPackagesAreAlwaysSkipped() {
        assertTrue(AutoTrackPackagePolicy.isCoreSystemSkipPackage("com.android.systemui"));
        assertFalse(AutoTrackPackagePolicy.shouldMonitorPackage(
                null, "com.android.systemui", null, "io.github.poorka.booka", null));
    }
}
