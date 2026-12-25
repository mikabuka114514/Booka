package com.example.budgetapp.util;

import android.text.TextUtils;
import com.example.budgetapp.database.Transaction;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ExternalImportHelper {

    // 1. 定义一个内部类来接收外部 JSON 的结构
    // 字段名必须与外部 JSON 中的 key 完全一致
    private static class ExternalRecord {
        String key;
        String date;      // 格式: "2026-01-22 16:51:10"
        String category;  // 格式: "三餐"
        String subCategory;
        String type;      // 格式: "支出" 或 "收入"
        double money;     // 格式: 30.0
        String remark;
        String bookName;
        String book;
        String ledger;
        String ledgerName;
        // 其他字段(currency, username等)我们不需要，Gson会自动忽略
    }

    /**
     * 解析外部 JSON 字符串并转换为包含多账本信息的 BackupData
     */
    public static com.example.budgetapp.BackupData parseExternalBackupData(String jsonString) {
        List<Transaction> resultList = new ArrayList<>();
        List<String> ledgerNames = new ArrayList<>();

        if (jsonString == null || jsonString.trim().isEmpty()) {
            com.example.budgetapp.BackupData empty = new com.example.budgetapp.BackupData(resultList, new ArrayList<>());
            empty.recordLedgerNames = ledgerNames;
            return empty;
        }

        Gson gson = new Gson();
        List<ExternalRecord> externalList;
        try {
            externalList = gson.fromJson(jsonString, new TypeToken<List<ExternalRecord>>(){}.getType());
        } catch (Exception e) {
            com.example.budgetapp.BackupData empty = new com.example.budgetapp.BackupData(resultList, new ArrayList<>());
            empty.recordLedgerNames = ledgerNames;
            return empty;
        }

        if (externalList == null || externalList.isEmpty()) {
            com.example.budgetapp.BackupData empty = new com.example.budgetapp.BackupData(resultList, new ArrayList<>());
            empty.recordLedgerNames = ledgerNames;
            return empty;
        }

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        SimpleDateFormat dateFormatNoSec = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

        for (ExternalRecord record : externalList) {
            if (record == null) continue;
            try {
                Transaction transaction = new Transaction();

                if (record.date != null && !record.date.trim().isEmpty()) {
                    String cleanDate = record.date.trim().replace("/", "-");
                    try {
                        transaction.date = dateFormat.parse(cleanDate).getTime();
                    } catch (ParseException e) {
                        transaction.date = dateFormatNoSec.parse(cleanDate).getTime();
                    }
                } else {
                    transaction.date = System.currentTimeMillis();
                }

                if ("支出".equals(record.type)) {
                    transaction.type = 0;
                } else if ("收入".equals(record.type)) {
                    transaction.type = 1;
                } else if ("转账".equals(record.type)) {
                    transaction.type = 2;
                } else {
                    transaction.type = 0;
                }

                transaction.category = (record.category == null || record.category.trim().isEmpty()) ? "其他" : record.category.trim();
                transaction.subCategory = record.subCategory != null ? record.subCategory.trim() : "";
                transaction.amount = Math.abs(record.money);
                transaction.note = record.remark != null ? record.remark.trim() : "";
                transaction.remark = "";
                transaction.assetId = 0;

                String ln = !isBlank(record.bookName) ? record.bookName
                        : !isBlank(record.book) ? record.book
                        : !isBlank(record.ledgerName) ? record.ledgerName
                        : !isBlank(record.ledger) ? record.ledger : "";

                resultList.add(transaction);
                ledgerNames.add(ln != null ? ln.trim() : "");
            } catch (ParseException ignored) {
                // 日期格式错误则跳过该条
            }
        }

        com.example.budgetapp.BackupData data = new com.example.budgetapp.BackupData(resultList, new ArrayList<>());
        data.recordLedgerNames = ledgerNames;
        return data;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /**
     * 解析外部 JSON 字符串并转换为当前项目的 Transaction 对象列表
     */
    public static List<Transaction> parseExternalData(String jsonString) {
        com.example.budgetapp.BackupData data = parseExternalBackupData(jsonString);
        return data.records != null ? data.records : new ArrayList<>();
    }
}