package com.example.budgetapp.ai;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一管理 AI 思考过程的两个独立开关与内存级推理记录（不落库）。
 */
public final class AiThinkingStore {
    private static final String PREFS_NAME = "ai_thinking_prefs";
    private static final String KEY_ALLOW_THINKING = "allow_model_thinking";
    private static final String KEY_SHOW_THINKING = "show_thinking_process";
    private static final int MAX_RECORDS = 40;

    private static final Pattern THINK_TAG_PATTERN =
            Pattern.compile("<think>([\\s\\S]*?)</think>", Pattern.CASE_INSENSITIVE);

    private static volatile boolean allowModelThinking = false;
    private static volatile boolean showThinkingProcess = true;

    private static final Map<String, Record> latestByScope = new ConcurrentHashMap<>();
    private static final Deque<Record> recentRecords = new ArrayDeque<>();

    public static final class Record {
        public final String scope;
        public final String model;
        public final long durationMs;
        public final long timestamp;
        public final String thinking;

        public Record(String scope, String model, long durationMs, long timestamp, String thinking) {
            this.scope = scope;
            this.model = model;
            this.durationMs = durationMs;
            this.timestamp = timestamp;
            this.thinking = thinking;
        }
    }

    public static final class SplitResult {
        public final String content;
        public final String thinking;

        public SplitResult(String content, String thinking) {
            this.content = content;
            this.thinking = thinking;
        }
    }

    private AiThinkingStore() {}

    public static void init(Context context) {
        if (context == null) return;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        allowModelThinking = prefs.getBoolean(KEY_ALLOW_THINKING, false);
        showThinkingProcess = prefs.getBoolean(KEY_SHOW_THINKING, true);
    }

    public static boolean isAllowModelThinking() {
        return allowModelThinking;
    }

    public static boolean isAllowModelThinking(Context context) {
        init(context);
        return allowModelThinking;
    }

    public static void setAllowModelThinking(Context context, boolean enabled) {
        allowModelThinking = enabled;
        if (context != null) {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_ALLOW_THINKING, enabled)
                    .apply();
        }
    }

    public static boolean isShowThinkingProcess() {
        return showThinkingProcess;
    }

    public static boolean isShowThinkingProcess(Context context) {
        init(context);
        return showThinkingProcess;
    }

    public static void setShowThinkingProcess(Context context, boolean enabled) {
        showThinkingProcess = enabled;
        if (context != null) {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_SHOW_THINKING, enabled)
                    .apply();
        }
    }

    /**
     * 将模型返回的 content 与 reasoning_content 拆分为干净正文和思考文本。
     */
    public static SplitResult splitContentAndThinking(String rawContent, String reasoningContent) {
        String content = rawContent == null ? "" : rawContent;
        StringBuilder thinking = new StringBuilder();
        if (reasoningContent != null && !reasoningContent.trim().isEmpty()) {
            thinking.append(reasoningContent.trim());
        }
        Matcher matcher = THINK_TAG_PATTERN.matcher(content);
        StringBuffer cleaned = new StringBuffer();
        while (matcher.find()) {
            String block = matcher.group(1);
            if (block != null && !block.trim().isEmpty()) {
                if (thinking.length() > 0) thinking.append("\n\n");
                thinking.append(block.trim());
            }
            matcher.appendReplacement(cleaned, "");
        }
        matcher.appendTail(cleaned);
        return new SplitResult(cleaned.toString().trim(), thinking.toString().trim());
    }

    public static void record(String scope, String model, long durationMs, String thinking) {
        if (thinking == null || thinking.trim().isEmpty()) return;
        String key = (scope == null || scope.trim().isEmpty()) ? "default" : scope.trim();
        Record rec = new Record(key, model == null ? "" : model, durationMs, System.currentTimeMillis(), thinking.trim());
        latestByScope.put(key, rec);
        synchronized (recentRecords) {
            recentRecords.addFirst(rec);
            while (recentRecords.size() > MAX_RECORDS) {
                recentRecords.removeLast();
            }
        }
    }

    public static Record getLatest(String scope) {
        if (scope == null || scope.trim().isEmpty()) {
            synchronized (recentRecords) {
                return recentRecords.peekFirst();
            }
        }
        return latestByScope.get(scope.trim());
    }

    public static List<Record> getRecent(String scope) {
        List<Record> out = new ArrayList<>();
        synchronized (recentRecords) {
            for (Record r : recentRecords) {
                if (scope == null || scope.trim().isEmpty() || scope.trim().equals(r.scope)) {
                    out.add(r);
                }
            }
        }
        return out;
    }

    public static void clearScope(String scope) {
        if (scope == null || scope.trim().isEmpty()) return;
        latestByScope.remove(scope.trim());
    }
}
