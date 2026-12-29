package com.example.budgetapp.ai;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AiPrivacySanitizerTest {

    @Test
    public void sanitizeForCloudAiRedactsCompositeSensitiveInput() {
        String raw = "付款人:张三 手机 +86 138-1234-5678 卡号 6222 0200 1234 5678 "
                + "Amex 3782 822463 10005 订单号 T200P2026121801 商户单号 ORD-2026-1234-5678 "
                + "12345678901234 身份证 110101 19900101 123X 座机 010-12345678 "
                + "验证码 482910 CVV 731 有效期 12/28 可用余额 58320.45 住址:xx路xx号 "
                + "收款方 瑞幸咖啡 余额宝 实付 ¥28.50 时间 20261218143059";
        String safe = AiPrivacySanitizer.sanitizeForCloudAi(raw);

        assertFalse(safe.contains("张三"));
        assertFalse(safe.contains("138-1234-5678"));
        assertFalse(safe.contains("6222 0200 1234 5678"));
        assertFalse(safe.contains("3782 822463 10005"));
        assertFalse(safe.contains("T200P2026121801"));
        assertFalse(safe.contains("ORD-2026-1234-5678"));
        assertFalse(safe.contains("12345678901234"));
        assertFalse(safe.contains("110101 19900101 123X"));
        assertFalse(safe.contains("010-12345678"));
        assertFalse(safe.contains("482910"));
        assertFalse(safe.contains("731"));
        assertFalse(safe.contains("12/28"));
        assertFalse(safe.contains("58320.45"));
        assertFalse(safe.contains("xx路xx号"));

        // 账务识别所需商户/金额/时间戳/产品词保持可读
        assertTrue(safe.contains("瑞幸咖啡"));
        assertTrue(safe.contains("余额宝"));
        assertTrue(safe.contains("28.50"));
        assertTrue(safe.contains("20261218143059"));
    }
}
