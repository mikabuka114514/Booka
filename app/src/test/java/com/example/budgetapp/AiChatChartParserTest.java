package com.example.budgetapp;

import com.example.budgetapp.miuix.AiChartSpec;
import com.example.budgetapp.miuix.AiChatChartParser;
import com.example.budgetapp.miuix.ParsedAiMessage;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AiChatChartParserTest {

    @Test
    public void parseDonutAndStripBlock() {
        String raw = "本月支出 **700 元**。\n\n"
                + "```chart\n"
                + "{\"type\":\"donut\",\"title\":\"支出占比\",\"unit\":\"¥\",\"items\":[{\"label\":\"餐饮\",\"value\":520},{\"label\":\"交通\",\"value\":180}]}\n"
                + "```";
        ParsedAiMessage parsed = AiChatChartParser.parse(raw);
        assertEquals("本月支出 **700 元**。", parsed.getDisplayText());
        assertEquals(1, parsed.getCharts().size());
        assertTrue(parsed.getCharts().get(0) instanceof AiChartSpec.Donut);
        AiChartSpec.Donut donut = (AiChartSpec.Donut) parsed.getCharts().get(0);
        assertEquals("支出占比", donut.getTitle());
        assertEquals(2, donut.getItems().size());
        assertEquals("餐饮", donut.getItems().get(0).getLabel());
        assertEquals(520.0, donut.getItems().get(0).getValue(), 0.001);
        assertEquals("本月支出 **700 元**。", AiChatChartParser.stripChartBlocks(raw));
    }

    @Test
    public void parseLineBarRankProgress() {
        String raw = "综合分析\n"
                + "```chart\n"
                + "{\"type\":\"line\",\"title\":\"趋势\",\"labels\":[\"1日\",\"2日\"],\"values\":[35,80],\"referenceValue\":100}\n"
                + "```\n"
                + "```chart\n"
                + "{\"type\":\"bar\",\"title\":\"对比\",\"labels\":[\"餐饮\",\"交通\"],\"series\":[{\"name\":\"本月\",\"values\":[520,180]}]}\n"
                + "```\n"
                + "```chart\n"
                + "{\"type\":\"rank\",\"title\":\"排行\",\"items\":[{\"label\":\"高铁\",\"subLabel\":\"交通\",\"value\":320}]}\n"
                + "```\n"
                + "```chart\n"
                + "{\"type\":\"progress\",\"title\":\"预算进度\",\"items\":[{\"label\":\"本月预算\",\"current\":1200,\"target\":2000,\"status\":\"normal\"}]}\n"
                + "```";
        ParsedAiMessage parsed = AiChatChartParser.parse(raw);
        assertEquals("综合分析", parsed.getDisplayText());
        assertEquals(4, parsed.getCharts().size());
        assertTrue(parsed.getCharts().get(0) instanceof AiChartSpec.Line);
        assertTrue(parsed.getCharts().get(1) instanceof AiChartSpec.Bar);
        assertTrue(parsed.getCharts().get(2) instanceof AiChartSpec.Rank);
        assertTrue(parsed.getCharts().get(3) instanceof AiChartSpec.Progress);
    }

    @Test
    public void ignoreInvalidChartJson() {
        String raw = "普通回答\n```chart\n{invalid json}\n```\n```json\n{\"foo\":\"bar\"}\n```";
        ParsedAiMessage parsed = AiChatChartParser.parse(raw);
        assertEquals(raw, parsed.getDisplayText());
        assertTrue(parsed.getCharts().isEmpty());
    }
}
