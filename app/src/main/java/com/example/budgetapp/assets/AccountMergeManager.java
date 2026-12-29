package com.example.budgetapp.assets;

import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.AssetSnapshot;
import com.example.budgetapp.database.AssetSnapshotDao;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 重复账户合并：把来源账户合并到同类型、同币种的目标账户。
 *
 * <p>事务内完成：校验复杂关联 → 迁移账单的 assetId/targetAssetId/reimburseAssetId →
 * 迁移周期规则 assetId → 合并资产每日快照（同一天余额与净资产贡献相加）→
 * 目标余额加来源余额 → 删除来源账户。整批失败回滚。</p>
 *
 * <p>安全限制：仅支持普通资产(0)/负债(1)/借出(2)；理财(3)、分期(4) 禁止合并；
 * 任一账户被理财台账、存钱计划引用，或两账户间存在互转账单、负债/借出备注依赖来源账户名时拒绝合并。
 * 保留最近一次成功合并快照，5 分钟内且目标账户未被改动时可撤销。</p>
 */
public final class AccountMergeManager {

    private static final String TAG = "AccountMergeManager";
    public static final long UNDO_TTL_MILLIS = 5L * 60L * 1000L;
    private static final Object LOCK = new Object();
    private static MergedAccountBatch lastBatch;

    private AccountMergeManager() {
    }

    public interface Callback<T> {
        void onComplete(T result);
    }

    public static final class Result {
        public final boolean success;
        public final int mergedTransactionCount;
        public final int mergedSnapshotCount;
        public final String message;
        public final boolean undoAvailable;
        public final long undoExpiresAtMillis;

        Result(boolean success, int txCount, int snapCount, String message,
               boolean undoAvailable, long undoExpiresAtMillis) {
            this.success = success;
            this.mergedTransactionCount = txCount;
            this.mergedSnapshotCount = snapCount;
            this.message = message == null ? "" : message;
            this.undoAvailable = undoAvailable;
            this.undoExpiresAtMillis = undoExpiresAtMillis;
        }

        static Result failure(String message) {
            return new Result(false, 0, 0, message, false, 0L);
        }
    }

    public static boolean hasUndoAvailable() {
        synchronized (LOCK) {
            MergedAccountBatch batch = lastBatch;
            if (batch == null) return false;
            if (System.currentTimeMillis() > batch.expiresAtMillis) {
                lastBatch = null;
                return false;
            }
            return true;
        }
    }

    /** 合并来源账户到目标账户（sourceId != targetId）。 */
    public static void merge(Context context, int sourceId, int targetId, Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        if (appContext == null) {
            deliver(callback, Result.failure("应用上下文不可用，未合并账户"));
            return;
        }
        if (sourceId <= 0 || targetId <= 0 || sourceId == targetId) {
            deliver(callback, Result.failure("请选择两个不同的账户"));
            return;
        }
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                synchronized (LOCK) {
                    final Result[] holder = new Result[1];
                    final MergedAccountBatch[] batchHolder = new MergedAccountBatch[1];
                    try {
                        AppDatabase db = AppDatabase.getDatabase(appContext);
                        db.runInTransaction(() -> {
                            AssetAccountDao assetDao = db.assetAccountDao();
                            AssetSnapshotDao snapshotDao = db.assetSnapshotDao();
                            AssetAccount source = assetDao.getAssetByIdSync(sourceId);
                            AssetAccount target = assetDao.getAssetByIdSync(targetId);
                            if (source == null || target == null) {
                                throw new MergeAbort("账户不存在，请刷新后重试");
                            }
                            String error = validate(db, source, target);
                            if (error != null) throw new MergeAbort(error);

                            // 捕获撤销所需快照
                            AssetAccount sourceCopy = copyAccount(source);
                            double targetOldAmount = target.amount;
                            List<Integer> txAssetIds = queryIds(db,
                                    "SELECT id FROM transactions WHERE assetId = ?", sourceId);
                            List<Integer> txTargetIds = queryIds(db,
                                    "SELECT id FROM transactions WHERE targetAssetId = ?", sourceId);
                            List<Integer> txReimburseIds = queryIds(db,
                                    "SELECT id FROM transactions WHERE reimburseAssetId = ?", sourceId);
                            List<Integer> recurringIds = queryIds(db,
                                    "SELECT id FROM recurring_rules WHERE assetId = ?", sourceId);
                            List<AssetSnapshot> sourceSnapshots = snapshotDao.getByAccountIdSync(sourceId);
                            List<AssetSnapshot> targetSnapshots = snapshotDao.getByAccountIdSync(targetId);
                            List<AssetSnapshot> snapshotBackup = new ArrayList<>();
                            for (AssetSnapshot s : sourceSnapshots) snapshotBackup.add(copySnapshot(s));
                            for (AssetSnapshot s : targetSnapshots) snapshotBackup.add(copySnapshot(s));

                            // 迁移账单与周期规则
                            execArgs(db, "UPDATE transactions SET assetId = ? WHERE assetId = ?",
                                    new Object[]{targetId, sourceId});
                            execArgs(db, "UPDATE transactions SET targetAssetId = ? WHERE targetAssetId = ?",
                                    new Object[]{targetId, sourceId});
                            execArgs(db, "UPDATE transactions SET reimburseAssetId = ? WHERE reimburseAssetId = ?",
                                    new Object[]{targetId, sourceId});
                            execArgs(db, "UPDATE recurring_rules SET assetId = ? WHERE assetId = ?",
                                    new Object[]{targetId, sourceId});

                            // 合并每日快照：同一天余额与净资产贡献相加，来源独占日期改归属目标账户
                            Map<String, AssetSnapshot> targetByDay = new LinkedHashMap<>();
                            for (AssetSnapshot t : targetSnapshots) {
                                targetByDay.put(t.snapshotDay == null ? "" : t.snapshotDay, t);
                            }
                            int migratedSnapshots = 0;
                            for (AssetSnapshot s : sourceSnapshots) {
                                String day = s.snapshotDay == null ? "" : s.snapshotDay;
                                AssetSnapshot existing = targetByDay.get(day);
                                if (existing != null) {
                                    existing.balance += s.balance;
                                    existing.netContribution += s.netContribution;
                                    existing.capturedAt = Math.max(existing.capturedAt, s.capturedAt);
                                    snapshotDao.upsert(existing);
                                    snapshotDao.deleteSnapshotById(s.id);
                                } else {
                                    s.accountId = targetId;
                                    s.accountName = target.name == null ? "" : target.name;
                                    snapshotDao.upsert(s);
                                    targetByDay.put(day, s);
                                }
                                migratedSnapshots++;
                            }

                            // 目标余额 = 两账户余额之和，然后删除来源账户
                            target.amount = target.amount + source.amount;
                            target.updateTime = System.currentTimeMillis();
                            assetDao.update(target);
                            assetDao.delete(source);

                            int migratedTx = txAssetIds.size() + txTargetIds.size() + txReimburseIds.size();
                            long expiresAt = System.currentTimeMillis() + UNDO_TTL_MILLIS;
                            String msg = "已将「" + safe(source.name) + "」合并到「" + safe(target.name)
                                    + "」，迁移 " + migratedTx + " 笔账单引用、"
                                    + migratedSnapshots + " 条资产快照；5 分钟内可撤销";
                            batchHolder[0] = new MergedAccountBatch(
                                    expiresAt, sourceCopy, targetId, targetOldAmount,
                                    target.amount, txAssetIds, txTargetIds, txReimburseIds,
                                    recurringIds, snapshotBackup, sourceSnapshots.size());
                            holder[0] = new Result(true, migratedTx, migratedSnapshots, msg, true, expiresAt);
                        });
                    } catch (MergeAbort abort) {
                        deliver(callback, Result.failure(abort.getMessage()));
                        return;
                    } catch (Throwable t) {
                        Log.w(TAG, "account merge rolled back", t);
                        deliver(callback, Result.failure("合并失败，已回滚，未修改任何账户"));
                        return;
                    }
                    Result result = holder[0];
                    MergedAccountBatch batch = batchHolder[0];
                    if (result == null || batch == null) {
                        deliver(callback, Result.failure("合并失败，未修改任何账户"));
                        return;
                    }
                    lastBatch = batch;
                    try {
                        com.example.budgetapp.util.AutoAssetManager.remapAssetId(
                                appContext, sourceId, targetId);
                        com.example.budgetapp.util.autotrack.PayMethodAccountMemory.remapAssetId(
                                appContext, sourceId, targetId);
                    } catch (Throwable ignored) {
                    }
                    try {
                        BackupManager.triggerAutoUploadIfEnabled(appContext);
                    } catch (Throwable ignored) {
                    }
                    try {
                        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
                    } catch (Throwable ignored) {
                    }
                    deliver(callback, result);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit account merge failed", t);
            deliver(callback, Result.failure("合并任务提交失败，未修改任何账户"));
        }
    }

    /** 撤销最近一次成功合并（5 分钟内且目标账户余额未被改动）。 */
    public static void undoLastMerge(Context context, Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        if (appContext == null) {
            deliver(callback, Result.failure("应用上下文不可用，未恢复账户"));
            return;
        }
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                synchronized (LOCK) {
                    MergedAccountBatch batch = lastBatch;
                    if (batch == null) {
                        deliver(callback, Result.failure("没有可撤销的账户合并记录"));
                        return;
                    }
                    if (System.currentTimeMillis() > batch.expiresAtMillis) {
                        if (lastBatch == batch) lastBatch = null;
                        deliver(callback, Result.failure("撤销已过期：仅支持撤销最近一次合并，且需在 5 分钟内操作"));
                        return;
                    }
                    final int[] restored = {0};
                    try {
                        AppDatabase db = AppDatabase.getDatabase(appContext);
                        db.runInTransaction(() -> {
                            AssetAccountDao assetDao = db.assetAccountDao();
                            AssetSnapshotDao snapshotDao = db.assetSnapshotDao();
                            AssetAccount target = assetDao.getAssetByIdSync(batch.targetId);
                            if (target == null) {
                                throw new MergeAbort("目标账户已不存在，无法撤销");
                            }
                            if (Math.abs(target.amount - batch.mergedTargetAmount) > 0.004) {
                                throw new MergeAbort("目标账户余额在合并后已变动，无法撤销");
                            }
                            if (assetDao.getAssetByIdSync(batch.sourceCopy.id) != null) {
                                throw new MergeAbort("原账户 ID 已被占用，无法撤销");
                            }
                            // 恢复来源账户与目标原余额
                            assetDao.insert(batch.sourceCopy);
                            target.amount = batch.targetOldAmount;
                            target.updateTime = System.currentTimeMillis();
                            assetDao.update(target);

                            // 恢复来源账单引用（仅回迁仍指向目标账户的记录）
                            restoreIds(db, "UPDATE transactions SET assetId = ? WHERE id IN (%s) AND assetId = ?",
                                    batch.sourceCopy.id, batch.targetId, batch.txAssetIds);
                            restoreIds(db, "UPDATE transactions SET targetAssetId = ? WHERE id IN (%s) AND targetAssetId = ?",
                                    batch.sourceCopy.id, batch.targetId, batch.txTargetIds);
                            restoreIds(db, "UPDATE transactions SET reimburseAssetId = ? WHERE id IN (%s) AND reimburseAssetId = ?",
                                    batch.sourceCopy.id, batch.targetId, batch.txReimburseIds);
                            restoreIds(db, "UPDATE recurring_rules SET assetId = ? WHERE id IN (%s) AND assetId = ?",
                                    batch.sourceCopy.id, batch.targetId, batch.recurringIds);

                            // 恢复合并前的资产快照
                            snapshotDao.deleteByAccountId(batch.sourceCopy.id);
                            snapshotDao.deleteByAccountId(batch.targetId);
                            for (AssetSnapshot snap : batch.snapshotBackup) {
                                snapshotDao.upsert(copySnapshot(snap));
                            }
                            restored[0] = batch.sourceCopy.id;
                        });
                    } catch (MergeAbort abort) {
                        if (lastBatch == batch) lastBatch = null;
                        deliver(callback, Result.failure(abort.getMessage()));
                        return;
                    } catch (Throwable t) {
                        Log.w(TAG, "undo account merge rolled back", t);
                        deliver(callback, Result.failure("撤销失败，已回滚，未修改任何账户"));
                        return;
                    }
                    if (lastBatch == batch) lastBatch = null;
                    try {
                        com.example.budgetapp.util.AutoAssetManager.remapAssetId(
                                appContext, batch.targetId, batch.sourceCopy.id);
                        com.example.budgetapp.util.autotrack.PayMethodAccountMemory.remapAssetId(
                                appContext, batch.targetId, batch.sourceCopy.id);
                    } catch (Throwable ignored) {
                    }
                    try {
                        BackupManager.triggerAutoUploadIfEnabled(appContext);
                    } catch (Throwable ignored) {
                    }
                    try {
                        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
                    } catch (Throwable ignored) {
                    }
                    deliver(callback, new Result(true, batch.txAssetIds.size() + batch.txTargetIds.size()
                            + batch.txReimburseIds.size(), batch.sourceSnapshotCount,
                            "已撤销合并，恢复账户「" + safe(batch.sourceCopy.name) + "」", false, 0L));
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit undo account merge failed", t);
            deliver(callback, Result.failure("撤销任务提交失败，未恢复账户"));
        }
    }

    // ================= 校验 =================

    private static String validate(AppDatabase db, AssetAccount source, AssetAccount target) {
        int type = source.type;
        if (type < 0 || type > 2) {
            if (type == 3) return "理财账户涉及持仓与买卖台账，暂不支持合并";
            if (type == 4) return "分期账户涉及期数与还款计划，暂不支持合并";
            return "该账户类型暂不支持合并";
        }
        if (target.type != type) return "只能合并相同类型的账户";
        if (normalizeCurrency(source.currencySymbol).compareTo(normalizeCurrency(target.currencySymbol)) != 0) {
            return "只能合并相同币种的账户";
        }
        if (source.hasInvestmentPosition() || target.hasInvestmentPosition()) {
            return "存在理财持仓的账户暂不支持合并";
        }
        if (safe(source.name).trim().isEmpty() || safe(target.name).trim().isEmpty()) {
            return "账户名称无效";
        }
        if (queryCount(db, "SELECT COUNT(*) FROM investment_trades WHERE accountId IN (?, ?)",
                new Object[]{source.id, target.id}) > 0) {
            return "任一账户存在理财买卖台账，暂不支持合并";
        }
        if (queryCount(db,
                "SELECT COUNT(*) FROM saving_plans WHERE sourceAssetId IN (?, ?) OR targetAssetId IN (?, ?)",
                new Object[]{source.id, target.id, source.id, target.id}) > 0) {
            return "任一账户被存钱计划引用，请先调整或归档相关计划";
        }
        if (queryCount(db,
                "SELECT COUNT(*) FROM transactions WHERE type = 2 AND " +
                        "((assetId = ? AND targetAssetId = ?) OR (assetId = ? AND targetAssetId = ?))",
                new Object[]{source.id, target.id, target.id, source.id}) > 0) {
            return "两个账户之间存在转账账单，请先手动整理转账";
        }
        // 负债/借出账户名称会被旧版账单按备注匹配，存在依赖时拒绝合并避免错配
        if (type == 1) {
            if (queryCount(db,
                    "SELECT COUNT(*) FROM transactions WHERE type = 0 AND note = ?",
                    new Object[]{safe(source.name)}) > 0) {
                return "仍有支出账单备注匹配来源负债账户名，请先调整后再合并";
            }
        } else if (type == 2) {
            if (queryCount(db,
                    "SELECT COUNT(*) FROM transactions WHERE type = 1 AND note = ?",
                    new Object[]{safe(source.name)}) > 0) {
                return "仍有收入账单备注匹配来源借出账户名，请先调整后再合并";
            }
        }
        if (!Double.isFinite(source.amount) || !Double.isFinite(target.amount)
                || !Double.isFinite(source.amount + target.amount)) {
            return "账户余额数据异常，无法合并";
        }
        return null;
    }

    // ================= 数据工具 =================

    private static int queryCount(AppDatabase db, String sql, Object[] args) {
        try (Cursor c = db.query(sql, args)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    private static List<Integer> queryIds(AppDatabase db, String sql, int arg) {
        List<Integer> ids = new ArrayList<>();
        try (Cursor c = db.query(sql, new Object[]{arg})) {
            while (c.moveToNext()) ids.add(c.getInt(0));
        }
        return ids;
    }

    private static void restoreIds(AppDatabase db, String sqlTemplate, int sourceId, int targetId,
                                   List<Integer> ids) {
        if (ids == null || ids.isEmpty()) return;
        StringBuilder placeholders = new StringBuilder();
        Object[] args = new Object[ids.size() + 2];
        args[0] = sourceId;
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) placeholders.append(',');
            placeholders.append('?');
            args[i + 1] = ids.get(i);
        }
        args[ids.size() + 1] = targetId;
        execArgs(db, String.format(Locale.ROOT, sqlTemplate, placeholders.toString()), args);
    }

    private static void execArgs(AppDatabase db, String sql, Object[] args) {
        db.getOpenHelper().getWritableDatabase().execSQL(sql, args);
    }

    private static String normalizeCurrency(String symbol) {
        String s = symbol == null ? "" : symbol.trim();
        if (s.isEmpty()) s = "¥";
        return s.toLowerCase(Locale.ROOT);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static AssetAccount copyAccount(AssetAccount src) {
        AssetAccount copy = new AssetAccount();
        if (src == null) return copy;
        copy.id = src.id;
        copy.name = src.name;
        copy.amount = src.amount;
        copy.type = src.type;
        copy.updateTime = src.updateTime;
        copy.currencySymbol = src.currencySymbol;
        copy.isIncludedInTotal = src.isIncludedInTotal;
        copy.colorType = src.colorType;
        copy.customColorHex = src.customColorHex;
        copy.svgIcon = src.svgIcon;
        copy.assetCategory = src.assetCategory;
        copy.isFixedTerm = src.isFixedTerm;
        copy.durationMonths = src.durationMonths;
        copy.interestRate = src.interestRate;
        copy.expectedReturn = src.expectedReturn;
        copy.depositDate = src.depositDate;
        copy.isCompoundInterest = src.isCompoundInterest;
        copy.totalInstallments = src.totalInstallments;
        copy.installmentAmount = src.installmentAmount;
        copy.paidInstallments = src.paidInstallments;
        copy.noteText = src.noteText;
        copy.photoPaths = src.photoPaths;
        copy.creditLimit = src.creditLimit;
        copy.billingDay = src.billingDay;
        copy.repaymentDayType = src.repaymentDayType;
        copy.repaymentDayValue = src.repaymentDayValue;
        copy.repaymentHighlightColor = src.repaymentHighlightColor;
        copy.investmentHoldingJson = src.investmentHoldingJson;
        copy.cardFace = src.cardFace;
        copy.sortOrder = src.sortOrder;
        return copy;
    }

    private static AssetSnapshot copySnapshot(AssetSnapshot src) {
        AssetSnapshot copy = new AssetSnapshot();
        if (src == null) return copy;
        copy.id = src.id;
        copy.accountId = src.accountId;
        copy.accountName = src.accountName;
        copy.accountType = src.accountType;
        copy.snapshotDay = src.snapshotDay;
        copy.currencySymbol = src.currencySymbol;
        copy.balance = src.balance;
        copy.netContribution = src.netContribution;
        copy.included = src.included;
        copy.active = src.active;
        copy.capturedAt = src.capturedAt;
        copy.source = src.source;
        return copy;
    }

    private static <T> void deliver(Callback<T> callback, T result) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(result));
    }

    private static final class MergedAccountBatch {
        final long expiresAtMillis;
        final AssetAccount sourceCopy;
        final int targetId;
        final double targetOldAmount;
        final double mergedTargetAmount;
        final List<Integer> txAssetIds;
        final List<Integer> txTargetIds;
        final List<Integer> txReimburseIds;
        final List<Integer> recurringIds;
        final List<AssetSnapshot> snapshotBackup;
        final int sourceSnapshotCount;

        MergedAccountBatch(long expiresAtMillis, AssetAccount sourceCopy, int targetId,
                           double targetOldAmount, double mergedTargetAmount,
                           List<Integer> txAssetIds, List<Integer> txTargetIds,
                           List<Integer> txReimburseIds, List<Integer> recurringIds,
                           List<AssetSnapshot> snapshotBackup, int sourceSnapshotCount) {
            this.expiresAtMillis = expiresAtMillis;
            this.sourceCopy = sourceCopy;
            this.targetId = targetId;
            this.targetOldAmount = targetOldAmount;
            this.mergedTargetAmount = mergedTargetAmount;
            this.txAssetIds = txAssetIds;
            this.txTargetIds = txTargetIds;
            this.txReimburseIds = txReimburseIds;
            this.recurringIds = recurringIds;
            this.snapshotBackup = snapshotBackup;
            this.sourceSnapshotCount = sourceSnapshotCount;
        }
    }

    private static final class MergeAbort extends RuntimeException {
        MergeAbort(String message) {
            super(message);
        }
    }
}
