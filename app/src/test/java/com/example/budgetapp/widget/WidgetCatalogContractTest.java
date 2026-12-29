package com.example.budgetapp.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/**
 * P2-8 全部 18 个小组件统一刷新契约与 updatePeriodMillis 不变保护（纯 JVM）。
 */
public class WidgetCatalogContractTest {

    private static File locateRepoDir(String relPath) {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && dir != null; i++) {
            File direct = new File(dir, relPath);
            if (direct.exists()) return direct;
            File strip = new File(dir, relPath.startsWith("app/") ? relPath.substring(4) : relPath);
            if (strip.exists()) return strip;
            dir = dir.getParentFile();
        }
        throw new AssertionError("Cannot locate dir " + relPath);
    }

    @Test
    public void widgetCatalogContainsExactlyAll18ProvidersWithNoDuplicates() {
        Class<?>[] all = WidgetUtils.ALL_WIDGET_PROVIDER_CLASSES;
        assertEquals(18, all.length);
        Set<String> simpleNames = new HashSet<>();
        for (Class<?> c : all) simpleNames.add(c.getSimpleName());
        assertEquals("No duplicate provider classes allowed", 18, simpleNames.size());

        String[] expectedMiuix = {
                "MiuixTodayCompactWidget", "MiuixTodaySquareWidget", "MiuixTodayBarWidget",
                "MiuixTodayWideWidget", "MiuixMonthSquareWidget", "MiuixMonthBarWidget",
                "MiuixBudgetRingWidget", "MiuixQuickSpendWidget", "MiuixQuickBarWidget",
                "MiuixPanoramaWidget", "MiuixAssetsReimburseWidget", "MiuixRepaymentRenewalWidget"
        };
        for (String name : expectedMiuix) {
            assertTrue("Missing Miuix widget: " + name, simpleNames.contains(name));
        }
        String[] expectedLegacy = {
                "TodaySummaryWidget", "MonthSummaryWidget", "CombinedSummaryWidget",
                "OvertimeSummaryWidget", "TodayBudgetWidget", "EntryTemplateWidget"
        };
        for (String name : expectedLegacy) {
            assertTrue("Missing legacy widget: " + name, simpleNames.contains(name));
        }
    }

    @Test
    public void widgetInfoXmlKeepsOriginalUpdatePeriodValuesAndUtilsDelegatesToCoordinator() throws Exception {
        File xmlDir = locateRepoDir("app/src/main/res/xml");
        File[] xmls = xmlDir.listFiles((d, name) -> name.contains("widget") && name.endsWith(".xml"));
        assertTrue(xmls != null && xmls.length >= 18);
        for (File f : xmls) {
            String txt = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (txt.contains("updatePeriodMillis")) {
                if ("entry_template_widget_info.xml".equals(f.getName())) {
                    // 模板组件原生设计为纯事件驱动，updatePeriodMillis 保持 0 不变
                    assertTrue(txt.contains("android:updatePeriodMillis=\"0\""));
                } else {
                    // 其余组件周期更新周期保持原设计值（30 分钟或 1 小时）不变
                    assertTrue("updatePeriodMillis must keep original interval in " + f.getName(),
                            txt.contains("android:updatePeriodMillis=\"1800000\"")
                                    || txt.contains("android:updatePeriodMillis=\"3600000\""));
                }
            }
        }

        File utils = locateRepoDir("app/src/main/java/com/example/budgetapp/widget/WidgetUtils.java");
        String src = new String(Files.readAllBytes(utils.toPath()), StandardCharsets.UTF_8);
        assertTrue(src.contains("WidgetUpdateCoordinator.requestUpdate(context)"));
        assertFalseBroadcastPath(src);
    }

    private static void assertFalseBroadcastPath(String src) {
        assertTrue("WidgetUtils.updateAllWidgets must no longer send ACTION_APPWIDGET_UPDATE broadcasts",
                !src.contains("sendBroadcast("));
    }

    @Test
    public void all18WidgetsAndThemeConfigFollowDynamicAppPalette() throws Exception {
        File widgetDir = locateRepoDir("app/src/main/java/com/example/budgetapp/widget");
        String[] files = {
                "MiuixBudgetRingWidget.kt", "MiuixQuickSpendWidget.kt", "MiuixPanoramaWidget.kt",
                "MiuixAssetsReimburseWidget.kt", "MiuixQuickBarWidget.kt", "MiuixRepaymentRenewalWidget.kt",
                "MiuixSummaryWidgets.kt", "CombinedSummaryWidget.java", "EntryTemplateWidget.java",
                "MonthSummaryWidget.java", "OvertimeSummaryWidget.java", "TodaySummaryWidget.java",
                "TodayBudgetWidget.java"
        };
        for (String name : files) {
            String src = new String(Files.readAllBytes(new File(widgetDir, name).toPath()), StandardCharsets.UTF_8);
            assertTrue(name + " must resolve live AppPalette",
                    src.contains("resolveThemePalette(") || src.contains("resolvePalette("));
            assertTrue(name + " must not read static R.color.widget_accent directly",
                    !src.contains("R.color.widget_accent"));
        }

        String engine = new String(Files.readAllBytes(new File(widgetDir, "MiuixWidgetEngine.kt").toPath()), StandardCharsets.UTF_8);
        assertTrue("MiuixWidgetEngine must not define implicit blue accentColor defaults",
                !engine.contains("accentColor: Int ="));
        assertTrue("MiuixWidgetEngine must guard setColorStateList behind API 31 (S)",
                engine.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.S"));
        assertTrue("MiuixWidgetEngine must delegate resolveThemePalette to resolveAppPalette",
                engine.contains("resolveAppPalette(context)"));

        File themeConfig = locateRepoDir("app/src/main/java/com/example/budgetapp/util/ThemeConfig.kt");
        String themeSrc = new String(Files.readAllBytes(themeConfig.toPath()), StandardCharsets.UTF_8);
        assertTrue("ThemeConfig must request debounced widget refresh on theme changes",
                themeSrc.contains("WidgetUpdateCoordinator.requestUpdate(context)"));
    }
}
