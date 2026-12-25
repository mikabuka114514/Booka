package com.example.budgetapp.transfer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TransferBalanceRulesTest {

    private static final double EPS = 1e-9;

    @Test
    public void linkValidationRejectsSelfMissingOrNonPositiveAmount() {
        assertTrue(TransferBalanceRules.isValidTransferLink(1, 2, 10.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(1, 1, 10.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(0, 2, 10.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(1, 0, 10.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(-3, 2, 10.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(1, 2, 0.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(1, 2, -5.0));
        assertFalse(TransferBalanceRules.isValidTransferLink(1, 2, Double.NaN));
        assertFalse(TransferBalanceRules.isValidTransferLink(1, 2, Double.POSITIVE_INFINITY));
    }

    @Test
    public void normalAccountTransferApplyAndRevertAreExactInverses() {
        double out = 100.0 - 10.0; // 账单 100 优惠 10 后实扣 90
        double in = 100.0;
        double fromStart = 1000.0;
        double toStart = 200.0;

        double fromAfter = fromStart + TransferBalanceRules.sourceApplyDelta(0, out);
        double toAfter = toStart + TransferBalanceRules.targetApplyDelta(0, in, out);
        assertEquals(910.0, fromAfter, EPS);
        assertEquals(300.0, toAfter, EPS);

        assertEquals(fromStart, fromAfter + TransferBalanceRules.sourceRevertDelta(0, out), EPS);
        assertEquals(toStart, toAfter + TransferBalanceRules.targetRevertDelta(0, in, out), EPS);
    }

    @Test
    public void multiCurrencyUsesTargetInAmountSeparatelyFromSourceOut() {
        double sourceOut = 720.0; // 人民币扣款 720
        double targetIn = 100.0;  // 美元入账 100
        assertEquals(-720.0, TransferBalanceRules.sourceApplyDelta(0, sourceOut), EPS);
        assertEquals(100.0, TransferBalanceRules.targetApplyDelta(0, targetIn, sourceOut), EPS);
        assertEquals(720.0, TransferBalanceRules.sourceRevertDelta(0, sourceOut), EPS);
        assertEquals(-100.0, TransferBalanceRules.targetRevertDelta(0, targetIn, sourceOut), EPS);
    }

    @Test
    public void liabilityAccountsInvertSignAndNeverClampBelowZero() {
        // 信用卡还款：负债账户作为转入方，余额口径 amount（欠款为正数时）扣减；超额还款也不截断到 0，保证撤回精确可逆
        double out = 100.0; // 借记卡还信用卡 100
        double liabilityApply = TransferBalanceRules.targetApplyDelta(1, 100.0, out);
        assertEquals(-100.0, liabilityApply, EPS);

        // 若原负债只有 80，还款 100 后负债变为 -20（不 clamp），撤回必须回到 80
        double liabilityStart = 80.0;
        double liabilityAfter = liabilityStart + liabilityApply;
        assertEquals(-20.0, liabilityAfter, EPS);
        assertEquals(liabilityStart, liabilityAfter + TransferBalanceRules.targetRevertDelta(1, 100.0, out), EPS);

        // 负债账户主动转出（如信用账户转出）负债增加
        assertEquals(50.0, TransferBalanceRules.sourceApplyDelta(1, 50.0), EPS);
        assertEquals(-50.0, TransferBalanceRules.sourceRevertDelta(1, 50.0), EPS);
        // type=2 借出/其他账户转出按余额减少处理
        assertEquals(-30.0, TransferBalanceRules.sourceApplyDelta(2, 30.0), EPS);
    }

    @Test
    public void targetAmountFallsBackToSourceAmountWhenNonPositiveOrInvalid() {
        assertEquals(50.0, TransferBalanceRules.resolveTargetInAmount(0.0, 50.0), EPS);
        assertEquals(50.0, TransferBalanceRules.resolveTargetInAmount(-1.0, 50.0), EPS);
        assertEquals(50.0, TransferBalanceRules.resolveTargetInAmount(Double.NaN, 50.0), EPS);
        assertEquals(12.5, TransferBalanceRules.resolveTargetInAmount(12.5, 50.0), EPS);
        assertEquals(0.0, TransferBalanceRules.resolveTargetInAmount(0.0, 0.0), EPS);
        assertEquals(0.0, TransferBalanceRules.cleanZero(1e-14), EPS);
        assertEquals(0.0, TransferBalanceRules.cleanZero(-1e-14), EPS);
    }
}
