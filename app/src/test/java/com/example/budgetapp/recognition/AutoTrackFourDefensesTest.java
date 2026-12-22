package com.example.budgetapp.recognition;

import com.example.budgetapp.util.autotrack.DecisionEngine;
import com.example.budgetapp.util.autotrack.ParsedBill;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 自动记账四道防线回归：
 * 1) 活期收益先截胡；2) 余额宝/零钱通转入转出强制走内部转账；3) 信用还款不计支出；
 * 4) 兜底绝不默认选中「餐饮」；5) 历史账单 10 分钟熔断。
 */
public class AutoTrackFourDefensesTest {

    private static long noon2026_12_16() {
        return ZonedDateTime.of(2026, 12, 16, 12, 0, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
    }

    // ==================== 防线 1：活期收益先截胡 ====================

    @Test
    public void walletYieldBeatsTransferAndNegativeHint() {
        long t = noon2026_12_16();
        String[] yieldTexts = {
                "余额宝收益 到账",
                "余额宝-收益发放",
                "零钱通收益到账",
                "余利宝 结息",
                "朝朝宝 分红",
                "理财通 派息",
                "余额宝利息"
        };
        for (String text : yieldTexts) {
            LocalAutoTrackRulePack.Result r = LocalAutoTrackRulePack.evaluate(text, 0, 1.23, t);
            assertNotNull(text, r);
            assertEquals(text, LocalAutoTrackRulePack.Kind.INCOME, r.kind);
            assertEquals(text, 1, r.type);
            assertEquals(text, "理财收益/基金理财收益", r.target());
            assertNull("收益不得被判为内部转账: " + text, LocalAutoTrackRulePack.matchFlow(text));
        }
    }

    // ==================== 防线 2：余额宝/钱包双向划转 ====================

    @Test
    public void walletTransferInOverridesExpenseHintAndNegativeSign() {
        long t = noon2026_12_16();
        ParsedBill bill = new ParsedBill();
        bill.amount = 10.41;
        bill.type = 0; // 页面上带负号，被解析成「支出」
        bill.merchant = "余额宝-单次转入";
        bill.rawText = "余额宝-单次转入\n-10.41\n付款方式 建设银行储蓄卡(4085)";
        bill.time = t;

        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, t);
        assertEquals("余额宝单次转入必须判为转账", 2, d.type);
        assertEquals("内部转账", d.category);
        assertEquals("余额宝零钱通", d.subCategory);
        assertTrue(d.excludeFromStats);
        assertTrue(d.excludeFromBudget);
    }

    @Test
    public void walletTransferVariantsAndDirections() {
        String[] inbound = {
                "余额宝-单次转入", "余额宝-自动转入", "余额宝-笔笔攒", "转入余额宝",
                "零钱通充值", "余利宝转入", "朝朝宝转入", "余额宝 自动转入"
        };
        for (String text : inbound) {
            LocalAutoTrackRulePack.Result r = LocalAutoTrackRulePack.matchFlow(text);
            assertNotNull(text, r);
            assertEquals(text, LocalAutoTrackRulePack.Kind.TRANSFER, r.kind);
            assertEquals(text, 2, r.type);
            assertEquals(text, 2, r.layer);
            assertEquals(text, "内部转账", r.category);
            assertTrue(text, r.groupId.startsWith("L2-WALLET-IN"));
        }

        LocalAutoTrackRulePack.Result huabeiWallet = LocalAutoTrackRulePack.matchFlow("零钱通充值");
        assertEquals("余额宝零钱通", huabeiWallet.subCategory);
        LocalAutoTrackRulePack.Result yuebao = LocalAutoTrackRulePack.matchFlow("余额宝-单次转入");
        assertEquals("余额宝零钱通", yuebao.subCategory);

        String[] outbound = {
                "余额宝-快速转出", "余额宝-普通转出", "余额宝-转出", "余额宝提现", "转出余额宝",
                "零钱通提现", "零钱提现", "银行卡提现"
        };
        for (String text : outbound) {
            LocalAutoTrackRulePack.Result r = LocalAutoTrackRulePack.matchFlow(text);
            assertNotNull(text, r);
            assertEquals(text, LocalAutoTrackRulePack.Kind.TRANSFER, r.kind);
            assertEquals(text, 2, r.type);
            assertTrue(text, r.groupId.startsWith("L2-"));
            if (!text.equals("银行卡提现")) {
                assertTrue(text, r.groupId.startsWith("L2-WALLET-OUT"));
            }
        }
        assertEquals("提现充值", LocalAutoTrackRulePack.matchFlow("零钱提现").subCategory);
        assertEquals("余额宝零钱通", LocalAutoTrackRulePack.matchFlow("余额宝-快速转出").subCategory);
    }

    @Test
    public void bareWalletNameAloneDoesNotTriggerTransfer() {
        // 「付款方式：余额宝」只是账户名，单凭它不能把普通消费抢成内部转账。
        assertNull(LocalAutoTrackRulePack.matchFlow("余额宝"));
        assertNull(LocalAutoTrackRulePack.matchFlow("付款方式 余额宝"));
        assertNull(LocalAutoTrackRulePack.matchFlow("零钱通"));
    }

    // ==================== 防线 3：信用还款 ====================

    @Test
    public void creditRepaymentIsTransferNotExpense() {
        LocalAutoTrackRulePack.Result huabei = LocalAutoTrackRulePack.matchFlow("花呗-自动还款");
        assertNotNull(huabei);
        assertEquals(LocalAutoTrackRulePack.Kind.REPAYMENT, huabei.kind);
        assertEquals(2, huabei.type);
        assertEquals("信用还款/花呗白条月付", huabei.target());
        assertTrue(huabei.excludeFromStats);

        LocalAutoTrackRulePack.Result credit = LocalAutoTrackRulePack.matchFlow("信用卡-主动还款");
        assertNotNull(credit);
        assertEquals("信用还款/信用卡还款", credit.target());

        LocalAutoTrackRulePack.Result douyin = LocalAutoTrackRulePack.matchFlow("抖音月付 自动还款");
        assertNotNull(douyin);
        assertEquals(LocalAutoTrackRulePack.Kind.REPAYMENT, douyin.kind);
        assertEquals("信用还款/花呗白条月付", douyin.target());

        LocalAutoTrackRulePack.Result bill = LocalAutoTrackRulePack.matchFlow("账单还款");
        assertNotNull(bill);
        assertEquals(LocalAutoTrackRulePack.Kind.REPAYMENT, bill.kind);

        LocalAutoTrackRulePack.Result installment = LocalAutoTrackRulePack.matchFlow("分期还款");
        assertNotNull(installment);
        assertEquals(LocalAutoTrackRulePack.Kind.REPAYMENT, installment.kind);
    }

    // ==================== 防线 4：兜底绝不选中餐饮 ====================

    @Test
    public void fallbackNeverDefaultsToDiningAtMealTime() {
        long lunch = ZonedDateTime.of(2026, 12, 16, 12, 0, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
        long dinner = ZonedDateTime.of(2026, 12, 16, 18, 30, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
        long breakfast = ZonedDateTime.of(2026, 12, 16, 7, 30, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();

        LocalAutoTrackRulePack.Result lunchResult = LocalAutoTrackRulePack.evaluate("未知商户 xyz", 0, 25.0, lunch);
        assertEquals("兜底待确认", lunchResult.category);
        assertEquals("待确认支出", lunchResult.subCategory);
        assertTrue(lunchResult.needsConfirm);
        assertFalse(lunchResult.suggestSilent);

        LocalAutoTrackRulePack.Result dinnerResult = LocalAutoTrackRulePack.evaluate("未知商户 xyz", 0, 32.0, dinner);
        assertEquals("兜底待确认/待确认支出", dinnerResult.target());

        LocalAutoTrackRulePack.Result breakfastResult = LocalAutoTrackRulePack.evaluate("未知商户 xyz", 0, 8.0, breakfast);
        assertEquals("兜底待确认/待确认支出", breakfastResult.target());

        LocalAutoTrackRulePack.Result recurring = LocalAutoTrackRulePack.heuristicFallback(2000.0, lunch, true);
        assertEquals("兜底待确认/待确认支出", recurring.target());
    }

    // ==================== 防线 5：历史账单熔断 ====================

    @Test
    public void staleBillWindowIsTenMinutes() {
        assertEquals(10 * 60 * 1000L, DecisionEngine.STALE_BILL_WINDOW_MS);
        long now = ZonedDateTime.of(2026, 12, 16, 0, 59, 49, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
        long oldBill = ZonedDateTime.of(2026, 12, 14, 16, 1, 35, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();

        assertTrue("两天前的历史账单必须熔断", DecisionEngine.isStaleBill(oldBill, now));
        assertTrue(DecisionEngine.isStaleBill(now - 10 * 60 * 1000L - 1, now));
        assertFalse(DecisionEngine.isStaleBill(now - 10 * 60 * 1000L, now));
        assertFalse(DecisionEngine.isStaleBill(now - 30_000L, now));
        assertFalse("缺失时间不熔断", DecisionEngine.isStaleBill(0, now));
        assertFalse("时钟略快不误杀", DecisionEngine.isStaleBill(now + 5_000L, now));
    }

    // ==================== 冲突矩阵回归 ====================

    @Test
    public void conflictMatrixRegressions() {
        long t = noon2026_12_16();
        assertFixed(t, "来电显示 业务", null, "兜底待确认/待确认支出");
        assertFixed(t, "来电提醒 通知", null, "兜底待确认/待确认支出");
        assertFixed(t, "特来电 充电", null, "私家车/新能源充换电");
        assertFixed(t, "烟酒店 消费", null, "餐饮/酒水专卖");
        assertFixed(t, "宠物门诊 挂号", null, "宠物/宠物医疗");
        assertFixed(t, "中国石化易捷便利店", null, "私家车/燃油加油");
        assertFixed(t, "易捷便利店 消费", null, "商超日用/便利店");
        assertFixed(t, "Apple TV+ 订阅", null, "数字游戏/影音音乐会员");
        assertFixed(t, "山姆会籍 年费", null, "数字游戏/电商生活会员");
        assertFixed(t, "美团神会员 续费", null, "数字游戏/电商生活会员");
        assertFixed(t, "市眼科医院 门诊", null, "医疗健康/眼科视光");
        assertFixed(t, "松果出行 骑行", null, "城市交通/共享电单车");
        assertFixed(t, "小遛共享 骑行", null, "城市交通/共享电单车");
        assertFixed(t, "青桔电单车 骑行", null, "城市交通/共享电单车");
        assertFixed(t, "台铃 电动车", null, "城市交通/电动车购修");
        assertFixed(t, "九号电动 门店", null, "城市交通/电动车购修");
        assertFixed(t, "哈啰助力车 骑行", null, "城市交通/共享电单车");
        assertFixed(t, "美团助力车 骑行", null, "城市交通/共享电单车");
        assertFixed(t, "全家便利店 购物", null, "商超日用/便利店");
        assertFixed(t, "全家福酒楼 聚餐", null, "餐饮/中式正餐");
        assertFixed(t, "大都会博物馆 门票", null, "文娱运动/乐园展馆");
        assertFixed(t, "京东到家 生鲜", null, "商超日用/线上买菜");
        assertFixed(t, "丰巢会员 续费", null, "数字游戏/电商生活会员");
        assertFixed(t, "净水器 滤芯", null, "数码家居/小家电");
        assertFixed(t, "热水器 安装", null, "数码家居/大家电");
        assertFixed(t, "爽肤水 护肤", null, "服饰美妆/护肤美妆");
        assertFixed(t, "水票 订水", null, "居住生活/水费饮水");
    }

    @Test
    public void weChatMainTabListHandlesPartialRefresh() {
        java.util.List<String> partialList = java.util.Arrays.asList(
                "微信", "通讯录", "搜索", "更多功能", "正在加载…", "微信支付", "周日", "已支付¥12.00");
        assertTrue("刷新瞬态只有部分底部Tab+列表特征词也应拦截",
                com.google.android.accessibility.selecttospeak.SelectToSpeakService
                        .isWeChatMainTabList("com.tencent.mm", partialList));

        java.util.List<String> payResult = java.util.Arrays.asList(
                "支付成功", "¥12.00", "完成", "收款方", "示例商店");
        assertFalse("正常支付结果页不应被会话列表规则拦截",
                com.google.android.accessibility.selecttospeak.SelectToSpeakService
                        .isWeChatMainTabList("com.tencent.mm", payResult));
    }

    @Test
    public void bankInterestNoticeParsesAsIncomeWithoutIconPrefix() {
        java.util.List<String> lines = java.util.Arrays.asList(
                "动账提醒",
                "回活期账户结息通知",
                "您尾号为4085的储蓄账户结息交易提醒：",
                "收入",
                "¥ +0.08",
                "交易币种：人民币",
                "交易时间：2026/12/21",
                "交易摘要：利息存入");
        com.example.budgetapp.util.autotrack.ParsedBill bill =
                com.example.budgetapp.util.autotrack.ParsedBill.Parser.parse(
                        null, null, String.join("\n", lines), lines);
        assertEquals("结息通知应识别为收入", 1, bill.type);
        assertEquals(0.08, bill.amount, 0.001);
        assertFalse("不应保留OCR误识别的前导「回」字", bill.merchant.startsWith("回"));
    }

    private static void assertFixed(long t, String text, String ignored, String expectedTarget) {
        LocalAutoTrackRulePack.Result r = LocalAutoTrackRulePack.evaluate(text, 0, 30.0, t);
        assertNotNull(text, r);
        assertFalse("不应被屏蔽: " + text, r.isBlocked());
        assertEquals(text, expectedTarget, r.target());
    }
}