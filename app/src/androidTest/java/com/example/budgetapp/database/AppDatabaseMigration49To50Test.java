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
public class AppDatabaseMigration49To50Test {

    private static final String TEST_DB = "migration-49-50-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    @Test
    public void migrate49To50_createsInvestmentTradesTableAndKeepsDataIntact() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 49);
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
                TEST_DB, 50, true, AppDatabase.MIGRATION_49_50);

        try (Cursor c = migrated.query(
                "SELECT amount, category, note FROM transactions WHERE id = ?", new Object[]{rowId})) {
            assertTrue(c.moveToFirst());
            assertEquals(12.5, c.getDouble(0), 0.0001);
            assertEquals("餐饮", c.getString(1));
            assertEquals("午饭", c.getString(2));
        }

        try (Cursor c = migrated.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name='investment_trades'")) {
            assertTrue(c.moveToFirst());
        }
        try (Cursor c = migrated.query(
                "SELECT name FROM sqlite_master WHERE type='index' "
                        + "AND name='index_investment_trades_accountId_tradeTime'")) {
            assertTrue(c.moveToFirst());
        }

        ContentValues trade = new ContentValues();
        trade.put("accountId", 1);
        trade.put("tradeTime", 1735000000000L);
        trade.put("direction", 1);
        trade.put("quantity", 100.0);
        trade.put("price", 1.5);
        trade.put("amount", 150.0);
        trade.put("fee", 0.5);
        trade.put("realizedPnl", 0.0);
        trade.put("note", "买入");
        trade.put("currencySymbol", "¥");
        trade.put("createdAt", 1735000000000L);
        long tradeId = migrated.insert("investment_trades", SQLiteDatabase.CONFLICT_ABORT, trade);
        assertTrue(tradeId > 0);
        migrated.close();
    }
}
