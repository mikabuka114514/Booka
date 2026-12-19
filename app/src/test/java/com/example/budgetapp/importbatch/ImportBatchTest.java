package com.example.budgetapp.importbatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.List;

public class ImportBatchTest {

    @Test
    public void sha256HexMatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                ImportBatchFingerprint.sha256Hex("abc"));
        assertEquals(64, ImportBatchFingerprint.sha256Hex("").length());
    }

    @Test
    public void fingerprintIsStableForIdenticalTransactions() {
        Transaction a = sample();
        Transaction b = sample();
        assertEquals(ImportBatchFingerprint.transactionFingerprint(a),
                ImportBatchFingerprint.transactionFingerprint(b));
        assertEquals(64, ImportBatchFingerprint.transactionFingerprint(a).length());
    }

    @Test
    public void fingerprintChangesWhenUserEditsTransaction() {
        String base = ImportBatchFingerprint.transactionFingerprint(sample());

        Transaction amountEdited = sample();
        amountEdited.amount = 99.0;
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(amountEdited));

        Transaction remarkEdited = sample();
        remarkEdited.remark = "改了备注";
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(remarkEdited));

        Transaction assetEdited = sample();
        assetEdited.assetId = 9;
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(assetEdited));

        Transaction categoryEdited = sample();
        categoryEdited.category = "交通";
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(categoryEdited));

        Transaction reimbursed = sample();
        reimbursed.reimburseStatus = Transaction.REIMBURSE_PENDING;
        reimbursed.reimbursedAmount = 5.0;
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(reimbursed));

        Transaction tagsEdited = sample();
        tagsEdited.tags = "旅行";
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(tagsEdited));

        Transaction statsExcluded = sample();
        statsExcluded.excludeFromStats = true;
        assertNotEquals(base, ImportBatchFingerprint.transactionFingerprint(statsExcluded));
    }

    @Test
    public void nullTransactionFingerprintIsEmpty() {
        assertEquals("", ImportBatchFingerprint.transactionFingerprint(null));
    }

    private Transaction sample() {
        Transaction t = new Transaction();
        t.id = 7;
        t.date = 1796000000000L;
        t.type = 0;
        t.category = "餐饮";
        t.amount = 12.5;
        t.note = "12-01 08:30 早餐";
        t.remark = "公司楼下";
        t.assetId = 2;
        t.currencySymbol = "¥";
        t.subCategory = "早餐";
        t.tags = "通勤,早餐";
        t.isSettled = true;
        t.ledgerId = 1L;
        return t;
    }

}
