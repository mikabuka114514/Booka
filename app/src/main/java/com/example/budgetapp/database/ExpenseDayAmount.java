package com.example.budgetapp.database;

/**
 * 预算历史页专用的两列轻量投影（仅取 type=0 支出的 date 与 amount，避免加载完整 29 字段 Transaction 实体）。
 */
public class ExpenseDayAmount {
    public long date;
    public double amount;

    public ExpenseDayAmount(long date, double amount) {
        this.date = date;
        this.amount = amount;
    }
}
