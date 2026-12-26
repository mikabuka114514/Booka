package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class CategoryManager {
    private static final String PREF_NAME = "category_prefs";
    private static final String KEY_EXPENSE = "key_expense_categories";
    private static final String KEY_INCOME = "key_income_categories";
    private static final String KEY_ENABLE_SUB_CATEGORY = "enable_sub_category";

    // 默认预设
    private static final String DEFAULT_EXPENSE = "餐饮,交通,购物,娱乐,医疗,教育,居家,自定义";
    private static final String DEFAULT_INCOME = "工资,奖金,投资,兼职,礼金,自定义";

    public static List<String> getExpenseCategories(Context context) {
        return filterCustomIfHidden(context, getList(context, KEY_EXPENSE, DEFAULT_EXPENSE));
    }

    public static List<String> getIncomeCategories(Context context) {
        return filterCustomIfHidden(context, getList(context, KEY_INCOME, DEFAULT_INCOME));
    }

    public static void saveExpenseCategories(Context context, List<String> list) {
        List<String> toSave = new ArrayList<>(list);
        if (context != null && isCustomCategoryHidden(context) && !toSave.contains("自定义")) {
            toSave.add("自定义");
        }
        saveList(context, KEY_EXPENSE, toSave);
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

    public static void saveIncomeCategories(Context context, List<String> list) {
        List<String> toSave = new ArrayList<>(list);
        if (context != null && isCustomCategoryHidden(context) && !toSave.contains("自定义")) {
            toSave.add("自定义");
        }
        saveList(context, KEY_INCOME, toSave);
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

    private static List<String> filterCustomIfHidden(Context context, List<String> list) {
        if (context != null && isCustomCategoryHidden(context)) {
            list.remove("自定义");
        }
        return list;
    }

    /**
     * 【向量分类】分类体系变化后重建锚点（FR-3.7）。
     * 异步执行，失败静默——锚点只是加速项，缺了会自动退化为纯样本检索。
     *
     * <p>连续调用（如引导页/设置页批量保存分类）会在 800ms 内被合并为一次全量重建，
     * 避免短时间内反复重建 210 个锚点。</p>
     */
    private static final long ANCHOR_REBUILD_DEBOUNCE_MS = 800L;
    private static final Object ANCHOR_REBUILD_LOCK = new Object();
    private static final java.util.concurrent.ScheduledExecutorService ANCHOR_REBUILD_SCHEDULER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "booka-anchor-rebuild");
                t.setDaemon(true);
                return t;
            });
    private static java.util.concurrent.ScheduledFuture<?> pendingAnchorRebuild;

    private static void scheduleAnchorRebuild(Context context) {
        try {
            final Context app = context.getApplicationContext();
            synchronized (ANCHOR_REBUILD_LOCK) {
                if (pendingAnchorRebuild != null) {
                    pendingAnchorRebuild.cancel(false);
                }
                pendingAnchorRebuild = ANCHOR_REBUILD_SCHEDULER.schedule(() -> {
                    synchronized (ANCHOR_REBUILD_LOCK) {
                        pendingAnchorRebuild = null;
                    }
                    try {
                        com.example.budgetapp.vector.BgeEmbedder.get(app).executor().execute(() -> {
                            try {
                                com.example.budgetapp.vector.CategoryVectorStore.get(app).rebuildAnchors(app);
                            } catch (Throwable ignored) {
                            }
                        });
                    } catch (Throwable ignored) {
                    }
                }, ANCHOR_REBUILD_DEBOUNCE_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            }
        } catch (Throwable ignored) {
        }
    }

    // 【新增】二级分类开关状态
    public static boolean isSubCategoryEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLE_SUB_CATEGORY, false);
    }

    public static void setSubCategoryEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_ENABLE_SUB_CATEGORY, enabled).apply();
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

    // 【新增】获取某分类的二级分类列表
    public static List<String> getSubCategories(Context context, String parentCategory) {
        return getList(context, "sub_cat_" + parentCategory, "");
    }

    // 【新增】保存某分类的二级分类列表
    public static void saveSubCategories(Context context, String parentCategory, List<String> list) {
        saveList(context, "sub_cat_" + parentCategory, list);
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

    /** 解析缓存条目：保存原始字符串与不可变解析结果，命中时每次返回新 ArrayList 副本。 */
    private static final class ListParseEntry {
        final String raw;
        final List<String> parsed;

        ListParseEntry(String raw, List<String> parsed) {
            this.raw = raw;
            this.parsed = parsed;
        }
    }

    private static final int MAX_LIST_PARSE_CACHE = 64;
    private static final java.util.Map<String, ListParseEntry> LIST_PARSE_CACHE =
            new java.util.LinkedHashMap<String, ListParseEntry>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, ListParseEntry> eldest) {
                    return size() > MAX_LIST_PARSE_CACHE;
                }
            };

    private static List<String> getList(Context context, String key, String defaultValue) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String savedString = prefs.getString(key, defaultValue);
        if (savedString == null || savedString.isEmpty()) {
            return new ArrayList<>(); // 修改为返回空列表而不是包含空字符串的列表
        }
        // 同步比对 SP 内存中的原始字符串内容：任何写入（apply 立即改内存 map）下一次读取立即失效，零 listener 延迟窗口。
        String cacheKey = key + "\n" + defaultValue;
        synchronized (LIST_PARSE_CACHE) {
            ListParseEntry hit = LIST_PARSE_CACHE.get(cacheKey);
            if (hit != null && hit.raw.equals(savedString)) {
                return new ArrayList<>(hit.parsed);
            }
        }
        String[] array = savedString.split(",");
        List<String> parsed = java.util.Collections.unmodifiableList(Arrays.asList(array));
        synchronized (LIST_PARSE_CACHE) {
            LIST_PARSE_CACHE.put(cacheKey, new ListParseEntry(savedString, parsed));
        }
        return new ArrayList<>(parsed);
    }

    private static void saveList(Context context, String key, List<String> list) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String joinedString = TextUtils.join(",", list);
        prefs.edit().putString(key, joinedString).apply();
    }

    // 在类的顶部常量定义区增加：
    private static final String KEY_ENABLE_DETAILED_CATEGORY = "enable_detailed_category";
    private static final String KEY_ENABLE_PRESET_CATEGORY = "enable_preset_category";
    private static final String KEY_HIDE_CUSTOM_CATEGORY = "hide_custom_category";

    // 【新增】是否隐藏/关闭「自定义」分类入口
    public static boolean isCustomCategoryHidden(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_HIDE_CUSTOM_CATEGORY, false);
    }

    public static void setCustomCategoryHidden(Context context, boolean hidden) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit().putBoolean(KEY_HIDE_CUSTOM_CATEGORY, hidden);
        if (!hidden) {
            List<String> exp = getList(context, KEY_EXPENSE, DEFAULT_EXPENSE);
            if (!exp.contains("自定义")) {
                exp.add("自定义");
                editor.putString(KEY_EXPENSE, TextUtils.join(",", exp));
            }
            List<String> inc = getList(context, KEY_INCOME, DEFAULT_INCOME);
            if (!inc.contains("自定义")) {
                inc.add("自定义");
                editor.putString(KEY_INCOME, TextUtils.join(",", inc));
            }
        }
        editor.apply();
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

    // 在类中增加以下两个方法：
    // 【新增】详细分类开关状态
    public static boolean isDetailedCategoryEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLE_DETAILED_CATEGORY, false);
    }

    public static void setDetailedCategoryEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_ENABLE_DETAILED_CATEGORY, enabled).apply();
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
    }

    // 【新增】标准预设分类开关状态
    public static boolean isPresetCategoryEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLE_PRESET_CATEGORY, false);
    }

    public static void setPresetCategoryEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_ENABLE_PRESET_CATEGORY, enabled).apply();
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

    /**
     * 供迁移/回滚事务静默批量写入分类配置（最后统一触发一次锚点重建与云备份）。
     */
    public static void saveCategoriesBatchSilent(
            Context context,
            List<String> expenseList,
            List<String> incomeList,
            java.util.Map<String, List<String>> subCategoriesMap,
            boolean presetEnabled
    ) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_EXPENSE, TextUtils.join(",", expenseList));
        editor.putString(KEY_INCOME, TextUtils.join(",", incomeList));
        if (subCategoriesMap != null) {
            for (java.util.Map.Entry<String, List<String>> entry : subCategoriesMap.entrySet()) {
                List<String> subs = entry.getValue();
                editor.putString("sub_cat_" + entry.getKey(), subs == null ? "" : TextUtils.join(",", subs));
            }
        }
        editor.putBoolean(KEY_ENABLE_PRESET_CATEGORY, presetEnabled);
        editor.apply();
    }

    public static void triggerPostBatchSync(Context context) {
        com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        scheduleAnchorRebuild(context);
    }

}