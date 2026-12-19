package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 自动记账误识别收口回归：商户记忆占位词、OCR 敏感页文本。
 */
public class AutoTrackP0HardeningTest {

    @Test
    public void platformPlaceholdersAreNotMemorizable() {
        String[] placeholders = {"微信支付", "微信账单", "支付宝账单", "美团外卖", "饿了么",
                "淘宝", "天猫", "盒马", "云闪付", "转账", "红包"};
        for (String p : placeholders) {
            assertFalse("占位词不应被记忆: " + p, MerchantCategoryMemory.isMemorizableCore(p));
        }
    }

    @Test
    public void specificMerchantsRemainMemorizable() {
        assertTrue(MerchantCategoryMemory.isMemorizableCore("瑞幸咖啡"));
        assertTrue(MerchantCategoryMemory.isMemorizableCore("海底捞火锅"));
    }

    @Test
    public void ocrPasswordPageTextIsSensitive() {
        assertNotNull(SensitivePageGuard.detectSensitiveText(
                Arrays.asList("请输入支付密码", "¥40.04", "支付方式", "招商银行信用卡(1234)")));
    }

    @Test
    public void ocrBillPageTextIsNotSensitive() {
        assertNull(SensitivePageGuard.detectSensitiveText(
                Arrays.asList("支付成功", "¥40.04", "收款方 拼多多平台商户", "支付方式 零钱")));
    }
}
