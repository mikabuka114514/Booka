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
        List<CategoryRule> rules = new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String rulesJson = prefs.getString(KEY_RULES, "[]");
        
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

    /**
     * 添加新规则
     * @param context 上下文
     * @param rule 规则对象
     */
    public static void addRule(Context context, CategoryRule rule) {
        List<CategoryRule> rules = getRules(context);
        rules.add(rule);
        saveRules(context, rules);
    }

    /**
     * 更新指定位置的规则
     * @param context 上下文
     * @param index 规则索引
     * @param rule 新的规则对象
     */
    public static void updateRule(Context context, int index, CategoryRule rule) {
        List<CategoryRule> rules = getRules(context);
        if (index >= 0 && index < rules.size()) {
            rules.set(index, rule);
            saveRules(context, rules);
        }
    }

    /**
     * 删除指定位置的规则
     * @param context 上下文
     * @param index 规则索引
     */
    public static void deleteRule(Context context, int index) {
        List<CategoryRule> rules = getRules(context);
        if (index >= 0 && index < rules.size()) {
            rules.remove(index);
            saveRules(context, rules);
        }
    }

    /**
     * 批量替换全部规则（供预设分类迁移/回滚事务使用）
     */
    public static void replaceAllRules(Context context, List<CategoryRule> rules) {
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
        List<CategoryRule> rules = getRules(context);
        // 规则治理：停用规则不参与匹配；priority 大者优先，其次范围更窄者（SKU > MERCHANT > BRAND > KEYWORD）优先，
        // 同分保持原列表顺序（稳定排序）。
        List<CategoryRule> ordered = new ArrayList<>();
        for (CategoryRule rule : rules) {
            if (rule != null && rule.isEnabled()) ordered.add(rule);
        }
        java.util.Collections.sort(ordered, (a, b) -> CategoryRule.compareForMatch(a, b));
        for (CategoryRule rule : ordered) {
            if (rule.getType() != draft.type) continue;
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
        List<CategoryRule> rules = getRules(context);
        // 规则治理：跳过停用规则，选中 priority 最高 / 范围最窄的命中规则（同分取原列表靠前者）。
        List<CategoryRule> matched = new ArrayList<>();
        for (CategoryRule rule : rules) {
            if (rule == null || !rule.isEnabled() || rule.getType() != txType
                    || !matchesKeyword(text, rule.getKeyword())) continue;
            matched.add(rule);
        }
        if (matched.isEmpty()) return null;
        java.util.Collections.sort(matched, (a, b) -> CategoryRule.compareForMatch(a, b));
        for (CategoryRule rule : matched) {
            String category = rule.getCategory();
            if (category == null || !parents.contains(category)) continue;
            String sub = rule.getSubCategory() == null ? "" : rule.getSubCategory().trim();
            if (!sub.isEmpty()) {
                List<String> subs = CategoryManager.getSubCategories(context, category);
                if (!CategoryManager.isSubCategoryEnabled(context) || subs == null || !subs.contains(sub)) sub = "";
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
