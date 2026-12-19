package com.example.budgetapp.miuix

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

class MiuixThemeColorsTest {

    @Test
    fun darkCanvasIsPureBlackWhileCardsKeepSurfaceContainer() {
        val base = darkColorScheme()
        val result = applyAppCanvasColors(base, dark = true)

        assertEquals(Color.Black, result.background)
        assertEquals(Color.Black, result.surface)
        assertEquals(base.surfaceContainer, result.surfaceContainer)
        assertNotEquals(result.background, result.surfaceContainer)
    }

    @Test
    fun lightCanvasIsLightGrayWhileCardsKeepWhiteSurfaceContainer() {
        val base = lightColorScheme()
        val result = applyAppCanvasColors(base, dark = false)

        assertEquals(Color(0xFFF7F7F7), result.background)
        assertEquals(Color(0xFFF7F7F7), result.surface)
        assertEquals(base.surfaceContainer, result.surfaceContainer)
        assertNotEquals(result.background, result.surfaceContainer)
    }
}