package com.example.budgetapp.miuix

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogSoftInputGuardTest {

    @Test
    fun withAdjustNothing_replacesAllAdjustModes() {
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            withAdjustNothingMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN) and
                    WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            withAdjustNothingMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) and
                    WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            withAdjustNothingMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED) and
                    WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
    }

    @Test
    fun withAdjustNothing_preservesStateAndHighFlagBits() {
        // SOFT_INPUT_IS_FORWARD_NAVIGATION = 0x100 (非公开常量名，直接使用字面量验证)
        val forwardNavigation = 0x100
        val original = forwardNavigation or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN

        val result = withAdjustNothingMode(original)

        assertEquals(
            forwardNavigation or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE,
            result and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()
        )
        assertTrue(isAdjustNothingMode(result))
    }

    @Test
    fun restoreAdjustMode_restoresSavedAdjustWhileKeepingCurrentStateBits() {
        val current = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        val saved = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN

        val restored = restoreAdjustMode(current, saved)

        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN,
            restored and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
        // state 位保留当前最新的值，不被旧值覆盖
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE,
            restored and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE
        )
        assertFalse(isAdjustNothingMode(restored))
    }

    @Test
    fun restoreAdjustMode_restoresAdjustResizeCorrectly() {
        val current = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        val saved = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        assertEquals(saved, restoreAdjustMode(current, saved))
    }
}
