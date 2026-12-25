package com.example.budgetapp;

import com.example.budgetapp.util.ExternalImportHelper;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class BillImportMultiLedgerTest {

    @Test
    public void parseExternalBackupDataExtractsLedgerAndMetadata() {
        String json = "["
                + "{\"date\":\"2026-01-15 12:30:00\",\"category\":\"餐饮\",\"subCategory\":\"午餐\",\"type\":\"支出\",\"money\":35.5,\"remark\":\"黄焖鸡\",\"bookName\":\"工作账本\"},"
                + "{\"date\":\"2026-01-16 09:15\",\"category\":\"交通\",\"type\":\"转账\",\"money\":-200,\"ledgerName\":\"旅游账本\"}"
                + "]";
        BackupData data = ExternalImportHelper.parseExternalBackupData(json);
        assertNotNull(data);
        assertEquals(2, data.records.size());
        assertEquals(2, data.recordLedgerNames.size());

        assertEquals(0, data.records.get(0).type);
        assertEquals("餐饮", data.records.get(0).category);
        assertEquals("午餐", data.records.get(0).subCategory);
        assertEquals(35.5, data.records.get(0).amount, 0.001);
        assertEquals("黄焖鸡", data.records.get(0).note);
        assertEquals("工作账本", data.recordLedgerNames.get(0));

        assertEquals(2, data.records.get(1).type);
        assertEquals(200.0, data.records.get(1).amount, 0.001);
        assertEquals("旅游账本", data.recordLedgerNames.get(1));
    }

    @Test
    public void hasBillTemplateHeaderDetectsValidAndRejectsInvalid() {
        List<List<String>> valid = Arrays.asList(
                Collections.singletonList("# 注释行"),
                Arrays.asList("日期", "时间", "收支类型", "金额", "一级分类", "账本")
        );
        List<List<String>> invalid = Collections.singletonList(
                Arrays.asList("名称", "金额")
        );
        assertTrue(BackupManager.hasBillTemplateHeader(valid));
        assertFalse(BackupManager.hasBillTemplateHeader(invalid));
        assertFalse(BackupManager.hasBillTemplateHeader(null));
    }
}
