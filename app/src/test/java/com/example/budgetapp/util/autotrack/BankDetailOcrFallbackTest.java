package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 银行 App「收支详情 / 交易详情」页手动截图 OCR 兜底回归测试。
 *
 * <p>样本取自 4.2.3 (123) 用户运行日志：农行掌上银行（com.android.bankabc）
 * 余额¥9.15 / -2.00 微信支付、银联入账 +10.00、钱包快付消费 -8.03 三张收支详情页，
 * 以及建行手机银行（com.chinamworld.main）基金申购 -12.33 动账详情页。
 * 这些页面没有注册渠道规则（channel == null），也没有「支付成功」类状态词，
 * 旧逻辑在 hasBillEvidence() 处被「缺少账单页特征」拒绝，前端提示「当前页面未检测到账单特征」。</p>
 */
public class BankDetailOcrFallbackTest {

    private static final List<String> ABC_WECHAT_PAY_2_00 = Arrays.asList(
            "收支详情",
            "微信支付(广东松山职业技术学院)",
            "-2.00",
            "余额¥9.15",
            "交易时间 2026-12-08 17:14:01",
            "对方户名 广东松山职业技术学院",
            "对方账户 1630****8620",
            "交易摘要 微信支付",
            "交易附言 NA|202612082621165299",
            "9142610110204|广东松山",
            "职业技术学院",
            "查看更多",
            "计入收支",
            "分类 三方转出",
            "归属账本 请选择",
            "备注",
            "记录点什么..."
    );

    private static final List<String> ABC_UNIONPAY_INCOME_10_00 = Arrays.asList(
            "收支详情",
            "银联入账",
            "+10.00",
            "余额¥11.15",
            "交易时间 2026-12-08 17:13:36",
            "对方户名 邓振轩",
            "对方账户 6217****4085",
            "付款银行 建设银行",
            "交易摘要 银联入账",
            "查看更多 V",
            "计入收支",
            "分类 其他收入",
            "归属账本 请选择",
            "备注",
            "记录点什么....."
    );

    private static final List<String> ABC_WALLET_QUICK_PAY_8_03 = Arrays.asList(
            "收支详情",
            "钱包快付消费",
            "-8.03",
            "余额¥0.00",
            "交易时间 2026-12-13 00:16:32",
            "对方户名 财付通支付科技有限公司",
            "伞顶钱包",
            "对方账户 0062****5808",
            "交易摘要 钱包快付消费",
            "交易附言",
            "查看更多 V",
            "计入收支",
            "分类 其他支出",
            "归属账本 请选择",
            "备注",
            "记录点什么...."
    );

    private static final List<String> CCB_FUND_PURCHASE_12_33 = Arrays.asList(
            "く 详情",
            "支出",
            "¥-12.33",
            "您尾号为4085的储蓄账户最新交易提醒:",
            "交易币种: 人民币",
            "交易时间: 2026/12/22 17:24:22",
            "交易类型: 支出",
            "交易金额: 12.33",
            "交易对象: 支付宝-蚂蚁（杭州）基金 销售有限公司",
            "交易摘要: 基金申购",
            "可用余额: 904.18",
            "赚到钱再放心花！",
            "活钱管理就用龙钱宝1号",
            "理财非存款，产品有风险，投资须谨慎（中国建设银行代销）",
            "¥",
            "账户查询 明细查询 信用卡申请 稳健投资"
    );

    @Test
    public void abcWechatPayDetailPage_isRecognizedAsExpense() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(null, ABC_WECHAT_PAY_2_00);
        assertNotNull(bill);
        assertTrue("农行收支详情页应解析为有效账单", bill.isValid());
        assertTrue("农行收支详情页应具备账单页证据", bill.hasBillEvidence());
        assertEquals(2.00d, bill.amount, 0.001d);
        assertEquals("负号金额应判为支出", 0, bill.type);
        assertEquals("广东松山职业技术学院", bill.merchant);
        assertEquals(TimeRules.parseTime("2026-12-08 17:14:01"), bill.time);
        assertTrue("应记录银行详情强字段", bill.bankDetailCoreLabelCount >= 2);
        assertTrue("应识别收支详情标题", bill.bankDetailTitle);
    }

    @Test
    public void abcUnionPayIncomingDetailPage_isRecognizedAsIncome() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(null, ABC_UNIONPAY_INCOME_10_00);
        assertNotNull(bill);
        assertTrue(bill.isValid());
        assertTrue("农行银联入账详情页应具备账单页证据", bill.hasBillEvidence());
        assertEquals(10.00d, bill.amount, 0.001d);
        assertEquals("正号金额应判为收入", 1, bill.type);
        assertEquals("邓振轩", bill.merchant);
        assertEquals(TimeRules.parseTime("2026-12-08 17:13:36"), bill.time);
    }

    @Test
    public void abcWalletQuickPayDetailPage_isRecognized() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(null, ABC_WALLET_QUICK_PAY_8_03);
        assertNotNull(bill);
        assertTrue(bill.isValid());
        assertTrue("农行钱包快付消费详情页应具备账单页证据", bill.hasBillEvidence());
        assertEquals(8.03d, bill.amount, 0.001d);
        assertEquals(0, bill.type);
        assertEquals("负数消费不应被误判为内部转账", 0, bill.type);
        assertEquals(TimeRules.parseTime("2026-12-13 00:16:32"), bill.time);
    }

    @Test
    public void ccbFundPurchaseDetailPage_isRecognized() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(null, CCB_FUND_PURCHASE_12_33);
        assertNotNull(bill);
        assertTrue(bill.isValid());
        assertTrue("建行动账详情页应具备账单页证据", bill.hasBillEvidence());
        assertEquals(12.33d, bill.amount, 0.001d);
        assertEquals(0, bill.type);
        assertFalse(bill.bankDetailTitle);
        assertTrue("无标题时也应通过强字段+总字段门槛", bill.bankDetailCoreLabelCount >= 2);
        assertEquals(TimeRules.parseTime("2026/12/22 17:24:22"), bill.time);
    }

    @Test
    public void unsignedBankAmount_usesTransactionTypeDirection() {
        List<String> lines = Arrays.asList(
                "收支详情",
                "交易时间 2026-12-08 17:14:01",
                "交易类型 支出",
                "交易金额 12.33元",
                "对方户名 益禾堂",
                "余额 100.00"
        );
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(null, lines);
        assertNotNull(bill);
        assertTrue(bill.isValid());
        assertEquals(12.33d, bill.amount, 0.001d);
        assertEquals("金额无符号时由交易类型判为支出", 0, bill.type);
        assertTrue(bill.hasBillEvidence());
    }

    @Test
    public void ordinaryPageWithSingleBankWord_isStillRejected() {
        ParsedBill bill = ScreenOcrFallback.parseOcrLines(null, Arrays.asList(
                "商品详情",
                "余额",
                "-46.00",
                "说点什么"
        ));
        assertNotNull(bill);
        assertFalse("单个「余额」字段不足以证明是银行交易详情", bill.hasBillEvidence());

        ParsedBill titleOnly = ScreenOcrFallback.parseOcrLines(null, Arrays.asList(
                "收支详情",
                "-2.00",
                "说点什么"
        ));
        assertFalse("只有标题+金额、没有交易字段时仍应拒绝", titleOnly.hasBillEvidence());
    }

    @Test
    public void genericOcrHint_matchesBankDetailFieldsOnly() {
        BankDetailRules.Evidence bankDetail =
                BankDetailRules.detect(ABC_WECHAT_PAY_2_00);
        assertTrue("银行详情页应触发通用 OCR 线索",
                BankDetailRules.hasOcrFallbackHint(bankDetail));

        BankDetailRules.Evidence partial =
                BankDetailRules.detect(Arrays.asList("交易时间 2026-12-08 17:14:01"));
        assertTrue("已有交易字段但金额缺失时应允许 OCR 补全",
                BankDetailRules.hasOcrFallbackHint(partial));

        BankDetailRules.Evidence ordinary =
                BankDetailRules.detect(Arrays.asList("商品详情", "余额", "-46.00", "说点什么"));
        assertFalse("普通页面零散余额不应触发 OCR 兜底",
                BankDetailRules.hasOcrFallbackHint(ordinary));
    }

    @Test
    public void unregisteredBankPackage_usesGenericNullChannelNotWhitelist() {
        // 农行/建行等未注册渠道不再被白名单拦截：路由返回 null，由通用银行详情规则接管。
        assertTrue(ChannelRouter.route("com.android.bankabc", "com.android.bankabc.DetailActivity") == null);
        assertTrue(ChannelRouter.route("com.chinamworld.main", "com.chinamworld.main.DetailActivity") == null);
        assertFalse(ChannelRouter.isSupported("com.android.bankabc"));

        ParsedBill bill = ParsedBill.Parser.parse(
                ChannelRouter.route("com.android.bankabc", "DetailActivity"),
                String.join("\n", ABC_WECHAT_PAY_2_00),
                ABC_WECHAT_PAY_2_00);
        assertNotNull(bill);
        assertTrue(bill.isValid());
        assertTrue(bill.hasBillEvidence());
    }

    @Test
    public void bankDetailPages_produceConsistentDecisions() {
        ParsedBill abc2 = ScreenOcrFallback.parseOcrLines(null, ABC_WECHAT_PAY_2_00);
        DecisionEngine.Decision d2 = DecisionEngine.decide(null, abc2, abc2.time);
        assertFalse(d2.blocked);
        assertEquals(0, d2.type);
        assertEquals(2.00d, d2.amount, 0.001d);

        ParsedBill abc10 = ScreenOcrFallback.parseOcrLines(null, ABC_UNIONPAY_INCOME_10_00);
        DecisionEngine.Decision d10 = DecisionEngine.decide(null, abc10, abc10.time);
        assertFalse(d10.blocked);
        assertEquals("正号入账应保持收入方向", 1, d10.type);

        ParsedBill abc8 = ScreenOcrFallback.parseOcrLines(null, ABC_WALLET_QUICK_PAY_8_03);
        DecisionEngine.Decision d8 = DecisionEngine.decide(null, abc8, abc8.time);
        assertFalse(d8.blocked);
        assertEquals("负数消费应保持支出方向", 0, d8.type);

        ParsedBill ccb12 = ScreenOcrFallback.parseOcrLines(null, CCB_FUND_PURCHASE_12_33);
        DecisionEngine.Decision d12 = DecisionEngine.decide(null, ccb12, ccb12.time);
        assertFalse(d12.blocked);
        assertEquals("基金申购应识别为投资本金流转", 2, d12.type);
        assertTrue("基金申购应归类到投资本金", d12.category.contains("投资本金"));
    }
}
