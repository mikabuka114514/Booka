package com.example.budgetapp.util;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 导入/恢复查重（单号优先 + 字段回退 + 账户维度）单元测试。 */
public class TransactionImportDedupTest {

    private static Transaction tx(long date, int type, double amount, String category,
                                  String sub, String note, String remark, int assetId) {
        Transaction t = new Transaction();
        t.date = date;
        t.type = type;
        t.amount = amount;
        t.category = category;
        t.subCategory = sub;
        t.note = note;
        t.remark = remark;
        t.assetId = assetId;
        return t;
    }

    @Test
    public void sameFieldsWithoutOrderNoIsDuplicate() {
        Transaction a = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡", "", 3);
        Transaction b = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡", "", 3);
        TransactionImportDedup.Index index = new TransactionImportDedup.Index(Collections.singletonList(a));
        assertTrue(index.isDuplicate(b));
    }

    @Test
    public void differentAssetIdSameMillisecondIsNotDuplicate() {
        Transaction a = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡", "", 3);
        Transaction b = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡", "", 4);
        TransactionImportDedup.Index index = new TransactionImportDedup.Index(Collections.singletonList(a));
        assertFalse("同毫秒同额但账户不同不得误吞", index.isDuplicate(b));
    }

    @Test
    public void sameOrderNoMatchesEvenIfCategoryOrRemarkChanged() {
        Transaction a = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡",
                "餐饮 · 单号 ORDER_A", 3);
        Transaction b = tx(1_797_000_000_123L, 0, 18.0, "餐饮", "其他", "瑞幸咖啡 改过",
                "餐饮 · 单号 ORDER_A", 3);
        TransactionImportDedup.Index index = new TransactionImportDedup.Index(Collections.singletonList(a));
        assertTrue("同一单号、类型、金额一致应视为同一笔（即使分类/备注/时间有改动）", index.isDuplicate(b));
    }

    @Test
    public void differentOrderNoIsNeverMerged() {
        Transaction a = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡",
                "餐饮 · 单号 ORDER_A", 3);
        Transaction b = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡",
                "餐饮 · 单号 ORDER_B", 3);
        TransactionImportDedup.Index index = new TransactionImportDedup.Index(Collections.singletonList(a));
        assertFalse("不同单号的长得一样的真实连刷不得被误吞", index.isDuplicate(b));
    }

    @Test
    public void extractOrderNoSupportsCommonLabels() {
        assertEquals("202612141601350001",
                TransactionImportDedup.extractOrderNo("交易 · 单号 202612141601350001"));
        assertEquals("ABC-123456",
                TransactionImportDedup.extractOrderNo("订单号：ABC-123456"));
        assertEquals("", TransactionImportDedup.extractOrderNo("无单号备注"));
    }

    @Test
    public void addedTransactionBecomesDedupable() {
        TransactionImportDedup.Index index = new TransactionImportDedup.Index();
        Transaction a = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡", "", 3);
        Transaction b = tx(1_797_000_000_000L, 0, 18.0, "餐饮", "咖啡", "瑞幸咖啡", "", 3);
        assertFalse(index.isDuplicate(a));
        index.add(a);
        assertTrue(index.isDuplicate(b));
        assertTrue(TransactionImportDedup.isDuplicate(b, Arrays.asList(a)));
    }
}