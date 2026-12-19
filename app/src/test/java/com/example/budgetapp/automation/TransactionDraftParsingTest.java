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
