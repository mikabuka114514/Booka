package com.example.budgetapp.ui;

import androidx.annotation.NonNull;

import com.example.budgetapp.database.Transaction;

import java.util.ArrayList;
import java.util.List;

/**
 * 明细高级筛选的纯函数工具（由旧分页适配器内嵌 FilterSpec 收敛而来）。
 */
public final class DetailsFilterSpec {

    private DetailsFilterSpec() {
    }

    public static List<Transaction> applyExtraFilters(
            @NonNull List<Transaction> raw,
            Integer reimburseFilter,
            String tagFilter
    ) {
        boolean hasReimburse = reimburseFilter != null;
        boolean hasTag = tagFilter != null && !tagFilter.isEmpty();
        if ((!hasReimburse && !hasTag) || raw.isEmpty()) {
            return raw;
        }
        List<Transaction> filtered = new ArrayList<>();
        for (Transaction tx : raw) {
            if (hasReimburse) {
                if (reimburseFilter == 1) {
                    if (!(tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING)) {
                        continue;
                    }
                } else if (reimburseFilter == 2) {
                    if (!(tx.type == 0
                            && (tx.reimburseStatus == Transaction.REIMBURSE_DONE || tx.hasReimbursement()))) {
                        continue;
                    }
                }
            }
            if (hasTag && !com.example.budgetapp.util.TagManager.matchesTagFilter(tx, tagFilter)) {
                continue;
            }
            filtered.add(tx);
        }
        return filtered;
    }
}