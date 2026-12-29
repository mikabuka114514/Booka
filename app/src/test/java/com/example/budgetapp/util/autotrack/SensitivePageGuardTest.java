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

    @Test
    public void sensitiveGuardBlocksZeroWidthCrossLineOverflowAndNullRoot() {
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("请\u200B输\u00A0入 支付密码")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("请输入", "支付密码")));
        char[] big = new char[20_005];
        Arrays.fill(big, 'a');
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList(new String(big))));
        assertNotNull(SensitivePageGuard.detectSensitiveNode(null));
    }

    @Test
    public void analyzeSensitiveNodeSeparatesNullRootSkipRetryFromLegacyContract() {
        // 新分级契约：root 为空属于「本轮读取不可用需跳过」（SKIP_RETRY），不能当作明确命中敏感入口页。
        SensitivePageGuard.Analysis analysis = SensitivePageGuard.analyzeSensitiveNode(null);
        assertEquals(SensitivePageGuard.Verdict.SKIP_RETRY, analysis.verdict);
        assertNotNull(analysis.reason);
        // 旧接口向后兼容契约保持不变（fail-closed 非 null 原因，既有断言通过）。
        assertNotNull(SensitivePageGuard.detectSensitiveNode(null));
    }

    @Test
    public void logRedactorMasksIdCardSpacedPhoneUuidEmailShortSerialAndCvv() {
        String src = "证件 11010119900101123X 手机 +86 138 1234 5678 / 139-1234-5678 / 137\u00A01234\u00A05678 "
                + "uuid 550e8400-e29b-41d4-a716-446655440000 邮箱 user.test@example.com "
                + "流水号：12345678 验证码 482910 CVV 731";
        String redacted = LogRedactor.redact(src);
        assertFalse(redacted.contains("11010119900101123X"));
        assertFalse(redacted.contains("138 1234 5678"));
        assertFalse(redacted.contains("139-1234-5678"));
        assertFalse(redacted.contains("137\u00A01234\u00A05678"));
        assertFalse(redacted.contains("550e8400-e29b-41d4-a716-446655440000"));
        assertFalse(redacted.contains("user.test@example.com"));
        assertFalse(redacted.contains("12345678"));
        assertFalse(redacted.contains("482910"));
        assertFalse(redacted.contains("731"));
        assertTrue(redacted.contains("[证件号已脱敏]"));
        assertTrue(redacted.contains("[手机号已脱敏]"));
        assertTrue(redacted.contains("[UUID已脱敏]"));
        assertTrue(redacted.contains("[邮箱已脱敏]"));
        assertTrue(redacted.contains("[短编号已脱敏]"));
        assertTrue(redacted.contains("[安全码已脱敏]"));

        char[] huge = new char[8250];
        Arrays.fill(huge, '1');
        String hugeOut = LogRedactor.redact(new String(huge));
        assertTrue(hugeOut.endsWith("...[超长截断]"));
        assertFalse(hugeOut.contains("111111111111"));
    }

    @Test
    public void detectsWechatVerifyPhrasesAndHardensLogRedactor() {
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("请验证指纹支付")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("请验证面容")));
        assertNotNull(SensitivePageGuard.detectSensitiveText(Arrays.asList("密码框,已输入5位")));

        String src = "付款人:张三 商户单号 T200P2026121801 卡号 3782 822463 10005 "
                + "身份证 110101 19900101 123X 座机 010-12345678 有效期 12/28 "
                + "可用余额 58320.45 住址:北京市朝阳区测试路1号 时间 20261218143059";
        String redacted = LogRedactor.redact(src);
        assertFalse(redacted.contains("张三"));
        assertFalse(redacted.contains("T200P2026121801"));
        assertFalse(redacted.contains("3782 822463 10005"));
        assertFalse(redacted.contains("110101 19900101 123X"));
        assertFalse(redacted.contains("010-12345678"));
        assertFalse(redacted.contains("12/28"));
        assertFalse(redacted.contains("58320.45"));
        assertFalse(redacted.contains("北京市朝阳区测试路1号"));
        assertTrue("14位时间戳应保留", redacted.contains("20261218143059"));

        StringBuilder spacedCard = new StringBuilder();
        while (spacedCard.length() < 8184) spacedCard.append('x');
        spacedCard.append(" 6222 0200 1234 5678 tail");
        String cutOut = LogRedactor.redact(spacedCard.toString());
        assertFalse("截断处不得泄露空格分隔的卡号前缀", cutOut.contains("6222 0200"));
    }
}