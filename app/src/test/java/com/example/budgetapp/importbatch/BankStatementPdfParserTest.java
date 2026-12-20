package com.example.budgetapp.importbatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class BankStatementPdfParserTest {

    @Test
    public void parseCmbStatement() {
        List<String> lines = Arrays.asList(
                "招商银行交易流水",
                "账号：6225********1234",
                "记账日期 货币 交易金额 联机余额 交易摘要 对手信息",
                "2026-12-01 CNY -45.50 10,234.50 银联快捷支付 瑞幸咖啡",
                "2026-12-02 CNY 15,000.00 25,234.50 代发工资 某某科技有限公司",
                "合计：支出 45.50 收入 15,000.00",
                "第 1 页 / 共 1 页"
        );

        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "cmb.pdf");
        assertTrue(result.isSuccess());
        assertEquals("招商银行", result.bankName);
        assertEquals("招商银行(1234)", result.accountHint);
        assertEquals(2, result.transactions.size());

        Transaction t1 = result.transactions.get(0);
        assertEquals(0, t1.type);
        assertEquals(45.50, t1.amount, 0.001);
        assertTrue(t1.note.contains("瑞幸咖啡"));

        Transaction t2 = result.transactions.get(1);
        assertEquals(1, t2.type);
        assertEquals(15000.00, t2.amount, 0.001);
        assertTrue(t2.note.contains("工资"));
    }

    @Test
    public void parseIcbcAndStripOrderNo() {
        List<String> lines = Arrays.asList(
                "中国工商银行借记卡账户历史明细",
                "卡号: 622202****5678",
                "交易日期 摘要 交易金额 余额",
                "2026/12/05 14:30:22 消费 美团外卖 202612051234567890 -32.80 1,200.00",
                "2026/12/06 09:00:00 利息 结息 +1.25 1,201.25"
        );

        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "icbc.pdf");
        assertEquals("工商银行", result.bankName);
        assertEquals("工商银行(5678)", result.accountHint);
        assertEquals(2, result.transactions.size());

        Transaction t1 = result.transactions.get(0);
        assertEquals(0, t1.type);
        assertEquals(32.80, t1.amount, 0.001);
        assertFalse("remark 不应保留长单号", t1.remark.contains("202612051234567890"));

        Transaction t2 = result.transactions.get(1);
        assertEquals(1, t2.type);
        assertEquals(1.25, t2.amount, 0.001);
    }

    @Test
    public void parseCcbAbcBocBocomFormats() {
        List<String> lines = Arrays.asList(
                "中国建设银行个人活期账户交易明细",
                "20261203 支付宝-滴滴出行 25.00- 900.00",
                "2026年12月04日 收入 退款 88.00 988.00",
                "2026-12-07 转出 房租 借 3,200.00 6,788.00"
        );

        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "ccb.pdf");
        assertEquals("建设银行", result.bankName);
        assertEquals(3, result.transactions.size());
        assertEquals(0, result.transactions.get(0).type);
        assertEquals(25.00, result.transactions.get(0).amount, 0.001);
        assertEquals(1, result.transactions.get(1).type);
        assertEquals(88.00, result.transactions.get(1).amount, 0.001);
        assertEquals(0, result.transactions.get(2).type);
        assertEquals(3200.00, result.transactions.get(2).amount, 0.001);
    }

    @Test
    public void parseEmptyReturnsWarning() {
        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(
                Collections.emptyList(), "empty.pdf");
        assertEquals(BankStatementPdfParser.Status.SCANNED_OR_EMPTY, result.status);
    }

    @Test
    public void parseContinuationLineAppendsToRemark() {
        List<String> lines = Arrays.asList(
                "中国农业银行",
                "2026-12-10 消费 -120.00 500.00 山姆会员店",
                "备注：周末采买日用品"
        );

        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "abc.pdf");
        assertEquals(1, result.transactions.size());
        assertTrue(result.transactions.get(0).remark.contains("周末采买日用品"));
    }

    @Test
    public void unsignedPositiveDefaultsToExpenseForNonCmbAndIncomeForCmb() {
        List<String> nonCmbLines = Arrays.asList(
                "中国建设银行交易明细",
                "2026-12-12 200.00 1,000.00 商户结算"
        );
        BankStatementPdfParser.ParseResult nonCmb = BankStatementPdfParser.parseLines(nonCmbLines, "ccb.pdf");
        assertEquals("建设银行", nonCmb.bankName);
        assertEquals(1, nonCmb.transactions.size());
        assertEquals(0, nonCmb.transactions.get(0).type);

        List<String> cmbLines = Arrays.asList(
                "招商银行交易流水",
                "2026-12-12 CNY 200.00 1,000.00 朝朝宝转出"
        );
        BankStatementPdfParser.ParseResult cmb = BankStatementPdfParser.parseLines(cmbLines, "cmb.pdf");
        assertEquals("招商银行", cmb.bankName);
        assertEquals(1, cmb.transactions.size());
        assertEquals(1, cmb.transactions.get(0).type);
    }

    @Test
    public void parseIcbcWithSequenceNumberAndCcbDualDate() {
        List<String> icbcLines = Arrays.asList(
                "中国工商银行注册账户交易明细清单",
                "打印日期：2026/06/06",
                "序号   交易日期        摘要/用途          发生额(金额)        余额            对方账号/户名",
                "1      2026-05-01      跨行汇款           -1,500.00         25,680.50       张三",
                "2      2026-05-03      代发工资           +8,500.00         34,180.50       某某科技公司",
                "3      2026-05-05      银联消费           -238.00           33,942.50       某商场超市"
        );
        BankStatementPdfParser.ParseResult icbc = BankStatementPdfParser.parseLines(icbcLines, "icbc_seq.pdf");
        assertEquals("工商银行", icbc.bankName);
        assertEquals(3, icbc.transactions.size());
        assertEquals(0, icbc.transactions.get(0).type);
        assertEquals(1500.00, icbc.transactions.get(0).amount, 0.001);
        assertEquals(1, icbc.transactions.get(1).type);
        assertEquals(8500.00, icbc.transactions.get(1).amount, 0.001);
        assertEquals(0, icbc.transactions.get(2).type);
        assertEquals(238.00, icbc.transactions.get(2).amount, 0.001);

        List<String> ccbLines = Arrays.asList(
                "中国建设银行客户交易明细",
                "交易日期       记账日期       摘要          收入金额(贷)    支出金额(借)    账户余额",
                "2026-05-02     2026-05-02     跨行转入      5,000.00        -               12,450.00",
                "2026-05-06     2026-05-06     消费支出      -               320.00          12,130.00"
        );
        BankStatementPdfParser.ParseResult ccb = BankStatementPdfParser.parseLines(ccbLines, "ccb_dual.pdf");
        assertEquals("建设银行", ccb.bankName);
        assertEquals(2, ccb.transactions.size());
        assertEquals(1, ccb.transactions.get(0).type);
        assertEquals(5000.00, ccb.transactions.get(0).amount, 0.001);
        assertEquals(0, ccb.transactions.get(1).type);
        assertEquals(320.00, ccb.transactions.get(1).amount, 0.001);
    }

    @Test
    public void parseAbcBocBocomRealWorldLayouts() {
        List<String> abcLines = Arrays.asList(
                "中国农业银行电子对账单 / 交易明细清单",
                "账号：62284800**********1234",
                "序号  交易日期时间          摘要/交易类型      发生额          账户余额        对方户名/附言",
                "1     2026-05-02 10:15:22  跨行转入         +5,000.00      12,500.00       李四",
                "2     2026-05-03 14:20:05  消费支出         -200.00        12,300.00       超市购物",
                "3     2026-05-10 09:00:00  工资收入         +15,000.00     27,300.00       某某科技有限公司",
                "第 1 页 / 共 1 页          打印时间：2026-06-02"
        );
        BankStatementPdfParser.ParseResult abc = BankStatementPdfParser.parseLines(abcLines, "abc_real.pdf");
        assertEquals("农业银行", abc.bankName);
        assertEquals("农业银行(1234)", abc.accountHint);
        assertEquals(3, abc.transactions.size());
        assertEquals(1, abc.transactions.get(0).type);
        assertEquals(5000.00, abc.transactions.get(0).amount, 0.001);
        assertEquals(0, abc.transactions.get(1).type);
        assertEquals(200.00, abc.transactions.get(1).amount, 0.001);
        assertEquals(1, abc.transactions.get(2).type);
        assertEquals(15000.00, abc.transactions.get(2).amount, 0.001);

        List<String> bocLines = Arrays.asList(
                "中国银行交易流水明细清单",
                "账号：456351*****************5678",
                "交易日期/时间          币种   金额          余额          交易名称/摘要    附言/对方账号",
                "2026-08-10 13:14:59  人民币 -139.00       61,650.31     网上快捷支付     财付通-美团平台",
                "2026-08-11 16:30:00  人民币 +2,000.00     63,650.31     柜台存入         现金",
                "第 1 页 / 共 7 页"
        );
        BankStatementPdfParser.ParseResult boc = BankStatementPdfParser.parseLines(bocLines, "boc_real.pdf");
        assertEquals("中国银行", boc.bankName);
        assertEquals("中国银行(5678)", boc.accountHint);
        assertEquals(2, boc.transactions.size());
        assertEquals(0, boc.transactions.get(0).type);
        assertEquals(139.00, boc.transactions.get(0).amount, 0.001);
        assertEquals(1, boc.transactions.get(1).type);
        assertEquals(2000.00, boc.transactions.get(1).amount, 0.001);

        List<String> bocomLines = Arrays.asList(
                "交通银行客户交易明细查询单",
                "账号：622260*****************9999",
                "记账日期     交易时间     摘要/交易类型      金额(CNY)      账户余额       对方账号/户名",
                "2026-05-05   11:20:10     薪金支取           +8,500.00      20,800.00      XX公司",
                "2026-05-08   15:45:33     跨行转账           -1,500.00      19,300.00      王五",
                "2026-05-15   10:00:00     结息               +12.50         19,312.50      系统结息",
                "第 1 页, 共 1 页"
        );
        BankStatementPdfParser.ParseResult bocom = BankStatementPdfParser.parseLines(bocomLines, "bocom_real.pdf");
        assertEquals("交通银行", bocom.bankName);
        assertEquals("交通银行(9999)", bocom.accountHint);
        assertEquals(3, bocom.transactions.size());
        assertEquals(1, bocom.transactions.get(0).type);
        assertEquals(8500.00, bocom.transactions.get(0).amount, 0.001);
        assertEquals(0, bocom.transactions.get(1).type);
        assertEquals(1500.00, bocom.transactions.get(1).amount, 0.001);
        assertEquals(1, bocom.transactions.get(2).type);
        assertEquals(12.50, bocom.transactions.get(2).amount, 0.001);
    }

    @Test
    public void parseCmbRealWorldLayout() {
        List<String> cmbLines = Arrays.asList(
                "1/21",
                "招商银行交易流水",
                "Transaction Statement of China Merchants Bank",
                "2025-12-18 -- 2026-12-18",
                "户 名：张三",
                "账号：6214********1145",
                "记账日期 货币 交易金额 联机余额 交易摘要 对手信息",
                "2026-09-11 CNY 1,500.00 1,500.00 柜台存现",
                "2026-09-11 CNY -1,500.00 0.00 朝朝宝转入 招银理财有限责任公司",
                "2026-09-11 CNY 1.00 1.00 朝朝宝转出 待清算电子汇差-代销理财快赎",
                "投资",
                "2026-09-11 CNY -1.00 0.00 快捷支付 张三",
                "2026-09-11 CNY 1.00 1.00 网联收款 张三",
                "2026-09-11 CNY -0.01 0.99 快捷支付 北京抖音信息服务有限公司",
                "2026-09-11 CNY 1.00 1.00 银联代付 支付宝支付科技有限公司",
                "2026-09-11 CNY 13.00 14.00 活动现金红包合并提现 B2C现金红包内部户",
                "2026-09-11 CNY -2.67 0.00 快捷支付 圣地亚哥学院"
        );
        BankStatementPdfParser.ParseResult cmb = BankStatementPdfParser.parseLines(cmbLines, "cmb_real.pdf");
        assertTrue(cmb.isSuccess());
        assertEquals("招商银行", cmb.bankName);
        assertEquals("招商银行(1145)", cmb.accountHint);
        assertEquals(9, cmb.transactions.size());

        // 1,500.00 柜台存现 -> 收入
        assertEquals(1, cmb.transactions.get(0).type);
        assertEquals(1500.00, cmb.transactions.get(0).amount, 0.001);
        // -1,500.00 朝朝宝转入 -> 支出
        assertEquals(0, cmb.transactions.get(1).type);
        assertEquals(1500.00, cmb.transactions.get(1).amount, 0.001);
        // 1.00 朝朝宝转出 -> 收入（且多行“投资”续行拼接到 remark）
        assertEquals(1, cmb.transactions.get(2).type);
        assertEquals(1.00, cmb.transactions.get(2).amount, 0.001);
        assertTrue(cmb.transactions.get(2).remark.contains("投资"));
        // -1.00 快捷支付 -> 支出
        assertEquals(0, cmb.transactions.get(3).type);
        // 1.00 网联收款 -> 收入
        assertEquals(1, cmb.transactions.get(4).type);
        // -0.01 快捷支付 -> 支出
        assertEquals(0, cmb.transactions.get(5).type);
        assertEquals(0.01, cmb.transactions.get(5).amount, 0.001);
        // 1.00 银联代付 -> 收入
        assertEquals(1, cmb.transactions.get(6).type);
        // 13.00 活动现金红包合并提现 -> 收入
        assertEquals(1, cmb.transactions.get(7).type);
        assertEquals(13.00, cmb.transactions.get(7).amount, 0.001);
        // -2.67 快捷支付 圣地亚哥学院 -> 支出
        assertEquals(0, cmb.transactions.get(8).type);
        assertEquals(2.67, cmb.transactions.get(8).amount, 0.001);
    }

    @Test
    public void parseMoreBanksCiticSpdbPab() {
        List<String> citicLines = Arrays.asList(
                "中信银行交易明细",
                "账号：6226***********8888",
                "2026-05-10    网银转账    +5,000.00    12,500.50    张三",
                "2026-05-11    消费支出    -200.00      12,300.50    某超市"
        );
        BankStatementPdfParser.ParseResult citic = BankStatementPdfParser.parseLines(citicLines, "citic.pdf");
        assertEquals("中信银行", citic.bankName);
        assertEquals("中信银行(8888)", citic.accountHint);
        assertEquals(2, citic.transactions.size());
        assertEquals(1, citic.transactions.get(0).type);
        assertEquals(5000.00, citic.transactions.get(0).amount, 0.001);
        assertEquals(0, citic.transactions.get(1).type);
        assertEquals(200.00, citic.transactions.get(1).amount, 0.001);

        List<String> spdbLines = Arrays.asList(
                "浦发银行个人账户交易明细",
                "2026/05/10    银联消费    -200.00    20,800.50    (CNY)",
                "2026/05/12    代发工资    +8,500.00  29,300.50    (CNY)"
        );
        BankStatementPdfParser.ParseResult spdb = BankStatementPdfParser.parseLines(spdbLines, "spdb.pdf");
        assertEquals("浦发银行", spdb.bankName);
        assertEquals(2, spdb.transactions.size());
        assertEquals(0, spdb.transactions.get(0).type);
        assertEquals(200.00, spdb.transactions.get(0).amount, 0.001);
        assertEquals(1, spdb.transactions.get(1).type);
        assertEquals(8500.00, spdb.transactions.get(1).amount, 0.001);

        List<String> pabLines = Arrays.asList(
                "平安银行电子回单明细",
                "2026-05-10 10:30:21    手机银行转账    5000.00    12500.50    转入",
                "2026-05-11 14:20:00    快捷支付        -120.50    12380.00    美团"
        );
        BankStatementPdfParser.ParseResult pab = BankStatementPdfParser.parseLines(pabLines, "pab.pdf");
        assertEquals("平安银行", pab.bankName);
        assertEquals(2, pab.transactions.size());
        assertEquals(1, pab.transactions.get(0).type);
        assertEquals(5000.00, pab.transactions.get(0).amount, 0.001);
        assertEquals(0, pab.transactions.get(1).type);
        assertEquals(120.50, pab.transactions.get(1).amount, 0.001);
    }

    @Test
    public void parseCibCebCmbcCgbLayouts() {
        List<String> cibLines = Arrays.asList(
                "兴业银行个人账户交易明细",
                "卡号：622908******1234",
                "2026-05-10  代发工资  +8,500.00  21,000.50  某某公司",
                "2026-05-11  快捷支付  -68.00     20,932.50  支付宝-星巴克"
        );
        BankStatementPdfParser.ParseResult cib = BankStatementPdfParser.parseLines(cibLines, "cib.pdf");
        assertEquals("兴业银行", cib.bankName);
        assertEquals("兴业银行(1234)", cib.accountHint);
        assertEquals(2, cib.transactions.size());
        assertEquals(1, cib.transactions.get(0).type);
        assertEquals(8500.00, cib.transactions.get(0).amount, 0.001);
        assertEquals(0, cib.transactions.get(1).type);
        assertEquals(68.00, cib.transactions.get(1).amount, 0.001);

        List<String> cebLines = Arrays.asList(
                "中国光大银行交易流水清单",
                "账号：622666******5678",
                "2026/05/12  跨行转入  +1,200.00  5,200.00  张三",
                "2026/05/13  消费支出  -150.00    5,050.00  永辉超市"
        );
        BankStatementPdfParser.ParseResult ceb = BankStatementPdfParser.parseLines(cebLines, "ceb.pdf");
        assertEquals("光大银行", ceb.bankName);
        assertEquals("光大银行(5678)", ceb.accountHint);
        assertEquals(2, ceb.transactions.size());
        assertEquals(1, ceb.transactions.get(0).type);
        assertEquals(1200.00, ceb.transactions.get(0).amount, 0.001);
        assertEquals(0, ceb.transactions.get(1).type);
        assertEquals(150.00, ceb.transactions.get(1).amount, 0.001);

        List<String> cmbcLines = Arrays.asList(
                "中国民生银行账户历史明细",
                "卡号：622622******4321",
                "2026-05-14  工资收入  +12,000.00  18,000.00  科技公司",
                "2026-05-15  银联消费  -320.50     17,679.50  京东商城"
        );
        BankStatementPdfParser.ParseResult cmbc = BankStatementPdfParser.parseLines(cmbcLines, "cmbc.pdf");
        assertEquals("民生银行", cmbc.bankName);
        assertEquals("民生银行(4321)", cmbc.accountHint);
        assertEquals(2, cmbc.transactions.size());
        assertEquals(1, cmbc.transactions.get(0).type);
        assertEquals(12000.00, cmbc.transactions.get(0).amount, 0.001);
        assertEquals(0, cmbc.transactions.get(1).type);
        assertEquals(320.50, cmbc.transactions.get(1).amount, 0.001);

        List<String> cgbLines = Arrays.asList(
                "广发银行交易明细表",
                "账号：622568******9012",
                "2026-05-16  结息      +15.60    3,015.60  系统结息",
                "2026-05-17  转账汇款  -500.00   2,515.60  李四"
        );
        BankStatementPdfParser.ParseResult cgb = BankStatementPdfParser.parseLines(cgbLines, "cgb.pdf");
        assertEquals("广发银行", cgb.bankName);
        assertEquals("广发银行(9012)", cgb.accountHint);
        assertEquals(2, cgb.transactions.size());
        assertEquals(1, cgb.transactions.get(0).type);
        assertEquals(15.60, cgb.transactions.get(0).amount, 0.001);
        assertEquals(0, cgb.transactions.get(1).type);
        assertEquals(500.00, cgb.transactions.get(1).amount, 0.001);
    }

    @Test
    public void parseWeBankHsbcAndCreditCardSignInversion() {
        List<String> weBankLines = Arrays.asList(
                "微众银行活期账户交易明细",
                "2026-11-01  微信转账  -100.00  900.00  张三",
                "2026-11-02  利息      +1.20    901.20  结息"
        );
        BankStatementPdfParser.ParseResult wb = BankStatementPdfParser.parseLines(weBankLines, "webank.pdf");
        assertEquals("微众银行", wb.bankName);
        assertEquals(2, wb.transactions.size());
        assertEquals(0, wb.transactions.get(0).type);
        assertEquals(1, wb.transactions.get(1).type);

        List<String> hsbcLines = Arrays.asList(
                "汇丰香港储蓄账户对账单",
                "2026-11-03  Salary  +20,000.00  50,000.00  ACME"
        );
        BankStatementPdfParser.ParseResult hsbc = BankStatementPdfParser.parseLines(hsbcLines, "hsbc.pdf");
        assertEquals("汇丰银行", hsbc.bankName);
        assertEquals(1, hsbc.transactions.size());
        assertEquals(1, hsbc.transactions.get(0).type);

        List<String> ccLines = Arrays.asList(
                "中国建设银行龙卡信用卡电子账单",
                "2026-10-18  星巴克  CNY  42.00",
                "2026-10-23  退票退回  CNY  -525.35"
        );
        BankStatementPdfParser.ParseResult cc = BankStatementPdfParser.parseLines(ccLines, "ccb_cc.pdf");
        assertEquals("建设银行", cc.bankName);
        assertEquals(2, cc.transactions.size());
        assertEquals(0, cc.transactions.get(0).type); // 正数=消费支出
        assertEquals(1, cc.transactions.get(1).type); // 负数=退款/还款
    }

    @Test
    public void parseCompactDualDateUsesTransactionDateAndCreditCardDirection() {
        List<String> lines = Arrays.asList(
                "【本期账务明细】",
                "交易日期 银行记账日 卡号后四位 交易描述 交易货币/金额 记账货币/金额",
                "本期应还款总额 CNY 28.86",
                "最低还款额 CNY 3.31",
                "20300305 20300306 1234 消费 store-a CNY 28.86 CNY 28.86",
                "20300312 20300312 1234 自助还款－示例银行借记卡 CNY -486.30 CNY -486.30"
        );
        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "statement_2030.pdf");
        assertEquals(2, result.transactions.size());
        Transaction first = result.transactions.get(0);
        assertEquals("2030-03-05", dayOf(first));
        assertEquals(0, first.type); // 信用卡正数为消费
        assertEquals(28.86, first.amount, 0.001);
        Transaction second = result.transactions.get(1);
        assertEquals("2030-03-12", dayOf(second));
        assertEquals(1, second.type); // 信用卡负数为还款/退款
        assertEquals(486.30, second.amount, 0.001);
    }

    @Test
    public void parseCardPrefixDateCompactTimeAndWrappedRefundKeyword() {
        List<String> lines = Arrays.asList(
                "上海浦东发展银行个人客户交易流水专用回单",
                "20300315 101000 62000000000 网上支付-渠 15.00 8956.00 商户乙有限",
                "道退款 公司",
                "20300318 110500 62000000000 网上支付-渠 -80.00 8876.00 商户丁有限",
                "道退款 公司"
        );
        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "spdb_debit.pdf");
        assertEquals(2, result.transactions.size());
        Transaction refund = result.transactions.get(0);
        assertEquals("2030-03-15", dayOf(refund));
        assertEquals("10:10:00", new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
                .format(new java.util.Date(refund.date)));
        assertEquals(1, refund.type); // 无符号退款，关键词在折行里也要识别为收入
        assertTrue(refund.remark.contains("退款"));
        Transaction signedExpense = result.transactions.get(1);
        assertEquals(0, signedExpense.type); // 已带负号的金额不因折行“退款”而反转为收入
        assertEquals(80.00, signedExpense.amount, 0.001);
    }

    @Test
    public void parseVisualOrderedRowWithCardPrefixDate() {
        List<String> lines = Arrays.asList(
                "中国民生银行个人账户对账单",
                "卡 620000000002030/04/03 09:30:00 代发工资 8,800.00 9,800.00 转账 网络银行 8101 雇主甲有限",
                "01111 公司/100000001"
        );
        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "cmbc_debit.pdf");
        assertEquals("民生银行", result.bankName);
        assertEquals(1, result.transactions.size());
        Transaction salary = result.transactions.get(0);
        assertEquals("2030-04-03", dayOf(salary));
        assertEquals("09:30:00", new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
                .format(new java.util.Date(salary.date)));
        assertEquals(1, salary.type);
        assertEquals(8800.00, salary.amount, 0.001);
    }

    @Test
    public void parseCurrencyPrefixedRowsAndZeroAmountColumnDirection() {
        List<String> lines = Arrays.asList(
                "东亚中国个人账户综合月结单",
                "账号：00000*****00030",
                "货币 交易日期 交易摘要 存入 支出 结余",
                "CNY 2030/02/07 行内转账支取 0.00 514.72 2,332.34",
                "CNY 2030/02/18 网银贷记业务来账 3,690.25 0.00 6,022.59"
        );
        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "bea_statement.pdf");
        assertEquals(2, result.transactions.size());
        Transaction withdrawal = result.transactions.get(0);
        assertEquals("2030-02-07", dayOf(withdrawal));
        assertEquals(0, withdrawal.type);
        assertEquals(514.72, withdrawal.amount, 0.001);
        Transaction deposit = result.transactions.get(1);
        assertEquals("2030-02-18", dayOf(deposit));
        assertEquals(1, deposit.type);
        assertEquals(3690.25, deposit.amount, 0.001);
    }

    @Test
    public void choosePreferredResultOnlyReplacesWithMoreTransactions() {
        BankStatementPdfParser.ParseResult one = BankStatementPdfParser.parseLines(Arrays.asList(
                "招商银行交易流水",
                "2026-12-01 消费 -10.00 100.00 早餐"
        ), "cmb.pdf");
        BankStatementPdfParser.ParseResult two = BankStatementPdfParser.parseLines(Arrays.asList(
                "招商银行交易流水",
                "2026-12-01 消费 -10.00 100.00 早餐",
                "2026-12-02 工资 1,000.00 1,100.00 公司"
        ), "cmb.pdf");
        assertEquals(1, one.transactions.size());
        assertEquals(2, two.transactions.size());
        assertEquals(two, BankStatementPdfParser.choosePreferredResult(one, two));
        assertEquals(two, BankStatementPdfParser.choosePreferredResult(two, one));
        assertEquals(one, BankStatementPdfParser.choosePreferredResult(one, null));
        assertEquals(one, BankStatementPdfParser.choosePreferredResult(
                one, BankStatementPdfParser.ParseResult.error(BankStatementPdfParser.Status.ERROR, "bad")));
    }

    @Test
    public void detectCurrencyByFrequencyAndAccountTailWithSlash() {
        assertEquals("¥", BankStatementPdfParser.detectCurrencySymbol(
                "美元往來 USD 0.00\n人民幣儲蓄 CNY 4,182.56\nCNY 5,090.36"));
        assertEquals("HK$", BankStatementPdfParser.detectCurrencySymbol("HKD 100.00 HK$ 100.00 港元"));
        assertEquals("$", BankStatementPdfParser.detectCurrencySymbol("USD 100.00 $101.00 美元"));
        assertEquals("€", BankStatementPdfParser.detectCurrencySymbol("EUR 10.00 €12.00 欧元"));
        assertEquals("微众银行(8521)", BankStatementPdfParser.detectAccountTail(
                "账号/卡号： 6200000000008521", "微众银行"));
    }

    @Test
    public void merchantKeywordDoesNotOverrideBankNameFromStatementTitle() {
        List<String> lines = Arrays.asList(
                "账单日",
                "2030年03月22日",
                "交易日 记账日 交易摘要 人民币金额 卡号末四位 交易地金额",
                "03/06 03/07 财付通-restaurant-b午餐 53.80 4321 53.80(CN)",
                "招商银行信用卡对账单（个人消费卡账户 2030年03月）（补）"
        );
        BankStatementPdfParser.ParseResult result = BankStatementPdfParser.parseLines(lines, "reissue-2030-03.pdf");
        assertEquals("招商银行", result.bankName);
    }

    private static String dayOf(Transaction tx) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
                .format(new java.util.Date(tx.date));
    }

    @Test
    public void filterSettlementDuplicates_skipsChannelMatchWithinOneDay() {
        long day1 = BankStatementPdfParser.parseDateTimeMillis("2026-12-01", "12:00:00");
        long day2 = BankStatementPdfParser.parseDateTimeMillis("2026-12-02", "09:00:00");
        long day4 = BankStatementPdfParser.parseDateTimeMillis("2026-12-04", "12:00:00");

        Transaction existing = makeTx(day1, 0, 45.50, "瑞幸咖啡", "生椰拿铁");
        Transaction dupBank = makeTx(day2, 0, 45.50, "财付通-瑞幸咖啡", "快捷支付");
        Transaction realSameDay = makeTx(day1, 0, 45.50, "街边咖啡店", "刷卡消费");
        Transaction diffType = makeTx(day1, 1, 45.50, "支付宝退款", "退款");
        Transaction tooFar = makeTx(day4, 0, 45.50, "财付通-瑞幸咖啡", "快捷支付");

        BankStatementPdfParser.DedupeResult res = BankStatementPdfParser.filterSettlementDuplicates(
                Arrays.asList(dupBank, realSameDay, diffType, tooFar),
                Collections.singletonList(existing)
        );
        assertEquals(1, res.skipped.size());
        assertEquals(dupBank, res.skipped.get(0));
        assertEquals(3, res.kept.size());
    }

    @Test
    public void filterSettlementDuplicates_crossMonthAndCrossYearWithinOneDay() {
        long nov30 = BankStatementPdfParser.parseDateTimeMillis("2026-11-30", "22:00:00");
        long dec01 = BankStatementPdfParser.parseDateTimeMillis("2026-12-01", "10:00:00");
        long dec31 = BankStatementPdfParser.parseDateTimeMillis("2026-12-31", "23:30:00");
        long jan01 = BankStatementPdfParser.parseDateTimeMillis("2027-01-01", "08:00:00");
        long jan02 = BankStatementPdfParser.parseDateTimeMillis("2027-01-02", "12:00:00");

        Transaction existingNov = makeTx(nov30, 0, 88.00, "美团外卖", "晚餐");
        Transaction existingDec31 = makeTx(dec31, 0, 120.00, "滴滴出行", "打车");

        Transaction bankDec01 = makeTx(dec01, 0, 88.00, "支付宝-美团外卖", "快捷支付");
        Transaction bankJan01 = makeTx(jan01, 0, 120.00, "财付通-滴滴出行", "快捷支付");
        Transaction bankJan02 = makeTx(jan02, 0, 120.00, "财付通-滴滴出行", "快捷支付");

        BankStatementPdfParser.DedupeResult res = BankStatementPdfParser.filterSettlementDuplicates(
                Arrays.asList(bankDec01, bankJan01, bankJan02),
                Arrays.asList(existingNov, existingDec31)
        );
        assertEquals(2, res.skipped.size());
        assertTrue(res.skipped.contains(bankDec01));
        assertTrue(res.skipped.contains(bankJan01));
        assertEquals(1, res.kept.size());
        assertEquals(bankJan02, res.kept.get(0));
    }

    @Test
    public void filterSettlementDuplicates_sameDayMultipleSameAmountMatchesOneToOne() {
        long day = BankStatementPdfParser.parseDateTimeMillis("2026-12-15", "12:00:00");

        Transaction existing1 = makeTx(day, 0, 30.00, "瑞幸咖啡", "上午一杯");
        Transaction bank1 = makeTx(day, 0, 30.00, "支付宝-瑞幸咖啡", "快捷支付");
        Transaction bank2 = makeTx(day, 0, 30.00, "支付宝-瑞幸咖啡", "快捷支付");

        BankStatementPdfParser.DedupeResult res = BankStatementPdfParser.filterSettlementDuplicates(
                Arrays.asList(bank1, bank2),
                Collections.singletonList(existing1)
        );
        assertEquals(1, res.skipped.size());
        assertEquals(1, res.kept.size());
    }

    private static Transaction makeTx(long date, int type, double amount, String note, String remark) {
        Transaction tx = new Transaction();
        tx.date = date;
        tx.type = type;
        tx.amount = amount;
        tx.note = note;
        tx.remark = remark;
        return tx;
    }
}
