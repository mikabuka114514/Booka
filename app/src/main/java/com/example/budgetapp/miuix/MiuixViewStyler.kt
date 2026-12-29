package com.example.budgetapp.miuix

import android.content.Context
import com.example.budgetapp.R
import com.example.budgetapp.design.resolveAppPalette
import com.example.budgetapp.util.ThemeConfig

/**
 * 旧全量 View 样式器已随 OS4 迁移精简：
 * 现委托 [resolveAppPalette] 按当前设计系统（COUI / MIUIX）与亮暗模式解析，
 * 供通知、截图气泡、悬浮手柄、Markdown、图表与桌面小组件统一读取。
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
        val p = resolveAppPalette(context)
        return Palette(
            isDark = p.isDark,
            background = p.background,
            cardSurface = p.cardSurface,
            surfaceContainerHigh = p.surfaceContainerHigh,
            primary = p.primary,
            onPrimary = p.onPrimary,
            primaryContainer = p.primaryContainer,
            secondaryContainer = p.secondaryContainer,
            onSecondaryContainer = p.onSecondaryContainer,
            error = p.error,
            errorContainer = p.errorContainer,
            onErrorContainer = p.onErrorContainer,
            onSurface = p.onSurface,
            onSurfaceSecondary = p.onSurfaceSecondary,
            onSurfaceVariantSummary = p.onSurfaceVariantSummary,
            outline = p.outline,
            dividerLine = p.dividerLine,
            incomeRed = p.incomeRed,
            expenseGreen = p.expenseGreen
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
}