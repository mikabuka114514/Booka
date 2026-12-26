package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 理财（type == 3 资产账户）买卖台账。
 *
 * 只记录真实成交的买卖动作：数量、单价、金额、费用与卖出时的已实现盈亏。
 * 账户的持仓数量 / 单位成本仍以 {@link AssetAccount#investmentHoldingJson} 为准，
 * 由 {@code InvestmentTradeManager} 在单事务内根据本表重算后回写，避免两套口径。
 */
@Entity(tableName = "investment_trades",
        indices = {@Index(value = {"accountId", "tradeTime"}, name = "index_investment_trades_accountId_tradeTime")})
public class InvestmentTrade {

    /** 买入。 */
    public static final int DIRECTION_BUY = 0;
    /** 卖出。 */
    public static final int DIRECTION_SELL = 1;

    @PrimaryKey(autoGenerate = true)
    public int id;

    public int accountId;

    /** 成交时间戳（毫秒）。 */
    public long tradeTime;

    /** 0 = 买入，1 = 卖出。 */
    public int direction;

    /** 成交数量 / 份额。 */
    public double quantity;

    /** 成交单价。 */
    public double price;

    /** 成交金额（不含费用）。 */
    public double amount;

    /** 手续费等费用。 */
    public double fee;

    /** 卖出时按移动加权平均成本计算出的已实现盈亏（买入为 0）。 */
    public double realizedPnl;

    @NonNull
    public String note = "";

    @NonNull
    public String currencySymbol = "¥";

    public long createdAt = 0L;

    public boolean isBuy() {
        return direction == DIRECTION_BUY;
    }
}
