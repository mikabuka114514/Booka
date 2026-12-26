package com.example.budgetapp.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * P2-6 后台调度门控、空写事务消除、闹钟幂等与节流纯函数测试（纯 JVM）。
 */
public class SchedulingGateTest {

    @Test
    public void recurringWorker_keptOnlyWhenRulesOrPendingBillsExist() {
        assertTrue(SchedulingGate.shouldKeepRecurringWorker(true, false));
        assertTrue(SchedulingGate.shouldKeepRecurringWorker(false, true));
        assertTrue(SchedulingGate.shouldKeepRecurringWorker(true, true));
        assertFalse(SchedulingGate.shouldKeepRecurringWorker(false, false));
    }

    @Test
    public void activationWriteSkippedWhenNoPrecheckCandidates() {
        assertTrue(SchedulingGate.shouldSkipActivationWrite(0));
        assertFalse(SchedulingGate.shouldSkipActivationWrite(1));
        assertFalse(SchedulingGate.shouldSkipActivationWrite(25));
    }

    @Test
    public void activationCheckThrottledWithinTenMinutesExceptCrossDayOrForce() {
        long now = 1_000_000L;
        long day = 20_000L;
        assertFalse(SchedulingGate.shouldThrottleActivationCheck(0L, now, day, day, false));
        assertTrue(SchedulingGate.shouldThrottleActivationCheck(now - 5 * 60_000L, now, day, day, false));
        assertFalse(SchedulingGate.shouldThrottleActivationCheck(
                now - SchedulingGate.ACTIVATION_CHECK_MIN_INTERVAL_MS, now, day, day, false));
        assertFalse("Cross day must check immediately", SchedulingGate.shouldThrottleActivationCheck(
                now - 60_000L, now, day - 1, day, false));
        assertFalse("Force check must bypass throttle", SchedulingGate.shouldThrottleActivationCheck(
                now - 60_000L, now, day, day, true));
    }

    @Test
    public void interestAlarmIdempotentWithinProcessButResetAfterRestart() {
        String sigToday = "1735174800000@01:00";
        assertTrue(SchedulingGate.shouldScheduleInterestAlarm(true, false, null, sigToday));
        assertFalse("Same process and same target hour should skip duplicate setRepeating",
                SchedulingGate.shouldScheduleInterestAlarm(true, true, sigToday, sigToday));
        assertTrue("Changed trigger hour should re-set",
                SchedulingGate.shouldScheduleInterestAlarm(true, true, "1735090000000@01:00", sigToday));
        assertFalse("Disabled interest must not schedule",
                SchedulingGate.shouldScheduleInterestAlarm(false, false, null, sigToday));
    }

    @Test
    public void workPolicyUsesUpdateOnlyBeforeOneTimeMigration() {
        assertTrue(SchedulingGate.shouldUseUpdatePolicy(false));
        assertFalse(SchedulingGate.shouldUseUpdatePolicy(true));
    }
}
