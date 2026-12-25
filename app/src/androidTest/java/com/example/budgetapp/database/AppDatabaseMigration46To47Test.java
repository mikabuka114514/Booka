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
public class AppDatabaseMigration46To47Test {

    private static final String TEST_DB = "migration-46-47-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    private static ContentValues assetValues(String name, double amount, int type, long updateTime) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("amount", amount);
        v.put("type", type);
        v.put("updateTime", updateTime);
        v.put("currencySymbol", "¥");
        v.put("isIncludedInTotal", 1);
        v.put("colorType", 0);
        v.put("customColorHex", "");
        v.put("svgIcon", "");
        v.put("assetCategory", "");
        v.put("isFixedTerm", 0);
        v.put("durationMonths", 0);
        v.put("interestRate", 0.0);
        v.put("expectedReturn", 0.0);
        v.put("depositDate", 0L);
        v.put("isCompoundInterest", 0);
        v.put("totalInstallments", 0);
        v.put("installmentAmount", 0.0);
        v.put("paidInstallments", "[]");
        v.put("noteText", "");
        v.put("photoPaths", "[]");
        v.put("creditLimit", 0.0);
        v.put("billingDay", 0);
        v.put("repaymentDayType", 0);
        v.put("repaymentDayValue", 0);
        v.put("repaymentHighlightColor", "");
        v.put("investmentHoldingJson", "");
        v.put("cardFace", "");
        return v;
    }

    private static int sortOrderOf(SupportSQLiteDatabase db, long id) {
        try (Cursor c = db.query("SELECT sortOrder FROM asset_accounts WHERE id = ?", new Object[]{id})) {
            assertTrue(c.moveToFirst());
            return c.getInt(0);
        }
    }

    @Test
    public void migrate46To47_backfillsSortOrderFollowingLegacyDisplayOrder() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 46);

        long insuranceId = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                assetValues("理财", 5000.0, 3, 5000L));
        long walletId = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                assetValues("零钱", 100.0, 0, 1000L));
        long bankId = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                assetValues("储蓄卡", 2000.0, 0, 3000L));
        long creditId = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                assetValues("信用卡", 800.0, 1, 2000L));
        long installmentId = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                assetValues("分期", 600.0, 4, 9000L));
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 47, true, AppDatabase.MIGRATION_46_47);

        // 旧版「我的资产」页签先展示资产（type=0，按更新时间倒序）再展示理财（type=3）；
        // 「我的负债」按更新时间倒序展示 type=1/4。迁移把这一顺序固化为 sortOrder。
        assertEquals(0, sortOrderOf(migrated, bankId));
        assertEquals(1, sortOrderOf(migrated, walletId));
        assertEquals(2, sortOrderOf(migrated, insuranceId));
        assertEquals(3, sortOrderOf(migrated, installmentId));
        assertEquals(4, sortOrderOf(migrated, creditId));

        try (Cursor c = migrated.query(
                "SELECT name, amount, cardFace FROM asset_accounts WHERE id = ?", new Object[]{bankId})) {
            assertTrue(c.moveToFirst());
            assertEquals("储蓄卡", c.getString(0));
            assertEquals(2000.0, c.getDouble(1), 0.0001);
            assertEquals("", c.getString(2));
        }

        // 旧代码路径插入不显式提供 sortOrder 时走 SQLite 默认值 0
        long newId = migrated.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                assetValues("新账户", 1.0, 0, 10000L));
        assertTrue(newId > 0);
        assertEquals(0, sortOrderOf(migrated, newId));

        migrated.close();
    }
}