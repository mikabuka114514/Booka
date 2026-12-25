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
public class AppDatabaseMigration45To46Test {

    private static final String TEST_DB = "migration-45-46-test";

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            AppDatabase.class,
            java.util.Collections.emptyList(),
            new FrameworkSQLiteOpenHelperFactory());

    private static ContentValues minimalAssetValues(String name, double amount, int type) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("amount", amount);
        v.put("type", type);
        v.put("updateTime", 1700000000000L);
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
        return v;
    }

    @Test
    public void migrate45To46_preservesAssetsAndAddsDefaultCardFaceColumn() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 45);

        ContentValues asset = minimalAssetValues("中信储蓄卡", 456.78, 0);
        asset.put("colorType", 3);
        asset.put("customColorHex", "#1E88E5");
        long assetId = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT, asset);
        assertTrue(assetId > 0);

        ContentValues second = minimalAssetValues("花呗", 88.0, 1);
        long assetId2 = db.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT, second);
        assertTrue(assetId2 > 0);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(
                TEST_DB, 46, true, AppDatabase.MIGRATION_45_46);

        try (Cursor c = migrated.query(
                "SELECT name, amount, colorType, customColorHex, cardFace FROM asset_accounts WHERE id = ?",
                new Object[]{assetId})) {
            assertTrue(c.moveToFirst());
            assertEquals("中信储蓄卡", c.getString(0));
            assertEquals(456.78, c.getDouble(1), 0.0001);
            assertEquals(3, c.getInt(2));
            assertEquals("#1E88E5", c.getString(3));
            assertEquals("", c.getString(4));
        }

        // 迁移后可以写入卡面标识
        migrated.execSQL("UPDATE asset_accounts SET cardFace = ? WHERE id = ?",
                new Object[]{"catalog:provided:citic:sky:credit", assetId});
        try (Cursor c = migrated.query(
                "SELECT cardFace FROM asset_accounts WHERE id = ?", new Object[]{assetId})) {
            assertTrue(c.moveToFirst());
            assertEquals("catalog:provided:citic:sky:credit", c.getString(0));
        }

        // 旧代码路径插入不显式提供 cardFace 时走 SQLite 默认值 ''
        long newId = migrated.insert("asset_accounts", SQLiteDatabase.CONFLICT_ABORT,
                minimalAssetValues("新账户", 1.0, 0));
        assertTrue(newId > 0);
        try (Cursor c = migrated.query(
                "SELECT cardFace FROM asset_accounts WHERE id = ?", new Object[]{newId})) {
            assertTrue(c.moveToFirst());
            assertEquals("", c.getString(0));
        }

        migrated.close();
    }
}
