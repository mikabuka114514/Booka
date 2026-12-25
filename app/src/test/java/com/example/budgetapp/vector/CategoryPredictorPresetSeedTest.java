package com.example.budgetapp.vector;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CategoryPredictorPresetSeedTest {

    @Test public void broadNoiseWordsNeverTriggerPresetSeed() {
        for (String noisy : Arrays.asList(
                "微信支付", "支付宝", "个人转账", "微信转账", "二维码收款", "群收款",
                "淘宝订单", "美团订单", "消费支出", "在线支付", "扫码支付", "收款码")) {
            assertTrue("纯支付/平台宽泛词应被拦截: " + noisy,
                    CategoryPredictor.isBroadNoiseForSeed(noisy));
        }
        assertFalse(CategoryPredictor.isBroadNoiseForSeed("热狗"));
        assertFalse(CategoryPredictor.isBroadNoiseForSeed("麦当劳"));
        assertFalse(CategoryPredictor.isBroadNoiseForSeed("星巴克"));
        assertFalse(CategoryPredictor.isBroadNoiseForSeed("微信支付 肯德基"));
        assertFalse(CategoryPredictor.isBroadNoiseForSeed(""));
        assertFalse(CategoryPredictor.isBroadNoiseForSeed(null));
    }

    @Test public void presetCategoryMustBeEnabledNonPlaceholderAndNonChannel() {
        List<String> enabled = Arrays.asList("餐饮", "交通", "工资");

        assertTrue(CategoryPredictor.isAcceptablePresetCategory("餐饮", enabled));
        assertTrue(CategoryPredictor.isAcceptablePresetCategory("工资", enabled));

        // 用户未启用的分类不得返回
        assertFalse(CategoryPredictor.isAcceptablePresetCategory("宠物", enabled));
        assertFalse(CategoryPredictor.isAcceptablePresetCategory("交通", Collections.singletonList("餐饮")));

        // UI 占位分类与支付渠道分类禁止作为预测分类
        assertFalse(CategoryPredictor.isAcceptablePresetCategory("自定义", null));
        for (String channel : Arrays.asList("微信", "支付宝", "零钱", "零钱通", "余额宝", "花呗", "银行卡")) {
            assertFalse("渠道词禁止作为分类: " + channel,
                    CategoryPredictor.isAcceptablePresetCategory(channel, null));
        }

        assertFalse(CategoryPredictor.isAcceptablePresetCategory("", enabled));
        assertFalse(CategoryPredictor.isAcceptablePresetCategory(null, enabled));
    }

    @Test public void localLearnedVectorAlwaysBeatsAiAndPresetYieldRules() {
        List<String> validParents = Arrays.asList("餐饮", "交通", "其他", "待分类");

        // 本机向量学习命中（非预训练兜底）：绝不让位给 AI
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(false, "餐饮", validParents, 0.50f));

        // 预训练兜底 + AI 已给出具体有效分类 + 预训练置信度 < 0.78：让位给 AI
        assertTrue(CategoryPredictor.shouldPresetYieldToAi(true, "餐饮", validParents, 0.55f));
        assertTrue(CategoryPredictor.shouldPresetYieldToAi(true, "餐饮", validParents, 0.779f));

        // 预训练兜底 + 高置信 >= 0.78：允许覆盖 AI 具体分类
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "餐饮", validParents, 0.78f));

        // AI 分类缺失/泛化/不在启用列表时，预训练兜底可直接采用
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "其他", validParents, 0.60f));
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "待分类", validParents, 0.60f));
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "杂项", validParents, 0.60f));
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "", validParents, 0.60f));
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, null, validParents, 0.60f));
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "未启用分类", validParents, 0.60f));
        assertFalse(CategoryPredictor.shouldPresetYieldToAi(true, "餐饮", null, 0.60f));
    }
}
