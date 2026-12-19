package com.example.budgetapp.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CategoryRuleGovernanceTest {

    @Test
    public void newRule_hasBackwardCompatibleDefaults() {
        CategoryRule rule = new CategoryRule("肯德基", "餐饮", 0);
        assertEquals(CategoryRule.SCOPE_KEYWORD, rule.getScope());
        assertEquals(0, rule.getPriority());
        assertTrue(rule.isEnabled());
        assertEquals("", rule.getSubCategory());
    }

    @Test
    public void scopeRank_ordersNarrowerScopesFirst() {
        assertTrue(CategoryRule.scopeRankOf(CategoryRule.SCOPE_SKU)
                > CategoryRule.scopeRankOf(CategoryRule.SCOPE_MERCHANT));
        assertTrue(CategoryRule.scopeRankOf(CategoryRule.SCOPE_MERCHANT)
                > CategoryRule.scopeRankOf(CategoryRule.SCOPE_BRAND));
        assertTrue(CategoryRule.scopeRankOf(CategoryRule.SCOPE_BRAND)
                > CategoryRule.scopeRankOf(CategoryRule.SCOPE_KEYWORD));
        assertEquals(CategoryRule.scopeRankOf(CategoryRule.SCOPE_KEYWORD),
                CategoryRule.scopeRankOf("UNKNOWN"));
    }

    @Test
    public void normalizeScope_fallsBackToKeyword() {
        assertEquals(CategoryRule.SCOPE_BRAND, CategoryRule.normalizeScope("BRAND"));
        assertEquals(CategoryRule.SCOPE_KEYWORD, CategoryRule.normalizeScope("brand"));
        assertEquals(CategoryRule.SCOPE_KEYWORD, CategoryRule.normalizeScope(null));
        assertEquals(CategoryRule.SCOPE_KEYWORD, CategoryRule.normalizeScope(""));
    }

    @Test
    public void setScope_normalizesUnknownValue() {
        CategoryRule rule = new CategoryRule("k", "餐饮", 0);
        rule.setScope(CategoryRule.SCOPE_MERCHANT);
        assertEquals(CategoryRule.SCOPE_MERCHANT, rule.getScope());
        rule.setScope("whatever");
        assertEquals(CategoryRule.SCOPE_KEYWORD, rule.getScope());
    }

    @Test
    public void compareForMatch_priorityBeatsScope() {
        CategoryRule highPriorityKeyword = new CategoryRule("k", "餐饮", 0);
        highPriorityKeyword.setPriority(5);
        highPriorityKeyword.setScope(CategoryRule.SCOPE_KEYWORD);

        CategoryRule lowPrioritySku = new CategoryRule("sku", "餐饮", 0);
        lowPrioritySku.setScope(CategoryRule.SCOPE_SKU);

        // priority 大者先匹配
        assertTrue(CategoryRule.compareForMatch(highPriorityKeyword, lowPrioritySku) < 0);
        assertTrue(CategoryRule.compareForMatch(lowPrioritySku, highPriorityKeyword) > 0);
    }

    @Test
    public void compareForMatch_samePriorityNarrowerScopeFirst() {
        CategoryRule keyword = new CategoryRule("kw", "餐饮", 0);
        CategoryRule brand = new CategoryRule("brand", "餐饮", 0);
        brand.setScope(CategoryRule.SCOPE_BRAND);
        CategoryRule merchant = new CategoryRule("merchant", "餐饮", 0);
        merchant.setScope(CategoryRule.SCOPE_MERCHANT);
        CategoryRule sku = new CategoryRule("sku", "餐饮", 0);
        sku.setScope(CategoryRule.SCOPE_SKU);

        assertTrue(CategoryRule.compareForMatch(sku, merchant) < 0);
        assertTrue(CategoryRule.compareForMatch(merchant, brand) < 0);
        assertTrue(CategoryRule.compareForMatch(brand, keyword) < 0);
        assertEquals(0, CategoryRule.compareForMatch(keyword, new CategoryRule("kw2", "交通", 1)));
    }

    @Test
    public void enabledFlagCanBeToggled() {
        CategoryRule rule = new CategoryRule("k", "餐饮", 0);
        rule.setEnabled(false);
        assertFalse(rule.isEnabled());
        rule.setEnabled(true);
        assertTrue(rule.isEnabled());
    }
}