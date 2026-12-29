package com.example.budgetapp.savingplan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;

import org.junit.Test;

public class SavingPlanTransferCoordinatorTest {

    @Test
    public void composeTransferNoteMatchesLegacyFormat() {
        assertEquals("存钱计划「旅行」：余额宝 → 银行卡",
                SavingPlanTransferCoordinator.composeTransferNote(" 旅行 ", " 余额宝 ", "银行卡", 1, "  "));
        assertEquals("存钱计划「旅行」：银行卡 → 余额宝（取出）；十月",
                SavingPlanTransferCoordinator.composeTransferNote("旅行", "银行卡", "余额宝", -1, " 十月 "));
    }

    @Test
    public void transferAccountIssueChecksTypeIdentityAndCurrency() {
        assertEquals("该计划未设置有效的转账账户",
                SavingPlanTransferCoordinator.transferAccountIssue(null, new AssetAccount("现金", 0, 0)));

        AssetAccount liability = new AssetAccount("花呗", 0, 1);
        AssetAccount cash = new AssetAccount("现金", 0, 0);
        assertEquals("真实转账仅支持资产或理财账户",
                SavingPlanTransferCoordinator.transferAccountIssue(liability, cash));

        AssetAccount same = new AssetAccount("现金", 0, 0);
        same.id = 3;
        AssetAccount target = new AssetAccount("余额宝", 0, 3);
        target.id = 4;
        assertNull(SavingPlanTransferCoordinator.transferAccountIssue(same, target));

        AssetAccount self = new AssetAccount("现金", 0, 0);
        self.id = 3;
        assertEquals("转出账户和转入账户必须不同",
                SavingPlanTransferCoordinator.transferAccountIssue(same, self));

        AssetAccount usd = new AssetAccount("美元账户", 0, 0);
        usd.id = 5;
        usd.currencySymbol = "$";
        assertEquals("两个账户的币种不同",
                SavingPlanTransferCoordinator.transferAccountIssue(target, usd));
    }

    @Test
    public void validateConfirmPreservesLegacyMessages() {
        assertEquals(SavingPlanTransferCoordinator.ERROR_INVALID_AMOUNT,
                SavingPlanTransferCoordinator.validateConfirm(1, 0L, true, 0, false, 1000L, false, null));
        assertEquals(SavingPlanTransferCoordinator.ERROR_NO_PENDING_PERIOD,
                SavingPlanTransferCoordinator.validateConfirm(1, 100L, false, 0, false, 0L, false, null));
        assertEquals(SavingPlanTransferCoordinator.ERROR_WITHDRAW_EXCEEDS_SAVED,
                SavingPlanTransferCoordinator.validateConfirm(-1, 2000L, false, 0, false, 1000L, false, null));
        assertEquals("两个账户的币种不同",
                SavingPlanTransferCoordinator.validateConfirm(1, 100L, true, 0, false, 0L, true, "两个账户的币种不同"));
        assertNull(SavingPlanTransferCoordinator.validateConfirm(1, 100L, false, 2, true, 0L, true, null));
        assertNull(SavingPlanTransferCoordinator.validateConfirm(-1, 100L, false, 0, false, 100L, false, null));
    }

    @Test
    public void prepareConfirmBuildsPeriodIndexedRequest() {
        SavingPlanTransferCoordinator.Validation fixedDeposit =
                SavingPlanTransferCoordinator.prepareConfirm(7, 1, 500L, false, 2, true,
                        1000L, true, 123456L, 9L, " 备注 ", null);
        assertTrue(fixedDeposit.isValid());
        assertEquals(7, fixedDeposit.request.planId);
        assertEquals(2, fixedDeposit.request.periodIndex);
        assertEquals(500L, fixedDeposit.request.amountCents);
        assertEquals(1, fixedDeposit.request.direction);
        assertEquals(123456L, fixedDeposit.request.occurredAt);
        assertTrue(fixedDeposit.request.useTransfer);
        assertEquals(9L, fixedDeposit.request.ledgerId);
        assertEquals("备注", fixedDeposit.request.note);

        SavingPlanTransferCoordinator.Validation flexibleWithdraw =
                SavingPlanTransferCoordinator.prepareConfirm(7, -1, 300L, true, 5, false,
                        1000L, false, 123456L, 9L, "", null);
        assertTrue(flexibleWithdraw.isValid());
        assertEquals(0, flexibleWithdraw.request.periodIndex);

        SavingPlanTransferCoordinator.Validation invalid =
                SavingPlanTransferCoordinator.prepareConfirm(7, -1, 3000L, true, 0, false,
                        1000L, false, 123456L, 9L, "", null);
        assertFalse(invalid.isValid());
        assertEquals(SavingPlanTransferCoordinator.ERROR_WITHDRAW_EXCEEDS_SAVED, invalid.error);
        assertNull(invalid.request);
    }
}
