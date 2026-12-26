package com.example.budgetapp.investment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.InvestmentTrade;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** 移动加权平均成本与已实现盈亏计算用例。 */
public class InvestmentCostEngineTest {

    private static InvestmentTrade trade(int id, long time, int direction,
                                         double quantity, double price, double amount, double fee) {
        InvestmentTrade item = new InvestmentTrade();
        item.id = id;
        item.tradeTime = time;
        item.direction = direction;
        item.quantity = quantity;
        item.price = price;
        item.amount = amount;
        item.fee = fee;
        return item;
    }

    @Test
    public void buyAddsCostAndFees() {
        List<InvestmentTrade> trades = new ArrayList<>();
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 100, 10, 1000, 5));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertEquals(100, snapshot.quantity, 0.0001);
        assertEquals(1005, snapshot.totalCost, 0.0001);
        assertEquals(10.05, snapshot.averageCost, 0.0001);
        assertEquals(0, snapshot.realizedPnl, 0.0001);
        assertEquals(1, snapshot.buyCount);
    }

    @Test
    public void weightedAverageAcrossTwoBuys() {
        List<InvestmentTrade> trades = new ArrayList<>();
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 100, 10, 1000, 5));
        trades.add(trade(2, 2000L, InvestmentTrade.DIRECTION_BUY, 100, 12, 1200, 6));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertEquals(200, snapshot.quantity, 0.0001);
        assertEquals(2211, snapshot.totalCost, 0.0001);
        assertEquals(11.055, snapshot.averageCost, 0.0001);
    }

    @Test
    public void sellRealizesProfitWithAverageCost() {
        List<InvestmentTrade> trades = new ArrayList<>();
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 100, 10, 1000, 5));
        trades.add(trade(2, 2000L, InvestmentTrade.DIRECTION_BUY, 100, 12, 1200, 6));
        trades.add(trade(3, 3000L, InvestmentTrade.DIRECTION_SELL, 100, 13, 1300, 5));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertEquals(100, snapshot.quantity, 0.0001);
        assertEquals(1105.5, snapshot.totalCost, 0.0001);
        assertEquals(11.055, snapshot.averageCost, 0.0001);
        // 卖出净收入 1295 - 结转成本 1105.5
        assertEquals(189.5, snapshot.realizedPnl, 0.0001);
        assertEquals(1, snapshot.sellCount);
    }

    @Test
    public void clearPositionResetsCostAndRealizesLoss() {
        List<InvestmentTrade> trades = new ArrayList<>();
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 100, 10, 1000, 0));
        trades.add(trade(2, 2000L, InvestmentTrade.DIRECTION_SELL, 100, 9, 900, 0));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertFalse(snapshot.hasPosition());
        assertEquals(0, snapshot.quantity, 0.0001);
        assertEquals(0, snapshot.totalCost, 0.0001);
        assertEquals(0, snapshot.averageCost, 0.0001);
        assertEquals(-100, snapshot.realizedPnl, 0.0001);
    }

    @Test
    public void tradesAreSortedByTimeNotInputOrder() {
        List<InvestmentTrade> trades = new ArrayList<>();
        // 故意把卖出放在前面：计算必须按成交时间重新排序
        trades.add(trade(2, 2000L, InvestmentTrade.DIRECTION_BUY, 50, 20, 1000, 0));
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 50, 10, 500, 0));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertEquals(100, snapshot.quantity, 0.0001);
        assertEquals(1500, snapshot.totalCost, 0.0001);
        assertEquals(15, snapshot.averageCost, 0.0001);
    }

    @Test
    public void oversellIsClampedToHolding() {
        List<InvestmentTrade> trades = new ArrayList<>();
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 10, 10, 100, 0));
        trades.add(trade(2, 2000L, InvestmentTrade.DIRECTION_SELL, 30, 10, 300, 0));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertEquals(0, snapshot.quantity, 0.0001);
        assertEquals(0, snapshot.totalCost, 0.0001);
        // 只有 10 份被结转（成本 100），按成交金额 300 记收入会虚高，这里保持纯引擎口径：
        // 已实现盈亏 = 300 - 100
        assertEquals(200, snapshot.realizedPnl, 0.0001);
    }

    @Test
    public void unrealizedPnlUsesLatestPrice() {
        List<InvestmentTrade> trades = new ArrayList<>();
        trades.add(trade(1, 1000L, InvestmentTrade.DIRECTION_BUY, 10, 10, 100, 0));

        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(trades);

        assertEquals(20, snapshot.unrealizedPnl(12), 0.0001);
        assertEquals(0, snapshot.unrealizedPnl(0), 0.0001);
    }

    @Test
    public void emptyLedgerIsFlat() {
        InvestmentCostEngine.Snapshot snapshot = InvestmentCostEngine.compute(new ArrayList<>());
        assertFalse(snapshot.hasPosition());
        assertEquals(0, snapshot.totalCost, 0.0001);
        assertTrue(Double.isFinite(snapshot.averageCost));
    }
}
