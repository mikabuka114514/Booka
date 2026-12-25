package com.example.budgetapp.transfer;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.Transaction;

/**
 * 在调用方已开启的 Room 事务内，对 type=2 转账的转出/转入账户执行双边余额更新。
 *
 * <p>调用方负责通过 Transaction.transferBalanceApplied 控制生命周期：
 * 仅在「尚未入账 → 执行 applyBilateral 后落库 true」或「已入账 → 执行 revertBilateral 后删除/落库 false」
 * 的配对关系下调用，防止同一笔转账被重复加减余额。</p>
 */
public final class TransferBalanceSync {

    private TransferBalanceSync() {
    }

    public static void applyBilateral(AssetAccountDao assetDao, Transaction tx) {
        if (assetDao == null || tx == null) return;
        applySource(assetDao, tx, false);
        applyTarget(assetDao, tx, false);
    }

    public static void revertBilateral(AssetAccountDao assetDao, Transaction tx) {
        if (assetDao == null || tx == null) return;
        applySource(assetDao, tx, true);
        applyTarget(assetDao, tx, true);
    }

    private static void applySource(AssetAccountDao assetDao, Transaction tx, boolean revert) {
        if (tx.assetId <= 0) return;
        AssetAccount source = assetDao.getAssetByIdSync(tx.assetId);
        if (source == null) return;
        double delta = revert
                ? TransferBalanceRules.sourceRevertDelta(source.type, tx.amount)
                : TransferBalanceRules.sourceApplyDelta(source.type, tx.amount);
        if (Math.abs(delta) < 1e-9) return;
        source.amount = TransferBalanceRules.cleanZero(source.amount + delta);
        assetDao.update(source);
    }

    private static void applyTarget(AssetAccountDao assetDao, Transaction tx, boolean revert) {
        if (tx.targetAssetId <= 0 || tx.targetAssetId == tx.assetId) return;
        AssetAccount target = assetDao.getAssetByIdSync(tx.targetAssetId);
        if (target == null) return;
        double delta = revert
                ? TransferBalanceRules.targetRevertDelta(target.type, tx.targetAmount, tx.amount)
                : TransferBalanceRules.targetApplyDelta(target.type, tx.targetAmount, tx.amount);
        if (Math.abs(delta) < 1e-9) return;
        target.amount = TransferBalanceRules.cleanZero(target.amount + delta);
        assetDao.update(target);
    }
}
