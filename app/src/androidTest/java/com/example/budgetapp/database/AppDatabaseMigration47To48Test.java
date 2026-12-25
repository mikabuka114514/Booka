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
public class AppDatabaseMigration47To48Test {

    private static final String TEST_DB = "migration-47-48-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    private static ContentValues legacyTx(double amount, int type, int assetId, String note) {
        ContentValues v = new ContentValues();
        v.put("date", 1735000000000L);
        v.put("type", type);
        v.put("category", type == 2 ? "资产互转" : "餐饮");
        v.put("amount", amount);
        v.put("note", note);
        v.put("assetId", assetId);
        v.put("currencySymbol", "¥");
        return v;
    }

    @Test
    public void migrate47To48_keepsLegacyBalancesAndRowsUnappliedAndDefaultsSafe() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 47);
        long legacyTransferId = db.insert("transactions", SQLiteDatabase.CONFLICT_ABORT,
                legacyTx(300.0, 2, 11, "旧版转账记录"));
        long expenseId = db.insert("transactions", SQLiteDatabase.CONFLICT_ABORT,
                legacyTx(45.5, 0, 11, "午餐"));
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 48, true, AppDatabase.MIGRATION_47_48);

        // 存量转账不猜测是否已入账：保持 0/false，删除时不会误改当前账户余额
        try (Cursor c = migrated.query(
                "SELECT amount, note, targetAssetId, targetAmount, transferBalanceApplied FROM transactions WHERE id = ?",
                new Object[]{legacyTransferId})) {
            assertTrue(c.moveToFirst());
            assertEquals(300.0, c.getDouble(0), 0.0001);
            assertEquals("旧版转账记录", c.getString(1));
            assertEquals(0, c.getInt(2));
            assertEquals(0.0, c.getDouble(3), 0.0001);
            assertEquals(0, c.getInt(4));
        }
        try (Cursor c = migrated.query(
                "SELECT amount, transferBalanceApplied FROM transactions WHERE id = ?",
                new Object[]{expenseId})) {
            assertTrue(c.moveToFirst());
            assertEquals(45.5, c.getDouble(0), 0.0001);
            assertEquals(0, c.getInt(1));
        }

        // 迁移后显式写入新转账字段可正常读写
        ContentValues fresh = legacyTx(90.0, 2, 11, "新版真实转账");
        fresh.put("targetAssetId", 22);
        fresh.put("targetAmount", 100.0);
        fresh.put("transferBalanceApplied", 1);
        long freshId = migrated.insert("transactions", SQLiteDatabase.CONFLICT_ABORT, fresh);
        assertTrue(freshId > 0);

        try (Cursor c = migrated.query(
                "SELECT targetAssetId, targetAmount, transferBalanceApplied FROM transactions WHERE id = ?",
                new Object[]{freshId})) {
            assertTrue(c.moveToFirst());
            assertEquals(22, c.getInt(0));
            assertEquals(100.0, c.getDouble(1), 0.0001);
            assertEquals(1, c.getInt(2));
        }

        migrated.close();
    }
}
