package com.example.budgetapp.metrics;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 自动记账诊断统计（仅本机 SharedPreferences，不上传、不记录金额/商户/页面原文）。
 *
 * <p>按应用包名汇总：扫描次数、解析成功/失败、valueLines 回退次数与成功次数、
 * OCR 触发/成功/失败、遮挡过滤生效次数与剔除行数、确认弹窗/自动入账/拒绝原因；
 * 同时保留「最近一次扫描」快照，供设置页诊断面板展示与一键复制脱敏摘要。</p>
 */
public final class AutoTrackDiagnostics {

    private static final String PREFS = "autotrack_diagnostics";
    private static final String KEY_CHANNELS = "channels_json";
    private static final String KEY_LAST_SCAN = "last_scan_json";
    private static final int MAX_CHANNELS = 30;
    private static final int MAX_REJECT_KEYS_PER_CHANNEL = 12;
    private static final int MAX_REASON_LEN = 40;
    private static final Object LOCK = new Object();

    private AutoTrackDiagnostics() {
    }

    // ==================== 纯数据模型（可 JVM 单测） ====================

    public static final class ChannelStats {
        public String pkg = "";
        public int scans;
        public int parseSuccess;
        public int parseFail;
        public int fallbackTriggered;
        public int fallbackSuccess;
        public int ocrTriggered;
        public int ocrSuccess;
        public int ocrFail;
        public int overlayApplied;
        public int overlayFilteredLines;
        public int confirmPopup;
        public int autoPosted;
        public int rejectCount;
        public final Map<String, Integer> rejectReasons = new LinkedHashMap<>();

        public void addReject(String action, String reason) {
            rejectCount++;
            String key = (action == null || action.isEmpty() ? "REJECT" : action.trim())
                    + "|" + sanitizeReason(reason);
            if (rejectReasons.containsKey(key) || rejectReasons.size() < MAX_REJECT_KEYS_PER_CHANNEL) {
                rejectReasons.put(key, rejectReasons.containsKey(key) ? rejectReasons.get(key) + 1 : 1);
            }
        }
    }

    public static final class LastScan {
        public long timeMs;
        public String pkg = "";
        public int rootChars;
        public int lineCount;
        /** -1=未解析 0=解析失败 1=解析成功 */
        public int parseOk = -1;
        public boolean fallbackTriggered;
        public boolean fallbackSuccess;
        public boolean ocrTriggered;
        public boolean overlayApplied;
        public int overlayFilteredLines;
        public String rejectReason = "";
    }

    public static final class Snapshot {
        public final LastScan lastScan;
        public final List<ChannelStats> channels;

        public Snapshot(LastScan lastScan, List<ChannelStats> channels) {
            this.lastScan = lastScan == null ? new LastScan() : lastScan;
            this.channels = channels == null ? Collections.emptyList() : channels;
        }
    }

    /** 原因脱敏：数字替换为 #，压缩空白并截断，避免把金额/单号/商户写进统计键。 */
    public static String sanitizeReason(String reason) {
        if (reason == null) return "未说明";
        String s = reason.trim();
        if (s.isEmpty()) return "未说明";
        s = s.replaceAll("\\d+(?:\\.\\d+)?", "#");
        s = s.replaceAll("\\s+", " ");
        if (s.length() > MAX_REASON_LEN) s = s.substring(0, MAX_REASON_LEN);
        return s;
    }

    // ==================== 记录入口 ====================

    public static void beginScan(Context ctx, String pkg, int rootChars, int lineCount) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        try {
            synchronized (LOCK) {
                SharedPreferences sp = prefs(ctx);
                JSONObject channels = loadChannels(sp);
                ChannelStats c = getOrCreate(channels, pkg);
                c.scans++;
                channels.put(pkg, channelToJson(c));
                sp.edit().putString(KEY_CHANNELS, channels.toString()).apply();

                LastScan last = new LastScan();
                last.timeMs = System.currentTimeMillis();
                last.pkg = pkg;
                last.rootChars = Math.max(0, rootChars);
                last.lineCount = Math.max(0, lineCount);
                sp.edit().putString(KEY_LAST_SCAN, lastScanToJson(last).toString()).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void recordParseResult(Context ctx, String pkg, boolean success) {
        update(ctx, pkg, (c, last, samePkg) -> {
            if (success) c.parseSuccess++;
            else c.parseFail++;
            if (samePkg) last.parseOk = success ? 1 : 0;
        });
    }

    public static void recordValueLinesFallback(Context ctx, String pkg, boolean success) {
        update(ctx, pkg, (c, last, samePkg) -> {
            c.fallbackTriggered++;
            if (success) c.fallbackSuccess++;
            if (samePkg) {
                last.fallbackTriggered = true;
                last.fallbackSuccess = success;
            }
        });
    }

    public static void recordOcrTriggered(Context ctx, String pkg) {
        update(ctx, pkg, (c, last, samePkg) -> {
            c.ocrTriggered++;
            if (samePkg) last.ocrTriggered = true;
        });
    }

    public static void recordOcrResult(Context ctx, String pkg, boolean success) {
        update(ctx, pkg, (c, last, samePkg) -> {
            if (success) c.ocrSuccess++;
            else c.ocrFail++;
        });
    }

    public static void recordOcrOverlay(Context ctx, String pkg, boolean applied, int filteredLines) {
        update(ctx, pkg, (c, last, samePkg) -> {
            if (applied) {
                c.overlayApplied++;
                if (filteredLines > 0) c.overlayFilteredLines += filteredLines;
            }
            if (samePkg) {
                last.overlayApplied = applied;
                last.overlayFilteredLines = applied ? Math.max(0, filteredLines) : 0;
            }
        });
    }

    public static void recordOutcome(Context ctx, String pkg, String action, String reason) {
        update(ctx, pkg, (c, last, samePkg) -> {
            String act = action == null ? "" : action.trim();
            if ("CONFIRM_POPUP".equals(act)) {
                c.confirmPopup++;
                return;
            }
            if ("AUTO_POSTED".equals(act)) {
                c.autoPosted++;
                return;
            }
            c.addReject(act, reason);
            if (samePkg) last.rejectReason = (act.isEmpty() ? "REJECT" : act) + "：" + sanitizeReason(reason);
        });
    }

    private interface Mutation {
        void apply(ChannelStats stats, LastScan last, boolean samePkg);
    }

    private static void update(Context ctx, String pkg, Mutation mutation) {
        if (ctx == null || pkg == null || pkg.isEmpty() || mutation == null) return;
        try {
            synchronized (LOCK) {
                SharedPreferences sp = prefs(ctx);
                JSONObject channels = loadChannels(sp);
                ChannelStats c = getOrCreate(channels, pkg);
                LastScan last = loadLastScan(sp);
                boolean samePkg = pkg.equals(last.pkg);
                mutation.apply(c, last, samePkg);
                channels.put(pkg, channelToJson(c));
                SharedPreferences.Editor editor = sp.edit()
                        .putString(KEY_CHANNELS, channels.toString());
                if (samePkg) {
                    editor.putString(KEY_LAST_SCAN, lastScanToJson(last).toString());
                }
                editor.apply();
            }
        } catch (Throwable ignored) {
        }
    }

    // ==================== 读取 / 清空 ====================

    public static Snapshot snapshot(Context ctx) {
        if (ctx == null) return new Snapshot(new LastScan(), Collections.emptyList());
        try {
            synchronized (LOCK) {
                SharedPreferences sp = prefs(ctx);
                LastScan last = loadLastScan(sp);
                JSONObject channelsObj = loadChannels(sp);
                List<ChannelStats> list = new ArrayList<>();
                Iterator<String> it = channelsObj.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    JSONObject o = channelsObj.optJSONObject(key);
                    if (o != null) list.add(channelFromJson(key, o));
                }
                Collections.sort(list, new Comparator<ChannelStats>() {
                    @Override
                    public int compare(ChannelStats a, ChannelStats b) {
                        int byScan = Integer.compare(b.scans + b.ocrTriggered, a.scans + a.ocrTriggered);
                        return byScan != 0 ? byScan : a.pkg.compareTo(b.pkg);
                    }
                });
                return new Snapshot(last, list);
            }
        } catch (Throwable t) {
            return new Snapshot(new LastScan(), Collections.emptyList());
        }
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        try {
            synchronized (LOCK) {
                prefs(ctx).edit().remove(KEY_CHANNELS).remove(KEY_LAST_SCAN).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 自动记账无障碍服务是否在系统无障碍列表中启用。 */
    public static boolean isAutoTrackServiceEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            String enabled = Settings.Secure.getString(ctx.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null || enabled.isEmpty()) return false;
            String pkg = ctx.getPackageName();
            String full = "com.google.android.accessibility.selecttospeak.SelectToSpeakService";
            String a = pkg + "/" + full;
            String b = pkg + "/." + full;
            for (String part : enabled.split(":")) {
                String p = part == null ? "" : part.trim();
                if (p.equalsIgnoreCase(a) || p.equalsIgnoreCase(b)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // ==================== 脱敏摘要文本 ====================

    public static String formatSummary(boolean serviceRunning, boolean systemEnabled,
                                       Snapshot snapshot, long nowMs) {
        StringBuilder sb = new StringBuilder();
        sb.append("自动记账诊断摘要（仅本机统计，不含金额/商户/页面原文）\n");
        sb.append("生成时间：").append(formatTime(nowMs)).append("\n");
        sb.append("无障碍服务：").append(serviceRunning ? "运行中" : "未运行")
                .append("；系统无障碍开关：").append(systemEnabled ? "已启用" : "未启用").append("\n");
        LastScan last = snapshot == null ? null : snapshot.lastScan;
        if (last == null || last.timeMs <= 0L) {
            sb.append("最近扫描：暂无记录\n");
        } else {
            sb.append("最近扫描：").append(formatTime(last.timeMs))
                    .append(" · ").append(last.pkg)
                    .append(" · root 文本 ").append(last.rootChars).append(" 字符/")
                    .append(last.lineCount).append(" 行");
            sb.append(" · 解析=");
            if (last.parseOk == 1) sb.append("成功");
            else if (last.parseOk == 0) sb.append("失败");
            else sb.append("未解析");
            if (last.fallbackTriggered) {
                sb.append(" · valueLines 回退=").append(last.fallbackSuccess ? "成功" : "失败");
            }
            if (last.ocrTriggered) sb.append(" · OCR=已触发");
            if (last.overlayApplied) {
                sb.append(" · 遮挡过滤=生效(剔除 ").append(last.overlayFilteredLines).append(" 行)");
            }
            if (last.rejectReason != null && !last.rejectReason.isEmpty()) {
                sb.append(" · 最近拒绝=").append(last.rejectReason);
            }
            sb.append("\n");
        }
        List<ChannelStats> channels = snapshot == null ? Collections.emptyList() : snapshot.channels;
        if (channels.isEmpty()) {
            sb.append("按渠道统计：暂无数据\n");
            return sb.toString();
        }
        sb.append("按渠道统计：\n");
        for (ChannelStats c : channels) {
            if (c == null) continue;
            sb.append("- ").append(c.pkg)
                    .append("：扫描 ").append(c.scans)
                    .append("，解析 ").append(c.parseSuccess).append("/").append(c.parseFail)
                    .append("，valueLines 回退 ").append(c.fallbackTriggered)
                    .append("(成功 ").append(c.fallbackSuccess).append(")")
                    .append("，OCR 触发 ").append(c.ocrTriggered)
                    .append("(成功 ").append(c.ocrSuccess).append("/失败 ").append(c.ocrFail).append(")")
                    .append("，遮挡过滤 ").append(c.overlayApplied)
                    .append(" 次(剔除 ").append(c.overlayFilteredLines).append(" 行)")
                    .append("，确认弹窗 ").append(c.confirmPopup)
                    .append("，自动入账 ").append(c.autoPosted)
                    .append("，拒绝 ").append(c.rejectCount);
            if (!c.rejectReasons.isEmpty()) {
                sb.append("（");
                boolean first = true;
                for (Map.Entry<String, Integer> e : c.rejectReasons.entrySet()) {
                    if (!first) sb.append("；");
                    first = false;
                    sb.append(e.getKey()).append("×").append(e.getValue());
                }
                sb.append("）");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    public static String formatTime(long ms) {
        if (ms <= 0L) return "-";
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(ms));
        } catch (Throwable ignored) {
            return String.valueOf(ms);
        }
    }

    // ==================== 持久化（org.json） ====================

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONObject loadChannels(SharedPreferences sp) {
        try {
            String raw = sp.getString(KEY_CHANNELS, "");
            if (raw != null && !raw.isEmpty()) return new JSONObject(raw);
        } catch (Throwable ignored) {
        }
        return new JSONObject();
    }

    private static ChannelStats getOrCreate(JSONObject channels, String pkg) {
        try {
            JSONObject o = channels.optJSONObject(pkg);
            if (o == null) {
                if (channels.length() >= MAX_CHANNELS) {
                    // 超上限时淘汰首个键，避免无限增长
                    Iterator<String> it = channels.keys();
                    if (it.hasNext()) channels.remove(it.next());
                }
                o = new JSONObject();
                channels.put(pkg, o);
            }
            return channelFromJson(pkg, o);
        } catch (Throwable ignored) {
            return new ChannelStats();
        }
    }

    private static ChannelStats channelFromJson(String pkg, JSONObject o) {
        ChannelStats c = new ChannelStats();
        c.pkg = pkg;
        c.scans = o.optInt("scans", 0);
        c.parseSuccess = o.optInt("ps", 0);
        c.parseFail = o.optInt("pf", 0);
        c.fallbackTriggered = o.optInt("fbt", 0);
        c.fallbackSuccess = o.optInt("fbs", 0);
        c.ocrTriggered = o.optInt("ocrt", 0);
        c.ocrSuccess = o.optInt("ocrs", 0);
        c.ocrFail = o.optInt("ocrf", 0);
        c.overlayApplied = o.optInt("ova", 0);
        c.overlayFilteredLines = o.optInt("ovl", 0);
        c.confirmPopup = o.optInt("cp", 0);
        c.autoPosted = o.optInt("ap", 0);
        c.rejectCount = o.optInt("rc", 0);
        JSONObject rj = o.optJSONObject("rj");
        if (rj != null) {
            Iterator<String> it = rj.keys();
            while (it.hasNext()) {
                String k = it.next();
                c.rejectReasons.put(k, rj.optInt(k, 0));
            }
        }
        return c;
    }

    private static JSONObject channelToJson(ChannelStats c) {
        JSONObject o = new JSONObject();
        try {
            o.put("scans", c.scans);
            o.put("ps", c.parseSuccess);
            o.put("pf", c.parseFail);
            o.put("fbt", c.fallbackTriggered);
            o.put("fbs", c.fallbackSuccess);
            o.put("ocrt", c.ocrTriggered);
            o.put("ocrs", c.ocrSuccess);
            o.put("ocrf", c.ocrFail);
            o.put("ova", c.overlayApplied);
            o.put("ovl", c.overlayFilteredLines);
            o.put("cp", c.confirmPopup);
            o.put("ap", c.autoPosted);
            o.put("rc", c.rejectCount);
            JSONObject rj = new JSONObject();
            for (Map.Entry<String, Integer> e : c.rejectReasons.entrySet()) {
                rj.put(e.getKey(), e.getValue() == null ? 0 : e.getValue());
            }
            o.put("rj", rj);
        } catch (Throwable ignored) {
        }
        return o;
    }

    private static LastScan loadLastScan(SharedPreferences sp) {
        LastScan last = new LastScan();
        try {
            String raw = sp.getString(KEY_LAST_SCAN, "");
            if (raw == null || raw.isEmpty()) return last;
            JSONObject o = new JSONObject(raw);
            last.timeMs = o.optLong("t", 0L);
            last.pkg = o.optString("pkg", "");
            last.rootChars = o.optInt("rc", 0);
            last.lineCount = o.optInt("lc", 0);
            last.parseOk = o.optInt("po", -1);
            last.fallbackTriggered = o.optBoolean("fb", false);
            last.fallbackSuccess = o.optBoolean("fbs", false);
            last.ocrTriggered = o.optBoolean("ocrt", false);
            last.overlayApplied = o.optBoolean("ova", false);
            last.overlayFilteredLines = o.optInt("ovl", 0);
            last.rejectReason = o.optString("rj", "");
        } catch (Throwable ignored) {
        }
        return last;
    }

    private static JSONObject lastScanToJson(LastScan last) {
        JSONObject o = new JSONObject();
        try {
            o.put("t", last.timeMs);
            o.put("pkg", last.pkg == null ? "" : last.pkg);
            o.put("rc", last.rootChars);
            o.put("lc", last.lineCount);
            o.put("po", last.parseOk);
            o.put("fb", last.fallbackTriggered);
            o.put("fbs", last.fallbackSuccess);
            o.put("ocrt", last.ocrTriggered);
            o.put("ova", last.overlayApplied);
            o.put("ovl", last.overlayFilteredLines);
            o.put("rj", last.rejectReason == null ? "" : last.rejectReason);
        } catch (Throwable ignored) {
        }
        return o;
    }
}
