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
    public void paidAndCouponAmountsOnSameLineResolveIndependently() {
        String text = "支付成功 ¥3.22 到店支付立减券 -¥2.78";

        ParsedBill bill = ParsedBill.Parser.parse(testChannel(), text);

        assertTrue(bill.isValid());
        assertEquals(3.22d, bill.amount, 0.001d);
    }
}
