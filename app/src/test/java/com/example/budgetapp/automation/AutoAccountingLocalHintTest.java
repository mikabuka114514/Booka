package com.example.budgetapp.automation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AutoAccountingLocalHintTest {
    @Test public void formatsFullLocalDecisionForAiReview() {
        String hint = AutoAccountingClassifier.buildLocalHint(
                0, "餐饮", "咖啡饮品", 0.93d, "内置分类规则", "瑞幸咖啡");
        assertTrue(hint.contains("方向：支出"));
        assertTrue(hint.contains("分类：餐饮 / 咖啡饮品"));
        assertTrue(hint.contains("置信度：0.93"));
        assertTrue(hint.contains("依据：内置分类规则"));
        assertTrue(hint.contains("商户：瑞幸咖啡"));
    }

    @Test public void omitsEmptyFieldsAndClampsConfidence() {
        String hint = AutoAccountingClassifier.buildLocalHint(
                1, "", "", 1.4d, "", "");
        assertEquals("方向：收入；置信度：1.00；", hint);
    }

    @Test public void returnsEmptyWhenNothingUseful() {
        assertEquals("", AutoAccountingClassifier.buildLocalHint(-1, null, null, 0d, " ", null));
    }

    @Test public void imagePromptEnforcesSingleBillAndAntiFalseAmountRules() {
        String single = AutoAccountingClassifier.buildImagePrompt("支付宝", true);
        assertTrue(single.contains("只识别当前页面焦点的一笔已完成交易"));
        assertTrue(single.contains("12306"));
        assertTrue(single.contains("原价"));
        assertTrue(single.contains("待付款"));

        String multi = AutoAccountingClassifier.buildImagePrompt("相册", false);
        assertTrue(multi.contains("若截图含多条完整交易"));
        assertTrue(multi.contains("12306"));
    }
}