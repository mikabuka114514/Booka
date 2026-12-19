package com.example.budgetapp.metrics;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 自动记账线上度量：把每次“建议 → 最终提交”的采纳结果做本地、去隐私的统计。
 *
 * <p>设计约束（与建议方案一致）：
 * <ul>
 *   <li>只存分类采纳相关字段，不存备注/金额/商户/图片，隐私友好；</li>
 *   <li>环形缓冲上限 {@link #MAX_EVENTS}，用 Gson 序列化为紧凑字符串，避免无限增长；</li>
 *   <li>所有读写失败静默，绝不影响记账主流程；</li>
 *   <li>聚合口径采用纯 Java 实现，可被 JVM 单测覆盖。</li>
 * </ul>
 */
public final class AutoTrackAccuracyMetrics {
    private static final String TAG = "AccuracyMetrics";
    private static final String PREFS = "autotrack_accuracy_prefs";
    private static final String KEY_EVENTS = "events_v1";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_UNREVIEWED_AUTO_POSTS = "unreviewed_auto_posts";
    private static final String KEY_LEARN_MERCHANT = "learn_choice_merchant";
    private static final String KEY_LEARN_BRAND = "learn_choice_brand";
    private static final String KEY_LEARN_NONE = "learn_choice_none";
    private static final int MAX_EVENTS = 500;
    private static final Object LOCK = new Object();

    private AutoTrackAccuracyMetrics() {}

    /** Count only; this is deliberately excluded from labeled accuracy/adoption samples. */
    public static void recordUnreviewedAutoPost(Context context) {
        incrementCounter(context, KEY_UNREVIEWED_AUTO_POSTS);
    }

    /** Records the user's selected learning scope without storing merchant/category values. */
    public static void recordLearningChoice(Context context, LearningChoice choice) {
        if (choice == null) return;
        String key;
        switch (choice) {
            case MERCHANT:
                key = KEY_LEARN_MERCHANT;
                break;
            case BRAND:
                key = KEY_LEARN_BRAND;
                break;
            case NONE:
            default:
                key = KEY_LEARN_NONE;
                break;
        }
        incrementCounter(context, key);
    }

    public static long unreviewedAutoPostCount(Context context) {
        return readCounter(context, KEY_UNREVIEWED_AUTO_POSTS);
    }

    public static LearningChoiceCounts learningChoiceCounts(Context context) {
        return new LearningChoiceCounts(
                readCounter(context, KEY_LEARN_MERCHANT),
                readCounter(context, KEY_LEARN_BRAND),
                readCounter(context, KEY_LEARN_NONE)
        );
    }

    private static void incrementCounter(Context context, String key) {
        if (context == null) return;
        try {
            if (!isEnabled(context)) return;
            synchronized (LOCK) {
                SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                prefs.edit().putLong(key, prefs.getLong(key, 0L) + 1L).apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "counter update failed (ignored)", t);
        }
    }

    private static long readCounter(Context context, String key) {
        if (context == null) return 0L;
        try {
            synchronized (LOCK) {
                return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key, 0L);
            }
        } catch (Throwable t) {
            return 0L;
        }
    }

    public enum LearningChoice {
        MERCHANT,
        BRAND,
        NONE
    }

    public static final class LearningChoiceCounts {
        public final long merchant;
        public final long brand;
        public final long none;

        private LearningChoiceCounts(long merchant, long brand, long none) {
            this.merchant = merchant;
            this.brand = brand;
            this.none = none;
        }
    }

    /** 度量默认开启；用户可在设置页关闭。 */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        try {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_ENABLED, true);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_ENABLED, enabled).apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * 记录一条采纳事件。该方法保证不抛异常、不阻塞记账。
     */
    public static void record(Context context, AccuracyEvent event) {
        if (context == null || event == null) return;
        try {
            if (!isEnabled(context)) return;
            synchronized (LOCK) {
                SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                List<StoredEvent> events = loadEvents(prefs);
                events.add(new StoredEvent(event));
                while (events.size() > MAX_EVENTS) events.remove(0);
                prefs.edit().putString(KEY_EVENTS, serialize(events)).apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "record failed (ignored)", t);
        }
    }

    /** 返回当前聚合快照（只读，不做写操作）。 */
    public static AccuracyStats snapshot(Context context) {
        AccuracyStats stats = new AccuracyStats();
        if (context == null) return stats;
        try {
            synchronized (LOCK) {
                SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                List<StoredEvent> events = loadEvents(prefs);
                AccuracyStats out = new AccuracyStats();
                for (StoredEvent e : events) {
                    if (e != null) out.add(e.toEvent());
                }
                return out;
            }
        } catch (Throwable t) {
            Log.w(TAG, "snapshot failed (ignored)", t);
            return stats;
        }
    }

    /** 清空全部度量数据（设置页“清除本地度量”用）。 */
    public static void clear(Context context) {
        if (context == null) return;
        try {
            synchronized (LOCK) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .remove(KEY_EVENTS)
                        .remove(KEY_UNREVIEWED_AUTO_POSTS)
                        .remove(KEY_LEARN_MERCHANT)
                        .remove(KEY_LEARN_BRAND)
                        .remove(KEY_LEARN_NONE)
                        .apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "clear failed (ignored)", t);
        }
    }

    public static int storedEventCount(Context context) {
        if (context == null) return 0;
        try {
            synchronized (LOCK) {
                return loadEvents(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)).size();
            }
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 生成审计用可读报告（含目标对照），可供设置页展示或导出。 */
    public static String buildAuditReport(Context context) {
        AccuracyStats s = snapshot(context);
        StringBuilder sb = new StringBuilder();
        sb.append("AI 记账质量度量（仅本机保存）\n");
        sb.append(s.toReadableString());
        sb.append("\n\n目标对照：\n");
        sb.append("· 端到端采纳率 目标 ≥90%：").append(percentVerdict(s.endToEndRate(), 0.90)).append("\n");
        sb.append("· 一级分类采纳率 目标 ≥95%：").append(percentVerdict(s.parentRate(), 0.95)).append("\n");
        sb.append("· 二级分类采纳率 目标 ≥85%：").append(percentVerdict(s.subRate(), 0.85)).append("\n");
        sb.append("· 纠错率 目标 <10%：").append(s.withSuggestion == 0 ? "暂无样本"
                : (s.correctionRate() < 0.10 ? "达标" : "未达标")).append("\n");
        sb.append("· 历史记忆建议纠错率：").append(s.historyMemoryWithSuggestion == 0
                ? "暂无人工确认样本"
                : String.format(Locale.CHINA, "%.1f%%（%d 条）",
                        s.historyMemoryCorrectionRate() * 100, s.historyMemoryWithSuggestion)).append("\n");
        LearningChoiceCounts choices = learningChoiceCounts(context);
        sb.append("\n未人工核验的自动入账：").append(unreviewedAutoPostCount(context))
                .append(" 条（仅计数，不纳入准确率）\n");
        sb.append("学习范围选择：商户 ").append(choices.merchant)
                .append(" 次，品牌 ").append(choices.brand)
                .append(" 次，仅本次 ").append(choices.none).append(" 次\n");
        if (s.withSuggestion == 0) {
            sb.append("\n注：暂无有建议样本，采纳率不具统计意义；度量详情不会上传。静默自动入账没有人工标签，不能据此推算其正确率。");
        }
        return sb.toString();
    }

    private static String percentVerdict(double rate, double target) {
        return String.format(Locale.CHINA, "%.1f%%（%s）", rate * 100,
                rate >= target ? "达标" : "未达标");
    }

    // ==================== 序列化（紧凑文本，字段：src|sc|ss|fc|fs|m） ====================

    private static final class StoredEvent {
        String src = "";
        String sc = "";
        String ss = "";
        String fc = "";
        String fs = "";
        boolean m;

        StoredEvent() {}

        StoredEvent(AccuracyEvent e) {
            this.src = safe(e.source);
            this.sc = safe(e.suggestedCategory);
            this.ss = safe(e.suggestedSubCategory);
            this.fc = safe(e.finalCategory);
            this.fs = safe(e.finalSubCategory);
            this.m = e.modelAssisted;
        }

        AccuracyEvent toEvent() {
            return AccuracyEvent.builder()
                    .source(src).suggestedCategory(sc).suggestedSubCategory(ss)
                    .finalCategory(fc).finalSubCategory(fs).modelAssisted(m)
                    .build();
        }

        String serialize() {
            return MetricCodec.encode(src) + "|" + MetricCodec.encode(sc) + "|"
                    + MetricCodec.encode(ss) + "|" + MetricCodec.encode(fc) + "|"
                    + MetricCodec.encode(fs) + "|" + (m ? '1' : '0');
        }

        static StoredEvent deserialize(String line) {
            String[] p = MetricCodec.splitFields(line);
            if (p.length < 6) return null;
            StoredEvent e = new StoredEvent();
            e.src = MetricCodec.decode(p[0]);
            e.sc = MetricCodec.decode(p[1]);
            e.ss = MetricCodec.decode(p[2]);
            e.fc = MetricCodec.decode(p[3]);
            e.fs = MetricCodec.decode(p[4]);
            e.m = "1".equals(p[5]);
            return e;
        }
    }

    private static List<StoredEvent> loadEvents(SharedPreferences prefs) {
        List<StoredEvent> list = new ArrayList<>();
        String raw;
        try {
            raw = prefs.getString(KEY_EVENTS, "");
        } catch (Throwable t) {
            return list;
        }
        if (TextUtils.isEmpty(raw)) return list;
        // 每条事件一行；字段内不存在换行（enc 已转义）。
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            StoredEvent e = StoredEvent.deserialize(line);
            if (e != null) list.add(e);
        }
        return list;
    }

    private static String serialize(List<StoredEvent> events) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < events.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(events.get(i).serialize());
        }
        return sb.toString();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
