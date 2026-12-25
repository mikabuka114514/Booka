package com.example.budgetapp.assets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class AssetAccountSortRulesTest {

    private static AssetAccount account(int id, String name, double amount, int type) {
        AssetAccount account = new AssetAccount(name, amount, type);
        account.id = id;
        return account;
    }

    private static List<Integer> ids(List<AssetAccount> accounts) {
        List<Integer> result = new ArrayList<>();
        for (AssetAccount account : accounts) {
            result.add(account.id);
        }
        return result;
    }

    @Test
    public void amountSort_descendingAndAscending_withIdTieBreak() {
        AssetAccount a = account(1, "微信", 100.0, 0);
        AssetAccount b = account(2, "支付宝", 300.0, 0);
        AssetAccount c = account(3, "现金", 100.0, 0);
        List<AssetAccount> source = Arrays.asList(a, b, c);

        assertEquals(Arrays.asList(2, 1, 3),
                ids(AssetAccountSortRules.sorted(source, AssetAccountSortRules.SORT_AMOUNT_DESC)));
        assertEquals(Arrays.asList(1, 3, 2),
                ids(AssetAccountSortRules.sorted(source, AssetAccountSortRules.SORT_AMOUNT_ASC)));
        // 原列表顺序不被修改
        assertEquals(Arrays.asList(1, 2, 3), ids(source));
    }

    @Test
    public void nameSort_ordersByNameThenId() {
        AssetAccount a = account(3, "Charlie", 1.0, 0);
        AssetAccount b = account(1, "Alpha", 1.0, 0);
        AssetAccount c = account(2, "Bravo", 1.0, 0);
        List<AssetAccount> sorted = AssetAccountSortRules.sorted(
                Arrays.asList(a, b, c), AssetAccountSortRules.SORT_NAME_ASC);
        assertEquals(Arrays.asList(1, 2, 3), ids(sorted));
    }

    @Test
    public void mergeVisibleOrder_onlyReordersVisibleSlots() {
        AssetAccount a = account(1, "A", 1.0, 0);
        AssetAccount b = account(2, "B", 1.0, 0);
        AssetAccount c = account(3, "C", 1.0, 2);
        AssetAccount d = account(4, "D", 1.0, 2);
        List<AssetAccount> all = Arrays.asList(a, b, c, d);

        // 借出页签只有 C、D，拖动为 D、C；资产 A、B 仍占原来的 0、1 位
        List<AssetAccount> merged = AssetAccountSortRules.mergeVisibleOrder(all, Arrays.asList(d, c));
        assertEquals(Arrays.asList(1, 2, 4, 3), ids(merged));
        assertEquals(Arrays.asList(1, 2, 3, 4), ids(all));
        assertTrue(merged.get(0) == a && merged.get(3) == c);
    }

    @Test
    public void mergeVisibleOrder_appendsVisibleAccountsMissingFromGlobalList() {
        AssetAccount a = account(1, "A", 1.0, 0);
        AssetAccount b = account(2, "B", 1.0, 0);
        AssetAccount extra = account(9, "新增", 1.0, 0);
        List<AssetAccount> merged = AssetAccountSortRules.mergeVisibleOrder(
                Arrays.asList(a, b), Arrays.asList(extra, a));
        // 未知账户不会抢占已有账户的位置，而是追加到末尾
        assertEquals(Arrays.asList(1, 2, 9), ids(merged));
    }
}