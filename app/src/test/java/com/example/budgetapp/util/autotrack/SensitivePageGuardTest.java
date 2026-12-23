package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 敏感页硬中止守卫与日志脱敏的回归测试。
 */
public class SensitivePageGuardTest {

    @Test
    public void detectsPaymentPasswordAndCaptchaPages() {
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("请输入支付密码", "¥28.50")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("订单金额 100.00", "获取验证码")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("安全键盘已开启")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("多多钱包密码", "人民币1.13元")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("密码输入框")));
    }

    @Test
    public void normalBillLinesAreNotSensitive() {
        assertNull(SensitivePageGuard.detectSensitiveText(Arrays.asList(
                "支付成功", "¥28.50", "收款方 瑞幸咖啡", "付款方式 零钱")));
        assertNull(SensitivePageGuard.detectSensitiveText(Arrays.asList(
                "微信支付", "交易单号 4200001234567890123456", "商户单号 2026121812345")));
    }

    @Test
    public void editableAndPasswordClassesAreGuarded() {
        assertTrue(SensitivePageGuard.isEditableOrPasswordClass("android.widget.EditText"));
        assertTrue(SensitivePageGuard.isEditableOrPasswordClass("com.example.PasswordEditText"));
        assertTrue(SensitivePageGuard.isEditableOrPasswordClass("android.inputmethodservice.SafeKeyboard"));
        assertFalse(SensitivePageGuard.isEditableOrPasswordClass("android.widget.TextView"));
        assertFalse(SensitivePageGuard.isEditableOrPasswordClass(null));
    }

    @Test
    public void passwordOrKeyboardClassExcludesPlainEditText() {
        assertFalse(SensitivePageGuard.isPasswordOrKeyboardClass("android.widget.EditText"));
        assertFalse(SensitivePageGuard.isPasswordOrKeyboardClass("android.widget.AutoCompleteTextView"));
        assertFalse(SensitivePageGuard.isPasswordOrKeyboardClass("android.widget.TextView"));
        assertFalse(SensitivePageGuard.isPasswordOrKeyboardClass(null));
        assertTrue(SensitivePageGuard.isPasswordOrKeyboardClass("com.example.PasswordEditText"));
        assertTrue(SensitivePageGuard.isPasswordOrKeyboardClass("android.inputmethodservice.SafeKeyboard"));
        assertTrue(SensitivePageGuard.isPasswordOrKeyboardClass("com.tenpay.SecurityKeyboard"));
    }

    @Test
    public void logRedactorMasksLongOrderNumbersAndPhones() {
        String redacted = LogRedactor.redact("交易单号 4200001234567890123456 手机号 13812345678");
        assertFalse(redacted.contains("4200001234567890123456"));
        assertFalse(redacted.contains("13812345678"));
        assertTrue(redacted.contains("[长编号已脱敏]"));
        assertTrue(redacted.contains("[手机号已脱敏]"));
    }

    @Test
    public void logRedactorKeepsAmountsAndTimestampsIntact() {
        String src = "记账：28.50 元 / 2026-12-18 16:20:01 / 订单号 12 位以内 12345678901";
        String redacted = LogRedactor.redact(src);
        assertEquals("金额与时间必须保持可读", true, redacted.contains("28.50"));
        assertTrue(redacted.contains("2026-12-18 16:20:01"));
    }
}