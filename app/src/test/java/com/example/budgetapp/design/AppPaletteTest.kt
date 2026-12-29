package com.example.budgetapp.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.budgetapp.miuix.resolveChartSeriesColorArgb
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

    @Test
    fun assetDisplayColorResolvesDefaultSemanticAndCustomForCoui() {
        val light = resolveCouiAppPalette(isDark = false, accentPreset = 1)
        val dark = resolveCouiAppPalette(isDark = true, accentPreset = 1)

        // 默认资产色跟随当前 COUI onSurfaceVariant
        assertEquals(light.onSurfaceVariantSummary, resolveAssetDisplayColorFromPalette(light, 0, null))
        assertEquals(dark.onSurfaceVariantSummary, resolveAssetDisplayColorFromPalette(dark, 0, null))
        assertNotEquals(
            resolveAssetDisplayColorFromPalette(light, 0, null),
            resolveAssetDisplayColorFromPalette(dark, 0, null)
        )
        // 语义色：1=收入红，2=支出绿
        assertEquals(light.incomeRed, resolveAssetDisplayColorFromPalette(light, 1, null))
        assertEquals(light.expenseGreen, resolveAssetDisplayColorFromPalette(light, 2, null))
        assertEquals(dark.incomeRed, resolveAssetDisplayColorFromPalette(dark, 1, null))
        assertEquals(dark.expenseGreen, resolveAssetDisplayColorFromPalette(dark, 2, null))
        // 自定义资产色（支持带/不带 # 与 8 位 ARGB；非法值回退到当前主题默认色）
        assertEquals(0xFF12AB34.toInt(), resolveAssetDisplayColorFromPalette(light, 3, "#12AB34"))
        assertEquals(0xFF12AB34.toInt(), resolveAssetDisplayColorFromPalette(light, 3, "12AB34"))
        assertEquals(0x8012AB34.toInt(), resolveAssetDisplayColorFromPalette(dark, 3, "#8012AB34"))
        assertEquals(light.onSurfaceVariantSummary, resolveAssetDisplayColorFromPalette(light, 3, "not-a-color"))
        assertEquals(dark.onSurfaceVariantSummary, resolveAssetDisplayColorFromPalette(dark, 3, "   "))
    }

    @Test
    fun assetDisplayColorResolvesDefaultSemanticAndCustomForMiuix() {
        val miuix = AppPalette(
            designSystem = ThemeConfig.AppDesignSystem.MIUIX,
            isDark = false,
            background = 0xFFF7F7F7.toInt(),
            cardSurface = 0xFFFFFFFF.toInt(),
            surfaceContainerHigh = 0xFFEFEFEF.toInt(),
            primary = 0xFF3482FF.toInt(),
            onPrimary = 0xFFFFFFFF.toInt(),
            primaryContainer = 0xFFDCE8FF.toInt(),
            secondaryContainer = 0xFFE8ECF2.toInt(),
            onSecondaryContainer = 0xFF111111.toInt(),
            error = 0xFFE53935.toInt(),
            errorContainer = 0xFFFFE5E5.toInt(),
            onErrorContainer = 0xFFE53935.toInt(),
            onSurface = 0xFF1A1A1A.toInt(),
            onSurfaceSecondary = 0xFF4A4A4A.toInt(),
            onSurfaceVariantSummary = 0xFF707580.toInt(),
            outline = 0xFFD0D5DD.toInt(),
            dividerLine = 0xFFE4E7EC.toInt(),
            incomeRed = 0xFFE53935.toInt(),
            expenseGreen = 0xFF24B47E.toInt()
        )
        assertEquals(miuix.onSurfaceVariantSummary, resolveAssetDisplayColorFromPalette(miuix, 0, null))
        assertEquals(miuix.incomeRed, resolveAssetDisplayColorFromPalette(miuix, 1, null))
        assertEquals(miuix.expenseGreen, resolveAssetDisplayColorFromPalette(miuix, 2, null))
        assertEquals(0xFF9C27B0.toInt(), resolveAssetDisplayColorFromPalette(miuix, 3, "#9C27B0"))
        assertEquals(miuix.onSurfaceVariantSummary, resolveAssetDisplayColorFromPalette(miuix, 3, "#XYZ"))
    }

    @Test
    fun chartSeriesColorUsesThemePrimaryAtSlotZeroAndEight() {
        val couiEmerald = resolveCouiAppPalette(isDark = false, accentPreset = 1).primary
        val oldMiuixBlue = 0xFF3482FF.toInt()

        assertEquals(couiEmerald, resolveChartSeriesColorArgb(0, couiEmerald))
        assertEquals(couiEmerald, resolveChartSeriesColorArgb(8, couiEmerald))
        assertEquals(couiEmerald, resolveChartSeriesColorArgb(16, couiEmerald))
        assertNotEquals(oldMiuixBlue, resolveChartSeriesColorArgb(0, couiEmerald))
        assertNotEquals(oldMiuixBlue, resolveChartSeriesColorArgb(8, couiEmerald))

        // 序列 1..7 保持既有辅助色
        assertEquals(0xFF2CC295.toInt(), resolveChartSeriesColorArgb(1, couiEmerald))
        assertEquals(0xFFFF8A34.toInt(), resolveChartSeriesColorArgb(2, couiEmerald))
        assertEquals(0xFF637694.toInt(), resolveChartSeriesColorArgb(7, couiEmerald))

        // 切换主题主色后，第 0 / 8 组即时刷新
        val miuixPrimary = 0xFF7C4DFF.toInt()
        assertEquals(miuixPrimary, resolveChartSeriesColorArgb(0, miuixPrimary))
        assertEquals(miuixPrimary, resolveChartSeriesColorArgb(8, miuixPrimary))
        assertNotEquals(couiEmerald, resolveChartSeriesColorArgb(8, miuixPrimary))
    }

    @Test
    fun themeSwitchRefreshesDefaultAssetAndPrimaryColors() {
        val couiLightDefault = resolveCouiAppPalette(isDark = false, accentPreset = 0)
        val couiLightAccent = resolveCouiAppPalette(isDark = false, accentPreset = 2)
        val couiDarkAccent = resolveCouiAppPalette(isDark = true, accentPreset = 2)

        assertNotEquals(couiLightDefault.primary, couiLightAccent.primary)
        assertNotEquals(couiLightAccent.primary, couiDarkAccent.primary)
        assertNotEquals(
            resolveAssetDisplayColorFromPalette(couiLightAccent, 0, null),
            resolveAssetDisplayColorFromPalette(couiDarkAccent, 0, null)
        )
        assertNotEquals(
            resolveChartSeriesColorArgb(0, couiLightDefault.primary),
            resolveChartSeriesColorArgb(0, couiLightAccent.primary)
        )
        assertNotEquals(
            resolveChartSeriesColorArgb(8, couiLightAccent.primary),
            resolveChartSeriesColorArgb(8, couiDarkAccent.primary)
        )
    }

    @Test
    fun darkCouiContainersAreOpaqueAndStayDarkWhenAlphaIsForced() {
        val darkPalette = resolveCouiAppPalette(isDark = true, accentPreset = ThemeConfig.COUI_ACCENT_PRESET_DEFAULT)
        val darkColors = BookaColors(couiColors = CouiPresets.Dark, isDark = true)

        fun assertOpaqueDark(color: Color, label: String) {
            assertEquals("$label alpha", 1f, color.alpha, 0.001f)
            val forced = color.copy(alpha = 1f)
            org.junit.Assert.assertTrue("$label red=${forced.red}", forced.red < 0.5f)
            org.junit.Assert.assertTrue("$label green=${forced.green}", forced.green < 0.5f)
            org.junit.Assert.assertTrue("$label blue=${forced.blue}", forced.blue < 0.5f)
        }

        assertOpaqueDark(Color(darkPalette.primaryContainer), "palette.primaryContainer")
        assertOpaqueDark(Color(darkPalette.errorContainer), "palette.errorContainer")
        assertOpaqueDark(darkColors.primaryVariant, "colors.primaryVariant")
        assertOpaqueDark(darkColors.primaryContainer, "colors.primaryContainer")
        assertOpaqueDark(darkColors.errorContainer, "colors.errorContainer")
        assertOpaqueDark(darkColors.secondaryContainer, "colors.secondaryContainer")
    }
}
