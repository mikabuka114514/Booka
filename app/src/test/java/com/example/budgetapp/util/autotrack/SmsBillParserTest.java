package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SmsBillParserTest {

    @Test
    public void deliveryModeNormalizationKeepsKnownModesAndFallsBackToNotification() {
        assertEquals(SmsBillParser.DELIVERY_NOTIFICATION,
                SmsBillParser.normalizeDeliveryMode(SmsBillParser.DELIVERY_NOTIFICATION));
        assertEquals(SmsBillParser.DELIVERY_POPUP,
                SmsBillParser.normalizeDeliveryMode(SmsBillParser.DELIVERY_POPUP));
        assertEquals(SmsBillParser.DELIVERY_HEADS_UP,
                SmsBillParser.normalizeDeliveryMode(SmsBillParser.DELIVERY_HEADS_UP));
        assertEquals(SmsBillParser.DELIVERY_LIVE,
                SmsBillParser.normalizeDeliveryMode(SmsBillParser.DELIVERY_LIVE));
        assertEquals(SmsBillParser.DELIVERY_NOTIFICATION, SmsBillParser.normalizeDeliveryMode(9));
        assertEquals(SmsBillParser.DELIVERY_NOTIFICATION, SmsBillParser.normalizeDeliveryMode(-1));
    }

    @Test
    public void popupModeIsNotTreatedAsNotificationDelivery() {
        assertTrue(SmsBillParser.isNotificationDelivery(SmsBillParser.DELIVERY_NOTIFICATION));
        assertTrue(SmsBillParser.isNotificationDelivery(SmsBillParser.DELIVERY_HEADS_UP));
        assertTrue(SmsBillParser.isNotificationDelivery(SmsBillParser.DELIVERY_LIVE));
        assertTrue(!SmsBillParser.isNotificationDelivery(SmsBillParser.DELIVERY_POPUP));
    }

    @Test
    public void bankInstitutionIsNotInventedAsMerchantOrAccount() {
        SmsRuleEngine.Rule rule = new SmsRuleEngine.Rule();
        rule.bank = "中国银行";

        SmsRuleEngine.Match match = new SmsRuleEngine.Match();
        match.rule = rule;
        match.amount = 12.00d;
        match.direction = 0;
        match.account = "中国银行";
        match.merchant = "";

        ParsedBill bill = SmsBillParser.toParsedBill("中国银行：您尾号4085储蓄卡消费12.00元", match);

        assertTrue(bill.isValid());
        assertEquals("", bill.merchant);
        assertEquals("中国银行", bill.sourceInstitutionName);
        assertEquals("", bill.account);
    }

    @Test
    public void failedAndPendingSmsCannotBecomeTransactionCandidates() {
        SmsRuleEngine.Rule rule = new SmsRuleEngine.Rule();
        rule.bank = "中国银行";

        SmsRuleEngine.Match match = new SmsRuleEngine.Match();
        match.rule = rule;
        match.amount = 12.00d;
        match.direction = 0;

        ParsedBill failed = SmsBillParser.toParsedBill("扣款失败12.00元", match);
        assertTrue(!failed.isValid());

        ParsedBill pending = SmsBillParser.toParsedBill("待扣款12.00元", match);
        assertTrue(!pending.isValid());
    }

    @Test
    public void explicitSmsCounterpartyIsPreservedSeparatelyFromBank() {
        SmsRuleEngine.Rule rule = new SmsRuleEngine.Rule();
        rule.bank = "中国建设银行";

        SmsRuleEngine.Match match = new SmsRuleEngine.Match();
        match.rule = rule;
        match.amount = 4.45d;
        match.direction = 0;
        match.account = "储蓄卡(4085)";
        match.merchant = "蜜雪冰城952494店";

        ParsedBill bill = SmsBillParser.toParsedBill("建设银行消费短信", match);

        assertEquals("蜜雪冰城952494店", bill.merchant);
        assertEquals("中国建设银行", bill.sourceInstitutionName);
        assertEquals("储蓄卡(4085)", bill.account);
    }

    @Test
    public void bankNameReturnedAsCounterpartyIsFiltered() {
        SmsRuleEngine.Rule rule = new SmsRuleEngine.Rule();
        rule.bank = "中国银行";

        SmsRuleEngine.Match match = new SmsRuleEngine.Match();
        match.rule = rule;
        match.amount = 1200d;
        match.direction = 0;
        match.account = "尾号4085";
        match.merchant = "中国银行";

        ParsedBill bill = SmsBillParser.toParsedBill("中国银行扣款短信", match);

        assertEquals("", bill.merchant);
        assertEquals("尾号4085", bill.account);
        assertEquals("中国银行", bill.sourceInstitutionName);
    }
}
