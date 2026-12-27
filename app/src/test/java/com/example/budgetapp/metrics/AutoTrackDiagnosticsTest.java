package com.example.budgetapp.metrics;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link AutoTrackDiagnostics} 纯逻辑单测：原因脱敏、拒绝计数上限、脱敏摘要格式、
 * 过期渠道清理与 JSON 编解码往返。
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

    @Test
    public void formatSummary_withVersionRateAndDiffCounters() {
        AutoTrackDiagnostics.ChannelStats c = new AutoTrackDiagnostics.ChannelStats();
        c.pkg = "com.eg.android.AlipayGphone";
        c.scans = 4;
        c.parseSuccess = 3;
        c.parseFail = 1;
        c.fallbackTriggered = 2;
        c.fallbackSuccess = 1;
        c.overlayApplied = 2;
        c.overlayFilteredLines = 5;
        c.overlayDiffMore = 3;
        c.overlayDiffLess = 1;

        AutoTrackDiagnostics.RateStats rate = new AutoTrackDiagnostics.RateStats();
        rate.eventsPerMinute = 120;
        rate.scansPerMinute = 15;
        rate.windowEndMs = 1700000000000L;

        AutoTrackDiagnostics.Snapshot snap = new AutoTrackDiagnostics.Snapshot(
                new AutoTrackDiagnostics.LastScan(),
                Collections.singletonList(c), rate, 1699990000000L);
        String summary = AutoTrackDiagnostics.formatSummary(true, false, snap,
                1700000000000L, "4.2.2(100)", 36);
        assertTrue(summary.contains("版本：4.2.2(100) / Android API 36 / notificationTimeout=100ms"));
        assertTrue(summary.contains("统计起始："));
        assertTrue(summary.contains("最近一分钟：事件 120 / 扫描 15"));
        assertTrue(summary.contains("解析 3/1（成功率 75%）"));
        assertTrue(summary.contains("valueLines 回退 2(成功 1)（触发率 50%）"));
        assertTrue(summary.contains("中心点/重叠法差异 多剔 3/少剔 1"));
    }

    @Test
    public void pruneInactive_removesOnlyStaleChannels() {
        long now = 10_000_000_000L;
        Map<String, AutoTrackDiagnostics.ChannelStats> map = new LinkedHashMap<>();
        AutoTrackDiagnostics.ChannelStats fresh = new AutoTrackDiagnostics.ChannelStats();
        fresh.pkg = "fresh";
        fresh.lastActiveMs = now - 1000L;
        AutoTrackDiagnostics.ChannelStats stale = new AutoTrackDiagnostics.ChannelStats();
        stale.pkg = "stale";
        stale.lastActiveMs = now - AutoTrackDiagnostics.INACTIVE_TTL_MS - 1L;
        AutoTrackDiagnostics.ChannelStats legacy = new AutoTrackDiagnostics.ChannelStats();
        legacy.pkg = "legacy";
        legacy.lastActiveMs = 0L;
        map.put("fresh", fresh);
        map.put("stale", stale);
        map.put("legacy", legacy);

        AutoTrackDiagnostics.pruneInactive(map, now);
        assertTrue(map.containsKey("fresh"));
        assertTrue(map.containsKey("legacy"));
        assertFalse(map.containsKey("stale"));
    }

    @Test
    public void channelJson_roundTripKeepsAllCountersAndRejectReasons() {
        AutoTrackDiagnostics.ChannelStats c = new AutoTrackDiagnostics.ChannelStats();
        c.pkg = "com.tencent.mm";
        c.scans = 7;
        c.parseSuccess = 5;
        c.parseFail = 2;
        c.fallbackTriggered = 1;
        c.fallbackSuccess = 1;
        c.fallbackSkipped = 3;
        c.ocrTriggered = 2;
        c.ocrSuccess = 1;
        c.ocrFail = 1;
        c.overlayApplied = 1;
        c.overlayFilteredLines = 4;
        c.overlayDiffMore = 2;
        c.overlayDiffLess = 1;
        c.confirmPopup = 3;
        c.autoPosted = 1;
        c.lastActiveMs = 1700000000123L;
        c.addReject("SKIPPED", "同页抑制");
        c.addReject("DUPLICATE", "重复账单，已跳过");

        JSONObject json = AutoTrackDiagnostics.channelToJson(c);
        AutoTrackDiagnostics.ChannelStats back =
                AutoTrackDiagnostics.channelFromJson("com.tencent.mm", json);

        assertEquals(c.pkg, back.pkg);
        assertEquals(c.scans, back.scans);
        assertEquals(c.parseSuccess, back.parseSuccess);
        assertEquals(c.parseFail, back.parseFail);
        assertEquals(c.fallbackTriggered, back.fallbackTriggered);
        assertEquals(c.fallbackSuccess, back.fallbackSuccess);
        assertEquals(c.fallbackSkipped, back.fallbackSkipped);
        assertEquals(c.ocrTriggered, back.ocrTriggered);
        assertEquals(c.ocrSuccess, back.ocrSuccess);
        assertEquals(c.ocrFail, back.ocrFail);
        assertEquals(c.overlayApplied, back.overlayApplied);
        assertEquals(c.overlayFilteredLines, back.overlayFilteredLines);
        assertEquals(c.overlayDiffMore, back.overlayDiffMore);
        assertEquals(c.overlayDiffLess, back.overlayDiffLess);
        assertEquals(c.confirmPopup, back.confirmPopup);
        assertEquals(c.autoPosted, back.autoPosted);
        assertEquals(c.lastActiveMs, back.lastActiveMs);
        assertEquals(c.rejectCount, back.rejectCount);
        assertEquals(c.rejectReasons, back.rejectReasons);
    }

    @Test
    public void formatSummary_showsSkippedFallbackInsteadOfSilentFailure() {
        AutoTrackDiagnostics.ChannelStats c = new AutoTrackDiagnostics.ChannelStats();
        c.pkg = "cmb.pb";
        c.scans = 2;
        c.parseFail = 1;
        c.fallbackSkipped = 1;

        AutoTrackDiagnostics.LastScan last = new AutoTrackDiagnostics.LastScan();
        last.timeMs = 1700000000000L;
        last.pkg = "cmb.pb";
        last.parseOk = 0;
        last.fallbackSkipped = true;

        String summary = AutoTrackDiagnostics.formatSummary(true, true,
                new AutoTrackDiagnostics.Snapshot(last, Collections.singletonList(c)),
                1700000000000L);
        assertTrue(summary.contains("valueLines 回退=跳过(无有效增量行)"));
        assertTrue(summary.contains("回退跳过 1"));

        AutoTrackDiagnostics.LastScan back =
                AutoTrackDiagnostics.lastScanFromJson(AutoTrackDiagnostics.lastScanToJson(last).toString());
        assertTrue("LastScan.fallbackSkipped 应能 JSON 往返", back.fallbackSkipped);
    }

    @Test
    public void jsonParsers_tolerateCorruptOrEmptyInput() {
        AutoTrackDiagnostics.LastScan last = AutoTrackDiagnostics.lastScanFromJson("{bad json");
        assertEquals(0L, last.timeMs);
        assertEquals(-1, last.parseOk);
        AutoTrackDiagnostics.RateStats rate = AutoTrackDiagnostics.rateFromJson(null);
        assertEquals(0, rate.eventsPerMinute);
        assertEquals(0L, rate.windowEndMs);
        AutoTrackDiagnostics.ChannelStats c =
                AutoTrackDiagnostics.channelFromJson("pkg", null);
        assertEquals("pkg", c.pkg);
        assertEquals(0, c.scans);
    }
}
