package com.example.budgetapp.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.ThemeConfig
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTypography
import com.itos.coui.theme.LocalCouiContentColor
import top.yukonga.miuix.kmp.theme.Colors as MiuixColors
import top.yukonga.miuix.kmp.theme.TextStyles as MiuixTextStyles

/** 当前界面设计系统（[ThemeConfig.UI_ENGINE_MIUIX] / [ThemeConfig.UI_ENGINE_COUI]）。 */
val LocalUiEngine = compositionLocalOf { ThemeConfig.UI_ENGINE_MIUIX }

/** 当前是否处于 COUI 独立主题。 */
val isCouiEngine: Boolean
    @Composable
    @ReadOnlyComposable
    get() = LocalUiEngine.current == ThemeConfig.UI_ENGINE_COUI

/**
 * 设计系统无关的语义色板。
 *
 * Miuix 模式只读取 [MiuixColors]；COUI 模式只读取 COUI 官方 [CouiColorScheme] / [CouiPresets]，
 * 两条路径互不引用对方的颜色常量或主题。
 */
class BookaColors internal constructor(
    private val miuixColors: MiuixColors? = null,
    private val couiColors: CouiColorScheme? = null,
    private val isDark: Boolean = false
) {
    private val resolvedCoui: CouiColorScheme
        get() = couiColors ?: if (isDark) CouiPresets.Dark else CouiPresets.Light
    // CouiPresets.Dark.card 为 0x1AFFFFFF（半透明白），直接做 compositeOver 基底后若调用方再 .copy(alpha = 1f) 会变成纯白；
    // 先合成到不透明 background（深色为 #1A1A1A，浅色仍为 #FFFFFF）再派生容器色。
    private val opaqueCouiCard: Color
        get() = resolvedCoui.card.compositeOver(resolvedCoui.background)
    private val couiError: Color
        get() = couiErrorColor(isDark)

    val primary: Color get() = miuixColors?.primary ?: resolvedCoui.accent
    val onPrimary: Color get() = miuixColors?.onPrimary ?: resolvedCoui.onAccent
    val primaryVariant: Color
        get() = miuixColors?.primaryVariant ?: resolvedCoui.accent.copy(alpha = 0.16f).compositeOver(opaqueCouiCard)
    val onPrimaryVariant: Color get() = miuixColors?.onPrimaryVariant ?: resolvedCoui.accentOnSurface
    val primaryContainer: Color
        get() = miuixColors?.primaryContainer ?: resolvedCoui.accent.copy(alpha = 0.14f).compositeOver(opaqueCouiCard)
    val onPrimaryContainer: Color get() = miuixColors?.onPrimaryContainer ?: resolvedCoui.accentOnSurface
    val disabledPrimary: Color get() = miuixColors?.disabledPrimary ?: resolvedCoui.controlAccent.copy(alpha = 0.38f)
    val onError: Color get() = miuixColors?.onError ?: Color.White
    val error: Color get() = miuixColors?.error ?: couiError
    val errorContainer: Color
        get() = miuixColors?.errorContainer ?: couiError.copy(alpha = 0.14f).compositeOver(opaqueCouiCard)
    val onErrorContainer: Color get() = miuixColors?.onErrorContainer ?: couiError
    val secondary: Color
        get() = miuixColors?.secondary ?: resolvedCoui.container
    val onSecondary: Color get() = miuixColors?.onSecondary ?: resolvedCoui.onSurface
    val secondaryContainer: Color
        get() = miuixColors?.secondaryContainer ?: resolvedCoui.onSurface
            .copy(alpha = if (isDark) 0.10f else 0.055f)
            .compositeOver(opaqueCouiCard)
    val onSecondaryContainer: Color get() = miuixColors?.onSecondaryContainer ?: resolvedCoui.onSurface
    val secondaryVariant: Color
        get() = miuixColors?.secondaryVariant ?: resolvedCoui.surface
    val onSecondaryVariant: Color get() = miuixColors?.onSecondaryVariant ?: resolvedCoui.onSurface
    val background: Color
        get() = miuixColors?.background ?: resolvedCoui.background
    val onBackground: Color get() = miuixColors?.onBackground ?: resolvedCoui.onSurface
    val onBackgroundVariant: Color get() = miuixColors?.onBackgroundVariant ?: resolvedCoui.onSurfaceVariant
    val surface: Color
        get() = miuixColors?.surface ?: resolvedCoui.surface
    val onSurface: Color
        get() = miuixColors?.onSurface ?: resolvedCoui.onSurface
    val surfaceVariant: Color
        get() = miuixColors?.surfaceVariant ?: resolvedCoui.container
    val onSurfaceSecondary: Color
        get() = miuixColors?.onSurfaceSecondary ?: resolvedCoui.onSurface.copy(alpha = 0.72f).compositeOver(resolvedCoui.surface)
    val onSurfaceVariantSummary: Color
        get() = miuixColors?.onSurfaceVariantSummary ?: resolvedCoui.onSurfaceVariant
    val onSurfaceVariantActions: Color
        get() = miuixColors?.onSurfaceVariantActions ?: resolvedCoui.onSurfaceVariant
    val disabledOnSurface: Color
        get() = miuixColors?.disabledOnSurface ?: resolvedCoui.onSurface.copy(alpha = 0.38f)
    val surfaceContainer: Color get() = miuixColors?.surfaceContainer ?: resolvedCoui.card
    val menuSurface: Color get() = miuixColors?.surfaceContainer ?: resolvedCoui.menuSurface
    val onSurfaceContainer: Color get() = miuixColors?.onSurfaceContainer ?: resolvedCoui.onSurface
    val onSurfaceContainerVariant: Color
        get() = miuixColors?.onSurfaceContainerVariant ?: resolvedCoui.onSurfaceVariant
    val surfaceContainerHigh: Color
        get() = miuixColors?.surfaceContainerHigh ?: resolvedCoui.container
    val onSurfaceContainerHigh: Color get() = miuixColors?.onSurfaceContainerHigh ?: resolvedCoui.onSurface
    val surfaceContainerHighest: Color
        get() = miuixColors?.surfaceContainerHighest ?: resolvedCoui.container
    val onSurfaceContainerHighest: Color get() = miuixColors?.onSurfaceContainerHighest ?: resolvedCoui.onSurface
    // COUI 的 outlineVariant 本身是低透明黑/白，若直接透出，业务代码再 .copy(alpha = 0.65f) 会变成突兀黑边；
    // 预合成为不透明柔和中性灰后，任意局部 alpha 缩放都保持细腻。
    val outline: Color
        get() = miuixColors?.outline ?: resolvedCoui.outlineVariant.compositeOver(resolvedCoui.surface)
    val dividerLine: Color
        get() = miuixColors?.dividerLine ?: resolvedCoui.outlineVariant.compositeOver(resolvedCoui.surface)
    val windowDimming: Color get() = miuixColors?.windowDimming ?: Color.Black.copy(alpha = 0.32f)
    val sliderKeyPoint: Color get() = miuixColors?.sliderKeyPoint ?: resolvedCoui.controlAccent
    val sliderKeyPointForeground: Color get() = miuixColors?.sliderKeyPointForeground ?: Color.White
    val sliderBackground: Color
        get() = miuixColors?.sliderBackground ?: resolvedCoui.controlAccent.copy(alpha = 0.2f).compositeOver(resolvedCoui.surface)
    val barMaterialBase: Color
        get() = miuixColors?.surfaceContainerHigh ?: resolvedCoui.barMaterialBase
}

/**
 * 设计系统无关的文本样式入口：
 * - Miuix 模式直接返回 [MiuixTextStyles]。
 * - COUI 模式严格基于 [CouiTypography] 与 ColorOS 字阶定义，不读取 Miuix 排版。
 */
class BookaTextStyles internal constructor(
    private val miuixStyles: MiuixTextStyles? = null,
    private val couiTypography: CouiTypography? = null
) {
    private val resolvedCoui: CouiTypography get() = couiTypography ?: CouiTypography()
    private val couiFamily: FontFamily get() = resolvedCoui.body.fontFamily ?: FontFamily.SansSerif

    private fun coui(
        size: Float,
        weight: FontWeight,
        lineHeight: Float = size * 1.32f,
        family: FontFamily = couiFamily,
        style: FontStyle = FontStyle.Normal
    ): TextStyle = TextStyle(
        fontFamily = family,
        fontSize = size.sp,
        fontWeight = weight,
        fontStyle = style,
        lineHeight = lineHeight.sp
    )

    val main: TextStyle get() = miuixStyles?.main ?: resolvedCoui.body
    val paragraph: TextStyle get() = miuixStyles?.paragraph ?: resolvedCoui.body.copy(lineHeight = 24.sp)
    val body1: TextStyle get() = miuixStyles?.body1 ?: resolvedCoui.body
    val body2: TextStyle get() = miuixStyles?.body2 ?: resolvedCoui.label
    val button: TextStyle
        get() = miuixStyles?.button ?: coui(15f, FontWeight.Medium, 20f, resolvedCoui.dialogButtonFontFamily ?: couiFamily)
    val footnote1: TextStyle get() = miuixStyles?.footnote1 ?: resolvedCoui.label
    val footnote2: TextStyle get() = miuixStyles?.footnote2 ?: coui(11f, FontWeight.Normal, 15f)
    val headline1: TextStyle
        get() = miuixStyles?.headline1 ?: coui(16f, FontWeight.Medium, 22f, resolvedCoui.dialogTitleFontFamily ?: couiFamily)
    val headline2: TextStyle get() = miuixStyles?.headline2 ?: resolvedCoui.menuItem
    val subtitle: TextStyle get() = miuixStyles?.subtitle ?: resolvedCoui.label.copy(fontWeight = FontWeight.Medium)
    val title1: TextStyle
        get() = miuixStyles?.title1 ?: coui(30f, FontWeight.Medium, 38f, resolvedCoui.dialogTitleFontFamily ?: couiFamily)
    val title2: TextStyle
        get() = miuixStyles?.title2 ?: coui(24f, FontWeight.Medium, 32f, resolvedCoui.dialogTitleFontFamily ?: couiFamily)
    val title3: TextStyle
        get() = miuixStyles?.title3 ?: coui(20f, FontWeight.Medium, 27f, resolvedCoui.dialogTitleFontFamily ?: couiFamily)
    val title4: TextStyle
        get() = miuixStyles?.title4 ?: coui(18f, FontWeight.Medium, 24f, resolvedCoui.dialogTitleFontFamily ?: couiFamily)
}

val LocalBookaColors = staticCompositionLocalOf { BookaColors() }
val LocalBookaTextStyles = staticCompositionLocalOf { BookaTextStyles() }
val LocalBookaDarkTheme = staticCompositionLocalOf { false }
val LocalBookaContentColor = compositionLocalOf { Color.Unspecified }

/** 兼容旧调用点的内容色入口；COUI 与 Miuix 两条链路均通过 [LocalBookaContentColor] 传递。 */
val LocalContentColor: androidx.compose.runtime.ProvidableCompositionLocal<Color>
    get() = LocalBookaContentColor

/** 页面统一使用的主题入口。 */
object BookaTheme {
    val colorScheme: BookaColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBookaColors.current

    val colors: BookaColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBookaColors.current

    val textStyles: BookaTextStyles
        @Composable
        @ReadOnlyComposable
        get() = LocalBookaTextStyles.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalBookaDarkTheme.current

    val isCoui: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalUiEngine.current == ThemeConfig.UI_ENGINE_COUI

    val contentColor: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isCoui) {
            // COUI 下优先读取槽位显式覆盖与官方 LocalCouiContentColor，
            // 确保 Button / TopAppBar / Chip / Fab / Dialog / BottomSheet 内文字图标自动变色。
            LocalBookaContentColor.current.takeIf { it != Color.Unspecified }
                ?: LocalCouiContentColor.current.takeIf { it != Color.Unspecified }
                ?: LocalBookaColors.current.onSurface
        } else {
            LocalBookaContentColor.current.takeIf { it != Color.Unspecified }
                ?: LocalBookaColors.current.onSurface
        }
}