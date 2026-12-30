package com.example.budgetapp.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
val LocalUiEngine = staticCompositionLocalOf { ThemeConfig.UI_ENGINE_MIUIX }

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
@Immutable
class BookaColors internal constructor(
    private val miuixColors: MiuixColors? = null,
    private val couiColors: CouiColorScheme? = null,
    private val isDark: Boolean = false
) {
    private val resolvedCoui: CouiColorScheme? =
        if (miuixColors == null) couiColors ?: if (isDark) CouiPresets.Dark else CouiPresets.Light else null
    // CouiPresets.Dark.card 为 0x1AFFFFFF（半透明白），直接做 compositeOver 基底后若调用方再 .copy(alpha = 1f) 会变成纯白；
    // 先合成到不透明 background（深色为 #1A1A1A，浅色仍为 #FFFFFF）再派生容器色。
    private val opaqueCouiCard: Color =
        resolvedCoui?.let { it.card.compositeOver(it.background) } ?: Color.Unspecified
    private val couiError: Color =
        if (miuixColors == null) couiErrorColor(isDark) else Color.Unspecified
    // COUI 的 outlineVariant 本身是低透明黑/白，若直接透出，业务代码再 .copy(alpha = 0.65f) 会变成突兀黑边；
    // 预合成为不透明柔和中性灰后，任意局部 alpha 缩放都保持细腻。
    private val couiOutline: Color =
        resolvedCoui?.let { it.outlineVariant.compositeOver(it.surface) } ?: Color.Unspecified

    val primary: Color = miuixColors?.primary ?: resolvedCoui!!.accent
    val onPrimary: Color = miuixColors?.onPrimary ?: resolvedCoui!!.onAccent
    val primaryVariant: Color =
        miuixColors?.primaryVariant ?: resolvedCoui!!.accent.copy(alpha = 0.16f).compositeOver(opaqueCouiCard)
    val onPrimaryVariant: Color = miuixColors?.onPrimaryVariant ?: resolvedCoui!!.accentOnSurface
    val primaryContainer: Color =
        miuixColors?.primaryContainer ?: resolvedCoui!!.accent.copy(alpha = 0.14f).compositeOver(opaqueCouiCard)
    val onPrimaryContainer: Color = miuixColors?.onPrimaryContainer ?: resolvedCoui!!.accentOnSurface
    val disabledPrimary: Color = miuixColors?.disabledPrimary ?: resolvedCoui!!.controlAccent.copy(alpha = 0.38f)
    val onError: Color = miuixColors?.onError ?: Color.White
    val error: Color = miuixColors?.error ?: couiError
    val errorContainer: Color =
        miuixColors?.errorContainer ?: couiError.copy(alpha = 0.14f).compositeOver(opaqueCouiCard)
    val onErrorContainer: Color = miuixColors?.onErrorContainer ?: couiError
    val secondary: Color = miuixColors?.secondary ?: resolvedCoui!!.container
    val onSecondary: Color = miuixColors?.onSecondary ?: resolvedCoui!!.onSurface
    val secondaryContainer: Color =
        miuixColors?.secondaryContainer ?: resolvedCoui!!.onSurface
            .copy(alpha = if (isDark) 0.10f else 0.055f)
            .compositeOver(opaqueCouiCard)
    val onSecondaryContainer: Color = miuixColors?.onSecondaryContainer ?: resolvedCoui!!.onSurface
    val secondaryVariant: Color = miuixColors?.secondaryVariant ?: resolvedCoui!!.surface
    val onSecondaryVariant: Color = miuixColors?.onSecondaryVariant ?: resolvedCoui!!.onSurface
    val background: Color = miuixColors?.background ?: resolvedCoui!!.background
    val onBackground: Color = miuixColors?.onBackground ?: resolvedCoui!!.onSurface
    val onBackgroundVariant: Color = miuixColors?.onBackgroundVariant ?: resolvedCoui!!.onSurfaceVariant
    val surface: Color = miuixColors?.surface ?: resolvedCoui!!.surface
    val onSurface: Color = miuixColors?.onSurface ?: resolvedCoui!!.onSurface
    val surfaceVariant: Color = miuixColors?.surfaceVariant ?: resolvedCoui!!.container
    val onSurfaceSecondary: Color =
        miuixColors?.onSurfaceSecondary ?: resolvedCoui!!.onSurface.copy(alpha = 0.72f).compositeOver(resolvedCoui.surface)
    val onSurfaceVariantSummary: Color = miuixColors?.onSurfaceVariantSummary ?: resolvedCoui!!.onSurfaceVariant
    val onSurfaceVariantActions: Color = miuixColors?.onSurfaceVariantActions ?: resolvedCoui!!.onSurfaceVariant
    val disabledOnSurface: Color =
        miuixColors?.disabledOnSurface ?: resolvedCoui!!.onSurface.copy(alpha = 0.38f)
    val surfaceContainer: Color = miuixColors?.surfaceContainer ?: resolvedCoui!!.card
    val menuSurface: Color = miuixColors?.surfaceContainer ?: resolvedCoui!!.menuSurface
    val onSurfaceContainer: Color = miuixColors?.onSurfaceContainer ?: resolvedCoui!!.onSurface
    val onSurfaceContainerVariant: Color =
        miuixColors?.onSurfaceContainerVariant ?: resolvedCoui!!.onSurfaceVariant
    val surfaceContainerHigh: Color = miuixColors?.surfaceContainerHigh ?: resolvedCoui!!.container
    val onSurfaceContainerHigh: Color = miuixColors?.onSurfaceContainerHigh ?: resolvedCoui!!.onSurface
    val surfaceContainerHighest: Color = miuixColors?.surfaceContainerHighest ?: resolvedCoui!!.container
    val onSurfaceContainerHighest: Color = miuixColors?.onSurfaceContainerHighest ?: resolvedCoui!!.onSurface
    val outline: Color = miuixColors?.outline ?: couiOutline
    val dividerLine: Color = miuixColors?.dividerLine ?: couiOutline
    val windowDimming: Color = miuixColors?.windowDimming ?: Color.Black.copy(alpha = 0.32f)
    val sliderKeyPoint: Color = miuixColors?.sliderKeyPoint ?: resolvedCoui!!.controlAccent
    val sliderKeyPointForeground: Color = miuixColors?.sliderKeyPointForeground ?: Color.White
    val sliderBackground: Color =
        miuixColors?.sliderBackground ?: resolvedCoui!!.controlAccent.copy(alpha = 0.2f).compositeOver(resolvedCoui.surface)
    val barMaterialBase: Color = miuixColors?.surfaceContainerHigh ?: resolvedCoui!!.barMaterialBase
}

/**
 * 设计系统无关的文本样式入口：
 * - Miuix 模式直接返回 [MiuixTextStyles]。
 * - COUI 模式严格基于 [CouiTypography] 与 ColorOS 字阶定义，不读取 Miuix 排版。
 */
@Immutable
class BookaTextStyles internal constructor(
    private val miuixStyles: MiuixTextStyles? = null,
    private val couiTypography: CouiTypography? = null
) {
    private val resolvedCoui: CouiTypography? =
        if (miuixStyles == null) couiTypography ?: CouiTypography() else null
    private val couiFamily: FontFamily = resolvedCoui?.body?.fontFamily ?: FontFamily.SansSerif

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

    val main: TextStyle = miuixStyles?.main ?: resolvedCoui!!.body
    val paragraph: TextStyle = miuixStyles?.paragraph ?: resolvedCoui!!.body.copy(lineHeight = 24.sp)
    val body1: TextStyle = miuixStyles?.body1 ?: resolvedCoui!!.body
    val body2: TextStyle = miuixStyles?.body2 ?: resolvedCoui!!.label
    val button: TextStyle =
        miuixStyles?.button ?: coui(15f, FontWeight.Medium, 20f, resolvedCoui!!.dialogButtonFontFamily ?: couiFamily)
    val footnote1: TextStyle = miuixStyles?.footnote1 ?: resolvedCoui!!.label
    val footnote2: TextStyle = miuixStyles?.footnote2 ?: coui(11f, FontWeight.Normal, 15f)
    val headline1: TextStyle =
        miuixStyles?.headline1 ?: coui(16f, FontWeight.Medium, 22f, resolvedCoui!!.dialogTitleFontFamily ?: couiFamily)
    val headline2: TextStyle = miuixStyles?.headline2 ?: resolvedCoui!!.menuItem
    val subtitle: TextStyle = miuixStyles?.subtitle ?: resolvedCoui!!.label.copy(fontWeight = FontWeight.Medium)
    val title1: TextStyle =
        miuixStyles?.title1 ?: coui(30f, FontWeight.Medium, 38f, resolvedCoui!!.dialogTitleFontFamily ?: couiFamily)
    val title2: TextStyle =
        miuixStyles?.title2 ?: coui(24f, FontWeight.Medium, 32f, resolvedCoui!!.dialogTitleFontFamily ?: couiFamily)
    val title3: TextStyle =
        miuixStyles?.title3 ?: coui(20f, FontWeight.Medium, 27f, resolvedCoui!!.dialogTitleFontFamily ?: couiFamily)
    val title4: TextStyle =
        miuixStyles?.title4 ?: coui(18f, FontWeight.Medium, 24f, resolvedCoui!!.dialogTitleFontFamily ?: couiFamily)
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