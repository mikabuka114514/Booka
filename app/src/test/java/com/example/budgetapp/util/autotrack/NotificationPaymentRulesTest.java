package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.RecognitionRulePack;

import org.junit.Test;

import java.util.Calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NotificationPaymentRulesTest {

    @Test
    public void alipayNotificationExpenseIncomeAndMerchant() {
        assertEquals(0, NotificationPaymentRules.detectDirection(
                RecognitionRulePack.PKG_ALIPAY, "交易提醒", "你有一笔25.80元的支出"));
        assertEquals(25.80, NotificationPaymentRules.extractAmount(
                RecognitionRulePack.PKG_ALIPAY, "交易提醒", "你有一笔25.80元的支出"), 0.001);

        assertEquals(1, NotificationPaymentRules.detectDirection(
                RecognitionRulePack.PKG_ALIPAY, "收款通知", "张三向你付款12.34元"));
        assertEquals(12.34, NotificationPaymentRules.extractAmount(
                RecognitionRulePack.PKG_ALIPAY, "收款通知", "张三向你付款12.34元"), 0.001);

        assertEquals(1, NotificationPaymentRules.detectDirection(
                RecognitionRulePack.PKG_ALIPAY, "你已成功收款88.00元", "点击查看"));
        assertEquals(88.00, NotificationPaymentRules.extractAmount(
                RecognitionRulePack.PKG_ALIPAY, "你已成功收款88.00元", "点击查看"), 0.001);

        assertEquals("肯德基", NotificationPaymentRules.extractMerchant(
                RecognitionRulePack.PKG_ALIPAY, "交易提醒", "你在肯德基有一笔36.50元的支出"));

        assertEquals(-1, NotificationPaymentRules.detectDirection(
                RecognitionRulePack.PKG_ALIPAY, "优惠券到账", "送你一张5元红包"));
    }

    @Test
    public void unionPayNotificationRulesAndMonthRollover() {
        String title = "支付助手：付款成功";
        String body = "您尾号为4085的银行卡于31日23时55分消费19.90元";

        assertEquals(0, NotificationPaymentRules.detectDirection(
                RecognitionRulePack.PKG_UNIONPAY, title, body));
        assertEquals(19.90, NotificationPaymentRules.extractAmount(
                RecognitionRulePack.PKG_UNIONPAY, title, body), 0.001);
        assertEquals("尾号为4085的银行卡", NotificationPaymentRules.extractPaymentMethod(
                RecognitionRulePack.PKG_UNIONPAY, title, body));

        Calendar ref = Calendar.getInstance();
        ref.set(2027, Calendar.JANUARY, 1, 0, 5, 0);
        ref.set(Calendar.MILLISECOND, 0);
        long parsed = NotificationPaymentRules.extractTimeMs(
                RecognitionRulePack.PKG_UNIONPAY, title, body, ref.getTimeInMillis());
        assertTrue(parsed > 0L && parsed < ref.getTimeInMillis());
        Calendar out = Calendar.getInstance();
        out.setTimeInMillis(parsed);
        assertEquals(2026, out.get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, out.get(Calendar.MONTH));
        assertEquals(31, out.get(Calendar.DAY_OF_MONTH));

        // 退款受理尚未终态，兜底规则不直接放行
        assertEquals(-1, NotificationPaymentRules.detectDirection(
                RecognitionRulePack.PKG_UNIONPAY, "退款受理", "您的银行卡于1日10时00分退款10.00元"));
    }

    @Test
    public void repaymentFailureAndExtendedStatusesAreHandled() {
        assertEquals(NormalizedTransaction.Status.FAILED,
                TransactionStatusResolver.resolve("还款失败"));
        assertEquals(NormalizedTransaction.Status.CANCELLED,
                TransactionStatusResolver.resolve("已解冻"));
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("等待对方付款"));
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("收款中"));
        assertEquals(NormalizedTransaction.Status.PENDING,
                TransactionStatusResolver.resolve("冻结成功"));
    }

    @Test
    public void cleansInternalTransfersBalanceSuffixesAndTransferClassification() {
        assertTrue(NotificationPaymentRules.isInternalBalanceTransfer("余额宝-单次转入"));
        assertTrue(NotificationPaymentRules.isInternalBalanceTransfer("转账收款到余额宝"));
        assertTrue(NotificationPaymentRules.isInternalBalanceTransfer("余额宝-转出到银行卡"));
        assertTrue(NotificationPaymentRules.isInternalBalanceTransfer("实时提现"));
        assertTrue(NotificationPaymentRules.isIgnoredPaymentInstrument("他人代付账户"));
        assertTrue(NotificationPaymentRules.isIgnoredRecipient("花呗|信用购"));
        assertTrue(NotificationPaymentRules.isIgnoredRecipient("花呗｜信用购"));
        assertEquals("余额宝", NotificationPaymentRules.stripBalanceSuffix("余额宝 123.45"));
        assertEquals("经营账户付款", NotificationPaymentRules.stripBalanceSuffix("经营账户付款￥8.50"));
        assertEquals("账户余额", NotificationPaymentRules.stripBalanceSuffix("账户余额 50.00"));
        assertTrue(NotificationPaymentRules.isMeaninglessRemark("发普通红包"));
        assertTrue(NotificationPaymentRules.shouldClassifyAsTransfer("", "*小明", "", ""));
        assertTrue(NotificationPaymentRules.shouldClassifyAsTransfer("", "订单金额", "", ""));
        assertTrue(NotificationPaymentRules.shouldClassifyAsTransfer("", "", "收钱码收款", ""));
        assertTrue(NotificationPaymentRules.shouldClassifyAsTransfer("", "好友-聚会", "", ""));
        assertTrue(NotificationPaymentRules.isYieldOrClaimIncome("", "余额宝-收益发放"));
        assertTrue(NotificationPaymentRules.isYieldOrClaimIncome("领取成功，已存入余额", ""));
        assertTrue(NotificationPaymentRules.isWechatRedPacketOrGroupCollect("群收款 ¥20.00"));
        assertEquals("建设银行储蓄卡(4085)",
                NotificationPaymentRules.extractPddPaymentMethod("当前支付方式为建设银行储蓄卡(4085) "));
        assertEquals("先用后付",
                NotificationPaymentRules.extractPddPaymentMethod("已开启先用后付"));
    }

    @Test
    public void coordinatesNonNotificationConfirmWithDelayedNotification() {
        NotificationPaymentRules.resetCoordinationForTest();
        long t0 = 100_000L;
        NotificationPaymentRules.recordNonNotificationConfirm("com.eg.android.AlipayGphone", 25.80, 0, t0);
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 25.80, 0, t0 + 3_000L));
        // 不同金额或不同方向不抑制
        assertTrue(!NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 25.90, 0, t0 + 3_000L));
        assertTrue(!NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 25.80, 1, t0 + 3_000L));
        // 超过 6s 窗口自动失效
        assertTrue(!NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 25.80, 0, t0 + NotificationPaymentRules.A11Y_SUPPRESS_NOTIFY_WINDOW_MS + 1L));
    }

    @Test
    public void coordinatesCrossChannelMerchantAppWithWalletNotification() {
        NotificationPaymentRules.resetCoordinationForTest();
        long t0 = 200_000L;
        // 美团场景下支付渠道为支付宝：既抑制美团自身通知，也抑制支付宝通道通知，但不误抑微信
        NotificationPaymentRules.recordNonNotificationConfirm("com.sankuai.meituan", "支付宝", 38.00, 0, t0);
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 38.00, 0, t0 + 3_000L));
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.sankuai.meituan", 38.00, 0, t0 + 3_000L));
        assertTrue(!NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.tencent.mm", 38.00, 0, t0 + 3_000L));

        // 支付方式文案（微信零钱 / 花呗 / 云闪付）归一到对应支付通道
        NotificationPaymentRules.recordNonNotificationConfirm("com.sankuai.meituan", "微信零钱", 18.50, 0, t0);
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.tencent.mm", 18.50, 0, t0 + 3_000L));
        assertTrue(!NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 18.50, 0, t0 + 3_000L));

        NotificationPaymentRules.recordNonNotificationConfirm("com.taobao.taobao", "花呗", 99.00, 0, t0);
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.eg.android.AlipayGphone", 99.00, 0, t0 + 3_000L));

        NotificationPaymentRules.recordNonNotificationConfirm("com.jingdong.app.mall", "云闪付", 50.00, 0, t0);
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                "com.unionpay", 50.00, 0, t0 + 3_000L));
        assertTrue(NotificationPaymentRules.hasRecentNonNotificationConfirm(
                ChannelRegistry.PKG_UNIONPAY_TSM, 50.00, 0, t0 + 3_000L));
    }

    @Test
    public void coordinatesWalletRefundOrPaymentWithExplicitChannelBankNotification() {
        NotificationPaymentRules.resetCoordinationForTest();
        long t0 = 300_000L;
        // 支付宝退款通知 → 24s 后建行带「支付宝」标识的入账通知协同跳过
        NotificationPaymentRules.recordChannelNotificationConfirm(
                RecognitionRulePack.PKG_ALIPAY, 12.00, 1, true, t0);
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "收入提醒\n您尾号4085账户入账12.00元（支付宝）", 12.00, 1, t0 + 24_000L) != null);
        // 银行通知未提及同渠道标识时绝不误抑
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "收入提醒\n您尾号4085账户转入12.00元", 12.00, 1, t0 + 24_000L) == null);
        // 金额不一致或提及不同渠道时不抑制
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "收入提醒\n您尾号4085账户入账12.50元（支付宝）", 12.50, 1, t0 + 24_000L) == null);
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "收入提醒\n您尾号4085账户入账12.00元（财付通）", 12.00, 1, t0 + 24_000L) == null);
        // 超过 30s 自动失效
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "收入提醒\n您尾号4085账户入账12.00元（支付宝）",
                12.00, 1, t0 + NotificationPaymentRules.CHANNEL_NOTIFY_SUPPRESS_BANK_WINDOW_MS + 1L) == null);

        // 非退款支出通知不抑制同金额银行入账
        NotificationPaymentRules.recordChannelNotificationConfirm(
                RecognitionRulePack.PKG_ALIPAY, 36.00, 0, false, t0);
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "动账提醒\n支付宝消费36.00元", 36.00, 0, t0 + 18_000L) != null);
        assertTrue(NotificationPaymentRules.matchRecentChannelNotificationForBank(
                "动账提醒\n支付宝入账36.00元", 36.00, 1, t0 + 18_000L) == null);
    }
}
