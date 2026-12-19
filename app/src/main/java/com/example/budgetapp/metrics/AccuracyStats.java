package com.example.budgetapp.metrics;

import java.util.Locale;

/**
 * 准确率聚合结果（纯 Java，无 Android 依赖），可直接序列化。
 *
 * <p>口径与上一轮建议一致：
 * <ul>
 *   <li>端到端采纳率 = 建议被原样提交（一级+二级均一致）的事件 / 有一级建议的事件；</li>
 *   <li>一级分类采纳率 = 一级被采纳的事件 / 有一级建议的事件；</li>
 *   <li>二级分类采纳率 = 二级被采纳的事件 / 建议中包含二级的事件；</li>
 *   <li>纠错率 = 1 - 端到端采纳率；</li>
 *   <li>模型辅助子集单独统计，用于把向量/AI 层纳入同口径评估。</li>
 * </ul>
 */
public final class AccuracyStats {
    public long totalEvents;
    public long withSuggestion;
    public long endToEndAccepted;
    public long parentAccepted;
    public long subApplicable;
    public long subAccepted;

    public long modelTotalEvents;
    public long modelWithSuggestion;
    public long modelParentAccepted;
    public long modelSubApplicable;
    public long modelSubAccepted;

    /** User-history-memory suggestions that received a final, user-confirmed category. */
    public long historyMemoryWithSuggestion;
    public long historyMemoryAccepted;

    public void add(AccuracyEvent e) {
        totalEvents++;
        if (e.modelAssisted) modelTotalEvents++;
        if (!e.hadSuggestion) return;
        withSuggestion++;
        if (e.source != null && e.source.contains("用户历史记忆")) {
            historyMemoryWithSuggestion++;
            if (e.endToEndAccepted) historyMemoryAccepted++;
        }
        if (e.modelAssisted) modelWithSuggestion++;
        if (e.parentAccepted) {
            parentAccepted++;
            if (e.modelAssisted) modelParentAccepted++;
        }
        if (e.endToEndAccepted) endToEndAccepted++;
        if (e.subApplicable) {
            subApplicable++;
            if (e.modelAssisted) modelSubApplicable++;
            if (e.subAccepted) {
                subAccepted++;
                if (e.modelAssisted) modelSubAccepted++;
            }
        }
    }

    public double endToEndRate() {
        return rate(endToEndAccepted, withSuggestion);
    }

    public double parentRate() {
        return rate(parentAccepted, withSuggestion);
    }

    public double subRate() {
        return rate(subAccepted, subApplicable);
    }

    public double correctionRate() {
        return withSuggestion == 0 ? 0.0 : 1.0 - endToEndRate();
    }

    /** Correction rate for previously learned merchant/category suggestions that were reviewed. */
    public double historyMemoryCorrectionRate() {
        return historyMemoryWithSuggestion == 0
                ? 0.0
                : 1.0 - historyMemoryAccepted * 1.0 / historyMemoryWithSuggestion;
    }

    public double modelParentRate() {
        return rate(modelParentAccepted, modelWithSuggestion);
    }

    public double modelSubRate() {
        return rate(modelSubAccepted, modelSubApplicable);
    }

    private static double rate(long numerator, long denominator) {
        return denominator == 0 ? 0.0 : numerator * 1.0 / denominator;
    }

    /** 生成设置页/审计用的可读摘要；分数以百分比展示。 */
    public String toReadableString() {
        String historyMemorySummary = historyMemoryWithSuggestion == 0
                ? "暂无人工确认样本"
                : String.format(Locale.CHINA, "%d 条，纠错率 %.1f%%",
                        historyMemoryWithSuggestion, historyMemoryCorrectionRate() * 100);
        return String.format(Locale.CHINA,
                "样本 %d 条（有建议 %d）%n端到端采纳率 %.1f%% · 一级采纳率 %.1f%% · 二级采纳率 %.1f%% · 纠错率 %.1f%%%n模型辅助子集：%d 条，一级 %.1f%% · 二级 %.1f%%%n历史记忆建议：%s",
                totalEvents, withSuggestion,
                endToEndRate() * 100, parentRate() * 100, subRate() * 100, correctionRate() * 100,
                modelWithSuggestion, modelParentRate() * 100, modelSubRate() * 100,
                historyMemorySummary);
    }

    /** 从持久化字符串恢复；字段顺序与 toPersistString 对应。 */
    public static AccuracyStats fromPersistString(String raw) {
        AccuracyStats s = new AccuracyStats();
        if (raw == null || raw.trim().isEmpty()) return s;
        String[] p = raw.split("\\|");
        try {
            int i = 0;
            s.totalEvents = parseLong(p, i++);
            s.withSuggestion = parseLong(p, i++);
            s.endToEndAccepted = parseLong(p, i++);
            s.parentAccepted = parseLong(p, i++);
            s.subApplicable = parseLong(p, i++);
            s.subAccepted = parseLong(p, i++);
            s.modelTotalEvents = parseLong(p, i++);
            s.modelWithSuggestion = parseLong(p, i++);
            s.modelParentAccepted = parseLong(p, i++);
            s.modelSubApplicable = parseLong(p, i++);
            s.modelSubAccepted = parseLong(p, i++);
            s.historyMemoryWithSuggestion = parseLong(p, i++);
            s.historyMemoryAccepted = parseLong(p, i++);
        } catch (Throwable ignored) {
            return new AccuracyStats();
        }
        return s;
    }

    public String toPersistString() {
        return totalEvents + "|" + withSuggestion + "|" + endToEndAccepted + "|" + parentAccepted
                + "|" + subApplicable + "|" + subAccepted + "|" + modelTotalEvents + "|"
                + modelWithSuggestion + "|" + modelParentAccepted + "|" + modelSubApplicable + "|"
                + modelSubAccepted + "|" + historyMemoryWithSuggestion + "|" + historyMemoryAccepted;
    }

    private static long parseLong(String[] arr, int index) {
        if (index >= arr.length) return 0L;
        try {
            return Long.parseLong(arr[index].trim());
        } catch (Throwable t) {
            return 0L;
        }
    }
}
