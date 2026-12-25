package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ChartUnitPromptExamplesTest {

    private static List<JSONObject> parseExampleObjects(String promptBlock) throws Exception {
        List<JSONObject> out = new ArrayList<>();
        for (String line : promptBlock.split("\n")) {
            int colon = line.indexOf("：");
            if (colon < 0) continue;
            String jsonPart = line.substring(colon + 1).trim();
            if (jsonPart.startsWith("{")) {
                out.add(new JSONObject(jsonPart));
            }
        }
        return out;
    }

    @Test
    public void currencyDisabledEmitsEmptyUnitInAllFiveExamplesAndNoHardcodedYen() throws Exception {
        String block = AiAccountingClient.buildChartPromptExamples(false, "¥");
        List<JSONObject> examples = parseExampleObjects(block);
        assertEquals(5, examples.size());
        for (JSONObject obj : examples) {
            assertEquals("", obj.getString("unit"));
        }
        assertTrue(block.contains("\"unit\":\"\""));
    }

    @Test
    public void currencyEnabledUsesUserSymbolOrFallbackYuan() throws Exception {
        List<JSONObject> dollarExamples = parseExampleObjects(
                AiAccountingClient.buildChartPromptExamples(true, "$"));
        assertEquals(5, dollarExamples.size());
        for (JSONObject obj : dollarExamples) {
            assertEquals("$", obj.getString("unit"));
        }

        List<JSONObject> euroExamples = parseExampleObjects(
                AiAccountingClient.buildChartPromptExamples(true, "€"));
        for (JSONObject obj : euroExamples) {
            assertEquals("€", obj.getString("unit"));
        }

        List<JSONObject> emptySymbol = parseExampleObjects(
                AiAccountingClient.buildChartPromptExamples(true, ""));
        for (JSONObject obj : emptySymbol) {
            assertEquals("¥", obj.getString("unit"));
        }
    }

    @Test
    public void nonCurrencyUnitsPassThroughAndSuffixListCoversCountsMonthsDaysPercent() {
        assertEquals("%", ChartUnitResolver.resolve(false, "¥", "%"));
        assertEquals("天", ChartUnitResolver.resolve(false, "$", "天"));
        assertEquals("笔", ChartUnitResolver.resolve(false, "$", "笔"));
        assertEquals("次", ChartUnitResolver.resolve(false, "$", "次"));
        assertEquals("月", ChartUnitResolver.resolve(false, "$", "月"));

        assertTrue(ChartUnitResolver.isSuffixUnit("%"));
        assertTrue(ChartUnitResolver.isSuffixUnit("元"));
        assertTrue(ChartUnitResolver.isSuffixUnit("次"));
        assertTrue(ChartUnitResolver.isSuffixUnit("个"));
        assertTrue(ChartUnitResolver.isSuffixUnit("月"));
        assertTrue(!ChartUnitResolver.isSuffixUnit("$"));
        assertTrue(!ChartUnitResolver.isSuffixUnit("¥"));
    }
}
