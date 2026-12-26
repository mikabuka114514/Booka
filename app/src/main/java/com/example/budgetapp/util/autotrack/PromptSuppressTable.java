package com.example.budgetapp.util.autotrack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 有界 LRU 分级 TTL 弹窗抑制表（纯 Java，时钟由调用方注入，可纯 JVM 单测）。
 *
 * <p>替代原先单槽 {@code lastPromptSignature}：连续展示 A → B 后，A 的抑制记录不会被 B 顶掉；
 * 每条记录携带各自的 TTL（强身份 10 分钟、弱身份 10 秒），过期即自动清理，容量有硬上限。</p>
 */
public final class PromptSuppressTable {

    private static final class SuppressEntry {
        final long recordedAtElapsedMs;
        final long ttlMs;

        SuppressEntry(long recordedAtElapsedMs, long ttlMs) {
            this.recordedAtElapsedMs = recordedAtElapsedMs;
            this.ttlMs = ttlMs;
        }
    }

    private final int maxEntries;
    private final LinkedHashMap<String, SuppressEntry> entries;

    public PromptSuppressTable(int maxEntries) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be > 0");
        }
        this.maxEntries = maxEntries;
        this.entries = new LinkedHashMap<String, SuppressEntry>(maxEntries + 1, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, SuppressEntry> eldest) {
                return size() > PromptSuppressTable.this.maxEntries;
            }
        };
    }

    /**
     * 判断给定业务键当前是否处于展示后抑制窗口内。
     *
     * @param key              稳定业务键
     * @param nowElapsedMs     当前单调时钟（如 {@code SystemClock.elapsedRealtime()}）
     */
    public synchronized boolean isSuppressed(String key, long nowElapsedMs) {
        if (key == null || key.isEmpty()) return false;
        SuppressEntry e = entries.get(key);
        if (e == null) return false;
        long dt = nowElapsedMs - e.recordedAtElapsedMs;
        // 单调时钟正常不会回拨；异常回拨时放行以避免永久抑制导致漏单。
        if (dt < 0L || dt >= e.ttlMs) {
            entries.remove(key);
            return false;
        }
        return true;
    }

    /** 记录一次弹窗展示（展示即登记，用户取消后防原页立即重弹）。 */
    public synchronized void remember(String key, long nowElapsedMs, long ttlMs) {
        if (key == null || key.isEmpty()) return;
        if (ttlMs <= 0L) {
            entries.remove(key);
            return;
        }
        entries.put(key, new SuppressEntry(nowElapsedMs, ttlMs));
    }

    public synchronized void remove(String key) {
        if (key != null) entries.remove(key);
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        return entries.size();
    }
}
