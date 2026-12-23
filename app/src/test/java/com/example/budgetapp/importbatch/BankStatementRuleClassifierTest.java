package com.example.budgetapp.importbatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class BankStatementRuleClassifierTest {

    private static Transaction tx(int type, double amount, String note, String remark) {
        Transaction t = new Transaction();
        t.type = type;
        t.amount = amount;
        t.note = note;
        t.remark = remark;
        return t;
    }

    @Test
    public void extractAccountHolderFromCmbHeader() {
        String header = "招商银行交易流水\n户 名：张三\n账号：6214********1145";
        assertEquals("张三", BankStatementRuleClassifier.extractAccountHolderName(header));
    }

    @Test
    public void classifyCashSweepAndWealthFlows() {
        Transaction sweep = tx(1, 10.0, "朝朝宝转出 待清算电子汇差-代销理财快赎投资", "朝朝宝转出 [招商银行(1145)]");
        BankStatementRuleClassifier.MatchResult r1 = BankStatementRuleClassifier.classify(sweep, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.CASH_SWEEP, r1.kind);
        assertEquals(2, r1.type);
        assertTrue(r1.excludeFromStats);
        assertTrue(r1.isCashSweepNoise);
        assertTrue(r1.shouldSkipAi());

        Transaction buy = tx(0, 600.0, "申购 招银理财有限责任公司", "申购 招银理财有限责任公司 [招商银行(1145)]");
        BankStatementRuleClassifier.MatchResult r2 = BankStatementRuleClassifier.classify(buy, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.WEALTH_PRINCIPAL, r2.kind);
        assertEquals(2, r2.type);
        assertTrue(r2.excludeFromStats);

        Transaction div = tx(1, 0.03, "分红 招银理财有限责任公司", "分红 招银理财有限责任公司 [招商银行(1145)]");
        BankStatementRuleClassifier.MatchResult r3 = BankStatementRuleClassifier.classify(div, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.WEALTH_INCOME, r3.kind);
        assertEquals(1, r3.type);
        assertFalse(r3.excludeFromStats);
    }

    @Test
    public void classifyCreditRepaymentAndSelfTransfer() {
        Transaction huabei = tx(0, 102.94, "快捷支付 支付宝信贷业务待还款账户", "快捷支付 支付宝信贷业务待还款账户 [招商银行(1145)]");
        BankStatementRuleClassifier.MatchResult r1 = BankStatementRuleClassifier.classify(huabei, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.CREDIT_REPAYMENT, r1.kind);
        assertEquals(2, r1.type);
        assertTrue(r1.excludeFromStats);

        Transaction self = tx(1, 1500.0, "网联收款 张三", "网联收款 张三 [招商银行(1145)]");
        BankStatementRuleClassifier.MatchResult r2 = BankStatementRuleClassifier.classify(self, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.SELF_TRANSFER, r2.kind);
        assertEquals(2, r2.type);
        assertTrue(r2.excludeFromStats);
    }

    @Test
    public void classifyBankPromoAndImplicitRefund() {
        Transaction promo = tx(1, 1.0, "一网通支付鼓励金", "一网通支付鼓励金 其它应收款-零售客户移动支付鼓励金专户");
        BankStatementRuleClassifier.MatchResult r1 = BankStatementRuleClassifier.classify(promo, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.BANK_PROMO_INCOME, r1.kind);
        assertEquals(1, r1.type);

        Transaction refund = tx(1, 16.90, "银联快捷支付 福州塔斯汀餐饮管理有限公司", "银联快捷支付 福州塔斯汀餐饮管理有限公司 [招商银行(1145)]");
        BankStatementRuleClassifier.MatchResult r2 = BankStatementRuleClassifier.classify(refund, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.IMPLICIT_REFUND, r2.kind);
        assertTrue(r2.isRefund);
        assertEquals("餐饮", r2.category);
    }

    @Test
    public void classifyUniversalAliasesAndCampusUnifiedHeader() {
        Transaction kfc = tx(0, 14.90, "银联快捷支付 环胜电子商务（上海）有限公司", "");
        assertEquals("餐饮", BankStatementRuleClassifier.classify(kfc, "张三", null).category);

        Transaction rtMart = tx(0, 6.80, "快捷支付 康成投资（中国）有限公司", "");
        assertEquals("购物", BankStatementRuleClassifier.classify(rtMart, "张三", null).category);

        Transaction rail = tx(0, 86.0, "一网通支付 中国国家铁路集团有限公司中国铁路12306技术中心", "");
        assertEquals("交通", BankStatementRuleClassifier.classify(rail, "张三", null).category);

        // 非通用垂类商户不应硬编码拦截，交由后续 AI 或用户规则处理
        Transaction apiTopUp = tx(0, 20.0, "快捷支付 杭州深度求索", "");
        assertFalse(BankStatementRuleClassifier.classify(apiTopUp, "张三", null).isMatched());

        List<BankStatementRuleClassifier.CampusRule> campus = Collections.singletonList(
                new BankStatementRuleClassifier.CampusRule("圣地亚哥", "餐饮", "", 30.0, 200.0)
        );

        Transaction gym = tx(0, 3.0, "快捷支付 圣地亚哥体育馆游泳馆", "");
        assertEquals("运动", BankStatementRuleClassifier.classify(gym, "张三", campus).category);

        Transaction canteen = tx(0, 14.0, "快捷支付 圣地亚哥-南区第一食堂", "");
        assertEquals("餐饮", BankStatementRuleClassifier.classify(canteen, "张三", campus).category);

        Transaction plainSmall = tx(0, 11.0, "银联无卡自助消费 圣地亚哥", "");
        BankStatementRuleClassifier.MatchResult ps = BankStatementRuleClassifier.classify(plainSmall, "张三", campus);
        assertEquals(BankStatementRuleClassifier.MatchKind.CAMPUS_DEFAULT, ps.kind);
        assertEquals("餐饮", ps.category);
        assertFalse(ps.needsReview);

        Transaction plainLarge = tx(0, 1200.0, "快捷支付 圣地亚哥", "");
        BankStatementRuleClassifier.MatchResult pl = BankStatementRuleClassifier.classify(plainLarge, "张三", campus);
        assertEquals(BankStatementRuleClassifier.MatchKind.CAMPUS_REVIEW, pl.kind);
        assertTrue(pl.needsReview);
    }

    @Test
    public void classifyCcbStatementExamples() {
        Transaction yuebaoOut = tx(1, 50.0, "银联入账 余额宝转出到卡 /蚂蚁（杭州", "银联入账 余额宝转出到卡 /蚂蚁（杭州 [建设银行(1234)]");
        BankStatementRuleClassifier.MatchResult r1 = BankStatementRuleClassifier.classify(yuebaoOut, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.CASH_SWEEP, r1.kind);
        assertEquals(2, r1.type);
        assertTrue(r1.excludeFromStats);
        assertTrue(r1.excludeFromBudget);

        Transaction withdraw = tx(1, 171.23, "支付机构提现 邓振轩支付宝余额提现 /邓振轩", "支付机构提现 邓振轩支付宝余额提现 [建设银行(1234)]");
        BankStatementRuleClassifier.MatchResult r2 = BankStatementRuleClassifier.classify(withdraw, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.SELF_TRANSFER, r2.kind);
        assertEquals(2, r2.type);
        assertEquals("资产互转", r2.category);
        assertTrue(r2.excludeFromStats);
        assertTrue(r2.excludeFromBudget);

        Transaction vipshop = tx(0, 34.99, "消费 浙江唯品会支付服务有限公司-唯品", "消费 浙江唯品会支付服务有限公司-唯品 [建设银行(1234)]");
        BankStatementRuleClassifier.MatchResult r3 = BankStatementRuleClassifier.classify(vipshop, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.MERCHANT_KEYWORD, r3.kind);
        assertEquals("购物", r3.category);

        Transaction vipRefund = tx(1, 34.99, "消费退货 浙江唯品会支付服务有限公司-广州", "消费退货 浙江唯品会支付服务有限公司-广州 [建设银行(1234)]");
        BankStatementRuleClassifier.MatchResult r4 = BankStatementRuleClassifier.classify(vipRefund, "张三", null);
        assertEquals(BankStatementRuleClassifier.MatchKind.IMPLICIT_REFUND, r4.kind);
        assertTrue(r4.isRefund);
        assertEquals("购物", r4.category);
    }

    @Test
    public void deduplicateGroupsIdenticalMerchants() {
        List<BankStatementRuleClassifier.DedupeGroup> groups = BankStatementRuleClassifier.buildDeduplicatedGroups(
                Arrays.asList("0", "1", "2"),
                Arrays.asList(0, 0, 0),
                Arrays.asList("快捷支付 圣地亚哥", "快捷支付 圣地亚哥", "快捷支付 建文兰州拉面馆"),
                Arrays.asList("圣地亚哥 [招商银行(1145)]", "圣地亚哥 [招商银行(1145)]", "建文兰州拉面馆 [招商银行(1145)]"),
                Arrays.asList(9.0, 12.0, 10.0)
        );
        assertEquals(2, groups.size());
        assertEquals(2, groups.get(0).itemIds.size());
        assertEquals(9.0, groups.get(0).minAmount, 0.001);
        assertEquals(12.0, groups.get(0).maxAmount, 0.001);
    }
}
