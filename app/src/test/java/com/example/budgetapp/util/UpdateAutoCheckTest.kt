package com.example.budgetapp.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAutoCheckTest {

    private val hour = 60L * 60L * 1000L

    @Test
    fun disabledNeverChecks() {
        assertFalse(UpdateAutoCheck.shouldCheck(false, 100 * hour, 0L))
        assertFalse(UpdateAutoCheck.shouldCheck(false, 100 * hour, 1 * hour))
    }

    @Test
    fun enabledChecksFirstTimeAndRespectsDailyInterval() {
        assertTrue(UpdateAutoCheck.shouldCheck(true, 100 * hour, 0L))
        assertTrue(UpdateAutoCheck.shouldCheck(true, 100 * hour, 100 * hour - 24 * hour))
        assertFalse(UpdateAutoCheck.shouldCheck(true, 100 * hour, 100 * hour - 24 * hour + 1))
        assertFalse(UpdateAutoCheck.shouldCheck(true, 100 * hour, 100 * hour - 1 * hour))
    }

    @Test
    fun clockRollbackAllowsCheckInsteadOfLockingForever() {
        assertTrue(UpdateAutoCheck.shouldCheck(true, 50 * hour, 100 * hour))
    }
}