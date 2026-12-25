package com.example.budgetapp.vector;

import com.example.budgetapp.database.CategoryVector;

import java.util.ArrayList;
import java.util.List;

/**
 * 手动修改分类后的向量强纠正计划（零 Android 依赖，由调用方包在单个 Room 事务内执行）。
 *
 * <p>修复上游 2ca74e4 强纠正顺序缺陷：
 * 上游先执行 deleteConflictingByHash 再 relabel 原样本——当用户只改分类不改文本时，
 * 原样本 textHash 与目标 hash 相同且分类还是旧值，会先被自己 deleteConflictingByHash 删掉，
 * 随后 relabel/boost 全部更新 0 行，结果库里反而没有新分类样本。</p>
 *
 * <p>本计划严格保证顺序：
 * 1. 先在事务内把「幸存样本行」安置到目标 (hash, type, category, sub)（复用已有目标行、原地更新文本哈希一致的旧行，或插入新行），
 *    全过程满足 (textHash, type, category, subCategory) 唯一索引，不撞 UNIQUE 冲突；
 * 2. 再删除本账单其余非幸存旧样本（含文本已改变导致 textHash 不同的旧样本）；
 * 3. 此时幸存样本已是目标分类，执行 deleteConflictingByHash 清除同哈希的其他旧标签冲突样本；
 * 4. 对复用的幸存样本执行 boostStrongCorrection（至少 minHits 次命中、高权重、强来源），新建样本直接以 minHits 落库。</p>
 */
public final class StrongCorrectionPlan {

    public static final int MIN_STRONG_HITS = 3;

    private StrongCorrectionPlan() {
    }

    public static String normalizeCategory(String category) {
        return category == null ? "" : category.trim();
    }

    /** 最小存储接口：由 Room DAO 适配器或纯 JVM 内存假库实现。 */
    public interface Store {
        CategoryVector findTarget(String hash, int type, String category, String sub);

        List<CategoryVector> findByTransaction(int transactionId);

        void update(CategoryVector row);

        long insert(CategoryVector row);

        void deleteByIds(List<Integer> ids);

        void deleteConflictingByHash(String hash, int type, String keepCategory, String keepSub);

        void boostStrongCorrection(int id, double weight, int source, int minHits, long time);
    }

    /**
     * 在给定 Store 上执行强纠正。返回 true 表示目标分类样本已就绪（或原本就无需变更）。
     */
    public static boolean apply(Store store, int transactionId, String note, int type,
                                String category, String sub, String hash, String core,
                                byte[] freshVectorBytes, double strongWeight, int source,
                                String modelVersion, long now) {
        if (store == null || (type != 0 && type != 1)) return false;
        String cat = normalizeCategory(category);
        String cleanSub = sub == null ? "" : sub;
        if (cat.isEmpty() || hash == null || hash.isEmpty()) return false;

        List<CategoryVector> olds = store.findByTransaction(transactionId);
        CategoryVector primaryOld = (olds != null && !olds.isEmpty()) ? olds.get(0) : null;
        boolean labelChanged = primaryOld == null
                || !cat.equals(primaryOld.category == null ? "" : primaryOld.category)
                || !cleanSub.equals(primaryOld.subCategory == null ? "" : primaryOld.subCategory);
        boolean coreChanged = primaryOld == null
                || !hash.equals(primaryOld.textHash == null ? "" : primaryOld.textHash);

        // 幂等保护：重复投递/批量恢复时若该账单已有样本且分类与核心文本均未变化，不做无意义加权或跨账单清理
        if (primaryOld != null && !labelChanged && !coreChanged) {
            return true;
        }

        String raw = note == null ? "" : note;
        String cleanCore = core == null ? "" : core;
        CategoryVector targetRow = store.findTarget(hash, type, cat, cleanSub);
        CategoryVector survivor = null;
        boolean insertedNew = false;
        int survivorId = -1;

        if (targetRow != null) {
            // 目标键已被占用：直接更新这一行，避免对旧行改键撞唯一索引
            survivor = targetRow;
            survivor.rawText = raw;
            survivor.coreText = cleanCore;
            if (freshVectorBytes != null && freshVectorBytes.length > 0) {
                survivor.vector = freshVectorBytes;
            }
            survivor.weight = strongWeight;
            survivor.source = source;
            survivor.lastHitAt = now;
            if (survivor.transactionId <= 0 && transactionId > 0) {
                survivor.transactionId = transactionId;
            }
            store.update(survivor);
            survivorId = survivor.id;
        } else if (primaryOld != null && primaryOld.textHash != null && primaryOld.textHash.equals(hash)
                && primaryOld.vector != null && primaryOld.vector.length > 0) {
            // 核心文本哈希未变（只是分类变了）且旧行向量有效：原地改标签，textHash 保持正确，绝无唯一键冲突
            survivor = primaryOld;
            survivor.category = cat;
            survivor.subCategory = cleanSub;
            survivor.rawText = raw;
            survivor.coreText = cleanCore;
            if (freshVectorBytes != null && freshVectorBytes.length > 0) {
                survivor.vector = freshVectorBytes;
            }
            survivor.weight = strongWeight;
            survivor.source = source;
            survivor.lastHitAt = now;
            store.update(survivor);
            survivorId = survivor.id;
        } else {
            // 无本账单旧样本，或核心文本已改变：必须插入新行（使用新哈希对应的新向量）
            if (freshVectorBytes == null || freshVectorBytes.length == 0) {
                // 向量推理不可用时不写任何半成品，安全放弃（尚未发生任何写入）
                return false;
            }
            CategoryVector nv = new CategoryVector(hash, raw, cleanCore, type, cat, cleanSub,
                    freshVectorBytes, strongWeight, source, modelVersion, now);
            nv.transactionId = transactionId;
            nv.hitCount = MIN_STRONG_HITS;
            long insertedId = store.insert(nv);
            if (insertedId <= 0) {
                CategoryVector concurrent = store.findTarget(hash, type, cat, cleanSub);
                if (concurrent == null) return false;
                survivorId = concurrent.id;
            } else {
                survivorId = (int) insertedId;
                insertedNew = true;
            }
        }

        if (survivorId <= 0) return false;

        // 删除本账单其他残留旧样本（不同 hash 的文本已改旧样本也在此清除）
        List<Integer> toDelete = new ArrayList<>();
        if (olds != null) {
            for (CategoryVector v : olds) {
                if (v != null && v.id != survivorId && v.id > 0) {
                    toDelete.add(v.id);
                }
            }
        }
        if (!toDelete.isEmpty()) {
            store.deleteByIds(toDelete);
        }

        // 此刻幸存样本已具备目标 (hash, type, category, sub)，删除冲突行绝不会误删幸存样本
        store.deleteConflictingByHash(hash, type, cat, cleanSub);

        if (!insertedNew) {
            store.boostStrongCorrection(survivorId, strongWeight, source, MIN_STRONG_HITS, now);
        }
        return true;
    }
}
