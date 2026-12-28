package com.example.budgetapp.design

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixBlurActive
import com.example.budgetapp.miuix.LocalMiuixTiltLightEnabled
import com.example.budgetapp.miuix.applyAppCanvasColors
import com.example.budgetapp.miuix.buildMiuixThemeController
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.ThemeConfig.AppAppearanceMode
import com.example.budgetapp.util.ThemeConfig.AppDesignSystem
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.CouiTypography
import com.itos.coui.theme.LocalCouiDarkTheme
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** 记录当前 Composition 树是否已挂载窗口背景源 [ProvideCouiMenuBackdrop]，防止嵌套覆盖重复包裹。 */
private val LocalBookaCouiMenuBackdropProvided = compositionLocalOf { false }

/**
 * 构建完全独立的 COUI [CouiColorScheme]：
 * 只基于 COUI-Kit 官方 [CouiPresets.light] / [CouiPresets.dark] 及 COUI 自有强调色预设，
 * 绝不读取 Miuix 种子色、Monet 配置或 MaterialTheme。
 */
internal fun buildCouiColorScheme(isDark: Boolean, accentPreset: Int): CouiColorScheme {
    val base = if (isDark) CouiPresets.Dark else CouiPresets.Light
    val clamped = accentPreset.coerceIn(0, ThemeConfig.COUI_ACCENT_PRESET_COLORS.lastIndex)
    if (clamped == ThemeConfig.COUI_ACCENT_PRESET_DEFAULT) return base
    val rawAccent = Color(ThemeConfig.COUI_ACCENT_PRESET_COLORS[clamped])
    val resolvedAccent = if (isDark) {
        // 深色下稍微提亮强调色保证文本与图标对比度，但不混入 Miuix 色板
        Color.White.copy(alpha = 0.16f).compositeOver(rawAccent)
    } else {
        rawAccent
    }
    return base.copy(
        accent = resolvedAccent,
        accentOnSurface = resolvedAccent,
        checkboxAccent = resolvedAccent,
        menuCheckboxAccent = resolvedAccent,
        controlAccentOverride = resolvedAccent
    )
}

/**
 * 统一的双设计系统根调度中心（MIUIX × COUI-Kit 完全独立）。
 *
 * 设计约束：
 * 1. 本项目 Compose 层未接入 `androidx.compose.material3` / `coui-material3`，因此刻意不调用
 *    `Coui.initialize(defaultStyle = CouiMaterial3Style())`，避免 COUI 读取宿主 MaterialTheme，
 *    也避免运行时重复初始化抛异常。
 * 2. MIUIX 分支仅使用 `MiuixTheme` + Miuix 配色/排版/圆角/模糊 Local。
 * 3. COUI 分支仅使用 `CouiTheme` + `CouiColorScheme` + `CouiTypography` + `LocalCouiDarkTheme`
 *    + `LocalCouiContourGlowEnabled`，并将所有 Miuix Local 显式清零，保证零残留。
 * 4. 监听 `app_prefs` 全部主题键，支持运行期实时切换、进程重启恢复与 Activity 重建。
 * 5. 窗口背景源 `ProvideCouiMenuBackdrop` 仅在根层挂载一次；嵌套覆盖作用域直接复用外层源。
 */
@Composable
fun AppThemeRoot(
    designSystemOverride: AppDesignSystem? = null,
    appearanceModeOverride: AppAppearanceMode? = null,
    miuixColorModeOverride: Int? = null,
    colorSourceOverride: Int? = null,
    seedColorOverride: Int? = null,
    paletteStyleIndexOverride: Int? = null,
    monetUsePaletteOverride: Boolean? = null,
    tiltLightEnabledOverride: Boolean? = null,
    couiAccentPresetOverride: Int? = null,
    couiContourGlowOverride: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
    }
    var prefsVersion by remember(prefs) { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                ThemeConfig.KEY_UI_ENGINE,
                ThemeConfig.KEY_MIUIX_COLOR_MODE,
                ThemeConfig.KEY_MIUIX_COLOR_SOURCE,
                ThemeConfig.KEY_MIUIX_SEED_COLOR,
                ThemeConfig.KEY_MIUIX_PALETTE_STYLE,
                ThemeConfig.KEY_MIUIX_MONET_USE_PALETTE_STYLE,
                ThemeConfig.KEY_MIUIX_TILT_LIGHT_ENABLED,
                ThemeConfig.KEY_MIUIX_BLUR_ENABLED,
                ThemeConfig.KEY_MIUIX_SMOOTH_CORNERS,
                ThemeConfig.KEY_MIUIX_TOPBAR_STYLE,
                ThemeConfig.KEY_COUI_ACCENT_PRESET,
                ThemeConfig.KEY_COUI_CONTOUR_GLOW -> prefsVersion++
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val designSystem = remember(prefsVersion, designSystemOverride) {
        val requested = designSystemOverride ?: ThemeConfig.getDesignSystem(context)
        if (requested == AppDesignSystem.COUI && ThemeConfig.isCouiSupported()) {
            AppDesignSystem.COUI
        } else {
            AppDesignSystem.MIUIX
        }
    }
    val resolvedMiuixColorMode = remember(prefsVersion, appearanceModeOverride, miuixColorModeOverride) {
        when {
            miuixColorModeOverride != null -> miuixColorModeOverride
            appearanceModeOverride != null -> {
                val monet = ThemeConfig.isMiuixMonetEnabled(context)
                val base = if (monet) ThemeConfig.MIUIX_COLOR_MONET_SYSTEM else ThemeConfig.MIUIX_COLOR_SYSTEM
                base + appearanceModeOverride.modeId
            }
            else -> ThemeConfig.getMiuixColorMode(context)
        }
    }
    val systemDark = isSystemInDarkTheme()
    val isDark = ThemeConfig.resolveEffectiveDark(resolvedMiuixColorMode, systemDark)
    val useCoui = designSystem == AppDesignSystem.COUI

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val latestContent = rememberUpdatedState(content)
    val movableContentBlock = remember { movableContentOf<Unit> { latestContent.value.invoke() } }

    if (useCoui) {
        val couiAccentPreset = remember(prefsVersion, couiAccentPresetOverride) {
            couiAccentPresetOverride ?: ThemeConfig.getCouiAccentPreset(context)
        }
        val couiContourGlow = remember(prefsVersion, couiContourGlowOverride) {
            (couiContourGlowOverride ?: ThemeConfig.isCouiContourGlowEnabled(context)) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        }
        val couiScheme = remember(isDark, couiAccentPreset) {
            buildCouiColorScheme(isDark = isDark, accentPreset = couiAccentPreset)
        }
        val couiTypography = remember { CouiTypography() }
        val hasOuterMenuBackdrop = LocalBookaCouiMenuBackdropProvided.current

        CompositionLocalProvider(LocalCouiDarkTheme provides isDark) {
            CouiTheme(
                darkTheme = isDark,
                colorScheme = couiScheme,
                typography = couiTypography
            ) {
                val activeCouiScheme = CouiTheme.colorScheme
                val activeCouiTypography = CouiTheme.typography
                val couiBookaColors = remember(activeCouiScheme, isDark) {
                    BookaColors(couiColors = activeCouiScheme, isDark = isDark)
                }
                val couiBookaTextStyles = remember(activeCouiTypography) {
                    BookaTextStyles(couiTypography = activeCouiTypography)
                }
                CompositionLocalProvider(
                    LocalUiEngine provides ThemeConfig.UI_ENGINE_COUI,
                    LocalCouiDarkTheme provides isDark,
                    LocalCouiContourGlowEnabled provides couiContourGlow,
                    LocalBookaColors provides couiBookaColors,
                    LocalBookaTextStyles provides couiBookaTextStyles,
                    LocalBookaDarkTheme provides isDark,
                    LocalBookaContentColor provides Color.Unspecified,
                    // 显式清空全部 MIUIX 专属 Local，杜绝切换残留
                    LocalSquircleEnabled provides false,
                    LocalMiuixBackdrop provides null,
                    LocalMiuixTiltLightEnabled provides false,
                    LocalMiuixBlurActive provides false
                ) {
                    if (hasOuterMenuBackdrop) {
                        movableContentBlock(Unit)
                    } else {
                        CompositionLocalProvider(LocalBookaCouiMenuBackdropProvided provides true) {
                            ProvideCouiMenuBackdrop { windowSource ->
                                Box(modifier = Modifier.fillMaxSize().then(windowSource)) {
                                    movableContentBlock(Unit)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val configuration = LocalConfiguration.current
    val baseController = remember(
        context,
        configuration,
        prefsVersion,
        resolvedMiuixColorMode,
        colorSourceOverride,
        seedColorOverride,
        paletteStyleIndexOverride,
        monetUsePaletteOverride
    ) {
        buildMiuixThemeController(
            context = context,
            colorModeOverride = resolvedMiuixColorMode,
            colorSourceOverride = colorSourceOverride,
            seedColorOverride = seedColorOverride,
            paletteStyleIndexOverride = paletteStyleIndexOverride,
            monetUsePaletteOverride = monetUsePaletteOverride
        )
    }
    val resolvedColors = baseController.currentColors()
    val appColors = remember(resolvedColors, isDark) {
        applyAppCanvasColors(resolvedColors, isDark)
    }
    val controller = remember(baseController, appColors, isDark) {
        ThemeController(
            colorSchemeMode = if (isDark) ColorSchemeMode.Dark else ColorSchemeMode.Light,
            lightColors = appColors,
            darkColors = appColors,
            keyColor = baseController.keyColor,
            colorSpec = baseController.colorSpec,
            paletteStyle = baseController.paletteStyle,
            isDark = isDark
        )
    }
    val tiltLightEnabled = remember(prefsVersion, tiltLightEnabledOverride) {
        (tiltLightEnabledOverride ?: ThemeConfig.isMiuixTiltLightEnabled(context)) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }
    val smoothCorners = remember(prefsVersion) {
        ThemeConfig.isMiuixSmoothCornersEnabled(context)
    }
    val blurActive = remember(prefsVersion) {
        ThemeConfig.isMiuixBlurEnabled(context) && isRuntimeShaderSupported()
    }

    CompositionLocalProvider(LocalSquircleEnabled provides smoothCorners) {
        MiuixTheme(controller = controller) {
            val miuixColors = MiuixTheme.colorScheme
            val miuixTextStyles = MiuixTheme.textStyles
            val bookaColors = remember(miuixColors, isDark) {
                BookaColors(miuixColors = miuixColors, isDark = isDark)
            }
            val bookaTextStyles = remember(miuixTextStyles) {
                BookaTextStyles(miuixStyles = miuixTextStyles)
            }
            CompositionLocalProvider(
                LocalUiEngine provides ThemeConfig.UI_ENGINE_MIUIX,
                LocalBookaColors provides bookaColors,
                LocalBookaTextStyles provides bookaTextStyles,
                LocalBookaDarkTheme provides isDark,
                LocalBookaContentColor provides miuixColors.onSurface,
                LocalMiuixTiltLightEnabled provides tiltLightEnabled,
                LocalMiuixBlurActive provides blurActive
            ) {
                movableContentBlock(Unit)
            }
        }
    }
}
