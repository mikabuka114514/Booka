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
public class AppDatabaseMigration51To52Test {

    private static final String TEST_DB = "migration-51-52-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    @Test
    public void migrate51To52_addsBootCountWithLegacySentinelDefault() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 51);
        ContentValues v = new ContentValues();
        v.put("fingerprintKey", "fp-legacy-1");
        v.put("kind", 1);
        v.put("recordedAtMillis", 1735000000000L);
        v.put("recordedElapsedMillis", 100000L);
        v.put("orderId", "order-1");
        v.put("counterparty", "测试商户");
        v.put("transactionId", 42);
        long rowId = db.insert("auto_track_fingerprints", SQLiteDatabase.CONFLICT_ABORT, v);
        assertTrue(rowId > 0);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 52, true, AppDatabase.MIGRATION_51_52);

        // 历史指纹行默认 bootCount=-1（比较时回退墙钟），其余字段原样保留
        try (Cursor c = migrated.query(
                "SELECT counterparty, transactionId, bootCount FROM auto_track_fingerprints "
                        + "WHERE fingerprintKey = ?", new Object[]{"fp-legacy-1"})) {
            assertTrue(c.moveToFirst());
            assertEquals("测试商户", c.getString(0));
            assertEquals(42, c.getInt(1));
            assertEquals(-1, c.getInt(2));
        }

        ContentValues update = new ContentValues();
        update.put("bootCount", 7);
        assertEquals(1, migrated.update("auto_track_fingerprints", SQLiteDatabase.CONFLICT_ABORT,
                update, "fingerprintKey = ?", new Object[]{"fp-legacy-1"}));
        try (Cursor c = migrated.query(
                "SELECT bootCount FROM auto_track_fingerprints WHERE fingerprintKey = ?",
                new Object[]{"fp-legacy-1"})) {
            assertTrue(c.moveToFirst());
            assertEquals(7, c.getInt(0));
        }
        migrated.close();
    }
}
