package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.recognition.DefaultCategoryRules;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * AI分类关键字规则管理器
 * 负责规则的增删改查和持久化存储
 */
public class AiCategoryRuleManager {
    private static final String TAG = "AiCategoryRuleManager";
    private static final String PREF_NAME = "ai_category_rule_prefs";
    private static final String KEY_RULES = "rules";

    /**
     * 获取所有规则
     * @param context 上下文
     * @return 规则列表
     */
    public static List<CategoryRule> getRules(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String rulesJson = prefs.getString(KEY_RULES, "[]");
        return parseRulesFromJson(rulesJson);
    }

    private static List<CategoryRule> parseRulesFromJson(String rulesJson) {
        List<CategoryRule> rules = new ArrayList<>();
        try {
            JSONArray jsonArray = new JSONArray(rulesJson);
            for (int i = 0; i < jsonArray.length(); i++) {
                JSONObject jsonObject = jsonArray.getJSONObject(i);
                CategoryRule rule = CategoryRule.fromJson(jsonObject);
                rules.add(rule);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed to parse rules JSON", e);
        }
        return rules;
    }

    /** 已过滤 enabled 并按 compareForMatch 稳定预排序的不可变列表缓存；以原始 JSON 内容同步判等失效。 */
    private static final class SortedRuleCache {
        final String sourceJson;
        final List<CategoryRule> sortedEnabled;

        SortedRuleCache(String sourceJson, List<CategoryRule> sortedEnabled) {
            this.sourceJson = sourceJson;
            this.sortedEnabled = sortedEnabled;
        }
    }

    private static volatile SortedRuleCache sSortedRuleCache = null;

    /**
     * 仅供内部只读匹配路径（findMatchingRule / applyRules）使用：绝不返回给外部，也绝不修改其中元素字段。
     * 通过同步比对原始 rulesJson 内容使缓存立即失效（包括 BackupManager 直接写 SP 的情况），不依赖异步 listener。
     */
    private static List<CategoryRule> getSortedEnabledRulesCached(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String rulesJson = prefs.getString(KEY_RULES, "[]");
        SortedRuleCache cached = sSortedRuleCache;
        if (cached != null && cached.sourceJson.equals(rulesJson)) {
            return cached.sortedEnabled;
        }
        List<CategoryRule> rules = parseRulesFromJson(rulesJson);
        List<CategoryRule> enabled = new ArrayList<>();
        for (CategoryRule rule : rules) {
            if (rule != null && rule.isEnabled()) enabled.add(rule);
        }
        java.util.Collections.sort(enabled, (a, b) -> CategoryRule.compareForMatch(a, b));
        List<CategoryRule> immutable = java.util.Collections.unmodifiableList(enabled);
        sSortedRuleCache = new SortedRuleCache(rulesJson, immutable);
        return immutable;
    }

    /**
     * 添加新规则
     * @param context 上下文
     * @param rule 规则对象
     */
    public static synchronized void addRule(Context context, CategoryRule rule) {
        if (rule == null || rule.getKeyword() == null || rule.getKeyword().trim().isEmpty()) return;
        List<CategoryRule> rules = getRules(context);
        rules.add(rule);
        saveRules(context, rules);
        LedgerItemScope.bindToActiveLedger(context, LedgerItemScope.KIND_MERCHANT, rule.getKeyword());
    }

    /**
     * 更新指定位置的规则
     * @param context 上下文
     * @param index 规则索引
     * @param rule 新的规则对象
     */
    public static synchronized void updateRule(Context context, int index, CategoryRule rule) {
        if (rule == null || rule.getKeyword() == null || rule.getKeyword().trim().isEmpty()) return;
        List<CategoryRule> rules = getRules(context);
        if (index >= 0 && index < rules.size()) {
            CategoryRule old = rules.get(index);
            rules.set(index, rule);
            saveRules(context, rules);
            if (old != null && old.getKeyword() != null) {
                LedgerItemScope.renameInScope(context, LedgerItemScope.KIND_MERCHANT,
                        old.getKeyword(), rule.getKeyword());
            }
        }
    }

    /**
     * 删除指定位置的规则
     * @param context 上下文
     * @param index 规则索引
     */
    public static synchronized void deleteRule(Context context, int index) {
        List<CategoryRule> rules = getRules(context);
        if (index >= 0 && index < rules.size()) {
            CategoryRule removed = rules.remove(index);
            saveRules(context, rules);
            if (removed != null && removed.getKeyword() != null) {
                LedgerItemScope.removeFromScope(context, LedgerItemScope.KIND_MERCHANT, removed.getKeyword());
            }
        }
    }

    /**
     * 批量替换全部规则（供预设分类迁移/回滚事务使用）
     */
    public static synchronized void replaceAllRules(Context context, List<CategoryRule> rules) {
        saveRules(context, rules == null ? new ArrayList<>() : rules);
    }

    /**
     * 保存规则列表到SharedPreferences
     * @param context 上下文
     * @param rules 规则列表
     */
    private static void saveRules(Context context, List<CategoryRule> rules) {
        try {
            JSONArray jsonArray = new JSONArray();
            for (CategoryRule rule : rules) {
                jsonArray.put(rule.toJson());
            }
            
            SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_RULES, jsonArray.toString()).apply();
            
            // 触发WebDAV自动同步
            BackupManager.triggerAutoUploadIfEnabled(context);
        } catch (JSONException e) {
            Log.e(TAG, "Failed to save rules", e);
        }
    }

    /**
     * 批量添加规则
     * @param context 上下文
     * @param rules 规则列表
     */
    public static void addRules(Context context, List<CategoryRule> rules) {
        if (rules == null || rules.isEmpty()) {
            Log.w(TAG, "Attempted to add empty rules list");
            return;
        }
        
        try {
            List<CategoryRule> existingRules = getRules(context);
            existingRules.addAll(rules);
            saveRules(context, existingRules);
            for (CategoryRule r : rules) {
                if (r != null && r.getKeyword() != null) {
                    LedgerItemScope.bindToActiveLedger(context, LedgerItemScope.KIND_MERCHANT, r.getKeyword());
                }
            }
            Log.d(TAG, "Successfully added " + rules.size() + " rules");
        } catch (Exception e) {
            Log.e(TAG, "Failed to add rules", e);
            throw new RuntimeException("批量添加规则失败", e);
        }
    }

    /**
     * 批量替换规则（用于编辑模式）
     * @param context 上下文
     * @param index 要替换的规则索引
     * @param newRules 新的规则列表
     */
    public static void replaceRule(Context context, int index, List<CategoryRule> newRules) {
        if (newRules == null || newRules.isEmpty()) {
            Log.w(TAG, "Attempted to replace with empty rules list");
            return;
        }
        
        try {
            List<CategoryRule> rules = getRules(context);
            if (index >= 0 && index < rules.size()) {
                rules.remove(index);  // 删除原规则
                rules.addAll(index, newRules);  // 在相同位置插入新规则
                saveRules(context, rules);
                Log.d(TAG, "Successfully replaced rule at index " + index + " with " + newRules.size() + " rules");
            } else {
                Log.w(TAG, "Invalid index for rule replacement: " + index);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to replace rule", e);
            throw new RuntimeException("批量替换规则失败", e);
        }
    }

    /**
     * 应用规则到账单草稿
     * @param context 上下文
     * @param draft 账单草稿
     */
    public static void applyRules(Context context, TransactionDraft draft) {
        if (draft == null || draft.note == null || draft.note.isEmpty() || draft.type == 2) {
            return;
        }
        
        boolean userRuleApplied = false;
        // 规则治理：停用规则不参与匹配；复用预过滤 enabled 且按 compareForMatch 稳定排序的缓存列表。
        List<CategoryRule> ordered = getSortedEnabledRulesCached(context);
        for (CategoryRule rule : ordered) {
            if (rule.getType() != draft.type) continue;
            if (rule.getKeyword() == null
                    || !LedgerItemScope.isAvailableForCurrentLedger(context,
                    LedgerItemScope.KIND_MERCHANT, rule.getKeyword())) continue;
            if (matchesKeyword(draft.note, rule.getKeyword())) {
                // 使用第一个匹配的规则
                draft.category = rule.getCategory();
                draft.type = rule.getType();
                // 应用子分类（如果有）
                if (rule.getSubCategory() != null && !rule.getSubCategory().isEmpty()) {
                    draft.subCategory = rule.getSubCategory();
                } else {
                    draft.subCategory = "";
                }
                Log.d(TAG, "Applied rule: " + rule.getKeyword() + " -> " + rule.getCategory() + 
                      (rule.getSubCategory().isEmpty() ? "" : " > " + rule.getSubCategory()));
                draft.userRuleApplied = true;
                draft.categoryFallback = false;
                userRuleApplied = true;
                break;
            }
        }

        // 用户规则优先；没有命中时，仅当模型只给出“其他/购物/无效分类”等泛化值，才用内置商户规则细化。
        // 内置规则不会改写 draft.type，也不会覆盖模型给出的明确分类。
        if (!userRuleApplied) {
            DefaultCategoryRules.Match builtIn = DefaultCategoryRules.match(context, draft.note, draft.type);
            if (builtIn != null) {
                boolean generic = DefaultCategoryRules.isGenericOrInvalid(context, draft.type, draft.category);
                boolean sameParentNeedsSub = !generic
                        && (draft.subCategory == null || draft.subCategory.trim().isEmpty())
                        && builtIn.category.equals(draft.category)
                        && !builtIn.subCategory.isEmpty();
                if (generic) {
                    draft.category = builtIn.category;
                    draft.subCategory = builtIn.subCategory;
                } else if (sameParentNeedsSub) {
                    draft.subCategory = builtIn.subCategory;
                } else {
                    return;
                }
                Log.d(TAG, "Applied builtin rule: " + builtIn.keyword + " -> " + draft.category
                        + (draft.subCategory == null || draft.subCategory.isEmpty() ? "" : " > " + draft.subCategory));
            }
        }
    }

    /**
     * 查找与给定收支类型/文本匹配的用户规则，并校验目标分类仍在用户当前启用的分类树中。
     * 用于把所有入口（离线截图、小爱自动记账、无障碍确认）统一到同一份用户规则，
     * 而不是只在在线 AI 草稿映射里生效。命中后不修改类型，避免跨类型默认兜底把收支写反。
     */
    public static CategoryRule findMatchingRule(Context context, int txType, String text) {
        if (context == null || text == null || text.trim().isEmpty()) return null;
        List<String> parents = txType == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        if (parents == null || parents.isEmpty()) return null;
        final Context appCtx = context.getApplicationContext();
        final boolean subEnabled = CategoryManager.isSubCategoryEnabled(appCtx);
        List<CategoryRule> scoped = new ArrayList<>();
        for (CategoryRule r : getSortedEnabledRulesCached(context)) {
            if (r != null && r.getKeyword() != null
                    && LedgerItemScope.isAvailableForCurrentLedger(context,
                    LedgerItemScope.KIND_MERCHANT, r.getKeyword())) {
                scoped.add(r);
            }
        }
        return selectBestMatchingRule(
                scoped, txType, text, parents, subEnabled,
                category -> CategoryManager.getSubCategories(appCtx, category));
    }

    /** 纯 Java 子分类查询回调（便于纯 JVM 差分测试）。 */
    interface SubCategoryLookup {
        List<String> getSubs(String category);
    }

    /**
     * 纯 Java 单遍短路选择器：输入为已按 compareForMatch 预排序的 enabled 规则列表。
     * 与原版「先收集 matched 再稳定排序、再遍历跳过分类不在启用树的候选」顺序完全等价：
     * 稳定排序在过滤子集上的相对顺序不变，且子分类无效时原逻辑也是置空 sub 后立即 return。
     */
    static CategoryRule selectBestMatchingRule(
            List<CategoryRule> sortedEnabledRules, int txType, String text,
            List<String> parents, boolean subEnabled, SubCategoryLookup subLookup) {
        if (sortedEnabledRules == null || sortedEnabledRules.isEmpty()
                || parents == null || parents.isEmpty() || text == null || text.trim().isEmpty()) {
            return null;
        }
        for (CategoryRule rule : sortedEnabledRules) {
            if (rule == null || !rule.isEnabled() || rule.getType() != txType
                    || !matchesKeyword(text, rule.getKeyword())) continue;
            String category = rule.getCategory();
            if (category == null || !parents.contains(category)) continue;
            String sub = rule.getSubCategory() == null ? "" : rule.getSubCategory().trim();
            if (!sub.isEmpty()) {
                List<String> subs = subLookup != null ? subLookup.getSubs(category) : null;
                if (!subEnabled || subs == null || !subs.contains(sub)) sub = "";
            }
            return new CategoryRule(rule.getKeyword(), category, sub, txType);
        }
        return null;
    }

    /**
     * 添加或更新一条用户规则（确认窗「三选一增量学习」的「该品牌所有商户」选项用）。
     *
     * <p>同一 type + keyword（忽略大小写）已存在时更新其分类；目标分类不在启用分类树中时拒绝并返回 false。
     * 新品牌规则标记为 {@link CategoryRule#SCOPE_BRAND}，避免被当作泛关键词排在更具体的规则之前。</p>
     */
    public static boolean upsertRule(Context context, String keyword, String category,
                                     String subCategory, int type) {
        if (context == null || keyword == null) return false;
        String kw = keyword.trim();
        String cat = category == null ? "" : category.trim();
        if (kw.length() < 2 || cat.isEmpty()) return false;
        List<String> parents = type == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        if (parents == null || !parents.contains(cat)) return false;
        String sub = subCategory == null ? "" : subCategory.trim();
        if (!sub.isEmpty()) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (!CategoryManager.isSubCategoryEnabled(context) || subs == null || !subs.contains(sub)) sub = "";
        }
        List<CategoryRule> rules = getRules(context);
        for (int i = 0; i < rules.size(); i++) {
            CategoryRule r = rules.get(i);
            if (r == null || r.getType() != type || r.getKeyword() == null) continue;
            if (r.getKeyword().trim().equalsIgnoreCase(kw)) {
                CategoryRule updated = new CategoryRule(r.getKeyword().trim(), cat, sub, type);
                updated.setScope(r.getScope());
                updated.setPriority(r.getPriority());
                updated.setEnabled(true);
                rules.set(i, updated);
                saveRules(context, rules);
                return true;
            }
        }
        CategoryRule rule = new CategoryRule(kw, cat, sub, type);
        rule.setScope(CategoryRule.SCOPE_BRAND);
        rules.add(rule);
        saveRules(context, rules);
        LedgerItemScope.bindToActiveLedger(context, LedgerItemScope.KIND_MERCHANT, kw);
        return true;
    }

    /**
     * 关键字匹配（不区分大小写）
     * @param description 账单描述
     * @param keyword 关键字
     * @return 是否匹配
     */
    private static boolean matchesKeyword(String description, String keyword) {
        if (description == null || keyword == null) {
            return false;
        }
        return description.toLowerCase().contains(keyword.toLowerCase());
    }
}
