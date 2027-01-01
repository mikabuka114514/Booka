package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TransactionAmountResolverTest {

    @Test
    public void pinduoduoSampleSeparatesPayableDiscountAndActualPaid() {
        List<String> lines = Arrays.asList(
                "应付 1.13元",
                "已优惠4.88元",
                "首件立减3元",
                "支付成功",
                "实付金额 1.13元",
                "本单已省1.88元",
                "拼多多累计为你省1417.42元"
        );

        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        lines,
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertTrue(amounts.hasActualPaid());
        assertEquals(113L, amounts.actualPaid.getMinorUnits());
        assertEquals(113L, amounts.amountDue.getMinorUnits());
        assertNull(amounts.originalAmount);
        assertFalse(amounts.conflict);
    }

    @Test
    public void dueAmountAndCumulativeSavingsNeverPopulateActualPaid() {
        List<String> lines = Arrays.asList(
                "应付 1.13元",
                "本单已省1.88元",
                "拼多多累计为你省1417.42元"
        );

        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        lines,
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertNull(amounts.actualPaid);
        assertTrue(amounts.amountDue != null);
        int discountEvidenceCount = 0;
        for (NormalizedTransaction.AmountEvidence evidence : amounts.evidence) {
            if (evidence.role == NormalizedTransaction.AmountRole.DISCOUNT) {
                discountEvidenceCount++;
            }
        }
        assertTrue("累计节省和本单优惠应保留为独立证据，不得合并或当成实付",
                discountEvidenceCount >= 2);
    }

    @Test
    public void multipleDistinctPaidAmountsAreAConflict() {
        List<String> lines = Arrays.asList(
                "实付金额 3.22元",
                "支付成功",
                "实付金额 6.00元"
        );

        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        lines,
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertNull(amounts.actualPaid);
        assertTrue(amounts.conflict);
    }

    @Test
    public void signedSuccessAmountCanBeUsedWhenNoPaidLabelExists() {
        List<String> lines = Arrays.asList("支付成功", "-12.00");

        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        lines,
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertTrue(amounts.hasActualPaid());
        assertEquals(1200L, amounts.actualPaid.getMinorUnits());
    }

    @Test
    public void paidAndCouponAmountsOnSameLineKeepTheirOwnRoles() {
        List<String> lines = Arrays.asList(
                "支付成功 ￥3.22 到店支付立减券 -¥2.78"
        );

        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        lines,
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertTrue(amounts.hasActualPaid());
        assertEquals(322L, amounts.actualPaid.getMinorUnits());
        assertTrue(amounts.coupon != null);
        assertEquals(278L, amounts.coupon.getMinorUnits());
        assertFalse(amounts.conflict);
    }

    @Test
    public void successfulRefundIsKeptSeparateFromOrdinaryIncome() {
        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        Arrays.asList("退款成功", "退款金额 12.00元"),
                        NormalizedTransaction.Status.REFUND_SUCCESS,
                        NormalizedTransaction.Direction.INCOME);

        assertTrue(amounts.hasRefund());
        assertEquals(1200L, amounts.refund.getMinorUnits());
        assertFalse(amounts.hasActualReceived());
        assertFalse(amounts.hasActualPaid());
    }

    @Test
    public void genericTransactionSuccessUsesDirectionToClassifyAmount() {
        NormalizedTransaction.AmountBreakdown expense =
                TransactionAmountResolver.resolve(
                        Arrays.asList("交易成功", "-12.00"),
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);
        assertTrue(expense.hasActualPaid());
        assertEquals(1200L, expense.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown income =
                TransactionAmountResolver.resolve(
                        Arrays.asList("交易成功", "+12.00"),
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.INCOME);
        assertTrue(income.hasActualReceived());
        assertEquals(1200L, income.actualReceived.getMinorUnits());
        assertNull(income.actualPaid);
    }

    @Test
    public void singleUnlabelledCurrencyAmountOnTerminalSuccessCanBeUsed() {
        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        Arrays.asList("支付成功", "浈江区禧邻安便利店(个体工商户)", "¥6.00"),
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertTrue(amounts.hasActualPaid());
        assertEquals(600L, amounts.actualPaid.getMinorUnits());
    }


    @Test
    public void successfulTopUpRepaymentAndTransferLabelsResolveAsSettledAmounts() {
        NormalizedTransaction.Direction flow = NormalizedTransaction.Direction.INTERNAL_TRANSFER;

        NormalizedTransaction.AmountBreakdown topUp = TransactionAmountResolver.resolve(
                Arrays.asList("充值成功", "充值金额 50.00元"),
                NormalizedTransaction.Status.SUCCESS, flow);
        assertEquals(5000L, topUp.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown repayment = TransactionAmountResolver.resolve(
                Arrays.asList("还款成功", "还款金额 200.00元"),
                NormalizedTransaction.Status.SUCCESS, flow);
        assertEquals(20000L, repayment.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown transfer = TransactionAmountResolver.resolve(
                Arrays.asList("转账成功", "转账金额 30.00元"),
                NormalizedTransaction.Status.SUCCESS, flow);
        assertEquals(3000L, transfer.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown withdrawal = TransactionAmountResolver.resolve(
                Arrays.asList("提现成功", "提现金额 100.00元"),
                NormalizedTransaction.Status.SUCCESS, flow);
        assertEquals(10000L, withdrawal.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown outgoing = TransactionAmountResolver.resolve(
                Arrays.asList("转出成功", "转出金额 20.00元"),
                NormalizedTransaction.Status.SUCCESS, flow);
        assertEquals(2000L, outgoing.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown transferOut = TransactionAmountResolver.resolve(
                Arrays.asList("资金划转成功", "划转金额 40.00元"),
                NormalizedTransaction.Status.SUCCESS, flow);
        assertEquals(4000L, transferOut.actualPaid.getMinorUnits());
    }

    @Test
    public void discountOnlyLinesNeverBecomePaid() {
        List<String> lines = Arrays.asList(
                "立减券 -2.78元",
                "优惠金额 4.88元",
                "累计为你省1417.42元"
        );

        NormalizedTransaction.AmountBreakdown amounts =
                TransactionAmountResolver.resolve(
                        lines,
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);

        assertFalse(amounts.hasActualPaid());
    }

    @Test
    public void redPacketDiscountAndPaidAfterDiscountAndServiceNameResolveCorrectly() {
        NormalizedTransaction.AmountBreakdown redPacket = TransactionAmountResolver.resolve(
                Arrays.asList("支付成功", "某店订单 123号", "¥7.00", "支付宝红包 -¥3.00"),
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertFalse("无实付标签且存在红包抵扣时不得把红包金额当成实付", redPacket.hasActualPaid());
        assertTrue(redPacket.coupon != null);
        assertEquals(300L, redPacket.coupon.getMinorUnits());

        NormalizedTransaction.AmountBreakdown redPacketLabeled = TransactionAmountResolver.resolve(
                Arrays.asList("支付成功", "实付¥7.00", "支付宝红包 -¥3.00"),
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertTrue(redPacketLabeled.hasActualPaid());
        assertEquals(700L, redPacketLabeled.actualPaid.getMinorUnits());
        assertTrue(redPacketLabeled.coupon != null);
        assertEquals(300L, redPacketLabeled.coupon.getMinorUnits());

        NormalizedTransaction.AmountBreakdown afterDiscount = TransactionAmountResolver.resolve(
                Arrays.asList("优惠后实付：¥28.00"),
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertTrue(afterDiscount.hasActualPaid());
        assertEquals(2800L, afterDiscount.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown propertyFee = TransactionAmountResolver.resolve(
                Arrays.asList("物业费用 ¥200.00"),
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertTrue(propertyFee.hasActualPaid());
        assertEquals(20000L, propertyFee.actualPaid.getMinorUnits());
    }

    @Test
    public void douyinBillOrderAmountDoesNotInheritAutoPaySuccessAsPaidConflict() {
        List<String> splitLines = Arrays.asList(
                "广州公共交通",
                "-2.90",
                "自动付款成功",
                "订单金额",
                "¥ 3.00",
                "抖音支付立减",
                "¥ 0.10"
        );
        NormalizedTransaction.AmountBreakdown split = TransactionAmountResolver.resolve(
                splitLines,
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertFalse(split.conflict);
        assertTrue(split.hasActualPaid());
        assertEquals(290L, split.actualPaid.getMinorUnits());
        assertTrue(split.discount != null);
        assertEquals(10L, split.discount.getMinorUnits());

        List<String> sameLine = Arrays.asList(
                "广州公共交通",
                "-2.90",
                "自动付款成功",
                "订单金额 ¥ 3.00",
                "抖音支付立减 ¥ 0.10"
        );
        NormalizedTransaction.AmountBreakdown inline = TransactionAmountResolver.resolve(
                sameLine,
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertFalse(inline.conflict);
        assertTrue(inline.hasActualPaid());
        assertEquals(290L, inline.actualPaid.getMinorUnits());
        assertTrue(inline.discount != null);
        assertEquals(10L, inline.discount.getMinorUnits());
    }

    @Test
    public void orderAmountWithoutDiscountStillFallsBackOnlyWhenNoDiscountExists() {
        NormalizedTransaction.AmountBreakdown noDiscount = TransactionAmountResolver.resolve(
                Arrays.asList("支付成功", "订单金额", "¥ 12.00"),
                NormalizedTransaction.Status.SUCCESS,
                NormalizedTransaction.Direction.EXPENSE);
        assertFalse(noDiscount.conflict);
        assertTrue(noDiscount.hasActualPaid());
        assertEquals(1200L, noDiscount.actualPaid.getMinorUnits());

        NormalizedTransaction.AmountBreakdown discountedNoSettlement =
                TransactionAmountResolver.resolve(
                        Arrays.asList("自动付款成功", "订单金额", "¥ 3.00", "抖音支付立减", "¥ 0.10"),
                        NormalizedTransaction.Status.SUCCESS,
                        NormalizedTransaction.Direction.EXPENSE);
        assertFalse(discountedNoSettlement.conflict);
        assertFalse(discountedNoSettlement.hasActualPaid());
    }
}
