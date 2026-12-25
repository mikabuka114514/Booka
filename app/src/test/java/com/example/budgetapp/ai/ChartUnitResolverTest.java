package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ChartUnitResolverTest {

    @Test public void currencyDisabledLeavesMonetaryUnitEmpty() {
        assertEquals("", ChartUnitResolver.resolve(false, "¥", "¥"));
        assertEquals("", ChartUnitResolver.resolve(false, "$", "¥"));
        assertEquals("", ChartUnitResolver.resolve(false, "¥", ""));
    }

    @Test public void currencyEnabledUsesConfiguredSymbolWithYuanFallback() {
        assertEquals("$", ChartUnitResolver.resolve(true, "$", "¥"));
        assertEquals("€", ChartUnitResolver.resolve(true, "€", ""));
        assertEquals("¥", ChartUnitResolver.resolve(true, null, "¥"));
        assertEquals("¥", ChartUnitResolver.resolve(true, "", "¥"));
    }

    @Test public void nonMonetaryUnitsArePreservedRegardlessOfCurrencySwitch() {
        assertEquals("%", ChartUnitResolver.resolve(false, "¥", "%"));
        assertEquals("天", ChartUnitResolver.resolve(true, "$", "天"));
        assertEquals("笔", ChartUnitResolver.resolve(false, "¥", " 笔 "));
        assertEquals("次", ChartUnitResolver.resolve(false, "¥", "次"));
        assertEquals("个", ChartUnitResolver.resolve(false, "¥", "个"));
        assertEquals("月", ChartUnitResolver.resolve(true, "$", "月"));
    }

    @Test public void suffixUnitsRenderAfterNumber() {
        assertTrue(ChartUnitResolver.isSuffixUnit("%"));
        assertTrue(ChartUnitResolver.isSuffixUnit("元"));
        assertTrue(ChartUnitResolver.isSuffixUnit("次"));
        assertTrue(ChartUnitResolver.isSuffixUnit("个"));
        assertTrue(ChartUnitResolver.isSuffixUnit("月"));
        assertFalse(ChartUnitResolver.isSuffixUnit("¥"));
        assertFalse(ChartUnitResolver.isSuffixUnit("$"));
        assertFalse(ChartUnitResolver.isSuffixUnit(""));
    }
}
