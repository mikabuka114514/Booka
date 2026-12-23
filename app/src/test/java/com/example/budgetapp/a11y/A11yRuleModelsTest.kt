package com.example.budgetapp.a11y

import org.junit.Assert.assertEquals
import org.junit.Test

class A11yRuleModelsTest {

    @Test
    fun legacySilentTriggerModeMigratesToPopup() {
        assertEquals(
            A11yRule.TRIGGER_FORCE_POPUP,
            A11yRule.normalizeRealtimeTriggerMode(A11yRule.TRIGGER_FORCE_SILENT)
        )
    }

    @Test
    fun followGlobalModeRemainsUnchanged() {
        assertEquals(
            A11yRule.TRIGGER_FOLLOW_GLOBAL,
            A11yRule.normalizeRealtimeTriggerMode(A11yRule.TRIGGER_FOLLOW_GLOBAL)
        )
    }

    @Test
    fun unknownTriggerModesFailSafeToPopup() {
        assertEquals(A11yRule.TRIGGER_FORCE_POPUP, A11yRule.normalizeRealtimeTriggerMode(-1))
        assertEquals(A11yRule.TRIGGER_FORCE_POPUP, A11yRule.normalizeRealtimeTriggerMode(99))
    }
}
