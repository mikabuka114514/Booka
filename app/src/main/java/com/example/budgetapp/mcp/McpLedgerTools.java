package com.example.budgetapp.mcp;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.util.Log;

import com.example.budgetapp.budget.BudgetMath;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetSnapshotSummary;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.LedgerEntity;
import com.example.budgetapp.database.RecurringRule;
import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimPayout;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.SavingPlan;
import com.example.budgetapp.database.SavingPlanEntry;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.LedgerManager;
import com.example.budgetapp.util.MonthlyBudget;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MCP 只读工具实现（1.1.0 起新增）：
 * get_transaction / list_ledgers / get_budget / list_goals / list_saving_plans /
 * list_recurring_rules / list_reimbursements / get_asset_trend / get_category_stats。
 *
 * <p>全部只读，只调用 DAO 的同步查询接口或纯计算工具，不修改任何数据。</p>
 */
final class McpLedgerTools {

    private static final String TAG = "McpLedgerTools";
    private static final double REIMBURSE_EPSILON = 0.004;

    private McpLedgerTools() {
    }

    // ==================== 参数解析工具（包内共用） ====================

    static void rejectUnknownArgs(JSONObject args, String... allowed) throws McpToolException {
        if (args == null) {
            return;
        }
        java.util.Iterator<String> it = args.keys();
        while (it.hasNext()) {
            String key = it.next();
            boolean ok = false;
            for (String a : allowed) {
                if (a.equals(key)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                throw new McpToolException("未知参数: " + key);
            }
        }
    }

    static boolean hasArg(JSONObject args, String key) {
        return args != null && args.has(key) && !args.isNull(key);
    }

    static String optString(JSONObject args, String key) throws McpToolException {
        if (!hasArg(args, key)) {
            return null;
        }
        Object v = args.opt(key);
        if (!(v instanceof String)) {
            throw new McpToolException("参数 " + key + " 必须为字符串");
        }
        return (String) v;
    }

    static Integer optInt(JSONObject args, String key) throws McpToolException {
        Long l = optLong(args, key);
        if (l == null) {
            return null;
        }
        if (l < Integer.MIN_VALUE || l > Integer.MAX_VALUE) {
            throw new McpToolException("参数 " + key + " 超出整数范围");
        }
        return l.intValue();
    }

    static Long optLong(JSONObject args, String key) throws McpToolException {
        if (!hasArg(args, key)) {
            return null;
        }
        Object v = args.opt(key);
        if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
            return ((Number) v).longValue();
        }
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (!Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d)
                    && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) {
                return (long) d;
            }
        }
        throw new McpToolException("参数 " + key + " 必须为整数");
    }

    static Double optDouble(JSONObject args, String key) throws McpToolException {
        if (!hasArg(args, key)) {
            return null;
        }
        Object v = args.opt(key);
        if (!(v instanceof Number)) {
            throw new McpToolException("参数 " + key + " 必须为数字");
        }
        double d = ((Number) v).doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            throw new McpToolException("参数 " + key + " 不是有效数字");
        }
        return d;
    }

    static Boolean optBoolean(JSONObject args, String key) throws McpToolException {
        if (!hasArg(args, key)) {
            return null;
        }
        Object v = args.opt(key);
        if (!(v instanceof Boolean)) {
            throw new McpToolException("参数 " + key + " 必须为布尔值 true/false");
        }
        return (Boolean) v;
    }

    static int requireInt(JSONObject args, String key) throws McpToolException {
        Integer v = optInt(args, key);
        if (v == null) {
            throw new McpToolException("缺少必填参数: " + key);
        }
        return v;
    }

    /**
     * 解析日期参数，支持：
     * - 毫秒时间戳（数字）；
     * - "yyyy-MM-dd HH:mm" / "yyyy-MM-dd HH:mm:ss" / "yyyy-MM-ddTHH:mm(:ss)"；
     * - "yyyy-MM-dd"（仅日期：若给了 preserveTimeFromMillis，则保留其时分秒，否则取 00:00:00）。
     */
    static Long optDateMillis(JSONObject args, String key, Long preserveTimeFromMillis) throws McpToolException {
        if (!hasArg(args, key)) {
            return null;
        }
        Object v = args.opt(key);
        if (v instanceof Number) {
            long ms = ((Number) v).longValue();
            if (ms <= 0L) {
                throw new McpToolException("参数 " + key + " 必须为正的毫秒时间戳");
            }
            return ms;
        }
        if (!(v instanceof String)) {
            throw new McpToolException("参数 " + key + " 必须为时间字符串或毫秒时间戳");
        }
        String s = ((String) v).trim();
        if (s.isEmpty()) {
            throw new McpToolException("参数 " + key + " 不能为空");
        }
        String norm = s.replace('T', ' ').replace('/', '-');
        ZoneId zone = ZoneId.systemDefault();
        String[] dateTimePatterns = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-M-d H:m:s", "yyyy-M-d H:m"};
        for (String pattern : dateTimePatterns) {
            try {
                LocalDateTime ldt = LocalDateTime.parse(norm, DateTimeFormatter.ofPattern(pattern));
                return ldt.atZone(zone).toInstant().toEpochMilli();
            } catch (Throwable ignored) {
            }
        }
        String[] datePatterns = {"yyyy-MM-dd", "yyyy-M-d"};
        for (String pattern : datePatterns) {
            try {
                LocalDate ld = LocalDate.parse(norm, DateTimeFormatter.ofPattern(pattern));
                LocalTime time = LocalTime.MIDNIGHT;
                if (preserveTimeFromMillis != null && preserveTimeFromMillis > 0L) {
                    time = Instant.ofEpochMilli(preserveTimeFromMillis).atZone(zone).toLocalTime();
                }
                return ld.atTime(time).atZone(zone).toInstant().toEpochMilli();
            } catch (Throwable ignored) {
            }
        }
        throw new McpToolException("参数 " + key + " 时间格式无法识别，请用 yyyy-MM-dd HH:mm 或 yyyy-MM-dd（也可以传毫秒时间戳）");
    }

    // ==================== 共用查询与格式化 ====================

    static YearMonth parseMonth(String month) throws McpToolException {
        if (month == null || !month.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
            throw new McpToolException("参数 month 必须为 yyyy-MM 格式（例如 2026-12）");
        }
        try {
            return YearMonth.parse(month);
        } catch (Throwable t) {
            throw new McpToolException("参数 month 不是有效的月份: " + month);
        }
    }

    static LocalDate parseDateOnly(String raw, String argName) throws McpToolException {
        if (raw == null || raw.trim().isEmpty()) {
            throw new McpToolException("参数 " + argName + " 不能为空");
        }
        String norm = raw.trim().replace('/', '-');
        String[] patterns = {"yyyy-MM-dd", "yyyy-M-d"};
        for (String pattern : patterns) {
            try {
                return LocalDate.parse(norm, DateTimeFormatter.ofPattern(pattern));
            } catch (Throwable ignored) {
            }
        }
        throw new McpToolException("参数 " + argName + " 必须为 yyyy-MM-dd 格式");
    }

    static long dayStartMillis(LocalDate date) {
        return date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static long monthStartMillis(YearMonth ym) {
        return ym.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static long monthEndExclusiveMillis(YearMonth ym) {
        return ym.plusMonths(1).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static long safeEffectiveLedgerId(Context ctx) {
        try {
            return LedgerManager.getEffectiveLedgerId(ctx);
        } catch (Throwable t) {
            return LedgerManager.TOTAL_LEDGER_ID;
        }
    }

    /** 解析可选 ledgerId 参数：缺省为当前生效账本；0 表示总账本；正数必须是存在的账本。 */
    static long resolveLedgerId(Context ctx, JSONObject args) throws McpToolException {
        Long arg = optLong(args, "ledgerId");
        if (arg == null) {
            return safeEffectiveLedgerId(ctx);
        }
        long ledgerId = arg;
        if (ledgerId < 0L) {
            throw new McpToolException("参数 ledgerId 不能为负数（0 表示总账本）");
        }
        if (ledgerId > 0L) {
            LedgerEntity ledger = AppDatabase.getDatabase(ctx).ledgerDao().getLedgerByIdSync(ledgerId);
            if (ledger == null) {
                throw new McpToolException("账本不存在: ledgerId=" + ledgerId);
            }
        }
        return ledgerId;
    }

    static List<Transaction> queryRange(Context ctx, long start, long end, long ledgerId) {
        List<Transaction> list = AppDatabase.getDatabase(ctx).transactionDao()
                .getTransactionsByRangeAndLedgerSync(start, end, ledgerId);
        return list == null ? new ArrayList<Transaction>() : list;
    }

    static String fmtDateTime(long millis) {
        if (millis <= 0L) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis));
    }

    static String fmtDate(long millis) {
        if (millis <= 0L) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(millis));
    }

    static String nz(String s) {
        return s == null ? "" : s;
    }

    static double round2(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return 0.0;
        }
        return Math.round(v * 100.0) / 100.0;
    }

    static String typeLabel(int type) {
        switch (type) {
            case 0:
                return "expense";
            case 1:
                return "income";
            case 2:
                return "transfer";
            case 3:
                return "borrow";
            case 4:
                return "lend";
            default:
                return "unknown";
        }
    }

    static String reimburseStatusLabel(int status) {
        switch (status) {
            case Transaction.REIMBURSE_NONE:
                return "none";
            case Transaction.REIMBURSE_PENDING:
                return "pending";
            case Transaction.REIMBURSE_DONE:
                return "done";
            default:
                return "unknown";
        }
    }

    static Map<Integer, String> loadAssetNames(Context ctx) {
        Map<Integer, String> map = new HashMap<>();
        try {
            List<AssetAccount> assets = AppDatabase.getDatabase(ctx).assetAccountDao().getAllAssetsSync();
            if (assets != null) {
                for (AssetAccount a : assets) {
                    if (a != null && a.name != null) {
                        map.put(a.id, a.name);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "loadAssetNames failed: " + t.getMessage());
        }
        return map;
    }

    static Map<Long, String> loadLedgerNames(Context ctx) {
        Map<Long, String> map = new HashMap<>();
        try {
            List<LedgerEntity> ledgers = AppDatabase.getDatabase(ctx).ledgerDao().getAllLedgersSync();
            if (ledgers != null) {
                for (LedgerEntity l : ledgers) {
                    if (l != null) {
                        map.put(l.id, nz(l.name));
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "loadLedgerNames failed: " + t.getMessage());
        }
        return map;
    }

    /** 单笔账单的完整 JSON 表示（搜索/编辑前后对比共用）。 */
    static JSONObject transactionDetailJson(Context ctx, Transaction t) throws JSONException {
        Map<Integer, String> assetNames = loadAssetNames(ctx);
        Map<Long, String> ledgerNames = loadLedgerNames(ctx);
        JSONObject o = new JSONObject();
        o.put("id", t.id);
        o.put("date", fmtDateTime(t.date));
        o.put("dateEpochMs", t.date);
        o.put("type", typeLabel(t.type));
        o.put("typeCode", t.type);
        o.put("amount", t.amount);
        o.put("effectiveAmount", round2(t.getEffectiveAmount()));
        o.put("category", nz(t.category));
        o.put("subCategory", nz(t.subCategory));
        o.put("note", nz(t.note));
        o.put("remark", nz(t.remark));
        o.put("currencySymbol", nz(t.currencySymbol));
        o.put("assetId", t.assetId);
        String assetName = assetNames.get(t.assetId);
        o.put("accountName", assetName != null ? assetName : JSONObject.NULL);
        o.put("ledgerId", t.ledgerId);
        String ledgerName = ledgerNames.get(t.ledgerId);
        o.put("ledgerName", ledgerName != null ? ledgerName : JSONObject.NULL);
        o.put("settled", t.isSettled);
        o.put("excludeFromBudget", t.excludeFromBudget);
        o.put("excludeFromStats", t.excludeFromStats);
        o.put("tags", nz(t.tags));
        o.put("targetObject", nz(t.targetObject));
        o.put("recurringRuleId", t.recurringRuleId);
        o.put("amortizeMonths", t.amortizeMonths);
        o.put("reimburseStatus", t.reimburseStatus);
        o.put("reimburseStatusLabel", reimburseStatusLabel(t.reimburseStatus));
        o.put("reimbursedAmount", round2(t.reimbursedAmount));
        o.put("pendingReimburseAmount", round2(t.getPendingReimburseAmount()));
        o.put("reimburseTime", fmtDateTime(t.reimburseTime));
        o.put("reimburseAssetId", t.reimburseAssetId);
        o.put("hasPhoto", t.photoPath != null && !t.photoPath.isEmpty());
        return o;
    }

    /** 判断账单是否关联存钱计划（存钱计划存取会写 saving_plan_entries.transactionId）。 */
    static boolean isLinkedToSavingPlan(AppDatabase db, int txId) {
        try (Cursor cursor = db.query(
                "SELECT COUNT(*) FROM saving_plan_entries WHERE transactionId = ?",
                new Object[]{txId})) {
            return cursor.moveToFirst() && cursor.getInt(0) > 0;
        } catch (Throwable t) {
            // fail-closed：无法确认时按“已关联”处理
            return true;
        }
    }

    // ==================== get_transaction ====================

    static JSONObject getTransaction(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args, "id");
        int id = requireInt(args, "id");
        Transaction t = AppDatabase.getDatabase(ctx).transactionDao().getByIdSync(id);
        if (t == null) {
            throw new McpToolException("交易不存在: id=" + id);
        }
        return transactionDetailJson(ctx, t);
    }

    // ==================== list_ledgers ====================

    static JSONObject listLedgers(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args);
        List<LedgerEntity> ledgers = AppDatabase.getDatabase(ctx).ledgerDao().getAllLedgersSync();
        long effective = safeEffectiveLedgerId(ctx);
        JSONObject out = new JSONObject();
        out.put("multiLedgerEnabled", LedgerManager.isMultiLedgerEnabled(ctx));
        out.put("effectiveLedgerId", effective);
        JSONArray arr = new JSONArray();
        if (ledgers != null) {
            for (LedgerEntity l : ledgers) {
                if (l == null) {
                    continue;
                }
                JSONObject o = new JSONObject();
                o.put("id", l.id);
                o.put("name", nz(l.name));
                o.put("description", nz(l.description));
                o.put("type", nz(l.type));
                o.put("isDefault", l.isDefault);
                o.put("includeInTotal", l.includeInTotal);
                o.put("isArchived", l.isArchived);
                arr.put(o);
            }
        }
        out.put("ledgers", arr);
        return out;
    }

    // ==================== get_budget ====================

    static JSONObject getBudget(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args, "month", "ledgerId");
        String monthArg = optString(args, "month");
        YearMonth ym = (monthArg == null || monthArg.trim().isEmpty())
                ? YearMonth.now() : parseMonth(monthArg.trim());
        long ledgerId = resolveLedgerId(ctx, args);

        long start = monthStartMillis(ym);
        long endExclusive = monthEndExclusiveMillis(ym);
        List<Transaction> txs = queryRange(ctx, start, endExclusive - 1L, ledgerId);

        SharedPreferences prefs = ctx.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean enabled = prefs.getBoolean("is_budget_enabled", false);
        boolean detailed = prefs.getBoolean("is_detailed_budget_enabled", false);

        double budget = enabled ? MonthlyBudget.resolve(ctx, ym) : 0.0;
        double spent = BudgetMath.spentInMonth(txs, ym);
        double remaining = budget - spent;

        JSONObject out = new JSONObject();
        out.put("month", ym.toString());
        out.put("ledgerId", ledgerId);
        out.put("enabled", enabled);
        out.put("detailed", detailed);
        out.put("budget", round2(budget));
        out.put("spent", round2(spent));
        out.put("remaining", round2(remaining));
        out.put("overBudget", enabled && BudgetMath.isOverBudget(budget, spent));

        JSONArray categories = new JSONArray();
        if (enabled && detailed) {
            List<String> expenseCategories = null;
            try {
                expenseCategories = CategoryManager.getExpenseCategories(ctx);
            } catch (Throwable ignored) {
            }
            if (expenseCategories != null) {
                for (String cat : expenseCategories) {
                    if (cat == null) {
                        continue;
                    }
                    float limit = prefs.getFloat("budget_cat_" + cat, 0f);
                    if (limit <= 0f) {
                        continue;
                    }
                    double catSpent = 0.0;
                    for (Transaction t : txs) {
                        if (t == null || t.type != 0 || !t.isSettled || t.excludeFromBudget) {
                            continue;
                        }
                        if ("资产互转".equals(t.category)) {
                            continue;
                        }
                        if (!cat.equals(t.category)) {
                            continue;
                        }
                        if (t.date < start || t.date >= endExclusive) {
                            continue;
                        }
                        catSpent += t.getEffectiveAmount();
                    }
                    JSONObject c = new JSONObject();
                    c.put("name", cat);
                    c.put("budget", round2(limit));
                    c.put("spent", round2(catSpent));
                    c.put("remaining", round2(limit - catSpent));
                    c.put("overBudget", BudgetMath.isOverBudget(limit, catSpent));
                    categories.put(c);
                }
            }
        }
        out.put("categories", categories);
        return out;
    }

    // ==================== list_goals ====================

    static JSONArray listGoals(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args);
        List<Goal> goals = AppDatabase.getDatabase(ctx).goalDao().getAllGoalsSync();
        JSONArray arr = new JSONArray();
        if (goals == null) {
            return arr;
        }
        for (Goal g : goals) {
            if (g == null) {
                continue;
            }
            JSONObject o = new JSONObject();
            o.put("id", g.id);
            o.put("name", nz(g.name));
            o.put("targetAmount", round2(g.targetAmount));
            o.put("savedAmount", round2(g.savedAmount));
            o.put("remainingAmount", round2(Math.max(0.0, g.targetAmount - g.savedAmount)));
            double pct = g.targetAmount > 0.0 ? g.savedAmount * 100.0 / g.targetAmount : 0.0;
            o.put("progressPercent", round2(pct));
            o.put("isPriority", g.isPriority);
            o.put("isFinished", g.isFinished);
            o.put("createdAt", fmtDateTime(g.createdAt));
            o.put("finishedDate", fmtDateTime(g.finishedDate));
            arr.put(o);
        }
        return arr;
    }

    // ==================== list_saving_plans ====================

    private static String savingPlanStatusName(int status) {
        switch (status) {
            case SavingPlan.STATUS_ACTIVE:
                return "active";
            case SavingPlan.STATUS_PAUSED:
                return "paused";
            case SavingPlan.STATUS_COMPLETED:
                return "completed";
            case SavingPlan.STATUS_ARCHIVED:
                return "archived";
            default:
                return "unknown";
        }
    }

    static JSONObject listSavingPlans(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args, "planId");
        Integer planId = optInt(args, "planId");
        AppDatabase db = AppDatabase.getDatabase(ctx);
        Map<Integer, String> assetNames = loadAssetNames(ctx);

        List<SavingPlan> plans;
        if (planId != null) {
            SavingPlan one = db.savingPlanDao().getByIdSync(planId);
            if (one == null) {
                throw new McpToolException("存钱计划不存在: planId=" + planId);
            }
            plans = Collections.singletonList(one);
        } else {
            plans = db.savingPlanDao().getAllSync();
        }

        JSONArray arr = new JSONArray();
        if (plans != null) {
            for (SavingPlan p : plans) {
                if (p == null) {
                    continue;
                }
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", nz(p.name));
                o.put("ruleType", nz(p.ruleType));
                o.put("preset", nz(p.preset));
                o.put("frequency", nz(p.frequency));
                o.put("periodCount", p.periodCount);
                o.put("currencySymbol", nz(p.currencySymbol));
                o.put("startAmount", round2(p.startAmountCents / 100.0));
                o.put("stepAmount", round2(p.stepCents / 100.0));
                o.put("targetAmount", round2(p.targetCents / 100.0));
                long savedCents = 0L;
                int entryCount = 0;
                int completedPeriods = 0;
                try {
                    savedCents = db.savingPlanDao().getSavedCentsSync(p.id);
                    entryCount = db.savingPlanDao().getEntryCountSync(p.id);
                    completedPeriods = db.savingPlanDao().getCompletedPeriodCountSync(p.id);
                } catch (Throwable ignored) {
                }
                double savedAmount = round2(savedCents / 100.0);
                o.put("savedAmount", savedAmount);
                o.put("remainingAmount", round2(Math.max(0.0, p.targetCents / 100.0 - savedAmount)));
                o.put("startDate", fmtDate(p.startDate));
                o.put("startDateEpochMs", p.startDate);
                o.put("sourceAssetId", p.sourceAssetId);
                String sourceName = assetNames.get(p.sourceAssetId);
                o.put("sourceAccountName", sourceName != null ? sourceName : JSONObject.NULL);
                o.put("targetAssetId", p.targetAssetId);
                String targetName = assetNames.get(p.targetAssetId);
                o.put("targetAccountName", targetName != null ? targetName : JSONObject.NULL);
                o.put("note", nz(p.note));
                o.put("status", p.status);
                o.put("statusName", savingPlanStatusName(p.status));
                o.put("entryCount", entryCount);
                o.put("completedPeriodCount", completedPeriods);
                o.put("createdAt", fmtDateTime(p.createdAt));
                o.put("updatedAt", fmtDateTime(p.updatedAt));
                if (planId != null) {
                    JSONArray entries = new JSONArray();
                    List<SavingPlanEntry> list = db.savingPlanDao().getEntriesSync(p.id);
                    if (list != null) {
                        int max = Math.min(100, list.size());
                        for (int i = 0; i < max; i++) {
                            SavingPlanEntry e = list.get(i);
                            if (e == null) {
                                continue;
                            }
                            JSONObject eo = new JSONObject();
                            eo.put("id", e.id);
                            eo.put("periodIndex", e.periodIndex);
                            eo.put("dueDate", fmtDate(e.dueDate));
                            eo.put("amount", round2(e.amountCents / 100.0));
                            eo.put("direction", e.direction);
                            eo.put("directionName", e.direction == 1 ? "存入" : (e.direction == -1 ? "取出" : "未知"));
                            eo.put("occurredAt", fmtDateTime(e.occurredAt));
                            eo.put("transactionId", e.transactionId);
                            eo.put("note", nz(e.note));
                            entries.put(eo);
                        }
                    }
                    o.put("entries", entries);
                }
                arr.put(o);
            }
        }
        JSONObject out = new JSONObject();
        out.put("plans", arr);
        return out;
    }

    // ==================== list_recurring_rules ====================

    static JSONObject listRecurringRules(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args);
        AppDatabase db = AppDatabase.getDatabase(ctx);
        Map<Integer, String> assetNames = loadAssetNames(ctx);

        JSONArray rulesArr = new JSONArray();
        List<RecurringRule> rules = db.recurringRuleDao().getAllRulesSync();
        if (rules != null) {
            for (RecurringRule r : rules) {
                if (r == null) {
                    continue;
                }
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("type", r.type);
                o.put("typeName", r.type == 0 ? "expense" : (r.type == 1 ? "income" : "unknown"));
                o.put("amount", r.amount);
                o.put("currencySymbol", nz(r.currencySymbol));
                o.put("category", nz(r.category));
                o.put("subCategory", nz(r.subCategory));
                o.put("assetId", r.assetId);
                o.put("accountName", assetNames.containsKey(r.assetId) ? assetNames.get(r.assetId) : JSONObject.NULL);
                o.put("periodUnit", nz(r.periodUnit));
                o.put("periodInterval", r.periodInterval);
                o.put("startDate", fmtDate(r.startDate));
                o.put("startDateEpochMs", r.startDate);
                o.put("endDate", r.endDate > 0L ? fmtDate(r.endDate) : "");
                o.put("triggerTime", nz(r.triggerTime));
                o.put("note", nz(r.note));
                o.put("isEnabled", r.isEnabled);
                o.put("createTime", fmtDateTime(r.createTime));
                rulesArr.put(o);
            }
        }

        JSONArray renewalsArr = new JSONArray();
        try {
            List<RenewalItem> renewals = new AssistantConfig(ctx).getRenewalList();
            if (renewals != null) {
                for (RenewalItem r : renewals) {
                    if (r == null) {
                        continue;
                    }
                    JSONObject o = new JSONObject();
                    o.put("id", nz(r.id));
                    o.put("object", nz(r.object));
                    o.put("amount", round2(r.amount));
                    o.put("period", nz(r.period));
                    o.put("year", r.year);
                    o.put("month", r.month);
                    o.put("day", r.day);
                    o.put("durationValue", r.durationValue);
                    o.put("durationUnit", nz(r.durationUnit));
                    renewalsArr.put(o);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "read auto renewals failed: " + t.getMessage());
        }

        JSONObject out = new JSONObject();
        out.put("rules", rulesArr);
        out.put("autoRenewals", renewalsArr);
        return out;
    }

    // ==================== list_reimbursements ====================

    static JSONObject listReimbursements(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args, "ledgerId", "limit");
        long ledgerId = resolveLedgerId(ctx, args);
        Integer limitArg = optInt(args, "limit");
        int limit = limitArg == null ? 100 : Math.max(1, Math.min(500, limitArg));

        AppDatabase db = AppDatabase.getDatabase(ctx);
        Map<Integer, String> assetNames = loadAssetNames(ctx);
        List<Transaction> txs = queryRange(ctx, Long.MIN_VALUE, Long.MAX_VALUE, ledgerId);

        List<Transaction> matched = new ArrayList<>();
        double pendingAmountTotal = 0.0;
        double reimbursedTotal = 0.0;
        int pendingCount = 0;
        for (Transaction t : txs) {
            if (t == null || t.type != 0 || !t.isSettled) {
                continue;
            }
            boolean hasReimburse = t.reimburseStatus != Transaction.REIMBURSE_NONE
                    || t.reimbursedAmount > REIMBURSE_EPSILON;
            if (!hasReimburse) {
                continue;
            }
            matched.add(t);
            pendingAmountTotal += t.getPendingReimburseAmount();
            reimbursedTotal += Math.max(0.0, t.reimbursedAmount);
            if (t.getPendingReimburseAmount() > REIMBURSE_EPSILON) {
                pendingCount++;
            }
        }
        Collections.sort(matched, (a, b) -> {
            int c = Long.compare(b.date, a.date);
            return c != 0 ? c : Integer.compare(b.id, a.id);
        });

        JSONArray items = new JSONArray();
        int itemCount = Math.min(limit, matched.size());
        for (int i = 0; i < itemCount; i++) {
            Transaction t = matched.get(i);
            JSONObject o = new JSONObject();
            o.put("id", t.id);
            o.put("date", fmtDateTime(t.date));
            o.put("type", typeLabel(t.type));
            o.put("typeCode", t.type);
            o.put("amount", t.amount);
            o.put("category", nz(t.category));
            o.put("subCategory", nz(t.subCategory));
            o.put("note", nz(t.note));
            o.put("remark", nz(t.remark));
            o.put("assetId", t.assetId);
            o.put("accountName", assetNames.containsKey(t.assetId) ? assetNames.get(t.assetId) : JSONObject.NULL);
            o.put("reimburseStatus", t.reimburseStatus);
            o.put("reimburseStatusLabel", reimburseStatusLabel(t.reimburseStatus));
            o.put("reimbursedAmount", round2(t.reimbursedAmount));
            o.put("pendingReimburseAmount", round2(t.getPendingReimburseAmount()));
            o.put("reimburseTime", fmtDateTime(t.reimburseTime));
            o.put("reimburseAssetId", t.reimburseAssetId);
            items.put(o);
        }

        // 报销单（仅未归档）
        JSONArray claimsArr = new JSONArray();
        try {
            List<ReimbursementClaim> claims = db.reimbursementClaimDao().getActiveClaimsSync();
            if (claims != null) {
                for (ReimbursementClaim c : claims) {
                    if (c == null) {
                        continue;
                    }
                    List<ReimbursementClaimItem> claimItems = db.reimbursementClaimDao().getItemsSync(c.id);
                    double total = 0.0;
                    double reim = 0.0;
                    double remain = 0.0;
                    int count = 0;
                    if (claimItems != null) {
                        for (ReimbursementClaimItem ci : claimItems) {
                            if (ci == null) {
                                continue;
                            }
                            count++;
                            Transaction t = db.transactionDao().getByIdSync(ci.transactionId);
                            if (t == null) {
                                continue;
                            }
                            total += t.amount;
                            double done = Math.min(t.amount, Math.max(0.0, t.reimbursedAmount));
                            reim += done;
                            remain += Math.max(0.0, t.amount - done);
                        }
                    }
                    JSONObject co = new JSONObject();
                    co.put("id", c.id);
                    co.put("title", nz(c.title));
                    co.put("payer", nz(c.payer));
                    co.put("currencySymbol", nz(c.currencySymbol));
                    co.put("note", nz(c.note));
                    co.put("status", c.settledAt > 0L ? "settled" : (c.submittedAt > 0L ? "submitted" : "draft"));
                    co.put("submittedAt", fmtDateTime(c.submittedAt));
                    co.put("settledAt", fmtDateTime(c.settledAt));
                    co.put("itemCount", count);
                    co.put("totalAmount", round2(total));
                    co.put("reimbursedAmount", round2(reim));
                    co.put("remainingAmount", round2(remain));
                    JSONArray payoutsArr = new JSONArray();
                    try {
                        List<ReimbursementClaimPayout> payouts = db.reimbursementClaimDao().getPayoutsSync(c.id);
                        if (payouts != null) {
                            for (ReimbursementClaimPayout p : payouts) {
                                if (p == null) {
                                    continue;
                                }
                                JSONObject po = new JSONObject();
                                po.put("id", p.id);
                                po.put("amount", round2(p.amountCents / 100.0));
                                po.put("assetId", p.assetId);
                                po.put("receivedAt", fmtDateTime(p.receivedAt));
                                po.put("note", nz(p.note));
                                payoutsArr.put(po);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    co.put("payouts", payoutsArr);
                    claimsArr.put(co);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "read reimbursement claims failed: " + t.getMessage());
        }

        JSONObject summary = new JSONObject();
        summary.put("itemCount", matched.size());
        summary.put("pendingCount", pendingCount);
        summary.put("pendingAmount", round2(pendingAmountTotal));
        summary.put("reimbursedTotal", round2(reimbursedTotal));

        JSONObject out = new JSONObject();
        out.put("ledgerId", ledgerId);
        out.put("summary", summary);
        out.put("items", items);
        out.put("claims", claimsArr);
        return out;
    }

    // ==================== get_asset_trend ====================

    static JSONObject getAssetTrend(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args, "days");
        Integer daysArg = optInt(args, "days");
        int days = daysArg == null ? 30 : Math.max(1, Math.min(365, daysArg));
        List<AssetSnapshotSummary> all = AppDatabase.getDatabase(ctx).assetSnapshotDao().getSummariesSync();
        JSONArray points = new JSONArray();
        List<String> dayOrder = new ArrayList<>();
        if (all != null) {
            for (AssetSnapshotSummary s : all) {
                if (s == null || s.snapshotDay == null) {
                    continue;
                }
                if (!dayOrder.contains(s.snapshotDay)) {
                    dayOrder.add(s.snapshotDay);
                }
            }
            if (dayOrder.size() > days) {
                dayOrder = new ArrayList<>(dayOrder.subList(dayOrder.size() - days, dayOrder.size()));
            }
            for (AssetSnapshotSummary s : all) {
                if (s == null || s.snapshotDay == null || !dayOrder.contains(s.snapshotDay)) {
                    continue;
                }
                JSONObject o = new JSONObject();
                o.put("snapshotDay", s.snapshotDay);
                o.put("currencySymbol", nz(s.currencySymbol));
                o.put("totalAssets", round2(s.totalAssets));
                o.put("totalLiabilities", round2(s.totalLiabilities));
                o.put("netWorth", round2(s.netWorth));
                points.put(o);
            }
        }
        JSONObject out = new JSONObject();
        out.put("days", days);
        out.put("pointCount", points.length());
        out.put("points", points);
        return out;
    }

    // ==================== get_category_stats ====================

    private static final class CatStat {
        double amount;
        int count;
    }

    static JSONObject getCategoryStats(Context ctx, JSONObject args) throws McpToolException, JSONException {
        rejectUnknownArgs(args, "month", "ledgerId");
        String monthArg = optString(args, "month");
        YearMonth ym = (monthArg == null || monthArg.trim().isEmpty())
                ? YearMonth.now() : parseMonth(monthArg.trim());
        long ledgerId = resolveLedgerId(ctx, args);

        long start = monthStartMillis(ym);
        long endExclusive = monthEndExclusiveMillis(ym);
        List<Transaction> txs = queryRange(ctx, start, endExclusive - 1L, ledgerId);

        Map<String, CatStat> expenseMap = new LinkedHashMap<>();
        Map<String, CatStat> incomeMap = new LinkedHashMap<>();
        double expenseTotal = 0.0;
        double incomeTotal = 0.0;
        int expenseCount = 0;
        int incomeCount = 0;

        for (Transaction t : txs) {
            if (t == null || !t.isSettled || t.excludeFromStats) {
                continue;
            }
            if (t.date < start || t.date >= endExclusive) {
                continue;
            }
            if (t.type != 0 && t.type != 1) {
                continue;
            }
            if ("资产互转".equals(t.category)) {
                continue;
            }
            String cat = (t.category == null || t.category.trim().isEmpty()) ? "其他" : t.category.trim();
            if (t.type == 0) {
                double amount = t.getEffectiveAmount();
                expenseTotal += amount;
                expenseCount++;
                CatStat stat = expenseMap.get(cat);
                if (stat == null) {
                    stat = new CatStat();
                    expenseMap.put(cat, stat);
                }
                stat.amount += amount;
                stat.count++;
            } else {
                double amount = t.amount;
                incomeTotal += amount;
                incomeCount++;
                CatStat stat = incomeMap.get(cat);
                if (stat == null) {
                    stat = new CatStat();
                    incomeMap.put(cat, stat);
                }
                stat.amount += amount;
                stat.count++;
            }
        }

        JSONArray expenseArr = catStatsToJson(expenseMap, expenseTotal);
        JSONArray incomeArr = catStatsToJson(incomeMap, incomeTotal);

        JSONObject out = new JSONObject();
        out.put("month", ym.toString());
        out.put("ledgerId", ledgerId);
        out.put("expenseTotal", round2(expenseTotal));
        out.put("expenseCount", expenseCount);
        out.put("incomeTotal", round2(incomeTotal));
        out.put("incomeCount", incomeCount);
        out.put("balance", round2(incomeTotal - expenseTotal));
        out.put("expense", expenseArr);
        out.put("income", incomeArr);
        return out;
    }

    private static JSONArray catStatsToJson(Map<String, CatStat> map, double total) throws JSONException {
        List<Map.Entry<String, CatStat>> list = new ArrayList<>(map.entrySet());
        Collections.sort(list, (a, b) -> Double.compare(b.getValue().amount, a.getValue().amount));
        JSONArray arr = new JSONArray();
        for (Map.Entry<String, CatStat> e : list) {
            JSONObject o = new JSONObject();
            o.put("category", e.getKey());
            o.put("amount", round2(e.getValue().amount));
            o.put("count", e.getValue().count);
            o.put("percent", total > 0.0 ? round2(e.getValue().amount * 100.0 / total) : 0.0);
            arr.put(o);
        }
        return arr;
    }
}