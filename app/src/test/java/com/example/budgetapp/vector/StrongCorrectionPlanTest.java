package com.example.budgetapp.vector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.CategoryVector;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class StrongCorrectionPlanTest {

    /** 严格模拟 SQLite (textHash, type, category, subCategory) 唯一约束与独立行存储的假库。 */
    private static final class FakeStore implements StrongCorrectionPlan.Store {
        private final Map<Integer, CategoryVector> rows = new HashMap<>();
        private int nextId = 1;

        private static String keyOf(CategoryVector v) {
            return v.textHash + "|" + v.type + "|" + v.category + "|" + v.subCategory;
        }

        private static CategoryVector copy(CategoryVector src) {
            if (src == null) return null;
            CategoryVector c = new CategoryVector();
            c.id = src.id;
            c.textHash = src.textHash;
            c.rawText = src.rawText;
            c.coreText = src.coreText;
            c.type = src.type;
            c.category = src.category;
            c.subCategory = src.subCategory;
            c.vector = src.vector == null ? null : src.vector.clone();
            c.weight = src.weight;
            c.hitCount = src.hitCount;
            c.source = src.source;
            c.transactionId = src.transactionId;
            c.modelVersion = src.modelVersion;
            c.createdAt = src.createdAt;
            c.lastHitAt = src.lastHitAt;
            return c;
        }

        void putInitial(CategoryVector v) {
            rows.put(v.id, copy(v));
            if (v.id >= nextId) nextId = v.id + 1;
        }

        private void assertUnique(CategoryVector candidate, int ignoreId) {
            String k = keyOf(candidate);
            for (CategoryVector r : rows.values()) {
                if (r.id != ignoreId && keyOf(r).equals(k)) {
                    throw new IllegalStateException("UNIQUE constraint failed: " + k);
                }
            }
        }

        @Override public CategoryVector findTarget(String hash, int type, String category, String sub) {
            for (CategoryVector r : rows.values()) {
                if (r.textHash.equals(hash) && r.type == type
                        && r.category.equals(category) && r.subCategory.equals(sub)) {
                    return copy(r);
                }
            }
            return null;
        }

        @Override public List<CategoryVector> findByTransaction(int transactionId) {
            List<CategoryVector> out = new ArrayList<>();
            for (CategoryVector r : rows.values()) {
                if (r.transactionId == transactionId) out.add(copy(r));
            }
            return out;
        }

        @Override public void update(CategoryVector row) {
            if (!rows.containsKey(row.id)) return; // SQL UPDATE WHERE id 对不存在行更新 0 行
            assertUnique(row, row.id);
            rows.put(row.id, copy(row));
        }

        @Override public long insert(CategoryVector row) {
            try {
                assertUnique(row, -1);
            } catch (IllegalStateException e) {
                return -1;
            }
            CategoryVector c = copy(row);
            c.id = nextId++;
            rows.put(c.id, c);
            return c.id;
        }

        @Override public void deleteByIds(List<Integer> ids) {
            if (ids == null) return;
            for (Integer id : ids) rows.remove(id);
        }

        @Override public void deleteConflictingByHash(String hash, int type, String keepCategory, String keepSub) {
            Iterator<Map.Entry<Integer, CategoryVector>> it = rows.entrySet().iterator();
            while (it.hasNext()) {
                CategoryVector r = it.next().getValue();
                if (r.textHash.equals(hash) && r.type == type
                        && !(r.category.equals(keepCategory) && r.subCategory.equals(keepSub))) {
                    it.remove();
                }
            }
        }

        @Override public void boostStrongCorrection(int id, double weight, int source, int minHits, long time) {
            CategoryVector r = rows.get(id);
            if (r == null) return;
            r.hitCount = r.hitCount < minHits ? minHits : r.hitCount + 1;
            r.weight = weight;
            r.source = source;
            r.lastHitAt = time;
        }

        int countHashAndCat(String hash, String cat) {
            int n = 0;
            for (CategoryVector r : rows.values()) {
                if (r.textHash.equals(hash) && r.category.equals(cat)) n++;
            }
            return n;
        }
    }

    private static CategoryVector row(int id, String hash, int type, String cat, String sub,
                                      int txId, int hits, double weight, int source) {
        CategoryVector v = new CategoryVector(hash, "note-" + id, "core-" + id, type, cat, sub,
                new byte[]{1, 2, 3}, weight, source, "m1", 1000L);
        v.id = id;
        v.transactionId = txId;
        v.hitCount = hits;
        return v;
    }

    @Test
    public void userFixesCategorySameTextKeepsSurvivorAndDeletesConflicts() {
        // 这是上游原补丁必然失败的场景：old[0] 与目标 hash 相同、仍是旧分类，上游先删冲突就把它删没了
        FakeStore store = new FakeStore();
        store.putInitial(row(10, "H", 0, "餐饮", "", 7, 1, 0.5, CategoryVector.SOURCE_BACKGROUND));
        store.putInitial(row(11, "H", 0, "餐饮", "快餐", 99, 5, 0.8, CategoryVector.SOURCE_CSV));
        store.putInitial(row(12, "OTHER_HASH", 0, "交通", "", 77, 4, 0.8, CategoryVector.SOURCE_CSV));

        boolean ok = StrongCorrectionPlan.apply(store, 7, "10-01 12:00 肯德基", 0, "交通", "快餐",
                "H", "肯德基", new byte[]{9, 9}, 1.2, CategoryVector.SOURCE_MANUAL_FIX, "m1", 2000L);

        assertTrue(ok);
        CategoryVector survivor = store.findTarget("H", 0, "交通", "快餐");
        assertNotNull("目标分类样本必须存在（不能被先删后更新丢掉）", survivor);
        assertEquals(10, survivor.id); // 原地复用而非先删后插
        assertEquals(1.2, survivor.weight, 1e-9);
        assertEquals(CategoryVector.SOURCE_MANUAL_FIX, survivor.source);
        assertTrue(survivor.hitCount >= 3);

        assertEquals(0, store.countHashAndCat("H", "餐饮"));
        assertNotNull("其他哈希下的无关样本不应被误删", store.findTarget("OTHER_HASH", 0, "交通", ""));
    }

    @Test
    public void existingTargetRowCollisionAvoidsUniqueIndexViolation() {
        FakeStore store = new FakeStore();
        store.putInitial(row(10, "H", 0, "购物", "", 7, 3, 0.8, CategoryVector.SOURCE_A11Y_WEAK));
        store.putInitial(row(50, "H", 0, "交通", "", 55, 2, 0.8, CategoryVector.SOURCE_CSV));

        boolean ok = StrongCorrectionPlan.apply(store, 7, "滴滴出行", 0, "交通", "",
                "H", "滴滴出行", new byte[]{5}, 1.2, CategoryVector.SOURCE_MANUAL_FIX, "m1", 3000L);

        assertTrue(ok); // FakeStore.update/insert 会抛 UNIQUE 异常，能跑完即证明无冲突
        assertEquals(1, store.countHashAndCat("H", "交通"));
        assertEquals(0, store.countHashAndCat("H", "购物"));
        CategoryVector kept = store.findTarget("H", 0, "交通", "");
        assertNotNull(kept);
        assertEquals(50, kept.id);
        assertTrue(kept.hitCount >= 3);
        assertEquals(CategoryVector.SOURCE_MANUAL_FIX, kept.source);
    }

    @Test
    public void noLocalSampleWritesStrongSampleOverridingPresetDefault() {
        FakeStore store = new FakeStore();
        store.putInitial(row(20, "H", 0, "餐饮", "", 888, 2, 0.5, CategoryVector.SOURCE_BACKGROUND));

        boolean ok = StrongCorrectionPlan.apply(store, 7, "7-11 便利店", 0, "购物", "日用",
                "H", "7-11便利店", new byte[]{7}, 1.2, CategoryVector.SOURCE_MANUAL_FIX, "m1", 4000L);

        assertTrue(ok);
        CategoryVector added = store.findTarget("H", 0, "购物", "日用");
        assertNotNull(added);
        assertEquals(3, added.hitCount);
        assertEquals(1.2, added.weight, 1e-9);
        assertEquals(CategoryVector.SOURCE_MANUAL_FIX, added.source);
        assertEquals(7, added.transactionId);
        assertEquals(0, store.countHashAndCat("H", "餐饮"));
    }

    @Test
    public void textChangedUpdatesHashAndVectorAndRemovesOldTextRow() {
        FakeStore store = new FakeStore();
        store.putInitial(row(10, "OLD_H", 0, "餐饮", "", 7, 4, 0.8, CategoryVector.SOURCE_A11Y_WEAK));

        boolean ok = StrongCorrectionPlan.apply(store, 7, "新商户名咖啡", 0, "餐饮", "咖啡",
                "NEW_H", "新商户名咖啡", new byte[]{8, 8, 8}, 1.2, CategoryVector.SOURCE_MANUAL_FIX, "m1", 5000L);

        assertTrue(ok);
        CategoryVector nv = store.findTarget("NEW_H", 0, "餐饮", "咖啡");
        assertNotNull(nv);
        assertEquals("NEW_H", nv.textHash);
        assertEquals(8, nv.vector[0]);
        assertEquals(3, nv.hitCount);
        assertEquals(0, store.countHashAndCat("OLD_H", "餐饮"));
        assertTrue(store.rows.get(nv.id).textHash.equals("NEW_H"));
    }

    @Test
    public void textChangedWithoutVectorAbortsWithoutTouchingStore() {
        FakeStore store = new FakeStore();
        store.putInitial(row(10, "OLD_H", 0, "餐饮", "", 7, 4, 0.8, CategoryVector.SOURCE_A11Y_WEAK));

        boolean ok = StrongCorrectionPlan.apply(store, 7, "全新文本", 0, "购物", "",
                "NEW_H", "全新文本", null, 1.2, CategoryVector.SOURCE_MANUAL_FIX, "m1", 6000L);

        assertFalse(ok);
        assertNotNull(store.findTarget("OLD_H", 0, "餐饮", ""));
        assertEquals(0, store.countHashAndCat("NEW_H", "购物"));
    }

    @Test
    public void unchangedResaveIsNoopAndDoesNotInflateWeight() {
        FakeStore store = new FakeStore();
        store.putInitial(row(10, "H", 0, "餐饮", "快餐", 7, 2, 0.5, CategoryVector.SOURCE_CSV));

        boolean ok = StrongCorrectionPlan.apply(store, 7, "12-01 11:00 麦当劳", 0, "餐饮", "快餐",
                "H", "麦当劳", new byte[]{6}, 1.2, CategoryVector.SOURCE_MANUAL_FIX, "m1", 7000L);

        assertTrue(ok);
        CategoryVector r = store.findTarget("H", 0, "餐饮", "快餐");
        assertNotNull(r);
        assertEquals(2, r.hitCount);
        assertEquals(0.5, r.weight, 1e-9);
        assertEquals(CategoryVector.SOURCE_CSV, r.source);
    }
}
