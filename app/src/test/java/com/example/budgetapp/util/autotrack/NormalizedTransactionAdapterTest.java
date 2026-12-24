package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class NormalizedTransactionAdapterTest {

    @Test
    public void mapsMerchantAcquirerInstrumentAndIssuingBankSeparately() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 12.00d;
        bill.type = 0;
        bill.merchant = "淘宝平台商户";
        bill.matchedLabel = "标签配对";
        bill.account = "建设银行储蓄卡(4085)";
        bill.acquirerName = "财付通支付科技有限公司";
        bill.sourceInstitutionName = "中国建设银行";
        bill.channel = new ChannelRule.Builder("wechat", "微信支付").build();
        bill.rawText = "支付成功\n实付金额 12.00元\n"
                + "商户简称\n淘宝平台商户\n"
                + "收单机构\n财付通支付科技有限公司\n"
                + "支付方式\n建设银行储蓄卡(4085)";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "accessibility", "com.tencent.mm", "微信支付", 1000L);

        assertEquals(NormalizedTransaction.SourceKind.ACCESSIBILITY, tx.sourceKind);
        assertEquals(NormalizedTransaction.Status.SUCCESS, tx.status);
        assertEquals(NormalizedTransaction.EventType.PAYMENT, tx.eventType);
        assertEquals(1200L, tx.amounts.actualPaid.getMinorUnits());
        assertEquals("淘宝平台商户", tx.merchant.shortName);
        assertEquals("财付通支付科技有限公司", tx.merchant.acquirerName);
        assertEquals("微信支付", tx.merchant.paymentProvider);
        assertEquals("建设银行储蓄卡(4085)", tx.instrument.label);
        assertEquals(NormalizedTransaction.InstrumentType.DEBIT_CARD, tx.instrument.type);
        assertEquals("建设银行", tx.instrument.bankName);
        assertEquals("4085", tx.instrument.maskedTail);
        assertEquals("中国建设银行", tx.sourceInstitutionName);
        assertEquals("微信支付", tx.sourceLabel);
    }

    @Test
    public void mapsOrderIdAndBankTransactionIdSeparately() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 12.00d;
        bill.type = 0;
        bill.rawText = "支付成功\n实付金额 12.00元\n"
                + "订单编号：20261223000000123\n"
                + "交易流水号：20261223ABC987654321";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "sms", "sms", "银行短信", 1000L);

        assertEquals("20261223000000123", tx.orderId);
        assertEquals("20261223ABC987654321", tx.transactionId);
    }

    @Test
    public void recognizedDraftIdsReachNormalizedEnvelope() {
        NormalizedTransaction tx = NormalizedTransactionAdapter.fromRecognizedFields(
                12.00d,
                0,
                "便利店",
                "饮料",
                -1L,
                TimeRules.PRECISION_NONE,
                "支付成功\n实付金额 12.00元",
                "screenshot",
                "com.example.wallet",
                "截图识别",
                1000L,
                "20261223000000123",
                "20261223ABC987654321");

        assertEquals("20261223000000123", tx.orderId);
        assertEquals("20261223ABC987654321", tx.transactionId);
    }

    @Test
    public void aiIdentifiersFillMissingSourceIdsButDoNotReplaceSourceIds() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 12.00d;
        bill.type = 0;
        bill.rawText = "支付成功\n实付金额 12.00元\n订单编号：SOURCEORDER123456";
        NormalizedTransaction source = NormalizedTransactionAdapter.fromParsedBill(
                bill, "accessibility", "com.example.wallet", "钱包", 1000L);

        NormalizedTransaction merged = NormalizedTransactionAdapter.withIdentifiers(
                source, "AIORDER123456", "AITRANSACTION123456");

        assertEquals("SOURCEORDER123456", merged.orderId);
        assertEquals("AITRANSACTION123456", merged.transactionId);
    }

    @Test
    public void pendingPaymentNeverPromotesLegacyAmountToSettledPaidAmount() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 1.13d;
        bill.type = 0;
        bill.rawText = "确认付款\n应付 1.13元\n请输入支付密码";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "accessibility", "com.xunmeng.pinduoduo", "拼多多", 1000L);

        assertEquals(NormalizedTransaction.Status.PENDING, tx.status);
        assertNull(tx.amounts.actualPaid);
        assertNull(tx.suggestedSettlementAmount());
        assertFalse(tx.isReadyForUserConfirmation());
    }

    @Test
    public void refundAmountStaysSeparateFromOrdinaryIncome() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 8.00d;
        bill.type = 1;
        bill.rawText = "退款成功\n退款金额 8.00元";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "notification", "com.eg.android.AlipayGphone", "支付宝", 1000L);

        assertEquals(NormalizedTransaction.Status.REFUND_SUCCESS, tx.status);
        assertEquals(NormalizedTransaction.EventType.REFUND, tx.eventType);
        assertNotNull(tx.amounts.refund);
        assertEquals(800L, tx.amounts.refund.getMinorUnits());
        assertEquals(800L, tx.suggestedSettlementAmount().getMinorUnits());
        assertNull(tx.amounts.actualReceived);
    }

    @Test
    public void bankSmsTemplateAmountCanBeProjectedWhenStatusVocabularyIsUnknown() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 12.00d;
        bill.type = 0;
        bill.sourceInstitutionName = "招商银行";
        bill.rawText = "招商银行账户支出人民币12.00元";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "sms", "sms", "银行短信", 1000L);

        assertEquals(NormalizedTransaction.SourceKind.SMS, tx.sourceKind);
        assertEquals(NormalizedTransaction.Status.UNKNOWN, tx.status);
        assertEquals(1200L, tx.amounts.actualPaid.getMinorUnits());
        assertEquals(1200L, tx.suggestedSettlementAmount().getMinorUnits());
        assertTrue(tx.requiresRealtimeConfirmation());
        assertFalse(tx.isReadyForUserConfirmation());
    }

    @Test
    public void unknownLiveSourceFailsSafeButExplicitImportDoesNotRequireRealtimePopup() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 2.00d;
        bill.type = 0;
        bill.rawText = "交易成功\n交易金额2.00元";

        NormalizedTransaction unknown = NormalizedTransactionAdapter.fromParsedBill(
                bill, "new_live_source", "com.example.newpay", "未知支付应用", 1000L);
        NormalizedTransaction statement = NormalizedTransactionAdapter.fromParsedBill(
                bill, "statement_import", "file", "账单导入", 1000L);
        NormalizedTransaction manual = NormalizedTransactionAdapter.fromParsedBill(
                bill, "cloud_ai", "", "AI记账", 1000L);

        assertEquals(NormalizedTransaction.SourceKind.UNKNOWN, unknown.sourceKind);
        assertTrue(unknown.requiresRealtimeConfirmation());
        assertFalse(statement.requiresRealtimeConfirmation());
        assertFalse(manual.requiresRealtimeConfirmation());
    }



    @Test
    public void ocrOnlySuccessfulPaymentProjectsWithoutParsedBill() {
        NormalizedTransaction tx = NormalizedTransactionAdapter.fromRecognizedFields(
                50.00d,
                0,
                "便利店",
                "饮料",
                1000L,
                TimeRules.PRECISION_MINUTE,
                "支付成功\n实付金额50.00元\n收款方\n便利店",
                "screen_capture",
                "com.example.wallet",
                "快捷截屏",
                2000L);

        assertEquals(NormalizedTransaction.SourceKind.SCREENSHOT, tx.sourceKind);
        assertEquals(NormalizedTransaction.Status.SUCCESS, tx.status);
        assertEquals(NormalizedTransaction.EventType.PAYMENT, tx.eventType);
        assertEquals(5000L, tx.amounts.actualPaid.getMinorUnits());
        assertEquals("便利店", tx.merchant.displayName);
        assertTrue(tx.isReadyForUserConfirmation());
        assertTrue(tx.requiresRealtimeConfirmation());
    }

    @Test
    public void ocrOnlyPendingCheckoutCannotPromoteRecognizedDraftAmount() {
        NormalizedTransaction tx = NormalizedTransactionAdapter.fromRecognizedFields(
                50.00d,
                0,
                "便利店",
                "饮料",
                1000L,
                TimeRules.PRECISION_MINUTE,
                "确认支付\n应付50.00元\n请输入支付密码",
                "screen_capture",
                "com.xunmeng.pinduoduo",
                "快捷截屏",
                2000L);

        assertEquals(NormalizedTransaction.Status.PENDING, tx.status);
        assertNull(tx.amounts.actualPaid);
        assertFalse(tx.isReadyForUserConfirmation());
        assertTrue(tx.blocksConfirmationByStatus());
        assertTrue(tx.requiresRealtimeConfirmation());
    }

    @Test
    public void ocrOnlyUnknownStatusRemainsNotReadyEvenWhenLegacyDraftHasAmount() {
        NormalizedTransaction tx = NormalizedTransactionAdapter.fromRecognizedFields(
                12.00d,
                0,
                "未知商户",
                "",
                -1L,
                TimeRules.PRECISION_NONE,
                "订单编号12345\n金额12.00元",
                "new_live_source",
                "com.example.newpay",
                "新支付应用",
                2000L);

        assertEquals(NormalizedTransaction.Status.UNKNOWN, tx.status);
        assertNotNull(tx.amounts.actualPaid);
        assertFalse(tx.isReadyForUserConfirmation());
        assertFalse(tx.blocksConfirmationByStatus());
        assertTrue(tx.requiresRealtimeConfirmation());
    }

    @Test
    public void topUpAndRepaymentAreNotCollapsedIntoGenericTransfer() {
        ParsedBill topUpBill = new ParsedBill();
        topUpBill.amount = 50.00d;
        topUpBill.type = 2;
        topUpBill.transferEvidence = true;
        topUpBill.rawText = "充值成功\n充值金额50.00元";

        ParsedBill repaymentBill = new ParsedBill();
        repaymentBill.amount = 200.00d;
        repaymentBill.type = 2;
        repaymentBill.transferEvidence = true;
        repaymentBill.rawText = "还款成功\n还款金额200.00元";

        NormalizedTransaction topUp = NormalizedTransactionAdapter.fromParsedBill(
                topUpBill, "accessibility", "com.example.wallet", "钱包", 1000L);
        NormalizedTransaction repayment = NormalizedTransactionAdapter.fromParsedBill(
                repaymentBill, "accessibility", "com.example.bank", "银行", 1000L);

        assertEquals(NormalizedTransaction.EventType.TOP_UP, topUp.eventType);
        assertEquals(NormalizedTransaction.Status.SUCCESS, topUp.status);
        assertEquals(5000L, topUp.amounts.actualPaid.getMinorUnits());
        assertEquals(5000L, topUp.suggestedSettlementAmount().getMinorUnits());
        assertTrue(topUp.isReadyForUserConfirmation());
        assertEquals(NormalizedTransaction.EventType.REPAYMENT, repayment.eventType);
        assertEquals(NormalizedTransaction.Status.SUCCESS, repayment.status);
        assertEquals(20000L, repayment.amounts.actualPaid.getMinorUnits());
        assertEquals(20000L, repayment.suggestedSettlementAmount().getMinorUnits());
        assertTrue(repayment.isReadyForUserConfirmation());
    }


    @Test
    public void sourceLabeledTopUpAmountWinsAndConflictingLegacyAmountBlocksReadiness() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 50.00d; // legacy parser / AI suggestion
        bill.type = 2;
        bill.transferEvidence = true;
        bill.rawText = "充值成功\n充值金额49.00元"; // explicit page amount

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "accessibility", "com.example.wallet", "钱包", 1000L);

        assertEquals(NormalizedTransaction.Status.SUCCESS, tx.status);
        assertEquals(NormalizedTransaction.EventType.TOP_UP, tx.eventType);
        assertEquals(4900L, tx.amounts.actualPaid.getMinorUnits());
        assertEquals(4900L, tx.suggestedSettlementAmount().getMinorUnits());
        assertTrue(tx.amounts.conflict);
        assertFalse(tx.isReadyForUserConfirmation());
    }

    @Test
    public void withdrawalIsDistinctFromMerchantAndPaymentInstrument() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 100.00d;
        bill.type = 2;
        bill.transferEvidence = true;
        bill.merchant = "零钱提现";
        bill.account = "建设银行储蓄卡(4085)";
        bill.rawText = "提现成功\n零钱提现\n转账金额100.00元\n提现到\n建设银行储蓄卡(4085)";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "accessibility", "com.tencent.mm", "微信", 1000L);

        assertEquals(NormalizedTransaction.EventType.WITHDRAWAL, tx.eventType);
        assertEquals(NormalizedTransaction.Direction.INTERNAL_TRANSFER, tx.direction);
        assertEquals("零钱提现", tx.merchant.displayName);
        assertEquals("建设银行储蓄卡(4085)", tx.instrument.label);
    }

    @Test
    public void preservesRemarkCurrencyAndOcrTableSourceKinds() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 15.50d;
        bill.type = 0;
        bill.merchant = "Coffee";
        bill.remark = "用户备注不该被商品名覆盖";
        bill.rawText = "支付成功\n实付金额 15.50\n商品名称\n拿铁";

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "ocr", "com.example.app", "OCR", 1000L, "USD");
        assertEquals(NormalizedTransaction.SourceKind.SCREENSHOT, tx.sourceKind);
        assertEquals("用户备注不该被商品名覆盖", tx.remark);
        assertEquals("USD", tx.amounts.actualPaid.getCurrencyCode());

        ParsedBill roundTripped = NormalizedTransactionAdapter.toLegacyParsedBill(tx);
        assertEquals("用户备注不该被商品名覆盖", roundTripped.remark);

        NormalizedTransaction tableTx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "table_import", "", "表格", 1000L, "USD");
        assertEquals(NormalizedTransaction.SourceKind.STATEMENT_IMPORT, tableTx.sourceKind);
    }
}
