package com.example.budgetapp.util.statement;

import android.content.Context;
import android.net.Uri;

import com.example.budgetapp.BackupData;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.recognition.AssetAccountRules;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.autotrack.DecisionEngine;
import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter;
import com.example.budgetapp.util.autotrack.TimeRules;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 微信 / 支付宝官方账单导入：解析 → 第零层流转判定 → 分类 → 组装 {@link BackupData}。
 *
 * <p>与旧实现的关键区别：</p>
 * <ul>
 *   <li>不向用户的分类树写入任何新分类（原始「交易类型/交易分类」只作为分类规则信号）；</li>
 *   <li>「收/支」为 "/" 或「不计收支」的中性流水先走层 2 硬规则，命不中则跳过并计数，绝不落成支出；</li>
 *   <li>已关闭/失败/已全额退款/退款记录不会入账；部分退款按净额入账；</li>
 *   <li>交易单号只作为文件内去重键，不写进 remark（避免明细列表每行都挂一串编号）；</li>
 *   <li>note 使用交易对方 + 商品（不再把时间字符串当备注）。</li>
 * </ul>
 */
public final class WeChatAlipayStatementImporter {

    private WeChatAlipayStatementImporter() {
    }

    public static BackupData importWeChat(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return importWeChat(context, uri, allAssets, null);
    }

    /** 官方 ZIP 加密时传入解压密码；密码缺失会抛出 {@link StatementArchive.PasswordRequiredException}。 */
    public static BackupData importWeChat(Context context, Uri uri, List<AssetAccount> allAssets,
                                          String password) throws Exception {
        byte[] bytes = readBytes(context, uri);
        String name = uri != null ? uri.getLastPathSegment() : null;
        android.util.Log.i("StmtImport", "微信账单字节数=" + (bytes == null ? -1 : bytes.length) + " 文件名=" + name);
        List<StatementRow> rows = WeChatAlipayStatementParser.parseWeChat(bytes, name, password);
        android.util.Log.i("StmtImport", "微信账单解析行数=" + (rows == null ? -1 : rows.size()));
        return build(context, rows, allAssets);
    }

    public static BackupData importAlipay(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return importAlipay(context, uri, allAssets, null);
    }

    /** 官方 ZIP 加密时传入解压密码；密码缺失会抛出 {@link StatementArchive.PasswordRequiredException}。 */
    public static BackupData importAlipay(Context context, Uri uri, List<AssetAccount> allAssets,
                                          String password) throws Exception {
        byte[] bytes = readBytes(context, uri);
        String name = uri != null ? uri.getLastPathSegment() : null;
        android.util.Log.i("StmtImport", "支付宝账单字节数=" + (bytes == null ? -1 : bytes.length) + " 文件名=" + name);
        List<StatementRow> rows = WeChatAlipayStatementParser.parseAlipay(bytes, name, password);
        android.util.Log.i("StmtImport", "支付宝账单解析行数=" + (rows == null ? -1 : rows.size()));
        return build(context, rows, allAssets);
    }

    private static BackupData build(Context context, List<StatementRow> rows, List<AssetAccount> allAssets) {
        Context app = context.getApplicationContext();
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(app));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(app));

        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(app, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(app, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        Map<String, List<String>> expTree = DefaultCategoryRules.buildActiveTree(app, 0);
        Map<String, List<String>> incTree = DefaultCategoryRules.buildActiveTree(app, 1);

        int maxAssetId = 0;
        List<String> knownAssetNames = new ArrayList<>();
        List<Integer> knownAssetIds = new ArrayList<>();
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a == null) continue;
                if (a.id > maxAssetId) maxAssetId = a.id;
                if (a.name != null && !a.name.trim().isEmpty()) {
                    knownAssetNames.add(a.name);
                    knownAssetIds.add(a.id);
                }
            }
        }
        List<AssetAccount> newAssets = new ArrayList<>();
        List<Transaction> transactions = new ArrayList<>();
        Set<String> seenOrderIds = new HashSet<>();
        int skippedStatus = 0;
        int skippedRefund = 0;
        int skippedNeutral = 0;
        int skippedUnknown = 0;
        int skippedDuplicate = 0;
        int skippedInvalid = 0;
        int unlinkedAsset = 0;

        for (StatementRow row : rows) {
            if (row == null) continue;
            if (row.skip) {
                if (row.refund) skippedRefund++;
                else if (row.skipReason != null && row.skipReason.startsWith("状态")) skippedStatus++;
                else if (row.skipReason != null && row.skipReason.contains("方向")) skippedUnknown++;
                else if (row.skipReason != null && row.skipReason.contains("退款")) skippedRefund++;
                else skippedInvalid++;
                continue;
            }
            if (row.amount <= 0d || row.dateMillis <= 0L) {
                skippedInvalid++;
                continue;
            }
            String orderKey = trim(row.orderId);
            if (!orderKey.isEmpty() && !seenOrderIds.add(orderKey)) {
                skippedDuplicate++;
                continue;
            }

            String subject = row.subjectText();
            DecisionEngine.Decision hard = DecisionEngine.matchHardFlow(app, row.direction == 1 ? 1 : 0, subject);

            int txType;
            String category = "";
            String subCategory = "";
            boolean excludeFromStats = false;
            boolean excludeFromBudget = false;
            String specialTag = "";

            if (hard != null) {
                txType = hard.type;
                category = hard.category == null ? "" : hard.category;
                subCategory = hard.subCategory == null ? "" : hard.subCategory;
                excludeFromStats = hard.excludeFromStats;
                excludeFromBudget = hard.excludeFromBudget;
                specialTag = hard.specialTag == null ? "" : hard.specialTag;
            } else if (row.direction == 2) {
                // 中性流水（收/支为 "/" 或「不计收支」）但层 2 未命中：不落成支出，跳过并在摘要里列明
                skippedNeutral++;
                continue;
            } else {
                txType = row.direction; // 0 支出 / 1 收入
                NormalizedTransaction normalized = NormalizedTransactionAdapter.fromRecognizedFields(
                        row.amount,
                        txType,
                        row.counterparty == null ? "" : row.counterparty,
                        row.remark == null ? "" : row.remark,
                        row.dateMillis,
                        row.dateMillis > 0L ? TimeRules.PRECISION_MINUTE : TimeRules.PRECISION_NONE,
                        subject,
                        "STATEMENT_IMPORT",
                        "",
                        "",
                        row.dateMillis > 0L ? row.dateMillis : System.currentTimeMillis());
                DecisionEngine.Decision decision = DecisionEngine.classifyImported(app, normalized, txType);
                if (decision != null) {
                    if (decision.type == 0 || decision.type == 1) txType = decision.type;
                    category = decision.category == null ? "" : decision.category;
                    subCategory = decision.subCategory == null ? "" : decision.subCategory;
                }
            }

            if (category.isEmpty()) {
                String[] fallback = DecisionEngine.chooseFallbackCategory(txType == 1 ? 1 : 0, txType == 1 ? incTree : expTree);
                if (fallback != null) {
                    category = fallback[0];
                    subCategory = fallback[1];
                }
            }

            Transaction t = new Transaction();
            t.date = row.dateMillis;
            t.type = txType;
            t.category = category == null ? "" : category;
            t.subCategory = subCategory == null ? "" : subCategory;
            t.amount = Math.round(row.amount * 100d) / 100d;
            t.note = buildNote(row);
            t.remark = buildRemark(row, specialTag);
            t.excludeFromStats = excludeFromStats && (txType == 0 || txType == 1);
            t.excludeFromBudget = excludeFromBudget;
            t.currencySymbol = "¥";
            t.photoPath = "";
            t.targetObject = "";

            // 支付方式先走资产识别规则：拆「&」、去掉红包/立减/券等优惠、把「账户余额」「零钱」等归到规范账户名。
            // 纯优惠串不建账户；已有账户用多级匹配避免「余额」误配「余额宝」或把不同尾号的卡混在一起。
            String paymentMethod = trim(row.paymentMethod);
            String assetName = AssetAccountRules.canonicalAssetName(paymentMethod, row.source);
            if (assetName.isEmpty()) {
                t.assetId = 0;
                if (!paymentMethod.isEmpty() && !"/".equals(paymentMethod)) unlinkedAsset++;
            } else {
                int existingIndex = AssetAccountRules.findExistingAssetIndex(paymentMethod, row.source, knownAssetNames);
                if (existingIndex >= 0) {
                    t.assetId = knownAssetIds.get(existingIndex);
                } else {
                    maxAssetId++;
                    AssetAccount newAsset = new AssetAccount(assetName, 0.0, 0);
                    newAsset.id = maxAssetId;
                    newAssets.add(newAsset);
                    knownAssetNames.add(assetName);
                    knownAssetIds.add(maxAssetId);
                    t.assetId = maxAssetId;
                }
            }

            transactions.add(t);
        }

        BackupData data = new BackupData(transactions, newAssets);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        data.importSummary = buildImportSummary(transactions.size(), skippedStatus, skippedRefund,
                skippedNeutral, skippedUnknown, skippedDuplicate, skippedInvalid, unlinkedAsset);
        android.util.Log.i("StmtImport", "组装完成: 入账 " + transactions.size() + " 条（忽略 状态" + skippedStatus
                + "/退款" + skippedRefund + "/中性" + skippedNeutral + "/方向" + skippedUnknown
                + "/重复" + skippedDuplicate + "/无效" + skippedInvalid + "）");
        return data;
    }

    private static String buildImportSummary(int imported, int skippedStatus, int skippedRefund,
                                             int skippedNeutral, int skippedUnknown,
                                             int skippedDuplicate, int skippedInvalid, int unlinkedAsset) {
        StringBuilder sb = new StringBuilder();
        sb.append("已生成 ").append(imported).append(" 条候选账单");
        List<String> skipped = new ArrayList<>();
        if (unlinkedAsset > 0) skipped.add("未关联资产 " + unlinkedAsset + " 条（支付方式只有红包/优惠券等）");
        if (skippedStatus > 0) skipped.add("已关闭/失败 " + skippedStatus + " 条");
        if (skippedRefund > 0) skipped.add("退款类 " + skippedRefund + " 条（不记收入，需冲销原支出）");
        if (skippedNeutral > 0) skipped.add("中性流水 " + skippedNeutral + " 条（内部划转/还款等，未计入收支）");
        if (skippedUnknown > 0) skipped.add("方向不明 " + skippedUnknown + " 条");
        if (skippedDuplicate > 0) skipped.add("重复单号 " + skippedDuplicate + " 条");
        if (skippedInvalid > 0) skipped.add("无效行 " + skippedInvalid + " 条");
        if (!skipped.isEmpty()) sb.append("；已忽略：").append(String.join("、", skipped));
        return sb.toString();
    }

    /** note = 交易对方（+ 商品简述），不再使用时间字符串。 */
    private static String buildNote(StatementRow row) {
        String merchant = trim(row.counterparty);
        String goods = trim(row.goods);
        String type = trim(row.platformType);
        String base;
        if (!merchant.isEmpty()) {
            base = goods.isEmpty() || goods.equals(merchant) ? merchant : merchant + " · " + goods;
        } else if (!goods.isEmpty()) {
            base = goods;
        } else if (!type.isEmpty()) {
            base = type;
        } else {
            base = "账单导入";
        }
        return base.length() > 80 ? base.substring(0, 80) : base;
    }

    /**
     * remark 保留平台交易类型、原备注与层 2 标记。
     *
     * <p>交易单号不写进来：它只在导入时用于文件内去重（同一个文件里重复的订单号会被跳过），
     * 写进 remark 只会让明细列表每行都拖一条「单号 2026...」。跨文件重复由
     * {@code BackupManager.isDuplicateTransaction} 用日期/金额/分类/备注判断，且比较前会
     * 先剥掉历史数据里的单号，新旧数据等价。</p>
     */
    private static String buildRemark(StatementRow row, String specialTag) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, trim(row.platformType));
        appendPart(sb, trim(row.remark));
        appendPart(sb, trim(specialTag));
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part == null || part.isEmpty()) return;
        if (sb.length() > 0) sb.append(" · ");
        sb.append(part);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static byte[] readBytes(Context context, Uri uri) throws Exception {
        if (context == null || uri == null) throw new IllegalArgumentException("无法读取账单文件");
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalArgumentException("无法打开所选文件");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[32 * 1024];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }
}