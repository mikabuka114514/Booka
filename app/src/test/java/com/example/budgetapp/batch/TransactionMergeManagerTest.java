package com.example.budgetapp.batch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class TransactionMergeManagerTest {

    private static Transaction tx(int id, long date, double amount, String note) {
        Transaction tx = new Transaction(date, 0, "餐饮", amount, note, "");
        tx.id = id;
        tx.ledgerId = 1;
        tx.assetId = 2;
        tx.currencySymbol = "¥";
        tx.isSettled = true;
        tx.category = "餐饮";
        tx.subCategory = "午餐";
        return tx;
    }

    @Test
    public void mergeFieldsSumsAmountAndUnionsTagsAndRemarks() {
        Transaction first = tx(1, 1_000L, 12.5, "店A");
        first.category = "餐饮";
        first.subCategory = "早餐";
        first.tags = "工作日, 同事";
        first.remark = "第一笔";
        first.photoPath = "p1.jpg";

        Transaction second = tx(2, 2_000L, 20.0, "店B");
        second.category = "交通";
        second.subCategory = "地铁";
        second.tags = "同事,出差";
        second.remark = "第二笔";
        second.excludeFromStats = false;
        second.payerLabel = "家庭";

        Transaction merged = TransactionMergeManager.mergeFields(Arrays.asList(first, second));

        assertEquals(32.5, merged.amount, 0.0001);
        assertEquals(2_000L, merged.date);
        assertEquals("交通", merged.category);
        assertEquals("地铁", merged.subCategory);
        assertEquals("店B", merged.note);
        assertEquals("工作日,同事,出差", merged.tags);
        assertEquals("第一笔 / 第二笔", merged.remark);
        assertEquals("p1.jpg", merged.photoPath);
        assertEquals("家庭", merged.payerLabel);
        assertTrue(merged.isSettled);
        assertEquals(Transaction.REIMBURSE_NONE, merged.reimburseStatus);
    }

    @Test
    public void equalDatePicksHigherIdAsLatest() {
        Transaction first = tx(10, 5_000L, 10.0, "旧");
        first.category = "餐饮";
        Transaction second = tx(11, 5_000L, 5.0, "新");
        second.category = "购物";
        Transaction merged = TransactionMergeManager.mergeFields(Arrays.asList(first, second));
        assertEquals("购物", merged.category);
        assertEquals("新", merged.note);
        assertEquals(15.0, merged.amount, 0.0001);
    }

    @Test
    public void sameAccountAndTypePassCommonValidation() {
        Transaction first = tx(1, 1_000L, 10.0, "A");
        Transaction second = tx(2, 2_000L, 20.0, "B");
        assertNull(TransactionMergeManager.validateCommonFields(first, Arrays.asList(first, second)));
    }

    @Test
    public void mixedTypeLedgerAccountCurrencyOrFlagsAreRejected() {
        Transaction base = tx(1, 1_000L, 10.0, "A");

        Transaction typeMismatch = tx(2, 2_000L, 20.0, "B");
        typeMismatch.type = 1;
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, typeMismatch)));

        Transaction ledgerMismatch = tx(2, 2_000L, 20.0, "B");
        ledgerMismatch.ledgerId = 9;
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, ledgerMismatch)));

        Transaction assetMismatch = tx(2, 2_000L, 20.0, "B");
        assetMismatch.assetId = 3;
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, assetMismatch)));

        Transaction currencyMismatch = tx(2, 2_000L, 20.0, "B");
        currencyMismatch.currencySymbol = "$";
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, currencyMismatch)));

        Transaction statsMismatch = tx(2, 2_000L, 20.0, "B");
        statsMismatch.excludeFromStats = true;
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, statsMismatch)));

        Transaction budgetMismatch = tx(2, 2_000L, 20.0, "B");
        budgetMismatch.excludeFromBudget = true;
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, budgetMismatch)));

        Transaction targetObject = tx(2, 2_000L, 20.0, "B");
        targetObject.targetObject = "借出对象";
        assertNotNull(TransactionMergeManager.validateCommonFields(base, Arrays.asList(base, targetObject)));
    }

    @Test
    public void transferTypeIsRejected() {
        Transaction first = tx(1, 1_000L, 10.0, "A");
        Transaction transfer = tx(2, 2_000L, 10.0, "B");
        transfer.type = 2;
        List<Transaction> list = Arrays.asList(first, transfer);
        assertNotNull(TransactionMergeManager.validateCommonFields(first, list));
    }

    @Test
    public void foreignCurrencyIsRejectedEvenWhenAllSame() {
        Transaction first = tx(1, 1_000L, 10.0, "A");
        first.currencySymbol = "$";
        Transaction second = tx(2, 2_000L, 20.0, "B");
        second.currencySymbol = "$";
        assertNotNull(TransactionMergeManager.validateCommonFields(first, Arrays.asList(first, second)));
    }
}
