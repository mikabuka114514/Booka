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
public class AppDatabaseMigration50To51Test {

    private static final String TEST_DB = "migration-50-51-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    @Test
    public void migrate50To51_addsOriginalAmountAndReconciledWithZeroDefaults() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 50);
        ContentValues v = new ContentValues();
        v.put("date", 1735000000000L);
        v.put("type", 0);
        v.put("category", "餐饮");
        v.put("amount", 12.5);
        v.put("note", "午饭");
        v.put("assetId", 1);
        v.put("currencySymbol", "¥");
        v.put("ledgerId", 1);
        long rowId = db.insert("transactions", SQLiteDatabase.CONFLICT_ABORT, v);
        assertTrue(rowId > 0);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 51, true, AppDatabase.MIGRATION_50_51);

        // 旧数据必须保留，新列默认值：originalAmount=0（无优惠）、reconciled=0（未核对）
        try (Cursor c = migrated.query(
                "SELECT amount, note, originalAmount, reconciled FROM transactions WHERE id = ?",
                new Object[]{rowId})) {
            assertTrue(c.moveToFirst());
            assertEquals(12.5, c.getDouble(0), 0.0001);
            assertEquals("午饭", c.getString(1));
            assertEquals(0.0, c.getDouble(2), 0.0001);
            assertEquals(0, c.getInt(3));
        }

        ContentValues update = new ContentValues();
        update.put("originalAmount", 15.0);
        update.put("reconciled", 1);
        assertEquals(1, migrated.update("transactions", SQLiteDatabase.CONFLICT_ABORT, update,
                "id = ?", new Object[]{rowId}));
        try (Cursor c = migrated.query(
                "SELECT originalAmount, reconciled FROM transactions WHERE id = ?", new Object[]{rowId})) {
            assertTrue(c.moveToFirst());
            assertEquals(15.0, c.getDouble(0), 0.0001);
            assertEquals(1, c.getInt(1));
        }
        migrated.close();
    }
}
