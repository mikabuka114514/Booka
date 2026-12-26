package com.example.budgetapp.investment;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.InvestmentTrade;
import com.example.budgetapp.database.InvestmentTradeDao;

import org.json.JSONObject;

import java.util.List;

/**
 * 理财（type == 3）买卖台账的落库入口。
 *
 * 所有写入都在单个 Room 事务内完成：台账插入/删除 → 重算移动加权成本 → 回写
 * {@link AssetAccount#investmentHoldingJson} 与账户金额。任何一步失败整体回滚，
 * 不会出现「台账有了、持仓没更新」的半成品。
 *
 * 账户金额口径（仅影响该理财账户自身，不动其他账户）：
 * 买入时账户金额增加「成交金额 + 费用」，卖出时扣除「成交金额 - 费用」，删除台账时反向回退。
 */
public final class InvestmentTradeManager {

    private static final double EPS = 0.0000001;

    private InvestmentTradeManager() {
    }

    /** 落库结果。 */
    public static final class Outcome {
        public final boolean ok;
        public final String message;
        public final double quantity;
        public final double averageCost;
        public final double realizedPnl;

        Outcome(boolean ok, String message, double quantity, double averageCost, double realizedPnl) {
            this.ok = ok;
            this.message = message;
            this.quantity = quantity;
            this.averageCost = averageCost;
            this.realizedPnl = realizedPnl;
        }
    }

    /**
     * 记录一笔买入 / 卖出。
     *
     * @param trade 需已填好 accountId / tradeTime / direction / quantity / price，amount 为空时按数量×单价计算
     */
    public static Outcome recordTradeSync(AppDatabase db, InvestmentTrade trade) {
        if (db == null || trade == null) {
            return new Outcome(false, "数据无效", 0, 0, 0);
        }
        if (trade.quantity <= EPS || trade.price < 0 || trade.fee < 0) {
            return new Outcome(false, "请输入有效的数量与价格", 0, 0, 0);
        }
        if (trade.direction != InvestmentTrade.DIRECTION_BUY
                && trade.direction != InvestmentTrade.DIRECTION_SELL) {
            return new Outcome(false, "买卖方向无效", 0, 0, 0);
        }
        final Outcome[] result = {new Outcome(false, "记账失败", 0, 0, 0)};
        db.runInTransaction(() -> {
            AssetAccountDao assetDao = db.assetAccountDao();
            InvestmentTradeDao tradeDao = db.investmentTradeDao();
            AssetAccount account = assetDao.getAssetByIdSync(trade.accountId);
            if (account == null || account.type != 3) {
                result[0] = new Outcome(false, "理财账户不存在", 0, 0, 0);
                return;
            }
            double amount = trade.amount > 0 ? trade.amount : trade.quantity * trade.price;
            if (amount <= 0) {
                result[0] = new Outcome(false, "成交金额无效", 0, 0, 0);
                return;
            }
            if (trade.direction == InvestmentTrade.DIRECTION_SELL) {
                InvestmentCostEngine.Snapshot before = InvestmentCostEngine.compute(
                        tradeDao.getTradesByAccountSync(trade.accountId));
                if (trade.quantity > before.quantity + EPS) {
                    result[0] = new Outcome(false, "卖出数量超过当前持仓 " + String.format(java.util.Locale.CHINA, "%.4f", before.quantity), 0, 0, 0);
                    return;
                }
            }
            trade.amount = amount;
            if (trade.createdAt <= 0L) trade.createdAt = System.currentTimeMillis();
            if (trade.tradeTime <= 0L) trade.tradeTime = trade.createdAt;
            if (trade.currencySymbol == null || trade.currencySymbol.isEmpty()) {
                trade.currencySymbol = account.currencySymbol != null && !account.currencySymbol.isEmpty()
                        ? account.currencySymbol : "¥";
            }
            if (trade.note == null) trade.note = "";
            long newId = tradeDao.insert(trade);
            if (newId > 0 && newId <= Integer.MAX_VALUE) {
                trade.id = (int) newId;
            }
            applyAccountAmountDelta(account, trade, false);
            result[0] = rebuildAccountHolding(db, account);
        });
        return result[0];
    }

    /** 删除一笔台账，并按剩余台账重算持仓与账户金额。 */
    public static Outcome deleteTradeSync(AppDatabase db, int tradeId) {
        if (db == null || tradeId <= 0) {
            return new Outcome(false, "数据无效", 0, 0, 0);
        }
        final Outcome[] result = {new Outcome(false, "删除失败", 0, 0, 0)};
        db.runInTransaction(() -> {
            AssetAccountDao assetDao = db.assetAccountDao();
            InvestmentTradeDao tradeDao = db.investmentTradeDao();
            InvestmentTrade trade = tradeDao.getByIdSync(tradeId);
            if (trade == null) {
                result[0] = new Outcome(false, "台账不存在", 0, 0, 0);
                return;
            }
            AssetAccount account = assetDao.getAssetByIdSync(trade.accountId);
            tradeDao.deleteById(tradeId);
            if (account != null && account.type == 3) {
                applyAccountAmountDelta(account, trade, true);
                result[0] = rebuildAccountHolding(db, account);
            } else {
                result[0] = new Outcome(true, "已删除", 0, 0, 0);
            }
        });
        return result[0];
    }

    /** 账户被删除时清理其台账（调用方负责在当前事务内调用）。 */
    public static void deleteTradesForAccountSync(AppDatabase db, int accountId) {
        if (db == null || accountId <= 0) return;
        db.investmentTradeDao().deleteByAccount(accountId);
    }

    /** 账户金额随买卖变动：买入 +（金额 + 费用），卖出 -（金额 - 费用）；reverse 表示撤销。 */
    private static void applyAccountAmountDelta(AssetAccount account, InvestmentTrade trade, boolean reverse) {
        double flow = trade.isBuy()
                ? trade.amount + trade.fee
                : -Math.max(0.0, trade.amount - trade.fee);
        if (reverse) flow = -flow;
        account.amount = Math.max(0.0, account.amount + flow);
        account.updateTime = System.currentTimeMillis();
    }

    /** 依据台账重算持仓并写回账户（含 holding JSON 与账户金额落库）。 */
    private static Outcome rebuildAccountHolding(AppDatabase db, AssetAccount account) {
        InvestmentTradeDao tradeDao = db.investmentTradeDao();
        List<InvestmentTrade> trades = tradeDao.getTradesByAccountSync(account.id);
        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);
        account.investmentHoldingJson = mergeHoldingJson(
                account.investmentHoldingJson, snapshot.quantity, snapshot.averageCost);
        db.assetAccountDao().update(account);
        return new Outcome(true, "已记录", snapshot.quantity, snapshot.averageCost, snapshot.realizedPnl);
    }

    /**
     * 把最新持仓数量 / 单位成本合入 holding JSON，保留标的代码、最新价、盈亏偏差与计入口径。
     * 清仓时返回空串，等同于「无持仓」。
     */
    static String mergeHoldingJson(String existingJson, double quantity, double averageCost) {
        if (quantity <= EPS) return "";
        JSONObject holding;
        try {
            holding = new JSONObject(existingJson == null ? "" : existingJson);
        } catch (Exception e) {
            holding = new JSONObject();
        }
        try {
            holding.put("quantity", quantity);
            holding.put("unitCost", averageCost);
        } catch (Exception ignored) {
            // JSONObject.put 只在 key 为 null 时抛错，这里 key 固定，理论上不会走到。
        }
        return holding.toString();
    }
}
