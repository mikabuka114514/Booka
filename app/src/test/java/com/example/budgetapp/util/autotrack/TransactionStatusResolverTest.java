package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TransactionStatusResolverTest {

    @Test
    public void paymentConfirmationAndPasswordPagesArePendingNotSuccess() {
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("多多钱包密码", "确认支付", "人民币1.13元"));
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("请输入支付密码", "¥20.00"));
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("待付款", "实付金额 ¥12.00"));
    }

    @Test
    public void bankNotificationPaidStatusIsTerminalSuccess() {
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("您尾号4085的储蓄卡已付款12.00元"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("已扣款 12.00 元"));
    }

    @Test
    public void terminalSuccessIsRecognized() {
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("支付成功", "￥1.13"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("交易成功", "实付 1.13元"));
    }

    @Test
    public void failureOverridesSuccessText() {
        assertEquals(NormalizedTransaction.Status.FAILED,
                TransactionStatusResolver.resolve("支付成功", "交易关闭"));
    }

    @Test
    public void refundSuccessAndPendingRemainDistinct() {
        assertEquals(NormalizedTransaction.Status.REFUND_SUCCESS,
                TransactionStatusResolver.resolve("退款成功", "¥8.00"));
        assertEquals(NormalizedTransaction.Status.REFUND_PENDING,
                TransactionStatusResolver.resolve("退款处理中", "¥8.00"));
    }

    @Test
    public void terminalSuccessOverridesOtherParticipantsPendingPayment() {
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve(
                        "你已支付 ¥30.00",
                        "其他成员待支付 ¥30.00"));
    }

    @Test
    public void settledDepositOverridesStaleProcessingText() {
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve(
                        "银行处理中",
                        "银行告知已到账",
                        "提现成功"));
    }


    @Test
    public void successfulWithdrawalsTransfersTopUpsAndRepaymentsAreTerminal() {
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("提现成功", "¥100.00"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("转账成功", "¥30.00"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("转出成功", "¥30.00"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("充值成功", "¥50.00"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("还款成功", "¥200.00"));
        assertEquals(NormalizedTransaction.Status.SUCCESS,
                TransactionStatusResolver.resolve("资金划转成功", "¥200.00"));
    }

    @Test
    public void missingStatusStaysUnknown() {
        assertEquals(NormalizedTransaction.Status.UNKNOWN,
                TransactionStatusResolver.resolve("订单编号 123", "实付金额 ¥88.00"));
    }

    @Test
    public void passwordAndStandalonePrePaymentVetoSuccessAndEnumsAreReachable() {
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("请输入支付密码", "已支付 ¥20.00"));
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("待付款", "历史支付成功 ¥20.00"));
        assertEquals(NormalizedTransaction.Status.CANCELLED,
                TransactionStatusResolver.resolve("订单已取消", "¥20.00"));
        assertEquals(NormalizedTransaction.Status.PROCESSING,
                TransactionStatusResolver.resolve("银行处理中", "¥20.00"));
    }
}
