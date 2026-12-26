package com.example.budgetapp.util;

import com.example.budgetapp.database.ExpenseDayAmount;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 预算历史推演的日支出预聚合（纯 Java 可单测）：
 * 按列表原有顺序对每条支出归集到对应 LocalDate 桶中累加，后续按天推演只需 O(1) 查表，
 * 把原「天数 × 全量交易数」的 O(D×N) 双重循环降为 O(D+N)，且每个自然日内的浮点累加顺序与原遍历一致。
 */
public final class BudgetDailyExpenseMath {

    private BudgetDailyExpenseMath() {
    }

    public static Map<LocalDate, Double> sumExpenseByLocalDate(List<ExpenseDayAmount> items, ZoneId zone) {
        Map<LocalDate, Double> result = new HashMap<>();
        if (items == null || items.isEmpty()) return result;
        ZoneId effectiveZone = zone != null ? zone : ZoneId.systemDefault();
        for (ExpenseDayAmount item : items) {
            if (item == null) continue;
            LocalDate day = Instant.ofEpochMilli(item.date).atZone(effectiveZone).toLocalDate();
            Double prev = result.get(day);
            result.put(day, (prev == null ? 0.0 : prev) + item.amount);
        }
        return result;
    }
}
