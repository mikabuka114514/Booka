package com.example.budgetapp.ai;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * AI 预制图表货币/数值单位解析（纯函数，便于 JVM 单测）。
 *
 * 规则：
 * - 百分比、天数、笔数等非货币单位原样保留；
 * - 货币单位跟随用户「货币符号」开关（enable_currency）与默认符号（default_currency_symbol）；
 * - 用户关闭货币符号显示时，图表 unit 留空字符串，避免界面关闭符号后图表仍强行显示「¥」。
 */
public final class ChartUnitResolver {

    private static final Set<String> NON_CURRENCY_PASSTHROUGH = new HashSet<>(Arrays.asList(
            "%", "天", "笔", "次", "个", "月"
    ));

    private static final Set<String> NON_CURRENCY_SUFFIX = new HashSet<>(Arrays.asList(
            "%", "元", "天", "笔", "次", "个", "月"
    ));

    private ChartUnitResolver() {
    }

    public static String resolve(boolean currencyEnabled, String currencySymbol, String rawUnit) {
        String trimmed = rawUnit == null ? "" : rawUnit.trim();
        if (NON_CURRENCY_PASSTHROUGH.contains(trimmed)) {
            return trimmed;
        }
        if (!currencyEnabled) {
            return "";
        }
        return currencySymbol == null || currencySymbol.isEmpty() ? "¥" : currencySymbol;
    }

    /** 数值是否应将单位拼接在数字之后（如 50% / 3天 / 5笔），false 则拼在数字之前（如 ¥50） */
    public static boolean isSuffixUnit(String unit) {
        return unit != null && NON_CURRENCY_SUFFIX.contains(unit);
    }
}
