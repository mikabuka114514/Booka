package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 「标签 → 值」配对提取器单元测试。
 *
 * <p>标签词取自 {@link ChannelRegistry} 各渠道的 {@code fieldLabels}
 * （逐字抄录自附件4 base4_report.md R2–R15 的字段标签原串）。</p>
 */
public class LabelValueExtractorTest {

    private static Set<String> labels(String... words) {
        return new LinkedHashSet<>(Arrays.asList(words));
    }

    // ==================== 两行式：标签行 + 值行 ====================

    @Test
    public void extract_labelAndValueOnSeparateLines() {
        // 微信账单详情页典型排版（标签出处：附件4 R3）
        List<String> lines = Arrays.asList(
                "微信支付", "支付成功", "￥28.50",
                "收款方", "益禾堂",
                "支付时间", "2024-12-08 21:04:33");
        Set<String> labelSet = labels("收款方", "商户全称", "付款商家", "支付时间");

        assertEquals("益禾堂", LabelValueExtractor.extract(lines, labelSet));
    }

    @Test
    public void extract_skipsConsecutiveLabelsWithoutValue() {
        // 「收款方」后面紧跟另一个标签，说明它没有值，应继续找下一个标签
        List<String> lines = Arrays.asList(
                "收款方", "付款方式", "零钱");
        Set<String> labelSet = labels("收款方", "付款方式");

        assertEquals("零钱", LabelValueExtractor.extract(lines, labelSet));
    }

    @Test
    public void extract_skipsNoiseIdBetweenLabelAndValue() {
        // 标签与真实值之间夹着订单号/流水号噪点时应跳过噪点继续取值
        List<String> lines = Arrays.asList(
                "收款方", "0123456789abcdef0123", "益禾堂");
        assertEquals("益禾堂", LabelValueExtractor.extract(lines, labels("收款方")));
    }

    @Test
    public void extract_respectsMaxDistance() {
        // 标签后超过 3 行的值不应被采纳（避免跨区块误配）
        List<String> lines = Arrays.asList(
                "收款方", "a", "b", "c", "d", "益禾堂");
        Set<String> labelSet = labels("收款方");

        String v = LabelValueExtractor.extract(lines, labelSet);
        assertFalse("超过 3 行的值不应被采纳", "益禾堂".equals(v));
    }

    @Test
    public void extract_ignoresOverlongValue() {
        // 超过 40 字符的值视为误匹配（多为说明文字）
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 50; i++) longText.append('x');
        List<String> lines = Arrays.asList("收款方", longText.toString());
        assertEquals("", LabelValueExtractor.extract(lines, labels("收款方")));
    }

    // ==================== 同行式：标签：值 ====================

    @Test
    public void extract_sameLineWithColon() {
        List<String> lines = Arrays.asList("收款方：益禾堂", "支付时间：2024-12-08 21:04:33");
        assertEquals("益禾堂", LabelValueExtractor.extract(lines, labels("收款方")));
    }

    @Test
    public void extract_sameLineWithFullWidthColon() {
        List<String> lines = Arrays.asList("商户全称：盒马鲜生");
        assertEquals("盒马鲜生", LabelValueExtractor.extract(lines, labels("商户全称")));
    }

    @Test
    public void extract_sameLineWithSpace() {
        List<String> lines = Arrays.asList("付款商家 星巴克");
        assertEquals("星巴克", LabelValueExtractor.extract(lines, labels("付款商家")));
    }

    // ==================== 空值与边界 ====================

    @Test
    public void extract_emptyWhenNoLabelMatches() {
        List<String> lines = Arrays.asList("微信支付", "支付成功", "￥28.50");
        assertEquals("", LabelValueExtractor.extract(lines, labels("收款方", "商户全称")));
    }

    @Test
    public void extract_nullAndEmptySafe() {
        assertEquals("", LabelValueExtractor.extract(null, labels("收款方")));
        assertEquals("", LabelValueExtractor.extract(Arrays.asList("收款方", "益禾堂"), null));
        assertEquals("", LabelValueExtractor.extract(Arrays.asList(), labels("收款方")));
        assertEquals("", LabelValueExtractor.extract(Arrays.asList("收款方", "益禾堂"),
                new LinkedHashSet<>()));
    }

    // ==================== 账户提取 ====================

    @Test
    public void extractAccount_byLabel() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList(
                "微信支付", "支付成功", "￥28.50",
                "付款方式", "零钱", "收款方", "益禾堂");
        String account = LabelValueExtractor.extractAccount(lines, wechat);
        assertEquals("零钱", account);
    }

    @Test
    public void extractAccount_fallbackToAccountWord() {
        // 没有「付款方式」等标签时，退化为在文本里找渠道账户词
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList("微信支付", "零钱通余额", "￥28.50");
        String account = LabelValueExtractor.extractAccount(lines, wechat);
        assertTrue("应命中渠道账户词", !account.isEmpty());
        assertTrue("应为账户词之一", wechat.accountWords.contains(account));
    }

    @Test
    public void extractAccount_nullRuleSafe() {
        assertEquals("", LabelValueExtractor.extractAccount(Arrays.asList("付款方式", "零钱"), null));
    }

    // ==================== 与 ParsedBill 集成 ====================

    @Test
    public void parsedBill_usesLabelPairingForMerchant() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList(
                "微信支付", "支付成功", "￥28.50",
                "收款方", "益禾堂", "付款方式", "零钱");
        String text = String.join("\n", lines);

        ParsedBill bill = ParsedBill.Parser.parse(wechat, text, lines);
        assertTrue("应解析成功", bill.isValid());
        assertEquals("商户应来自标签配对，而非渠道名", "益禾堂", bill.merchant);
        assertEquals("标签配对", bill.matchedLabel);
        assertEquals("28.50", String.format(java.util.Locale.CHINA, "%.2f", bill.amount));
    }

    @Test
    public void parsedBill_fallsBackToChannelNameWhenNoLabel() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList("微信支付", "支付成功", "￥28.50");
        String text = String.join("\n", lines);

        ParsedBill bill = ParsedBill.Parser.parse(wechat, text, lines);
        assertTrue(bill.isValid());
        // 没有标签也没有可识别的商户文本时，退化为渠道展示名
        assertEquals("微信", bill.merchant);
    }

    @Test
    public void parsedBill_twoArgParseStillWorks() {
        // 兼容旧签名（不传 lines）
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        ParsedBill bill = ParsedBill.Parser.parse(wechat, "微信支付\n支付成功\n￥28.50");
        assertTrue(bill.isValid());
        assertEquals(28.50d, bill.amount, 0.001d);
    }

    // ==================== 转账备注与显式正号方向 ====================

    @Test
    public void extractRemark_sameLineWithSpace() {
        List<String> lines = Arrays.asList("账单详情", "转账备注 闲鱼惊喜红包");
        assertEquals("闲鱼惊喜红包", LabelValueExtractor.extractRemark(lines));
    }

    @Test
    public void extractRemark_separateLabelAndValueLines() {
        List<String> lines = Arrays.asList("创建时间 2026-12-15 11:53:11", "付款备注", "闲鱼惊喜红包");
        assertEquals("闲鱼惊喜红包", LabelValueExtractor.extractRemark(lines));
    }

    @Test
    public void parsedBill_alipayPositiveAmountOverridesNeutralStateAndExtractsRemark() {
        // 用户截图样例：支付宝账单详情「+0.01 / 交易成功 / 转账备注 闲鱼惊喜红包」
        ChannelRule alipay = ChannelRouter.route("com.eg.android.AlipayGphone", null);
        List<String> lines = Arrays.asList(
                "账单详情", "全部账单", "杭州闲鱼信息技术有限公司", "+0.01", "交易成功",
                "创建时间 2026-12-15 11:53:11", "转账备注 闲鱼惊喜红包");
        ParsedBill bill = ParsedBill.Parser.parse(alipay, String.join("\n", lines), lines);
        assertTrue("应解析成功", bill.isValid());
        assertEquals("正号金额应判为收入，不能被「交易成功」判成支出", 1, bill.type);
        assertEquals(0.01d, bill.amount, 0.0001d);
        assertEquals("闲鱼惊喜红包", bill.remark);
    }

    @Test
    public void parsedBill_skipsCustomerServiceQqAndOrderNoInProductDescription() {
        // 用户截图样例：微信账单详情，商品说明被商户写成「客服QQ：xxx；订单号：xxx」，
        // 真实商户名是金额上方的「链动小铺」。
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList(
                "账单详情", "全部账单", "链动小铺", "-0.97", "交易成功",
                "支付时间", "2026-12-09 20:56:28", "付款方式", "账户余额",
                "商品说明", "客服QQ：800000957；订单号：LD261209123456");
        ParsedBill bill = ParsedBill.Parser.parse(wechat, String.join("\n", lines), lines);
        assertTrue("应解析成功", bill.isValid());
        assertEquals(0.97d, bill.amount, 0.001d);
        assertEquals("交易成功应判为支出", 0, bill.type);
        assertEquals("应回退到金额上方的商户标题", "链动小铺", bill.merchant);
        assertFalse("摘要不能包含客服QQ", bill.merchant.contains("客服"));
    }

    @Test
    public void parsedBill_skipsSameLineContactNoiseInProductDescription() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList(
                "交易详情", "盒马鲜生", "-35.50", "支付成功",
                "商品说明 客服QQ：800000957");
        ParsedBill bill = ParsedBill.Parser.parse(wechat, String.join("\n", lines), lines);
        assertTrue(bill.isValid());
        assertEquals("盒马鲜生", bill.merchant);
        assertFalse(LabelValueExtractor.extractMerchant(lines).contains("客服"));
    }

    @Test
    public void parsedBill_wechatRealLogExtractsTaobaoMerchant() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        List<String> lines = Arrays.asList(
                "淘宝平台商户", "-12.00",
                "当前状态", "支付成功",
                "支付时间", "2026年12月20日 13:08:14",
                "商户简称", "淘宝平台商户",
                "收单机构", "财付通支付科技有限公司",
                "支付方式", "建设银行储蓄卡(4085)",
                "账单服务", "对订单有疑惑", "发起群收款", "在此商户的交易", "申请电子凭证",
                "本服务由财付通提供", "加载中", "全部账单");
        assertEquals("淘宝平台商户", LabelValueExtractor.extractMerchant(lines));
        ParsedBill bill = ParsedBill.Parser.parse(wechat, String.join("\n", lines), lines);
        assertTrue(bill.isValid());
        assertEquals(12.00d, bill.amount, 0.001d);
        assertEquals("淘宝平台商户", bill.merchant);
    }

    @Test
    public void merchantNameFilter_rejectsCumulativeSavingsNoise() {
        assertTrue(MerchantNameFilter.isNoise("累计节省"));
        assertTrue(MerchantNameFilter.isNoise("微信支付立减金"));
    }

    @Test
    public void extractMerchant_prefersShortNameOverFullCompanyName() {
        List<String> lines = Arrays.asList(
                "商户全称", "四川茶姬企业管理有限公司",
                "商户简称", "霸王茶姬");
        assertEquals("霸王茶姬", LabelValueExtractor.extractMerchant(lines));
    }

    @Test
    public void merchantRules_extractFromLines_fallsBackToLineBelowAmount() {
        List<String> lines = Arrays.asList(
                "交易详情",
                "-12.70",
                "拼多多",
                "原价",
                "￥14.70",
                "支付方式",
                "农业银行储蓄卡(4407)");
        assertEquals("拼多多", MerchantRules.extractFromLines(lines));
    }
}
