package com.example.budgetapp.batch;

import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.vector.VectorLearningQueue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 多选合并账单：把同一账本、同一类型、同一账户、同一币种的多笔简单收支合并为一笔。
 *
 * <p>事务边界：</p>
 * <ul>
 *   <li>合并前在同一 Room 事务内重新读取并逐笔校验，任何一笔不满足白名单即整批拒绝；</li>
 *   <li>金额求和并校验溢出/非有限值；</li>
 *   <li>仅允许账户余额净变化为 0 的同账户同类型合并（合并金额 = 原金额之和），
 *       仍按余额纯计算规则校验净增量并写回账户；</li>
 *   <li>合并结果与原账单的删除、合并账单的插入、资产净增量更新处于同一事务；</li>
 *   <li>保留最近一次成功合并的内存快照，5 分钟内且合并账单未被改动时可整批撤销。</li>
 * </ul>
 *
 * <p>安全边界：拒绝转账、负债借入/借出、未结算、周期记账、按月摊销、报销/退款关联、
 * 大件/存钱计划/报销单关联、AA 账本、理财/分期账户、不同账户/币种/账本、
 * 备注精确匹配负债或借出账户、以及不计统计/不计预算标记不一致的账单。</p>
 */
public final class TransactionMergeManager {

    private static final String TAG = "TransactionMergeManager";

    /** 合并撤销快照有效期：5 分钟。 */
    public static final long UNDO_TTL_MILLIS = 5L * 60L * 1000L;
    /** 单笔合并金额上限，避免异常数据溢出。 */
    public static final double MAX_MERGE_AMOUNT = 1_000_000_000_000.0;

    private static final Object OPERATION_LOCK = new Object();
    private static MergedBatch lastMergedBatch;

    private TransactionMergeManager() {
    }

    public interface Callback<T> {
        void onComplete(T result);
    }

    /** 合并预览（不写库）。 */
    public static final class MergePreview {
        public final boolean ok;
        public final String message;
        public final int count;
        public final double mergedAmount;
        public final int type;
        public final String category;
        public final String subCategory;
        public final String note;
        public final String remark;
        public final String tags;
        public final String currencySymbol;
        public final long date;
        public final boolean excludeFromStats;
        public final boolean excludeFromBudget;

        MergePreview(boolean ok, String message, Transaction merged, int count) {
            this.ok = ok;
            this.message = message == null ? "" : message;
            this.count = count;
            this.mergedAmount = merged == null ? 0.0 : merged.amount;
            this.type = merged == null ? 0 : merged.type;
            this.category = merged == null ? "" : safe(merged.category);
            this.subCategory = merged == null ? "" : safe(merged.subCategory);
            this.note = merged == null ? "" : safe(merged.note);
            this.remark = merged == null ? "" : safe(merged.remark);
            this.tags = merged == null ? "" : safe(merged.tags);
            this.currencySymbol = merged == null ? "" : safe(merged.currencySymbol);
            this.date = merged == null ? 0L : merged.date;
            this.excludeFromStats = merged != null && merged.excludeFromStats;
            this.excludeFromBudget = merged != null && merged.excludeFromBudget;
        }

        static MergePreview failure(String message) {
            return new MergePreview(false, message, null, 0);
        }
    }

    /** 合并 / 撤销结果。 */
    public static final class MergeResult {
        public final boolean success;
        public final int mergedCount;
        public final double mergedAmount;
        public final int mergedId;
        public final String message;
        public final boolean undoAvailable;
        public final long undoExpiresAtMillis;

        MergeResult(boolean success, int mergedCount, double mergedAmount, int mergedId,
                    String message, boolean undoAvailable, long undoExpiresAtMillis) {
            this.success = success;
            this.mergedCount = mergedCount;
            this.mergedAmount = mergedAmount;
            this.mergedId = mergedId;
            this.message = message == null ? "" : message;
            this.undoAvailable = undoAvailable;
            this.undoExpiresAtMillis = undoExpiresAtMillis;
        }

        static MergeResult failure(int count, String message) {
            return new MergeResult(false, count, 0.0, 0, message, false, 0L);
        }
    }

    // ================= 预览 =================

    public static void preview(Context context, List<Integer> ids, Callback<MergePreview> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Integer> uniqueIds = normalizeIds(ids);
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (appContext == null) {
                    deliver(callback, MergePreview.failure("应用上下文不可用，未合并任何账单"));
                    return;
                }
                if (uniqueIds.size() < 2) {
                    deliver(callback, MergePreview.failure("请至少选择两笔账单"));
                    return;
                }
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    final MergeComputation[] holder = new MergeComputation[1];
                    db.runInTransaction(() -> {
                        List<Transaction> txList = new ArrayList<>();
                        TransactionDao txDao = db.transactionDao();
                        for (Integer id : uniqueIds) {
                            Transaction tx = txDao.getByIdSync(id);
                            if (tx == null) {
                                throw new MergeAbortException("交易不存在，请刷新后重试");
                            }
                            txList.add(tx);
                        }
                        holder[0] = computeMerge(db, txList);
                    });
                    MergeComputation comp = holder[0];
                    if (comp == null) {
                        deliver(callback, MergePreview.failure("合并预览失败，未合并任何账单"));
                        return;
                    }
                    deliver(callback, new MergePreview(true, comp.message, comp.merged, comp.originals.size()));
                } catch (MergeAbortException abort) {
                    deliver(callback, MergePreview.failure(abort.getMessage()));
                } catch (Throwable t) {
                    Log.w(TAG, "merge preview failed", t);
                    deliver(callback, MergePreview.failure("合并校验失败，未合并任何账单"));
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit merge preview failed", t);
            deliver(callback, MergePreview.failure("合并预览任务提交失败，未合并任何账单"));
        }
    }

    // ================= 执行合并 =================

    public static void merge(Context context, List<Integer> ids, Callback<MergeResult> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Integer> uniqueIds = normalizeIds(ids);
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (appContext == null) {
                    deliver(callback, MergeResult.failure(uniqueIds.size(), "应用上下文不可用，未合并任何账单"));
                    return;
                }
                if (uniqueIds.size() < 2) {
                    deliver(callback, MergeResult.failure(uniqueIds.size(), "请至少选择两笔账单"));
                    return;
                }
                synchronized (OPERATION_LOCK) {
                    final MergeResult[] resultHolder = new MergeResult[1];
                    final MergedBatch[] batchHolder = new MergedBatch[1];
                    try {
                        AppDatabase db = AppDatabase.getDatabase(appContext);
                        db.runInTransaction(() -> {
                            List<Transaction> txList = new ArrayList<>();
                            TransactionDao txDao = db.transactionDao();
                            for (Integer id : uniqueIds) {
                                Transaction tx = txDao.getByIdSync(id);
                                if (tx == null) {
                                    throw new MergeAbortException("交易不存在，请刷新后重试");
                                }
                                txList.add(tx);
                            }
                            MergeComputation comp = computeMerge(db, txList);
                            Transaction merged = comp.merged;

                            // 同账户同类型线性合并净增量为 0；仍按统一规则显式计算并写入，防止未来规则变化产生漂移。
                            applyAccountNetDelta(db, comp);

                            long newId = txDao.insertAndReturnId(merged);
                            if (newId <= 0L || newId > Integer.MAX_VALUE) {
                                throw new MergeAbortException("合并账单写入失败，未修改任何账单");
                            }
                            merged.id = (int) newId;
                            for (Transaction old : comp.originals) {
                                txDao.delete(old);
                            }

                            long expiresAt = System.currentTimeMillis() + UNDO_TTL_MILLIS;
                            batchHolder[0] = new MergedBatch(expiresAt, merged.id,
                                    copyAll(comp.originals), merged.amount, merged.type, merged.assetId,
                                    merged.currencySymbol);
                            resultHolder[0] = new MergeResult(true, comp.originals.size(),
                                    merged.amount, merged.id,
                                    "已合并 " + comp.originals.size() + " 笔账单为一笔，5 分钟内可撤销",
                                    true, expiresAt);
                        });
                    } catch (MergeAbortException abort) {
                        deliver(callback, MergeResult.failure(uniqueIds.size(), abort.getMessage()));
                        return;
                    } catch (Throwable t) {
                        Log.w(TAG, "merge rolled back", t);
                        deliver(callback, MergeResult.failure(uniqueIds.size(),
                                "合并失败，已回滚，未修改任何账单"));
                        return;
                    }

                    MergeResult result = resultHolder[0];
                    MergedBatch batch = batchHolder[0];
                    if (result == null || batch == null) {
                        deliver(callback, MergeResult.failure(uniqueIds.size(), "合并失败，未修改任何账单"));
                        return;
                    }
                    lastMergedBatch = batch;
                    triggerAutoUploadQuietly(appContext);
                    notifyWidgetsQuietly(appContext);
                    enqueueVectorLearning(appContext, batch.originals, batch.mergedId);
                    deliver(callback, result);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit merge failed", t);
            deliver(callback, MergeResult.failure(uniqueIds.size(), "合并任务提交失败，未修改任何账单"));
        }
    }

    // ================= 撤销最近一次合并 =================

    public static boolean hasUndoAvailable() {
        synchronized (OPERATION_LOCK) {
            MergedBatch batch = lastMergedBatch;
            if (batch == null) return false;
            if (System.currentTimeMillis() > batch.expiresAtMillis) {
                lastMergedBatch = null;
                return false;
            }
            return true;
        }
    }

    public static void undoLastMerge(Context context, Callback<MergeResult> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (appContext == null) {
                    deliver(callback, MergeResult.failure(0, "应用上下文不可用，未恢复任何账单"));
                    return;
                }
                synchronized (OPERATION_LOCK) {
                    MergedBatch batch = lastMergedBatch;
                    if (batch == null) {
                        deliver(callback, MergeResult.failure(0, "没有可撤销的合并记录"));
                        return;
                    }
                    int count = batch.originals.size();
                    if (System.currentTimeMillis() > batch.expiresAtMillis) {
                        if (lastMergedBatch == batch) lastMergedBatch = null;
                        deliver(callback, MergeResult.failure(count,
                                "撤销已过期：仅支持撤销最近一次合并，且需在 5 分钟内操作"));
                        return;
                    }
                    final int[] restored = {0};
                    try {
                        AppDatabase db = AppDatabase.getDatabase(appContext);
                        db.runInTransaction(() -> {
                            TransactionDao txDao = db.transactionDao();
                            Transaction current = txDao.getByIdSync(batch.mergedId);
                            if (current == null
                                    || current.type != batch.type
                                    || current.assetId != batch.assetId
                                    || Math.abs(current.amount - batch.mergedAmount) > 0.004
                                    || !safe(current.currencySymbol).equals(safe(batch.currencySymbol))) {
                                throw new MergeAbortException("合并后的账单已被修改或删除，无法撤销");
                            }
                            for (Transaction original : batch.originals) {
                                if (original == null) {
                                    throw new MergeAbortException("撤销数据异常，未恢复任何账单");
                                }
                                if (txDao.getByIdSync(original.id) != null) {
                                    throw new MergeAbortException("原账单 ID 已被占用，已放弃撤销，未恢复任何账单");
                                }
                            }

                            // 撤销：删除合并账单并恢复原始账单；同账户同类型净增量为 0，无需再改余额。
                            txDao.delete(current);
                            for (Transaction original : batch.originals) {
                                txDao.insert(copyTransaction(original));
                                restored[0]++;
                            }
                        });
                    } catch (MergeAbortException abort) {
                        if (lastMergedBatch == batch) lastMergedBatch = null;
                        deliver(callback, MergeResult.failure(count, abort.getMessage()));
                        return;
                    } catch (Throwable t) {
                        Log.w(TAG, "undo merge rolled back", t);
                        deliver(callback, MergeResult.failure(count, "撤销失败，已回滚，未恢复任何账单"));
                        return;
                    }
                    if (lastMergedBatch == batch) lastMergedBatch = null;
                    triggerAutoUploadQuietly(appContext);
                    notifyWidgetsQuietly(appContext);
                    try {
                        VectorLearningQueue queue = VectorLearningQueue.get(appContext);
                        try {
                            queue.enqueueDelete(batch.mergedId);
                        } catch (Throwable ignored) {
                        }
                        for (Transaction original : batch.originals) {
                            try {
                                queue.enqueueRelabel(original.id, original.note, original.type,
                                        original.category, original.subCategory, false);
                            } catch (Throwable ignored) {
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    deliver(callback, new MergeResult(true, restored[0], 0.0, 0,
                            "已撤销合并，恢复 " + restored[0] + " 笔账单", false, 0L));
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit undo merge failed", t);
            deliver(callback, MergeResult.failure(0, "撤销任务提交失败，未恢复任何账单"));
        }
    }

    // ================= 事务内校验与合并计算 =================

    private static final class MergeComputation {
        final List<Transaction> originals;
        final Transaction merged;
        final String message;

        MergeComputation(List<Transaction> originals, Transaction merged, String message) {
            this.originals = originals;
            this.merged = merged;
            this.message = message;
        }
    }

    private static MergeComputation computeMerge(AppDatabase db, List<Transaction> txList) {
        if (txList == null || txList.size() < 2) {
            throw new MergeAbortException("请至少选择两笔账单");
        }
        Transaction first = txList.get(0);
        String commonReason = validateCommonFields(first, txList);
        if (commonReason != null) {
            throw new MergeAbortException(commonReason);
        }
        for (Transaction tx : txList) {
            String reason = validateSingle(db, tx);
            if (reason != null) {
                throw new MergeAbortException(reason);
            }
        }
        Transaction merged = mergeFields(txList);
        if (!Double.isFinite(merged.amount) || merged.amount <= 0.0 || merged.amount > MAX_MERGE_AMOUNT) {
            throw new MergeAbortException("合并金额异常，无法合并");
        }
        String message = "将把 " + txList.size() + " 笔账单合并为一笔，金额 "
                + String.format(Locale.ROOT, "%.2f", merged.amount)
                + "，保留最新分类/时间，合并标签与备注。";
        return new MergeComputation(new ArrayList<>(txList), merged, message);
    }

    /** 仅依赖批次内字段的一致性校验（纯字段，不访问数据库）。 */
    static String validateCommonFields(Transaction first, List<Transaction> txList) {
        if (first == null) return "交易不存在";
        if (txList == null || txList.size() < 2) return "请至少选择两笔账单";
        String firstCurrency = normalizeCurrency(first.currencySymbol);
        if (!isSupportedCurrency(first.currencySymbol)) {
            return "存在外币或无法确认币种的账单，暂不支持合并";
        }
        for (Transaction tx : txList) {
            if (tx == null) return "交易不存在";
            if (!BulkBalanceRules.isSupportedTransactionType(tx.type)) {
                return "仅支持收入/支出账单合并，转账/借还账单请单独处理";
            }
            if (tx.type != first.type) {
                return "只能合并相同收支类型的账单";
            }
            if (tx.ledgerId != first.ledgerId) {
                return "只能合并同一账本的账单";
            }
            if (tx.assetId != first.assetId) {
                return "只能合并同一资产账户的账单";
            }
            if (!safe(tx.currencySymbol).trim().equals(safe(first.currencySymbol).trim())) {
                return "账单币种不一致，暂不支持合并";
            }
            if (tx.excludeFromStats != first.excludeFromStats) {
                return "「不计收支统计」标记不一致，请先统一后再合并";
            }
            if (tx.excludeFromBudget != first.excludeFromBudget) {
                return "「不计预算」标记不一致，请先统一后再合并";
            }
            if (tx.targetObject != null && !tx.targetObject.trim().isEmpty()) {
                return "账单包含负债/借出对象关联，暂不支持合并";
            }
        }
        return null;
    }

    /** 事务内逐笔白名单校验（含数据库关联）。 */
    static String validateSingle(AppDatabase db, Transaction tx) {
        if (tx == null) return "交易不存在";
        if (!tx.isSettled) return "未结算的预生成账单不可合并";
        if (!BulkBalanceRules.isSupportedTransactionType(tx.type)) {
            return "仅支持收入/支出账单合并";
        }
        if (tx.recurringRuleId > 0) return "周期记账生成的账单不可合并";
        if (tx.type == 0 && tx.amortizeMonths >= 2) return "已开启按月摊销的账单不可合并";
        if (tx.reimburseStatus != Transaction.REIMBURSE_NONE
                || tx.reimbursedAmount > BulkDeletePolicy.REIMBURSE_EPSILON) {
            return "已关联报销或退款的账单不可合并";
        }
        // 数据库关联：大件 / 存钱计划 / 报销单 / 报销分摊 / 账本 / 账户 / 备注关联负债或借出。
        try {
            BigItem linkedBigItem = db.bigItemDao().getByLinkedTransactionIdSync(tx.id);
            if (linkedBigItem != null) return "已关联大件的账单不可合并";
        } catch (Throwable t) {
            return "无法确认大件关联状态，暂不合并";
        }
        if (hasRow(db, "SELECT COUNT(*) FROM saving_plan_entries WHERE transactionId = ?", tx.id)) {
            return "已关联存钱计划的账单不可合并";
        }
        if (hasRow(db, "SELECT COUNT(*) FROM reimbursement_claim_items WHERE transactionId = ?", tx.id)
                || hasRow(db, "SELECT COUNT(*) FROM reimbursement_claim_allocations WHERE transactionId = ?", tx.id)) {
            return "已关联报销单的账单不可合并";
        }
        try {
            LedgerEntity ledger = db.ledgerDao().getLedgerByIdSync(tx.ledgerId);
            if (ledger == null) return "所属账本无效，不可合并";
            if (ledger.isAaMode()) return "AA 账本账单不可合并";
        } catch (Throwable t) {
            return "无法确认账本状态，暂不合并";
        }
        if (tx.assetId != 0) {
            try {
                AssetAccount asset = db.assetAccountDao().getAssetByIdSync(tx.assetId);
                if (asset == null) return "关联资产账户不存在，不可合并";
                if (!BulkBalanceRules.isSupportedAssetType(asset.type)) {
                    return "关联理财/分期等特殊账户的账单不可合并";
                }
            } catch (Throwable t) {
                return "无法确认关联资产状态，暂不合并";
            }
        }
        String note = safe(tx.note).trim();
        if (!note.isEmpty()) {
            if (tx.type == 0 && db.assetAccountDao().getAssetByNameAndType(note, 1) != null) {
                return "支出备注匹配负债账户，暂不支持合并";
            }
            if (tx.type == 1 && db.assetAccountDao().getAssetByNameAndType(note, 2) != null) {
                return "收入备注匹配借出账户，暂不支持合并";
            }
        }
        return null;
    }

    private static boolean hasRow(AppDatabase db, String sql, int txId) {
        try (Cursor cursor = db.query(sql, new Object[]{txId})) {
            return cursor.moveToFirst() && cursor.getInt(0) > 0;
        } catch (Throwable t) {
            // fail-closed：无法确认关联状态时按存在关联处理。
            return true;
        }
    }

    /**
     * 合并字段的纯计算规则（无数据库访问，便于单测锁定）：
     * - 金额 = 各笔金额之和；时间/分类/二级分类/商户/账户/币种/统计标记取最新一笔；
     * - 标签取并集（最多 5 个）；备注去重拼接；
     * - 图片/位置/付款人取最新一笔的非空值。
     */
    static Transaction mergeFields(List<Transaction> txList) {
        Transaction latest = null;
        double sum = 0.0;
        LinkedHashSet<String> tagSet = new LinkedHashSet<>();
        LinkedHashSet<String> remarkSet = new LinkedHashSet<>();
        String photo = "";
        String location = "";
        String payer = "";
        for (Transaction tx : txList) {
            if (tx == null) continue;
            sum += tx.amount;
            if (latest == null || tx.date > latest.date
                    || (tx.date == latest.date && tx.id > latest.id)) {
                latest = tx;
            }
            addTags(tagSet, tx.tags);
            addRemark(remarkSet, tx.remark);
            if (tx.photoPath != null && !tx.photoPath.trim().isEmpty()) photo = tx.photoPath;
            if (tx.location != null && !tx.location.trim().isEmpty()) location = tx.location;
            if (tx.payerLabel != null && !tx.payerLabel.trim().isEmpty()) payer = tx.payerLabel;
        }
        Transaction merged = new Transaction();
        if (latest == null) return merged;
        merged.date = latest.date;
        merged.type = latest.type;
        merged.category = latest.category;
        merged.subCategory = latest.subCategory;
        merged.note = latest.note;
        merged.assetId = latest.assetId;
        merged.currencySymbol = latest.currencySymbol;
        merged.ledgerId = latest.ledgerId;
        merged.excludeFromStats = latest.excludeFromStats;
        merged.excludeFromBudget = latest.excludeFromBudget;
        merged.amount = sum;
        merged.tags = joinTags(tagSet);
        merged.remark = joinRemarks(remarkSet);
        merged.photoPath = photo;
        merged.location = location;
        merged.payerLabel = payer;
        merged.isSettled = true;
        merged.recurringRuleId = 0;
        merged.scheduledExecuteTime = 0L;
        merged.reimburseStatus = Transaction.REIMBURSE_NONE;
        merged.reimbursedAmount = 0.0;
        merged.reimburseTime = 0L;
        merged.reimburseAssetId = 0;
        merged.amortizeMonths = 0;
        merged.targetAssetId = 0;
        merged.targetAmount = 0.0;
        merged.transferBalanceApplied = false;
        merged.targetObject = "";
        return merged;
    }

    private static void addTags(LinkedHashSet<String> set, String raw) {
        if (raw == null) return;
        for (String part : raw.split("[,，]")) {
            String tag = part == null ? "" : part.trim();
            while (tag.startsWith("#")) tag = tag.substring(1).trim();
            if (!tag.isEmpty() && set.size() < 5) {
                set.add(tag);
            }
        }
    }

    private static String joinTags(LinkedHashSet<String> set) {
        if (set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String tag : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(tag);
        }
        return sb.toString();
    }

    private static void addRemark(LinkedHashSet<String> set, String raw) {
        if (raw == null) return;
        String text = raw.trim();
        if (!text.isEmpty()) set.add(text);
    }

    private static String joinRemarks(LinkedHashSet<String> set) {
        if (set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String text : set) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(text);
        }
        return sb.toString();
    }

    private static void applyAccountNetDelta(AppDatabase db, MergeComputation comp) {
        AssetAccountDao assetDao = db.assetAccountDao();
        if (comp.merged.assetId != 0) {
            AssetAccount asset = assetDao.getAssetByIdSync(comp.merged.assetId);
            if (asset == null) {
                throw new MergeAbortException("关联资产账户不存在，未修改任何账单");
            }
            if (!BulkBalanceRules.isSupportedAssetType(asset.type)) {
                throw new MergeAbortException("关联账户类型不支持合并，未修改任何账单");
            }
            double netDelta = BulkBalanceRules.applyDelta(asset.type, comp.merged.type, comp.merged.amount);
            for (Transaction old : comp.originals) {
                netDelta -= BulkBalanceRules.applyDelta(asset.type, old.type, old.amount);
            }
            if (Math.abs(netDelta) > 1e-9) {
                if (!Double.isFinite(netDelta)) {
                    throw new MergeAbortException("合并余额变化异常，未修改任何账单");
                }
                asset.amount += netDelta;
                assetDao.update(asset);
            }
        }
    }

    private static boolean isSupportedCurrency(String symbol) {
        String s = normalizeCurrency(symbol);
        return s.isEmpty() || "¥".equals(s) || "￥".equals(s) || "cny".equals(s) || "rmb".equals(s);
    }

    private static String normalizeCurrency(String symbol) {
        return symbol == null ? "" : symbol.trim().toLowerCase(Locale.ROOT);
    }

    // ================= 工具 =================

    private static List<Integer> normalizeIds(List<Integer> ids) {
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        if (ids != null) {
            for (Integer id : ids) {
                if (id != null) unique.add(id);
            }
        }
        return new ArrayList<>(unique);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static List<Transaction> copyAll(List<Transaction> list) {
        List<Transaction> out = new ArrayList<>();
        if (list != null) {
            for (Transaction tx : list) out.add(copyTransaction(tx));
        }
        return out;
    }

    private static Transaction copyTransaction(Transaction src) {
        Transaction copy = new Transaction();
        if (src == null) return copy;
        copy.id = src.id;
        copy.date = src.date;
        copy.type = src.type;
        copy.category = src.category;
        copy.amount = src.amount;
        copy.note = src.note;
        copy.remark = src.remark;
        copy.assetId = src.assetId;
        copy.currencySymbol = src.currencySymbol;
        copy.photoPath = src.photoPath;
        copy.subCategory = src.subCategory;
        copy.targetObject = src.targetObject;
        copy.location = src.location;
        copy.payerLabel = src.payerLabel;
        copy.excludeFromBudget = src.excludeFromBudget;
        copy.excludeFromStats = src.excludeFromStats;
        copy.originalAmount = src.originalAmount;
        copy.reconciled = src.reconciled;
        copy.isSettled = src.isSettled;
        copy.recurringRuleId = src.recurringRuleId;
        copy.scheduledExecuteTime = src.scheduledExecuteTime;
        copy.ledgerId = src.ledgerId;
        copy.reimburseStatus = src.reimburseStatus;
        copy.reimbursedAmount = src.reimbursedAmount;
        copy.reimburseTime = src.reimburseTime;
        copy.reimburseAssetId = src.reimburseAssetId;
        copy.amortizeMonths = src.amortizeMonths;
        copy.tags = src.tags;
        copy.targetAssetId = src.targetAssetId;
        copy.targetAmount = src.targetAmount;
        copy.transferBalanceApplied = src.transferBalanceApplied;
        return copy;
    }

    private static void enqueueVectorLearning(Context appContext, List<Transaction> originals, int mergedId) {
        try {
            VectorLearningQueue queue = VectorLearningQueue.get(appContext);
            for (Transaction tx : originals) {
                if (tx == null) continue;
                try {
                    queue.enqueueDelete(tx.id);
                } catch (Throwable ignored) {
                }
            }
            // 合并账单的分类沿用最新一笔，由该笔原样本重新标注到新 id；失败不影响主流程。
            if (!originals.isEmpty()) {
                Transaction tail = originals.get(originals.size() - 1);
                try {
                    queue.enqueueRelabel(mergedId, tail.note, tail.type,
                            tail.category, tail.subCategory, false);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void triggerAutoUploadQuietly(Context appContext) {
        try {
            BackupManager.triggerAutoUploadIfEnabled(appContext);
        } catch (Throwable t) {
            Log.w(TAG, "trigger auto upload failed", t);
        }
    }

    private static void notifyWidgetsQuietly(Context appContext) {
        try {
            com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
        } catch (Throwable t) {
            Log.w(TAG, "notify widgets failed", t);
        }
    }

    private static <T> void deliver(Callback<T> callback, T result) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(result));
    }

    private static final class MergedBatch {
        final long expiresAtMillis;
        final int mergedId;
        final List<Transaction> originals;
        final double mergedAmount;
        final int type;
        final int assetId;
        final String currencySymbol;

        MergedBatch(long expiresAtMillis, int mergedId, List<Transaction> originals,
                    double mergedAmount, int type, int assetId, String currencySymbol) {
            this.expiresAtMillis = expiresAtMillis;
            this.mergedId = mergedId;
            this.originals = originals;
            this.mergedAmount = mergedAmount;
            this.type = type;
            this.assetId = assetId;
            this.currencySymbol = currencySymbol;
        }
    }

    private static final class MergeAbortException extends RuntimeException {
        MergeAbortException(String message) {
            super(message);
        }
    }
}
