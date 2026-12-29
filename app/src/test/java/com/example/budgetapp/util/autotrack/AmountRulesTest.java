package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 解析层单元测试：用真实账单文本验证从 APK 抄录的正则是否可用。
 *
 * <p>测试数据来源：各渠道真实账单页面的文本形态（字段标签 + 值），
 * 字段标签与状态词逐字取自反编译报告，见各测试方法注释中的出处。</p>
 */
public class AmountRulesTest {

    // ==================== 金额清洗（附件4 B4-0a） ====================

    @Test
    public void clean_stripsCurrencyAndCommaAndYuan() {
        // 出处：附件4 B4-0a，action/c.a 链式 replace 剥离 ￥ ¥ , ， 元
        assertEquals("1234.56", AmountRules.clean("￥1,234.56元"));
        assertEquals("1234.56", AmountRules.clean("¥1,234.56"));
        assertEquals("99.9", AmountRules.clean("99.9元"));
        assertEquals("0", AmountRules.clean("0元"));
    }

    @Test
    public void parseAmount_handlesCommonFormats() {
        assertEquals(1234.56d, AmountRules.parseAmount("¥1,234.56"), 0.001d);
        assertEquals(88d, AmountRules.parseAmount("88元"), 0.001d);
        assertEquals(-50d, AmountRules.parseAmount("-50.00"), 0.001d);
        // 无效输入
        assertEquals(-1d, AmountRules.parseAmount(""), 0.001d);
        assertEquals(-1d, AmountRules.parseAmount("元"), 0.001d);
    }

    // ==================== 金额提取 ====================

    @Test
    public void extractAmounts_wechatPaySuccessPage() {
        // 微信支付成功页典型文本（字段标签出处：附件4 R3）
        String text = "微信支付\n付款成功\n￥28.50\n付款方式\n零钱\n商户全称\n益禾堂";
        List<Double> amounts = AmountRules.extractAmounts(text);
        assertFalse("应能提取到金额", amounts.isEmpty());
        assertEquals(28.50d, amounts.get(0), 0.001d);
    }

    @Test
    public void extractAmounts_alipayBillDetail() {
        // 支付宝账单详情页（字段标签出处：附件4 R2）
        String text = "账单详情\n支付成功\n-88.00\n收款方\n盒马鲜生\n支付时间\n2024-12-08 21:04:33";
        List<Double> amounts = AmountRules.extractAmounts(text);
        assertFalse(amounts.isEmpty());
        assertEquals(88.00d, amounts.get(0), 0.001d);
    }

    @Test
    public void findPrimaryAmount_prefersPaidAmountOverOriginalDiscountAndSavings() {
        List<String> lines = java.util.Arrays.asList(
                "支付成功",
                "-3.22",
                "原价",
                "¥6.00",
                "首件立减3元",
                "到店支付立减券",
                "-¥2.78",
                "本单已省1.88元",
                "拼多多累计为你省1417.42元"
        );

        AmountRules.AmountCandidate primary = AmountRules.findPrimaryAmount(lines);
        assertNotNull(primary);
        assertEquals(3.22d, primary.value, 0.001d);
    }

    @Test
    public void findPrimaryAmount_doesNotTreatCumulativeSavingsAsPaidAmount() {
        List<String> lines = java.util.Arrays.asList(
                "本单已省1.88元",
                "拼多多累计为你省1417.42元"
        );
        assertNull(AmountRules.findPrimaryAmount(lines));
    }

    @Test
    public void findPrimaryAmount_prefersPaidAmountOverTotalReduction() {
        List<String> lines = java.util.Arrays.asList(
                "优惠解析",
                "共减¥12.00",
                "实付款 ¥28.50"
        );
        AmountRules.AmountCandidate primary = AmountRules.findPrimaryAmount(lines);
        assertNotNull(primary);
        assertEquals(28.50d, primary.value, 0.001d);
        assertNull(AmountRules.findPrimaryAmount(java.util.Arrays.asList("优惠解析", "共减¥12.00")));
    }

    @Test
    public void firstAmount_doesNotReturnAmountDueAsPaidAmount() {
        assertEquals(-1d, AmountRules.firstAmount("应付 1.13元"), 0.001d);
        assertNull(AmountRules.findPrimaryAmount(java.util.Arrays.asList("应付金额", "1.13元")));
    }

    @Test
    public void extractAmounts_thousandsSeparator() {
        // 千分位金额，出处：附件1 R1 / R11
        String text = "实付款 ¥1,234.00 元";
        assertEquals(1234.00d, AmountRules.firstAmount(text), 0.001d);
    }

    @Test
    public void extractAmounts_doesNotMatchPureIntegerNoise() {
        // 纯数字噪声（订单号）不应被优先当作金额
        String text = "订单号 2024120812345678\n金额 ¥66.00";
        double v = AmountRules.firstAmount(text);
        assertEquals("应提取 66.00 而非订单号", 66.00d, v, 0.001d);
    }

    // ==================== 方向判定（附件1 R14/R15） ====================

    @Test
    public void looksExpense_detectsMinusAndKeyword() {
        assertTrue(AmountRules.looksExpense("支出 ¥28.50"));
        assertTrue(AmountRules.looksExpense("-￥28.50"));
        assertTrue(AmountRules.looksExpense("-28.50"));
        assertFalse(AmountRules.looksExpense("+28.50"));
    }

    @Test
    public void looksIncome_detectsPlusAndKeyword() {
        assertTrue(AmountRules.looksIncome("收入 ¥28.50"));
        assertTrue(AmountRules.looksIncome("+￥28.50"));
        assertFalse(AmountRules.looksIncome("-28.50"));
    }

    // ==================== 中文大写金额（附件4 B4-0e） ====================

    @Test
    public void cnAmount_matchesArabicWithYuan() {
        // 「元」单位后接角/分
        java.util.regex.Matcher m = AmountRules.CN_AMOUNT_WITH_UNIT.matcher("共计128元5角");
        assertTrue("应命中中文金额正则", m.find());
        assertEquals("128", m.group(1));
    }

    @Test
    public void thousandsAmount_matchesCommaGrouped() {
        java.util.regex.Matcher m = AmountRules.THOUSANDS_AMOUNT.matcher("¥1,234.00");
        assertTrue(m.find());
        assertEquals("1,234.00", m.group(1));
    }

    // ==================== 标签级金额（附件1 R14） ====================

    @Test
    public void labelAmount_matchesLabelThenNumber() {
        String text = "实付款 28.50";
        assertTrue(AmountRules.LABEL_AMOUNT.matcher(text).find());
    }

    @Test
    public void lineAmount_matchesStandaloneLine() {
        // 整行只有符号+金额，出处：附件1 R14 y4
        assertTrue(AmountRules.LINE_AMOUNT.matcher("-28.50").find());
        assertTrue(AmountRules.LINE_AMOUNT.matcher("+¥1,234.00").find());
        assertFalse(AmountRules.LINE_AMOUNT.matcher("实付28.50").find());
    }

    @Test
    public void rejectsMalformedCommaAndMultiDotAndKeepsOriginalPriceSeparate() {
        assertEquals(-1d, AmountRules.parseAmount("10,00"), 0.001d);
        assertEquals(-1d, AmountRules.parseAmount("1.234.56"), 0.001d);
        assertTrue(AmountRules.extractAmounts("¥10,00").isEmpty());
        assertTrue(AmountRules.extractAmounts("¥1.234.56").isEmpty());
        assertEquals(1234.56d, AmountRules.firstAmount("实付 ¥1,234.56"), 0.001d);

        AmountRules.AmountCandidate sameLine = AmountRules.findPrimaryAmount(
                java.util.Arrays.asList("实付¥9.9 原价¥50.00"));
        assertNotNull(sameLine);
        assertEquals(9.9d, sameLine.value, 0.001d);

        AmountRules.AmountCandidate discountAfterPaid = AmountRules.findPrimaryAmount(
                java.util.Arrays.asList("实付后优惠¥5.00", "¥38.00"));
        assertNotNull(discountAfterPaid);
        assertEquals(38.0d, discountAfterPaid.value, 0.001d);
    }
}
