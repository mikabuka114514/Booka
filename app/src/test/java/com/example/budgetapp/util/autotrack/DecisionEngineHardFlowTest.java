package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 第零层硬规则公开入口、兜底分类与未知方向的回归。
 */
public class DecisionEngineHardFlowTest {

    @Test
    public void hardFlowInterceptsWalletTransferAsInternalTransfer() {
        DecisionEngine.Decision d = DecisionEngine.matchHardFlow(null, 0, "余额宝-单次转入");
        assertNotNull(d);
        assertEquals(2, d.type);
        assertEquals("内部转账", d.category);
        assertEquals("余额宝零钱通", d.subCategory);
        assertTrue(d.excludeFromStats);
        assertTrue(d.excludeFromBudget);
    }

    @Test
    public void hardFlowInterceptsWalletYieldAsIncome() {
        DecisionEngine.Decision d = DecisionEngine.matchHardFlow(null, 0, "余额宝收益 到账");
        assertNotNull(d);
        assertEquals("收益必须先于转账判为收入", 1, d.type);
        assertEquals("投资", d.category);
        assertEquals("理财收益", d.subCategory);
        assertFalse(d.excludeFromStats);
    }

    @Test
    public void hardFlowInterceptsCreditRepaymentAsTransfer() {
        DecisionEngine.Decision d = DecisionEngine.matchHardFlow(null, 0, "花呗还款");
        assertNotNull(d);
        assertEquals(2, d.type);
        assertEquals("信用还款", d.category);
        assertTrue(d.excludeFromStats);
        assertTrue(d.excludeFromBudget);
        assertEquals("还款", d.specialTag);
    }

    @Test
    public void hardFlowLeavesOrdinaryMerchantAlone() {
        assertNull(DecisionEngine.matchHardFlow(null, 0, "瑞幸咖啡 生椰拿铁 商户消费"));
        // 仅仅是付款方式里出现钱包名，不能抢成转账
        assertNull(DecisionEngine.matchHardFlow(null, 0, "美团外卖 付款方式 余额宝"));
    }

    @Test
    public void unknownDirectionIsNotDefaultedToExpense() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 10.0;
        bill.type = -1;
        bill.merchant = "测试商户";
        bill.rawText = "测试商户\n10.00";
        bill.time = 1796000000000L;

        DecisionEngine.Decision d = DecisionEngine.decide(null, bill, bill.time);
        assertEquals("缺方向时必须保持未知（-1），不能默认成支出", -1, d.type);
        assertFalse(d.blocked);
    }

    @Test
    public void fallbackCategoryAlwaysStaysInsideEnabledTree() {
        Map<String, List<String>> presetExpense = new LinkedHashMap<>();
        presetExpense.put("餐饮", Arrays.asList("早餐", "午餐"));
        presetExpense.put("交通", Arrays.asList("公交地铁"));
        presetExpense.put("杂项", Arrays.asList("丢失损耗", "其他支出"));
        String[] chosen = DecisionEngine.chooseFallbackCategory(0, presetExpense);
        assertNotNull(chosen);
        assertEquals("杂项", chosen[0]);
        assertEquals("其他支出", chosen[1]);

        Map<String, List<String>> onlyTransport = new LinkedHashMap<>();
        onlyTransport.put("餐饮", Arrays.asList("早餐"));
        onlyTransport.put("交通", Arrays.asList("公交地铁"));
        String[] first = DecisionEngine.chooseFallbackCategory(0, onlyTransport);
        assertNotNull(first);
        assertEquals("没有杂项/其他时落在启用树内的第一个分类", "餐饮", first[0]);
        assertTrue("绝不返回树外的「其他」", !"其他".equals(first[0]));

        Map<String, List<String>> incomeTree = new LinkedHashMap<>();
        incomeTree.put("工资", Arrays.asList("基本薪资"));
        incomeTree.put("补贴", Arrays.asList("消费返现"));
        String[] income = DecisionEngine.chooseFallbackCategory(1, incomeTree);
        assertNotNull(income);
        assertEquals("补贴", income[0]);

        incomeTree.put("其他收入", Arrays.asList());
        incomeTree.put("工资", Arrays.asList("基本薪资"));
        String[] income2 = DecisionEngine.chooseFallbackCategory(1, incomeTree);
        assertNotNull(income2);
        assertEquals("其他收入", income2[0]);

        assertNull(DecisionEngine.chooseFallbackCategory(0, new LinkedHashMap<>()));
    }

    @Test
    public void classifyImportedUsesRulesWithoutTouchingFlow() {
        ParsedBill bill = new ParsedBill();
        bill.amount = 18.0;
        bill.type = 0;
        bill.merchant = "瑞幸咖啡";
        bill.rawText = "瑞幸咖啡 生椰拿铁 商户消费";
        bill.time = 1796000000000L;

        DecisionEngine.Decision d = DecisionEngine.classifyImported(null, bill, 0);
        assertNotNull(d);
        assertEquals(0, d.type);
        assertNotNull(d.category);
        assertFalse(d.category.isEmpty());
        assertFalse("不应兜底到树外的「其他」", "其他".equals(d.category));
    }
}