package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/**
 * P2-1 索引精简、SQL 轻量化与口径修正的源码/Schema 契约测试（纯 JVM）。
 */
public class P2QueryAndMigrationContractTest {

    private static File locateRepoFile(String relPath) {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && dir != null; i++) {
            File direct = new File(dir, relPath);
            if (direct.exists()) return direct;
            File underApp = new File(new File(dir, "app"), relPath);
            if (underApp.exists()) return underApp;
            File stripAppPrefix = new File(dir, relPath.startsWith("app/") ? relPath.substring(4) : relPath);
            if (stripAppPrefix.exists()) return stripAppPrefix;
            dir = dir.getParentFile();
        }
        throw new AssertionError("Cannot locate " + relPath + " from user.dir=" + System.getProperty("user.dir"));
    }

    private static String readUtf8(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void totalAmountLiveIncludesOnlyIncludedInTotalLedgers() throws Exception {
        String dao = readUtf8(locateRepoFile("app/src/main/java/com/example/budgetapp/database/TransactionDao.java"));
        int idx = dao.indexOf("LiveData<Double> getTotalAmountByTypeLive");
        assertTrue(idx > 0);
        String queryBlock = dao.substring(Math.max(0, idx - 700), idx);
        assertTrue(queryBlock.contains("ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)"));
        assertTrue(queryBlock.contains("excludeFromStats = 0"));
        assertTrue(queryBlock.contains("category != '资产互转'"));
    }

    @Test
    public void noJoinFilterQueryHasNoAssetLeftJoinAndViewModelRoutesByNullAssetName() throws Exception {
        String dao = readUtf8(locateRepoFile("app/src/main/java/com/example/budgetapp/database/TransactionDao.java"));
        int idx = dao.indexOf("getFilteredTransactionsByLedgerNoJoin(");
        assertTrue(idx > 0);
        int qStart = dao.lastIndexOf("@Query(", idx);
        assertTrue(qStart > 0);
        String queryBlock = dao.substring(qStart, idx);
        assertFalse("NoJoin query must not LEFT JOIN asset_accounts (prevents asset-balance-triggered bill reloads)",
                queryBlock.contains("LEFT JOIN asset_accounts"));
        assertTrue(queryBlock.contains("ORDER BY t.date DESC"));

        String vm = readUtf8(locateRepoFile("app/src/main/java/com/example/budgetapp/viewmodel/FinanceViewModel.java"));
        int vmIdx = vm.indexOf("getFilteredTransactions(long start");
        assertTrue(vmIdx > 0);
        String vmBody = vm.substring(vmIdx, vmIdx + 800);
        assertTrue(vmBody.contains("if (assetName == null)"));
        assertTrue(vmBody.contains("getFilteredTransactionsByLedgerNoJoin"));
    }

    @Test
    public void migration48To49OnlyDropsThreeVerifiedRedundantIndexesAndPreservesData() throws Exception {
        String appDb = readUtf8(locateRepoFile("app/src/main/java/com/example/budgetapp/database/AppDatabase.java"));
        // v50 新增理财买卖台账 investment_trades；v51 为账单增加优惠前金额/已核对列；v52 为指纹表增加 bootCount 列（均只加列保留数据）
        assertTrue(appDb.contains("version = 52"));
        assertTrue(appDb.contains("MIGRATION_51_52"));
        int mIdx = appDb.indexOf("MIGRATION_48_49 = new Migration(48, 49)");
        assertTrue(mIdx > 0);
        int endIdx = appDb.indexOf("};", mIdx);
        String mBody = appDb.substring(mIdx, endIdx);
        assertTrue(mBody.contains("DROP INDEX IF EXISTS `index_transactions_ledgerId`"));
        assertTrue(mBody.contains("DROP INDEX IF EXISTS `index_transactions_isSettled`"));
        assertTrue(mBody.contains("DROP INDEX IF EXISTS `index_transactions_type`"));
        assertFalse("Migration must never drop tables", mBody.contains("DROP TABLE"));
        assertFalse("Migration must never delete rows", mBody.contains("DELETE FROM"));
        assertFalse("Migration must never alter table columns", mBody.contains("ALTER TABLE"));
        assertTrue(appDb.contains("MIGRATION_47_48, MIGRATION_48_49"));

        int mIdx50 = appDb.indexOf("MIGRATION_49_50 = new Migration(49, 50)");
        assertTrue(mIdx50 > 0);
        String mBody50 = appDb.substring(mIdx50, appDb.indexOf("};", mIdx50));
        assertTrue(mBody50.contains("CREATE TABLE IF NOT EXISTS `investment_trades`"));
        assertTrue(mBody50.contains("index_investment_trades_accountId_tradeTime"));
        assertFalse("v50 migration must only add a new table", mBody50.contains("DROP TABLE"));
        assertFalse("v50 migration must not delete rows", mBody50.contains("DELETE FROM"));
        assertTrue(appDb.contains("MIGRATION_48_49, MIGRATION_49_50, MIGRATION_50_51"));

        int mIdx51 = appDb.indexOf("MIGRATION_50_51 = new Migration(50, 51)");
        assertTrue(mIdx51 > 0);
        String mBody51 = appDb.substring(mIdx51, appDb.indexOf("};", mIdx51));
        assertTrue(mBody51.contains("ADD COLUMN `originalAmount`"));
        assertTrue(mBody51.contains("ADD COLUMN `reconciled`"));
        assertFalse("v51 migration must not drop tables", mBody51.contains("DROP TABLE"));
        assertFalse("v51 migration must not delete rows", mBody51.contains("DELETE FROM"));

        String entity = readUtf8(locateRepoFile("app/src/main/java/com/example/budgetapp/database/Transaction.java"));
        assertFalse(entity.contains("@Index(\"type\")"));
        assertFalse(entity.contains("@Index(\"isSettled\")"));
        assertFalse(entity.contains("@Index(\"ledgerId\")"));
        assertTrue(entity.contains("@Index(\"date\")"));
        assertTrue(entity.contains("\"isSettled\", \"date\""));
        assertTrue(entity.contains("\"isSettled\", \"type\", \"date\""));
        assertTrue(entity.contains("\"ledgerId\", \"date\""));
    }

    @Test
    public void exportedSchema49MatchesExpectedIndexSet() throws Exception {
        File f49 = locateRepoFile("app/schemas/com.example.budgetapp.database.AppDatabase/49.json");
        File f48 = locateRepoFile("app/schemas/com.example.budgetapp.database.AppDatabase/48.json");
        assertTrue("Room schema 49.json must be exported", f49.exists());

        JSONObject s49 = new JSONObject(readUtf8(f49));
        JSONObject s48 = new JSONObject(readUtf8(f48));
        assertEquals(49, s49.getJSONObject("database").getInt("version"));
        assertEquals(48, s48.getJSONObject("database").getInt("version"));

        Set<String> idx49 = entityIndexNames(s49);
        Set<String> idx48 = entityIndexNames(s48);
        assertEquals(9, idx49.size());
        assertEquals(12, idx48.size());

        Set<String> removed = new HashSet<>(idx48);
        removed.removeAll(idx49);
        Set<String> expectedRemoved = new HashSet<>();
        expectedRemoved.add("index_transactions_ledgerId");
        expectedRemoved.add("index_transactions_isSettled");
        expectedRemoved.add("index_transactions_type");
        assertEquals(expectedRemoved, removed);
    }

    private static Set<String> entityIndexNames(JSONObject schema) throws Exception {
        JSONArray entities = schema.getJSONObject("database").getJSONArray("entities");
        for (int i = 0; i < entities.length(); i++) {
            JSONObject e = entities.getJSONObject(i);
            if ("transactions".equals(e.getString("tableName"))) {
                JSONArray arr = e.getJSONArray("indices");
                Set<String> names = new HashSet<>();
                for (int j = 0; j < arr.length(); j++) {
                    names.add(arr.getJSONObject(j).getString("name"));
                }
                return names;
            }
        }
        throw new AssertionError("transactions entity missing in schema");
    }
}
