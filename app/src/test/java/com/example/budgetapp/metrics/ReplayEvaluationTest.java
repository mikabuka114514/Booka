package com.example.budgetapp.metrics;

import org.junit.Test;

import java.io.InputStream;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 真机回放集评估：把离线截图/OCR 解析层纳入与线上采纳率同口径的度量。
 * 设定守门基线：回放集解析出的样本一级分类准确率 ≥ 0.90、联合（含二级）≥ 0.80，
 * 且类型/金额零错误。样本随厂商页面差异扩充，基线只升不降。
 */
public class ReplayEvaluationTest {

    @Test
    public void replaySetMeetsBaselineAndPrintsMetrics() throws Exception {
        InputStream in = getClass().getResourceAsStream("/autotrack_replay_set.tsv");
        assertFalse("缺少 autotrack_replay_set.tsv", in == null);
        List<ReplayEvaluator.Case> cases = ReplayEvaluator.loadCases(in);
        assertTrue("回放集不能为空", cases.size() >= 15);

        ReplayEvaluator.Result r = ReplayEvaluator.evaluate(cases);
        System.out.println("[Replay] cases=" + cases.size() + " parsed=" + r.parsedCount
                + " parentAcc=" + String.format("%.3f", r.stats.parentRate())
                + " jointAcc=" + String.format("%.3f", r.stats.endToEndRate())
                + " amountMismatch=" + r.amountMismatchCount);
        for (String m : r.mismatches) {
            System.out.println("[Replay] MISMATCH " + m);
        }

        assertTrue("存在类型/金额错误：\n" + String.join("\n", r.mismatches), r.amountMismatchCount == 0);
        assertTrue("解析覆盖率过低 parsed=" + r.parsedCount, r.parsedCount >= cases.size() - 1);
        assertTrue("一级分类准确率低于基线: " + r.stats.parentRate(), r.stats.parentRate() >= 0.95);
        assertTrue("联合准确率低于基线: " + r.stats.endToEndRate(), r.stats.endToEndRate() >= 0.90);
    }
}
