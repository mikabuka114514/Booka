package com.example.budgetapp.util;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 分类关键字规则数据模型（用户规则）。
 *
 * <p>规则治理字段（均向后兼容旧数据）：</p>
 * <ul>
 *   <li>{@link #scope}：匹配范围，{@code SKU > MERCHANT > BRAND > KEYWORD}，范围越窄排序越前；</li>
 *   <li>{@link #priority}：显式优先级，数值越大越先匹配（默认 0）；</li>
 *   <li>{@link #enabled}：停用后不参与匹配（默认 true）。</li>
 * </ul>
 */
public class CategoryRule {
    public static final String SCOPE_KEYWORD = "KEYWORD";
    public static final String SCOPE_BRAND = "BRAND";
    public static final String SCOPE_MERCHANT = "MERCHANT";
    public static final String SCOPE_SKU = "SKU";

    private String keyword;      // 关键字
    private String category;     // 主分类名称
    private String subCategory;  // 子分类名称（可选）
    private int type;            // 类型: 0=支出, 1=收入
    private String scope = SCOPE_KEYWORD;
    private int priority = 0;
    private boolean enabled = true;

    /**
     * 构造函数（不含子分类）
     * @param keyword 关键字
     * @param category 主分类名称
     * @param type 类型 (0=支出, 1=收入)
     */
    public CategoryRule(String keyword, String category, int type) {
        this.keyword = keyword;
        this.category = category;
        this.subCategory = "";
        this.type = type;
    }

    /**
     * 构造函数（含子分类）
     * @param keyword 关键字
     * @param category 主分类名称
     * @param subCategory 子分类名称
     * @param type 类型 (0=支出, 1=收入)
     */
    public CategoryRule(String keyword, String category, String subCategory, int type) {
        this.keyword = keyword;
        this.category = category;
        this.subCategory = subCategory != null ? subCategory : "";
        this.type = type;
    }

    // Getter方法
    public String getKeyword() {
        return keyword;
    }

    public String getCategory() {
        return category;
    }

    public String getSubCategory() {
        return subCategory;
    }

    public int getType() {
        return type;
    }

    public String getScope() {
        return scope;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isEnabled() {
        return enabled;
    }

    // Setter方法
    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public void setSubCategory(String subCategory) {
        this.subCategory = subCategory != null ? subCategory : "";
    }

    public void setType(int type) {
        this.type = type;
    }

    public void setScope(String scope) {
        this.scope = normalizeScope(scope);
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** 范围排序权重：越窄（越具体）值越大。 */
    public int scopeRank() {
        return scopeRankOf(scope);
    }

    public static int scopeRankOf(String scope) {
        if (SCOPE_SKU.equals(scope)) return 4;
        if (SCOPE_MERCHANT.equals(scope)) return 3;
        if (SCOPE_BRAND.equals(scope)) return 2;
        return 1; // KEYWORD / 未知
    }

    public static String normalizeScope(String scope) {
        if (SCOPE_SKU.equals(scope) || SCOPE_MERCHANT.equals(scope)
                || SCOPE_BRAND.equals(scope) || SCOPE_KEYWORD.equals(scope)) {
            return scope;
        }
        return SCOPE_KEYWORD;
    }

    /**
     * 规则匹配排序：priority 大者优先，其次范围更窄者优先；同分保持原列表顺序。
     *
     * @return 负数表示 a 应先于 b 匹配
     */
    public static int compareForMatch(CategoryRule a, CategoryRule b) {
        if (a == null && b == null) return 0;
        if (a == null) return 1;
        if (b == null) return -1;
        int p = Integer.compare(b.priority, a.priority);
        if (p != 0) return p;
        return Integer.compare(b.scopeRank(), a.scopeRank());
    }

    /**
     * 将规则转换为JSON对象
     * @return JSON对象
     * @throws JSONException JSON序列化异常
     */
    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("keyword", keyword);
        json.put("category", category);
        json.put("subCategory", subCategory);
        json.put("type", type);
        json.put("scope", normalizeScope(scope));
        json.put("priority", priority);
        json.put("enabled", enabled);
        return json;
    }

    /**
     * 从JSON对象创建规则（scope / priority / enabled 缺省时向后兼容旧数据）
     * @param json JSON对象
     * @return CategoryRule实例
     * @throws JSONException JSON解析异常
     */
    public static CategoryRule fromJson(JSONObject json) throws JSONException {
        String keyword = json.getString("keyword");
        String category = json.getString("category");
        // 向后兼容：如果没有subCategory字段，默认为空字符串
        String subCategory = json.optString("subCategory", "");
        int type = json.getInt("type");
        CategoryRule rule = new CategoryRule(keyword, category, subCategory, type);
        rule.setScope(json.optString("scope", SCOPE_KEYWORD));
        rule.setPriority(json.optInt("priority", 0));
        rule.setEnabled(json.optBoolean("enabled", true));
        return rule;
    }

    @Override
    public String toString() {
        return "CategoryRule{" +
                "keyword='" + keyword + '\'' +
                ", category='" + category + '\'' +
                ", subCategory='" + subCategory + '\'' +
                ", type=" + type +
                ", scope='" + scope + '\'' +
                ", priority=" + priority +
                ", enabled=" + enabled +
                '}';
    }
}