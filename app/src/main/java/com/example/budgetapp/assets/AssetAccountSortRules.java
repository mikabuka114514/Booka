package com.example.budgetapp.assets;

import com.example.budgetapp.database.AssetAccount;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 资产页账户排序规则：快捷排序比较器与「局部重排合并回全局顺序」。
 * 排序结果最终都会落库为每个账户的 sortOrder，因此自动排序与手动拖动可以混用。
 */
public final class AssetAccountSortRules {
    private AssetAccountSortRules() {
    }

    public static final int SORT_AMOUNT_DESC = 1;
    public static final int SORT_AMOUNT_ASC = 2;
    public static final int SORT_NAME_ASC = 3;

    /** 与资产卡片上展示的金额口径保持一致：分期看剩余应还，理财有持仓时看市值。 */
    public static double displayedAmount(AssetAccount account) {
        if (account == null) return 0.0;
        if (account.type == 4) return account.getRemainingAmount();
        if (account.type == 3 && account.hasInvestmentPosition()) return account.investmentMarketValue();
        return account.amount;
    }

    /**
     * 返回按指定方式排好序的新列表，不修改传入列表。
     * 金额相同或同名时按录入顺序（id）稳定兜底，避免每次点击顺序抖动。
     */
    public static List<AssetAccount> sorted(List<AssetAccount> source, int mode) {
        List<AssetAccount> result = new ArrayList<>();
        if (source != null) {
            for (AssetAccount account : source) {
                if (account != null) result.add(account);
            }
        }
        final Collator collator = Collator.getInstance(Locale.CHINA);
        Comparator<AssetAccount> comparator;
        switch (mode) {
            case SORT_AMOUNT_ASC:
                comparator = (a, b) -> {
                    int cmp = Double.compare(displayedAmount(a), displayedAmount(b));
                    if (cmp != 0) return cmp;
                    cmp = compareName(collator, a, b);
                    return cmp != 0 ? cmp : Integer.compare(a.id, b.id);
                };
                break;
            case SORT_NAME_ASC:
                comparator = (a, b) -> {
                    int cmp = compareName(collator, a, b);
                    return cmp != 0 ? cmp : Integer.compare(a.id, b.id);
                };
                break;
            case SORT_AMOUNT_DESC:
            default:
                comparator = (a, b) -> {
                    int cmp = Double.compare(displayedAmount(b), displayedAmount(a));
                    if (cmp != 0) return cmp;
                    cmp = compareName(collator, a, b);
                    return cmp != 0 ? cmp : Integer.compare(a.id, b.id);
                };
                break;
        }
        Collections.sort(result, comparator);
        return result;
    }

    private static String nameOf(AssetAccount account) {
        return account == null || account.name == null ? "" : account.name;
    }

    private static int compareName(Collator collator, AssetAccount a, AssetAccount b) {
        return collator.compare(nameOf(a), nameOf(b));
    }

    /**
     * 把当前可见列表（例如「我的资产」页签或分类筛选结果）的新相对顺序，合并回全部账户的全局顺序：
     * 可见账户仍然占据它们原来的位置，只是彼此之间的先后按 {@code orderedVisible} 重排，其余账户位置不动。
     */
    public static List<AssetAccount> mergeVisibleOrder(List<AssetAccount> allOrdered,
                                                       List<AssetAccount> orderedVisible) {
        List<AssetAccount> result = new ArrayList<>();
        if (allOrdered == null) return result;

        Set<Integer> allIds = new HashSet<>();
        for (AssetAccount account : allOrdered) {
            if (account != null) allIds.add(account.id);
        }

        List<AssetAccount> visibleInAll = new ArrayList<>();
        List<AssetAccount> unknownVisible = new ArrayList<>();
        Set<Integer> visibleIds = new HashSet<>();
        if (orderedVisible != null) {
            for (AssetAccount account : orderedVisible) {
                if (account == null) continue;
                if (allIds.contains(account.id)) {
                    visibleInAll.add(account);
                    visibleIds.add(account.id);
                } else {
                    unknownVisible.add(account);
                }
            }
        }

        Set<Integer> placedVisibleIds = new HashSet<>();
        int cursor = 0;
        for (AssetAccount account : allOrdered) {
            if (account == null) continue;
            if (!visibleIds.contains(account.id)) {
                result.add(account);
                continue;
            }
            while (cursor < visibleInAll.size() && placedVisibleIds.contains(visibleInAll.get(cursor).id)) {
                cursor++;
            }
            if (cursor < visibleInAll.size()) {
                AssetAccount next = visibleInAll.get(cursor++);
                result.add(next);
                placedVisibleIds.add(next.id);
            } else {
                result.add(account);
                placedVisibleIds.add(account.id);
            }
        }
        // 防御：可见列表里出现了 allOrdered 中不存在的账户（极端并发/数据不同步），追加到末尾避免丢数据
        for (AssetAccount account : unknownVisible) {
            if (placedVisibleIds.add(account.id)) {
                result.add(account);
            }
        }
        return result;
    }
}