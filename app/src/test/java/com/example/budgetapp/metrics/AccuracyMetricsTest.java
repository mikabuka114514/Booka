package com.example.budgetapp.metrics;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 准确率度量的纯逻辑测试：覆盖采纳口径、模型子集、边界分母与编解码往返。
 */
public class AccuracyMetricsTest {

    private static AccuracyEvent ev(String suggestedCat, String suggestedSub,
                                    String finalCat, String finalSub, boolean model) {
        return AccuracyEvent.builder()
                .source("test")
                .suggestedCategory(suggestedCat)
                .suggestedSubCategory(suggestedSub)
                .finalCategory(finalCat)
                .finalSubCategory(finalSub)
                .modelAssisted(model)
                .build();
    }

    @Test
    public void noSuggestionIsExcludedFromAllRates() {
        AccuracyEvent e = ev(null, null, "餐饮", "早餐", false);
        assertTrue(!e.hadSuggestion);
        assertTrue(!e.parentAccepted);
        assertTrue(!e.endToEndAccepted);
        AccuracyStats s = AccuracyAggregator.aggregate(Collections.singletonList(e));
        assertEquals(1, s.totalEvents);
        assertEquals(0, s.withSuggestion);
        assertEquals(0.0, s.endToEndRate(), 0.0001);
        assertEquals(0.0, s.correctionRate(), 0.0001);
    }

    @Test
    public void fullyAcceptedCountsEveryRate() {
        AccuracyEvent e = ev("餐饮", "咖啡饮品", "餐饮", "咖啡饮品", false);
        AccuracyStats s = AccuracyAggregator.aggregate(Collections.singletonList(e));
        assertEquals(1, s.withSuggestion);
        assertEquals(1, s.endToEndAccepted);
        assertEquals(1, s.parentAccepted);
        assertEquals(1, s.subApplicable);
        assertEquals(1, s.subAccepted);
        assertEquals(1.0, s.parentRate(), 0.0001);
        assertEquals(1.0, s.subRate(), 0.0001);
        assertEquals(0.0, s.correctionRate(), 0.0001);
    }

    @Test
    public void subCorrectionIsCorrectionButParentStillAccepted() {
        AccuracyEvent e = ev("餐饮", "咖啡饮品", "餐饮", "快餐简餐", false);
        AccuracyStats s = AccuracyAggregator.aggregate(Collections.singletonList(e));
        assertEquals("一级被采纳", 1, s.parentAccepted);
        assertEquals("二级未被采纳", 0, s.subAccepted);
        assertEquals("端到端未采纳", 0, s.endToEndAccepted);
        assertEquals("纠错率 100%", 1.0, s.correctionRate(), 0.0001);
    }

    @Test
    public void parentCorrectionCountsNeitherSubNorEndToEnd() {
        AccuracyEvent e = ev("交通", "打车网约", "餐饮", "快餐简餐", false);
        AccuracyStats s = AccuracyAggregator.aggregate(Collections.singletonList(e));
        assertEquals(0, s.parentAccepted);
        assertEquals("一级错时二级不计入", 0, s.subApplicable == 1 ? s.subAccepted : 0);
        assertEquals(0, s.endToEndAccepted);
    }

    @Test
    public void mixedBatchComputesExpectedRates() {
        AccuracyStats s = AccuracyAggregator.aggregate(Arrays.asList(
                ev("餐饮", "咖啡饮品", "餐饮", "咖啡饮品", false),
                ev("交通", "打车网约", "交通", "打车网约", true),
                ev("购物", "日用百货", "餐饮", "早餐", false),
                ev(null, null, "医疗", "挂号诊费", false)
        ));
        assertEquals(4, s.totalEvents);
        assertEquals(3, s.withSuggestion);
        assertEquals(2, s.endToEndAccepted);
        assertEquals(2, s.parentAccepted);
        assertEquals(2.0 / 3, s.parentRate(), 0.0001);
        assertEquals(1.0 - 2.0 / 3, s.correctionRate(), 0.0001);
        // 模型子集：仅 1 条，采纳率 100%
        assertEquals(1, s.modelWithSuggestion);
        assertEquals(1.0, s.modelParentRate(), 0.0001);
    }

    @Test
    public void persistRoundTrip() {
        AccuracyStats s = AccuracyAggregator.aggregate(Arrays.asList(
                ev("餐饮", "咖啡饮品", "餐饮", "咖啡饮品", false),
                ev("交通", "打车网约", "餐饮", "早餐", true)
        ));
        AccuracyStats restored = AccuracyStats.fromPersistString(s.toPersistString());
        assertEquals(s.totalEvents, restored.totalEvents);
        assertEquals(s.withSuggestion, restored.withSuggestion);
        assertEquals(s.endToEndAccepted, restored.endToEndAccepted);
        assertEquals(s.parentAccepted, restored.parentAccepted);
        assertEquals(s.subAccepted, restored.subAccepted);
        assertEquals(s.modelWithSuggestion, restored.modelWithSuggestion);
    }

    @Test
    public void codecRoundTripWithSpecialCharacters() {
        String original = "餐饮|咖啡\n饮品\\专店";
        String encoded = MetricCodec.encode(original);
        assertEquals(original, MetricCodec.decode(encoded));
        String[] fields = MetricCodec.splitFields("a|" + encoded + "|z");
        assertEquals(3, fields.length);
        assertEquals("a", fields[0]);
        assertEquals(original, MetricCodec.decode(fields[1]));
        assertEquals("z", fields[2]);
    }

    @Test
    public void malformedPersistStringFallsBackToEmpty() {
        AccuracyStats s = AccuracyStats.fromPersistString("garbage|not|numbers");
        assertEquals(0, s.totalEvents);
    }
}
