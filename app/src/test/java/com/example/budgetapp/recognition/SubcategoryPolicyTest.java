package com.example.budgetapp.recognition;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SubcategoryPolicyTest {

    @Test public void defaultSubcategoryKeepsOriginalThresholdBehavior() {
        SubcategoryPolicy.Decision high = SubcategoryPolicy.decide(
                0, "餐饮", "咖啡饮品", 0, 0.50f, 0.20f, 0.50f, 0.38f, 0.06f);
        assertTrue(high.accepted);

        SubcategoryPolicy.Decision lowWithMargin = SubcategoryPolicy.decide(
                0, "餐饮", "咖啡饮品", 0, 0.40f, 0.30f, 0.50f, 0.38f, 0.06f);
        assertTrue(lowWithMargin.accepted);

        SubcategoryPolicy.Decision lowWithoutMargin = SubcategoryPolicy.decide(
                0, "餐饮", "咖啡饮品", 0, 0.40f, 0.38f, 0.50f, 0.38f, 0.06f);
        assertFalse(lowWithoutMargin.accepted);
    }

    @Test public void contextGatedSubcategoryNeedsMoreSamplesOrHigherScore() {
        // 旅游/签证保险：minSamples=3、delta=+0.04
        SubcategoryPolicy.Decision zeroSampleBelowHigh = SubcategoryPolicy.decide(
                0, "旅游", "签证保险", 0, 0.52f, 0.10f, 0.50f, 0.38f, 0.06f);
        assertFalse("样本不足时低阈值路径应关闭", zeroSampleBelowHigh.accepted);
        assertTrue(zeroSampleBelowHigh.highConfidenceOnly);

        SubcategoryPolicy.Decision zeroSampleHigh = SubcategoryPolicy.decide(
                0, "旅游", "签证保险", 0, 0.55f, 0.10f, 0.50f, 0.38f, 0.06f);
        assertTrue(zeroSampleHigh.accepted);

        SubcategoryPolicy.Decision enoughSamplesLowPath = SubcategoryPolicy.decide(
                0, "旅游", "签证保险", 3, 0.43f, 0.30f, 0.50f, 0.38f, 0.06f);
        assertTrue(enoughSamplesLowPath.accepted);
        assertFalse(enoughSamplesLowPath.highConfidenceOnly);

        SubcategoryPolicy.Decision belowBoostedLow = SubcategoryPolicy.decide(
                0, "旅游", "签证保险", 3, 0.40f, 0.20f, 0.50f, 0.38f, 0.06f);
        assertFalse(belowBoostedLow.accepted);
    }

    @Test public void fallbackSubcategoryIsNeverAutoPredicted() {
        SubcategoryPolicy.Decision decision = SubcategoryPolicy.decide(
                0, "娱乐", "休闲玩乐", 100, 0.99f, 0.10f, 0.50f, 0.38f, 0.06f);
        assertFalse(decision.accepted);
    }
}
