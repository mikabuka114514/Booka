package com.example.budgetapp.metrics;

/**
 * 纯逻辑聚合器：把一批事件折叠成 {@link AccuracyStats}。无 Android 依赖，供单测与存储层复用。
 */
public final class AccuracyAggregator {
    private AccuracyAggregator() {}

    public static AccuracyStats aggregate(Iterable<AccuracyEvent> events) {
        AccuracyStats stats = new AccuracyStats();
        if (events == null) return stats;
        for (AccuracyEvent e : events) {
            if (e != null) stats.add(e);
        }
        return stats;
    }
}
