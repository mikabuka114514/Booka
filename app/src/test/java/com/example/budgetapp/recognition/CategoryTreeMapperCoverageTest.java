package com.example.budgetapp.recognition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

/**
 * 标准分类树（规则总库）→ 预设分类树（用户启用树）映射覆盖率守卫。
 * 防止规则命中后写入标准树名称，导致账单落到用户分类树里不存在的分类。
 */
public class CategoryTreeMapperCoverageTest {

    @Test
    public void everyRuleGroupTargetHasPresetMapping() {
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            if (g.kind == LocalAutoTrackRuleData.KIND_BLOCK || g.target == null || g.target.isEmpty()) continue;
            String[] mapped;
            if (g.kind == LocalAutoTrackRuleData.KIND_REFUND || g.kind == LocalAutoTrackRuleData.KIND_SPECIAL) {
                mapped = CategoryTreeMapper.mapFlow(g.category(), g.subCategory(), null);
            } else if (g.kind == LocalAutoTrackRuleData.KIND_INCOME) {
                mapped = CategoryTreeMapper.map(1, g.category(), g.subCategory(), null);
            } else {
                mapped = CategoryTreeMapper.map(0, g.category(), g.subCategory(), null);
            }
            if (mapped == null || mapped[0] == null || mapped[0].isEmpty()) {
                missing.add(g.id + "(" + g.kind + ") -> " + g.target);
            }
        }
        assertEquals("存在未映射到预设分类树的规则目标: " + missing, 0, missing.size());
    }

    @Test
    public void mappedTargetsExistInPresetTrees() {
        java.util.Map<String, java.util.List<String>> expenseTree =
                com.example.budgetapp.util.CategoryPresetDefinitions.getPresetExpenseTree();
        java.util.Map<String, java.util.List<String>> incomeTree =
                com.example.budgetapp.util.CategoryPresetDefinitions.getPresetIncomeTree();
        java.util.List<String> broken = new java.util.ArrayList<>();
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            if (g.kind == LocalAutoTrackRuleData.KIND_BLOCK || g.target == null || g.target.isEmpty()) continue;
            // 内部转账/信用还款（type=2）走资金流转体系，不属于支出/收入预设树
            if (g.kind == LocalAutoTrackRuleData.KIND_TRANSFER || g.kind == LocalAutoTrackRuleData.KIND_REPAYMENT) continue;
            String[] mapped;
            if (g.kind == LocalAutoTrackRuleData.KIND_REFUND || g.kind == LocalAutoTrackRuleData.KIND_SPECIAL) {
                mapped = CategoryTreeMapper.mapFlow(g.category(), g.subCategory(), expenseTree);
                if (mapped == null || !expenseTree.containsKey(mapped[0])) {
                    broken.add(g.id + " -> " + g.target);
                }
            } else if (g.kind == LocalAutoTrackRuleData.KIND_INCOME) {
                mapped = CategoryTreeMapper.map(1, g.category(), g.subCategory(), incomeTree);
                if (mapped == null || !incomeTree.containsKey(mapped[0])) {
                    broken.add(g.id + " -> " + g.target);
                } else if (!mapped[1].isEmpty() && !incomeTree.get(mapped[0]).contains(mapped[1])) {
                    broken.add(g.id + " -> " + g.target + " (sub)");
                }
            } else {
                mapped = CategoryTreeMapper.map(0, g.category(), g.subCategory(), expenseTree);
                if (mapped == null || !expenseTree.containsKey(mapped[0])) {
                    broken.add(g.id + " -> " + g.target);
                } else if (!mapped[1].isEmpty() && !expenseTree.get(mapped[0]).contains(mapped[1])) {
                    broken.add(g.id + " -> " + g.target + " (sub)");
                }
            }
        }
        assertEquals("映射目标在预设树中不存在: " + broken, 0, broken.size());
    }

    @Test
    public void flowMappingFallsBackToOtherWhenTreeLacksTarget() {
        java.util.Map<String, java.util.List<String>> tree = new java.util.LinkedHashMap<>();
        tree.put("餐饮", java.util.Arrays.asList("午餐"));
        tree.put("其他", java.util.Arrays.asList(""));
        String[] mapped = CategoryTreeMapper.mapFlow("往来冲正", "退款冲正", tree);
        assertNotNull(mapped);
        assertEquals("其他", mapped[0]);
    }
}