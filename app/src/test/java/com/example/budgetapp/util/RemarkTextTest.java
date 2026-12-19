package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class RemarkTextTest {

    @Test
    public void strip_trailingOrderNoPart() {
        assertEquals("转账红包",
                RemarkText.stripOrderNo("转账红包 · 单号 202612150200700115"));
    }

    @Test
    public void strip_keepsOtherRemarkParts() {
        assertEquals("转账红包 · 微信红包",
                RemarkText.stripOrderNo("转账红包 · 微信红包 · 单号 202612150200700115"));
        assertEquals("已退款",
                RemarkText.stripOrderNo("商户单号 4200001234 已退款"));
    }

    @Test
    public void strip_inlineOrderNo() {
        assertEquals("转账红包",
                RemarkText.stripOrderNo("转账红包 交易单号：202612150200700115"));
        assertEquals("乘车码",
                RemarkText.stripOrderNo("交易单号 4200001999202612181234567890 · 乘车码"));
    }

    @Test
    public void onlyOrderNo_becomesEmpty() {
        assertEquals("", RemarkText.stripOrderNo("单号 202612150200700115"));
        assertEquals("", RemarkText.stripOrderNo("商户单号：4200001234202612181234567890"));
    }

    @Test
    public void plainRemark_untouched() {
        assertEquals("蜜雪冰城", RemarkText.stripOrderNo("蜜雪冰城"));
        assertEquals("", RemarkText.stripOrderNo(""));
        assertNull(RemarkText.stripOrderNo(null));
    }

    @Test
    public void shortNumber_isNotTreatedAsOrderNo() {
        assertEquals("单号 123", RemarkText.stripOrderNo("单号 123"));
        assertEquals("苹果 15 单号 8", RemarkText.stripOrderNo("苹果 15 单号 8"));
    }

    @Test
    public void hasOrderNo_detectsOnlyLongIds() {
        assertTrue(RemarkText.hasOrderNo("转账红包 · 单号 202612150200700115"));
        assertFalse(RemarkText.hasOrderNo("转账红包"));
        assertFalse(RemarkText.hasOrderNo("单号 123"));
        assertFalse(RemarkText.hasOrderNo(null));
    }
}