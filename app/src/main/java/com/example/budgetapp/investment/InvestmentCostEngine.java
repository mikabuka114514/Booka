package com.example.budgetapp.investment;

import com.example.budgetapp.database.InvestmentTrade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 理财买卖的移动加权平均成本与已实现盈亏计算（纯 JVM，可单测）。
 *
 * 规则：
 * 1. 买入：持仓成本 += 成交金额 + 费用，数量 += 买入数量；
 * 2. 卖出：按卖出前的单位成本结转成本，已实现盈亏 += (卖出金额 - 费用) - 结转成本；
 * 3. 清仓后成本归零，避免残留小额尾差影响下一轮买入的单位成本。
 */
public final class InvestmentCostEngine {

    private static final double EPS = 0.0000001;

    private InvestmentCostEngine() {
    }

    /** 台账聚合结果。 */
    public static final class Snapshot {
        public double quantity;      // 当前持仓数量
        public double totalCost;     // 当前持仓成本（含买入费用）
        public double averageCost;    // 当前单位成本
        public double buyAmount;     // 累计买入金额（不含费用）
        public double sellAmount;    // 累计卖出金额（不含费用）
        public double feeTotal;      // 累计费用
        public double realizedPnl;   // 累计已实现盈亏
        public int buyCount;
        public int sellCount;

        public boolean hasPosition() {
            return quantity > EPS;
        }

        /** 当前持仓的浮动盈亏（需要最新价；无持仓或没有最新价时返回 0）。 */
        public double unrealizedPnl(double latestPrice) {
            if (!hasPosition() || latestPrice <= 0.0) return 0.0;
            return quantity * latestPrice - totalCost;
        }
    }

    public static Snapshot compute(List<InvestmentTrade> trades) {
        Snapshot snapshot = new Snapshot();
        if (trades == null || trades.isEmpty()) return snapshot;
        List<InvestmentTrade> sorted = new ArrayList<>(trades);
        Collections.sort(sorted, new Comparator<InvestmentTrade>() {
            @Override
            public int compare(InvestmentTrade a, InvestmentTrade b) {
                int byTime = Long.compare(a.tradeTime, b.tradeTime);
                if (byTime != 0) return byTime;
                return Integer.compare(a.id, b.id);
            }
        });
        for (InvestmentTrade trade : sorted) {
            applyToSnapshot(snapshot, trade);
        }
        return snapshot;
    }

    /** 按单笔成交推进快照（供增量场景复用，语义与 {@link #compute} 完全一致）。 */
    public static void applyToSnapshot(Snapshot snapshot, InvestmentTrade trade) {
        if (snapshot == null || trade == null) return;
        double quantity = Math.max(0.0, trade.quantity);
        double amount = Math.max(0.0, trade.amount);
        double fee = Math.max(0.0, trade.fee);
        if (trade.isBuy()) {
            snapshot.quantity += quantity;
            snapshot.totalCost += amount + fee;
            snapshot.buyAmount += amount;
            snapshot.feeTotal += fee;
            snapshot.buyCount++;
        } else {
            if (quantity <= EPS) return;
            double available = snapshot.quantity;
            double unitCost = available > EPS ? snapshot.totalCost / available : 0.0;
            double soldQuantity = Math.min(quantity, available);
            double costOut = unitCost * soldQuantity;
            double proceeds = amount - fee;
            snapshot.realizedPnl += proceeds - costOut;
            snapshot.quantity = Math.max(0.0, available - soldQuantity);
            snapshot.totalCost = Math.max(0.0, snapshot.totalCost - costOut);
            if (snapshot.quantity <= EPS) {
                snapshot.quantity = 0.0;
                snapshot.totalCost = 0.0;
            }
            snapshot.sellAmount += amount;
            snapshot.feeTotal += fee;
            snapshot.sellCount++;
        }
        snapshot.averageCost = snapshot.quantity > EPS ? snapshot.totalCost / snapshot.quantity : 0.0;
    }
}
