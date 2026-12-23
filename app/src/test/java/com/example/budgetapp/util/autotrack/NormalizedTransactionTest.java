package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class NormalizedTransactionTest {

    @Test
    public void moneyUsesIntegerMinorUnitsAndRejectsRounding() {
        NormalizedTransaction.Money amount =
                NormalizedTransaction.Money.parseMajor("￥1,234.50", "CNY");

        assertEquals(123450L, amount.getMinorUnits());
        assertEquals("CNY", amount.getCurrencyCode());
        assertEquals("1234.50", amount.toMajorString());

        assertThrows(IllegalArgumentException.class,
                () -> NormalizedTransaction.Money.parseMajor("1.131", "CNY"));
    }

    @Test
    public void currencyPrecisionUsesCurrencyMinorUnits() {
        NormalizedTransaction.Money jpy =
                NormalizedTransaction.Money.parseMajor("123", "JPY");
        assertEquals(123L, jpy.getMinorUnits());
        assertEquals("123", jpy.toMajorString());

        assertThrows(IllegalArgumentException.class,
                () -> NormalizedTransaction.Money.parseMajor("123.45", "JPY"));
    }

    @Test
    public void amountDueAndDiscountNeverBecomeActualPaidImplicitly() {
        NormalizedTransaction.AmountBreakdown amounts =
                NormalizedTransaction.AmountBreakdown.builder()
                        .amountDue(NormalizedTransaction.Money.ofMinorUnits(113L, "CNY"))
                        .originalAmount(NormalizedTransaction.Money.ofMinorUnits(600L, "CNY"))
                        .discount(NormalizedTransaction.Money.ofMinorUnits(488L, "CNY"))
                        .platformSubsidy(NormalizedTransaction.Money.ofMinorUnits(300L, "CNY"))
                        .build();

        assertFalse(amounts.hasActualPaid());
        assertFalse(amounts.hasActualReceived());

        NormalizedTransaction tx = NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.ACCESSIBILITY)
                .eventType(NormalizedTransaction.EventType.PAYMENT)
                .status(NormalizedTransaction.Status.SUCCESS)
                .direction(NormalizedTransaction.Direction.EXPENSE)
                .amounts(amounts)
                .build();

        assertFalse(tx.isReadyForUserConfirmation());
    }

    @Test
    public void onlyTerminalPaymentWithExplicitPaidAmountIsReadyForConfirmation() {
        NormalizedTransaction.AmountBreakdown amounts =
                NormalizedTransaction.AmountBreakdown.builder()
                        .actualPaid(NormalizedTransaction.Money.ofMinorUnits(113L, "CNY"))
                        .amountDue(NormalizedTransaction.Money.ofMinorUnits(113L, "CNY"))
                        .discount(NormalizedTransaction.Money.ofMinorUnits(488L, "CNY"))
                        .build();

        NormalizedTransaction successful = NormalizedTransaction.builder()
                .eventType(NormalizedTransaction.EventType.PAYMENT)
                .status(NormalizedTransaction.Status.SUCCESS)
                .direction(NormalizedTransaction.Direction.EXPENSE)
                .amounts(amounts)
                .build();
        assertTrue(successful.isReadyForUserConfirmation());

        NormalizedTransaction pending = NormalizedTransaction.builder()
                .eventType(NormalizedTransaction.EventType.PAYMENT)
                .status(NormalizedTransaction.Status.PENDING)
                .direction(NormalizedTransaction.Direction.EXPENSE)
                .amounts(amounts)
                .build();
        assertFalse(pending.isReadyForUserConfirmation());
    }


    @Test
    public void knownNonTerminalAndFailedStatusesBlockConfirmationButUnknownDoesNot() {
        NormalizedTransaction.Status[] blocked = {
                NormalizedTransaction.Status.PENDING,
                NormalizedTransaction.Status.PROCESSING,
                NormalizedTransaction.Status.FAILED,
                NormalizedTransaction.Status.CANCELLED,
                NormalizedTransaction.Status.REFUND_PENDING
        };
        for (NormalizedTransaction.Status status : blocked) {
            NormalizedTransaction tx = NormalizedTransaction.builder()
                    .eventType(NormalizedTransaction.EventType.PAYMENT)
                    .status(status)
                    .direction(NormalizedTransaction.Direction.EXPENSE)
                    .build();
            assertTrue(status.name(), tx.blocksConfirmationByStatus());
        }

        NormalizedTransaction unknown = NormalizedTransaction.builder()
                .eventType(NormalizedTransaction.EventType.PAYMENT)
                .status(NormalizedTransaction.Status.UNKNOWN)
                .direction(NormalizedTransaction.Direction.EXPENSE)
                .build();
        NormalizedTransaction success = NormalizedTransaction.builder()
                .eventType(NormalizedTransaction.EventType.PAYMENT)
                .status(NormalizedTransaction.Status.SUCCESS)
                .direction(NormalizedTransaction.Direction.EXPENSE)
                .build();

        assertFalse(unknown.blocksConfirmationByStatus());
        assertFalse(success.blocksConfirmationByStatus());
    }

    @Test
    public void conflictingAmountEvidenceBlocksConfirmationUntilResolved() {
        NormalizedTransaction.AmountBreakdown amounts =
                NormalizedTransaction.AmountBreakdown.builder()
                        .actualPaid(NormalizedTransaction.Money.ofMinorUnits(600L, "CNY"))
                        .conflict(true)
                        .resolutionReason("Paid amount conflicts with discount/original amount")
                        .build();

        NormalizedTransaction tx = NormalizedTransaction.builder()
                .eventType(NormalizedTransaction.EventType.PAYMENT)
                .status(NormalizedTransaction.Status.SUCCESS)
                .direction(NormalizedTransaction.Direction.EXPENSE)
                .amounts(amounts)
                .build();

        assertFalse(tx.isReadyForUserConfirmation());
    }

    @Test
    public void merchantStoreAcquirerAndPaymentInstrumentRemainSeparate() {
        NormalizedTransaction.MerchantIdentity merchant =
                new NormalizedTransaction.MerchantIdentity(
                        "商户简称：淘宝平台商户",
                        "淘宝平台商户",
                        "淘宝平台商户",
                        "财付通支付科技有限公司",
                        "淘宝店铺门店",
                        "淘宝平台商户",
                        "商品标题",
                        "账单详情",
                        "微信支付",
                        "财付通支付科技有限公司");

        NormalizedTransaction.PaymentInstrument instrument =
                new NormalizedTransaction.PaymentInstrument(
                        NormalizedTransaction.InstrumentType.DEBIT_CARD,
                        "建设银行储蓄卡(4085)",
                        "微信支付",
                        "建设银行",
                        "4085");

        assertEquals("淘宝平台商户", merchant.shortName);
        assertEquals("财付通支付科技有限公司", merchant.acquirerName);
        assertEquals("4085", instrument.maskedTail);
        assertEquals("建设银行", instrument.bankName);
        assertEquals("商品标题", merchant.productTitle);
    }

    @Test
    public void unknownAndLiveSourcesFailSafeToRealtimeConfirmation() {
        assertTrue(NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.ACCESSIBILITY).build()
                .requiresRealtimeConfirmation());
        assertTrue(NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.NOTIFICATION).build()
                .requiresRealtimeConfirmation());
        assertTrue(NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.SMS).build()
                .requiresRealtimeConfirmation());
        assertTrue(NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.UNKNOWN).build()
                .requiresRealtimeConfirmation());
        assertFalse(NormalizedTransaction.builder()
                .sourceKind(NormalizedTransaction.SourceKind.STATEMENT_IMPORT).build()
                .requiresRealtimeConfirmation());
    }
}
