package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * {@link ParsedBill.Parser#parse(ChannelRule, String, List, List)} 区分页面判定行与字段提取行。
 */
public class ParsedBillValueLinesTest {

    private static ChannelRule testChannel() {
        return new ChannelRule.Builder("test-channel", "测试渠道")
                .category("购物")
                .expense("支付成功")
                .build();
    }

    @Test
    public void valueLines_ignoreContentDescriptionNoiseForAmountAndMerchant() {
        // lines 含 contentDescription 噪声（图标 desc 里的金额/商户词），valueLines 只有真实 text
        List<String> allLines = Arrays.asList(
                "支付成功", "¥99.00", "关闭", "返回", "¥28.50", "收款方", "益禾堂");
        List<String> textOnly = Arrays.asList(
                "支付成功", "¥28.50", "收款方", "益禾堂");
        ParsedBill bill = ParsedBill.Parser.parse(testChannel(),
                "支付成功\n¥28.50\n收款方\n益禾堂", allLines, textOnly);
        assertTrue(bill.isValid());
        assertEquals(28.50, bill.amount, 0.001);
        assertEquals("益禾堂", bill.merchant);
    }

    @Test
    public void valueLines_emptyFallsBackToAllLines() {
        List<String> allLines = Arrays.asList("支付成功", "¥18.00", "收款方", "益禾堂");
        ParsedBill bill = ParsedBill.Parser.parse(testChannel(),
                "支付成功\n¥18.00\n收款方\n益禾堂", allLines, java.util.Collections.emptyList());
        assertTrue(bill.isValid());
        assertEquals(18.00, bill.amount, 0.001);
        assertEquals("益禾堂", bill.merchant);
    }
}
