package com.example.budgetapp.miuix

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import androidx.compose.ui.Modifier

val LocalMiuixBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalMiuixTiltLightEnabled = compositionLocalOf { false }

/** 背景模糊实际生效值 = 用户偏好 && 运行时着色器能力（Android 13+）。关闭时玻璃组件按 backlog=null 回退为实色。 */
val LocalMiuixBlurActive = compositionLocalOf { false }

/** 仅在模糊生效时创建页面采样源；关闭模糊或设备能力不足时返回 null，停止录制。 */
@Composable
fun rememberMiuixBackdrop(backgroundColor: Color = Color.Unspecified): LayerBackdrop? {
    if (!LocalMiuixBlurActive.current) return null
    return if (backgroundColor == Color.Unspecified) {
        rememberLayerBackdrop()
    } else {
        rememberLayerBackdrop(backgroundColor = backgroundColor)
    }
}

/** 按需挂载 layerBackdrop 录制层；[backdrop] 为 null（模糊关闭）时不再录制。 */
fun Modifier.miuixLayerBackdrop(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) this.layerBackdrop(backdrop) else this

object FinanceColors {
    // HyperOS / Miuix harmonized semantic finance tokens (Chinese accounting convention: 收入红 / 支出绿)
    val RedLight = Color(0xFFE53935)
    val RedDark = Color(0xFFFF6B60)
    val GreenLight = Color(0xFF24B47E)
    val GreenDark = Color(0xFF4CD99A)
    val WarningLight = Color(0xFFFB8C00)
    val WarningDark = Color(0xFFFFB74D)

    val ExpenseLight = GreenLight
    val ExpenseDark = GreenDark
    val IncomeLight = RedLight
    val IncomeDark = RedDark

    val SuccessLight = Color(0xFF2E9E5B)
    val SuccessDark = Color(0xFF4CD99A)
    val AmberLight = Color(0xFFFF9500)
    val AmberDark = Color(0xFFFFB74D)

    val destructive: Color
        @Composable get() = MiuixTheme.colorScheme.error

    val success: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) SuccessDark else SuccessLight
        }

    val amber: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) AmberDark else AmberLight
        }

    val incomeRed: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) RedDark else RedLight
        }

    val expenseGreen: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) GreenDark else GreenLight
        }

    val warning: Color
        @Composable get() {
            val dark = isMiuixDarkTheme(ThemeConfig.getMiuixColorMode(LocalContext.current))
            return if (dark) WarningDark else WarningLight
        }
}

@Composable
fun isMiuixDarkTheme(miuixColorMode: Int): Boolean {
    return when (miuixColorMode) {
        ThemeConfig.MIUIX_COLOR_LIGHT, ThemeConfig.MIUIX_COLOR_MONET_LIGHT -> false
        ThemeConfig.MIUIX_COLOR_DARK, ThemeConfig.MIUIX_COLOR_MONET_DARK -> true
        else -> isSystemInDarkTheme()
    }
}

@Composable
fun BudgetMiuixTheme(
    miuixColorMode: Int? = null,
    colorSourceOverride: Int? = null,
    seedColorOverride: Int? = null,
    paletteStyleIndexOverride: Int? = null,
    monetUsePaletteOverride: Boolean? = null,
    tiltLightEnabledOverride: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val resolvedMode = miuixColorMode ?: ThemeConfig.getMiuixColorMode(context)
    val isDark = isMiuixDarkTheme(resolvedMode)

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

    val configuration = LocalConfiguration.current
    val baseController = remember(
        context,
        configuration,
        resolvedMode,
        colorSourceOverride,
        seedColorOverride,
        paletteStyleIndexOverride,
        monetUsePaletteOverride
    ) {
        buildMiuixThemeController(
            context = context,
            colorModeOverride = resolvedMode,
            colorSourceOverride = colorSourceOverride,
            seedColorOverride = seedColorOverride,
            paletteStyleIndexOverride = paletteStyleIndexOverride,
            monetUsePaletteOverride = monetUsePaletteOverride
        )
    }
    // 主题控制器仍负责动态取色/调色板，这里只在结果上统一画布底色：
    // 暗色纯黑背景 + 原有 surfaceContainer 卡片，避免页面背景与卡片同色糊成一片。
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

    val tiltLightEnabled = (tiltLightEnabledOverride ?: ThemeConfig.isMiuixTiltLightEnabled(context)) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val smoothCorners = ThemeConfig.isMiuixSmoothCornersEnabled(context)
    val blurActive = ThemeConfig.isMiuixBlurEnabled(context) && isRuntimeShaderSupported()

    CompositionLocalProvider(LocalSquircleEnabled provides smoothCorners) {
        MiuixTheme(controller = controller) {
            CompositionLocalProvider(
                LocalMiuixTiltLightEnabled provides tiltLightEnabled,
                LocalMiuixBlurActive provides blurActive
            ) {
                content()
            }
        }
    }
}
