package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 商户提取与 OCR 清洗单元测试。
 *
 * <p>正则出处：附件1 R3/R4/R5/R21（商户），附件4 R3.1（OCR 清洗）。</p>
 */
public class MerchantAndOcrTest {

    // ==================== 商户提取（附件1 R3/R4/R5） ====================

    @Test
    public void merchant_bankCardMatched() {
        // 出处：附件1 R3，Lyh/c.d 银行名正则
        String m = MerchantRules.extract("招商银行储蓄卡(1234) 消费 88.00元");
        assertTrue("应识别出银行名", m.contains("招商银行"));
    }

    @Test
    public void merchant_transferToMatched() {
        // 出处：附件1 R5，Lyh/c.e「转给 xxx」
        assertEquals("张三", MerchantRules.extract("转账成功\n转给 张三\n￥50.00"));
    }

    @Test
    public void merchant_genericMatched() {
        // 出处：附件1 R4，Lyh/c.c 中文开头 + 符号终止
        String m = MerchantRules.extract("付款给 益禾堂-￥28.50");
        assertFalse(m.isEmpty());
        assertTrue(m.contains("益禾堂"));
    }

    @Test
    public void merchant_emptyWhenNothingMatches() {
        assertEquals("", MerchantRules.extract(""));
        assertEquals("", MerchantRules.extract(null));
    }

    @Test
    public void merchant_cardTailExtracted() {
        // 出处：附件1 R21，zh/d 尾号正则
        assertEquals("1234", MerchantRules.extractCardTail("招商银行储蓄卡 尾号 1234"));
        assertEquals("6225", MerchantRules.extractCardTail("卡号：6225"));
    }

    @Test
    public void merchant_collapsesRepeatedSegmentInNote() {
        // 支付宝碰一下账单页会给出「店名-店名-消费」的重复摘要，清洗时折叠相邻重复段
        assertEquals("禧邻安便利店-消费", MerchantNameFilter.sanitize("禧邻安便利店-禧邻安便利店-消费"));
        assertEquals("禧邻安便利店 - 消费", MerchantNameFilter.sanitize("禧邻安便利店 - 禧邻安便利店 - 消费"));
        assertEquals("禧邻安便利店-消费", MerchantNameFilter.sanitize("禧邻安便利店-禧邻安便利店-禧邻安便利店-消费"));
        // 正常摘要不受影响
        assertEquals("益禾堂", MerchantNameFilter.sanitize("益禾堂"));
        assertEquals("余额宝 -> 中国建设银行", MerchantNameFilter.sanitize("余额宝 -> 中国建设银行"));
    }

    @Test
    public void merchant_pageWithRepeatedShopName_isCollapsed() {
        ParsedBill bill = ParsedBill.Parser.parse(null,
                "交易成功\n-2.00\n商品说明\n禧邻安便利店-禧邻安便利店-消费");
        assertEquals("禧邻安便利店-消费", bill.merchant);
    }

    @Test
    public void merchant_prefersExplicitShortNameOverAcquirerAndPaymentMethod() {
        String merchant = LabelValueExtractor.extractMerchant(Arrays.asList(
                "商户简称",
                "淘宝平台商户",
                "收单机构",
                "财付通支付科技有限公司",
                "支付方式",
                "建设银行储蓄卡(4085)"
        ));

        assertEquals("淘宝平台商户", merchant);
        assertFalse(MerchantNameFilter.isChannelName(merchant));
    }

    @Test
    public void merchant_doesNotInventPaymentProviderWhenMerchantIsMissing() {
        String merchant = LabelValueExtractor.extractMerchant(Arrays.asList(
                "支付成功",
                "微信支付",
                "收单机构",
                "财付通支付科技有限公司",
                "支付方式",
                "建设银行储蓄卡(4085)"
        ));

        assertEquals("", merchant);
        assertTrue(MerchantNameFilter.isChannelName("微信支付"));
    }

    @Test
    public void merchant_explicitStoreAndLegalEntityStayDistinct() {
        String merchant = LabelValueExtractor.extractMerchant(Arrays.asList(
                "商户简称：蜜雪冰城",
                "商户全称",
                "蜜雪冰城股份有限公司",
                "门店名称",
                "蜜雪冰城952494店"
        ));
        assertEquals("蜜雪冰城", merchant);
    }

    @Test
    public void merchant_missingValueDoesNotConsumeNextFieldLabel() {
        String merchant = LabelValueExtractor.extractMerchantIdentity(Arrays.asList(
                "商户简称",
                "收单机构：财付通支付科技有限公司",
                "支付方式",
                "建设银行储蓄卡(4085)"
        ));

        assertEquals("", merchant);
    }

    @Test
    public void productTitleIsExtractedSeparatelyAndNeverAsMerchant() {
        List<String> lines = Arrays.asList(
                "商品名称：霸王茶姬奶茶",
                "支付成功",
                "实付金额：18.00元"
        );

        assertEquals("", LabelValueExtractor.extractMerchantIdentity(lines));
        assertEquals("霸王茶姬奶茶", LabelValueExtractor.extractProductTitle(lines));
    }

    @Test
    public void acquirerAndPaymentInstrumentAreExtractedIntoSeparateFields() {
        List<String> lines = Arrays.asList(
                "商户简称",
                "淘宝平台商户",
                "收单机构",
                "财付通支付科技有限公司",
                "支付方式",
                "建设银行储蓄卡(4085)"
        );

        assertEquals("淘宝平台商户", LabelValueExtractor.extractMerchantIdentity(lines));
        assertEquals("财付通支付科技有限公司", LabelValueExtractor.extractAcquirerName(lines));
        assertEquals("建设银行储蓄卡(4085)", LabelValueExtractor.extractPaymentInstrument(lines));
    }

    @Test
    public void acquirerOrPaymentInstrumentAloneCannotBecomeMerchant() {
        List<String> lines = Arrays.asList(
                "支付成功",
                "财付通支付科技有限公司",
                "收单机构",
                "财付通支付科技有限公司",
                "支付方式",
                "建设银行储蓄卡(4085)",
                "交易金额",
                "-12.00"
        );
        assertEquals("", LabelValueExtractor.extractMerchantIdentity(lines));
        assertEquals("财付通支付科技有限公司", LabelValueExtractor.extractAcquirerName(lines));
        assertEquals("建设银行储蓄卡(4085)", LabelValueExtractor.extractPaymentInstrument(lines));
    }

    @Test
    public void merchant_uuidTransactionIdIsNoise() {
        // 支付宝账单详情「交易详情」里的 UUID 交易号不得被当成商户名顶到确认窗标题
        assertEquals("", MerchantNameFilter.sanitize("0a11b388-0bb8-4fd4-953d-cd964e6e71f2"));
        assertEquals("", MerchantNameFilter.sanitize("72c2912b-cd20-49c9-9a9e-4f4ce794a45f"));
        assertTrue(MerchantNameFilter.isNoise("0a11b388-0bb8-4fd4-953d-cd964e6e71f2"));
        assertEquals("中国移动", MerchantNameFilter.sanitize("中国移动"));
    }

    @Test
    public void merchant_packageNameIsNoiseAndNotExtractedAsTitle() {
        assertTrue(MerchantNameFilter.isPackageName("com.tencent.mm"));
        assertTrue(MerchantNameFilter.isPackageName("com.eg.android.AlipayGphone"));
        assertTrue(MerchantNameFilter.isPackageName("com.unionpay"));
        assertTrue(MerchantNameFilter.isPackageName("cn.com.cmbc.newmbank"));
        assertTrue(MerchantNameFilter.isPackageName("tv.danmaku.bili"));

        assertEquals("", MerchantNameFilter.sanitize("com.tencent.mm"));
        assertEquals("", MerchantNameFilter.sanitize("com.eg.android.AlipayGphone"));
        assertEquals("", MerchantRules.extractFromLines(Arrays.asList(
                "支出3.45元-餐饮",
                "2026年12月30日 09:47",
                "com.tencent.mm"
        )));

        assertFalse(MerchantNameFilter.isPackageName("A.O.Smith"));
        assertFalse(MerchantNameFilter.isPackageName("S.F.Express"));
        assertFalse(MerchantNameFilter.isPackageName("Mr.Bean"));
        assertFalse(MerchantNameFilter.isPackageName("JD.com"));
        assertFalse(MerchantNameFilter.isPackageName("蜜雪冰城"));
        assertEquals("A.O.Smith", MerchantNameFilter.sanitize("A.O.Smith"));
        assertEquals("Mr.Bean", MerchantNameFilter.sanitize("Mr.Bean"));
        assertEquals("蜜雪冰城", MerchantNameFilter.sanitize("蜜雪冰城"));
    }

    // ==================== OCR 清洗（附件4 R3.1） ====================

    @Test
    public void ocr_stripsLeadingAndTrailingNoise() {
        // 行首噪声 ^[\s|｜丨·•<＜>＞《》〈〉‹›「」【】]+
        // 行尾噪声 [\s|｜丨·•>＞》〉›」】]+$
        assertEquals("支付成功", OcrLineCleaner.cleanLine("「·支付成功·」"));
        assertEquals("￥28.50", OcrLineCleaner.cleanLine("  ｜ ￥28.50 ＞"));
    }

    @Test
    public void ocr_normalizesDigitColonAndDot() {
        // 出处：附件4 R3.1 (?<=\d)[：:](?=\d) 与 (?<=\d)[．。](?=\d)
        assertEquals("21:04", OcrLineCleaner.cleanLine("21：04"));
        assertEquals("28.50", OcrLineCleaner.cleanLine("28。50"));
    }

    @Test
    public void ocr_fixesYenLookalikes() {
        // 出处：附件4 R3.1 ^[Y羊半丫*＊]$ 与 ^[Y羊半丫*＊](?=\s*-?\d)
        assertEquals("¥", OcrLineCleaner.cleanLine("Y"));
        assertEquals("¥28.50", OcrLineCleaner.cleanLine("Y28.50"));
        assertEquals("¥28.50", OcrLineCleaner.cleanLine("羊28.50"));
    }

    @Test
    public void ocr_pureAmountLineDetected() {
        // 出处：附件4 R3.1 ^(\d{1,3}(,\d{3})+|\d+)\.\d{2}$
        assertTrue(OcrLineCleaner.isPureAmountLine("28.50"));
        assertTrue(OcrLineCleaner.isPureAmountLine("1,234.00"));
        assertFalse(OcrLineCleaner.isPureAmountLine("¥28.50"));
        assertFalse(OcrLineCleaner.isPureAmountLine("支付成功"));
    }

    @Test
    public void ocr_cleanLinesBatch() {
        String[] out = OcrLineCleaner.cleanLines(new String[]{"「支付成功」", "Y28.50"});
        assertEquals(2, out.length);
        assertEquals("支付成功", out[0]);
        assertEquals("¥28.50", out[1]);
    }

    @Test
    public void ocr_emptyInputSafe() {
        assertEquals("", OcrLineCleaner.cleanLine(null));
        assertEquals("", OcrLineCleaner.cleanLine(""));
        assertEquals(0, OcrLineCleaner.cleanLines(null).length);
    }

    // ==================== 自动记账 OCR 兜底解析 ====================

    @Test
    public void screenOcrFallback_cleansLinesAndExtractsBill() {
        ChannelRule channel = new ChannelRule.Builder("test-channel", "测试渠道")
                .category("购物")
                .expense("支付成功")
                .build();
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(channel, Arrays.asList(
                "「支付成功」",
                "Y28.50",
                "收款方：益禾堂"
        ));
        assertTrue(bill.isValid());
        assertEquals(28.50, bill.amount, 0.001);
        assertEquals(0, bill.type);
        assertEquals("益禾堂", bill.merchant);
    }

    @Test
    public void screenOcrFallback_returnsInvalidBillWhenNoAmount() {
        ChannelRule channel = new ChannelRule.Builder("test-channel", "测试渠道")
                .category("购物")
                .expense("支付成功")
                .build();
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(channel, Arrays.asList("支付成功", "暂无金额"));
        assertFalse(bill.isValid());
    }

    @Test
    public void screenOcrFallback_needsFallbackMatchesShortOrBlankText() {
        assertTrue(ScreenOcrFallback.needsFallback(null));
        assertTrue(ScreenOcrFallback.needsFallback("   "));
        assertTrue(ScreenOcrFallback.needsFallback("支付成功"));
        assertFalse(ScreenOcrFallback.needsFallback("支付成功 ¥28.50 收款方：益禾堂"));
    }

    @Test
    public void ocr_isNoiseId_boundaryCases() {
        // 空值 / 空白视为噪点
        assertTrue(OcrLineCleaner.isNoiseId(null));
        assertTrue(OcrLineCleaner.isNoiseId(""));
        assertTrue(OcrLineCleaner.isNoiseId("   "));

        // 16 位 hex 边界：15 位放行，16 位/17 位拦截（大小写均拦截）
        assertFalse(OcrLineCleaner.isNoiseId("0123456789abcde"));
        assertTrue(OcrLineCleaner.isNoiseId("0123456789abcdef"));
        assertTrue(OcrLineCleaner.isNoiseId("0123456789ABCDEF"));
        assertTrue(OcrLineCleaner.isNoiseId("  0123456789abcdef0  "));

        // 20 位纯字母数字边界：19 位放行（非 hex），20 位/21 位拦截
        assertFalse(OcrLineCleaner.isNoiseId("1234567890abcdefghi"));
        assertTrue(OcrLineCleaner.isNoiseId("1234567890abcdefghij"));
        assertTrue(OcrLineCleaner.isNoiseId("ORDER2026122212345678"));

        // 纯字母串（无数字）不是订单号/流水号，避免误杀长英文商户名/备注
        assertFalse(OcrLineCleaner.isNoiseId("ABCDEFGHIJKLMNOPQRST"));
        assertFalse(OcrLineCleaner.isNoiseId("DEADBEEFCAFEBABE"));
        assertTrue(OcrLineCleaner.isNoiseId("ABCDEFGHIJKLMNOPQRST1"));

        // 中文商户名与带符号正常文本放行
        assertFalse(OcrLineCleaner.isNoiseId("益禾堂"));
        assertFalse(OcrLineCleaner.isNoiseId("Starbucks Coffee 2026"));
        assertFalse(OcrLineCleaner.isNoiseId("¥28.50"));
    }

    @Test
    public void screenOcrFallback_skipsNoiseIdLinesBeforeParse() {
        ChannelRule channel = new ChannelRule.Builder("test-channel", "测试渠道")
                .category("购物")
                .expense("支付成功")
                .build();
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(channel, Arrays.asList(
                "支付成功", "订单号", "0123456789abcdef0123", "¥28.50", "收款方", "益禾堂"));
        assertTrue(bill.isValid());
        assertEquals(28.50, bill.amount, 0.001);
    }
}
