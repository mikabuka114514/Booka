package com.example.budgetapp.util;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * 用户分类规则「预排序缓存 + 单遍短路」与原版「收集候选再排序遍历」的等价性差分测试（OPT-P1-6）。
 */
public class AiCategoryRuleCacheTest {

    /** 原 findMatchingRule 排序与筛选算法的逐字参考实现（不依赖 Context，只处理纯列表）。 */
    private static CategoryRule legacySelectReference(
            List<CategoryRule> rawRules, int txType, String text,
            List<String> parents, boolean subEnabled,
            AiCategoryRuleManager.SubCategoryLookup subLookup) {
        if (rawRules == null || text == null || text.trim().isEmpty()) return null;
        if (parents == null || parents.isEmpty()) return null;
        List<CategoryRule> matched = new ArrayList<>();
        for (CategoryRule rule : rawRules) {
            if (rule == null || !rule.isEnabled() || rule.getType() != txType
                    || !legacyMatchesKeyword(text, rule.getKeyword())) continue;
            matched.add(rule);
        }
        if (matched.isEmpty()) return null;
        Collections.sort(matched, (a, b) -> CategoryRule.compareForMatch(a, b));
        for (CategoryRule rule : matched) {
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

    private static boolean legacyMatchesKeyword(String description, String keyword) {
        if (description == null || keyword == null) return false;
        return description.toLowerCase().contains(keyword.toLowerCase());
    }

    /** 与生产 getSortedEnabledRulesCached 相同的预过滤 enabled + 稳定预排序步骤。 */
    private static List<CategoryRule> preSortedEnabled(List<CategoryRule> rawRules) {
        List<CategoryRule> enabled = new ArrayList<>();
        if (rawRules != null) {
            for (CategoryRule rule : rawRules) {
                if (rule != null && rule.isEnabled()) enabled.add(rule);
            }
        }
        Collections.sort(enabled, (a, b) -> CategoryRule.compareForMatch(a, b));
        return enabled;
    }

    private static void assertSameRule(CategoryRule expected, CategoryRule actual) {
        if (expected == null) {
            assertNull(actual);
            return;
        }
        assertEquals(expected.getKeyword(), actual.getKeyword());
        assertEquals(expected.getCategory(), actual.getCategory());
        assertEquals(expected.getSubCategory(), actual.getSubCategory());
        assertEquals(expected.getType(), actual.getType());
    }

    @Test
    public void threeThousandRandomRuleSetsMatchLegacyReferenceExactly() {
        Random rnd = new Random(20261226L);
        String[] keywords = {"瑞幸", "咖啡", "Luckin", "luckin", "星巴克", "超市", "打车", "微信", "咖啡外卖", "瑞幸咖啡"};
        String[] categories = {"餐饮", "交通", "购物", "咖啡", "已停用分类"};
        String[] subs = {"", "美式", "拿铁", "不存在子类", " 美式 "};
        String[] scopes = {CategoryRule.SCOPE_SKU, CategoryRule.SCOPE_MERCHANT,
                CategoryRule.SCOPE_BRAND, CategoryRule.SCOPE_KEYWORD};
        int[] priorities = {-2, -1, 0, 0, 0, 1, 3, 10};
        String[] texts = {
                "瑞幸咖啡 生椰拿铁", "星巴克 咖啡", "打车去机场 滴滴", "luckin coffee", "超市购物",
                "瑞幸 咖啡 星巴克 同时出现", "咖啡 美式", "微信支付 超市", "无关商户文本", "瑞幸咖啡 美式"
        };
        List<String> allParents = Arrays.asList("餐饮", "交通", "购物", "咖啡", "其他");
        final Map<String, List<String>> subMap = new HashMap<>();
        subMap.put("餐饮", Arrays.asList("美式", "早餐"));
        subMap.put("咖啡", Arrays.asList("美式", "拿铁"));
        // 购物分类故意不放进 subMap，模拟返回 null

        AiCategoryRuleManager.SubCategoryLookup lookup = category -> subMap.get(category);

        for (int iter = 0; iter < 3000; iter++) {
            int n = rnd.nextInt(35);
            List<CategoryRule> rules = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                String kw = keywords[rnd.nextInt(keywords.length)];
                String cat = categories[rnd.nextInt(categories.length)];
                String sub = subs[rnd.nextInt(subs.length)];
                int type = rnd.nextInt(10) < 8 ? 0 : 1;
                CategoryRule r = new CategoryRule(kw, cat, sub, type);
                r.setScope(scopes[rnd.nextInt(scopes.length)]);
                r.setPriority(priorities[rnd.nextInt(priorities.length)]);
                r.setEnabled(rnd.nextInt(10) < 8);
                rules.add(r);
            }
            // 构造启用分类集合（随机去掉部分分类，模拟分类开关关闭导致 parents 不含该分类）
            List<String> parents = new ArrayList<>();
            for (String p : allParents) {
                if (rnd.nextBoolean()) parents.add(p);
            }
            if (parents.isEmpty()) parents.add("餐饮");
            boolean subEnabled = rnd.nextBoolean();
            String text = texts[rnd.nextInt(texts.length)];

            CategoryRule expected = legacySelectReference(rules, 0, text, parents, subEnabled, lookup);
            CategoryRule actual = AiCategoryRuleManager.selectBestMatchingRule(
                    preSortedEnabled(rules), 0, text, parents, subEnabled, lookup);
            assertSameRule(expected, actual);

            // 同组随机规则再测收入方向（type=1）
            CategoryRule expectedIncome = legacySelectReference(rules, 1, text, parents, subEnabled, lookup);
            CategoryRule actualIncome = AiCategoryRuleManager.selectBestMatchingRule(
                    preSortedEnabled(rules), 1, text, parents, subEnabled, lookup);
            assertSameRule(expectedIncome, actualIncome);
        }
    }

    @Test
    public void invalidSubCategoryStillReturnsWinningRuleWithEmptySubCategory() {
        List<CategoryRule> rules = new ArrayList<>();
        CategoryRule r = new CategoryRule("瑞幸", "咖啡", "不存在的子分类", 0);
        r.setScope(CategoryRule.SCOPE_MERCHANT);
        r.setPriority(5);
        rules.add(r);

        CategoryRule result = AiCategoryRuleManager.selectBestMatchingRule(
                preSortedEnabled(rules), 0, "瑞幸咖啡", Arrays.asList("咖啡"), true,
                category -> Arrays.asList("美式", "拿铁"));

        assertEquals("咖啡", result.getCategory());
        assertEquals("", result.getSubCategory());
    }

    @Test
    public void priorityScopeAndStableOrderArePreserved() {
        List<CategoryRule> rules = new ArrayList<>();
        CategoryRule kw = new CategoryRule("咖啡", "关键词分类", 0);
        kw.setScope(CategoryRule.SCOPE_KEYWORD);
        kw.setPriority(5);
        CategoryRule brand = new CategoryRule("咖啡", "品牌分类", 0);
        brand.setScope(CategoryRule.SCOPE_BRAND);
        brand.setPriority(5);
        CategoryRule sku = new CategoryRule("咖啡", "SKU分类", 0);
        sku.setScope(CategoryRule.SCOPE_SKU);
        sku.setPriority(5);
        CategoryRule disabledHigh = new CategoryRule("咖啡", "停用高优先", 0);
        disabledHigh.setScope(CategoryRule.SCOPE_SKU);
        disabledHigh.setPriority(999);
        disabledHigh.setEnabled(false);
        rules.add(kw);
        rules.add(brand);
        rules.add(sku);
        rules.add(disabledHigh);

        List<String> parents = Arrays.asList("关键词分类", "品牌分类", "SKU分类");
        CategoryRule best = AiCategoryRuleManager.selectBestMatchingRule(
                preSortedEnabled(rules), 0, "手冲咖啡", parents, false, category -> null);
        assertEquals("SKU分类", best.getCategory());

        // 同 priority 同 scope 平局：保持原列表靠前项（kwFirst 先于 kwSecond）
        CategoryRule kwFirst = new CategoryRule("咖啡", "品牌分类", 0);
        kwFirst.setScope(CategoryRule.SCOPE_KEYWORD);
        kwFirst.setPriority(1);
        CategoryRule kwSecond = new CategoryRule("咖啡", "关键词分类", 0);
        kwSecond.setScope(CategoryRule.SCOPE_KEYWORD);
        kwSecond.setPriority(1);
        List<CategoryRule> tieRules = Arrays.asList(kwFirst, kwSecond);
        assertEquals("品牌分类", AiCategoryRuleManager.selectBestMatchingRule(
                preSortedEnabled(tieRules), 0, "咖啡", parents, false, category -> null).getCategory());
    }

    @Test
    public void disabledTypeAndDisabledParentAreSkippedToNextCandidate() {
        List<CategoryRule> rules = new ArrayList<>();
        CategoryRule otherType = new CategoryRule("咖啡", "餐饮", 1); // 收入规则不匹配支出 type=0
        CategoryRule parentDisabled = new CategoryRule("咖啡", "已停用分类", 0);
        parentDisabled.setPriority(10);
        CategoryRule valid = new CategoryRule("咖啡", "餐饮", 0);
        rules.add(parentDisabled);
        rules.add(otherType);
        rules.add(valid);

        CategoryRule result = AiCategoryRuleManager.selectBestMatchingRule(
                preSortedEnabled(rules), 0, "咖啡", Arrays.asList("餐饮"), false, category -> null);
        assertEquals("餐饮", result.getCategory());
        assertEquals(0, result.getType());
    }
}
