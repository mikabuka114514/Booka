package com.example.budgetapp.util.autotrack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * In-memory FIFO for live transaction confirmation prompts.
 *
 * <p>The in-memory FIFO drives prompt presentation. A separate Android Keystore-backed
 * recovery store persists only whitelisted transaction fields in encrypted form; raw
 * notification/SMS/page text and photo URIs are never persisted. The queue is bounded to
 * prevent noisy accessibility events from growing memory without limit.</p>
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
        public final long enqueuedAt;

        private Entry(String key, AutoTrackConfirmItem item, long enqueuedAt) {
            this.key = key;
            this.item = item;
            this.enqueuedAt = enqueuedAt;
        }

        public static Entry of(String key, AutoTrackConfirmItem item) {
            return of(key, item, System.currentTimeMillis());
        }

        public static Entry of(String key, AutoTrackConfirmItem item, long enqueuedAt) {
            if (key == null || key.trim().isEmpty() || item == null) return null;
            long timestamp = enqueuedAt > 0L ? enqueuedAt : System.currentTimeMillis();
            return new Entry(key.trim(), item, timestamp);
        }
    }

    private final int maxItems;
    private final LinkedHashMap<String, Entry> pending = new LinkedHashMap<>();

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
        pending.put(normalizedKey,
                new Entry(normalizedKey, item, System.currentTimeMillis()));
        return EnqueueResult.ENQUEUED;
    }

    /** Removes and returns the oldest pending item, or null when the queue is empty. */
    public synchronized Entry poll() {
        if (pending.isEmpty()) return null;
        Map.Entry<String, Entry> first = pending.entrySet().iterator().next();
        Entry out = first.getValue();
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

    /** Immutable point-in-time copy used by the encrypted recovery store. */
    public synchronized java.util.List<Entry> snapshot() {
        java.util.List<Entry> out = new java.util.ArrayList<>();
        for (Entry entry : pending.values()) {
            out.add(Entry.of(entry.key, entry.item, entry.enqueuedAt));
        }
        return out;
    }

    /** Restores entries in their original FIFO order, bounded by this queue's capacity. */
    public synchronized void restore(java.util.List<Entry> entries) {
        // Merge rather than clear: a service may reconnect while this process still owns
        // newer in-memory entries that have not yet reached the encrypted snapshot.
        if (entries == null) return;
        for (Entry entry : entries) {
            if (entry == null || entry.key == null || entry.item == null) continue;
            String key = entry.key.trim();
            if (key.isEmpty() || pending.containsKey(key)) continue;
            if (pending.size() >= maxItems) break;
            pending.put(key, Entry.of(key, entry.item, entry.enqueuedAt));
        }
    }

    public synchronized void clear() {
        pending.clear();
    }
}
