package com.example.budgetapp.miuix

import android.content.Context
import android.view.Window
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import com.example.budgetapp.R
import com.example.budgetapp.util.ThemeConfig

/**
 * 旧全量 View 样式器已随 OS4 迁移精简：
 * 仅保留 Compose 与少量系统组件（通知、截图气泡、图表等）共用的调色板解析与悬浮窗玻璃工具。
 */
object MiuixViewStyler {

    data class Palette(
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

    @JvmStatic
    fun resolvePalette(context: Context): Palette {
        val colorMode = ThemeConfig.getMiuixColorMode(context)
        val isDark = ThemeConfig.isMiuixEffectiveDark(context)
        val scheme = resolveMiuixColors(context, colorMode, isDark)
        val cardSurface = scheme.surfaceContainer.toArgb()
        val incomeRed = (if (isDark) FinanceColors.RedDark else FinanceColors.RedLight).toArgb()
        val expenseGreen = (if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight).toArgb()

        return Palette(
            isDark = isDark,
            background = scheme.background.toArgb(),
            cardSurface = cardSurface,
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

    @JvmStatic
    fun resolveColor(context: Context, @androidx.annotation.ColorRes resId: Int): Int {
        if (!ThemeConfig.isMiuixMode(context)) {
            return androidx.core.content.ContextCompat.getColor(context, resId)
        }
        val palette = resolvePalette(context)
        return when (resId) {
            R.color.app_blue, R.color.bottom_selected, R.color.ai_guide_link -> palette.primary
            R.color.income_red, R.color.budget_progress_exceed -> palette.incomeRed
            R.color.expense_green, R.color.budget_progress_safe -> palette.expenseGreen
            R.color.text_primary, R.color.black, R.color.cat_unselected_text, R.color.bottom_unselected -> palette.onSurface
            R.color.text_secondary, R.color.calendar_lunar_text, R.color.tab_unselected, R.color.icon_secondary -> palette.onSurfaceVariantSummary
            R.color.divider, R.color.divider_color -> palette.dividerLine
            R.color.cat_unselected_bg, R.color.input_bg, R.color.marker_bg -> palette.surfaceContainerHigh
            R.color.cat_selected_text, R.color.selector_text, R.color.text_white -> palette.onPrimary
            R.color.white, R.color.dialog_bg_floating -> palette.cardSurface
            R.color.app_background, R.color.bar_background, R.color.down_background -> palette.background
            else -> androidx.core.content.ContextCompat.getColor(context, resId)
        }
    }

    @JvmStatic
    fun applyHyperOsGlassWindow(context: Context, window: Window?) {
        if (window == null || !ThemeConfig.isMiuixMode(context)) return
        window.setBackgroundDrawableResource(android.R.color.transparent)
    }

    @JvmStatic
    fun applyHyperOsGlassLayoutParams(context: Context, params: WindowManager.LayoutParams) {
        // 悬浮窗禁止设置 FLAG_BLUR_BEHIND，避免 HyperOS 将窗口级模糊铺满整屏
    }
}