package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class SeamlessScenePolicyTest {

    private static final String WECHAT = "com.tencent.mm";
    private static final String ALIPAY = "com.eg.android.AlipayGphone";

    @Test
    public void confirmedPaymentSceneIsAllowedForWechatAndAlipay() {
        SeamlessScenePolicy.Evaluation wx = SeamlessScenePolicy.evaluate(
                WECHAT, "com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI",
                Arrays.asList("支付成功", "¥25.00", "支付时间 2026-12-28 10:00:00"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.CONFIRMED_SCENE, wx.mode);

        SeamlessScenePolicy.Evaluation ali = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.bill.detail.BillDetailActivity",
                Arrays.asList("账单详情", "金额 12.00", "付款方式 余额宝"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.CONFIRMED_SCENE, ali.mode);
    }

    @Test
    public void homeNavigationPagesAreDenied() {
        SeamlessScenePolicy.Evaluation home = SeamlessScenePolicy.evaluate(
                WECHAT, "com.tencent.mm.ui.LauncherUI",
                Arrays.asList("微信", "通讯录", "发现", "我"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, home.mode);

        SeamlessScenePolicy.Evaluation navOnly = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.MainActivity",
                Arrays.asList("首页", "我的", "购物车", "消息"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, navOnly.mode);
    }

    @Test
    public void callImeAndUnsupportedPackageAreDenied() {
        assertEquals(SeamlessScenePolicy.Mode.DENY, SeamlessScenePolicy.evaluate(
                WECHAT, "", Arrays.asList("支付成功"), false, true).mode);
        assertEquals(SeamlessScenePolicy.Mode.DENY, SeamlessScenePolicy.evaluate(
                WECHAT, "", Arrays.asList("支付成功"), true, false).mode);
        assertEquals(SeamlessScenePolicy.Mode.DENY, SeamlessScenePolicy.evaluate(
                "com.unknown.app", "", Arrays.asList("支付成功"), false, false).mode);
    }

    @Test
    public void transitionalPaymentPageWaitsForRetry() {
        SeamlessScenePolicy.Evaluation eval = SeamlessScenePolicy.evaluate(
                WECHAT, "com.tencent.mm.ui.PayLoading",
                Arrays.asList("支付中", "请稍候"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.TRANSITIONAL_RETRY, eval.mode);
    }

    @Test
    public void emptyShellProbeIsCappedAndCooledDown() {
        String pageKey = "test-page-" + System.nanoTime();
        assertTrue(SeamlessScenePolicy.allowEmptyProbe(pageKey, 1_000L));
        assertTrue(SeamlessScenePolicy.allowEmptyProbe(pageKey, 1_100L));
        assertFalse(SeamlessScenePolicy.allowEmptyProbe(pageKey, 1_200L));
        // 冷却 1800ms 后重置允许重新试探
        assertTrue(SeamlessScenePolicy.allowEmptyProbe(pageKey, 3_000L));
    }

    @Test
    public void emptyNodePageIsSilentProbeAndUnknownTextIsDenied() {
        SeamlessScenePolicy.Evaluation empty = SeamlessScenePolicy.evaluate(
                WECHAT, "com.tencent.mm.plugin.wallet.ui.WalletActivity",
                Collections.emptyList(), false, false);
        assertEquals(SeamlessScenePolicy.Mode.SILENT_PROBE, empty.mode);

        SeamlessScenePolicy.Evaluation chat = SeamlessScenePolicy.evaluate(
                WECHAT, "com.tencent.mm.ui.chatting.ChattingUI",
                Arrays.asList("张三", "今天晚上一起吃饭吗？", "好的，没问题", "我到楼下了"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, chat.mode);
    }

    @Test
    public void sceneLinesAreBoundedTo240() {
        String[] lines = new String[400];
        for (int i = 0; i < lines.length; i++) lines[i] = "行" + i;
        assertEquals(SeamlessScenePolicy.MAX_SCENE_LINES,
                SeamlessScenePolicy.boundedLines(Arrays.asList(lines)).size());
    }

    @Test
    public void bareIntegersWithSingleStructureKeywordAreDenied() {
        SeamlessScenePolicy.Evaluation railway = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.nebulax.xriver.activity.XRiverActivity",
                Arrays.asList("商品", "12306", "详情"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, railway.mode);

        SeamlessScenePolicy.Evaluation timeOnly = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.SomeActivity",
                Arrays.asList("花呗", "12:30", "立即查看"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, timeOnly.mode);

        SeamlessScenePolicy.Evaluation decimalAmount = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.SomeActivity",
                Arrays.asList("金额", "29.50", "返回"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.CONFIRMED_SCENE, decimalAmount.mode);
    }

    @Test
    public void nonTerminalCheckoutPagesAreDeniedUnlessTerminalSuccessPresent() {
        SeamlessScenePolicy.Evaluation unpaid = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.OrderDetail",
                Arrays.asList("订单详情", "待付款", "实付款 ¥29.50", "立即支付"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, unpaid.mode);

        SeamlessScenePolicy.Evaluation cashier = SeamlessScenePolicy.evaluate(
                WECHAT, "com.tencent.mm.plugin.wallet.ui.PayUI",
                Arrays.asList("确认支付", "¥12.00", "输入支付密码"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.DENY, cashier.mode);

        SeamlessScenePolicy.Evaluation paidWithPromoButton = SeamlessScenePolicy.evaluate(
                ALIPAY, "com.alipay.mobile.PaySuccess",
                Arrays.asList("支付成功", "¥29.50", "去支付"), false, false);
        assertEquals(SeamlessScenePolicy.Mode.CONFIRMED_SCENE, paidWithPromoButton.mode);
    }
}
