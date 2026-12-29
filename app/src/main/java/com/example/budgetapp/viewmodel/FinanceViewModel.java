package com.example.budgetapp.viewmodel;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.example.budgetapp.assets.FixedDepositSettlement;
import com.example.budgetapp.database.AaLedgerDao;
import com.example.budgetapp.events.LedgerChangeBus;
import com.example.budgetapp.events.LedgerChangeEvent;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.BigItemDao;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.GoalDao;
import com.example.budgetapp.database.LedgerDao;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.LedgerMemberEntity;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.SplitExpenseEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.database.TransactionDao;
import com.example.budgetapp.transfer.TransferBalanceRules;
import com.example.budgetapp.transfer.TransferBalanceSync;
import com.example.budgetapp.util.LedgerManager;
import com.example.budgetapp.util.TransferDiscountRules;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 核心 ViewModel：管理所有财务数据，包括账单、资产和预算存储目标。
 */
public class FinanceViewModel extends AndroidViewModel {
    private final TransactionDao transactionDao;
    private final AssetAccountDao assetDao;
    private final GoalDao goalDao; // 新增 GoalDao
    private final LedgerDao ledgerDao; // 新增多账本 DAO
    private final AaLedgerDao aaLedgerDao; // 新增 AA 记账 DAO
    private final BigItemDao bigItemDao; // 新增我的大件 DAO
    private final AppDatabase database; // 显式持有数据库引用以供 DAO 访问

    private final LiveData<List<Transaction>> allTransactions;
    private final LiveData<List<AssetAccount>> allAssets;
    private final LiveData<List<Goal>> allGoals; // 新增 LiveData 观察存储目标
    private final LiveData<List<BigItem>> allBigItems; // 新增 LiveData 观察我的大件
    private final LiveData<List<LedgerEntity>> allLedgers;
    private final LiveData<List<LedgerDao.LedgerSummary>> ledgerSummaries;
    private final LiveData<List<AaLedgerDao.AaLedgerSummary>> aaLedgerSummaries;
    private final LiveData<Long> effectiveLedgerId;

    // ================= 新增：动态查询所需变量 =================
    // 存储当前请求的时间范围：[0]是start，[1]是end
    private final MutableLiveData<long[]> currentRangeFilter = new MutableLiveData<>();

    // 合并时间范围与当前激活账本的触发器
    private final MediatorLiveData<long[]> rangeAndLedgerTrigger = new MediatorLiveData<>();

    // 动态观察该时间段内的账单
    private final LiveData<List<Transaction>> rangeTransactions;

    /** 账本删除防重入标记：同一时刻只允许一个删除事务在跑。 */
    private final java.util.concurrent.atomic.AtomicBoolean ledgerDeleting =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    public FinanceViewModel(@NonNull Application application) {
        super(application);
        LedgerManager.ensureInitialized(application);
        // 1. 获取数据库实例
        database = AppDatabase.getDatabase(application);

        // 2. 初始化所有 DAO
        transactionDao = database.transactionDao();
        assetDao = database.assetAccountDao();
        goalDao = database.goalDao(); // 初始化新 DAO
        ledgerDao = database.ledgerDao();
        aaLedgerDao = database.aaLedgerDao();
        bigItemDao = database.bigItemDao();

        // 3. 初始化 LiveData (观察者模式)
        effectiveLedgerId = LedgerManager.getEffectiveLedgerIdLive(application);
        allLedgers = ledgerDao.getAllLedgersLive();
        ledgerSummaries = ledgerDao.getLedgerSummariesLive();
        aaLedgerSummaries = aaLedgerDao.getAaLedgerSummariesLive();
        allTransactions = Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getTransactionsByLedgerLive(ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID)
        );
        allAssets = assetDao.getAllAssets();
        allGoals = goalDao.getAllGoals(); // 获取所有目标
        allBigItems = bigItemDao.getAllBigItemsLive();

        rangeAndLedgerTrigger.addSource(currentRangeFilter, range -> emitRangeAndLedger(range, effectiveLedgerId.getValue()));
        rangeAndLedgerTrigger.addSource(effectiveLedgerId, ledgerId -> emitRangeAndLedger(currentRangeFilter.getValue(), ledgerId));

        // 新增：利用 Transformations.switchMap 实现只要时间范围或账本变化，就自动去数据库查新数据
        rangeTransactions = Transformations.switchMap(rangeAndLedgerTrigger, params -> {
            if (params == null || params.length != 3) {
                return new MutableLiveData<>();
            }
            return transactionDao.getTransactionsByRangeAndLedgerLive(params[0], params[1], params[2]);
        });
    }

    private void emitRangeAndLedger(long[] range, Long ledgerId) {
        if (range == null || range.length != 2) return;
        long lid = ledgerId != null ? ledgerId : LedgerManager.getEffectiveLedgerId(getApplication());
        rangeAndLedgerTrigger.setValue(new long[]{range[0], range[1], lid});
    }

    /**
     * 【新增】同步增加账单及对应的双边资产余额（用于 AI 记账和正常入账）
     */
    public void addTransactionWithAssetSync(Transaction transaction) {
        addTransactionWithAssetSync(transaction, null);
    }

    /**
     * 在后台事务内入账并同步关联资产余额；onResult（可为 null）在主线程回调真实是否入账成功。
     * type == 2 仅在双边账户有效且不同、金额有效时执行双边扣账并落库 transferBalanceApplied=true；
     * 否则抛出 SyncTxnAbortException 整事务回滚，绝不静默插入不带动余额的 type=2 记录。
     */
    public void addTransactionWithAssetSync(Transaction transaction, Consumer<Boolean> onResult) {
        if (transaction == null) {
            postBooleanResult(onResult, false);
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            // 兜底保护：若目标账本为 AA 账本且为支出，自动分流写入 split_expenses 并触发云端同步，绝不误入个人 transactions
            if (transaction.ledgerId > 0L && transaction.type == 0) {
                LedgerEntity targetLedger = ledgerDao.getLedgerByIdSync(transaction.ledgerId);
                if (targetLedger != null && targetLedger.isAaMode()) {
                    com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                            getApplication(),
                            transaction.ledgerId,
                            transaction.amount,
                            transaction.category,
                            transaction.subCategory,
                            transaction.note,
                            transaction.remark,
                            transaction.date
                    );
                    notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                    notifyWidgetUpdate();
                    com.example.budgetapp.util.SuperIslandNotifier.notifyRecordSaved(getApplication(), transaction);
                    postBooleanResult(onResult, true);
                    return;
                }
            }
            final boolean[] ok = {false};
            final String[] failMsg = {null};
            try {
                database.runInTransaction(() -> {
                    if (transaction.type == 2) {
                        if (!TransferBalanceRules.isValidTransferLink(
                                transaction.assetId, transaction.targetAssetId, transaction.amount)) {
                            throw new SyncTxnAbortException("转账需要不同的转出和转入账户，且金额大于 0");
                        }
                        AssetAccount from = assetDao.getAssetByIdSync(transaction.assetId);
                        AssetAccount to = assetDao.getAssetByIdSync(transaction.targetAssetId);
                        if (from == null || to == null) {
                            throw new SyncTxnAbortException("转账关联的资产账户不存在，请重新选择");
                        }
                        transaction.targetAmount = TransferBalanceRules.resolveTargetInAmount(
                                transaction.targetAmount, transaction.amount);
                        transaction.transferBalanceApplied = true;
                        if (transaction.category == null || transaction.category.isEmpty()) {
                            transaction.category = "资产互转";
                        }
                        TransferBalanceSync.applyBilateral(assetDao, transaction);
                    } else {
                        transaction.transferBalanceApplied = false;
                        // 1. 处理己方支付账户（如微信、支付宝）的资产变更
                        if (transaction.assetId != 0) {
                            AssetAccount asset = assetDao.getAssetByIdSync(transaction.assetId);
                            if (asset != null) {
                                applyAssetBalance(asset, transaction); // 调用已有的加减逻辑
                                assetDao.update(asset);
                            }
                        }

                        // 2. 处理对方资产（负债/借出对象）的变更
                        if (transaction.type == 3 || transaction.type == 4) {
                            // 类型3（负债借入）或类型4（借出）：增加对应的负债/借出账户金额
                            if (transaction.targetObject != null && !transaction.targetObject.isEmpty()) {
                                int targetType = (transaction.type == 3) ? 1 : 2;
                                AssetAccount targetAccount = assetDao.getAssetByNameAndType(transaction.targetObject, targetType);
                                if (targetAccount == null) {
                                    // 如果是新对象，直接创建这个资产
                                    targetAccount = new AssetAccount(transaction.targetObject, transaction.amount, targetType);
                                    assetDao.insert(targetAccount);
                                } else {
                                    // 如果已有对象，累加欠款/借出额
                                    targetAccount.amount += transaction.amount;
                                    assetDao.update(targetAccount);
                                }
                            }
                        } else if (transaction.type == 0 && transaction.note != null && !transaction.note.isEmpty()) {
                            // 类型0（支出）：检查备注是否匹配负债账户名称，如果匹配则减少负债
                            AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(transaction.note, 1);
                            if (liabilityAccount != null) {
                                liabilityAccount.amount -= transaction.amount;
                                // 如果负债已还清，可以选择删除账户或保留为0
                                if (liabilityAccount.amount <= 0) {
                                    liabilityAccount.amount = 0;
                                }
                                assetDao.update(liabilityAccount);
                            }
                        } else if (transaction.type == 1 && transaction.note != null && !transaction.note.isEmpty()) {
                            // 类型1（收入）：检查备注是否匹配借出账户名称，如果匹配则减少借出
                            AssetAccount lentAccount = assetDao.getAssetByNameAndType(transaction.note, 2);
                            if (lentAccount != null) {
                                lentAccount.amount -= transaction.amount;
                                // 如果借出已收回，可以选择删除账户或保留为0
                                if (lentAccount.amount <= 0) {
                                    lentAccount.amount = 0;
                                }
                                assetDao.update(lentAccount);
                            }
                        }
                    }

                    // 3. 最终把账单记录插进数据库（确保 ledgerId 有效）
                    if (transaction.ledgerId <= 0L) {
                        transaction.ledgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
                    }
                    com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                    long insertedId = transactionDao.insertAndReturnId(transaction);
                    if (insertedId > 0L && insertedId <= Integer.MAX_VALUE) {
                        transaction.id = (int) insertedId;
                    }
                    try {
                        if (transaction.type == 0 || transaction.type == 1) {
                            com.example.budgetapp.util.autotrack.MerchantCategoryMemory.remember(
                                    getApplication(), transaction.type, transaction.note,
                                    transaction.category, transaction.subCategory);
                        }
                    } catch (Throwable ignored) {
                    }
                    ok[0] = true;
                });
            } catch (Exception e) {
                ok[0] = false;
                failMsg[0] = (e instanceof SyncTxnAbortException && e.getMessage() != null)
                        ? e.getMessage() : "操作失败，数据未发生变更";
            }
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate(); // 事务完成后通知桌面小部件刷新
                com.example.budgetapp.util.SuperIslandNotifier.notifyRecordSaved(getApplication(), transaction);
            } else {
                showMainToastMessage(failMsg[0] != null ? failMsg[0] : "记账失败，请检查资产账户");
            }
            postBooleanResult(onResult, ok[0]);
        });
    }

    private static final class SyncTxnAbortException extends RuntimeException {
        SyncTxnAbortException(String message) {
            super(message);
        }
    }

    private static void postMainRunnable(Runnable action) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(action);
    }

    private static void postBooleanResult(Consumer<Boolean> callback, boolean ok) {
        if (callback != null) {
            postMainRunnable(() -> callback.accept(ok));
        }
    }

    private void showMainToastMessage(String message) {
        if (message == null || message.isEmpty()) return;
        Context app = getApplication();
        postMainRunnable(() -> com.example.budgetapp.util.BookkeepingToastHelper.showMessage(app, message));
    }

    /** 事务内查询账单是否被存钱计划存取明细引用（与 MCP 的 fail-closed 口径一致）。 */
    private static boolean isLinkedToSavingPlanInTx(AppDatabase db, int transactionId) {
        if (transactionId <= 0) return false;
        try (android.database.Cursor cursor = db.query(
                "SELECT COUNT(*) FROM saving_plan_entries WHERE transactionId = ?",
                new Object[]{transactionId})) {
            return cursor.moveToFirst() && cursor.getInt(0) > 0;
        } catch (Throwable t) {
            return true;
        }
    }

    // ================= 账单记录 (Transaction) 相关 =================

    public LiveData<List<Transaction>> getAllTransactions() {
        return allTransactions;
    }

    public LiveData<List<Transaction>> getSettledTransactionsByRangeLive(long start, long end) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getSettledTransactionsByRangeAndLedgerLive(
                        start, end, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    public LiveData<com.example.budgetapp.database.TransactionStatsSummary> getTransactionStatsSummaryLive() {
        return transactionDao.getTransactionStatsSummaryLive();
    }

    public void addTransaction(Transaction transaction) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (transaction.ledgerId <= 0L) {
                transaction.ledgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
            }
            transactionDao.insert(transaction);
            try {
                if (transaction != null && (transaction.type == 0 || transaction.type == 1)) {
                    com.example.budgetapp.util.autotrack.MerchantCategoryMemory.remember(
                            getApplication(), transaction.type, transaction.note,
                            transaction.category, transaction.subCategory);
                }
            } catch (Throwable ignored) {
            }
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.TRANSACTION);
            notifyWidgetUpdate(); // 【新增】
            com.example.budgetapp.util.SuperIslandNotifier.notifyRecordSaved(getApplication(), transaction);
        });
    }

    /**
     * 删除账单：在同一 Room 事务内按旧账单回退关联资产余额后再删除，避免“账单没了、余额还在扣”的漂移。
     * 规则与 revokeTransaction / BulkTransactionManager 保持一致：
     * 直连账户用 BulkBalanceRules.revertDelta，支出备注精确匹配负债账户名加回，收入备注匹配借出账户名加回，
     * 报销入账资产回滚，负债借入(3)/借出(4)的 targetObject 账户扣回。
     */
    public void deleteTransaction(Transaction transaction) {
        deleteTransaction(transaction, null);
    }

    /**
     * 删除账单并按原入账路径回退余额；onResult（可为 null）在主线程回调真实是否删除成功。
     * 关联存钱计划的账单拒绝绕过 SavingPlanManager 直接删除；type=2 仅在 transferBalanceApplied=true 时
     * 精确回退双边余额（转出/转入账户各自独立重查），导入或历史未确认转账不动余额。
     */
    public void deleteTransaction(Transaction transaction, Consumer<Boolean> onResult) {
        if (transaction == null || transaction.id <= 0) {
            postBooleanResult(onResult, false);
            return;
        }
        final int txId = transaction.id;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] deleted = {false};
            final String[] failMsg = {null};
            database.runInTransaction(() -> {
                Transaction tx = transactionDao.getByIdSync(txId);
                if (tx == null) return;
                if (isLinkedToSavingPlanInTx(database, tx.id)) {
                    failMsg[0] = "该账单已关联存钱计划，请到存钱计划页面处理";
                    return;
                }

                if (tx.type == 2) {
                    if (tx.transferBalanceApplied) {
                        TransferBalanceSync.revertBilateral(assetDao, tx);
                    }
                } else {
                    // 1. 己方直连资产账户回退（仅普通资产/负债/借出三种支持类型，与 applyAssetBalance 一致）
                    if (tx.assetId != 0) {
                        AssetAccount asset = assetDao.getAssetByIdSync(tx.assetId);
                        if (asset != null && com.example.budgetapp.batch.BulkBalanceRules.isSupportedAssetType(asset.type)) {
                            double delta = com.example.budgetapp.batch.BulkBalanceRules.revertDelta(asset.type, tx.type, tx.amount);
                            if (delta != 0.0) {
                                asset.amount += delta;
                                assetDao.update(asset);
                            }
                        }
                    }

                    // 2. 报销/退款已入账到资产的金额同步回滚
                    if (tx.type == 0 && tx.reimbursedAmount > 0.004 && tx.reimburseAssetId > 0) {
                        AssetAccount reimburseAsset = assetDao.getAssetByIdSync(tx.reimburseAssetId);
                        if (reimburseAsset != null) {
                            if (reimburseAsset.type == 0) {
                                reimburseAsset.amount -= tx.reimbursedAmount;
                            } else if (reimburseAsset.type == 1 || reimburseAsset.type == 2) {
                                reimburseAsset.amount += tx.reimbursedAmount;
                            }
                            assetDao.update(reimburseAsset);
                        }
                    }

                    // 3. 对方资产：负债借入(3)/借出(4) 扣回对应对象；收支备注精确匹配负债/借出账户名时加回
                    if (tx.type == 3 || tx.type == 4) {
                        if (tx.targetObject != null && !tx.targetObject.isEmpty()) {
                            int targetAssetType = (tx.type == 3) ? 1 : 2;
                            AssetAccount targetAccount = assetDao.getAssetByNameAndType(tx.targetObject, targetAssetType);
                            if (targetAccount != null) {
                                targetAccount.amount -= tx.amount;
                                if (targetAccount.amount <= 0.01) {
                                    assetDao.delete(targetAccount);
                                } else {
                                    assetDao.update(targetAccount);
                                }
                            }
                        }
                    } else if (tx.type == 0 && tx.note != null && !tx.note.isEmpty()) {
                        AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(tx.note, 1);
                        if (liabilityAccount != null) {
                            liabilityAccount.amount = com.example.budgetapp.batch.BulkBalanceRules
                                    .revertNoteLinkedBalance(liabilityAccount.amount, tx.amount);
                            assetDao.update(liabilityAccount);
                        }
                    } else if (tx.type == 1 && tx.note != null && !tx.note.isEmpty()) {
                        AssetAccount lentAccount = assetDao.getAssetByNameAndType(tx.note, 2);
                        if (lentAccount != null) {
                            lentAccount.amount = com.example.budgetapp.batch.BulkBalanceRules
                                    .revertNoteLinkedBalance(lentAccount.amount, tx.amount);
                            assetDao.update(lentAccount);
                        }
                    }
                }

                transactionDao.delete(tx);
                deleted[0] = true;
            });
            if (deleted[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate(); // 【新增】
                // 【向量分类】账单删除后同步删除对应样本（FR-6.5）
                try {
                    if (txId > 0) {
                        com.example.budgetapp.vector.VectorLearningQueue.get(getApplication())
                                .enqueueDelete(txId);
                    }
                } catch (Throwable ignored) {
                }
            } else {
                showMainToastMessage(failMsg[0] != null ? failMsg[0] : "账单不存在或已被删除");
            }
            postBooleanResult(onResult, deleted[0]);
        });
    }

    public void updateTransaction(Transaction transaction) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            // 【向量分类】先取旧值，判断分类是否被修改（FR-6）
            Transaction old = null;
            try {
                old = transactionDao.getByIdSync(transaction.id);
            } catch (Throwable ignored) {
            }
            transactionDao.update(transaction);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.TRANSACTION);
            notifyWidgetUpdate(); // 【新增】
            syncVectorSample(old, transaction);
        });
    }

    /**
     * 【增强】同步修改历史账单及对应的双边资产余额
     */
    public void updateTransactionWithAssetSync(Transaction oldTx, Transaction newTx) {
        updateTransactionWithAssetSync(oldTx, newTx, null);
    }

    /**
     * 通用修改账单并同步资产；onResult（可为 null）在主线程回调真实是否更新成功。
     * 以事务内重读的持久化旧行回退旧效果，再应用新效果后更新整行；任一步校验失败抛异常整事务回滚。
     * 旧/新任一为 type=2 时走精确双边回退/应用；两侧均非转账时保留原有收支/借还回退算法不变。
     */
    public void updateTransactionWithAssetSync(Transaction oldTx, Transaction newTx, Consumer<Boolean> onResult) {
        if (newTx == null || newTx.id <= 0) {
            postBooleanResult(onResult, false);
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] ok = {false};
            final String[] failMsg = {null};
            final Transaction[] oldPersistedHolder = new Transaction[1];
            try {
                database.runInTransaction(() -> {
                    Transaction persistedOld = transactionDao.getByIdSync(newTx.id);
                    if (persistedOld == null) {
                        throw new SyncTxnAbortException("账单不存在或已被删除");
                    }
                    if (isLinkedToSavingPlanInTx(database, persistedOld.id)) {
                        throw new SyncTxnAbortException("该账单已关联存钱计划，请到存钱计划页面处理");
                    }
                    oldPersistedHolder[0] = persistedOld;

                    if (persistedOld.type == 2 || newTx.type == 2) {
                        // 含转账任一侧：先回退旧的持久化效果，再应用新的效果
                        if (persistedOld.type == 2) {
                            if (persistedOld.transferBalanceApplied) {
                                TransferBalanceSync.revertBilateral(assetDao, persistedOld);
                            }
                        } else {
                            revertNonTransferSourceInTx(persistedOld);
                            revertNonTransferCounterpartyInTx(persistedOld);
                        }

                        if (newTx.type == 2) {
                            if (!TransferBalanceRules.isValidTransferLink(
                                    newTx.assetId, newTx.targetAssetId, newTx.amount)) {
                                throw new SyncTxnAbortException("转账需要不同的转出和转入账户，且金额大于 0");
                            }
                            AssetAccount from = assetDao.getAssetByIdSync(newTx.assetId);
                            AssetAccount to = assetDao.getAssetByIdSync(newTx.targetAssetId);
                            if (from == null || to == null) {
                                throw new SyncTxnAbortException("转账关联的资产账户不存在，请重新选择");
                            }
                            newTx.targetAmount = TransferBalanceRules.resolveTargetInAmount(
                                    newTx.targetAmount, newTx.amount);
                            newTx.transferBalanceApplied = true;
                            if (newTx.category == null || newTx.category.isEmpty()) {
                                newTx.category = "资产互转";
                            }
                            TransferBalanceSync.applyBilateral(assetDao, newTx);
                        } else {
                            newTx.transferBalanceApplied = false;
                            applyNonTransferSourceInTx(newTx);
                            applyNonTransferCounterpartyInTx(newTx);
                        }
                    } else {
                        newTx.transferBalanceApplied = false;
                        // 1. 处理己方支付账户（如微信、支付宝）的资产变更（与原实现完全一致）
                        if (persistedOld.assetId == newTx.assetId && persistedOld.assetId != 0) {
                            AssetAccount asset = assetDao.getAssetByIdSync(persistedOld.assetId);
                            if (asset != null) {
                                revertAssetBalance(asset, persistedOld); // 先撤回旧金额（按持久化值）
                                applyAssetBalance(asset, newTx);  // 再应用新金额
                                assetDao.update(asset);
                            }
                        } else {
                            revertNonTransferSourceInTx(persistedOld);
                            applyNonTransferSourceInTx(newTx);
                        }
                        revertNonTransferCounterpartyInTx(persistedOld);
                        applyNonTransferCounterpartyInTx(newTx);
                    }

                    // 最终更新数据库中的账单记录
                    transactionDao.update(newTx);
                    ok[0] = true;
                });
            } catch (Exception e) {
                ok[0] = false;
                failMsg[0] = (e instanceof SyncTxnAbortException && e.getMessage() != null)
                        ? e.getMessage() : "操作失败，数据未发生变更";
            }
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate(); // 【新增】事务完成后通知刷新
                Transaction oldForVector = oldPersistedHolder[0] != null ? oldPersistedHolder[0] : oldTx;
                syncVectorSample(oldForVector, newTx);
            } else {
                showMainToastMessage(failMsg[0] != null ? failMsg[0] : "账单更新失败");
            }
            postBooleanResult(onResult, ok[0]);
        });
    }

    private void revertNonTransferSourceInTx(Transaction oldTx) {
        if (oldTx.assetId != 0) {
            AssetAccount oldAsset = assetDao.getAssetByIdSync(oldTx.assetId);
            if (oldAsset != null) {
                revertAssetBalance(oldAsset, oldTx);
                assetDao.update(oldAsset);
            }
        }
    }

    private void applyNonTransferSourceInTx(Transaction newTx) {
        if (newTx.assetId != 0) {
            AssetAccount newAsset = assetDao.getAssetByIdSync(newTx.assetId);
            if (newAsset != null) {
                applyAssetBalance(newAsset, newTx);
                assetDao.update(newAsset);
            }
        }
    }

    private void revertNonTransferCounterpartyInTx(Transaction oldTx) {
        if (oldTx.type == 3 || oldTx.type == 4) {
            // 旧交易是负债借入或借出：减少对应账户金额
            if (oldTx.targetObject != null && !oldTx.targetObject.isEmpty()) {
                int oldTargetType = (oldTx.type == 3) ? 1 : 2;
                AssetAccount oldTargetAccount = assetDao.getAssetByNameAndType(oldTx.targetObject, oldTargetType);
                if (oldTargetAccount != null) {
                    oldTargetAccount.amount -= oldTx.amount;
                    if (oldTargetAccount.amount <= 0) {
                        oldTargetAccount.amount = 0;
                    }
                    assetDao.update(oldTargetAccount);
                }
            }
        } else if (oldTx.type == 0 && oldTx.note != null && !oldTx.note.isEmpty()) {
            // 旧交易是支出还款：撤回时增加负债
            AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(oldTx.note, 1);
            if (liabilityAccount != null) {
                liabilityAccount.amount += oldTx.amount;
                assetDao.update(liabilityAccount);
            }
        } else if (oldTx.type == 1 && oldTx.note != null && !oldTx.note.isEmpty()) {
            // 旧交易是收入收款：撤回时增加借出
            AssetAccount lentAccount = assetDao.getAssetByNameAndType(oldTx.note, 2);
            if (lentAccount != null) {
                lentAccount.amount += oldTx.amount;
                assetDao.update(lentAccount);
            }
        }
    }

    private void applyNonTransferCounterpartyInTx(Transaction newTx) {
        if (newTx.type == 3 || newTx.type == 4) {
            // 新交易是负债借入或借出：增加对应账户金额
            if (newTx.targetObject != null && !newTx.targetObject.isEmpty()) {
                int newTargetType = (newTx.type == 3) ? 1 : 2;
                AssetAccount newTargetAccount = assetDao.getAssetByNameAndType(newTx.targetObject, newTargetType);
                if (newTargetAccount == null) {
                    newTargetAccount = new AssetAccount(newTx.targetObject, newTx.amount, newTargetType);
                    assetDao.insert(newTargetAccount);
                } else {
                    newTargetAccount.amount += newTx.amount;
                    assetDao.update(newTargetAccount);
                }
            }
        } else if (newTx.type == 0 && newTx.note != null && !newTx.note.isEmpty()) {
            // 新交易是支出还款：减少负债
            AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(newTx.note, 1);
            if (liabilityAccount != null) {
                liabilityAccount.amount -= newTx.amount;
                if (liabilityAccount.amount <= 0) {
                    liabilityAccount.amount = 0;
                }
                assetDao.update(liabilityAccount);
            }
        } else if (newTx.type == 1 && newTx.note != null && !newTx.note.isEmpty()) {
            // 新交易是收入收款：减少借出
            AssetAccount lentAccount = assetDao.getAssetByNameAndType(newTx.note, 2);
            if (lentAccount != null) {
                lentAccount.amount -= newTx.amount;
                if (lentAccount.amount <= 0) {
                    lentAccount.amount = 0;
                }
                assetDao.update(lentAccount);
            }
        }
    }

    /**
     * 【向量分类】应用内修改分类后重新学习（FR-6）。
     *
     * 只改标签不重算向量；文本变了才重新 embedding。类型变成转账/借还时删除样本。
     */
    private void syncVectorSample(Transaction oldTx, Transaction newTx) {
        try {
            if (newTx != null && newTx.id > 0 && (newTx.type == 0 || newTx.type == 1)) {
                boolean memoryCatChanged = oldTx == null || !eq(oldTx.category, newTx.category);
                boolean memorySubChanged = oldTx == null || !eq(oldTx.subCategory, newTx.subCategory);
                if (memoryCatChanged || memorySubChanged) {
                    com.example.budgetapp.util.autotrack.MerchantCategoryMemory.remember(
                            getApplication(), newTx.type, newTx.note,
                            newTx.category, newTx.subCategory);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (newTx == null || newTx.id <= 0) return;
            if (!com.example.budgetapp.vector.VectorConfig.isEnabled(getApplication())) return;

            // 变成转账/借入/借出 → 不属于分类学习范围，删除样本
            if (newTx.type != 0 && newTx.type != 1) {
                com.example.budgetapp.vector.VectorLearningQueue.get(getApplication())
                        .enqueueDelete(newTx.id);
                return;
            }

            boolean catChanged = oldTx == null || !eq(oldTx.category, newTx.category);
            boolean subChanged = oldTx == null || !eq(oldTx.subCategory, newTx.subCategory);
            boolean textChanged = oldTx == null || !eq(oldTx.note, newTx.note);
            if (!catChanged && !subChanged && !textChanged) return;

            com.example.budgetapp.vector.VectorLearningQueue.get(getApplication())
                    .enqueueRelabel(newTx.id, newTx.note, newTx.type,
                            newTx.category, newTx.subCategory, textChanged);
        } catch (Throwable ignored) {
        }
    }

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }

    // 【增强】撤回账单对己方资产的影响 (兼容 0支出, 1收入, 3负债, 4借出)
    private void revertAssetBalance(AssetAccount asset, Transaction tx) {
        if (asset.type == 0) {
            // 普通资产账户：撤回支出(0)和借出(4)余额增加，撤回收入(1)和负债借入(3)余额减少
            if (tx.type == 0 || tx.type == 4) asset.amount += tx.amount;
            else if (tx.type == 1 || tx.type == 3) asset.amount -= tx.amount;
        } else if (asset.type == 1) {
            // 负债账户(信用卡)：撤回支出(0)和借出(4)负债减少，撤回收入(1)和负债借入(3)负债增加
            if (tx.type == 0 || tx.type == 4) asset.amount -= tx.amount;
            else if (tx.type == 1 || tx.type == 3) asset.amount += tx.amount;
        } else if (asset.type == 2) {
            // 借出账户：撤回支出(0)和借出(4)借出减少，撤回收入(1)和负债借入(3)借出增加（撤回还款）
            if (tx.type == 0 || tx.type == 4) asset.amount -= tx.amount;
            else if (tx.type == 1 || tx.type == 3) asset.amount += tx.amount;
        }
    }

    // 【增强】应用账单对己方资产的影响 (兼容 0支出, 1收入, 3负债, 4借出)
    private void applyAssetBalance(AssetAccount asset, Transaction tx) {
        if (asset.type == 0) {
            // 普通资产账户：支出(0)和借出(4)余额减少，收入(1)和负债借入(3)余额增加
            if (tx.type == 0 || tx.type == 4) asset.amount -= tx.amount;
            else if (tx.type == 1 || tx.type == 3) asset.amount += tx.amount;
        } else if (asset.type == 1) {
            // 负债账户(信用卡)：支出(0)和借出(4)负债增加，收入(1)和负债借入(3)负债减少（还债）
            if (tx.type == 0 || tx.type == 4) asset.amount += tx.amount;
            else if (tx.type == 1 || tx.type == 3) asset.amount -= tx.amount;
        } else if (asset.type == 2) {
            // 借出账户：支出(0)和借出(4)借出增加，收入(1)和负债借入(3)借出减少（对方还钱）
            if (tx.type == 0 || tx.type == 4) asset.amount += tx.amount;
            else if (tx.type == 1 || tx.type == 3) asset.amount -= tx.amount;
        }
    }

    /**
     * 定期存款到期结息：在单个事务内完成资格校验、显式幂等、余额更新与利息收入入账。
     * 理财账户（type=3）不经过 applyAssetBalance，因此这里直接把账户余额提升到预计到期金额，
     * 并以「账户 + 收益分类 + 到期说明」查重 + 余额是否已达预计到期金额双重防重复。
     * 结果通过主线程回调返回，调用方据此提示用户。
     */
    public void settleFixedDeposit(int assetId, Consumer<FixedDepositSettlement.Outcome> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final FixedDepositSettlement.Outcome[] result = {
                    FixedDepositSettlement.Outcome.notFound("定期存款账户不存在")};
            final boolean[] changed = {false};
            database.runInTransaction(() -> {
                AssetAccount account = assetDao.getAssetByIdSync(assetId);
                LocalDate today = LocalDate.now();
                if (account == null) {
                    result[0] = FixedDepositSettlement.Outcome.notFound("定期存款账户不存在");
                    return;
                }
                if (!FixedDepositSettlement.isEligible(account)) {
                    result[0] = FixedDepositSettlement.Outcome.notEligible("该账户不是已设置存入时间与存期的定期存款");
                    return;
                }
                if (!FixedDepositSettlement.isDue(account, today)) {
                    result[0] = FixedDepositSettlement.Outcome.notDue("尚未到期，暂不能结息");
                    return;
                }
                double interest = FixedDepositSettlement.interestOf(account);
                if (interest <= FixedDepositSettlement.EPSILON || FixedDepositSettlement.isAlreadySettled(account)) {
                    result[0] = FixedDepositSettlement.Outcome.alreadySettled("该定期已结息，无需重复操作");
                    return;
                }
                String note = FixedDepositSettlement.settlementNote(account);
                int existing = transactionDao.countFixedDepositSettlementSync(
                        assetId, FixedDepositSettlement.INTEREST_CATEGORY,
                        FixedDepositSettlement.INTEREST_SUBCATEGORY, note);
                if (existing > 0) {
                    // 已有同账户同到期日的利息收入：只补齐账户余额，不再重复记收入。
                    double repaired = FixedDepositSettlement.settledBalance(account);
                    if (repaired > account.amount + FixedDepositSettlement.EPSILON) {
                        account.amount = repaired;
                        account.updateTime = System.currentTimeMillis();
                        assetDao.update(account);
                        changed[0] = true;
                    }
                    result[0] = FixedDepositSettlement.Outcome.alreadySettled("该定期已结息，无需重复操作");
                    return;
                }
                long ledgerId;
                try {
                    long candidate = LedgerManager.resolveInAppDefaultTargetLedgerIdSync(getApplication());
                    com.example.budgetapp.database.LedgerEntity targetLedger = database.ledgerDao().getLedgerByIdSync(candidate);
                    ledgerId = (targetLedger != null && targetLedger.isNormalMode())
                            ? candidate
                            : LedgerManager.getDefaultLedgerIdSync(getApplication());
                } catch (Throwable t) {
                    ledgerId = 1L;
                }
                Transaction tx = FixedDepositSettlement.buildInterestTransaction(
                        account, System.currentTimeMillis(), ledgerId);
                // type=3 理财账户不走 applyAssetBalance：本金 + 利息直接落到 expectedReturn。
                account.amount = FixedDepositSettlement.settledBalance(account);
                account.updateTime = System.currentTimeMillis();
                assetDao.update(account);
                int txId = (int) transactionDao.insertAndReturnId(tx);
                result[0] = FixedDepositSettlement.Outcome.settled(interest, txId,
                        String.format(java.util.Locale.CHINA, "到期结息完成，利息 %.2f 元已计入收入", interest));
                changed[0] = true;
            });
            if (changed[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate();
            }
            if (callback != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.accept(result[0]));
            }
        });
    }

    // ================= 资产账户 (Asset) 相关 =================

    public LiveData<List<AssetAccount>> getAllAssets() {
        return allAssets;
    }

    public void addAsset(AssetAccount asset) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                // 新账户排到当前列表末尾，不打乱用户已经调整好的顺序
                asset.sortOrder = assetDao.getMaxSortOrder() + 1;
                assetDao.insert(asset);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.ASSET);
        });
    }

    /** 整体重写资产账户顺序（按传入列表依次写入 sortOrder = 0..n-1）。 */
    public void updateAssetSortOrders(List<AssetAccount> orderedAccounts) {
        if (orderedAccounts == null || orderedAccounts.isEmpty()) return;
        final List<Integer> ids = new ArrayList<>();
        for (AssetAccount account : orderedAccounts) {
            if (account != null) ids.add(account.id);
        }
        if (ids.isEmpty()) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                for (int i = 0; i < ids.size(); i++) {
                    assetDao.updateAssetSortOrder(ids.get(i), i);
                }
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.ASSET);
        });
    }

    public void updateAsset(AssetAccount asset) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            assetDao.update(asset);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.ASSET);
        });
    }

    public void deleteAsset(AssetAccount asset) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                if (asset != null && asset.type == 3) {
                    // 理财账户删除时一并清理买卖台账，避免留下无归属的成本记录
                    com.example.budgetapp.investment.InvestmentTradeManager
                            .deleteTradesForAccountSync(database, asset.id);
                }
                assetDao.delete(asset);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.ASSET, LedgerChangeEvent.INVESTMENT);
        });
    }

    // ================= 预算目标 (Goal) 相关 =================

    public LiveData<List<Goal>> getAllGoals() {
        return allGoals;
    }

    public void insertGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.insert(goal);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.GOAL);
        });
    }

    public void deleteGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.delete(goal);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.GOAL);
        });
    }

    /**
     * 设置唯一优先目标
     * 逻辑：清空之前所有的优先标记，将当前目标设为优先
     */
    public void setPriorityGoal(Goal goal) {
        if (goal == null) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                goalDao.clearPriorities(); // 先将所有目标的 isPriority 设为 0
                goal.isPriority = true;
                goalDao.update(goal); // 更新当前目标的优先状态
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.GOAL);
        });
    }

    // ================= 业务逻辑：撤回与自动续费 =================

    /**
     * 【增强】撤回账单功能
     * @param transaction 要删除的账单
     * @param targetAssetId 关联要恢复余额的己方资产ID
     */
    public void revokeTransaction(Transaction transaction, int targetAssetId) {
        revokeTransaction(transaction, targetAssetId, null);
    }

    /**
     * 撤回账单并还原资产；onResult（可为 null）在主线程回调真实是否撤回成功。
     * 关联存钱计划的账单拒绝直接撤回；type=2 仅在 transferBalanceApplied=true 时精确回退双边余额。
     */
    public void revokeTransaction(Transaction transaction, int targetAssetId, Consumer<Boolean> onResult) {
        if (transaction == null || transaction.id <= 0) {
            postBooleanResult(onResult, false);
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] revoked = new boolean[]{false};
            final String[] failMsg = {null};
            database.runInTransaction(() -> {
                // 1. 事务内重查持久化行并按删除行数防并发双退
                Transaction persisted = transactionDao.getByIdSync(transaction.id);
                if (persisted == null) return;
                if (isLinkedToSavingPlanInTx(database, persisted.id)) {
                    failMsg[0] = "该账单已关联存钱计划，请到存钱计划页面处理";
                    return;
                }
                if (transactionDao.deleteByIdAndCount(persisted.id) <= 0) return;
                revoked[0] = true;

                // 2. 撤回己方支付账户余额 (如微信、支付宝)
                if (persisted.type == 2) {
                    if (persisted.transferBalanceApplied) {
                        TransferBalanceSync.revertBilateral(assetDao, persisted);
                    }
                } else {
                    int effectiveAssetId = targetAssetId != 0 ? targetAssetId : persisted.assetId;
                    if (effectiveAssetId != 0) {
                        AssetAccount asset = assetDao.getAssetByIdSync(effectiveAssetId);
                        if (asset != null) {
                            if (asset.type == 0) {
                                // 普通资产账户：撤回支出(0)或借出(4)余额增加，撤回收入(1)或负债借入(3)余额减少
                                if (persisted.type == 0 || persisted.type == 4) asset.amount += persisted.amount;
                                else if (persisted.type == 1 || persisted.type == 3) asset.amount -= persisted.amount;
                            } else if (asset.type == 1) {
                                // 负债账户(信用卡)：撤回支出(0)/借出(4)负债减少，撤回收入(1)/借入(3)负债增加
                                if (persisted.type == 0 || persisted.type == 4) asset.amount -= persisted.amount;
                                else if (persisted.type == 1 || persisted.type == 3) asset.amount += persisted.amount;
                            } else if (asset.type == 2) {
                                // 借出账户：撤回支出(0)/借出(4)借出减少，撤回收入(1)/借入(3)借出增加（撤回还款）
                                if (persisted.type == 0 || persisted.type == 4) asset.amount -= persisted.amount;
                                else if (persisted.type == 1 || persisted.type == 3) asset.amount += persisted.amount;
                            }
                            assetDao.update(asset);
                        }
                    }
                }

                // 2b. 若该支出已存在报销/退款抵扣并入账到资产，撤回时同步回滚该入账资产余额
                if (persisted.type == 0 && persisted.reimbursedAmount > 0.004 && persisted.reimburseAssetId > 0) {
                    AssetAccount reimburseAsset = assetDao.getAssetByIdSync(persisted.reimburseAssetId);
                    if (reimburseAsset != null) {
                        if (reimburseAsset.type == 0) {
                            reimburseAsset.amount -= persisted.reimbursedAmount;
                        } else if (reimburseAsset.type == 1 || reimburseAsset.type == 2) {
                            reimburseAsset.amount += persisted.reimbursedAmount;
                        }
                        assetDao.update(reimburseAsset);
                    }
                }

                // 3. 撤回对方资产 (负债/借出对象) 并自动删除归零账户
                if (persisted.type == 3 || persisted.type == 4) {
                    // 撤回负债借入或借出：减少对应账户金额
                    if (persisted.targetObject != null && !persisted.targetObject.isEmpty()) {
                        int targetAssetType = (persisted.type == 3) ? 1 : 2; // 3->负债区(1), 4->借出区(2)
                        AssetAccount targetAccount = assetDao.getAssetByNameAndType(persisted.targetObject, targetAssetType);
                        if (targetAccount != null) {
                            // 撤回时，扣除这笔交易带来的欠款/借出金额
                            targetAccount.amount -= persisted.amount;

                            // 【预期效果实现】：如果撤回后，该对象欠款/借款金额归零（处理浮点精度 <= 0.01），则直接删除该资产
                            if (targetAccount.amount <= 0.01) {
                                assetDao.delete(targetAccount);
                            } else {
                                assetDao.update(targetAccount);
                            }
                        }
                    }
                } else if (persisted.type == 0 && persisted.note != null && !persisted.note.isEmpty()) {
                    // 撤回支出还款：增加负债
                    AssetAccount liabilityAccount = assetDao.getAssetByNameAndType(persisted.note, 1);
                    if (liabilityAccount != null) {
                        liabilityAccount.amount += persisted.amount;
                        assetDao.update(liabilityAccount);
                    }
                } else if (persisted.type == 1 && persisted.note != null && !persisted.note.isEmpty()) {
                    // 撤回收入收款：增加借出
                    AssetAccount lentAccount = assetDao.getAssetByNameAndType(persisted.note, 2);
                    if (lentAccount != null) {
                        lentAccount.amount += persisted.amount;
                        assetDao.update(lentAccount);
                    }
                }
            });
            if (revoked[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate(); // 【新增】撤回完成后通知刷新
            } else if (failMsg[0] != null) {
                showMainToastMessage(failMsg[0]);
            }
            postBooleanResult(onResult, revoked[0]);
        });
    }

    // ================= 我的大件 (BigItem) 相关 =================

    public LiveData<List<BigItem>> getAllBigItems() {
        return allBigItems;
    }

    public void insertBigItem(BigItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            bigItemDao.insert(item);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.BIG_ITEM);
        });
    }

    public void updateBigItem(BigItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            bigItemDao.update(item);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.BIG_ITEM);
        });
    }

    public void deleteBigItem(BigItem item) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            bigItemDao.delete(item);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.BIG_ITEM);
        });
    }

    /**
     * 记一笔并同步创建关联大件（原支出与大件卡片原子写入，自动绑定 linkedTransactionId）
     */
    public void addTransactionWithAssetSyncAndBigItem(Transaction transaction, BigItem optionalBigItem) {
        if (optionalBigItem == null) {
            addTransactionWithAssetSync(transaction);
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                if (transaction.assetId != 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(transaction.assetId);
                    if (asset != null) {
                        applyAssetBalance(asset, transaction);
                        assetDao.update(asset);
                    }
                }
                if (transaction.ledgerId <= 0L) {
                    transaction.ledgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
                }
                long newTxId = transactionDao.insertAndReturnId(transaction);
                optionalBigItem.linkedTransactionId = (int) newTxId;
                bigItemDao.insert(optionalBigItem);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET, LedgerChangeEvent.BIG_ITEM);
            notifyWidgetUpdate();
        });
    }

    // ================= 报销与退款抵扣相关 =================

    public LiveData<List<Transaction>> getPendingReimburseTransactionsLive() {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getPendingReimburseTransactionsByLedgerLive(
                        ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    public LiveData<List<Transaction>> getReimburseHistoryTransactionsLive() {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getReimburseHistoryTransactionsByLedgerLive(
                        ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 对支出账单发起报销或退款抵扣（支持部分抵扣与多次追加抵扣），同步增加入账资产余额（或减少信用卡负债）。
     */
    public void applyReimbursement(int txId, double deltaAmount, int targetAssetId, long reimburseTime, Consumer<Boolean> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] ok = {false};
            database.runInTransaction(() -> {
                Transaction tx = transactionDao.getByIdSync(txId);
                if (tx == null || tx.type != 0 || deltaAmount <= 0.004) {
                    return;
                }
                double remaining = tx.getRemainingReimbursableAmount();
                if (remaining <= 0.004) {
                    return;
                }
                double actualDelta = Math.min(deltaAmount, remaining);
                double newReimbursed = tx.reimbursedAmount + actualDelta;
                if (tx.amount - newReimbursed <= 0.005) {
                    newReimbursed = tx.amount;
                    tx.reimburseStatus = Transaction.REIMBURSE_DONE;
                } else {
                    if (tx.reimburseStatus == Transaction.REIMBURSE_NONE) {
                        tx.reimburseStatus = Transaction.REIMBURSE_DONE;
                    }
                }
                tx.reimbursedAmount = newReimbursed;
                tx.reimburseTime = reimburseTime > 0L ? reimburseTime : System.currentTimeMillis();
                if (targetAssetId > 0) {
                    tx.reimburseAssetId = targetAssetId;
                    AssetAccount asset = assetDao.getAssetByIdSync(targetAssetId);
                    if (asset != null) {
                        if (asset.type == 0) {
                            asset.amount += actualDelta;
                        } else if (asset.type == 1 || asset.type == 2) {
                            asset.amount = Math.max(0.0, asset.amount - actualDelta);
                        }
                        assetDao.update(asset);
                    }
                }
                transactionDao.update(tx);
                ok[0] = true;
            });
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET, LedgerChangeEvent.REIMBURSEMENT);
                notifyWidgetUpdate();
            }
            if (callback != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.accept(ok[0]));
            }
        });
    }

    /**
     * 撤销某笔支出的全部报销/退款抵扣，同步回滚入账资产余额。
     */
    public void revokeReimbursement(int txId, boolean revertToPending, Consumer<Boolean> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] ok = {false};
            database.runInTransaction(() -> {
                Transaction tx = transactionDao.getByIdSync(txId);
                if (tx == null || tx.type != 0) {
                    return;
                }
                double prevReimbursed = tx.reimbursedAmount;
                int prevAssetId = tx.reimburseAssetId;
                if (prevReimbursed > 0.004 && prevAssetId > 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(prevAssetId);
                    if (asset != null) {
                        if (asset.type == 0) {
                            asset.amount -= prevReimbursed;
                        } else if (asset.type == 1 || asset.type == 2) {
                            asset.amount += prevReimbursed;
                        }
                        assetDao.update(asset);
                    }
                }
                tx.reimbursedAmount = 0.0;
                tx.reimburseTime = 0L;
                tx.reimburseAssetId = 0;
                tx.reimburseStatus = revertToPending ? Transaction.REIMBURSE_PENDING : Transaction.REIMBURSE_NONE;
                transactionDao.update(tx);
                ok[0] = true;
            });
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET, LedgerChangeEvent.REIMBURSEMENT);
                notifyWidgetUpdate();
            }
            if (callback != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.accept(ok[0]));
            }
        });
    }

    /**
     * 把一笔已入账的退款流水手动抵扣到历史原单（用户确认后的「疑似原单」一键抵扣）。
     *
     * 与 {@link #applyReimbursement} 的差别：退款流水本身入账时已经同步过资产，
     * 这里只写原单的 reimbursedAmount / reimburseStatus，绝不再动任何账户余额，避免重复加钱。
     * 同时把作为收入入账的退款流水标记为「不计收支统计」，防止原单减免与退款收入双重计提。
     */
    public void offsetRefundToOriginal(int originalTxId, int refundTxId, double amount, Consumer<Boolean> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] ok = {false};
            database.runInTransaction(() -> {
                Transaction original = transactionDao.getByIdSync(originalTxId);
                if (original == null || original.type != 0 || !original.isSettled) {
                    return;
                }
                double remaining = original.getRemainingReimbursableAmount();
                if (remaining <= 0.004) {
                    return;
                }
                double actual = Math.min(Math.max(0.0, amount), remaining);
                if (actual <= 0.004) {
                    return;
                }
                double newReimbursed = original.reimbursedAmount + actual;
                if (original.amount - newReimbursed <= 0.005) {
                    newReimbursed = original.amount;
                    original.reimburseStatus = Transaction.REIMBURSE_DONE;
                } else if (original.reimburseStatus == Transaction.REIMBURSE_NONE) {
                    original.reimburseStatus = Transaction.REIMBURSE_DONE;
                }
                original.reimbursedAmount = newReimbursed;
                original.reimburseTime = System.currentTimeMillis();
                transactionDao.update(original);

                if (refundTxId > 0 && refundTxId != originalTxId) {
                    Transaction refund = transactionDao.getByIdSync(refundTxId);
                    if (refund != null && refund.type == 1 && !refund.excludeFromStats) {
                        refund.excludeFromStats = true;
                        transactionDao.update(refund);
                    }
                }
                ok[0] = true;
            });
            if (ok[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.REIMBURSEMENT);
                notifyWidgetUpdate();
            }
            postBooleanResult(callback, ok[0]);
        });
    }

    /**
     * 记录一笔理财买入 / 卖出（单事务：台账 + 移动加权成本 + 持仓 JSON + 账户金额）。
     */
    public void recordInvestmentTrade(com.example.budgetapp.database.InvestmentTrade trade,
                                      Consumer<com.example.budgetapp.investment.InvestmentTradeManager.Outcome> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            com.example.budgetapp.investment.InvestmentTradeManager.Outcome outcome =
                    com.example.budgetapp.investment.InvestmentTradeManager.recordTradeSync(database, trade);
            if (outcome.ok) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.INVESTMENT, LedgerChangeEvent.ASSET, LedgerChangeEvent.TRANSACTION);
                notifyWidgetUpdate();
            }
            postOutcome(callback, outcome);
        });
    }

    /**
     * 删除一笔理财台账，并按剩余台账重算持仓与账户金额。
     */
    public void deleteInvestmentTrade(int tradeId,
                                      Consumer<com.example.budgetapp.investment.InvestmentTradeManager.Outcome> callback) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            com.example.budgetapp.investment.InvestmentTradeManager.Outcome outcome =
                    com.example.budgetapp.investment.InvestmentTradeManager.deleteTradeSync(database, tradeId);
            if (outcome.ok) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.INVESTMENT, LedgerChangeEvent.ASSET, LedgerChangeEvent.TRANSACTION);
                notifyWidgetUpdate();
            }
            postOutcome(callback, outcome);
        });
    }

    private static void postOutcome(Consumer<com.example.budgetapp.investment.InvestmentTradeManager.Outcome> callback,
                                    com.example.budgetapp.investment.InvestmentTradeManager.Outcome outcome) {
        if (callback == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.accept(outcome));
    }

    public void updateGoal(Goal goal) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            goalDao.update(goal);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.GOAL);
        });
    }
    /**
     * 处理自动续费扣款逻辑
     */
    public void processAutoRenewal(RenewalItem renewal, int assetId) {
        if (renewal == null || renewal.amount <= 0) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] processed = new boolean[]{false};
            database.runInTransaction(() -> {
                AssetAccount asset = assetDao.getAssetByIdSync(assetId);
                boolean canProcess = false;
                if (asset != null) {
                    if (asset.type == 0 && asset.amount >= renewal.amount) {
                        asset.amount -= renewal.amount;
                        canProcess = true;
                    } else if (asset.type == 1 || asset.type == 2) { // 【修改这里】兼容借出
                        asset.amount += renewal.amount;
                        canProcess = true;
                    }
                }

                if (canProcess) {
                    assetDao.update(asset);
                    // 生成对应的账单明细
                    Transaction transaction = new Transaction();
                    transaction.amount = renewal.amount;
                    transaction.type = 0;
                    transaction.category = "自动续费";
                    transaction.note = "项目: " + renewal.object;
                    transaction.date = System.currentTimeMillis();
                    transaction.assetId = assetId;
                    transaction.currencySymbol = (asset.currencySymbol != null && !asset.currencySymbol.isEmpty())
                            ? asset.currencySymbol : "¥";
                    transaction.ledgerId = com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(getApplication());
                    com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                    transactionDao.insert(transaction);
                    processed[0] = true;
                }
            });
            if (processed[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate(); // 【新增】
            }
        });
    }

    // ================= 业务逻辑：撤回与自动续费 =================
    // (在 ViewModel 中新增转移方法)

    /**
     * 资产转移：处理余额增减（包含优惠逻辑和货币转换），并生成一条转账记录
     */
    public void transferAsset(AssetAccount fromAccount, AssetAccount toAccount, double amount, double discount, String note) {
        // 优惠（立减金）抵扣后实付必须大于 0：减到 0 元时拒绝入账，避免生成 0 元账单
        if (fromAccount == null || toAccount == null) return;
        if (fromAccount.id == toAccount.id && fromAccount.id > 0) return;
        if (!TransferDiscountRules.canApplyDiscount(amount, discount)) return;
        final int fromId = fromAccount.id;
        final int toId = toAccount.id;
        final String safeNote = note == null ? "" : note;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] transferred = new boolean[]{false};
            database.runInTransaction(() -> {
                // 事务内按 ID 重新读取最新账户状态，避免直接修改 UI 陈旧对象导致并发丢更新
                AssetAccount dbFrom = assetDao.getAssetByIdSync(fromId);
                AssetAccount dbTo = assetDao.getAssetByIdSync(toId);
                if (dbFrom == null || dbTo == null || dbFrom.id == dbTo.id) return;

                double actualDeduct = amount - discount;
                if (!TransferBalanceRules.isValidTransferLink(dbFrom.id, dbTo.id, actualDeduct)) return;
                String fromCurrencySymbol = (dbFrom.currencySymbol != null && !dbFrom.currencySymbol.isEmpty())
                        ? dbFrom.currencySymbol : "¥";
                String toCurrencySymbol = (dbTo.currencySymbol != null && !dbTo.currencySymbol.isEmpty())
                        ? dbTo.currencySymbol : "¥";
                long defaultLedgerId = com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(getApplication());

                // 【新增】货币转换逻辑
                SharedPreferences prefs = getApplication().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE);
                boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
                boolean singleCurrencyMode = prefs.getBoolean("single_currency_mode", false);

                if (isCurrencyEnabled && singleCurrencyMode) {
                    String fromCurrencyCode = getCurrencyCode(fromCurrencySymbol);
                    String toCurrencyCode = getCurrencyCode(toCurrencySymbol);

                    if (!fromCurrencyCode.equals(toCurrencyCode)) {
                        com.example.budgetapp.util.ExchangeRateManager rateManager =
                                new com.example.budgetapp.util.ExchangeRateManager(getApplication());
                        double convertedAmount = convertAmountSync(rateManager, amount, fromCurrencyCode, toCurrencyCode);
                        if (!Double.isFinite(convertedAmount) || convertedAmount <= 0) return;

                        if (dbFrom.type == 1) {
                            dbFrom.amount += actualDeduct;
                        } else {
                            dbFrom.amount -= actualDeduct;
                        }
                        if (dbTo.type == 1) {
                            dbTo.amount -= convertedAmount;
                        } else {
                            dbTo.amount += convertedAmount;
                        }

                        assetDao.update(dbFrom);
                        assetDao.update(dbTo);

                        Transaction transaction = new Transaction();
                        transaction.amount = actualDeduct;
                        transaction.type = 2;
                        transaction.category = "资产互转";
                        transaction.currencySymbol = fromCurrencySymbol;
                        transaction.ledgerId = defaultLedgerId;

                        String noteContent = dbFrom.name + "(" + fromCurrencySymbol + String.format("%.2f", amount) + ") -> "
                                + dbTo.name + "(" + toCurrencySymbol + String.format("%.2f", convertedAmount) + ")";
                        if (discount > 0) {
                            noteContent += " (优惠:" + discount + ")";
                        }
                        transaction.note = noteContent + (safeNote.isEmpty() ? "" : " | 备注: " + safeNote);
                        transaction.date = System.currentTimeMillis();
                        transaction.assetId = dbFrom.id;
                        transaction.targetAssetId = dbTo.id;
                        transaction.targetAmount = convertedAmount;
                        transaction.transferBalanceApplied = true;

                        com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                        transactionDao.insert(transaction);
                        transferred[0] = true;
                        return;
                    }
                }

                // 相同货币或未启用货币转换
                if (dbFrom.type == 1) {
                    dbFrom.amount += actualDeduct;
                } else {
                    dbFrom.amount -= actualDeduct;
                }
                if (dbTo.type == 1) {
                    dbTo.amount -= amount;
                } else {
                    dbTo.amount += amount;
                }

                assetDao.update(dbFrom);
                assetDao.update(dbTo);

                Transaction transaction = new Transaction();
                transaction.amount = actualDeduct;
                transaction.type = 2;
                transaction.category = "资产互转";
                transaction.currencySymbol = fromCurrencySymbol;
                transaction.ledgerId = defaultLedgerId;

                String noteContent = dbFrom.name + " -> " + dbTo.name;
                if (discount > 0) {
                    noteContent += " (账单:" + amount + " 优惠:" + discount + ")";
                }
                transaction.note = noteContent + (safeNote.isEmpty() ? "" : " | 备注: " + safeNote);
                transaction.date = System.currentTimeMillis();
                transaction.assetId = dbFrom.id;
                transaction.targetAssetId = dbTo.id;
                transaction.targetAmount = amount;
                transaction.transferBalanceApplied = true;

                transactionDao.insert(transaction);
                transferred[0] = true;
            });
            if (transferred[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate();
            }
        });
    }

    /**
     * 带手续费的资产转移：双边余额更新、转账流水（及可选手续费支出）同事务完成。
     * feeSeparateExpense=false（默认）：手续费从转账金额中扣除，转入实到 amount - fee；
     * feeSeparateExpense=true：手续费另记一笔转出账户支出，转入全额到账。
     */
    public void transferAssetWithFee(AssetAccount fromAccount, AssetAccount toAccount,
                                     double amount, double fee, boolean feeSeparateExpense, String note) {
        if (fromAccount == null || toAccount == null) return;
        if (fromAccount.id == toAccount.id && fromAccount.id > 0) return;
        com.example.budgetapp.util.TransferFeeCalculator.Result calc =
                com.example.budgetapp.util.TransferFeeCalculator.compute(amount, fee, !feeSeparateExpense);
        if (calc.error != null) return;
        if (fee <= 0.0 && !feeSeparateExpense) {
            transferAsset(fromAccount, toAccount, amount, 0.0, note);
            return;
        }
        final int fromId = fromAccount.id;
        final int toId = toAccount.id;
        final String safeNote = note == null ? "" : note;
        final double finalAmount = com.example.budgetapp.util.TransferFeeCalculator.round2(amount);
        final double finalFee = calc.fee;
        final boolean separate = feeSeparateExpense;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final boolean[] transferred = new boolean[]{false};
            database.runInTransaction(() -> {
                AssetAccount dbFrom = assetDao.getAssetByIdSync(fromId);
                AssetAccount dbTo = assetDao.getAssetByIdSync(toId);
                if (dbFrom == null || dbTo == null || dbFrom.id == dbTo.id) return;

                // 转出账户总流出：扣除模式下即转账金额；另记模式下为转账金额 + 手续费
                double sourceOutflow = separate ? calc.totalOutflow : finalAmount;
                // 转入账户基准入账金额：扣除模式下为 amount - fee；另记模式下为全额
                double creditBase = separate ? finalAmount : calc.actualReceived;
                if (!TransferBalanceRules.isValidTransferLink(dbFrom.id, dbTo.id, sourceOutflow)) return;
                if (creditBase <= 0.0) return;

                String fromCurrencySymbol = (dbFrom.currencySymbol != null && !dbFrom.currencySymbol.isEmpty())
                        ? dbFrom.currencySymbol : "¥";
                String toCurrencySymbol = (dbTo.currencySymbol != null && !dbTo.currencySymbol.isEmpty())
                        ? dbTo.currencySymbol : "¥";
                long defaultLedgerId = com.example.budgetapp.util.LedgerManager.getDefaultLedgerIdSync(getApplication());

                SharedPreferences prefs = getApplication().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE);
                boolean isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
                boolean singleCurrencyMode = prefs.getBoolean("single_currency_mode", false);
                double convertedCredit = creditBase;
                boolean crossCurrency = false;
                if (isCurrencyEnabled && singleCurrencyMode) {
                    String fromCode = getCurrencyCode(fromCurrencySymbol);
                    String toCode = getCurrencyCode(toCurrencySymbol);
                    if (!fromCode.equals(toCode)) {
                        com.example.budgetapp.util.ExchangeRateManager rateManager =
                                new com.example.budgetapp.util.ExchangeRateManager(getApplication());
                        double converted = convertAmountSync(rateManager, creditBase, fromCode, toCode);
                        if (!Double.isFinite(converted) || converted <= 0) return;
                        convertedCredit = converted;
                        crossCurrency = true;
                    }
                }

                if (dbFrom.type == 1) {
                    dbFrom.amount += sourceOutflow;
                } else {
                    dbFrom.amount -= sourceOutflow;
                }
                if (dbTo.type == 1) {
                    dbTo.amount -= convertedCredit;
                } else {
                    dbTo.amount += convertedCredit;
                }
                assetDao.update(dbFrom);
                assetDao.update(dbTo);

                Transaction transaction = new Transaction();
                transaction.amount = sourceOutflow;
                transaction.type = 2;
                transaction.category = "资产互转";
                transaction.currencySymbol = fromCurrencySymbol;
                transaction.ledgerId = defaultLedgerId;
                StringBuilder noteContent = new StringBuilder();
                noteContent.append("转出 ").append(String.format(java.util.Locale.CHINA, "%.2f", sourceOutflow))
                        .append("，实到 ").append(String.format(java.util.Locale.CHINA, "%.2f", convertedCredit))
                        .append("，手续费 ").append(String.format(java.util.Locale.CHINA, "%.2f", finalFee));
                if (finalFee > 0) {
                    noteContent.append(String.format(java.util.Locale.CHINA, " (%.2f‱)",
                            com.example.budgetapp.util.TransferFeeCalculator.effectiveRateBps(finalAmount, finalFee)));
                }
                if (crossCurrency) {
                    noteContent.append(" [").append(fromCurrencySymbol).append("→").append(toCurrencySymbol).append("]");
                }
                transaction.note = noteContent
                        + (safeNote.isEmpty() ? "" : " | 备注: " + safeNote);
                transaction.date = System.currentTimeMillis();
                transaction.assetId = dbFrom.id;
                transaction.targetAssetId = dbTo.id;
                transaction.targetAmount = convertedCredit;
                transaction.transferBalanceApplied = true;
                com.example.budgetapp.util.TagManager.autoPopulateTagsIfNeeded(getApplication(), transaction);
                transactionDao.insert(transaction);

                if (separate && finalFee > 0.004) {
                    Transaction feeTx = new Transaction();
                    feeTx.date = transaction.date;
                    feeTx.type = 0;
                    feeTx.category = "转账手续费";
                    feeTx.subCategory = "";
                    feeTx.amount = finalFee;
                    feeTx.currencySymbol = fromCurrencySymbol;
                    feeTx.assetId = dbFrom.id;
                    feeTx.ledgerId = defaultLedgerId;
                    feeTx.note = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                            .format(new java.util.Date(transaction.date));
                    feeTx.remark = "转账手续费 · " + dbFrom.name + " → " + dbTo.name
                            + (safeNote.isEmpty() ? "" : "（" + safeNote + "）");
                    feeTx.excludeFromBudget = true;
                    feeTx.excludeFromStats = false;
                    transactionDao.insert(feeTx);
                }
                transferred[0] = true;
            });
            if (transferred[0]) {
                com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
                notifyLedgerChanged(LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET);
                notifyWidgetUpdate();
            }
        });
    }

    /**
     * 同步获取汇率并转换金额（从缓存），拦截非正汇率防止除零产生 Infinity/NaN
     */
    private double convertAmountSync(com.example.budgetapp.util.ExchangeRateManager rateManager,
                                     double amount, String fromCurrency, String toCurrency) {
        if (fromCurrency.equals(toCurrency)) {
            return amount;
        }

        SharedPreferences ratePrefs = getApplication().getSharedPreferences("exchange_rate_prefs", android.content.Context.MODE_PRIVATE);
        try {
            String ratesJson = ratePrefs.getString("rates_json", "{}");
            String baseCurrency = ratePrefs.getString("base_currency", "");

            org.json.JSONObject rates = new org.json.JSONObject(ratesJson);

            if (baseCurrency.equals(fromCurrency) && rates.has(toCurrency)) {
                double rate = rates.getDouble(toCurrency);
                if (Double.isFinite(rate) && rate > 0) return amount * rate;
            } else if (baseCurrency.equals(toCurrency) && rates.has(fromCurrency)) {
                double rate = rates.getDouble(fromCurrency);
                if (Double.isFinite(rate) && rate > 0) return amount / rate;
            } else if (rates.has(fromCurrency) && rates.has(toCurrency)) {
                double fromRate = rates.getDouble(fromCurrency);
                double toRate = rates.getDouble(toCurrency);
                if (Double.isFinite(fromRate) && fromRate > 0 && Double.isFinite(toRate) && toRate > 0) {
                    return amount * (toRate / fromRate);
                }
            }
        } catch (Exception e) {
            android.util.Log.e("FinanceViewModel", "Error converting currency", e);
        }

        return amount;
    }

    /**
     * 将货币符号转换为货币代码（统一委托 CurrencyUtils，修复日元 JP¥ 与瑞郎 CHF 映射错误）
     */
    private String getCurrencyCode(String symbol) {
        return com.example.budgetapp.util.CurrencyUtils.symbolToCode(symbol);
    }
// ================= 新增：动态按需加载 API =================

    /**
     * Fragment 调用此方法设置当前要查看的时间范围
     */
    public void setDateRange(long startMillis, long endMillis) {
        currentRangeFilter.setValue(new long[]{startMillis, endMillis});
    }

    /**
     * Fragment 观察此 LiveData 获取按需加载的账单数据
     */
    public LiveData<List<Transaction>> getRangeTransactions() {
        return rangeTransactions;
    }

    public LiveData<List<Transaction>> observeTransactionsInRange(long startMillis, long endMillis) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getTransactionsByRangeAndLedgerLive(
                        startMillis, endMillis, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 直接获取指定时间段的总收支（用于顶部面板统计）
     */
    public LiveData<Double> getTotalAmountByType(long start, long end, int type) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getTotalAmountByTypeAndLedgerLive(
                        start, end, type, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 获取指定时间段的加班总金额
     */
    public LiveData<Double> getOvertimeTotalAmount(long start, long end) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId ->
                transactionDao.getOvertimeTotalAmountAndLedgerLive(
                        start, end, ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID
                )
        );
    }

    /**
     * 供明细页使用：直接从数据库进行多条件混合查询
     */
    // 修改方法签名，增加 Float minAmount, Float maxAmount 参数
    public LiveData<List<Transaction>> getFilteredTransactions(long start, long end, Integer type, Float minAmount, Float maxAmount, String keyword, String assetName) {
        return Transformations.switchMap(effectiveLedgerId, ledgerId -> {
            long effectiveId = ledgerId != null ? ledgerId : LedgerManager.TOTAL_LEDGER_ID;
            if (assetName == null) {
                return transactionDao.getFilteredTransactionsByLedgerNoJoin(
                        start, end, type, minAmount, maxAmount, keyword, effectiveId);
            }
            return transactionDao.getFilteredTransactionsByLedger(
                    start, end, type, minAmount, maxAmount, keyword, assetName, effectiveId);
        });
    }

    // ================= 多账本管理 API =================

    public LiveData<List<LedgerEntity>> getAllLedgers() {
        return allLedgers;
    }

    public LiveData<List<LedgerDao.LedgerSummary>> getLedgerSummaries() {
        return ledgerSummaries;
    }

    public LiveData<List<AaLedgerDao.AaLedgerSummary>> getAaLedgerSummaries() {
        return aaLedgerSummaries;
    }

    public LiveData<LedgerEntity> getLedgerByIdLive(long ledgerId) {
        return ledgerDao.getLedgerByIdLive(ledgerId);
    }

    public LiveData<List<LedgerMemberEntity>> getAaActiveMembers(long ledgerId) {
        return aaLedgerDao.getActiveMembersLive(ledgerId);
    }

    public LiveData<List<LedgerMemberEntity>> getAaAllMembers(long ledgerId) {
        return aaLedgerDao.getAllMembersLive(ledgerId);
    }

    public LiveData<List<SplitExpenseEntity>> getAaActiveExpenses(long ledgerId) {
        return aaLedgerDao.getActiveExpensesLive(ledgerId);
    }

    public LiveData<List<String>> getAaPendingExpenseIds(long ledgerId) {
        return aaLedgerDao.getPendingExpenseIdsLive(ledgerId);
    }

    public LiveData<Long> getEffectiveLedgerId() {
        return effectiveLedgerId;
    }

    public LiveData<Long> getActiveLedgerId() {
        return LedgerManager.getActiveLedgerIdLive(getApplication());
    }

    public LiveData<Boolean> getMultiLedgerEnabled() {
        return LedgerManager.getMultiLedgerEnabledLive(getApplication());
    }

    public void selectLedger(long ledgerId) {
        LedgerManager.setActiveLedgerId(getApplication(), ledgerId);
        notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE);
    }

    public void createLedger(String name, String description, String type, boolean includeInTotal, Consumer<Long> onCreated) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            String cleanName = name != null ? name.trim() : "";
            String cleanDesc = description != null ? description.trim() : "";
            String cleanType = LedgerEntity.TYPE_AA.equals(type) ? LedgerEntity.TYPE_AA : LedgerEntity.TYPE_NORMAL;
            boolean effectiveInclude = LedgerEntity.TYPE_AA.equals(cleanType) ? false : includeInTotal;
            LedgerEntity entity = new LedgerEntity(cleanName, cleanDesc, cleanType, effectiveInclude);
            entity.sortOrder = ledgerDao.countAllLedgersSync();
            long newId = ledgerDao.insert(entity);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE);
            if (onCreated != null) {
                onCreated.accept(newId);
            }
        });
    }

    public void updateLedger(LedgerEntity ledger) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (ledger == null) return;
            if (ledger.isAaMode()) {
                ledger.includeInTotal = false;
                ledger.isDefault = false;
            }
            ledgerDao.update(ledger);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE);
        });
    }

    public void setDefaultLedger(long ledgerId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                LedgerEntity target = ledgerDao.getLedgerByIdSync(ledgerId);
                if (target == null || target.isAaMode()) return;
                ledgerDao.clearDefaultFlag();
                ledgerDao.setDefaultById(ledgerId);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE);
        });
    }

    /**
     * 删除账本（严格执行保护规则）：
     * - 至少保留 1 个普通账本
     * - 若删除当前默认账本，自动将剩余列表中首个普通账本设为新默认
     * - 若 migrateToDefault == true，将该账本下所有账单迁移至目标默认账本；否则级联删除账单
     * - 若删除的是当前正在浏览的账本，自动切回默认账本
     */
    public void deleteLedger(long ledgerId, boolean migrateToDefault, Consumer<String> onResult) {
        // 防重入：连续点击删除会并发跑两遍迁移/级联，第二遍会把已迁移数据再删一次
        if (!ledgerDeleting.compareAndSet(false, true)) {
            if (onResult != null) {
                onResult.accept("正在删除账本，请稍候");
            }
            return;
        }
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                deleteLedgerInternal(ledgerId, migrateToDefault, onResult);
            } finally {
                ledgerDeleting.set(false);
            }
        });
    }

    private void deleteLedgerInternal(long ledgerId, boolean migrateToDefault, Consumer<String> onResult) {
        final String[] errorMsg = {null};
        final long[] fallbackDefaultId = {LedgerManager.DEFAULT_LEDGER_ID};
        database.runInTransaction(() -> {
            LedgerEntity target = ledgerDao.getLedgerByIdSync(ledgerId);
            if (target == null) {
                errorMsg[0] = "账本不存在";
                return;
            }
            if (target.isNormalMode() && ledgerDao.countNormalLedgersSync() <= 1) {
                errorMsg[0] = "至少保留一个普通账本";
                return;
            }

            // 确定删除后的默认账本
            long targetDefaultId = LedgerManager.DEFAULT_LEDGER_ID;
            List<LedgerEntity> all = ledgerDao.getAllLedgersSync();
            if (target.isDefault) {
                LedgerEntity nextDefault = null;
                for (LedgerEntity l : all) {
                    if (l.id != ledgerId && l.isNormalMode()) {
                        nextDefault = l;
                        break;
                    }
                }
                if (nextDefault == null) {
                    errorMsg[0] = "至少保留一个普通账本";
                    return;
                }
                ledgerDao.clearDefaultFlag();
                ledgerDao.setDefaultById(nextDefault.id);
                targetDefaultId = nextDefault.id;
            } else {
                LedgerEntity curDef = ledgerDao.getDefaultLedgerSync();
                if (curDef != null && curDef.id != ledgerId) {
                    targetDefaultId = curDef.id;
                } else {
                    for (LedgerEntity l : all) {
                        if (l.id != ledgerId && l.isNormalMode()) {
                            ledgerDao.clearDefaultFlag();
                            ledgerDao.setDefaultById(l.id);
                            targetDefaultId = l.id;
                            break;
                        }
                    }
                }
            }
            fallbackDefaultId[0] = targetDefaultId;

            if (migrateToDefault) {
                ledgerDao.migrateTransactions(ledgerId, targetDefaultId);
            } else {
                ledgerDao.deleteTransactionsByLedger(ledgerId);
            }
            if (target.isAaMode()) {
                aaLedgerDao.deleteMembersByLedger(ledgerId);
                aaLedgerDao.deleteExpensesByLedger(ledgerId);
                aaLedgerDao.deletePendingOpsByLedger(ledgerId);
            }
            ledgerDao.deleteById(ledgerId);
        });

        if (errorMsg[0] == null) {
            long activeId = LedgerManager.getActiveLedgerId(getApplication());
            if (activeId == ledgerId) {
                LedgerManager.setActiveLedgerId(getApplication(), fallbackDefaultId[0]);
            }
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE, LedgerChangeEvent.TRANSACTION);
            notifyWidgetUpdate();
        }
        if (onResult != null) {
            onResult.accept(errorMsg[0]);
        }
    }

    // ================= AA 账本专属操作 API =================

    /**
     * 创建 AA 账本并原子写入房主成员与 myMemberId 绑定
     */
    public void createAaLedger(String name, String description, String ownerNickname, Consumer<Long> onCreated) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            final long[] createdId = {0L};
            database.runInTransaction(() -> {
                String cleanName = name != null ? name.trim() : "";
                String cleanDesc = description != null ? description.trim() : "";
                String cleanNick = ownerNickname != null ? ownerNickname.trim() : "";
                if (cleanName.isEmpty() || cleanNick.isEmpty()) {
                    return;
                }
                LedgerEntity entity = new LedgerEntity(cleanName, cleanDesc, LedgerEntity.TYPE_AA, false);
                entity.sortOrder = ledgerDao.countAllLedgersSync();
                long newId = ledgerDao.insert(entity);
                createdId[0] = newId;

                LedgerMemberEntity owner = new LedgerMemberEntity(newId, cleanNick);
                aaLedgerDao.upsertMember(owner);
                ledgerDao.updateMyMemberId(newId, owner.memberId);
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE, LedgerChangeEvent.AA);
            if (onCreated != null) {
                onCreated.accept(createdId[0]);
            }
        });
    }

    public void setLedgerArchived(long ledgerId, boolean archived) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            ledgerDao.updateArchived(ledgerId, archived);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE);
        });
    }

    public void setAaMyMemberId(long ledgerId, String memberId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            ledgerDao.updateMyMemberId(ledgerId, memberId);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.LEDGER_SCOPE);
        });
    }

    /**
     * 安全兜底：仅当本地未同步的旧 AA 账本在数据库事务内确认完全没有成员记录时，才补建一个默认房主“我”（不主动推送至云端）。
     */
    public void ensureDefaultAaOwnerIfEmpty(long ledgerId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.runInTransaction(() -> {
                LedgerEntity ledger = ledgerDao.getLedgerByIdSync(ledgerId);
                if (ledger == null || !ledger.isAaMode()) return;
                if (ledger.roomId != null && !ledger.roomId.trim().isEmpty()) return;
                List<LedgerMemberEntity> all = aaLedgerDao.getAllMembersSync(ledgerId);
                if (all != null) {
                    for (LedgerMemberEntity m : all) {
                        if (m != null && !m.isDeleted) return;
                    }
                }
                LedgerMemberEntity owner = new LedgerMemberEntity(ledgerId, "我");
                aaLedgerDao.upsertMember(owner);
                ledgerDao.updateMyMemberId(ledgerId, owner.memberId);
            });
            notifyLedgerChanged(LedgerChangeEvent.AA);
        });
    }

    public void addAaMember(long ledgerId, String nickname, Consumer<String> onCreated) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            String clean = nickname != null ? nickname.trim() : "";
            if (clean.isEmpty()) return;
            LedgerMemberEntity member = new LedgerMemberEntity(ledgerId, clean);
            aaLedgerDao.upsertMember(member);
            LedgerEntity ledger = ledgerDao.getLedgerByIdSync(ledgerId);
            if (ledger != null && (ledger.myMemberId == null || ledger.myMemberId.trim().isEmpty())) {
                ledgerDao.updateMyMemberId(ledgerId, member.memberId);
            }
            com.example.budgetapp.aa.AaSyncEngine.enqueueMemberChangeAndPush(getApplication(), ledgerId, member);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.AA);
            if (onCreated != null) {
                onCreated.accept(member.memberId);
            }
        });
    }

    public void renameAaMember(String memberId, String newNickname) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (memberId == null || newNickname == null || newNickname.trim().isEmpty()) return;
            LedgerMemberEntity m = aaLedgerDao.getMemberByIdSync(memberId);
            if (m == null) return;
            m.nickname = newNickname.trim();
            m.updatedAt = System.currentTimeMillis();
            aaLedgerDao.updateMember(m);
            com.example.budgetapp.aa.AaSyncEngine.enqueueMemberChangeAndPush(getApplication(), m.ledgerId, m);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.AA);
        });
    }

    public void softDeleteAaMember(String memberId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (memberId == null || memberId.trim().isEmpty()) return;
            long now = System.currentTimeMillis();
            aaLedgerDao.softDeleteMember(memberId, now);
            LedgerMemberEntity m = aaLedgerDao.getMemberByIdSync(memberId);
            if (m != null) {
                com.example.budgetapp.aa.AaSyncEngine.enqueueMemberChangeAndPush(getApplication(), m.ledgerId, m);
            }
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.AA);
        });
    }

    public void upsertAaExpense(SplitExpenseEntity expense) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (expense == null) return;
            expense.updatedAt = System.currentTimeMillis();
            aaLedgerDao.upsertExpense(expense);
            com.example.budgetapp.aa.AaSyncEngine.enqueueExpenseChangeAndPush(getApplication(), expense.ledgerId, expense);
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.AA);
        });
    }

    public void softDeleteAaExpense(String expenseId) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (expenseId == null || expenseId.trim().isEmpty()) return;
            long now = System.currentTimeMillis();
            aaLedgerDao.softDeleteExpense(expenseId, now);
            SplitExpenseEntity exp = aaLedgerDao.getExpenseByIdSync(expenseId);
            if (exp != null) {
                com.example.budgetapp.aa.AaSyncEngine.enqueueExpenseChangeAndPush(getApplication(), exp.ledgerId, exp);
            }
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.AA);
        });
    }

    /**
     * AA 结算并转入个人账本：将当前用户在该行程中的实际个人净支出汇总生成一笔普通支出账单，
     * 写入指定普通账本（默认写入默认账本），并在转入时统一关联默认资产并同步计算资产余额。
     */
    public void transferAaSettlementToPersonalLedger(
            long targetNormalLedgerId,
            double amountYuan,
            String category,
            String note,
            String remark,
            Runnable onDone
    ) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (amountYuan <= 0.0) return;
            long resolvedLedgerId = targetNormalLedgerId;
            LedgerEntity target = ledgerDao.getLedgerByIdSync(resolvedLedgerId);
            if (target == null || target.isAaMode()) {
                resolvedLedgerId = LedgerManager.getDefaultLedgerIdSync(getApplication());
            }
            SharedPreferences prefs = getApplication().getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
            String currencySymbol = prefs.getString("default_currency_symbol", "¥");

            com.example.budgetapp.util.AssistantConfig assistantConfig =
                    new com.example.budgetapp.util.AssistantConfig(getApplication());
            int resolvedAssetId = 0;
            if (assistantConfig.isAssetsEnabled() && assistantConfig.getDefaultAssetId() > 0) {
                AssetAccount defaultAcc = assetDao.getAssetByIdSync(assistantConfig.getDefaultAssetId());
                if (defaultAcc != null) {
                    resolvedAssetId = defaultAcc.id;
                }
            }

            final long finalLedgerId = resolvedLedgerId;
            final int finalAssetId = resolvedAssetId;
            final String finalCurrency = currencySymbol != null ? currencySymbol : "¥";

            database.runInTransaction(() -> {
                Transaction tx = new Transaction();
                tx.date = System.currentTimeMillis();
                tx.type = 0; // 支出
                tx.category = (category != null && !category.trim().isEmpty()) ? category.trim() : "其他";
                tx.subCategory = "";
                tx.amount = amountYuan;
                tx.note = note != null ? note : "";
                tx.remark = remark != null ? remark : "";
                tx.assetId = finalAssetId;
                tx.currencySymbol = finalCurrency;
                tx.isSettled = true;
                tx.ledgerId = finalLedgerId;

                transactionDao.insert(tx);

                if (finalAssetId > 0) {
                    AssetAccount asset = assetDao.getAssetByIdSync(finalAssetId);
                    if (asset != null) {
                        applyAssetBalance(asset, tx);
                        asset.updateTime = System.currentTimeMillis();
                        assetDao.update(asset);
                    }
                }
            });
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(getApplication());
            notifyLedgerChanged(LedgerChangeEvent.AA, LedgerChangeEvent.TRANSACTION, LedgerChangeEvent.ASSET, LedgerChangeEvent.LEDGER_SCOPE);
            notifyWidgetUpdate();
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    // ================= 通知桌面小组件刷新 =================
    private void notifyWidgetUpdate() {
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(getApplication());
    }

    private void notifyLedgerChanged(LedgerChangeEvent... events) {
        if (events == null) {
            return;
        }
        for (LedgerChangeEvent event : events) {
            LedgerChangeBus.publish(event);
        }
    }

}
