package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 多账本「分类 / 标签 / 商户」轻量隔离存储。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>新建项在当前物理账本创建时绑定到该账本，其他账本默认不可用（总账本视图始终显示全部）。</li>
 *   <li>任何项都可以在某个账本内单独「隐藏」（仅影响该账本的记账选择），与全账本彻底删除区分。</li>
 *   <li>所有状态写入 app_prefs，随 BackupManager 的 appPreferences 自动导出/恢复。</li>
 * </ul>
 */
public final class LedgerItemScope {

    public static final String KIND_EXPENSE_CATEGORY = "expense_cat";
    public static final String KIND_INCOME_CATEGORY = "income_cat";
    public static final String KIND_TAG = "tag";
    public static final String KIND_MERCHANT = "merchant";
    public static final String KIND_SUBCATEGORY = "subcat";

    private static final String PREF_NAME = "app_prefs";
    private static final String PREFIX_HIDDEN = "ledger_item_hidden_";
    private static final String PREFIX_ORIGIN = "ledger_item_origin_";

    private LedgerItemScope() {
    }

    /** 当前物理账本 ID；未开启多账本或当前在「总账本」时返回 0（不做隔离，显示全部）。 */
    public static long activeScopeLedgerId(Context context) {
        if (context == null) return 0L;
        try {
            if (!LedgerManager.isMultiLedgerEnabled(context)) return 0L;
            long active = LedgerManager.getActiveLedgerId(context);
            return active > 0L ? active : 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static String hiddenKey(String kind, long ledgerId) {
        return PREFIX_HIDDEN + kind + "_" + ledgerId;
    }

    private static String originKey(String kind) {
        return PREFIX_ORIGIN + kind;
    }

    public static Set<String> getHiddenInLedger(Context context, String kind, long ledgerId) {
        if (context == null || ledgerId <= 0L) return new HashSet<>();
        Set<String> stored = prefs(context).getStringSet(hiddenKey(kind, ledgerId), null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }

    public static boolean isHiddenInLedger(Context context, String kind, String name, long ledgerId) {
        if (context == null || ledgerId <= 0L || name == null || name.trim().isEmpty()) return false;
        return getHiddenInLedger(context, kind, ledgerId).contains(name.trim());
    }

    public static void hideInLedger(Context context, String kind, String name, long ledgerId) {
        if (context == null || ledgerId <= 0L || name == null || name.trim().isEmpty()) return;
        Set<String> set = getHiddenInLedger(context, kind, ledgerId);
        if (set.add(name.trim())) {
            prefs(context).edit().putStringSet(hiddenKey(kind, ledgerId), set).apply();
            notifyChanged(context);
        }
    }

    public static void unhideInLedger(Context context, String kind, String name, long ledgerId) {
        if (context == null || ledgerId <= 0L || name == null) return;
        Set<String> set = getHiddenInLedger(context, kind, ledgerId);
        if (set.remove(name.trim())) {
            prefs(context).edit().putStringSet(hiddenKey(kind, ledgerId), set).apply();
            notifyChanged(context);
        }
    }

    public static long getOriginLedgerId(Context context, String kind, String name) {
        if (context == null || name == null || name.trim().isEmpty()) return 0L;
        String raw = prefs(context).getString(originKey(kind), "");
        if (raw == null || raw.isEmpty()) return 0L;
        try {
            JSONObject obj = new JSONObject(raw);
            return obj.optLong(name.trim(), 0L);
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** 新建项绑定到指定物理账本（已存在绑定时不覆盖）。 */
    public static void bindToLedger(Context context, String kind, String name, long ledgerId) {
        if (context == null || ledgerId <= 0L || name == null || name.trim().isEmpty()) return;
        String trimmed = name.trim();
        synchronized (LedgerItemScope.class) {
            SharedPreferences p = prefs(context);
            String key = originKey(kind);
            String raw = p.getString(key, "");
            JSONObject obj;
            try {
                obj = raw == null || raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
            } catch (Throwable t) {
                obj = new JSONObject();
            }
            if (obj.optLong(trimmed, 0L) > 0L) return;
            try {
                obj.put(trimmed, ledgerId);
                p.edit().putString(key, obj.toString()).apply();
            } catch (Throwable ignored) {
            }
        }
        notifyChanged(context);
    }

    /** 新建项绑定到当前物理账本；总账本/未开启多账本时不绑定。 */
    public static void bindToActiveLedger(Context context, String kind, String name) {
        long active = activeScopeLedgerId(context);
        if (active > 0L) bindToLedger(context, kind, name, active);
    }

    public static boolean isAvailableForLedger(Context context, String kind, String name, long ledgerId) {
        if (context == null || ledgerId <= 0L || name == null || name.trim().isEmpty()) return true;
        String trimmed = name.trim();
        if (isHiddenInLedger(context, kind, trimmed, ledgerId)) return false;
        long origin = getOriginLedgerId(context, kind, trimmed);
        return origin <= 0L || origin == ledgerId;
    }

    public static boolean isAvailableForCurrentLedger(Context context, String kind, String name) {
        long active = activeScopeLedgerId(context);
        if (active <= 0L) return true;
        return isAvailableForLedger(context, kind, name, active);
    }

    public static List<String> filterForLedger(Context context, String kind, List<String> items, long ledgerId) {
        List<String> out = new ArrayList<>();
        if (items == null) return out;
        if (ledgerId <= 0L) {
            out.addAll(items);
            return out;
        }
        for (String item : items) {
            if (item != null && isAvailableForLedger(context, kind, item, ledgerId)) {
                out.add(item);
            }
        }
        return out;
    }

    public static List<String> filterForCurrentLedger(Context context, String kind, List<String> items) {
        long active = activeScopeLedgerId(context);
        return filterForLedger(context, kind, items, active);
    }

    /** 全局删除某项时清理绑定与各账本隐藏记录。 */
    public static synchronized void removeFromScope(Context context, String kind, String name) {
        if (context == null || name == null || name.trim().isEmpty()) return;
        String trimmed = name.trim();
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor editor = p.edit();
        // 清理 origin
        String originRaw = p.getString(originKey(kind), "");
        if (originRaw != null && !originRaw.isEmpty()) {
            try {
                JSONObject obj = new JSONObject(originRaw);
                if (obj.has(trimmed)) {
                    obj.remove(trimmed);
                    editor.putString(originKey(kind), obj.toString());
                }
            } catch (Throwable ignored) {
            }
        }
        // 清理所有账本的隐藏集合
        String hiddenPrefix = PREFIX_HIDDEN + kind + "_";
        for (String key : new ArrayList<>(p.getAll().keySet())) {
            if (key == null || !key.startsWith(hiddenPrefix)) continue;
            Set<String> stored = p.getStringSet(key, null);
            if (stored != null && stored.contains(trimmed)) {
                Set<String> copy = new HashSet<>(stored);
                copy.remove(trimmed);
                editor.putStringSet(key, copy);
            }
        }
        editor.apply();
        notifyChanged(context);
    }

    /** 重命名某项时同步隐藏集合与绑定 origin。 */
    public static synchronized void renameInScope(Context context, String kind, String oldName, String newName) {
        if (context == null || oldName == null || newName == null) return;
        String from = oldName.trim();
        String to = newName.trim();
        if (from.isEmpty() || to.isEmpty() || from.equals(to)) return;
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor editor = p.edit();
        String originRaw = p.getString(originKey(kind), "");
        if (originRaw != null && !originRaw.isEmpty()) {
            try {
                JSONObject obj = new JSONObject(originRaw);
                if (obj.has(from)) {
                    long origin = obj.optLong(from, 0L);
                    obj.remove(from);
                    if (origin > 0L && !obj.has(to)) obj.put(to, origin);
                    editor.putString(originKey(kind), obj.toString());
                }
            } catch (Throwable ignored) {
            }
        }
        String hiddenPrefix = PREFIX_HIDDEN + kind + "_";
        for (String key : new ArrayList<>(p.getAll().keySet())) {
            if (key == null || !key.startsWith(hiddenPrefix)) continue;
            Set<String> stored = p.getStringSet(key, null);
            if (stored != null && stored.contains(from)) {
                Set<String> copy = new HashSet<>(stored);
                copy.remove(from);
                copy.add(to);
                editor.putStringSet(key, copy);
            }
        }
        editor.apply();
        notifyChanged(context);
    }

    /** 覆盖式恢复前清理旧的隔离配置，避免残留键污染恢复后的状态。 */
    public static void clearAll(Context context) {
        if (context == null) return;
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor editor = p.edit();
        int removed = 0;
        for (String key : new ArrayList<>(p.getAll().keySet())) {
            if (key != null && (key.startsWith(PREFIX_HIDDEN) || key.startsWith(PREFIX_ORIGIN))) {
                editor.remove(key);
                removed++;
            }
        }
        if (removed > 0) editor.apply();
    }

    private static void notifyChanged(Context context) {
        try {
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        } catch (Throwable ignored) {
        }
    }
}
