package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ParsedBillSemanticAmountTest {

    private static ChannelRule testChannel() {
        return new ChannelRule.Builder("semantic-test", "测试支付渠道")
                .category("购物")
                .expense("支付成功")
                .build();
    }

    @Test
    public void successfulExpenseUsesPaidAmountAndNotDueDiscountOrSavings() {
        String text = "支付成功\n"
                + "应付 1.13元\n"
                + "已优惠4.88元\n"
                + "首件立减3元\n"
                + "实付金额 3.22元\n"
                + "本单已省1.88元\n"
                + "累计为你省1417.42元\n"
                + "收款方\n便利店";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertTrue(bill.isValid());
        assertEquals(3.22d, bill.amount, 0.001d);
        assertEquals(0, bill.type);
        assertEquals("便利店", bill.merchant);
    }

    @Test
    public void successfulPageWithOnlyDueAndDiscountAmountsIsNotAValidBill() {
        String text = "支付成功\n应付1.13元\n首件立减3元";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertFalse(bill.isValid());
        assertEquals(-1d, bill.amount, 0.001d);
    }

    @Test
    public void pendingPaymentPageCannotBecomeAValidBill() {
        String text = "待付款\n应付1.13元\n立即支付";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertFalse(bill.isValid());
        assertEquals(-1d, bill.amount, 0.001d);
    }

    @Test
    public void conflictingExplicitPaidAmountsAreRejected() {
        String text = "支付成功\n实付金额3.22元\n实付金额6.00元";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertFalse(bill.isValid());
        assertEquals(-1d, bill.amount, 0.001d);
    }

    @Test
    public void parsedBillKeepsMerchantAcquirerAndPaymentInstrumentSeparate() {
        String text = "支付成功\n"
                + "-12.00\n"
                + "商户简称\n淘宝平台商户\n"
                + "收单机构\n财付通支付科技有限公司\n"
                + "支付方式\n建设银行储蓄卡(4085)";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertEquals("淘宝平台商户", bill.merchant);
        assertEquals("财付通支付科技有限公司", bill.acquirerName);
        assertEquals("建设银行储蓄卡(4085)", bill.account);
    }

    @Test
    public void paidAndCouponAmountsOnSameLineResolveIndependently() {
        String text = "支付成功 ¥3.22 到店支付立减券 -¥2.78";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertTrue(bill.isValid());
        assertEquals(3.22d, bill.amount, 0.001d);
    }

    @Test
    public void parsedBillValidatesBoundsZeroPaymentAndRefundSemanticAmount() {
        ParsedBill inf = new ParsedBill();
        inf.amount = Double.POSITIVE_INFINITY;
        inf.type = 0;
        assertFalse(inf.isValid());

        ParsedBill badType = new ParsedBill();
        badType.amount = 10d;
        badType.type = 3;
        assertFalse(badType.isValid());

        ParsedBill zero = new ParsedBill();
        zero.amount = 0d;
        zero.amountExplicit = true;
        zero.type = 0;
        assertFalse(zero.isValid());
        assertTrue(zero.isValidZeroPayment());

        ChannelRule refundChannel = new ChannelRule.Builder("semantic-refund-test", "测试支付渠道")
                .category("购物")
                .expense("支付成功", "退款成功")
                .build();
        String refundText = "退款成功\n原价 ¥9.70\n退款金额 ¥4.70\n收款方\n便利店";
        ParsedBill refundBill = ParsedBill.Parser.parse(refundChannel, refundText);
        assertTrue(refundBill.isValid());
        assertEquals(4.70d, refundBill.amount, 0.001d);
    }
}
