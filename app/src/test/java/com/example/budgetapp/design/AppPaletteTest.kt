package com.example.budgetapp.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.budgetapp.util.ThemeConfig
import com.itos.coui.theme.CouiPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppPaletteTest {
    @Test
    fun couiPaletteMatchesOfficialPresetsForLightAndDark() {
        val light = resolveCouiAppPalette(isDark = false, accentPreset = ThemeConfig.COUI_ACCENT_PRESET_DEFAULT)
        val dark = resolveCouiAppPalette(isDark = true, accentPreset = ThemeConfig.COUI_ACCENT_PRESET_DEFAULT)

        assertEquals(ThemeConfig.AppDesignSystem.COUI, light.designSystem)
        assertEquals(CouiPresets.Light.background.toArgb(), light.background)
        assertEquals(CouiPresets.Light.card.toArgb(), light.cardSurface)
        assertEquals(CouiPresets.Light.accent.toArgb(), light.primary)
        assertEquals(CouiPresets.Light.onSurface.toArgb(), light.onSurface)

        assertEquals(ThemeConfig.AppDesignSystem.COUI, dark.designSystem)
        assertEquals(CouiPresets.Dark.background.toArgb(), dark.background)
        assertEquals(CouiPresets.Dark.card.toArgb(), dark.cardSurface)
        assertEquals(CouiPresets.Dark.accent.toArgb(), dark.primary)
        assertEquals(CouiPresets.Dark.onSurface.toArgb(), dark.onSurface)

        assertNotEquals(light.background, dark.background)
        assertNotEquals(light.onSurface, dark.onSurface)
    }

    @Test
    fun couiAccentPresetOverridesPrimaryWithoutTouchingSurfaceOrMiuixSeed() {
        val defaultLight = resolveCouiAppPalette(isDark = false, accentPreset = 0)
        val emeraldLight = resolveCouiAppPalette(isDark = false, accentPreset = 1)
        val emeraldDark = resolveCouiAppPalette(isDark = true, accentPreset = 1)
        val expectedRawEmerald = ThemeConfig.COUI_ACCENT_PRESET_COLORS[1]

        assertEquals(expectedRawEmerald, emeraldLight.primary)
        assertNotEquals(defaultLight.primary, emeraldLight.primary)
        assertEquals(defaultLight.background, emeraldLight.background)
        assertEquals(defaultLight.cardSurface, emeraldLight.cardSurface)

        // 深色预设会按统一公式提亮，与浅色及 Miuix 默认蓝均不同
        val expectedDarkEmerald = resolveCouiAccentColor(Color(expectedRawEmerald), isDark = true).toArgb()
        assertEquals(expectedDarkEmerald, emeraldDark.primary)
        assertNotEquals(ThemeConfig.DEFAULT_MIUIX_SEED_COLOR, emeraldDark.primary)
    }

    @Test
    fun outOfRangeAccentPresetClampsSafely() {
        val last = resolveCouiAppPalette(isDark = false, accentPreset = ThemeConfig.COUI_ACCENT_PRESET_COLORS.lastIndex)
        val overflow = resolveCouiAppPalette(isDark = false, accentPreset = 999)
        assertEquals(last.primary, overflow.primary)
    }
}
