package com.example.budgetapp.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.room.testing.MigrationTestHelper;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

@RunWith(AndroidJUnit4.class)
public class AppDatabaseMigration44To45Test {

    private static final String TEST_DB = "migration-44-45-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    @Test
    public void migrate44To45_preservesExistingDataAndCreatesFingerprintTable() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 44);

        ContentValues existingTx = new ContentValues();
        existingTx.put("date", 1700000000000L);
        existingTx.put("type", 0);
        existingTx.put("category", "餐饮");
        existingTx.put("amount", 12.5);
        existingTx.put("note", "测试商户");
        existingTx.put("remark", "迁移前记录");
        existingTx.put("assetId", 0);
        existingTx.put("currencySymbol", "¥");
        existingTx.put("photoPath", "");
        existingTx.put("subCategory", "午餐");
        existingTx.put("targetObject", "");
        existingTx.put("location", "");
        existingTx.put("payerLabel", "");
        existingTx.put("excludeFromBudget", 0);
        existingTx.put("excludeFromStats", 0);
        existingTx.put("isSettled", 1);
        existingTx.put("recurringRuleId", 0L);
        existingTx.put("scheduledExecuteTime", 0L);
        existingTx.put("ledgerId", 1L);
        existingTx.put("reimburseStatus", 0);
        existingTx.put("reimbursedAmount", 0.0);
        existingTx.put("reimburseTime", 0L);
        existingTx.put("reimburseAssetId", 0);
        existingTx.put("amortizeMonths", 0);
        existingTx.put("tags", "");
        long txId = db.insert("transactions", SQLiteDatabase.CONFLICT_ABORT, existingTx);
        assertTrue(txId > 0);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 45, true, AppDatabase.MIGRATION_44_45);

        try (Cursor c = migrated.query(
                "SELECT amount, note FROM transactions WHERE id = ?", new Object[]{txId})) {
            assertTrue(c.moveToFirst());
            assertEquals(12.5, c.getDouble(0), 0.0001);
            assertEquals("测试商户", c.getString(1));
        }

        ContentValues fp = new ContentValues();
        fp.put("fingerprintKey", "order:202612230001");
        fp.put("kind", 1);
        fp.put("recordedAtMillis", 1700000001000L);
        fp.put("recordedElapsedMillis", 12345L);
        fp.put("orderId", "202612230001");
        fp.put("counterparty", "测试商户");
        fp.put("transactionId", txId);
        migrated.insert("auto_track_fingerprints", SQLiteDatabase.CONFLICT_ABORT, fp);

        try (Cursor c = migrated.query(
                "SELECT orderId, transactionId FROM auto_track_fingerprints WHERE fingerprintKey = ?",
                new Object[]{"order:202612230001"})) {
            assertTrue(c.moveToFirst());
            assertEquals("202612230001", c.getString(0));
            assertEquals(txId, c.getLong(1));
        }

        migrated.close();
    }
}
