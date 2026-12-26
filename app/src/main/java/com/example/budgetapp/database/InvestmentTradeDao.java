package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface InvestmentTradeDao {

    @Insert
    long insert(InvestmentTrade trade);

    @Query("SELECT * FROM investment_trades ORDER BY tradeTime ASC, id ASC")
    List<InvestmentTrade> getAllSync();

    @Query("SELECT * FROM investment_trades WHERE accountId = :accountId ORDER BY tradeTime ASC, id ASC")
    List<InvestmentTrade> getTradesByAccountSync(int accountId);

    @Query("SELECT * FROM investment_trades ORDER BY tradeTime DESC, id DESC")
    LiveData<List<InvestmentTrade>> getAllTradesLive();

    @Query("SELECT * FROM investment_trades WHERE id = :tradeId LIMIT 1")
    InvestmentTrade getByIdSync(int tradeId);

    @Query("DELETE FROM investment_trades WHERE id = :tradeId")
    void deleteById(int tradeId);

    @Query("DELETE FROM investment_trades WHERE accountId = :accountId")
    void deleteByAccount(int accountId);

    @Query("DELETE FROM investment_trades")
    void deleteAll();
}
