package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
    public void valueLines_missingDirectionIsFilledFromContentDescriptionLines() {
        // 招行「交易详情」：text 行只有无符号金额，收支方向只在 Image 的 contentDescription 里（D:【支出】）
        List<String> rawLines = Arrays.asList(
                "交易详情", "收款方", "深圳市腾讯计算机系统有限公司", "¥5.00",
                "D:【支出】", "交易时间", "2026-12-27 12:00:00", "交易类型", "快捷支付");
        List<String> valueLines = Arrays.asList(
                "交易详情", "收款方", "深圳市腾讯计算机系统有限公司", "¥5.00",
                "交易时间", "2026-12-27 12:00:00", "交易类型", "快捷支付");
        String text = String.join("\n", rawLines);

        // 对照：完全拿不到 desc 行时，方向未知 → 无效账单（此时才依赖回退门控）
        ParsedBill textOnly = ParsedBill.Parser.parse(null, text, valueLines, valueLines);
        assertEquals("完全没有方向信息时应判不出方向", -1, textOnly.type);
        assertFalse("方向未知的结果不能直接算有效账单", textOnly.isValid());

        // 首轮从 rawLines（含 desc）补齐方向：extractLines 用 valueLines 取字段，缺失字段（方向）再用整页行补齐
        ParsedBill first = ParsedBill.Parser.parse(null, text, rawLines, valueLines);
        assertTrue("首轮即可从 D:【支出】 判出方向并得到有效账单", first.isValid());
        assertEquals("D:【支出】应判为支出", 0, first.type);
        assertEquals(5.00d, first.amount, 0.001d);
        assertEquals("深圳市腾讯计算机系统", first.merchant);

        assertTrue("desc 增量行含方向词时门控也必须放行（兜底）",
                UnifiedPipelinePrefilter.shouldRetryWithRawLines(valueLines, rawLines));
        ParsedBill retry = ParsedBill.Parser.parse(null, text, rawLines, null);
        assertTrue("含 desc 行重解析应得到有效账单", retry.isValid());
        assertTrue(retry.hasBillEvidence());
        assertEquals(5.00d, retry.amount, 0.001d);
        assertEquals("D:【支出】应判为支出", 0, retry.type);
    }

    @Test
    public void valueLines_incomeDescDirectionIsRecognized() {
        List<String> rawLines = Arrays.asList(
                "交易详情", "收款方", "某商户", "¥0.28",
                "D:【收入】", "交易时间", "2026-12-27 12:00:00", "交易类型", "快捷支付");
        List<String> valueLines = Arrays.asList(
                "交易详情", "收款方", "某商户", "¥0.28",
                "交易时间", "2026-12-27 12:00:00", "交易类型", "快捷支付");
        String text = String.join("\n", rawLines);

        ParsedBill first = ParsedBill.Parser.parse(null, text, rawLines, valueLines);
        assertEquals("D:【收入】应判为收入", 1, first.type);
        assertEquals(0.28d, first.amount, 0.001d);
        assertTrue(first.isValid());

        ParsedBill retry = ParsedBill.Parser.parse(null, text, rawLines, null);
        assertTrue(retry.isValid());
        assertEquals(0.28d, retry.amount, 0.001d);
        assertEquals("D:【收入】应判为收入", 1, retry.type);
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
