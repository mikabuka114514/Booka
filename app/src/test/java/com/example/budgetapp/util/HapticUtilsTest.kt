package com.example.budgetapp.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticUtilsTest {

    @Test
    fun shouldEmitPulse_allowsFirstPulse() {
        assertTrue(
            HapticUtils.shouldEmitPulse(
                nowMs = 100L,
                lastPulseMs = 0L,
                priority = HapticUtils.PRIORITY_TICK,
                lastPriority = 0
            )
        )
    }

    @Test
    fun shouldEmitPulse_suppressesSameOrLowerPriorityWithinThrottleWindow() {
        assertFalse(
            HapticUtils.shouldEmitPulse(
                nowMs = 120L,
                lastPulseMs = 100L,
                priority = HapticUtils.PRIORITY_TAP,
                lastPriority = HapticUtils.PRIORITY_TAP
            )
        )
        assertFalse(
            HapticUtils.shouldEmitPulse(
                nowMs = 139L,
                lastPulseMs = 100L,
                priority = HapticUtils.PRIORITY_TICK,
                lastPriority = HapticUtils.PRIORITY_TAP
            )
        )
    }

    @Test
    fun shouldEmitPulse_allowsHigherPriorityOverrideWithinThrottleWindow() {
        assertTrue(
            HapticUtils.shouldEmitPulse(
                nowMs = 110L,
                lastPulseMs = 100L,
                priority = HapticUtils.PRIORITY_STRONG,
                lastPriority = HapticUtils.PRIORITY_TAP
            )
        )
        assertTrue(
            HapticUtils.shouldEmitPulse(
                nowMs = 105L,
                lastPulseMs = 100L,
                priority = HapticUtils.PRIORITY_TAP,
                lastPriority = HapticUtils.PRIORITY_TICK
            )
        )
    }

    @Test
    fun shouldEmitPulse_allowsAnyPriorityAtOrAfterThrottleWindow() {
        assertTrue(
            HapticUtils.shouldEmitPulse(
                nowMs = 100L + HapticUtils.PULSE_THROTTLE_MS,
                lastPulseMs = 100L,
                priority = HapticUtils.PRIORITY_TICK,
                lastPriority = HapticUtils.PRIORITY_STRONG
            )
        )
    }

    @Test
    fun listItemScope_hasUniquePrefKeyAndMetadata() {
        val scopes = HapticUtils.Scope.values()
        assertTrue(scopes.contains(HapticUtils.Scope.LIST_ITEM))
        assertEquals("haptic_scope_list_item", HapticUtils.Scope.LIST_ITEM.prefKey)
        assertEquals(scopes.size, scopes.map { it.prefKey }.toSet().size)
    }

    @Test
    fun scrollEdgeScope_hasUniquePrefKey() {
        val scopes = HapticUtils.Scope.values()
        assertTrue(scopes.contains(HapticUtils.Scope.SCROLL_EDGE))
        assertEquals("haptic_scope_scroll_edge", HapticUtils.Scope.SCROLL_EDGE.prefKey)
        assertEquals(scopes.size, scopes.map { it.prefKey }.toSet().size)
    }

    @Test
    fun scrollEdgeGate_triggersOncePerEdgePushAndRearmsAtZero() {
        val gate = HapticUtils.ScrollEdgeGate(10f)
        assertFalse(gate.onOffsetChanged(4f))
        assertTrue(gate.onOffsetChanged(12f))
        assertFalse(gate.onOffsetChanged(40f))
        assertFalse(gate.onOffsetChanged(8f))
        assertFalse(gate.onOffsetChanged(0f))
        assertTrue(gate.onOffsetChanged(15f))
    }

    @Test
    fun scrollEdgeGate_ignoresBounceOvershootAndRearmsAfterReturningToRest() {
        val gate = HapticUtils.ScrollEdgeGate(10f)
        assertTrue(gate.onOffsetChanged(12f))
        assertFalse(gate.onOffsetChanged(-12f))
        assertFalse(gate.onOffsetChanged(0f))
        assertTrue(gate.onOffsetChanged(-12f))
    }

    @Test
    fun detectRomType_identifiesHyperOsAndMiui() {
        assertEquals(
            HapticUtils.RomType.HYPER_OS,
            HapticUtils.detectRomType("OS1.0.3.0.UNCCNXM", null, null, null)
        )
        assertEquals(
            HapticUtils.RomType.HYPER_OS,
            HapticUtils.detectRomType(null, "V816", null, null)
        )
    }

    @Test
    fun detectRomType_identifiesColorOsAndOplusRom() {
        assertEquals(
            HapticUtils.RomType.COLOR_OS,
            HapticUtils.detectRomType(null, null, "V15.0.0", null)
        )
        assertEquals(
            HapticUtils.RomType.COLOR_OS,
            HapticUtils.detectRomType(null, null, null, "V12.1")
        )
    }

    @Test
    fun detectRomType_fallsBackToOtherWhenNoOemPropPresent() {
        assertEquals(
            HapticUtils.RomType.OTHER,
            HapticUtils.detectRomType(null, "   ", "", null)
        )
    }
}
