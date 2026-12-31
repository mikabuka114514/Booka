package com.example.budgetapp.metrics;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * 自动记账诊断统计（仅本机 SharedPreferences，不上传、不记录金额/商户/页面原文）。
 *
 * <p>按应用包名汇总：扫描次数、解析成功/失败、valueLines 回退次数与成功次数、
 * OCR 触发/成功/失败、遮挡过滤生效次数与剔除行数、确认弹窗/自动入账/拒绝原因；
 * 同时保留「最近一次扫描」快照与「最近一分钟事件/扫描频率」，供设置页诊断面板展示与一键复制脱敏摘要。</p>
 *
 * <p>性能：计数先聚合在内存，最多延迟 {@link #FLUSH_DELAY_MS} 合并落盘一次，
 * 避免高频页面每次扫描多次整包 JSON 序列化/写盘；进程被杀最多丢失最后 30s 计数。</p>
 */
public final class AutoTrackDiagnostics {

    private static final String PREFS = "autotrack_diagnostics";
    private static final String KEY_CHANNELS = "channels_json";
    private static final String KEY_LAST_SCAN = "last_scan_json";
    private static final String KEY_RATE = "rate_json";
    private static final String KEY_FIRST_MS = "first_ms";
    private static final String KEY_ENABLED = "enabled";
    private static final int MAX_CHANNELS = 30;
    private static final int MAX_REJECT_KEYS_PER_CHANNEL = 12;
    private static final int MAX_REASON_LEN = 40;
    private static final long FLUSH_DELAY_MS = 30_000L;
    /** 超过该时长未活跃的渠道在下次加载时自动清理，避免陈旧数据长期干扰判断。 */
    public static final long INACTIVE_TTL_MS = 14L * 24L * 60L * 60L * 1000L;
    /** 与 accessibility_service_config.xml 中 notificationTimeout 保持一致，仅用于摘要展示。 */
    public static final int NOTIFICATION_TIMEOUT_MS = 100;

    private static final Object LOCK = new Object();
    private static final ScheduledExecutorService FLUSHER =
            Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "autotrack-diag-flush");
                    t.setDaemon(true);
                    return t;
                }
            });

    private static Context sAppCtx;
    private static Map<String, ChannelStats> sChannels;
    private static LastScan sLastScan;
    private static RateStats sRate;
    private static long sFirstRecordMs;
    private static boolean sEnabled = true;
    private static boolean sLoaded;
    private static boolean sDirty;
    private static ScheduledFuture<?> sFlushFuture;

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
        /** 仅 text 行解析失败、但 rawLines 无有效增量行（仅图标噪声/为空）而跳过回退的次数。 */
        public int fallbackSkipped;
        public int ocrTriggered;
        public int ocrSuccess;
        public int ocrFail;
        public int overlayApplied;
        public int overlayFilteredLines;
        /** 重叠法比中心点法多剔除的行数（中心点保留但行框 50%+ 被遮挡）。 */
        public int overlayDiffMore;
        /** 中心点法比重叠法多剔除的行数（中心点落入遮挡但行框重叠不足 50%）。 */
        public int overlayDiffLess;
        public int confirmPopup;
        public int autoPosted;
        public int rejectCount;
        public long lastActiveMs;
        public final Map<String, Integer> rejectReasons = new LinkedHashMap<>();

        public void addReject(String action, String reason) {
            rejectCount++;
            String key = (action == null || action.isEmpty() ? "REJECT" : action.trim())
                    + "|" + sanitizeReason(reason);
            if (rejectReasons.containsKey(key) || rejectReasons.size() < MAX_REJECT_KEYS_PER_CHANNEL) {
                rejectReasons.put(key, rejectReasons.containsKey(key) ? rejectReasons.get(key) + 1 : 1);
            }
        }

        public ChannelStats copy() {
            ChannelStats c = new ChannelStats();
            c.pkg = pkg;
            c.scans = scans;
            c.parseSuccess = parseSuccess;
            c.parseFail = parseFail;
            c.fallbackTriggered = fallbackTriggered;
            c.fallbackSuccess = fallbackSuccess;
            c.fallbackSkipped = fallbackSkipped;
            c.ocrTriggered = ocrTriggered;
            c.ocrSuccess = ocrSuccess;
            c.ocrFail = ocrFail;
            c.overlayApplied = overlayApplied;
            c.overlayFilteredLines = overlayFilteredLines;
            c.overlayDiffMore = overlayDiffMore;
            c.overlayDiffLess = overlayDiffLess;
            c.confirmPopup = confirmPopup;
            c.autoPosted = autoPosted;
            c.rejectCount = rejectCount;
            c.lastActiveMs = lastActiveMs;
            c.rejectReasons.putAll(rejectReasons);
            return c;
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
        public boolean fallbackSkipped;
        public boolean ocrTriggered;
        public boolean overlayApplied;
        public int overlayFilteredLines;
        public String rejectReason = "";

        public LastScan copy() {
            LastScan l = new LastScan();
            l.timeMs = timeMs;
            l.pkg = pkg;
            l.rootChars = rootChars;
            l.lineCount = lineCount;
            l.parseOk = parseOk;
            l.fallbackTriggered = fallbackTriggered;
            l.fallbackSuccess = fallbackSuccess;
            l.fallbackSkipped = fallbackSkipped;
            l.ocrTriggered = ocrTriggered;
            l.overlayApplied = overlayApplied;
            l.overlayFilteredLines = overlayFilteredLines;
            l.rejectReason = rejectReason;
            return l;
        }
    }

    /** 最近一分钟的无障碍事件回调数与实际扫描次数（用于对比 notificationTimeout 配置）。 */
    public static final class RateStats {
        public int eventsPerMinute;
        public int scansPerMinute;
        public long windowEndMs;

        public RateStats copy() {
            RateStats r = new RateStats();
            r.eventsPerMinute = eventsPerMinute;
            r.scansPerMinute = scansPerMinute;
            r.windowEndMs = windowEndMs;
            return r;
        }
    }

    public static final class Snapshot {
        public final LastScan lastScan;
        public final List<ChannelStats> channels;
        public final RateStats rate;
        public final long firstRecordMs;

        public Snapshot(LastScan lastScan, List<ChannelStats> channels) {
            this(lastScan, channels, new RateStats(), 0L);
        }

        public Snapshot(LastScan lastScan, List<ChannelStats> channels,
                        RateStats rate, long firstRecordMs) {
            this.lastScan = lastScan == null ? new LastScan() : lastScan;
            this.channels = channels == null ? Collections.emptyList() : channels;
            this.rate = rate == null ? new RateStats() : rate;
            this.firstRecordMs = firstRecordMs;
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

    /** 纯逻辑：清理超过 {@link #INACTIVE_TTL_MS} 未活跃的渠道（lastActiveMs<=0 的旧数据保留）。 */
    public static void pruneInactive(Map<String, ChannelStats> channels, long nowMs) {
        if (channels == null || channels.isEmpty()) return;
        Iterator<Map.Entry<String, ChannelStats>> it = channels.entrySet().iterator();
        while (it.hasNext()) {
            ChannelStats c = it.next().getValue();
            if (c == null) {
                it.remove();
                continue;
            }
            if (c.lastActiveMs > 0L && nowMs - c.lastActiveMs > INACTIVE_TTL_MS) {
                it.remove();
            }
        }
    }

    // ==================== 开关 ====================

    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            return sEnabled;
        }
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            sEnabled = enabled;
            try {
                prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
            } catch (Throwable ignored) {
            }
        }
    }

    // ==================== 记录入口 ====================

    public static void beginScan(Context ctx, String pkg, int rootChars, int lineCount) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            c.scans++;
            LastScan last = new LastScan();
            last.timeMs = System.currentTimeMillis();
            last.pkg = p;
            last.rootChars = Math.max(0, rootChars);
            last.lineCount = Math.max(0, lineCount);
            sLastScan = last;
            markDirty();
        }
    }

    public static void recordParseResult(Context ctx, String pkg, boolean success) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            if (success) c.parseSuccess++;
            else c.parseFail++;
            if (p.equals(sLastScan.pkg)) sLastScan.parseOk = success ? 1 : 0;
            markDirty();
        }
    }

    public static void recordValueLinesFallback(Context ctx, String pkg, boolean success) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            c.fallbackTriggered++;
            if (success) c.fallbackSuccess++;
            if (p.equals(sLastScan.pkg)) {
                sLastScan.fallbackTriggered = true;
                sLastScan.fallbackSuccess = success;
            }
            markDirty();
        }
    }

    /** 仅 text 行解析失败、但 rawLines 无有效增量行而跳过回退时记录（用于发现静默失败链路）。 */
    public static void recordValueLinesFallbackSkipped(Context ctx, String pkg) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            c.fallbackSkipped++;
            if (p.equals(sLastScan.pkg)) {
                sLastScan.fallbackSkipped = true;
            }
            markDirty();
        }
    }

    public static void recordOcrTriggered(Context ctx, String pkg) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            c.ocrTriggered++;
            if (p.equals(sLastScan.pkg)) sLastScan.ocrTriggered = true;
            markDirty();
        }
    }

    public static void recordOcrResult(Context ctx, String pkg, boolean success) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            if (success) c.ocrSuccess++;
            else c.ocrFail++;
            markDirty();
        }
    }

    public static void recordOcrOverlay(Context ctx, String pkg, boolean applied, int filteredLines) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            if (applied) {
                c.overlayApplied++;
                if (filteredLines > 0) c.overlayFilteredLines += filteredLines;
            }
            if (p.equals(sLastScan.pkg)) {
                sLastScan.overlayApplied = applied;
                sLastScan.overlayFilteredLines = applied ? Math.max(0, filteredLines) : 0;
            }
            markDirty();
        }
    }

    /** 记录「中心点法」与「行框重叠 50% 法」的判定差异（当前仍以中心点法为准，先观测再切换）。 */
    public static void recordOverlayMethodDiff(Context ctx, String pkg, int overlapMore, int overlapLess) {
        if (ctx == null || (overlapMore <= 0 && overlapLess <= 0)) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            if (overlapMore > 0) c.overlayDiffMore += overlapMore;
            if (overlapLess > 0) c.overlayDiffLess += overlapLess;
            markDirty();
        }
    }

    public static void recordOutcome(Context ctx, String pkg, String action, String reason) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            String p = normalizePkg(pkg);
            ChannelStats c = getOrCreate(p);
            touch(c);
            String act = action == null ? "" : action.trim();
            if ("CONFIRM_POPUP".equals(act)) {
                c.confirmPopup++;
            } else if ("AUTO_POSTED".equals(act)) {
                c.autoPosted++;
            } else {
                c.addReject(act, reason);
                if (p.equals(sLastScan.pkg)) {
                    sLastScan.rejectReason = (act.isEmpty() ? "REJECT" : act) + "：" + sanitizeReason(reason);
                }
            }
            markDirty();
        }
    }

    public static void recordMinuteRate(Context ctx, int events, int scans) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            sRate = new RateStats();
            sRate.eventsPerMinute = Math.max(0, events);
            sRate.scansPerMinute = Math.max(0, scans);
            sRate.windowEndMs = System.currentTimeMillis();
            markDirty();
        }
    }

    // ==================== 读取 / 清空 / 落盘 ====================

    public static Snapshot snapshot(Context ctx) {
        if (ctx == null) return new Snapshot(new LastScan(), Collections.emptyList());
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) {
                return new Snapshot(new LastScan(), Collections.emptyList());
            }
            List<ChannelStats> list = new ArrayList<>();
            for (ChannelStats c : sChannels.values()) {
                if (c != null) list.add(c.copy());
            }
            Collections.sort(list, new Comparator<ChannelStats>() {
                @Override
                public int compare(ChannelStats a, ChannelStats b) {
                    int byScan = Integer.compare(b.scans + b.ocrTriggered, a.scans + a.ocrTriggered);
                    return byScan != 0 ? byScan : a.pkg.compareTo(b.pkg);
                }
            });
            return new Snapshot(sLastScan == null ? new LastScan() : sLastScan.copy(),
                    list, sRate == null ? new RateStats() : sRate.copy(), sFirstRecordMs);
        }
    }

    /** 立即把内存中的脏数据落盘（退出/清空前调用；平时由后台定时合并落盘）。 */
    public static void flushNow(Context ctx) {
        if (ctx == null) return;
        synchronized (LOCK) {
            if (!ensureLoaded(ctx)) return;
            cancelFlush();
            if (sDirty) {
                writeAll(ctx);
                sDirty = false;
            }
        }
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            cancelFlush();
            sChannels = new LinkedHashMap<>();
            sLastScan = new LastScan();
            sRate = new RateStats();
            sFirstRecordMs = 0L;
            sDirty = false;
            try {
                prefs(ctx).edit()
                        .remove(KEY_CHANNELS)
                        .remove(KEY_LAST_SCAN)
                        .remove(KEY_RATE)
                        .remove(KEY_FIRST_MS)
                        .apply();
            } catch (Throwable ignored) {
            }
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
        return formatSummary(serviceRunning, systemEnabled, snapshot, nowMs, null, 0);
    }

    public static String formatSummary(boolean serviceRunning, boolean systemEnabled,
                                       Snapshot snapshot, long nowMs,
                                       String appVersion, int sdkInt) {
        StringBuilder sb = new StringBuilder();
        sb.append("自动记账诊断摘要（仅本机统计，不含金额/商户/页面原文）\n");
        sb.append("生成时间：").append(formatTime(nowMs)).append("\n");
        if ((appVersion != null && !appVersion.isEmpty()) || sdkInt > 0) {
            sb.append("版本：").append(appVersion == null || appVersion.isEmpty() ? "-" : appVersion)
                    .append(" / Android API ").append(sdkInt)
                    .append(" / notificationTimeout=").append(NOTIFICATION_TIMEOUT_MS).append("ms\n");
        }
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
            } else if (last.fallbackSkipped) {
                sb.append(" · valueLines 回退=跳过(无有效增量行)");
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
        if (snapshot != null) {
            if (snapshot.firstRecordMs > 0L) {
                sb.append("统计起始：").append(formatTime(snapshot.firstRecordMs)).append("\n");
            }
            RateStats rate = snapshot.rate;
            if (rate != null && rate.windowEndMs > 0L) {
                sb.append("最近一分钟：事件 ").append(rate.eventsPerMinute)
                        .append(" / 扫描 ").append(rate.scansPerMinute)
                        .append("（截至 ").append(formatTime(rate.windowEndMs)).append("）\n");
            }
        }
        List<ChannelStats> channels = snapshot == null ? Collections.emptyList() : snapshot.channels;
        if (channels.isEmpty()) {
            sb.append("按渠道统计：暂无数据\n");
            return sb.toString();
        }
        sb.append("按渠道统计：\n");
        for (ChannelStats c : channels) {
            if (c == null) continue;
            int parseAttempts = c.parseSuccess + c.parseFail;
            sb.append("- ").append(c.pkg)
                    .append("：扫描 ").append(c.scans)
                    .append("，解析 ").append(c.parseSuccess).append("/").append(c.parseFail);
            if (parseAttempts > 0) {
                sb.append("（成功率 ").append(percent(c.parseSuccess, parseAttempts)).append("）");
            }
            sb.append("，valueLines 回退 ").append(c.fallbackTriggered)
                    .append("(成功 ").append(c.fallbackSuccess).append(")");
            if (c.fallbackSkipped > 0) {
                sb.append("，回退跳过 ").append(c.fallbackSkipped);
            }
            if (c.scans > 0) {
                sb.append("（触发率 ").append(percent(c.fallbackTriggered, c.scans)).append("）");
            }
            sb.append("，OCR 触发 ").append(c.ocrTriggered)
                    .append("(成功 ").append(c.ocrSuccess).append("/失败 ").append(c.ocrFail).append(")")
                    .append("，遮挡过滤 ").append(c.overlayApplied)
                    .append(" 次(剔除 ").append(c.overlayFilteredLines).append(" 行)");
            if (c.overlayDiffMore > 0 || c.overlayDiffLess > 0) {
                sb.append("，中心点/重叠法差异 多剔 ").append(c.overlayDiffMore)
                        .append("/少剔 ").append(c.overlayDiffLess);
            }
            sb.append("，确认弹窗 ").append(c.confirmPopup)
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

    private static String percent(int num, int den) {
        if (den <= 0) return "--";
        return String.format(Locale.CHINA, "%.0f%%", num * 100.0d / den);
    }

    public static String formatTime(long ms) {
        if (ms <= 0L) return "-";
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(ms));
        } catch (Throwable ignored) {
            return String.valueOf(ms);
        }
    }

    // ==================== 内部：加载 / 落盘 / 定时合并 ====================

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String normalizePkg(String pkg) {
        if (pkg == null) return "unknown";
        String p = pkg.trim();
        if (p.isEmpty()) return "unknown";
        return p.length() > 80 ? p.substring(0, 80) : p;
    }

    private static boolean ensureLoaded(Context ctx) {
        if (sLoaded) return sEnabled;
        sAppCtx = ctx.getApplicationContext();
        SharedPreferences sp = prefs(sAppCtx);
        try {
            sEnabled = sp.getBoolean(KEY_ENABLED, true);
            sFirstRecordMs = sp.getLong(KEY_FIRST_MS, 0L);
            sChannels = new LinkedHashMap<>();
            JSONObject co = parseJsonObject(sp.getString(KEY_CHANNELS, ""));
            if (co != null) {
                Iterator<String> it = co.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    JSONObject o = co.optJSONObject(key);
                    if (o != null) sChannels.put(key, channelFromJson(key, o));
                }
            }
            pruneInactive(sChannels, System.currentTimeMillis());
            sLastScan = lastScanFromJson(sp.getString(KEY_LAST_SCAN, ""));
            sRate = rateFromJson(sp.getString(KEY_RATE, ""));
        } catch (Throwable ignored) {
            if (sChannels == null) sChannels = new LinkedHashMap<>();
            if (sLastScan == null) sLastScan = new LastScan();
            if (sRate == null) sRate = new RateStats();
        }
        sLoaded = true;
        return sEnabled;
    }

    private static ChannelStats getOrCreate(String pkg) {
        if (sChannels == null) sChannels = new LinkedHashMap<>();
        ChannelStats c = sChannels.get(pkg);
        if (c == null) {
            if (sChannels.size() >= MAX_CHANNELS) {
                Iterator<String> it = sChannels.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            c = new ChannelStats();
            c.pkg = pkg;
            sChannels.put(pkg, c);
        }
        return c;
    }

    private static void touch(ChannelStats c) {
        long now = System.currentTimeMillis();
        if (c != null) c.lastActiveMs = now;
        if (sFirstRecordMs <= 0L) sFirstRecordMs = now;
    }

    private static void markDirty() {
        sDirty = true;
        if (sFlushFuture == null || sFlushFuture.isDone()) {
            try {
                sFlushFuture = FLUSHER.schedule(new Runnable() {
                    @Override
                    public void run() {
                        synchronized (LOCK) {
                            if (sDirty && sAppCtx != null) {
                                writeAll(sAppCtx);
                                sDirty = false;
                            }
                            sFlushFuture = null;
                        }
                    }
                }, FLUSH_DELAY_MS, TimeUnit.MILLISECONDS);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void cancelFlush() {
        if (sFlushFuture != null) {
            try {
                sFlushFuture.cancel(false);
            } catch (Throwable ignored) {
            }
            sFlushFuture = null;
        }
    }

    private static void writeAll(Context ctx) {
        try {
            JSONObject channels = new JSONObject();
            if (sChannels != null) {
                for (Map.Entry<String, ChannelStats> e : sChannels.entrySet()) {
                    if (e.getValue() == null) continue;
                    channels.put(e.getKey(), channelToJson(e.getValue()));
                }
            }
            prefs(ctx).edit()
                    .putString(KEY_CHANNELS, channels.toString())
                    .putString(KEY_LAST_SCAN, lastScanToJson(sLastScan).toString())
                    .putString(KEY_RATE, rateToJson(sRate).toString())
                    .putLong(KEY_FIRST_MS, sFirstRecordMs)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    // ==================== 编解码（包内可见，供 JVM 单测） ====================

    static JSONObject channelToJson(ChannelStats c) {
        JSONObject o = new JSONObject();
        try {
            if (c == null) return o;
            o.put("scans", c.scans);
            o.put("ps", c.parseSuccess);
            o.put("pf", c.parseFail);
            o.put("fbt", c.fallbackTriggered);
            o.put("fbs", c.fallbackSuccess);
            o.put("fbsk", c.fallbackSkipped);
            o.put("ocrt", c.ocrTriggered);
            o.put("ocrs", c.ocrSuccess);
            o.put("ocrf", c.ocrFail);
            o.put("ova", c.overlayApplied);
            o.put("ovl", c.overlayFilteredLines);
            o.put("odm", c.overlayDiffMore);
            o.put("odl", c.overlayDiffLess);
            o.put("cp", c.confirmPopup);
            o.put("ap", c.autoPosted);
            o.put("rc", c.rejectCount);
            o.put("la", c.lastActiveMs);
            JSONObject rj = new JSONObject();
            for (Map.Entry<String, Integer> e : c.rejectReasons.entrySet()) {
                rj.put(e.getKey(), e.getValue() == null ? 0 : e.getValue());
            }
            o.put("rj", rj);
        } catch (Throwable ignored) {
        }
        return o;
    }

    static ChannelStats channelFromJson(String pkg, JSONObject o) {
        ChannelStats c = new ChannelStats();
        c.pkg = pkg == null ? "" : pkg;
        if (o == null) return c;
        c.scans = o.optInt("scans", 0);
        c.parseSuccess = o.optInt("ps", 0);
        c.parseFail = o.optInt("pf", 0);
        c.fallbackTriggered = o.optInt("fbt", 0);
        c.fallbackSuccess = o.optInt("fbs", 0);
        c.fallbackSkipped = o.optInt("fbsk", 0);
        c.ocrTriggered = o.optInt("ocrt", 0);
        c.ocrSuccess = o.optInt("ocrs", 0);
        c.ocrFail = o.optInt("ocrf", 0);
        c.overlayApplied = o.optInt("ova", 0);
        c.overlayFilteredLines = o.optInt("ovl", 0);
        c.overlayDiffMore = o.optInt("odm", 0);
        c.overlayDiffLess = o.optInt("odl", 0);
        c.confirmPopup = o.optInt("cp", 0);
        c.autoPosted = o.optInt("ap", 0);
        c.rejectCount = o.optInt("rc", 0);
        c.lastActiveMs = o.optLong("la", 0L);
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

    static JSONObject lastScanToJson(LastScan last) {
        JSONObject o = new JSONObject();
        try {
            if (last == null) return o;
            o.put("t", last.timeMs);
            o.put("pkg", last.pkg == null ? "" : last.pkg);
            o.put("rc", last.rootChars);
            o.put("lc", last.lineCount);
            o.put("po", last.parseOk);
            o.put("fb", last.fallbackTriggered);
            o.put("fbs", last.fallbackSuccess);
            o.put("fbsk", last.fallbackSkipped);
            o.put("ocrt", last.ocrTriggered);
            o.put("ova", last.overlayApplied);
            o.put("ovl", last.overlayFilteredLines);
            o.put("rj", last.rejectReason == null ? "" : last.rejectReason);
        } catch (Throwable ignored) {
        }
        return o;
    }

    static LastScan lastScanFromJson(String raw) {
        LastScan last = new LastScan();
        try {
            JSONObject o = parseJsonObject(raw);
            if (o == null) return last;
            last.timeMs = o.optLong("t", 0L);
            last.pkg = o.optString("pkg", "");
            last.rootChars = o.optInt("rc", 0);
            last.lineCount = o.optInt("lc", 0);
            last.parseOk = o.optInt("po", -1);
            last.fallbackTriggered = o.optBoolean("fb", false);
            last.fallbackSuccess = o.optBoolean("fbs", false);
            last.fallbackSkipped = o.optBoolean("fbsk", false);
            last.ocrTriggered = o.optBoolean("ocrt", false);
            last.overlayApplied = o.optBoolean("ova", false);
            last.overlayFilteredLines = o.optInt("ovl", 0);
            last.rejectReason = o.optString("rj", "");
        } catch (Throwable ignored) {
        }
        return last;
    }

    static JSONObject rateToJson(RateStats r) {
        JSONObject o = new JSONObject();
        try {
            if (r == null) return o;
            o.put("e", r.eventsPerMinute);
            o.put("s", r.scansPerMinute);
            o.put("t", r.windowEndMs);
        } catch (Throwable ignored) {
        }
        return o;
    }

    static RateStats rateFromJson(String raw) {
        RateStats r = new RateStats();
        try {
            JSONObject o = parseJsonObject(raw);
            if (o == null) return r;
            r.eventsPerMinute = o.optInt("e", 0);
            r.scansPerMinute = o.optInt("s", 0);
            r.windowEndMs = o.optLong("t", 0L);
        } catch (Throwable ignored) {
        }
        return r;
    }

    private static JSONObject parseJsonObject(String raw) {
        try {
            if (raw != null && !raw.isEmpty()) return new JSONObject(raw);
        } catch (Throwable ignored) {
        }
        return null;
    }
}
