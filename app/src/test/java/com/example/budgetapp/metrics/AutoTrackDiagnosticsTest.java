package com.example.budgetapp.metrics;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link AutoTrackDiagnostics} 纯逻辑单测：原因脱敏、拒绝计数上限、脱敏摘要格式。
 */
public class AutoTrackDiagnosticsTest {

    @Test
    public void sanitizeReason_replacesDigitsAndCapsLength() {
        assertEquals("未说明", AutoTrackDiagnostics.sanitizeReason(null));
        assertEquals("未说明", AutoTrackDiagnostics.sanitizeReason("   "));
        assertEquals("金额 # 元", AutoTrackDiagnostics.sanitizeReason("金额 28.50 元"));
        assertEquals("重复账单，已跳过", AutoTrackDiagnostics.sanitizeReason("重复账单，已跳过"));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) sb.append('长');
        assertEquals(40, AutoTrackDiagnostics.sanitizeReason(sb.toString()).length());
    }

    @Test
    public void addReject_countsAllButCapsDistinctKeys() {
        AutoTrackDiagnostics.ChannelStats c = new AutoTrackDiagnostics.ChannelStats();
        for (int i = 0; i < 20; i++) {
            c.addReject("IGNORED", "原因" + (char) ('a' + i));
        }
        assertEquals(20, c.rejectCount);
        assertEquals(12, c.rejectReasons.size());

        // 已存在的键仍可继续累加
        c.addReject("IGNORED", "原因a");
        assertEquals(21, c.rejectCount);
        assertEquals(Integer.valueOf(2), c.rejectReasons.get("IGNORED|原因a"));
    }

    @Test
    public void formatSummary_containsStatusLastScanAndChannelCounters() {
        AutoTrackDiagnostics.ChannelStats c = new AutoTrackDiagnostics.ChannelStats();
        c.pkg = "com.tencent.mm";
        c.scans = 3;
        c.parseSuccess = 2;
        c.parseFail = 1;
        c.fallbackTriggered = 1;
        c.fallbackSuccess = 1;
        c.ocrTriggered = 1;
        c.ocrSuccess = 1;
        c.overlayApplied = 1;
        c.overlayFilteredLines = 2;
        c.confirmPopup = 1;
        c.addReject("DUPLICATE", "重复账单，已跳过");

        AutoTrackDiagnostics.LastScan last = new AutoTrackDiagnostics.LastScan();
        last.timeMs = 1700000000000L;
        last.pkg = "com.tencent.mm";
        last.rootChars = 128;
        last.lineCount = 9;
        last.parseOk = 1;
        last.fallbackTriggered = true;
        last.fallbackSuccess = true;
        last.ocrTriggered = true;
        last.overlayApplied = true;
        last.overlayFilteredLines = 2;
        last.rejectReason = "DUPLICATE：重复账单，已跳过";

        List<AutoTrackDiagnostics.ChannelStats> channels = new ArrayList<>();
        channels.add(c);
        String summary = AutoTrackDiagnostics.formatSummary(true, true,
                new AutoTrackDiagnostics.Snapshot(last, channels), 1700000000000L);

        assertTrue(summary.contains("不含金额/商户/页面原文"));
        assertTrue(summary.contains("无障碍服务：运行中"));
        assertTrue(summary.contains("系统无障碍开关：已启用"));
        assertTrue(summary.contains("root 文本 128 字符/9 行"));
        assertTrue(summary.contains("valueLines 回退=成功"));
        assertTrue(summary.contains("遮挡过滤=生效(剔除 2 行)"));
        assertTrue(summary.contains("com.tencent.mm"));
        assertTrue(summary.contains("扫描 3"));
        assertTrue(summary.contains("解析 2/1"));
        assertTrue(summary.contains("OCR 触发 1(成功 1/失败 0)"));
        assertTrue(summary.contains("DUPLICATE|重复账单，已跳过×1"));
    }

    @Test
    public void formatSummary_emptyDataIsSafe() {
        String summary = AutoTrackDiagnostics.formatSummary(false, false,
                new AutoTrackDiagnostics.Snapshot(new AutoTrackDiagnostics.LastScan(),
                        Collections.<AutoTrackDiagnostics.ChannelStats>emptyList()),
                1700000000000L);
        assertTrue(summary.contains("无障碍服务：未运行"));
        assertTrue(summary.contains("最近扫描：暂无记录"));
        assertTrue(summary.contains("按渠道统计：暂无数据"));
        assertFalse(summary.contains("null"));
    }
}
