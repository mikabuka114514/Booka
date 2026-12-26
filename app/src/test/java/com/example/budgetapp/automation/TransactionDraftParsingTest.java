package com.example.budgetapp.automation;

import com.example.budgetapp.ai.PromptTemplate;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.ai.TransactionDraftMapper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TransactionDraftParsingTest {
    @Test public void parsesSupportedDateFormats() {
        assertTrue(TransactionDraftMapper.parseDateTime("2026-12-18 20:30") > 0L);
        assertTrue(TransactionDraftMapper.parseDateTime("2026-12-18T20:30:15") > 0L);
        assertTrue(TransactionDraftMapper.parseDateTime("2026/12/18 20:30") > 0L);
        assertTrue(TransactionDraftMapper.parseDateTime("2026年12月18日 20:30") > 0L);
        assertTrue(TransactionDraftMapper.parseDateTime("2026-12-18") > 0L);
        assertEquals(-1L, TransactionDraftMapper.parseDateTime("not-a-date"));
        assertEquals(-1L, TransactionDraftMapper.parseDateTime(""));
    }

    @Test public void draftDefaultsDoNotClaimAiConfidenceOrExplicitDate() {
        TransactionDraft d = new TransactionDraft();
        assertEquals(0d, d.confidence, 0.0001d);
        assertFalse(d.dateExplicit);
        assertFalse(d.aiGenerated);
        assertFalse(d.userRuleApplied);
        assertTrue(d.candidates.isEmpty());
    }

    @Test public void promptRequiresConfidenceMerchantSummaryAndDateEvidence() {
        String prompt = PromptTemplate.buildEditableTemplate();
        assertTrue(prompt.contains("confidence"));
        assertTrue(prompt.contains("merchant"));
        assertTrue(prompt.contains("summary"));
        assertTrue(prompt.contains("dateExplicit"));
        assertTrue(prompt.contains("status"));
        assertTrue(prompt.contains("禁止编造"));
        assertTrue("金额规则需明确排除商品原价/总价", prompt.contains("商品原价/商品总价"));
        assertTrue("金额规则需排除账户余额/可用额度", prompt.contains("账户余额") && prompt.contains("可用额度"));
        String vision = PromptTemplate.buildVisionRules();
        assertTrue("识图规则需排除商品总价与余额类数值",
                vision.contains("商品总价") && vision.contains("账户余额") && vision.contains("可用额度"));
    }

    @Test public void categoryTreeValidationRejectsCustomAndUnknown() {
        java.util.Map<String, java.util.List<String>> tree = new java.util.HashMap<>();
        tree.put("餐饮", java.util.Arrays.asList("咖啡", "快餐"));
        assertTrue(AutoAccountingClassifier.isCategoryInTree(tree, "餐饮"));
        assertFalse(AutoAccountingClassifier.isCategoryInTree(tree, "其他"));
        assertFalse(AutoAccountingClassifier.isCategoryInTree(tree, "自定义"));
        assertFalse(AutoAccountingClassifier.isCategoryInTree(tree, ""));
    }
}
