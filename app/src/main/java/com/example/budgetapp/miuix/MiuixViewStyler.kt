package com.example.budgetapp.miuix

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.cardview.widget.CardView
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.widget.CompoundButtonCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.util.ThemeConfig
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.tabs.TabLayout
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

object MiuixViewStyler {

    private const val MIUIX_CARD_RADIUS_DP = 16f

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

    private fun remapLegacyColor(context: Context, color: Int, palette: Palette): Int? {
        val cAppBlue = androidx.core.content.ContextCompat.getColor(context, R.color.app_blue)
        val cBottomSel = androidx.core.content.ContextCompat.getColor(context, R.color.bottom_selected)
        val cIncomeRed = androidx.core.content.ContextCompat.getColor(context, R.color.income_red)
        val cBudgetExceed = androidx.core.content.ContextCompat.getColor(context, R.color.budget_progress_exceed)
        val cExpenseGreen = androidx.core.content.ContextCompat.getColor(context, R.color.expense_green)
        val cBudgetSafe = androidx.core.content.ContextCompat.getColor(context, R.color.budget_progress_safe)
        val cTextPrimary = androidx.core.content.ContextCompat.getColor(context, R.color.text_primary)
        val cBlack = androidx.core.content.ContextCompat.getColor(context, R.color.black)
        val cTextSecondary = androidx.core.content.ContextCompat.getColor(context, R.color.text_secondary)
        val cLunar = androidx.core.content.ContextCompat.getColor(context, R.color.calendar_lunar_text)
        val cIconSecondary = androidx.core.content.ContextCompat.getColor(context, R.color.icon_secondary)
        val cTabUnselected = androidx.core.content.ContextCompat.getColor(context, R.color.tab_unselected)
        return when (color) {
            cAppBlue, cBottomSel -> palette.primary
            cIncomeRed, cBudgetExceed -> palette.incomeRed
            cExpenseGreen, cBudgetSafe -> palette.expenseGreen
            cTextPrimary, cBlack -> palette.onSurface
            cTextSecondary, cLunar, cIconSecondary, cTabUnselected -> palette.onSurfaceVariantSummary
            else -> null
        }
    }

    private fun remapViewColors(view: View, palette: Palette) {
        val ctx = view.context ?: return
        when (view) {
            is android.widget.ProgressBar -> {
                val tint = view.progressTintList?.defaultColor
                if (tint != null) {
                    remapLegacyColor(ctx, tint, palette)?.let {
                        view.progressTintList = ColorStateList.valueOf(it)
                    }
                }
                if (view.progressBackgroundTintList == null) {
                    view.progressBackgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
                }
            }
            is ImageView -> {
                if (view !is FloatingActionButton) {
                    val tint = view.imageTintList?.defaultColor
                    if (tint != null) {
                        remapLegacyColor(ctx, tint, palette)?.let {
                            view.imageTintList = ColorStateList.valueOf(it)
                        }
                    }
                }
            }
            is TextView -> {
                if (view !is Button && view !is CompoundButton && view !is EditText) {
                    remapLegacyColor(ctx, view.currentTextColor, palette)?.let {
                        view.setTextColor(it)
                    }
                }
            }
            else -> {
                val bg = view.background
                if (bg is android.graphics.drawable.ColorDrawable) {
                    val cDivider = androidx.core.content.ContextCompat.getColor(ctx, R.color.divider)
                    val cDivider2 = androidx.core.content.ContextCompat.getColor(ctx, R.color.divider_color)
                    if (bg.color == cDivider || bg.color == cDivider2) {
                        view.setBackgroundColor(palette.dividerLine)
                    }
                }
            }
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

    @JvmStatic
    fun applyToViewTree(context: Context, root: View) {
        if (!ThemeConfig.isMiuixMode(context)) return
        val palette = resolvePalette(context)
        val dialogRadiusPx = dpToPx(context, 28f)
        styleViewTree(root, palette, dialogRadiusPx)

        val dialogCard: CardView? = when {
            root is CardView -> root
            else -> root.findViewById(R.id.window_card_content)
        }
        if (dialogCard != null) {
            dialogCard.radius = dialogRadiusPx
            dialogCard.cardElevation = dpToPx(context, if (palette.isDark) 12f else 8f)
            dialogCard.setCardBackgroundColor(palette.cardSurface)
            if (dialogCard.childCount > 0) {
                val inner = dialogCard.getChildAt(0)
                if (palette.isDark) {
                    inner.foreground = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dialogRadiusPx
                        setColor(Color.TRANSPARENT)
                        setStroke(
                            dpToPx(context, 0.8f).toInt().coerceAtLeast(1),
                            ColorUtils.setAlphaComponent(palette.outline, 90)
                        )
                    }
                } else {
                    inner.foreground = null
                }
            }
            dialogCard.alpha = 0f
            dialogCard.scaleX = 0.94f
            dialogCard.scaleY = 0.94f
            dialogCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    private fun styleCardView(card: CardView, palette: Palette, radiusPx: Float) {
        card.radius = radiusPx
        card.cardElevation = 0f
        val bgColor = card.cardBackgroundColor.defaultColor
        if (bgColor != Color.TRANSPARENT && isNeutralColor(bgColor)) {
            card.setCardBackgroundColor(palette.cardSurface)
            card.foreground = null
        }
    }

    private fun styleViewTree(
        view: View,
        palette: Palette,
        cardRadiusPx: Float
    ) {
        when (view) {
            is CardView -> {
                styleCardView(view, palette, cardRadiusPx)
            }
            is RecyclerView -> {
                if (view.getTag(R.id.tag_miuix_rv_styled) != true) {
                    view.setTag(R.id.tag_miuix_rv_styled, true)
                    val itemRadiusPx = dpToPx(view.context, MIUIX_CARD_RADIUS_DP)
                    view.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                        override fun onChildViewAttachedToWindow(child: View) {
                            styleCardCornersOnly(child, palette, itemRadiusPx)
                        }
                        override fun onChildViewDetachedFromWindow(child: View) {}
                    })
                    for (i in 0 until view.childCount) {
                        styleCardCornersOnly(view.getChildAt(i), palette, itemRadiusPx)
                    }
                }
            }
            is FloatingActionButton -> {
                val isSecondaryMini = view.id == R.id.fab_transfer_asset
                if (isSecondaryMini) {
                    view.backgroundTintList = ColorStateList.valueOf(palette.cardSurface)
                    view.imageTintList = ColorStateList.valueOf(palette.primary)
                } else {
                    view.backgroundTintList = ColorStateList.valueOf(palette.primary)
                    view.imageTintList = ColorStateList.valueOf(palette.onPrimary)
                }
            }
            is TabLayout -> {
                view.setSelectedTabIndicatorColor(palette.primary)
                view.setTabTextColors(palette.onSurfaceVariantSummary, palette.primary)
            }
            is SwitchCompat -> {
                val checkedStates = arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(-android.R.attr.state_checked)
                )
                view.trackTintList = ColorStateList(checkedStates, intArrayOf(palette.primary, palette.secondaryContainer))
                view.thumbTintList = ColorStateList.valueOf(palette.onPrimary)
            }
            is EditText -> {
                styleMiuixEditText(view, palette)
            }
            is com.google.android.material.chip.Chip -> {
                view.setEnsureMinTouchTargetSize(false)
                view.chipCornerRadius = dpToPx(view.context, 13f)
                view.chipMinHeight = dpToPx(view.context, 36f)
                view.chipStartPadding = dpToPx(view.context, 10f)
                view.chipEndPadding = dpToPx(view.context, 10f)
                view.textSize = 14f
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                view.chipBackgroundColor = ColorStateList(states, intArrayOf(palette.primary, palette.secondaryContainer))
                view.setTextColor(ColorStateList(states, intArrayOf(palette.onPrimary, palette.onSurface)))
                view.chipStrokeWidth = 0f
            }
            is Spinner -> {
                styleMiuixSpinner(view, palette)
            }
            is RadioGroup -> {
                styleMiuixSegmentRadioGroupIfEligible(view, palette)
            }
            is RadioButton -> {
                if (view.buttonDrawable == null) {
                    val parentIsTrack = (view.parent as? RadioGroup)?.tag == "miuix_segment_track"
                    styleMiuixSegmentRadio(view, palette, insideTrack = parentIsTrack)
                } else {
                    val checkedStates = arrayOf(
                        intArrayOf(android.R.attr.state_checked),
                        intArrayOf(-android.R.attr.state_checked)
                    )
                    CompoundButtonCompat.setButtonTintList(
                        view,
                        ColorStateList(checkedStates, intArrayOf(palette.primary, palette.onSurfaceVariantSummary))
                    )
                }
            }
            is CheckBox -> {
                val checkedStates = arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(-android.R.attr.state_checked)
                )
                CompoundButtonCompat.setButtonTintList(
                    view,
                    ColorStateList(checkedStates, intArrayOf(palette.primary, palette.onSurfaceVariantSummary))
                )
            }
            is Button -> {
                if (view !is CompoundButton) {
                    styleMiuixButton(view, palette)
                }
            }
            is TextView -> {
                when (view.id) {
                    R.id.tv_dialog_title -> {
                        view.setTextColor(palette.onSurface)
                        view.typeface = miuixTypeface(500)
                    }
                    R.id.tv_category_hint, R.id.tv_window_category_hint, R.id.tv_dialog_date -> {
                        view.setTextColor(palette.onSurfaceVariantSummary)
                    }
                    R.id.tv_revoke -> {
                        val rPill = dpToPx(view.context, 12f)
                        val padH = dpToPx(view.context, 12f).toInt()
                        val padV = dpToPx(view.context, 6f).toInt()
                        view.setTextColor(palette.onSecondaryContainer)
                        view.typeface = miuixTypeface(500)
                        view.setPadding(padH, padV, padH, padV)
                        view.background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = rPill
                            setColor(palette.secondaryContainer)
                        }
                    }
                    else -> {
                        remapViewColors(view, palette)
                    }
                }
                styleMiuixTypography(view)
            }
            else -> {
                remapViewColors(view, palette)
            }
        }

        // Normalize rounded GradientDrawable card containers (preserving per-corner radii on grouped list items)
        if (view is ViewGroup && view !is CardView && view !is RadioGroup && view !is Spinner) {
            normalizeGradientCardBackground(view, palette, cardRadiusPx)
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                styleViewTree(view.getChildAt(i), palette, cardRadiusPx)
            }
        }
    }

    @JvmStatic
    fun styleEditTextIfMiuix(editText: EditText) {
        val ctx = editText.context ?: return
        if (!ThemeConfig.isMiuixMode(ctx)) return
        styleMiuixEditText(editText, resolvePalette(ctx))
    }

    private fun styleCardCornersOnly(view: View, palette: Palette, cardRadiusPx: Float) {
        if (view is CardView) {
            styleCardView(view, palette, cardRadiusPx)
        } else if (view is EditText) {
            styleMiuixEditText(view, palette)
        } else if (view is TextView && view !is Button && view !is CompoundButton) {
            remapViewColors(view, palette)
            styleMiuixTypography(view)
        } else if (view is ViewGroup && view !is RadioGroup && view !is Spinner) {
            normalizeGradientCardBackground(view, palette, cardRadiusPx)
        } else {
            remapViewColors(view, palette)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                styleCardCornersOnly(view.getChildAt(i), palette, cardRadiusPx)
            }
        }
    }

    private fun miuixTypeface(weight: Int): Typeface {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.SANS_SERIF, weight, false)
        } else {
            if (weight >= 500) Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else Typeface.SANS_SERIF
        }
    }

    /**
     * Normalize TextView font size & weight to Miuix typography standards while preserving
     * the original project's visual hierarchy (and keeping compact calendar cells <= 11sp untouched).
     */
    private fun styleMiuixTypography(tv: TextView) {
        if (tv.getTag(R.id.tag_miuix_text_styled) == true) return
        tv.setTag(R.id.tag_miuix_text_styled, true)

        val scaledDensity = tv.resources.displayMetrics.scaledDensity.coerceAtLeast(1f)
        val currentSp = tv.textSize / scaledDensity
        val wasBold = tv.typeface?.isBold == true

        // Preserve compact calendar cell text (<= 11sp) so 7-column calendar cells never clip/wrap
        if (currentSp <= 11.2f) {
            if (wasBold) tv.typeface = miuixTypeface(500)
            return
        }

        if (tv.id == R.id.tv_top_title) {
            tv.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            tv.setPaddingRelative(
                dpToPx(tv.context, MiuixModuleTitleStartPadding.value).toInt(),
                tv.paddingTop, tv.paddingEnd, tv.paddingBottom
            )
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, MIUIX_MODULE_TITLE_SIZE_SP.toFloat())
            tv.typeface = miuixTypeface(MIUIX_MODULE_TITLE_WEIGHT)
            tv.translationY = dpToPx(tv.context, MiuixModuleTopBarContentOffset.value)
            return
        }
        if (tv.id == R.id.tv_month_title) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            tv.typeface = miuixTypeface(500)
            return
        }

        val targetSp = when {
            currentSp >= 28f -> 30f
            currentSp >= 22f -> 22f
            currentSp >= 19.5f -> 19f
            currentSp >= 17.5f -> 17f
            currentSp >= 15f -> 16f
            currentSp >= 13.8f -> 14f
            currentSp >= 12.4f -> 13f
            else -> 12f
        }
        val targetWeight = when {
            currentSp >= 28f -> 600
            wasBold -> 500
            else -> 400
        }

        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp)
        tv.typeface = miuixTypeface(targetWeight)
    }

    private fun normalizeGradientCardBackground(view: View, palette: Palette, cardRadiusPx: Float) {
        val bg = view.background as? GradientDrawable ?: return
        if (bg.shape != GradientDrawable.RECTANGLE) return
        val fillColor = bg.color?.defaultColor ?: Color.TRANSPARENT
        if (fillColor == Color.TRANSPARENT || !isNeutralColor(fillColor)) return

        val mutated = bg.mutate() as GradientDrawable
        val existingRadii = bg.cornerRadii
        if (existingRadii != null && existingRadii.size == 8) {
            mutated.cornerRadii = FloatArray(8) { idx ->
                if (existingRadii[idx] > 0f) cardRadiusPx else 0f
            }
        } else if (bg.cornerRadius > 0f) {
            mutated.cornerRadius = cardRadiusPx
        }
        mutated.setColor(palette.cardSurface)
        view.background = mutated
    }

    private fun styleMiuixButton(button: Button, palette: Palette) {
        val text = button.text?.toString()?.trim().orEmpty()
        val idName = try {
            if (button.id != View.NO_ID) button.resources.getResourceEntryName(button.id).lowercase() else ""
        } catch (_: Exception) {
            ""
        }

        // All secondary/destructive/cancel/close/revoke/delete buttons uniformly use Miuix "取消" neutral secondary style
        val isSecondaryForced = text.contains("取消") || text.contains("关闭") ||
            text.contains("撤回") || text.contains("删除") || text.contains("清空") ||
            text.contains("清除") || text.contains("重置") || text.contains("注销") ||
            idName.contains("cancel") || idName.contains("close") ||
            idName.contains("revoke") || idName.contains("delete") || idName.contains("clear")

        val isPrimary = !isSecondaryForced && (
            text.contains("确定") || text.contains("确认") || text.contains("保存") ||
                text.contains("添加") || text.contains("新增") || text.contains("提交") ||
                text.contains("记一笔") || text.contains("完成") || text.contains("上传") ||
                text.contains("授权") || text.contains("立即") || text.contains("创建") ||
                text.contains("开始") || text.contains("去设置") ||
                idName.contains("confirm") || idName.contains("save") || idName.contains("submit") ||
                idName.contains("grant") || idName.contains("upload") || idName.contains("add")
            )

        val bgColor: Int
        val fgColor: Int
        val rippleColor: Int
        if (isPrimary) {
            bgColor = palette.primary
            fgColor = palette.onPrimary
            rippleColor = ColorUtils.setAlphaComponent(palette.onPrimary, 51)
        } else {
            bgColor = palette.secondaryContainer
            fgColor = palette.onSecondaryContainer
            rippleColor = ColorUtils.setAlphaComponent(palette.onSurface, if (palette.isDark) 38 else 24)
        }

        val radiusPx = dpToPx(button.context, 16f)
        button.isAllCaps = false
        button.elevation = 0f
        button.stateListAnimator = null
        button.setTextColor(fgColor)
        button.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        if (button is MaterialButton) {
            button.cornerRadius = radiusPx.toInt()
            button.strokeWidth = 0
            button.backgroundTintList = ColorStateList.valueOf(bgColor)
            button.rippleColor = ColorStateList.valueOf(rippleColor)
            if (button.icon != null) {
                button.iconTint = ColorStateList.valueOf(fgColor)
            }
        } else {
            val bgDrawable: Drawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(bgColor)
            }
            val maskDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(Color.WHITE)
            }
            button.backgroundTintList = null
            button.background = RippleDrawable(ColorStateList.valueOf(rippleColor), bgDrawable, maskDrawable)
        }
    }

    private fun styleMiuixEditText(editText: EditText, palette: Palette) {
        if (editText.getTag(R.id.tag_miuix_text_styled) == true) return
        editText.setTag(R.id.tag_miuix_text_styled, true)

        val ctx = editText.context
        val radiusPx = dpToPx(ctx, 16f)
        val strokePx = dpToPx(ctx, 1.8f).toInt().coerceAtLeast(1)

        val defaultPadH = dpToPx(ctx, 16f).toInt()
        val defaultPadV = dpToPx(ctx, 12f).toInt()
        val padL = if (editText.paddingLeft > 0) editText.paddingLeft else defaultPadH
        val padT = if (editText.paddingTop > 0) editText.paddingTop else defaultPadV
        val padR = if (editText.paddingRight > 0) editText.paddingRight else defaultPadH
        val padB = if (editText.paddingBottom > 0) editText.paddingBottom else defaultPadV

        val inputFill = palette.secondaryContainer
        val focusedBg: Drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(inputFill)
            setStroke(strokePx, palette.primary)
        }
        val normalBg: Drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(inputFill)
        }
        val selector = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focusedBg)
            addState(intArrayOf(), normalBg)
        }

        editText.backgroundTintList = null
        editText.background = selector
        editText.setPadding(padL, padT, padR, padB)
        editText.setTextColor(palette.onSurface)
        editText.setHintTextColor(palette.onSurfaceVariantSummary)
        editText.typeface = miuixTypeface(400)
    }

    @JvmStatic
    fun styleSpinner(context: Context, spinner: Spinner?) {
        if (spinner == null || !ThemeConfig.isMiuixMode(context)) return
        styleMiuixSpinner(spinner, resolvePalette(context))
    }

    @JvmStatic
    fun createDropdownPopupBackground(context: Context): Drawable? {
        if (!ThemeConfig.isMiuixMode(context)) return null
        val palette = resolvePalette(context)
        val radiusPx = dpToPx(context, 16f)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(palette.cardSurface)
            setStroke(dpToPx(context, 0.8f).toInt().coerceAtLeast(1), palette.outline)
        }
    }

    private fun styleMiuixSpinner(spinner: Spinner, palette: Palette) {
        val ctx = spinner.context
        val radiusPx = dpToPx(ctx, 16f)
        val padL = spinner.paddingLeft
        val padT = spinner.paddingTop
        val padR = spinner.paddingRight
        val padB = spinner.paddingBottom

        spinner.backgroundTintList = null
        spinner.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(palette.secondaryContainer)
        }
        spinner.setPadding(padL, padT, padR, padB)
        MiuixDropdownPopupHelper.attach(spinner)
        spinner.setPopupBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(palette.cardSurface)
                setStroke(dpToPx(ctx, 0.8f).toInt().coerceAtLeast(1), palette.outline)
            }
        )
    }

    private class MiuixSlidingSegmentTrackDrawable(
        private val group: RadioGroup,
        trackColor: Int,
        pillColor: Int,
        private val trackRadiusPx: Float,
        private val pillRadiusPx: Float
    ) : Drawable() {
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = trackColor
        }
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = pillColor
        }
        private val trackRect = RectF()
        private val pillRect = RectF()
        private var initialized = false
        private var lastCheckedId = View.NO_ID
        private var animator: ValueAnimator? = null

        fun snapToChecked() {
            val target = findCheckedChild() ?: return
            if (target.width <= 0 || target.height <= 0) return
            animator?.cancel()
            animator = null
            pillRect.set(
                target.left.toFloat(),
                target.top.toFloat(),
                target.right.toFloat(),
                target.bottom.toFloat()
            )
            initialized = true
            lastCheckedId = target.id
            invalidateSelf()
        }

        fun animateToChild(target: RadioButton) {
            if (target.visibility != View.VISIBLE || target.width <= 0 || target.height <= 0) return
            val targetLeft = target.left.toFloat()
            val targetTop = target.top.toFloat()
            val targetRight = target.right.toFloat()
            val targetBottom = target.bottom.toFloat()

            if (!initialized) {
                pillRect.set(targetLeft, targetTop, targetRight, targetBottom)
                initialized = true
                lastCheckedId = target.id
                invalidateSelf()
                return
            }
            if (lastCheckedId == target.id && animator == null) {
                if (pillRect.left != targetLeft || pillRect.right != targetRight) {
                    pillRect.set(targetLeft, targetTop, targetRight, targetBottom)
                    invalidateSelf()
                }
                return
            }

            lastCheckedId = target.id
            animator?.cancel()
            val startLeft = pillRect.left
            val startRight = pillRect.right
            val startTop = pillRect.top
            val startBottom = pillRect.bottom

            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260L
                interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                addUpdateListener { va ->
                    val f = va.animatedValue as Float
                    pillRect.set(
                        startLeft + (targetLeft - startLeft) * f,
                        startTop + (targetTop - startTop) * f,
                        startRight + (targetRight - startRight) * f,
                        startBottom + (targetBottom - startBottom) * f
                    )
                    invalidateSelf()
                }
                start()
            }
        }

        fun isAnimating(): Boolean = animator?.isRunning == true

        private fun findCheckedChild(): RadioButton? {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i) as? RadioButton ?: continue
                if (child.isChecked && child.visibility == View.VISIBLE) return child
            }
            return null
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            trackRect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            canvas.drawRoundRect(trackRect, trackRadiusPx, trackRadiusPx, trackPaint)
            if (initialized && pillRect.width() > 0f && pillRect.height() > 0f) {
                canvas.drawRoundRect(pillRect, pillRadiusPx, pillRadiusPx, pillPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            trackPaint.alpha = alpha
            pillPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            trackPaint.colorFilter = colorFilter
            pillPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class RadioCheckedObserverDrawable(
        private val onChecked: () -> Unit
    ) : Drawable() {
        private var wasChecked = false

        override fun isStateful(): Boolean = true

        override fun onStateChange(state: IntArray): Boolean {
            val isChecked = state.contains(android.R.attr.state_checked)
            if (isChecked && !wasChecked) {
                onChecked()
            }
            wasChecked = isChecked
            return false
        }

        override fun draw(canvas: Canvas) {}
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun styleMiuixSegmentRadioGroupIfEligible(group: RadioGroup, palette: Palette) {
        if (group.orientation != LinearLayout.HORIZONTAL || group.childCount < 2) return
        var allSegmented = true
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child !is RadioButton || child.buttonDrawable != null) {
                allSegmented = false
                break
            }
        }
        if (!allSegmented) return

        val ctx = group.context
        val pad = dpToPx(ctx, 3.5f).toInt()
        val trackCol = palette.secondaryContainer
        val pillCol = palette.primary
        val trackDrawable = MiuixSlidingSegmentTrackDrawable(
            group = group,
            trackColor = trackCol,
            pillColor = pillCol,
            trackRadiusPx = dpToPx(ctx, 15f),
            pillRadiusPx = dpToPx(ctx, 12f)
        )
        group.tag = "miuix_segment_track"
        group.background = trackDrawable
        group.setPadding(pad, pad, pad, pad)
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!trackDrawable.isAnimating()) {
                trackDrawable.snapToChecked()
            }
        }
        for (i in 0 until group.childCount) {
            val lp = group.getChildAt(i).layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                lp.marginStart = 0
                lp.marginEnd = 0
                lp.leftMargin = 0
                lp.rightMargin = 0
                group.getChildAt(i).layoutParams = lp
            }
        }
    }

    private fun styleMiuixSegmentRadio(radio: RadioButton, palette: Palette, insideTrack: Boolean = false) {
        val ctx = radio.context
        val radiusPx = dpToPx(ctx, if (insideTrack) 12f else 14f)

        val textColors = ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked)
            ),
            intArrayOf(palette.onPrimary, palette.onSecondaryContainer)
        )

        radio.backgroundTintList = null
        val trackDrawable = if (insideTrack) {
            (radio.parent as? RadioGroup)?.background as? MiuixSlidingSegmentTrackDrawable
        } else null
        if (trackDrawable != null) {
            radio.background = RadioCheckedObserverDrawable {
                trackDrawable.animateToChild(radio)
            }
        } else {
            val checkedBg: Drawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(palette.primary)
            }
            val uncheckedBg: Drawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(if (insideTrack) Color.TRANSPARENT else palette.secondaryContainer)
            }
            val selector = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_checked), checkedBg)
                addState(intArrayOf(), uncheckedBg)
            }
            radio.background = selector
        }
        radio.setTextColor(textColors)
        radio.textSize = 14f
        radio.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun isNeutralColor(color: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val maxDiff = maxOf(kotlin.math.abs(r - g), kotlin.math.abs(g - b), kotlin.math.abs(r - b))
        return maxDiff <= 18
    }

    private fun dpToPx(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        )
    }
}
