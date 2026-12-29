package com.example.budgetapp.validation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

public class OpenItemValidationPolicyTest {

    @Test
    public void transferTransactionCannotBeConvertedToIncomeOrExpense() {
        Transaction existing = new Transaction();
        existing.type = 2;

        assertEquals(OpenItemValidationPolicy.ERROR_TRANSFER_CONVERT,
                OpenItemValidationPolicy.validateConvertibleFromTransaction(existing, 0));
        assertNull(OpenItemValidationPolicy.validateConvertibleFromTransaction(null, 0));
        Transaction normal = new Transaction();
        normal.type = 0;
        assertNull(OpenItemValidationPolicy.validateConvertibleFromTransaction(normal, 1));
    }

    @Test
    public void draftValidationFollowsExpectedOrder() {
        assertNull(OpenItemValidationPolicy.validateDraftForSave(0, 12.5, "餐饮", "", "", false));
        assertEquals(OpenItemValidationPolicy.ERROR_INVALID_AMOUNT,
                OpenItemValidationPolicy.validateDraftForSave(0, null, "餐饮", "", "", false));
        assertEquals(OpenItemValidationPolicy.ERROR_INVALID_AMOUNT,
                OpenItemValidationPolicy.validateDraftForSave(0, 0.0, "餐饮", "", "", false));
        assertEquals(OpenItemValidationPolicy.ERROR_UNSUPPORTED_TYPE,
                OpenItemValidationPolicy.validateDraftForSave(2, 10.0, "餐饮", "", "", false));
        assertEquals(OpenItemValidationPolicy.ERROR_CUSTOM_CATEGORY,
                OpenItemValidationPolicy.validateDraftForSave(0, 10.0, "自定义", "   ", "", false));
        assertEquals(OpenItemValidationPolicy.ERROR_TARGET_OBJECT,
                OpenItemValidationPolicy.validateDraftForSave(3, 10.0, "借入", "", " ", false));
        assertEquals(OpenItemValidationPolicy.ERROR_AA_LEDGER,
                OpenItemValidationPolicy.validateDraftForSave(1, 10.0, "工资", "", "", true));
    }

    @Test
    public void customCategoryAndDebtDraftAreAllowedWhenComplete() {
        assertNull(OpenItemValidationPolicy.validateDraftForSave(0, 10.0, "自定义", "咖啡", "", false));
        assertNull(OpenItemValidationPolicy.validateDraftForSave(4, 10.0, "借出", "", "张三", false));
        assertNull(OpenItemValidationPolicy.validateDraftForSave(0, 10.0, "餐饮", "", "", true));
    }

    @Test
    public void settlementValidationChecksAssetBeforeAmount() {
        assertEquals(OpenItemValidationPolicy.ERROR_NO_SETTLEMENT_ASSET,
                OpenItemValidationPolicy.validateSettlement(false, null));
        assertEquals(OpenItemValidationPolicy.ERROR_INVALID_AMOUNT,
                OpenItemValidationPolicy.validateSettlement(true, 0.0));
        assertNull(OpenItemValidationPolicy.validateSettlement(true, 20.0));
    }
}
