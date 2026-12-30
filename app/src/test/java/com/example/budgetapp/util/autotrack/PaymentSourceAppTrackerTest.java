package com.example.budgetapp.util.autotrack;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class PaymentSourceAppTrackerTest {

    @Before
    public void setUp() {
        PaymentSourceAppTracker.resetForTest();
    }

    @Test
    public void attributesKnownCommerceAppWithinWindow() {
        PaymentSourceAppTracker.markForegroundPackage("com.sankuai.meituan.takeoutnew", 10_000L);
        PaymentSourceAppTracker.SourceAttribution src =
                PaymentSourceAppTracker.resolveRecentSource(45_000L);
        assertNotNull(src);
        assertEquals("com.sankuai.meituan.takeoutnew", src.packageName);
        assertEquals("美团外卖", src.fallbackRecipient);
        assertEquals("餐饮", src.category);
    }

    @Test
    public void expiresAfterAttributionWindowAndIgnoresUntrackedApps() {
        PaymentSourceAppTracker.markForegroundPackage("com.dianping.v1", 1_000L);
        // 未收录包名不会覆盖已记录的来源应用
        PaymentSourceAppTracker.markForegroundPackage("com.eg.android.AlipayGphone", 2_000L);
        assertEquals("大众点评", PaymentSourceAppTracker.resolveRecentSource(5_000L).fallbackRecipient);

        // 超出 90 秒窗口后自动失效
        assertNull(PaymentSourceAppTracker.resolveRecentSource(1_000L + PaymentSourceAppTracker.ATTRIBUTION_WINDOW_MS + 1L));
    }

    @Test
    public void verifiesExpectedChannelAndCapturesPreludeDetails() {
        PaymentSourceAppTracker.capturePreludeFromLines(
                "com.xunmeng.pinduoduo",
                java.util.Arrays.asList(
                        "商品名称: 无线蓝牙耳机",
                        "已选: 白色 降噪版",
                        "当前支付方式为支付宝 ",
                        "立即支付"
                ),
                10_000L
        );
        // 实际渠道匹配 alipay 时放行，且带出商品与 SKU
        PaymentSourceAppTracker.SourceAttribution matched =
                PaymentSourceAppTracker.resolveRecentSourceForChannel("alipay", 20_000L);
        assertNotNull(matched);
        assertEquals("拼多多平台商户", matched.fallbackRecipient);
        assertEquals("无线蓝牙耳机", matched.productName);
        assertEquals("白色 降噪版", matched.skuName);
        assertEquals("支付宝", matched.paymentMethod);

        // 实际渠道为 wechat 时与 expectedChannel=alipay 不符，拒绝误归因
        assertNull(PaymentSourceAppTracker.resolveRecentSourceForChannel("wechat", 20_000L));
    }
}
