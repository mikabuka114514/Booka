package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MerchantCategoryMemoryTest {

    @Test
    public void memoryKey_stripsTimePrefixAndAmount() {
        assertEquals("0|星巴克咖啡",
                MerchantCategoryMemory.memoryKey(0, "12-15 11:53 星巴克咖啡 付款成功 35.00元"));
        assertEquals("0|杭州闲鱼信息技术",
                MerchantCategoryMemory.memoryKey(0, "12-15 11:53 杭州闲鱼信息技术有限公司"));
        assertEquals("1|闲鱼惊喜红包",
                MerchantCategoryMemory.memoryKey(1, "闲鱼惊喜红包"));
    }

    @Test
    public void memoryKey_separatesExpenseAndIncome() {
        assertEquals("0|闲鱼惊喜红包", MerchantCategoryMemory.memoryKey(0, "闲鱼惊喜红包"));
        assertEquals("1|闲鱼惊喜红包", MerchantCategoryMemory.memoryKey(1, "闲鱼惊喜红包"));
    }

    @Test
    public void memoryKey_stripsBackgroundSuffix() {
        assertEquals("0|星巴克咖啡",
                MerchantCategoryMemory.memoryKey(0, "12-15 11:53 星巴克咖啡 (后台)"));
    }

    @Test
    public void memoryKey_skipsGenericPlaceholdersAndTimeOnly() {
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "12-15 11:53 美团消费"));
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "12-15 11:53 抖音购物"));
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "12-15 11:53 拼多多购物"));
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "12-15 11:53 京东购物"));
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "12-15 11:53 抖省省消费"));
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "12-15 11:53"));
        assertEquals("", MerchantCategoryMemory.memoryKey(0, "  "));
    }

    @Test
    public void isMemorizableCore_requiresMerchantLikeText() {
        assertTrue(MerchantCategoryMemory.isMemorizableCore("瑞幸咖啡"));
        assertFalse(MerchantCategoryMemory.isMemorizableCore("1"));
        assertFalse(MerchantCategoryMemory.isMemorizableCore("35"));
        assertFalse(MerchantCategoryMemory.isMemorizableCore("美团消费"));
    }

    @Test
    public void usableCategory_filtersLegacyGenericValues() {
        assertTrue(MerchantCategoryMemory.isUsableCategory("餐饮"));
        assertTrue(MerchantCategoryMemory.isUsableCategory("交通"));
        assertFalse(MerchantCategoryMemory.isUsableCategory("其他"));
        assertFalse(MerchantCategoryMemory.isUsableCategory("其他支出"));
        assertFalse(MerchantCategoryMemory.isUsableCategory("购物"));
        assertFalse(MerchantCategoryMemory.isUsableCategory("自定义"));
        assertFalse(MerchantCategoryMemory.isUsableCategory(""));
        assertFalse(MerchantCategoryMemory.isUsableCategory(null));
    }

    @Test
    public void brandOf_extractsWiderBrandFromBranchSuffixAndStoreName() {
        // 全角括号经清洗后转为空格 → 取括号前的品牌
        assertEquals("肯德基", MerchantCategoryMemory.brandOf("肯德基（体育西路店）"));
        // 连字符后的门店信息被切掉
        assertEquals("星巴克", MerchantCategoryMemory.brandOf("星巴克-天河城店"));
        // 无分隔符时按常见门店后缀剥离
        assertEquals("海底捞火锅", MerchantCategoryMemory.brandOf("海底捞火锅店"));
    }

    @Test
    public void brandOf_returnsEmptyWhenNoWiderBrandCanBeDerived() {
        assertEquals("", MerchantCategoryMemory.brandOf("肯德基"));
        assertEquals("", MerchantCategoryMemory.brandOf(""));
        assertEquals("", MerchantCategoryMemory.brandOf(null));
        // 品牌词不足 2 字时不作为“整品牌”选项
        assertEquals("", MerchantCategoryMemory.brandOf("A(分店)"));
        // 仅「店」后缀且剥离后不足 2 字
        assertEquals("", MerchantCategoryMemory.brandOf("门店"));
    }
}