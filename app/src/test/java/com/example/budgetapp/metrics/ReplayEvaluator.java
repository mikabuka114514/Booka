package com.example.budgetapp.metrics;

import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.util.CategoryPresetDefinitions;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 真机回放集评估器：把离线截图/OCR 解析层纳入与线上采纳率“同口径”的评估。
 *
 * <p>口径统一到 {@link AccuracyStats}：把每条回放样本的“期望分类”当作建议值、解析器输出当作最终值，
 * 于是端到端/一级/二级采纳率就直接对应解析准确率。向量/AI 层只要提供同样的
 * “文本 → TransactionDraft”入口，即可用同一份回放集和同一套指标比较。</p>
 */
public final class ReplayEvaluator {
    private ReplayEvaluator() {}

    public static final class Case {
        public final String id;
        public final String vendor;
        public final int type;
        public final double amount;
        public final String category;
        public final String subCategory;
        public final String text;

        Case(String id, String vendor, int type, double amount,
             String category, String subCategory, String text) {
            this.id = id;
            this.vendor = vendor;
            this.type = type;
            this.amount = amount;
            this.category = category;
            this.subCategory = subCategory;
            this.text = text;
        }
    }

    public static final class Result {
        public final AccuracyStats stats = new AccuracyStats();
        public final List<String> mismatches = new ArrayList<>();
        public final Map<String, List<String>> expenseTree;
        public final Map<String, List<String>> incomeTree;
        public int parsedCount;
        public int amountMismatchCount;

        Result(Map<String, List<String>> expenseTree, Map<String, List<String>> incomeTree) {
            this.expenseTree = expenseTree;
            this.incomeTree = incomeTree;
        }
    }

    public static List<Case> loadCases(InputStream in) throws Exception {
        List<Case> out = new ArrayList<>();
        if (in == null) return out;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("\uFEFF")) line = line.substring(1);
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\t", -1);
                if (p.length < 7) continue;
                out.add(new Case(
                        p[0].trim(), p[1].trim(),
                        Integer.parseInt(p[2].trim()),
                        Double.parseDouble(p[3].trim()),
                        p[4].trim(), p[5].trim(),
                        p[6].replace("\\n", "\n")
                ));
            }
        }
        return out;
    }

    /** 用默认预设分类树评估回放集。 */
    public static Result evaluate(List<Case> cases) {
        Map<String, List<String>> expenseTree = CategoryPresetDefinitions.getPresetExpenseTree();
        Map<String, List<String>> incomeTree = CategoryPresetDefinitions.getPresetIncomeTree();
        Result result = new Result(expenseTree, incomeTree);
        for (Case c : cases) {
            Map<String, List<String>> tree = c.type == 1 ? incomeTree : expenseTree;
            List<String> parents = new ArrayList<>(tree.keySet());
            List<TransactionDraft> drafts = com.example.budgetapp.ai.LocalReceiptParser.parseWithTree(
                    c.text, parents, parents, tree, tree);
            if (drafts == null || drafts.isEmpty()) {
                result.mismatches.add(c.id + " | " + c.vendor + " | 未解析出草稿（期望 " + c.category + "/" + c.subCategory + "）");
                continue;
            }
            TransactionDraft d = drafts.get(0);
            result.parsedCount++;
            if (d.type != c.type || Math.abs(d.amount - c.amount) > 0.011) {
                result.amountMismatchCount++;
                result.mismatches.add(c.id + " | " + c.vendor + " | 类型/金额错误：期望 " + c.type + "/" + c.amount
                        + " 实际 " + d.type + "/" + d.amount);
            }
            // 期望值作为“建议”，解析输出作为“最终提交”，复用采纳率口径。
            AccuracyEvent e = AccuracyEvent.builder()
                    .source(c.vendor)
                    .suggestedCategory(c.category)
                    .suggestedSubCategory("-".equals(c.subCategory) ? "" : c.subCategory)
                    .finalCategory(d.category)
                    .finalSubCategory(d.subCategory == null ? "" : d.subCategory)
                    .modelAssisted(false)
                    .build();
            result.stats.add(e);
            if (!e.endToEndAccepted) {
                result.mismatches.add(c.id + " | " + c.vendor + " | 分类不符：期望 " + c.category + "/" + c.subCategory
                        + " 实际 " + d.category + "/" + d.subCategory);
            }
        }
        return result;
    }
}
