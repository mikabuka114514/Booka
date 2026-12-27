package com.example.budgetapp.util;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 新建账本场景模板：预置场景分类与专属标签，并绑定到新建账本，配合账本内容隔离使用。
 */
public final class LedgerScenarioTemplates {

    public static final String DEFAULT_SCENARIO_ID = "general";

    public static final class Scenario {
        public final String id;
        public final String title;
        public final String summary;
        public final List<String> expenseCategories;
        public final List<String> incomeCategories;
        public final List<String> tags;

        Scenario(String id, String title, String summary,
                 List<String> expenseCategories, List<String> incomeCategories, List<String> tags) {
            this.id = id;
            this.title = title;
            this.summary = summary;
            this.expenseCategories = Collections.unmodifiableList(expenseCategories);
            this.incomeCategories = Collections.unmodifiableList(incomeCategories);
            this.tags = Collections.unmodifiableList(tags);
        }
    }

    private static final List<Scenario> SCENARIOS = Collections.unmodifiableList(Arrays.asList(
            new Scenario(DEFAULT_SCENARIO_ID, "通用", "保持现有分类与标签",
                    Arrays.asList(), Arrays.asList(), Arrays.asList()),
            new Scenario("travel", "旅行", "交通住宿、门票购物与旅行标签",
                    Arrays.asList("交通", "住宿", "门票", "旅行购物", "通讯"),
                    Arrays.asList(),
                    Arrays.asList("旅行", "机票", "酒店", "景点", "特产")),
            new Scenario("renovation", "装修", "建材家具家电与人工软装",
                    Arrays.asList("建材", "家具", "家电", "人工", "设计", "软装"),
                    Arrays.asList(),
                    Arrays.asList("装修", "建材", "家具", "家电", "人工")),
            new Scenario("baby", "宝宝", "奶粉纸尿裤、玩具童装与早教医疗",
                    Arrays.asList("奶粉", "纸尿裤", "玩具", "童装", "早教", "儿童医疗"),
                    Arrays.asList(),
                    Arrays.asList("宝宝", "奶粉", "玩具", "早教", "体检")),
            new Scenario("business", "生意", "进货房租、人工推广与办公差旅",
                    Arrays.asList("进货", "房租", "人工", "推广", "差旅", "办公"),
                    Arrays.asList(),
                    Arrays.asList("生意", "进货", "房租", "推广", "报销")),
            new Scenario("social", "人情", "红包礼金、请客礼品与份子钱",
                    Arrays.asList("红包", "礼金", "请客", "礼品", "份子钱"),
                    Arrays.asList(),
                    Arrays.asList("人情", "红包", "婚礼", "生日", "送礼"))
    ));

    private LedgerScenarioTemplates() {
    }

    public static List<Scenario> all() {
        return SCENARIOS;
    }

    public static Scenario find(String id) {
        if (id == null) return null;
        for (Scenario s : SCENARIOS) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    /**
     * 把场景模板应用到刚创建的账本：追加缺失分类并把新增分类、专属标签绑定到该账本。
     */
    public static void apply(Context context, String scenarioId, long ledgerId) {
        if (context == null || ledgerId <= 0L) return;
        Scenario scenario = find(scenarioId);
        if (scenario == null || DEFAULT_SCENARIO_ID.equals(scenario.id)) return;
        CategoryManager.appendScenarioCategories(
                context, new ArrayList<>(scenario.expenseCategories),
                new ArrayList<>(scenario.incomeCategories), ledgerId);
        for (String tag : scenario.tags) {
            TagManager.addTagBoundToLedger(context, tag, ledgerId);
        }
        try {
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
        } catch (Throwable ignored) {
        }
    }
}
