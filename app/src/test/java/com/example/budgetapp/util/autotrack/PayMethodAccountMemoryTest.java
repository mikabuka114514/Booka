package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PayMethodAccountMemoryTest {

    private static final String PKG_ALIPAY = "com.eg.android.AlipayGphone";
    private static final String PKG_WECHAT = "com.tencent.mm";

    @Test
    public void memoryKeyStripsPromoAndUsesChannelToResolveGenericBalance() {
        // 组合支付里的红包/立减片段不是资产，剥离后归到主支付方式。
        assertEquals("支付宝余额",
                PayMethodAccountMemory.memoryKey("账户余额&碰友日立减", PKG_ALIPAY));
        // 泛化的「余额」必须靠渠道区分支付宝余额 / 微信零钱。
        assertEquals("支付宝余额", PayMethodAccountMemory.memoryKey("余额", PKG_ALIPAY));
        assertEquals("微信零钱", PayMethodAccountMemory.memoryKey("余额", PKG_WECHAT));
        // 无渠道上下文时「余额」有歧义，不生成记忆键。
        assertEquals("", PayMethodAccountMemory.memoryKey("余额", ""));
        // 具体钱包产品不依赖渠道。
        assertEquals("余额宝", PayMethodAccountMemory.memoryKey("余额宝&红包", PKG_ALIPAY));
        assertEquals("微信零钱", PayMethodAccountMemory.memoryKey("零钱", PKG_WECHAT));
    }

    @Test
    public void memoryKeyIgnoresPromoOnlyAndPlaceholderValues() {
        assertEquals("", PayMethodAccountMemory.memoryKey("支付宝打车券", PKG_ALIPAY));
        assertEquals("", PayMethodAccountMemory.memoryKey("阿宝专享", PKG_ALIPAY));
        assertEquals("", PayMethodAccountMemory.memoryKey("", PKG_ALIPAY));
        assertEquals("", PayMethodAccountMemory.memoryKey("无", PKG_ALIPAY));
        assertEquals("", PayMethodAccountMemory.memoryKey("不关联资产", PKG_ALIPAY));
    }

    @Test
    public void bankCardTailIsPreservedAsPartOfKey() {
        String a = PayMethodAccountMemory.memoryKey("招商银行信用卡(1234)", PKG_ALIPAY);
        String b = PayMethodAccountMemory.memoryKey("招商银行信用卡(5678)", PKG_ALIPAY);
        assertEquals("招商银行信用卡(1234)", a);
        assertEquals("招商银行信用卡(5678)", b);
        org.junit.Assert.assertNotEquals(a, b);
    }
}
