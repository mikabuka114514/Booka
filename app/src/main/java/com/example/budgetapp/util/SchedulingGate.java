package com.example.budgetapp.util;

/**
 * 后台周期调度门控与节流纯函数（无 Android 依赖，供纯 JVM 回归测试）。
 */
public final class SchedulingGate {

    /** 前台回到 MainActivity 时激活检查的最小间隔（10 分钟）。 */
    public static final long ACTIVATION_CHECK_MIN_INTERVAL_MS = 10 * 60 * 1000L;

    private SchedulingGate() {
    }

    /**
     * 周期记账 Worker 是否需要保持排期：存在启用的周期规则或仍有未到期待激活账单时为 true。
     * 两者皆无时取消排期，避免无规则用户每小时被 Worker 空拉一次数据库写事务。
     */
    public static boolean shouldKeepRecurringWorker(boolean hasEnabledRules, boolean hasPendingBills) {
        return hasEnabledRules || hasPendingBills;
    }

    /**
     * 是否跳过周期记账激活预检查（纯查询，不开写事务）：
     * 无到期候选账单时绝不进入 runInTransaction 写事务。
     */
    public static boolean shouldSkipActivationWrite(int precheckCandidateCount) {
        return precheckCandidateCount <= 0;
    }

    /**
     * MainActivity.onResume 激活检查 10 分钟节流：强制检查（新建规则等）或间隔已满或跨天时不跳过。
     */
    public static boolean shouldThrottleActivationCheck(long lastCheckElapsedMs,
                                                        long nowElapsedMs,
                                                        long lastCheckDay,
                                                        long todayDay,
                                                        boolean forceCheck) {
        if (forceCheck || lastCheckElapsedMs <= 0L) return false;
        if (lastCheckDay != todayDay) return false; // 跨天必查，保证每日首笔待生效按期激活
        long elapsed = nowElapsedMs - lastCheckElapsedMs;
        return elapsed >= 0L && elapsed < ACTIVATION_CHECK_MIN_INTERVAL_MS;
    }

    /**
     * 每日计息闹钟幂等：开关关闭则不应设置；同目标触发时刻签名已设置过且闹钟仍处于排期状态则跳过 setRepeating。
     */
    public static boolean shouldScheduleInterestAlarm(boolean enabled,
                                                      boolean scheduledFlag,
                                                      String lastScheduledSignature,
                                                      String currentTargetSignature) {
        if (!enabled) return false;
        if (scheduledFlag
                && lastScheduledSignature != null
                && !lastScheduledSignature.isEmpty()
                && lastScheduledSignature.equals(currentTargetSignature)) {
            return false;
        }
        return true;
    }

    /**
     * 周期 Worker 排期策略：一次性迁移完成前用 UPDATE 刷新旧版遗留参数，迁移完成后统一用 KEEP 避免重复写 WorkManager DB。
     */
    public static boolean shouldUseUpdatePolicy(boolean migrationV2Done) {
        return !migrationV2Done;
    }
}
