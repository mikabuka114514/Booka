package com.example.budgetapp.util

import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class ThemeConfigTest {
    @Test
    fun unsetThemeDefaultsToMiuix() {
        assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(preferences()))
    }

    @Test
    fun legacySavedThemeNormalizesToMiuix() {
        for (theme in listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            3, // legacy custom background mode
            ThemeConfig.THEME_MODE_MIUIX
        )) {
            assertEquals(ThemeConfig.THEME_MODE_MIUIX, ThemeConfig.resolveThemeMode(preferences(mapOf(ThemeConfig.KEY_THEME_MODE to theme))))
        }
    }

    @Test
    fun os4ThemeDefaultsMatchSpec() {
        val prefs = preferences()
        assertEquals(ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT, ThemeConfig.resolveColorSource(prefs))
        assertEquals(ThemeConfig.DEFAULT_MIUIX_SEED_COLOR, ThemeConfig.resolveSeedColor(prefs))
        assertEquals(0, ThemeConfig.resolvePaletteStyleIndex(prefs))
        assertFalse(ThemeConfig.resolveMonetUsePaletteStyle(prefs))
        assertTrue(ThemeConfig.resolveTiltLightEnabled(prefs))
    }

    @Test
    fun legacyMonetColorModeInfersMonetSourceWhenNewKeyUnset() {
        val prefs = preferences(mapOf(ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_DARK))
        assertEquals(ThemeConfig.MIUIX_COLOR_SOURCE_MONET, ThemeConfig.resolveColorSource(prefs))
    }

    @Test
    fun explicitColorSourceOverridesLegacyMonetMode() {
        val prefs = preferences(
            mapOf(
                ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_SYSTEM,
                ThemeConfig.KEY_MIUIX_COLOR_SOURCE to ThemeConfig.MIUIX_COLOR_SOURCE_SEED
            )
        )
        assertEquals(ThemeConfig.MIUIX_COLOR_SOURCE_SEED, ThemeConfig.resolveColorSource(prefs))
    }

    @Test
    fun effectiveDarkMatchesSixCombinations() {
        assertFalse(ThemeConfig.resolveEffectiveDark(ThemeConfig.MIUIX_COLOR_SYSTEM, false))
        assertTrue(ThemeConfig.resolveEffectiveDark(ThemeConfig.MIUIX_COLOR_SYSTEM, true))
        assertFalse(ThemeConfig.resolveEffectiveDark(ThemeConfig.MIUIX_COLOR_LIGHT, true))
        assertTrue(ThemeConfig.resolveEffectiveDark(ThemeConfig.MIUIX_COLOR_DARK, false))
        assertFalse(ThemeConfig.resolveEffectiveDark(ThemeConfig.MIUIX_COLOR_MONET_LIGHT, true))
        assertTrue(ThemeConfig.resolveEffectiveDark(ThemeConfig.MIUIX_COLOR_MONET_DARK, false))
    }

    @Test
    fun couiIndependentDefaultsAndClamping() {
        val emptyPrefs = preferences()
        assertEquals(ThemeConfig.COUI_ACCENT_PRESET_DEFAULT, ThemeConfig.resolveCouiAccentPreset(emptyPrefs))
        assertTrue(ThemeConfig.resolveCouiContourGlow(emptyPrefs))

        val outOfRangePrefs = preferences(
            mapOf(
                ThemeConfig.KEY_COUI_ACCENT_PRESET to 999,
                ThemeConfig.KEY_COUI_CONTOUR_GLOW to false
            )
        )
        assertEquals(ThemeConfig.COUI_ACCENT_PRESET_COLORS.lastIndex, ThemeConfig.resolveCouiAccentPreset(outOfRangePrefs))
        assertFalse(ThemeConfig.resolveCouiContourGlow(outOfRangePrefs))
    }

    @Test
    fun appearanceModeResolutionPreservesMonetVariant() {
        assertEquals(
            ThemeConfig.AppAppearanceMode.LIGHT,
            ThemeConfig.resolveAppearanceMode(preferences(mapOf(ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_LIGHT)))
        )
        assertEquals(
            ThemeConfig.AppAppearanceMode.DARK,
            ThemeConfig.resolveAppearanceMode(preferences(mapOf(ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_DARK)))
        )
        assertEquals(
            ThemeConfig.AppAppearanceMode.SYSTEM,
            ThemeConfig.resolveAppearanceMode(preferences(mapOf(ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_MONET_SYSTEM)))
        )
    }

    @Test
    fun couiApiTierMatrixMatchesOfficialGates() {
        assertEquals(ThemeConfig.CouiApiTier.UNSUPPORTED_FALLBACK_MIUIX, ThemeConfig.resolveCouiApiTier(26))
        assertEquals(ThemeConfig.CouiApiTier.UNSUPPORTED_FALLBACK_MIUIX, ThemeConfig.resolveCouiApiTier(30))
        assertEquals(ThemeConfig.CouiApiTier.BASE_31_32, ThemeConfig.resolveCouiApiTier(31))
        assertEquals(ThemeConfig.CouiApiTier.BASE_31_32, ThemeConfig.resolveCouiApiTier(32))
        assertEquals(ThemeConfig.CouiApiTier.SHADER_33, ThemeConfig.resolveCouiApiTier(33))
        assertEquals(ThemeConfig.CouiApiTier.FULL_34_PLUS, ThemeConfig.resolveCouiApiTier(34))
        assertEquals(ThemeConfig.CouiApiTier.FULL_34_PLUS, ThemeConfig.resolveCouiApiTier(36))
    }

    @Test
    fun apiBelow31ForcesMiuixFallbackWhileApi31PlusPersistsCoui() {
        val prefs = preferences(mapOf(ThemeConfig.KEY_MIUIX_COLOR_MODE to ThemeConfig.MIUIX_COLOR_DARK))
        // API 30: requesting COUI falls back to MIUIX without mutating appearance mode
        ThemeConfig.writeDesignSystem(prefs, ThemeConfig.AppDesignSystem.COUI, sdkInt = 30)
        assertEquals(ThemeConfig.UI_ENGINE_MIUIX, ThemeConfig.resolveUiEngine(prefs, sdkInt = 30))
        assertEquals(ThemeConfig.AppDesignSystem.MIUIX, ThemeConfig.resolveDesignSystemForSdk(ThemeConfig.AppDesignSystem.COUI, sdkInt = 30))
        assertEquals(ThemeConfig.MIUIX_COLOR_DARK, prefs.getInt(ThemeConfig.KEY_MIUIX_COLOR_MODE, -1))

        // API 31+: COUI persists and leaves appearance mode intact
        ThemeConfig.writeDesignSystem(prefs, ThemeConfig.AppDesignSystem.COUI, sdkInt = 31)
        assertEquals(ThemeConfig.UI_ENGINE_COUI, ThemeConfig.resolveUiEngine(prefs, sdkInt = 31))
        assertEquals(ThemeConfig.UI_ENGINE_COUI, ThemeConfig.resolveUiEngine(prefs, sdkInt = 34))
        assertEquals(ThemeConfig.MIUIX_COLOR_DARK, prefs.getInt(ThemeConfig.KEY_MIUIX_COLOR_MODE, -1))

        // Stored COUI on an older SDK still resolves back to MIUIX safely
        assertEquals(ThemeConfig.UI_ENGINE_MIUIX, ThemeConfig.resolveUiEngine(prefs, sdkInt = 29))
    }

    @Test
    fun sixDesignSystemAndAppearanceMatrixResolvesIndependently() {
        val modes = listOf(
            ThemeConfig.AppAppearanceMode.SYSTEM to Pair(false, true),
            ThemeConfig.AppAppearanceMode.LIGHT to Pair(false, false),
            ThemeConfig.AppAppearanceMode.DARK to Pair(true, true)
        )
        for (system in listOf(ThemeConfig.AppDesignSystem.MIUIX, ThemeConfig.AppDesignSystem.COUI)) {
            for ((appearance, expectedDarkPair) in modes) {
                val prefs = preferences(
                    mapOf(
                        ThemeConfig.KEY_MIUIX_COLOR_MODE to appearance.modeId,
                        ThemeConfig.KEY_MIUIX_SEED_COLOR to 0xFF7C4DFF.toInt(),
                        ThemeConfig.KEY_COUI_ACCENT_PRESET to 2
                    )
                )
                ThemeConfig.writeDesignSystem(prefs, system, sdkInt = 34)
                assertEquals(system.engineId, ThemeConfig.resolveUiEngine(prefs, sdkInt = 34))
                assertEquals(appearance, ThemeConfig.resolveAppearanceMode(prefs))
                assertEquals(expectedDarkPair.first, ThemeConfig.resolveEffectiveDark(appearance.modeId, systemDark = false))
                assertEquals(expectedDarkPair.second, ThemeConfig.resolveEffectiveDark(appearance.modeId, systemDark = true))
                // 切换设计系统不会相互改写对方配色键
                assertEquals(0xFF7C4DFF.toInt(), ThemeConfig.resolveSeedColor(prefs))
                assertEquals(2, ThemeConfig.resolveCouiAccentPreset(prefs))
            }
        }
    }

    private fun preferences(values: Map<String, Any> = emptyMap()): SharedPreferences {
        val type = SharedPreferences::class.java
        val editorType = SharedPreferences.Editor::class.java
        val store = values.toMutableMap()
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(editorType.classLoader, arrayOf(editorType)) { _, method, args ->
            when (method.name) {
                "putInt" -> { store[args[0] as String] = args[1] as Int; editor }
                "putString" -> { store[args[0] as String] = args[1] as String; editor }
                "putBoolean" -> { store[args[0] as String] = args[1] as Boolean; editor }
                "apply", "commit" -> true
                else -> error("Unexpected Editor method: ${method.name}")
            }
        } as SharedPreferences.Editor
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "contains" -> store.containsKey(args[0] as String)
                "getInt" -> (store[args[0] as String] as? Int) ?: args[1]
                "getBoolean" -> (store[args[0] as String] as? Boolean) ?: args[1]
                "getString" -> (store[args[0] as String] as? String) ?: args[1]
                "edit" -> editor
                else -> error("Unexpected SharedPreferences method: ${method.name}")
            }
        } as SharedPreferences
    }
}