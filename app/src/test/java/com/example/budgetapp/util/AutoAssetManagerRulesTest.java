package com.example.budgetapp.util;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * OPT-P1-2 回归测试：验证 AutoAssetManager 向 AssetAccountRules 收敛后的纯函数匹配规则。
 * 直接运行真实 AssetAccountRules 匹配链路（不 mock），覆盖零钱/零钱通、余额/余额宝、花呗分期、
 * 银行卡尾号隔离、组合支付立减剔除、纯优惠串过滤与 packageName 渠道映射。
 */
public class AutoAssetManagerRulesTest {

    private static final List<String> WECHAT_NAMES = Arrays.asList(
            "余额宝", "微信零钱通", "微信零钱", "零钱"
    );
    private static final int[] WECHAT_IDS = {101, 102, 103, 104};

    @Test
    public void channelHintForPackageMapsWechatAlipayOnly() {
        assertEquals("wechat", AutoAssetManager.channelHintForPackage("com.tencent.mm"));
        assertEquals("alipay", AutoAssetManager.channelHintForPackage("com.eg.android.AlipayGphone"));
        assertEquals("alipay", AutoAssetManager.channelHintForPackage("hk.alipay.wallet"));
        // 银行 App / 拼多多 / 云闪付不强制映射为钱包渠道，避免银行「余额」被误算成支付宝余额
        assertEquals("", AutoAssetManager.channelHintForPackage("com.chinaicbc"));
        assertEquals("", AutoAssetManager.channelHintForPackage("com.unionpay"));
        assertEquals("", AutoAssetManager.channelHintForPackage("com.xunmeng.pinduoduo"));
        assertEquals("", AutoAssetManager.channelHintForPackage(null));
    }

    @Test
    public void wechatChangeNeverConfusesLingqianTongOrYueBao() {
        // 「零钱」精确规范到「微信零钱」(103)，绝不因列表顺序或双向 contains 误配「微信零钱通」(102)
        assertEquals(103, AutoAssetManager.findSnapshotAssetId("零钱", "wechat", WECHAT_NAMES, WECHAT_IDS));
        assertEquals(103, AutoAssetManager.findSnapshotAssetId("零钱&红包", "wechat", WECHAT_NAMES, WECHAT_IDS));
        assertEquals(102, AutoAssetManager.findSnapshotAssetId("零钱通", "wechat", WECHAT_NAMES, WECHAT_IDS));
        assertEquals(101, AutoAssetManager.findSnapshotAssetId("余额宝&红包", "wechat", WECHAT_NAMES, WECHAT_IDS));

        // 只有「余额宝」和「现金」，输入「余额」或「余额宝红包」时不得把余额误配到余额宝
        List<String> yebNames = Arrays.asList("余额宝", "现金");
        int[] yebIds = {201, 202};
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("余额", "alipay", yebNames, yebIds));
        assertEquals(201, AutoAssetManager.findSnapshotAssetId("余额宝", "alipay", yebNames, yebIds));
    }

    @Test
    public void alipayCombinedPaymentsAndPromoFilteringMatchCanonicalRules() {
        List<String> names = Arrays.asList("现金", "支付宝余额", "花呗", "网商银行储蓄卡(8853)", "网商银行储蓄卡(1234)");
        int[] ids = {301, 302, 303, 304, 305};

        assertEquals(302, AutoAssetManager.findSnapshotAssetId("账户余额&碰友日立减", "alipay", names, ids));
        assertEquals(302, AutoAssetManager.findSnapshotAssetId("余额", "alipay", names, ids));
        assertEquals(303, AutoAssetManager.findSnapshotAssetId("花呗分期", "alipay", names, ids));
        assertEquals(303, AutoAssetManager.findSnapshotAssetId("花呗分期免息", "alipay", names, ids));
        // 银行卡尾号精确匹配，不串到另一张尾号不同的卡
        assertEquals(304, AutoAssetManager.findSnapshotAssetId("网商银行储蓄卡(8853)&网商银行支付红包", "alipay", names, ids));
        // 纯优惠串不匹配任何账户
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("阿宝专享", "alipay", names, ids));
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("支付宝打车券", "alipay", names, ids));
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("红包", "alipay", names, ids));
    }

    @Test
    public void bankTailDisambiguationAvoidsGuessingAcrossMultipleCards() {
        // 同一银行两张不同尾号卡：不带尾号的提示不乱猜其中一张，返回 -1 交默认资产
        List<String> cmbNames = Arrays.asList("招商银行信用卡(1234)", "招商银行信用卡(5678)");
        int[] cmbIds = {401, 402};
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("招商银行信用卡", "wechat", cmbNames, cmbIds));
        assertEquals(402, AutoAssetManager.findSnapshotAssetId("招商银行信用卡(5678)", "wechat", cmbNames, cmbIds));
        assertEquals(401, AutoAssetManager.findSnapshotAssetId("招行信用卡(1234)", "wechat", cmbNames, cmbIds));

        // 空列表/边界安全
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("零钱", "wechat", Collections.<String>emptyList(), new int[0]));
        assertEquals(-1, AutoAssetManager.findSnapshotAssetId("零钱", "wechat", null, null));
    }

    @Test
    public void assetRulesMatchingIsFastInMemory() {
        // 2000 次纯内存匹配应远小于 1 秒（旧版每次跨池 latch 500ms 查询不可同日而语）
        long start = System.nanoTime();
        for (int i = 0; i < 2000; i++) {
            int id = AutoAssetManager.findSnapshotAssetId(
                    (i & 1) == 0 ? "零钱&红包" : "零钱通", "wechat", WECHAT_NAMES, WECHAT_IDS);
            if ((i & 1) == 0) {
                assertEquals(103, id);
            } else {
                assertEquals(102, id);
            }
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        assertTrue("2000 次内存资产匹配耗时异常：" + elapsedMs + "ms", elapsedMs < 1000L);
    }
}
