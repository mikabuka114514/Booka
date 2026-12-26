package com.example.budgetapp.database;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import java.util.HashSet;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class AppDatabaseMigration48To49Test {

    private static final String TEST_DB = "migration-48-49-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    @Test
    public void migrate48To49_dropsOnlyRedundantIndexesAndKeepsAllRowsIntact() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 48);
        ContentValues v = new ContentValues();
        v.put("date", 1735000000000L);
        v.put("type", 1);
        v.put("category", "红包");
        v.put("amount", 0.02);
        v.put("note", "闲鱼惊喜红包");
        v.put("assetId", 3);
        v.put("currencySymbol", "¥");
        v.put("ledgerId", 1);
        long rowId = db.insert("transactions", SQLiteDatabase.CONFLICT_ABORT, v);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 49, true, AppDatabase.MIGRATION_48_49);

        try (Cursor c = migrated.query("SELECT amount, type, note, ledgerId FROM transactions WHERE id = ?",
                new Object[]{rowId})) {
            assertTrue(c.moveToFirst());
            assertEquals(0.02, c.getDouble(0), 0.0001);
            assertEquals(1, c.getInt(1));
            assertEquals("闲鱼惊喜红包", c.getString(2));
            assertEquals(1, c.getInt(3));
        }

        Set<String> indexes = new HashSet<>();
        try (Cursor c = migrated.query("PRAGMA index_list('transactions')")) {
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (!name.startsWith("sqlite_autoindex")) indexes.add(name);
            }
        }
        assertEquals(9, indexes.size());
        assertFalse(indexes.contains("index_transactions_ledgerId"));
        assertFalse(indexes.contains("index_transactions_isSettled"));
        assertFalse(indexes.contains("index_transactions_type"));
        assertTrue(indexes.contains("index_transactions_date"));
        assertTrue(indexes.contains("index_transactions_isSettled_date"));
        assertTrue(indexes.contains("index_transactions_isSettled_type_date"));
        assertTrue(indexes.contains("index_transactions_ledgerId_date"));
    }
}
