package com.example.budgetapp.automation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * 覆盖实际日志中出现的「支付时间」「OPPO 商城订单号【...】」「商户单号XP...」污染标题问题。
 */
public class AutoAccountingTitleFilterTest {

    @Test
    public void filtersPaymentTimeUiLabel() {
        assertEquals("", AutoAccountingEngine.sanitizeTitle("支付时间"));
        assertEquals("", AutoAccountingEngine.sanitizeTitle("交易时间"));
    }

    @Test
    public void filtersOrderNumbersAndMerchantOrderNos() {
        assertEquals("", AutoAccountingEngine.sanitizeTitle("OPPO 商城订单号【261201026203488366】"));
        assertEquals("", AutoAccountingEngine.sanitizeTitle("商户单号XP261130001712123456"));
    }

    @Test
    public void keepsValidMerchantNames() {
        assertEquals("OPPO官方商城", AutoAccountingEngine.sanitizeTitle("OPPO官方商城"));
        assertEquals("拼多多", AutoAccountingEngine.sanitizeTitle("拼多多"));
    }
}
