package com.example.budgetapp.util.autotrack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * In-memory FIFO for live transaction confirmation prompts.
 *
 * <p>Pending items intentionally remain process-local: confirmation drafts can contain raw
 * notification/SMS/page text and are not persisted as a background inbox. A bounded queue
 * prevents a noisy accessibility event stream from growing memory without limit.</p>
 */
public final class AutoTrackConfirmQueue {
    public static final int DEFAULT_MAX_ITEMS = 100;

    public enum EnqueueResult {
        ENQUEUED,
        DUPLICATE,
        FULL,
        INVALID
    }

    public static final class Entry {
        public final String key;
        public final AutoTrackConfirmItem item;

        private Entry(String key, AutoTrackConfirmItem item) {
            this.key = key;
            this.item = item;
        }
    }

    private final int maxItems;
    private final LinkedHashMap<String, AutoTrackConfirmItem> pending =
            new LinkedHashMap<>();

    public AutoTrackConfirmQueue() {
        this(DEFAULT_MAX_ITEMS);
    }

    public AutoTrackConfirmQueue(int maxItems) {
        if (maxItems <= 0) {
            throw new IllegalArgumentException("maxItems must be greater than zero");
        }
        this.maxItems = maxItems;
    }

    public synchronized EnqueueResult enqueue(String key, AutoTrackConfirmItem item) {
        String normalizedKey = key == null ? "" : key.trim();
        if (normalizedKey.isEmpty() || item == null) return EnqueueResult.INVALID;
        if (pending.containsKey(normalizedKey)) return EnqueueResult.DUPLICATE;
        if (pending.size() >= maxItems) return EnqueueResult.FULL;
        pending.put(normalizedKey, item);
        return EnqueueResult.ENQUEUED;
    }

    /** Removes and returns the oldest pending item, or null when the queue is empty. */
    public synchronized Entry poll() {
        if (pending.isEmpty()) return null;
        Map.Entry<String, AutoTrackConfirmItem> first =
                pending.entrySet().iterator().next();
        Entry out = new Entry(first.getKey(), first.getValue());
        pending.remove(first.getKey());
        return out;
    }

    public synchronized boolean contains(String key) {
        return key != null && pending.containsKey(key.trim());
    }

    public synchronized int size() {
        return pending.size();
    }

    public synchronized boolean isEmpty() {
        return pending.isEmpty();
    }

    public synchronized void clear() {
        pending.clear();
    }
}
