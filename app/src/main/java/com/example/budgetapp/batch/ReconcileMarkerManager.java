package com.example.budgetapp.batch;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 关联与对账的轻量标记操作：批量把支出账单标记为「待报销」或取消待报销。
 *
 * <p>只改 Transaction.reimburseStatus，不动金额、资产余额与已抵扣金额；
 * 整批在同一个 Room 事务内完成，失败回滚。</p>
 */
public final class ReconcileMarkerManager {

    private static final String TAG = "ReconcileMarkerManager";

    private ReconcileMarkerManager() {
    }

    public interface Callback<T> {
        void onComplete(T result);
    }

    public static final class Result {
        public final boolean success;
        public final int changedCount;
        public final int skippedCount;
        public final String message;

        Result(boolean success, int changedCount, int skippedCount, String message) {
            this.success = success;
            this.changedCount = changedCount;
            this.skippedCount = skippedCount;
            this.message = message == null ? "" : message;
        }
    }

    public static void markPendingReimburse(Context context, List<Integer> ids, Callback<Result> callback) {
        mutate(context, ids, true, callback);
    }

    public static void clearPendingReimburse(Context context, List<Integer> ids, Callback<Result> callback) {
        mutate(context, ids, false, callback);
    }

    /** 批量标记/取消「已核对」：只改 reconciled 独立字段，不动金额、余额、统计与预算。 */
    public static void setReconciled(Context context, List<Integer> ids, boolean reconciled,
                                     Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Integer> uniqueIds = normalizeIds(ids);
        if (appContext == null) {
            deliver(callback, new Result(false, 0, uniqueIds.size(), "应用上下文不可用，未修改任何账单"));
            return;
        }
        if (uniqueIds.isEmpty()) {
            deliver(callback, new Result(false, 0, 0, "请先选择要标记的账单"));
            return;
        }
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                final Result[] holder = new Result[1];
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    db.runInTransaction(() -> {
                        TransactionDao txDao = db.transactionDao();
                        int changed = 0;
                        int skipped = 0;
                        for (Integer id : uniqueIds) {
                            Transaction tx = txDao.getByIdSync(id);
                            if (tx == null || !tx.isSettled || tx.reconciled == reconciled) {
                                skipped++;
                                continue;
                            }
                            tx.reconciled = reconciled;
                            txDao.update(tx);
                            changed++;
                        }
                        String msg;
                        if (reconciled) {
                            msg = changed > 0
                                    ? "已核对 " + changed + " 笔" + (skipped > 0 ? "，跳过 " + skipped + " 笔" : "")
                                    : "所选账单均已核对";
                        } else {
                            msg = changed > 0
                                    ? "已取消 " + changed + " 笔核对标记" + (skipped > 0 ? "，跳过 " + skipped + " 笔" : "")
                                    : "所选账单没有核对标记";
                        }
                        holder[0] = new Result(changed > 0, changed, skipped, msg);
                    });
                } catch (Throwable t) {
                    Log.w(TAG, "reconcile flag rolled back", t);
                    deliver(callback, new Result(false, 0, uniqueIds.size(),
                            "标记失败，已回滚，未修改任何账单"));
                    return;
                }
                Result result = holder[0];
                if (result == null) {
                    deliver(callback, new Result(false, 0, uniqueIds.size(), "标记失败，未修改任何账单"));
                    return;
                }
                if (result.success) {
                    try {
                        BackupManager.triggerAutoUploadIfEnabled(appContext);
                    } catch (Throwable ignored) {
                    }
                }
                deliver(callback, result);
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit reconcile flag failed", t);
            deliver(callback, new Result(false, 0, uniqueIds.size(), "标记任务提交失败，未修改任何账单"));
        }
    }

    private static void mutate(Context context, List<Integer> ids, boolean markPending,
                               Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Integer> uniqueIds = normalizeIds(ids);
        if (appContext == null) {
            deliver(callback, new Result(false, 0, uniqueIds.size(), "应用上下文不可用，未修改任何账单"));
            return;
        }
        if (uniqueIds.isEmpty()) {
            deliver(callback, new Result(false, 0, 0, "请先选择要处理的账单"));
            return;
        }
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                final Result[] holder = new Result[1];
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    db.runInTransaction(() -> {
                        TransactionDao txDao = db.transactionDao();
                        int changed = 0;
                        int skipped = 0;
                        for (Integer id : uniqueIds) {
                            Transaction tx = txDao.getByIdSync(id);
                            if (tx == null || !tx.isSettled || tx.type != 0
                                    || tx.category != null && "资产互转".equals(tx.category)) {
                                skipped++;
                                continue;
                            }
                            if (markPending) {
                                if (tx.reimburseStatus == Transaction.REIMBURSE_DONE) {
                                    skipped++;
                                    continue;
                                }
                                if (tx.reimburseStatus == Transaction.REIMBURSE_PENDING) {
                                    skipped++;
                                    continue;
                                }
                                tx.reimburseStatus = Transaction.REIMBURSE_PENDING;
                                txDao.update(tx);
                                changed++;
                            } else {
                                if (tx.reimburseStatus != Transaction.REIMBURSE_PENDING) {
                                    skipped++;
                                    continue;
                                }
                                tx.reimburseStatus = tx.reimbursedAmount > 0.004
                                        ? Transaction.REIMBURSE_DONE
                                        : Transaction.REIMBURSE_NONE;
                                txDao.update(tx);
                                changed++;
                            }
                        }
                        String msg;
                        if (markPending) {
                            msg = changed > 0
                                    ? "已标记 " + changed + " 笔待报销" + (skipped > 0 ? "，跳过 " + skipped + " 笔" : "")
                                    : "所选账单无需标记待报销（已报销或非支出账单已跳过）";
                        } else {
                            msg = changed > 0
                                    ? "已取消 " + changed + " 笔待报销" + (skipped > 0 ? "，跳过 " + skipped + " 笔" : "")
                                    : "所选账单中没有待报销记录";
                        }
                        holder[0] = new Result(changed > 0, changed, skipped, msg);
                    });
                } catch (Throwable t) {
                    Log.w(TAG, "reconcile marker rolled back", t);
                    deliver(callback, new Result(false, 0, uniqueIds.size(),
                            "标记失败，已回滚，未修改任何账单"));
                    return;
                }
                Result result = holder[0];
                if (result == null) {
                    deliver(callback, new Result(false, 0, uniqueIds.size(), "标记失败，未修改任何账单"));
                    return;
                }
                if (result.success) {
                    try {
                        BackupManager.triggerAutoUploadIfEnabled(appContext);
                    } catch (Throwable ignored) {
                    }
                    try {
                        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
                    } catch (Throwable ignored) {
                    }
                }
                deliver(callback, result);
            });
        } catch (Throwable t) {
            Log.w(TAG, "submit reconcile marker failed", t);
            deliver(callback, new Result(false, 0, uniqueIds.size(), "标记任务提交失败，未修改任何账单"));
        }
    }

    private static List<Integer> normalizeIds(List<Integer> ids) {
        LinkedHashSet<Integer> set = new LinkedHashSet<>();
        if (ids != null) {
            for (Integer id : ids) if (id != null) set.add(id);
        }
        return new ArrayList<>(set);
    }

    private static <T> void deliver(Callback<T> callback, T result) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(result));
    }
}
