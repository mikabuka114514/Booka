package com.example.budgetapp.util;

import com.example.budgetapp.database.Transaction;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 大额支出按月摊销视图工具。
 * 仅在统计展示层按月均摊金额，不修改数据库中的原始交易记录。
 */
public final class AmortizationHelper {

    private AmortizationHelper() {}

    /**
     * 将原始周期交易列表转换为摊销视角列表。
     *
     * @param raw          当前周期原始交易列表
     * @param amortizedAll 当前账本下所有已结算的摊销支出交易（由调用方按 ledgerId 复用查询结果）
     * @param mode         统计维度：0=年, 1=月, 2=周
     * @param periodDate   目标周期代表日期
     */
    public static List<Transaction> applyAmortizationView(
            List<Transaction> raw,
            List<Transaction> amortizedAll,
            int mode,
            LocalDate periodDate
    ) {
        return applyAmortizationView(raw, amortizedAll, mode, periodDate, ZoneId.systemDefault());
    }

    /**
     * 便于单元测试指定时区的重载。
     */
    public static List<Transaction> applyAmortizationView(
            List<Transaction> raw,
            List<Transaction> amortizedAll,
            int mode,
            LocalDate periodDate,
            ZoneId zoneId
    ) {
        if (mode == 2 || periodDate == null) {
            return raw == null ? Collections.emptyList() : raw;
        }
        List<Transaction> safeRaw = raw == null ? Collections.emptyList() : raw;
        if (amortizedAll == null || amortizedAll.isEmpty()) {
            return safeRaw;
        }

        ZoneId effectiveZone = zoneId == null ? ZoneId.systemDefault() : zoneId;
        Set<Integer> amortizedIds = new HashSet<>();
        List<Transaction> validAmortized = new ArrayList<>();
        for (Transaction tx : amortizedAll) {
            if (tx != null && tx.isAmortized() && tx.isSettled) {
                amortizedIds.add(tx.id);
                validAmortized.add(tx);
            }
        }
        if (validAmortized.isEmpty()) {
            return safeRaw;
        }

        List<Transaction> result = new ArrayList<>(safeRaw.size() + validAmortized.size());
        for (Transaction tx : safeRaw) {
            if (tx == null) continue;
            if (!amortizedIds.contains(tx.id)) {
                result.add(tx);
            }
        }

        for (Transaction tx : validAmortized) {
            double netAmount = tx.getEffectiveAmount();
            if (netAmount <= 0.0) {
                continue;
            }
            int months = tx.amortizeMonths;
            long totalCents = Math.round(netAmount * 100.0);
            long baseCents = totalCents / months;
            long remainderCents = totalCents - baseCents * months;

            LocalDateTime startDateTime = Instant.ofEpochMilli(tx.date)
                    .atZone(effectiveZone)
                    .toLocalDateTime();
            YearMonth startMonth = YearMonth.from(startDateTime);

            for (int i = 0; i < months; i++) {
                YearMonth ym = startMonth.plusMonths(i);
                boolean inPeriod = (mode == 0 && ym.getYear() == periodDate.getYear())
                        || (mode == 1 && ym.getYear() == periodDate.getYear()
                        && ym.getMonthValue() == periodDate.getMonthValue());
                if (!inPeriod) {
                    continue;
                }

                long installmentCents = (i == months - 1) ? (baseCents + remainderCents) : baseCents;
                if (installmentCents <= 0L) {
                    continue;
                }
                long installmentDate = (i == 0)
                        ? tx.date
                        : ym.atDay(Math.min(startDateTime.getDayOfMonth(), ym.lengthOfMonth()))
                        .atTime(startDateTime.toLocalTime())
                        .atZone(effectiveZone)
                        .toInstant()
                        .toEpochMilli();

                result.add(copyForInstallment(tx, installmentCents / 100.0, installmentDate));
            }
        }

        return result;
    }

    private static Transaction copyForInstallment(Transaction src, double amount, long date) {
        Transaction copy = new Transaction();
        copy.id = src.id;
        copy.date = date;
        copy.type = src.type;
        copy.category = src.category;
        copy.amount = amount;
        copy.note = src.note;
        copy.remark = src.remark;
        copy.assetId = src.assetId;
        copy.currencySymbol = src.currencySymbol;
        copy.photoPath = src.photoPath;
        copy.subCategory = src.subCategory;
        copy.targetObject = src.targetObject;
        copy.location = src.location;
        copy.payerLabel = src.payerLabel;
        copy.excludeFromBudget = src.excludeFromBudget;
        copy.excludeFromStats = src.excludeFromStats;
        copy.originalAmount = src.originalAmount;
        copy.reconciled = src.reconciled;
        copy.isSettled = src.isSettled;
        copy.recurringRuleId = src.recurringRuleId;
        copy.scheduledExecuteTime = src.scheduledExecuteTime;
        copy.ledgerId = src.ledgerId;
        copy.reimburseStatus = src.reimburseStatus;
        copy.reimbursedAmount = 0.0;
        copy.reimburseTime = src.reimburseTime;
        copy.reimburseAssetId = src.reimburseAssetId;
        copy.amortizeMonths = src.amortizeMonths;
        copy.tags = src.tags;
        return copy;
    }
}
