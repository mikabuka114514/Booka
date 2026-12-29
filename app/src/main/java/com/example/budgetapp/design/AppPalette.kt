package com.example.budgetapp.design

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.resolveMiuixColors
import com.example.budgetapp.util.ThemeConfig
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets

/**
 * 与设计系统无关的统一调色板（纯 ARGB Int），供 Compose 之外的系统组件复用：
 * 通知栏、截图悬浮气泡、悬浮窗手柄、Markdown 渲染、桌面小组件、图表等。
 *
 * - COUI 模式严格基于 [CouiPresets] 与 COUI 独立强调色预设，绝不读取 Miuix 种子色/Monet。
 * - MIUIX 模式沿用 [resolveMiuixColors]。
 */
data class AppPalette(
    val designSystem: ThemeConfig.AppDesignSystem,
    val isDark: Boolean,
    val background: Int,
    val cardSurface: Int,
    val surfaceContainerHigh: Int,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val error: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val onSurface: Int,
    val onSurfaceSecondary: Int,
    val onSurfaceVariantSummary: Int,
    val outline: Int,
    val dividerLine: Int,
    val incomeRed: Int,
    val expenseGreen: Int
)

internal fun couiErrorColor(isDark: Boolean): Color =
    if (isDark) Color(0xFFFF6B5E) else Color(0xFFE84026)

internal fun resolveCouiAccentColor(rawAccent: Color, isDark: Boolean): Color =
    if (isDark) Color.White.copy(alpha = 0.16f).compositeOver(rawAccent) else rawAccent

/** 纯 Kotlin：根据深浅色与 COUI 强调色预设构造独立 [CouiColorScheme]（供 Compose 与非 Compose 共用）。 */
internal fun buildCouiColorScheme(isDark: Boolean, accentPreset: Int): CouiColorScheme {
    val base = if (isDark) CouiPresets.Dark else CouiPresets.Light
    val clamped = accentPreset.coerceIn(0, ThemeConfig.COUI_ACCENT_PRESET_COLORS.lastIndex)
    if (clamped == ThemeConfig.COUI_ACCENT_PRESET_DEFAULT) return base
    val resolvedAccent = resolveCouiAccentColor(
        rawAccent = Color(ThemeConfig.COUI_ACCENT_PRESET_COLORS[clamped]),
        isDark = isDark
    )
    return base.copy(
        accent = resolvedAccent,
        accentOnSurface = resolvedAccent,
        checkboxAccent = resolvedAccent,
        menuCheckboxAccent = resolvedAccent,
        controlAccentOverride = resolvedAccent
    )
}

/** 纯 Kotlin：解析 COUI 调色板为 [AppPalette]（可在 JVM 单测中直接验证）。 */
internal fun resolveCouiAppPalette(isDark: Boolean, accentPreset: Int): AppPalette {
    val scheme = buildCouiColorScheme(isDark = isDark, accentPreset = accentPreset)
    val error = couiErrorColor(isDark)
    val opaqueCard = scheme.card.compositeOver(scheme.background)
    val primaryContainer = scheme.accent.copy(alpha = 0.14f).compositeOver(opaqueCard)
    val errorContainer = error.copy(alpha = 0.14f).compositeOver(opaqueCard)
    val onSurfaceSecondary = scheme.onSurface.copy(alpha = 0.72f).compositeOver(scheme.surface)
    val incomeRed = (if (isDark) FinanceColors.RedDark else FinanceColors.RedLight).toArgb()
    val expenseGreen = (if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight).toArgb()

    return AppPalette(
        designSystem = ThemeConfig.AppDesignSystem.COUI,
        isDark = isDark,
        background = scheme.background.toArgb(),
        cardSurface = scheme.card.toArgb(),
        surfaceContainerHigh = scheme.container.toArgb(),
        primary = scheme.accent.toArgb(),
        onPrimary = scheme.onAccent.toArgb(),
        primaryContainer = primaryContainer.toArgb(),
        secondaryContainer = scheme.container.toArgb(),
        onSecondaryContainer = scheme.onSurface.toArgb(),
        error = error.toArgb(),
        errorContainer = errorContainer.toArgb(),
        onErrorContainer = error.toArgb(),
        onSurface = scheme.onSurface.toArgb(),
        onSurfaceSecondary = onSurfaceSecondary.toArgb(),
        onSurfaceVariantSummary = scheme.onSurfaceVariant.toArgb(),
        outline = scheme.outlineVariant.toArgb(),
        dividerLine = scheme.outlineVariant.toArgb(),
        incomeRed = incomeRed,
        expenseGreen = expenseGreen
    )
}

/** 纯 Kotlin 解析 `#RRGGBB` / `#AARRGGBB` 颜色字符串，非法值返回 null（兼容 JVM 单测）。 */
internal fun parseHexColorOrNull(raw: String?): Int? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val hex = if (trimmed.startsWith("#")) trimmed.substring(1) else trimmed
    return when (hex.length) {
        6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
        8 -> hex.toLongOrNull(16)?.toInt()
        else -> null
    }
}

/** 根据统一 [AppPalette] 解析资产展示色，避免在业务层重复读取各设计系统预设。 */
fun resolveAssetDisplayColorFromPalette(
    palette: AppPalette,
    colorType: Int,
    customColorHex: String?
): Int {
    val fallbackDefault = palette.onSurfaceVariantSummary
    return when (colorType) {
        1 -> palette.incomeRed
        2 -> palette.expenseGreen
        3 -> parseHexColorOrNull(customColorHex) ?: fallbackDefault
        else -> fallbackDefault
    }
}

/** 统一运行期调色板入口：自动根据当前设计系统、亮暗模式与独立强调色解析。 */
fun resolveAppPalette(context: Context): AppPalette {
    val isDark = ThemeConfig.isEffectiveDark(context)
    if (ThemeConfig.isCouiMode(context)) {
        return resolveCouiAppPalette(
            isDark = isDark,
            accentPreset = ThemeConfig.getCouiAccentPreset(context)
        )
    }
    val colorMode = ThemeConfig.getMiuixColorMode(context)
    val scheme = resolveMiuixColors(context, colorMode, isDark)
    val incomeRed = (if (isDark) FinanceColors.RedDark else FinanceColors.RedLight).toArgb()
    val expenseGreen = (if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight).toArgb()
    return AppPalette(
        designSystem = ThemeConfig.AppDesignSystem.MIUIX,
        isDark = isDark,
        background = scheme.background.toArgb(),
        cardSurface = scheme.surfaceContainer.toArgb(),
        surfaceContainerHigh = scheme.surfaceContainerHigh.toArgb(),
        primary = scheme.primary.toArgb(),
        onPrimary = scheme.onPrimary.toArgb(),
        primaryContainer = scheme.primaryContainer.toArgb(),
        secondaryContainer = scheme.secondaryContainer.toArgb(),
        onSecondaryContainer = scheme.onSecondaryContainer.toArgb(),
        error = scheme.error.toArgb(),
        errorContainer = scheme.errorContainer.toArgb(),
        onErrorContainer = scheme.onErrorContainer.toArgb(),
        onSurface = scheme.onSurface.toArgb(),
        onSurfaceSecondary = scheme.onSurfaceSecondary.toArgb(),
        onSurfaceVariantSummary = scheme.onSurfaceVariantSummary.toArgb(),
        outline = scheme.outline.toArgb(),
        dividerLine = scheme.dividerLine.toArgb(),
        incomeRed = incomeRed,
        expenseGreen = expenseGreen
    )
}
