package com.example.budgetapp.recognition;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.util.CategoryPresetDefinitions;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分层黄金评测集基线：覆盖既有正确样例、修复错分、新识别、上下文门控与歧义拒识。
 * 任何规则调整都必须让本测试保持全通过，并输出各组指标供对比。
 */
public class CategoryGoldenSetEvaluationTest {

    private static final class Case {
        int type;
        String text;
        String expectedCategory;
        String expectedSub;
        String group;
    }

    @Test public void goldenSetMeetsBaseline() throws Exception {
        List<Case> cases = loadCases();
        assertTrue("黄金集不能为空", cases.size() >= 80);

        Map<String, List<String>> expenseTree = CategoryPresetDefinitions.getPresetExpenseTree();
        Map<String, List<String>> incomeTree = CategoryPresetDefinitions.getPresetIncomeTree();

        int parentCorrect = 0;
        int jointCorrect = 0;
        int nullExpected = 0;
        int nullCorrect = 0;
        List<String> mismatches = new ArrayList<>();
        Map<String, int[]> groupStats = new LinkedHashMap<>();

        for (Case c : cases) {
            DefaultCategoryRules.Match m = DefaultCategoryRules.match(
                    c.text, c.type, c.type == 1 ? incomeTree : expenseTree);
            boolean expectNull = "-".equals(c.expectedCategory);
            boolean parentOk = expectNull ? m == null : (m != null && c.expectedCategory.equals(m.category));
            boolean jointOk = parentOk && (expectNull
                    || ("-".equals(c.expectedSub) ? m.subCategory.isEmpty() : c.expectedSub.equals(m.subCategory)));
            if (expectNull) {
                nullExpected++;
                if (m == null) nullCorrect++;
            }
            if (parentOk) parentCorrect++;
            if (jointOk) jointCorrect++;
            if (!jointOk) {
                mismatches.add(c.group + " | " + (c.type == 1 ? "收入" : "支出") + " | " + c.text
                        + " | 期望 " + c.expectedCategory + "/" + c.expectedSub
                        + " | 实际 " + (m == null ? "null" : m.category + "/" + m.subCategory
                        + " [kw=" + m.keyword + "]"));
            }
            int[] stats = groupStats.get(c.group);
            if (stats == null) {
                stats = new int[2];
                groupStats.put(c.group, stats);
            }
            stats[0]++;
            if (jointOk) stats[1]++;
        }

        double parentAcc = parentCorrect * 1.0 / cases.size();
        double jointAcc = jointCorrect * 1.0 / cases.size();
        System.out.println("[GoldenSet] total=" + cases.size()
                + " parentAcc=" + String.format("%.3f", parentAcc)
                + " jointAcc=" + String.format("%.3f", jointAcc)
                + " ambiguousNull=" + nullCorrect + "/" + nullExpected);
        for (Map.Entry<String, int[]> e : groupStats.entrySet()) {
            System.out.println("[GoldenSet] group=" + e.getKey() + " "
                    + e.getValue()[1] + "/" + e.getValue()[0]);
        }

        assertNotNull(mismatches);
        assertTrue("黄金集存在未通过样例:\n" + String.join("\n", mismatches), mismatches.isEmpty());
        assertTrue("一级准确率低于基线: " + parentAcc, parentAcc >= 0.98);
        assertTrue("联合准确率低于基线: " + jointAcc, jointAcc >= 0.95);
    }

    private List<Case> loadCases() throws Exception {
        InputStream in = getClass().getResourceAsStream("/category_golden_set.tsv");
        assertNotNull("缺少 category_golden_set.tsv", in);
        List<Case> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("\uFEFF")) line = line.substring(1);
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 5) continue;
                Case c = new Case();
                c.type = Integer.parseInt(parts[0].trim());
                c.text = parts[1].trim();
                c.expectedCategory = parts[2].trim();
                c.expectedSub = parts[3].trim();
                c.group = parts[4].trim();
                out.add(c);
            }
        }
        return out;
    }
}
