package com.example.budgetapp.mcp;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.batch.BulkBalanceRules;
import com.example.budgetapp.batch.BulkDeletePolicy;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetAccountDao;
import com.example.budgetapp.database.BigItem;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.LedgerManager;
import com.example.budgetapp.util.TagManager;
import com.example.budgetapp.util.autotrack.MerchantCategoryMemory;
import com.example.budgetapp.vector.VectorConfig;
import com.example.budgetapp.vector.VectorLearningQueue;
import com.example.budgetapp.widget.WidgetUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP 写入工具（1.1.0 起）：update_transaction / add_transaction / delete_transaction。
 *
 * <p>安全边界：</p>
 * <ul>
 *   <li>只处理已生效（isSettled=1）的普通收入/支出（type 0/1）；</li>
 *   <li>拒绝 AA 账本、存钱计划关联账单、大件关联账单、理财/分期账户关联账单；</li>
 *   <li>已关联报销/退款的账单禁止改金额/类型，避免破坏报销口径；</li>
 *   <li>修改/删除/新增都与 {@code FinanceViewModel} 保持相同资产余额口径：
 *       assetId 直连账户按 {@link BulkBalanceRules} 加减，备注精确匹配负债/借出账户名时同步调整余额；</li>
 *   <li>全部写操作与资产回退/应用处于同一个 Room 事务，任何校验失败都整笔回滚。</li>
 * </ul>
 */
final class McpTransactionWriter {

    private static final String TAG = "McpTransactionWriter";
    private static final double EPS = 1e-9;

    private static final String TOOL_UPDATE = "update_transaction";
    private static final String TOOL_ADD = "add_transaction";
    private static final String TOOL_DELETE = "delete_transaction";

    private McpTransactionWriter() {
    }

    static boolean isWriteTool(String name) {
        return TOOL_UPDATE.equals(name) || TOOL_ADD.equals(name) || TOOL_DELETE.equals(name);
    }

    // ==================== 事务内中止异常 ====================

    private static final class AbortException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        AbortException(String message) {
            super(message);
        }
    }

    // ==================== 资产变动记录（用于返回给调用方核对） ====================

    private static final class AssetTouch {
        final int id;
        final String name;
        final double before;
        double after;

        AssetTouch(int id, String name, double before) {
            this.id = id;
            this.name = name;
            this.before = before;
            this.after = before;
        }
    }

    private static AssetTouch track(Map<Integer, AssetTouch> touched, AssetAccount account) {
        AssetTouch t = touched.get(account.id);
        if (t == null) {
            t = new AssetTouch(account.id, account.name == null ? "" : account.name, account.amount);
            touched.put(account.id, t);
        }
        return t;
    }

    private static JSONArray assetChangesToJson(Map<Integer, AssetTouch> touched) throws JSONException {
        JSONArray arr = new JSONArray();
        for (AssetTouch t : touched.values()) {
            if (Math.abs(t.after - t.before) < 1e-9) {
                continue;
            }
            JSONObject o = new JSONObject();
            o.put("accountId", t.id);
            o.put("accountName", t.name);
            o.put("before", McpLedgerTools.round2(t.before));
            o.put("after", McpLedgerTools.round2(t.after));
            o.put("delta", McpLedgerTools.round2(t.after - t.before));
            arr.put(o);
        }
        return arr;
    }

    // ==================== 资产余额影响（镜像 FinanceViewModel） ====================

    /** 撤回旧账单对资产余额的影响（与 FinanceViewModel.revertAssetBalance + 备注关联回退一致）。 */
    private static void revertAssetEffects(AppDatabase db, Transaction tx, Map<Integer, AssetTouch> touched) {
        AssetAccountDao assetDao = db.assetAccountDao();
        if (tx.assetId != 0) {
            AssetAccount linked = assetDao.getAssetByIdSync(tx.assetId);
            if (linked != null && BulkBalanceRules.isSupportedAssetType(linked.type)) {
                AssetTouch at = track(touched, linked);
                linked.amount += BulkBalanceRules.revertDelta(linked.type, tx.type, tx.amount);
                assetDao.update(linked);
                at.after = linked.amount;
            }
        }
        if (tx.type == 0 && tx.note != null && !tx.note.isEmpty()) {
            AssetAccount liability = assetDao.getAssetByNameAndType(tx.note, 1);
            if (liability != null) {
                AssetTouch at = track(touched, liability);
                liability.amount = BulkBalanceRules.revertNoteLinkedBalance(liability.amount, tx.amount);
                assetDao.update(liability);
                at.after = liability.amount;
            }
        } else if (tx.type == 1 && tx.note != null && !tx.note.isEmpty()) {
            AssetAccount lent = assetDao.getAssetByNameAndType(tx.note, 2);
            if (lent != null) {
                AssetTouch at = track(touched, lent);
                lent.amount = BulkBalanceRules.revertNoteLinkedBalance(lent.amount, tx.amount);
                assetDao.update(lent);
                at.after = lent.amount;
            }
        }
    }

    /** 应用新账单对资产余额的影响（与 FinanceViewModel.applyAssetBalance + 备注关联扣减一致）。 */
    private static void applyAssetEffects(AppDatabase db, Transaction tx, Map<Integer, AssetTouch> touched) {
        AssetAccountDao assetDao = db.assetAccountDao();
        if (tx.assetId != 0) {
            AssetAccount linked = assetDao.getAssetByIdSync(tx.assetId);
            if (linked != null && BulkBalanceRules.isSupportedAssetType(linked.type)) {
                AssetTouch at = track(touched, linked);
                linked.amount += BulkBalanceRules.applyDelta(linked.type, tx.type, tx.amount);
                assetDao.update(linked);
                at.after = linked.amount;
            }
        }
        if (tx.type == 0 && tx.note != null && !tx.note.isEmpty()) {
            AssetAccount liability = assetDao.getAssetByNameAndType(tx.note, 1);
            if (liability != null) {
                AssetTouch at = track(touched, liability);
                liability.amount = BulkBalanceRules.applyNoteLinkedBalance(liability.amount, tx.amount);
                assetDao.update(liability);
                at.after = liability.amount;
            }
        } else if (tx.type == 1 && tx.note != null && !tx.note.isEmpty()) {
            AssetAccount lent = assetDao.getAssetByNameAndType(tx.note, 2);
            if (lent != null) {
                AssetTouch at = track(touched, lent);
                lent.amount = BulkBalanceRules.applyNoteLinkedBalance(lent.amount, tx.amount);
                assetDao.update(lent);
                at.after = lent.amount;
            }
        }
    }

    // ==================== 校验 ====================

    private static Transaction loadEditable(AppDatabase db, int id) {
        Transaction tx = db.transactionDao().getByIdSync(id);
        if (tx == null) {
            throw new AbortException("交易不存在: id=" + id);
        }
        if (!tx.isSettled) {
            throw new AbortException("未生效的预生成账单不支持修改");
        }
        if (tx.type != 0 && tx.type != 1) {
            throw new AbortException("仅支持修改已生效的收入/支出账单（当前 typeCode=" + tx.type + "）");
        }
        LedgerEntity ledger = db.ledgerDao().getLedgerByIdSync(tx.ledgerId);
        if (ledger == null) {
            throw new AbortException("所属账本无效（ledgerId=" + tx.ledgerId + "），无法修改");
        }
        if (ledger.isAaMode()) {
            throw new AbortException("AA 账本账单不支持通过 MCP 修改");
        }
        if (McpLedgerTools.isLinkedToSavingPlan(db, tx.id)) {
            throw new AbortException("该账单已关联存钱计划，修改会破坏存钱计划记录，请先在存钱计划页面处理");
        }
        BigItem bigItem = db.bigItemDao().getByLinkedTransactionIdSync(tx.id);
        if (bigItem != null) {
            throw new AbortException("该账单已关联大件（bigItemId=" + bigItem.id + "），暂不支持通过 MCP 修改");
        }
        if (tx.assetId != 0) {
            AssetAccount linked = db.assetAccountDao().getAssetByIdSync(tx.assetId);
            if (linked != null && !BulkBalanceRules.isSupportedAssetType(linked.type)) {
                throw new AbortException("该账单关联的账户为理财/分期，暂不支持通过 MCP 修改");
            }
        }
        return tx;
    }

    private static String contextDeleteSkipReason(AppDatabase db, Transaction tx) {
        try {
            BigItem bigItem = db.bigItemDao().getByLinkedTransactionIdSync(tx.id);
            if (bigItem != null) {
                return "已关联大件，不能删除";
            }
        } catch (Throwable t) {
            return "无法确认大件关联状态，不能删除";
        }
        if (McpLedgerTools.isLinkedToSavingPlan(db, tx.id)) {
            return "已关联存钱计划，不能删除";
        }
        LedgerEntity ledger = db.ledgerDao().getLedgerByIdSync(tx.ledgerId);
        if (ledger == null) {
            return "所属账本无效，不能删除";
        }
        if (ledger.isAaMode()) {
            return "AA 账本账单不支持删除";
        }
        if (tx.assetId != 0) {
            AssetAccount linked = db.assetAccountDao().getAssetByIdSync(tx.assetId);
            if (linked != null && !BulkBalanceRules.isSupportedAssetType(linked.type)) {
                return "关联理财/分期账户，不能删除";
            }
        }
        return null;
    }

    private static void validateNewAsset(AppDatabase db, int assetId) {
        if (assetId == 0) {
            return;
        }
        if (assetId < 0) {
            throw new AbortException("参数 assetId 不能为负数");
        }
        AssetAccount asset = db.assetAccountDao().getAssetByIdSync(assetId);
        if (asset == null) {
            throw new AbortException("资产账户不存在: assetId=" + assetId);
        }
        if (!BulkBalanceRules.isSupportedAssetType(asset.type)) {
            throw new AbortException("只能关联普通资产/负债/借出账户（不支持理财/分期账户）");
        }
    }

    private static void validateAssignableLedger(AppDatabase db, long ledgerId) {
        LedgerEntity ledger = db.ledgerDao().getLedgerByIdSync(ledgerId);
        if (ledger == null) {
            throw new AbortException("账本不存在: ledgerId=" + ledgerId);
        }
        if (ledger.isAaMode()) {
            throw new AbortException("AA 账本不支持通过该工具记账/修改");
        }
    }

    // ==================== 事务后置副作用 ====================

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }

    private static void afterUpdateOrAdd(Context ctx, Transaction before, Transaction after) {
        // 1. 商户-分类记忆（只对收入/支出）
        try {
            if (after != null && (after.type == 0 || after.type == 1)) {
                boolean catChanged = before == null || !eq(before.category, after.category);
                boolean subChanged = before == null || !eq(before.subCategory, after.subCategory);
                if (catChanged || subChanged) {
                    MerchantCategoryMemory.remember(ctx, after.type, after.note, after.category, after.subCategory);
                }
            }
        } catch (Throwable ignored) {
        }
        // 2. 向量分类学习队列（镜像 FinanceViewModel.syncVectorSample）
        try {
            if (after != null && after.id > 0 && VectorConfig.isEnabled(ctx)) {
                if (after.type != 0 && after.type != 1) {
                    VectorLearningQueue.get(ctx).enqueueDelete(after.id);
                } else {
                    boolean catChanged = before == null || !eq(before.category, after.category);
                    boolean subChanged = before == null || !eq(before.subCategory, after.subCategory);
                    boolean textChanged = before == null || !eq(before.note, after.note);
                    if (catChanged || subChanged || textChanged) {
                        VectorLearningQueue.get(ctx).enqueueRelabel(after.id, after.note, after.type,
                                after.category, after.subCategory, textChanged);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // 3. 已用标签记录
        try {
            if (after != null && after.hasTags()) {
                TagManager.recordUsedTags(ctx, TagManager.parseTags(after.tags));
            }
        } catch (Throwable ignored) {
        }
        triggerBackupAndWidget(ctx);
    }

    private static void triggerBackupAndWidget(Context ctx) {
        try {
            BackupManager.triggerAutoUploadIfEnabled(ctx);
        } catch (Throwable t) {
            Log.w(TAG, "triggerAutoUploadIfEnabled failed: " + t.getMessage());
        }
        try {
            WidgetUtils.updateAllWidgets(ctx);
        } catch (Throwable t) {
            Log.w(TAG, "updateAllWidgets failed: " + t.getMessage());
        }
        com.example.budgetapp.events.LedgerChangeBus.publish(
                com.example.budgetapp.events.LedgerChangeEvent.TRANSACTION);
        com.example.budgetapp.events.LedgerChangeBus.publish(
                com.example.budgetapp.events.LedgerChangeEvent.ASSET);
    }

    private static Transaction copyOf(Transaction src) {
        Transaction copy = new Transaction();
        if (src == null) {
            return copy;
        }
        copy.id = src.id;
        copy.date = src.date;
        copy.type = src.type;
        copy.category = src.category;
        copy.amount = src.amount;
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
        copy.reimbursedAmount = src.reimbursedAmount;
        copy.reimburseTime = src.reimburseTime;
        copy.reimburseAssetId = src.reimburseAssetId;
        copy.amortizeMonths = src.amortizeMonths;
        copy.tags = src.tags;
        copy.targetAssetId = src.targetAssetId;
        copy.targetAmount = src.targetAmount;
        copy.transferBalanceApplied = src.transferBalanceApplied;
        return copy;
    }

    // ==================== update_transaction ====================

    static JSONObject updateTransaction(Context ctx, JSONObject args) throws McpToolException, JSONException {
        McpLedgerTools.rejectUnknownArgs(args,
                "id", "amount", "type", "category", "subCategory", "note", "remark", "date",
                "assetId", "excludeFromBudget", "excludeFromStats", "tags", "currencySymbol");
        int id = McpLedgerTools.requireInt(args, "id");

        boolean hasAmount = McpLedgerTools.hasArg(args, "amount");
        boolean hasType = McpLedgerTools.hasArg(args, "type");
        boolean hasCategory = McpLedgerTools.hasArg(args, "category");
        boolean hasSubCategory = McpLedgerTools.hasArg(args, "subCategory");
        boolean hasNote = McpLedgerTools.hasArg(args, "note");
        boolean hasRemark = McpLedgerTools.hasArg(args, "remark");
        boolean hasDate = McpLedgerTools.hasArg(args, "date");
        boolean hasAssetId = McpLedgerTools.hasArg(args, "assetId");
        boolean hasExcludeFromBudget = McpLedgerTools.hasArg(args, "excludeFromBudget");
        boolean hasExcludeFromStats = McpLedgerTools.hasArg(args, "excludeFromStats");
        boolean hasTags = McpLedgerTools.hasArg(args, "tags");
        boolean hasCurrency = McpLedgerTools.hasArg(args, "currencySymbol");

        if (!(hasAmount || hasType || hasCategory || hasSubCategory || hasNote || hasRemark
                || hasDate || hasAssetId || hasExcludeFromBudget || hasExcludeFromStats
                || hasTags || hasCurrency)) {
            throw new McpToolException("至少提供一项要修改的字段（amount/type/category/subCategory/note/remark/date/assetId/excludeFromBudget/excludeFromStats/tags/currencySymbol）");
        }

        final Double newAmount;
        if (hasAmount) {
            newAmount = McpLedgerTools.optDouble(args, "amount");
            if (newAmount == null || newAmount <= 0.0) {
                throw new McpToolException("参数 amount 必须大于 0");
            }
        } else {
            newAmount = null;
        }

        final Integer newType;
        if (hasType) {
            String typeStr = McpLedgerTools.optString(args, "type");
            if (typeStr == null) {
                throw new McpToolException("参数 type 必须为字符串");
            }
            String norm = typeStr.trim().toLowerCase(java.util.Locale.US);
            if ("expense".equals(norm) || "支出".equals(norm)) {
                newType = 0;
            } else if ("income".equals(norm) || "收入".equals(norm)) {
                newType = 1;
            } else {
                throw new McpToolException("参数 type 只支持 expense 或 income（不支持修改为转账/借贷类型）");
            }
        } else {
            newType = null;
        }

        final String newCategory;
        if (hasCategory) {
            String raw = McpLedgerTools.optString(args, "category");
            if (raw == null || raw.trim().isEmpty()) {
                throw new McpToolException("参数 category 不能为空");
            }
            newCategory = raw.trim();
        } else {
            newCategory = null;
        }

        final String newSubCategory = hasSubCategory ? trimOrEmpty(McpLedgerTools.optString(args, "subCategory")) : null;
        final String newNote = hasNote ? trimOrEmpty(McpLedgerTools.optString(args, "note")) : null;
        final String newRemark = hasRemark ? trimOrEmpty(McpLedgerTools.optString(args, "remark")) : null;

        final Integer newAssetId = hasAssetId ? McpLedgerTools.optInt(args, "assetId") : null;
        final Boolean newExcludeFromBudget = hasExcludeFromBudget ? McpLedgerTools.optBoolean(args, "excludeFromBudget") : null;
        final Boolean newExcludeFromStats = hasExcludeFromStats ? McpLedgerTools.optBoolean(args, "excludeFromStats") : null;

        final String newTagsEncoded;
        if (hasTags) {
            String raw = McpLedgerTools.optString(args, "tags");
            newTagsEncoded = TagManager.encodeTags(TagManager.parseTags(raw));
        } else {
            newTagsEncoded = null;
        }

        final String newCurrency;
        if (hasCurrency) {
            String raw = McpLedgerTools.optString(args, "currencySymbol");
            if (raw == null || raw.trim().isEmpty()) {
                throw new McpToolException("参数 currencySymbol 不能为空");
            }
            newCurrency = raw.trim();
            if (newCurrency.length() > 8) {
                throw new McpToolException("参数 currencySymbol 过长");
            }
        } else {
            newCurrency = null;
        }

        AppDatabase db = AppDatabase.getDatabase(ctx);
        // 先读一次用于日期参数解析（仅保留旧账单的时分秒时使用）；事务内会重新读取并校验。
        Transaction snapshot = db.transactionDao().getByIdSync(id);
        if (snapshot == null) {
            throw new McpToolException("交易不存在: id=" + id);
        }
        final Long newDate = hasDate ? McpLedgerTools.optDateMillis(args, "date", snapshot.date) : null;

        final Transaction[] resultHolder = new Transaction[1];
        final List<String> changedFields = new ArrayList<>();
        final Map<Integer, AssetTouch> touched = new LinkedHashMap<>();

        try {
            db.runInTransaction(() -> {
                Transaction current = loadEditable(db, id);

                if (newAssetId != null) {
                    validateNewAsset(db, newAssetId);
                }

                boolean reimburseActive = current.reimburseStatus != Transaction.REIMBURSE_NONE
                        || current.reimbursedAmount > BulkDeletePolicy.REIMBURSE_EPSILON;
                boolean amountChanged = newAmount != null && Math.abs(newAmount - current.amount) > EPS;
                boolean typeChanged = newType != null && newType != current.type;
                if (reimburseActive && (amountChanged || typeChanged)) {
                    throw new AbortException("该账单已关联报销/退款或标记为待报销，不能修改金额或收支类型；请先在应用内处理报销");
                }

                Transaction updated = copyOf(current);
                if (amountChanged) {
                    updated.amount = newAmount;
                    changedFields.add("amount");
                }
                if (typeChanged) {
                    updated.type = newType;
                    changedFields.add("type");
                }
                if (newCategory != null && !eq(current.category, newCategory)) {
                    updated.category = newCategory;
                    changedFields.add("category");
                }
                if (newSubCategory != null && !eq(current.subCategory, newSubCategory)) {
                    updated.subCategory = newSubCategory;
                    changedFields.add("subCategory");
                }
                if (newNote != null && !eq(current.note, newNote)) {
                    updated.note = newNote;
                    changedFields.add("note");
                }
                if (newRemark != null && !eq(current.remark, newRemark)) {
                    updated.remark = newRemark;
                    changedFields.add("remark");
                }
                if (newDate != null && newDate != current.date) {
                    updated.date = newDate;
                    changedFields.add("date");
                }
                if (newAssetId != null && newAssetId != current.assetId) {
                    updated.assetId = newAssetId;
                    changedFields.add("assetId");
                }
                if (newExcludeFromBudget != null && newExcludeFromBudget != current.excludeFromBudget) {
                    updated.excludeFromBudget = newExcludeFromBudget;
                    changedFields.add("excludeFromBudget");
                }
                if (newExcludeFromStats != null && newExcludeFromStats != current.excludeFromStats) {
                    updated.excludeFromStats = newExcludeFromStats;
                    changedFields.add("excludeFromStats");
                }
                if (newTagsEncoded != null && !eq(current.tags, newTagsEncoded)) {
                    updated.tags = newTagsEncoded;
                    changedFields.add("tags");
                }
                if (newCurrency != null && !eq(current.currencySymbol, newCurrency)) {
                    updated.currencySymbol = newCurrency;
                    changedFields.add("currencySymbol");
                }
                // 与编辑页一致：非支出账单不允许“不计入预算”
                if (updated.type != 0 && updated.excludeFromBudget) {
                    updated.excludeFromBudget = false;
                }
                boolean budgetFlagChanged = updated.excludeFromBudget != current.excludeFromBudget;
                if (budgetFlagChanged && !changedFields.contains("excludeFromBudget")) {
                    changedFields.add("excludeFromBudget");
                }
                if (!budgetFlagChanged) {
                    changedFields.remove("excludeFromBudget");
                }

                if (changedFields.isEmpty()) {
                    resultHolder[0] = current;
                    return;
                }

                boolean balanceAffecting = changedFields.contains("amount")
                        || changedFields.contains("type")
                        || changedFields.contains("assetId")
                        || changedFields.contains("note");
                if (balanceAffecting) {
                    // 资产余额：先撤回旧账单影响，再应用新账单影响（同一事务）
                    revertAssetEffects(db, current, touched);
                    applyAssetEffects(db, updated, touched);
                }
                db.transactionDao().update(updated);
                resultHolder[0] = updated;
            });
        } catch (AbortException e) {
            throw new McpToolException(e.getMessage());
        }

        Transaction result = resultHolder[0];
        if (result == null) {
            throw new McpToolException("修改失败：未取得更新后的账单");
        }
        if (!changedFields.isEmpty()) {
            afterUpdateOrAdd(ctx, snapshot, result);
        }

        JSONObject out = new JSONObject();
        out.put("ok", true);
        JSONArray changed = new JSONArray();
        for (String f : changedFields) {
            changed.put(f);
        }
        out.put("changedFields", changed);
        out.put("transaction", McpLedgerTools.transactionDetailJson(ctx, result));
        out.put("assetChanges", assetChangesToJson(touched));
        return out;
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    // ==================== add_transaction ====================

    static JSONObject addTransaction(Context ctx, JSONObject args) throws McpToolException, JSONException {
        McpLedgerTools.rejectUnknownArgs(args,
                "type", "amount", "category", "subCategory", "note", "remark", "date",
                "assetId", "excludeFromBudget", "excludeFromStats", "tags", "currencySymbol", "ledgerId");

        String typeStr = McpLedgerTools.optString(args, "type");
        if (typeStr == null) {
            throw new McpToolException("缺少必填参数: type（expense 或 income）");
        }
        int type;
        String normType = typeStr.trim().toLowerCase(java.util.Locale.US);
        if ("expense".equals(normType) || "支出".equals(normType)) {
            type = 0;
        } else if ("income".equals(normType) || "收入".equals(normType)) {
            type = 1;
        } else {
            throw new McpToolException("参数 type 只支持 expense 或 income");
        }

        Double amountBox = McpLedgerTools.optDouble(args, "amount");
        if (amountBox == null) {
            throw new McpToolException("缺少必填参数: amount");
        }
        if (amountBox <= 0.0) {
            throw new McpToolException("参数 amount 必须大于 0");
        }
        final double amount = amountBox;

        String categoryRaw = McpLedgerTools.optString(args, "category");
        if (categoryRaw == null || categoryRaw.trim().isEmpty()) {
            throw new McpToolException("缺少必填参数: category");
        }
        final String category = categoryRaw.trim();
        final String subCategory = trimOrEmpty(McpLedgerTools.optString(args, "subCategory"));
        final String note = trimOrEmpty(McpLedgerTools.optString(args, "note"));
        final String remark = trimOrEmpty(McpLedgerTools.optString(args, "remark"));

        final Long dateArg = McpLedgerTools.optDateMillis(args, "date", null);
        final long date = dateArg != null ? dateArg : System.currentTimeMillis();

        Integer assetIdArg = McpLedgerTools.optInt(args, "assetId");
        final int assetId = assetIdArg == null ? 0 : assetIdArg;
        if (assetId < 0) {
            throw new McpToolException("参数 assetId 不能为负数");
        }

        Boolean excludeBudgetArg = McpLedgerTools.optBoolean(args, "excludeFromBudget");
        Boolean excludeStatsArg = McpLedgerTools.optBoolean(args, "excludeFromStats");
        final boolean excludeFromBudget = type == 0 && Boolean.TRUE.equals(excludeBudgetArg);
        final boolean excludeFromStats = Boolean.TRUE.equals(excludeStatsArg);

        String tagsRaw = McpLedgerTools.optString(args, "tags");
        final String tags = tagsRaw == null ? "" : TagManager.encodeTags(TagManager.parseTags(tagsRaw));

        String currencyRaw = McpLedgerTools.optString(args, "currencySymbol");
        final String currencyArg = currencyRaw == null ? null : currencyRaw.trim();
        if (currencyArg != null && currencyArg.isEmpty()) {
            throw new McpToolException("参数 currencySymbol 不能为空");
        }

        final Long ledgerArg = McpLedgerTools.optLong(args, "ledgerId");

        AppDatabase db = AppDatabase.getDatabase(ctx);
        final Transaction[] resultHolder = new Transaction[1];
        final Map<Integer, AssetTouch> touched = new LinkedHashMap<>();

        try {
            db.runInTransaction(() -> {
                long ledgerId;
                if (ledgerArg != null) {
                    if (ledgerArg <= 0L) {
                        throw new AbortException("参数 ledgerId 必须为正数（具体账本 ID）");
                    }
                    ledgerId = ledgerArg;
                } else {
                    try {
                        ledgerId = LedgerManager.resolveInAppDefaultTargetLedgerIdSync(ctx);
                    } catch (Throwable t) {
                        ledgerId = LedgerManager.getDefaultLedgerIdSync(ctx);
                    }
                }
                validateAssignableLedger(db, ledgerId);
                validateNewAsset(db, assetId);

                Transaction tx = new Transaction(date, type, category, amount, note, remark);
                tx.subCategory = subCategory;
                tx.assetId = assetId;
                tx.excludeFromBudget = excludeFromBudget;
                tx.excludeFromStats = excludeFromStats;
                tx.ledgerId = ledgerId;
                tx.tags = tags;
                if (currencyArg != null) {
                    tx.currencySymbol = currencyArg;
                } else if (assetId != 0) {
                    AssetAccount asset = db.assetAccountDao().getAssetByIdSync(assetId);
                    if (asset != null && asset.currencySymbol != null && !asset.currencySymbol.isEmpty()) {
                        tx.currencySymbol = asset.currencySymbol;
                    }
                }
                try {
                    TagManager.autoPopulateTagsIfNeeded(ctx, tx);
                } catch (Throwable ignored) {
                }
                applyAssetEffects(db, tx, touched);
                long newId = db.transactionDao().insertAndReturnId(tx);
                tx.id = (int) newId;
                resultHolder[0] = tx;
            });
        } catch (AbortException e) {
            throw new McpToolException(e.getMessage());
        }

        Transaction result = resultHolder[0];
        if (result == null) {
            throw new McpToolException("新增账单失败：未取得插入后的账单");
        }
        afterUpdateOrAdd(ctx, null, result);

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("transaction", McpLedgerTools.transactionDetailJson(ctx, result));
        out.put("assetChanges", assetChangesToJson(touched));
        return out;
    }

    // ==================== delete_transaction ====================

    static JSONObject deleteTransaction(Context ctx, JSONObject args) throws McpToolException, JSONException {
        McpLedgerTools.rejectUnknownArgs(args, "id");
        int id = McpLedgerTools.requireInt(args, "id");
        AppDatabase db = AppDatabase.getDatabase(ctx);
        final Transaction[] deletedHolder = new Transaction[1];
        final Map<Integer, AssetTouch> touched = new LinkedHashMap<>();

        try {
            db.runInTransaction(() -> {
                Transaction tx = db.transactionDao().getByIdSync(id);
                if (tx == null) {
                    throw new AbortException("交易不存在: id=" + id);
                }
                String reason = BulkDeletePolicy.eligibilityReason(tx);
                if (reason != null) {
                    throw new AbortException("该账单不可删除：" + reason);
                }
                String contextReason = contextDeleteSkipReason(db, tx);
                if (contextReason != null) {
                    throw new AbortException("该账单不可删除：" + contextReason);
                }
                revertAssetEffects(db, tx, touched);
                db.transactionDao().delete(tx);
                deletedHolder[0] = tx;
            });
        } catch (AbortException e) {
            throw new McpToolException(e.getMessage());
        }

        Transaction deleted = deletedHolder[0];
        if (deleted == null) {
            throw new McpToolException("删除失败：未取得被删除的账单");
        }
        // 向量样本删除（镜像 FinanceViewModel.deleteTransaction）
        try {
            if (deleted.id > 0) {
                VectorLearningQueue.get(ctx).enqueueDelete(deleted.id);
            }
        } catch (Throwable ignored) {
        }
        triggerBackupAndWidget(ctx);

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("deleted", McpLedgerTools.transactionDetailJson(ctx, deleted));
        out.put("assetChanges", assetChangesToJson(touched));
        return out;
    }
}
