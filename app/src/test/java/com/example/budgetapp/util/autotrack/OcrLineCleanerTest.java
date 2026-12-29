package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class OcrLineCleanerTest {

    @Test
    public void cleanLineDoesNotRewriteMaskedAsteriskAsCurrency() {
        assertEquals("*123.00", OcrLineCleaner.cleanLine("*123.00"));
        assertEquals("＊123.00", OcrLineCleaner.cleanLine("＊123.00"));
        assertEquals("*", OcrLineCleaner.cleanLine("*"));
        assertEquals("¥12.50", OcrLineCleaner.cleanLine("Y12.50"));
        assertEquals("¥-12.50", OcrLineCleaner.cleanLine("Y-12.50"));
    }

    @Test
    public void normalizeAmountConfusablesHandlesUnicodeMinusAndNegativeYen() {
        assertEquals("-¥10.50", OcrLineCleaner.normalizeAmountConfusables("−¥1O.50"));
        assertEquals("-¥12.00", OcrLineCleaner.normalizeAmountConfusables("-¥l2.00"));
        assertEquals("+¥100.00", OcrLineCleaner.normalizeAmountConfusables("＋¥1OO.00"));
    }

    @Test
    public void merchantRulesPreserveStoresContainingUiWords() {
        assertEquals("山姆会员商店", MerchantRules.extractFromLines(
                Arrays.asList("支付成功", "¥128.00", "山姆会员商店")));
        assertEquals("顺丰速运服务站", MerchantRules.extractFromLines(
                Arrays.asList("支付成功", "¥18.00", "顺丰速运服务站")));
        assertEquals("", MerchantRules.extractFromLines(
                Arrays.asList("支付成功", "¥18.00", "会员")));
    }
}
