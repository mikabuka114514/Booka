package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 统一管道非账单信号预筛、desc 增量回退判断（黑名单门控）与跨页一致性校验测试。 */
public class UnifiedPipelinePrefilterTest {

    @Test
    public void billPagesAreNeverPrefilteredOut() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertTrue(UnifiedPipelinePrefilter.shouldSubmitParse(
                wechat,
                "账单详情\n杭州闲鱼信息技术有限公司\n+0.02\n交易成功\n转账备注\n闲鱼惊喜红包",
                Collections.emptyList(), Collections.emptyList()));

        // 含「优惠」等噪声词、hasBillSignal 可能被否决但明显是支付成功页的，预筛仍须放行
        assertTrue(UnifiedPipelinePrefilter.shouldSubmitParse(
                wechat, "支付成功\n¥25.00\n优惠 2元\n商户全称 便利店", null, null));

        // 未注册渠道银行详情页
        assertTrue(UnifiedPipelinePrefilter.shouldSubmitParse(
                null, "收支详情\n交易金额\n100.00\n对方户名\n张三\n交易时间\n2026-12-21 10:00:00",
                Arrays.asList("收支详情", "交易金额", "100.00"), null));

        // 含金额与消费上下文词的通用支付页
        assertTrue(UnifiedPipelinePrefilter.shouldSubmitParse(
                null, "订单金额 19.90元 实付 17.90元", null, null));
    }

    @Test
    public void noisePagesSkipFullRegexParse() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertFalse(UnifiedPipelinePrefilter.shouldSubmitParse(
                wechat, "微信\n通讯录\n发现\n我\n与朋友的聊天内容\n今晚吃什么\n附近天气不错", null, null));
        assertFalse(UnifiedPipelinePrefilter.shouldSubmitParse(
                null, "推荐\n关注\n直播间标题\n1234人在线\n点赞", null, null));
        assertFalse(UnifiedPipelinePrefilter.shouldSubmitParse(
                null, "高德地图\n距离 1.5 公里\n预计 12 分钟到达\n导航", null, null));
        assertFalse(UnifiedPipelinePrefilter.shouldSubmitParse(null, "", null, null));
    }

    @Test
    public void deltaRawLinesRetryUnlessOnlyIconNoise() {
        List<String> val = Arrays.asList("账单详情", "+0.02", "创建时间", "转账备注", "闲鱼惊喜红包");
        // 多了纯图标/按钮描述（不含有效语义）：不触发二次全量 parse
        List<String> rawOnlyIcons = Arrays.asList(
                "账单详情", "返回图标", "+0.02", "创建时间", "勾选图标", "关闭按钮", "转账备注", "闲鱼惊喜红包");
        assertFalse(UnifiedPipelinePrefilter.shouldRetryWithRawLines(val, rawOnlyIcons));

        // 多了只带方向语义的 desc 行（不含数字）：必须触发回退（招行交易详情回归点：
        // 旧 DELTA_VALUE_PATTERN 白名单只认数字/金额/单号，会把它漏掉导致 6/6 失败）
        List<String> rawWithDirection = new ArrayList<>(val);
        rawWithDirection.add(3, "D:【支出】");
        assertTrue(UnifiedPipelinePrefilter.shouldRetryWithRawLines(val, rawWithDirection));

        // 多了含金额的 desc 行：触发一次 desc 回退解析
        List<String> rawWithAmount = Arrays.asList(
                "账单详情", "+0.02", "实付 ¥0.02", "创建时间", "转账备注", "闲鱼惊喜红包");
        assertTrue(UnifiedPipelinePrefilter.shouldRetryWithRawLines(val, rawWithAmount));

        // 招行等银行详情页把「支出 / 收入」放在 Image contentDescription 中，金额本身无正负号，必须触发回退
        List<String> cmbVal = Arrays.asList("交易详情", "微信红包", "￥5.00", "交易时间", "2026-12-26 12:41:41");
        List<String> cmbRaw = Arrays.asList("交易详情", "微信红包", "支出", "￥5.00", "交易时间", "2026-12-26 12:41:41");
        assertTrue(UnifiedPipelinePrefilter.shouldRetryWithRawLines(cmbVal, cmbRaw));

        assertFalse(UnifiedPipelinePrefilter.shouldRetryWithRawLines(Collections.emptyList(), rawWithAmount));
        assertFalse(UnifiedPipelinePrefilter.shouldRetryWithRawLines(val, val));
    }

    @Test
    public void everyDirectionWordInRawDeltaTriggersRetry() {
        // 契约测试：BillVocabulary 里每个方向词出现在 desc 增量行时，门控必须放行。
        // 以后新增方向词会自动被这条测试约束，不需要记得同步门控白名单。
        List<String> val = Arrays.asList(
                "交易详情", "收款方", "某商户", "¥5.00", "交易时间", "2026-12-27 12:00:00");
        for (String word : BillVocabulary.DIRECTION_WORDS) {
            List<String> raw = new ArrayList<>(val);
            raw.add(3, "D:【" + word + "】");
            assertTrue("方向词「" + word + "」出现在 desc 增量行时必须触发回退",
                    UnifiedPipelinePrefilter.shouldRetryWithRawLines(val, raw));
        }
    }

    @Test
    public void iconNoiseLinesAreClassifiedWithoutSwallowingDirectionDesc() {
        assertTrue(UnifiedPipelinePrefilter.isIconNoiseLine("返回"));
        assertTrue(UnifiedPipelinePrefilter.isIconNoiseLine("返回图标"));
        assertTrue(UnifiedPipelinePrefilter.isIconNoiseLine("提交按钮"));
        assertTrue(UnifiedPipelinePrefilter.isIconNoiseLine("   "));
        assertFalse(UnifiedPipelinePrefilter.isIconNoiseLine("D:【支出】"));
        assertFalse(UnifiedPipelinePrefilter.isIconNoiseLine("交易时间"));
    }

    @Test
    public void extraRawLineDiagnosticsCountAndDescribeMeaningfulLines() {
        List<String> val = Arrays.asList("交易详情", "¥5.00");
        List<String> raw = Arrays.asList(
                "交易详情", "返回图标", "¥5.00", "D:【支出】", "D:【收入】", "关闭", "交易时间");
        // 去重后的新增行：返回图标 / D:【支出】 / D:【收入】 / 关闭 / 交易时间 = 5
        assertEquals(5, UnifiedPipelinePrefilter.countExtraRawLines(val, raw));
        String desc = UnifiedPipelinePrefilter.describeExtraRawLines(val, raw);
        assertTrue(desc.contains("D:【支出】"));
        assertTrue(desc.contains("交易时间"));
        assertFalse("图标噪声不应出现在有效增量行日志里", desc.contains("返回图标"));
        assertEquals("", UnifiedPipelinePrefilter.describeExtraRawLines(val, val));
    }

    @Test
    public void pageConsistencyCheckMatchesOcrBranchSemantics() {
        UnifiedPipelinePrefilter.ClassCompat compat =
                (pkg, captured, current) -> captured == null || captured.isEmpty()
                        || current == null || current.isEmpty() || captured.equals(current);

        // 同包同类名：通过
        assertTrue(UnifiedPipelinePrefilter.isSamePageForResult(
                "com.tencent.mm", "com.tencent.mm", "ActA", "ActA", false, compat));
        // 类名为空（不可得）：退化为包名校验通过
        assertTrue(UnifiedPipelinePrefilter.isSamePageForResult(
                "com.tencent.mm", "com.tencent.mm", "ActA", "", false, compat));
        // 已切到不同 Activity：拒绝
        assertFalse(UnifiedPipelinePrefilter.isSamePageForResult(
                "com.tencent.mm", "com.tencent.mm", "ActA", "ActB", false, compat));
        // 已切到其他 App：拒绝
        assertFalse(UnifiedPipelinePrefilter.isSamePageForResult(
                "com.tencent.mm", "com.alipay", "ActA", "ActA", false, compat));
        // 本应用确认弹窗遮挡在上方：豁免放行
        assertTrue(UnifiedPipelinePrefilter.isSamePageForResult(
                "com.tencent.mm", "io.github.poorka.booka", "ActA", "ConfirmAct", true, compat));
    }
}