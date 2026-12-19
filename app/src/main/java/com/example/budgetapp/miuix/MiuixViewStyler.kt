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
    fun applySystemBars(activity: Activity) {
        val palette = resolvePalette(activity)
        val window = activity.window ?: return
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        val useLightBareText = palette.isDark
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !useLightBareText
            isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    private const val MIUIX_CARD_RADIUS_DP = 16f
    @JvmStatic
    fun applyToActivity(activity: Activity) {
        if (!ThemeConfig.isMiuixMode(activity)) return
        if (activity is MainActivity || activity is com.example.budgetapp.ui.AutoTrackConfirmActivity) return
        val contentParent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val root = contentParent.getChildAt(0) ?: return
        // Skip activities already rendered via Miuix ComposeView
        if (root is ComposeView || hasComposeRoot(root)) return

        applySystemBars(activity)
        val palette = resolvePalette(activity)
        val radiusPx = dpToPx(activity, MIUIX_CARD_RADIUS_DP)
        root.setBackgroundColor(palette.background)
        styleViewTree(root, palette, radiusPx)
        applyTopBarBlurIfEligible(activity, root, palette)
    }

    private fun applyTopBarBlurIfEligible(context: Context, root: View, palette: Palette) {
        val linear = root as? LinearLayout ?: return
        if (linear.orientation != LinearLayout.VERTICAL || linear.childCount < 2) return
        val first = linear.getChildAt(0)
        val second = linear.getChildAt(1)
        if (second is ScrollView || second is NestedScrollView) {
            applyTopBarStyle(context, first, second as ViewGroup, palette)
        }
    }

    private fun hasComposeRoot(view: View): Boolean {
        if (view is ComposeView) return true
        if (view is ViewGroup && view.childCount == 1 && view.getChildAt(0) is ComposeView) {
            return true
        }
        return false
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

    @JvmStatic
    fun applyHyperOsGlassToCard(context: Context, card: CardView?) {
        if (card == null || !ThemeConfig.isMiuixMode(context)) return
        val palette = resolvePalette(context)
        val radiusPx = dpToPx(context, MIUIX_CARD_RADIUS_DP)
        styleCardView(card, palette, radiusPx)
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

    private data class TopBarBlurHolder(
        val hazeHost: MiuixHazeScrollHost,
        val titleView: View,
        val actionBtn: View?,
        val baseScrollPadTop: Int
    )

    private fun applyTopBarStyle(
        context: Context,
        titleView: View?,
        scrollView: ViewGroup,
        palette: Palette,
        rightActionFab: View? = null,
        statusBarTopPx: Int = 0,
        secondaryActionView: View? = null
    ) {
        if (titleView == null) return
        val style = ThemeConfig.getMiuixTopBarStyle(context)
        val showRightAction = rightActionFab != null &&
            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .getBoolean("details_quick_button", true)
        val hasAnyAction = showRightAction || secondaryActionView != null
        val titleHeightPx = dpToPx(context, MiuixModuleTopBarHeight.value).toInt()

        if (style != ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR) {
            val plainHeaderBg = palette.background
            if (titleView.tag == "miuix_topbar_plain_action_applied") {
                val headerHost = titleView.parent as? FrameLayout
                if (headerHost != null) {
                    headerHost.layoutParams = headerHost.layoutParams.apply { height = statusBarTopPx + titleHeightPx }
                    headerHost.setPadding(0, statusBarTopPx, 0, 0)
                }
                return
            }
            titleView.setBackgroundColor(plainHeaderBg)
            if (hasAnyAction) {
                val parent = titleView.parent as? LinearLayout ?: return
                val idx = parent.indexOfChild(titleView)
                if (idx >= 0) {
                    titleView.tag = "miuix_topbar_plain_action_applied"
                    parent.removeView(titleView)
                    val headerHost = FrameLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            statusBarTopPx + titleHeightPx
                        )
                        setPadding(0, statusBarTopPx, 0, 0)
                        setBackgroundColor(plainHeaderBg)
                    }
                    titleView.layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        titleHeightPx
                    )
                    headerHost.addView(titleView)
                    val actionsRow = createTopBarActionRow(
                        context = context,
                        palette = palette,
                        filterView = secondaryActionView,
                        quickRecordFab = if (showRightAction) rightActionFab else null
                    )
                    headerHost.addView(actionsRow)
                    parent.addView(headerHost, idx)
                }
            } else {
                titleView.layoutParams = titleView.layoutParams.apply { height = statusBarTopPx + titleHeightPx }
                titleView.setPadding(titleView.paddingLeft, statusBarTopPx, titleView.paddingRight, titleView.paddingBottom)
            }
            return
        }
        val blurExtraPx = dpToPx(context, 60f).toInt()
        val actionTopOffsetPx = moduleActionTopInsetPx(context)
        // If already reparented, just update status-bar top offsets cleanly on inset changes
        val existingHolder = titleView.tag as? TopBarBlurHolder
        if (existingHolder != null) {
            titleView.background = null
            val targetPadTop = existingHolder.baseScrollPadTop + statusBarTopPx + titleHeightPx
            val coordinatorControlsHeader = scrollView.findViewById<View>(R.id.details_controls_header)
                ?: scrollView.findViewById<View>(R.id.stats_controls_header)
            if (scrollView is androidx.coordinatorlayout.widget.CoordinatorLayout && coordinatorControlsHeader != null) {
                if (scrollView.paddingTop != 0) {
                    scrollView.setPadding(scrollView.paddingLeft, 0, scrollView.paddingRight, scrollView.paddingBottom)
                }
                if (coordinatorControlsHeader.paddingTop != targetPadTop) {
                    coordinatorControlsHeader.setPadding(
                        coordinatorControlsHeader.paddingLeft,
                        targetPadTop,
                        coordinatorControlsHeader.paddingRight,
                        coordinatorControlsHeader.paddingBottom
                    )
                }
            } else if (scrollView.paddingTop != targetPadTop) {
                scrollView.setPadding(scrollView.paddingLeft, targetPadTop, scrollView.paddingRight, scrollView.paddingBottom)
            }
            existingHolder.hazeHost.barHeightPx.intValue = statusBarTopPx + blurExtraPx
            val titleLp = existingHolder.titleView.layoutParams as? FrameLayout.LayoutParams
            if (titleLp != null && titleLp.topMargin != statusBarTopPx) {
                titleLp.topMargin = statusBarTopPx
                existingHolder.titleView.layoutParams = titleLp
            }
            val btnLp = existingHolder.actionBtn?.layoutParams as? FrameLayout.LayoutParams
            val targetBtnTop = statusBarTopPx + actionTopOffsetPx
            if (btnLp != null && btnLp.topMargin != targetBtnTop) {
                btnLp.topMargin = targetBtnTop
                existingHolder.actionBtn.layoutParams = btnLp
            }
            return
        }
        val parent = titleView.parent as? LinearLayout ?: return
        if (scrollView.parent !== parent) return

        val titleIndex = parent.indexOfChild(titleView)
        if (titleIndex < 0) return

        val coordinatorControlsHeader = scrollView.findViewById<View>(R.id.details_controls_header)
            ?: scrollView.findViewById<View>(R.id.stats_controls_header)
        val isCoordinatorHeader = scrollView is androidx.coordinatorlayout.widget.CoordinatorLayout && coordinatorControlsHeader != null
        val baseScrollPadTop = if (isCoordinatorHeader) coordinatorControlsHeader.paddingTop else scrollView.paddingTop
        parent.removeView(titleView)
        parent.removeView(scrollView)

        val overlayHost = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Scroll content extends all the way underneath the top bar AND status bar so content glides behind both
        scrollView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        if (isCoordinatorHeader) {
            scrollView.setPadding(scrollView.paddingLeft, 0, scrollView.paddingRight, scrollView.paddingBottom)
            coordinatorControlsHeader.setPadding(
                coordinatorControlsHeader.paddingLeft,
                baseScrollPadTop + statusBarTopPx + titleHeightPx,
                coordinatorControlsHeader.paddingRight,
                coordinatorControlsHeader.paddingBottom
            )
        } else {
            scrollView.setPadding(
                scrollView.paddingLeft,
                baseScrollPadTop + statusBarTopPx + titleHeightPx,
                scrollView.paddingRight,
                scrollView.paddingBottom
            )
        }
        scrollView.clipToPadding = false

        // Real Haze (same as Miuix settings pages): XML scroll content is the hazeSource,
        // a Compose hazeEffect draws the identical 25dp progressive vertical-gradient blur.
        val hazeHost = MiuixHazeScrollHost(
            context = context,
            scrollView = scrollView,
            bgColor = palette.background,
            isDark = palette.isDark,
            initialBarHeightPx = statusBarTopPx + blurExtraPx
        )
        hazeHost.composeView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        overlayHost.addView(hazeHost.composeView)
        run {
            val hazeFadePx = dpToPx(context, 28f).coerceAtLeast(1f)
            val appBar = scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_details)
                ?: scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_stats)
            val rv = scrollView as? RecyclerView
            if (appBar != null) {
                appBar.addOnOffsetChangedListener(com.google.android.material.appbar.AppBarLayout.OnOffsetChangedListener { _, verticalOffset ->
                    hazeHost.progress.floatValue = (-verticalOffset / hazeFadePx).coerceIn(0f, 1f)
                })
            } else if (rv != null) {
                rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        val offset = recyclerView.computeVerticalScrollOffset()
                        hazeHost.progress.floatValue = (offset / hazeFadePx).coerceIn(0f, 1f)
                    }
                })
            } else {
                val updateHazeProgress = android.view.ViewTreeObserver.OnScrollChangedListener {
                    hazeHost.progress.floatValue = (scrollView.scrollY / hazeFadePx).coerceIn(0f, 1f)
                }
                scrollView.viewTreeObserver.addOnScrollChangedListener(updateHazeProgress)
                scrollView.setOnScrollChangeListener { _, _, _, _, _ ->
                    hazeHost.progress.floatValue = (scrollView.scrollY / hazeFadePx).coerceIn(0f, 1f)
                }
            }
        }

        // Title sits cleanly below status bar over the blurred gradient backdrop
        titleView.background = null
        titleView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            titleHeightPx,
            Gravity.TOP
        ).apply {
            topMargin = statusBarTopPx
        }
        overlayHost.addView(titleView)

        // Right-side action buttons (Filter + Quick Record) that morph into HyperOS circular solid pills on scroll
        var createdActionBtn: View? = null
        if (hasAnyAction) {
            val actionsRow = createTopBarActionRow(
                context = context,
                palette = palette,
                filterView = secondaryActionView,
                quickRecordFab = if (showRightAction) rightActionFab else null
            )
            (actionsRow.layoutParams as? FrameLayout.LayoutParams)?.topMargin = statusBarTopPx + actionTopOffsetPx
            createdActionBtn = actionsRow
            overlayHost.addView(actionsRow)
            val fadeRangePx = dpToPx(context, 28f).coerceAtLeast(1f)
            val strokePx = dpToPx(context, 0.6f).toInt().coerceAtLeast(1)
            val maxElevationPx = dpToPx(context, 4f)
            val appBarForPills = scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_details)
                ?: scrollView.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.appbar_stats)
            val rvForPills = scrollView as? RecyclerView
            val updatePillsWithOffset: (Int) -> Unit = { offset ->
                val progress = (offset / fadeRangePx).coerceIn(0f, 1f)
                val bgAlpha = ((if (palette.isDark) 0.94f else 0.96f) * 255f * progress).toInt().coerceIn(0, 255)
                val borderAlpha = ((if (palette.isDark) 0.35f else 0.28f) * 255f * progress).toInt().coerceIn(0, 255)
                for (i in 0 until actionsRow.childCount) {
                    val child = actionsRow.getChildAt(i)
                    val pillBg = child.background as? GradientDrawable
                    pillBg?.setColor(ColorUtils.setAlphaComponent(palette.cardSurface, bgAlpha))
                    pillBg?.setStroke(strokePx, ColorUtils.setAlphaComponent(palette.outline, borderAlpha))
                    child.elevation = maxElevationPx * progress
                }
            }
            val updatePills: () -> Unit = {
                val offset = rvForPills?.computeVerticalScrollOffset() ?: scrollView.scrollY
                updatePillsWithOffset(offset)
            }
            updatePills()
            if (appBarForPills != null) {
                appBarForPills.addOnOffsetChangedListener(com.google.android.material.appbar.AppBarLayout.OnOffsetChangedListener { _, verticalOffset ->
                    updatePillsWithOffset(-verticalOffset)
                })
            } else if (rvForPills != null) {
                rvForPills.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        updatePills()
                    }
                })
            } else {
                scrollView.viewTreeObserver.addOnScrollChangedListener(updatePills)
            }
        }

        titleView.tag = TopBarBlurHolder(hazeHost, titleView, createdActionBtn, baseScrollPadTop)
        parent.addView(overlayHost, titleIndex)
    }

    private fun moduleActionTopInsetPx(context: Context): Int {
        val titleHeight = dpToPx(context, MiuixModuleTopBarHeight.value).roundToInt()
        val actionHeight = dpToPx(context, MiuixTopBarActionSize.value).roundToInt()
        return ((titleHeight - actionHeight) / 2f).roundToInt() + moduleTopBarContentOffsetPx(context)
    }

    private fun createTopBarActionRow(
        context: Context,
        palette: Palette,
        filterView: View?,
        quickRecordFab: View?
    ): LinearLayout {
        val sizePx = dpToPx(context, MiuixTopBarActionSize.value).roundToInt()
        val iconSizePx = dpToPx(context, MiuixTopBarActionIconSize.value).roundToInt()
        val iconInsetPx = ((sizePx - iconSizePx) / 2f).roundToInt()
        val gapPx = dpToPx(context, MiuixTopBarActionSpacing.value).roundToInt()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                marginEnd = dpToPx(context, MiuixTopBarActionEdgePadding.value).roundToInt()
                topMargin = moduleActionTopInsetPx(context)
            }
        }
        fun buildPillBtn(
            icon: ImageVector,
            desc: String,
            marginEnd: Int,
            onClick: () -> Unit,
            onLongClick: (() -> Boolean)? = null
        ): FrameLayout {
            val btn = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    this.marginEnd = marginEnd
                }
                contentDescription = desc
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
                if (onLongClick != null) {
                    isLongClickable = true
                    setOnLongClickListener { onLongClick() }
                }
            }
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
            }
            val iconCompose = ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                layoutParams = FrameLayout.LayoutParams(
                    iconSizePx,
                    iconSizePx,
                    Gravity.TOP or Gravity.START
                ).apply {
                    topMargin = iconInsetPx
                    marginStart = iconInsetPx
                }
                isClickable = false
                isFocusable = false
                setContent {
                    BudgetMiuixTheme {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(MiuixTopBarActionIconSize)
                        )
                    }
                }
            }
            btn.addView(iconCompose)
            return btn
        }
        if (filterView != null) {
            val isStatsSections = filterView.id == R.id.btn_stats_sections
            if (isStatsSections) {
                row.addView(
                    buildPillBtn(
                        icon = MiuixStatsSectionDialogHelper.FinancialReportIcon,
                        desc = "财务体检报告",
                        marginEnd = gapPx,
                        onClick = { MiuixFinancialReportActivity.start(context) }
                    )
                )
            }
            row.addView(
                buildPillBtn(
                    icon = if (isStatsSections) MiuixStatsSectionDialogHelper.StatsSectionsIcon else MiuixIcons.Symbol.Filter.toImageVector(),
                    desc = if (isStatsSections) "统计板块管理" else "筛选",
                    marginEnd = if (quickRecordFab != null) gapPx else 0,
                    onClick = { filterView.performClick() }
                )
            )
        }
        if (quickRecordFab != null) {
            row.addView(
                buildPillBtn(
                    icon = MiuixIcons.Symbol.Add.toImageVector(),
                    desc = "记一笔",
                    marginEnd = 0,
                    onClick = { quickRecordFab.performClick() },
                    onLongClick = { quickRecordFab.performLongClick() }
                )
            )
        }
        return row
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
                val isSecondaryMini = view.id == R.id.fab_transfer_asset || view.id == R.id.btn_budget_history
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
    fun styleAiChatBubble(itemView: View, isMine: Boolean) {
        val ctx = itemView.context ?: return
        if (!ThemeConfig.isMiuixMode(ctx)) return
        val palette = resolvePalette(ctx)
        val r = dpToPx(ctx, 18f)
        val smallR = dpToPx(ctx, 5f)

        itemView.findViewById<TextView>(R.id.tv_chat_text)?.let { tv ->
            val radii = if (isMine) {
                floatArrayOf(r, r, smallR, smallR, r, r, r, r)
            } else {
                floatArrayOf(smallR, smallR, r, r, r, r, r, r)
            }
            tv.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = radii
                setColor(if (isMine) palette.primary else palette.cardSurface)
            }
            tv.setTextColor(if (isMine) palette.onPrimary else palette.onSurface)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            tv.typeface = miuixTypeface(400)
        }
        itemView.findViewById<ImageButton>(R.id.btn_refresh)?.let { btn ->
            btn.setImageResource(R.drawable.ic_miuix_refresh)
            btn.imageTintList = ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(
                    palette.onSurfaceVariantSummary,
                    if (palette.isDark) 130 else 108
                )
            )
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

    @JvmStatic
    fun moduleTopBarContentOffsetPx(context: Context): Int =
        if (ThemeConfig.isMiuixMode(context)) {
            dpToPx(context, MiuixModuleTopBarContentOffset.value).roundToInt()
        } else 0

    @JvmStatic
    fun applyModuleTitleTypography(title: TextView, compact: Boolean) {
        if (!ThemeConfig.isMiuixMode(title.context)) return
        title.gravity = Gravity.CENTER_VERTICAL or (if (compact) Gravity.CENTER_HORIZONTAL else Gravity.START)
        val start = if (compact) 0 else dpToPx(title.context, MiuixModuleTitleStartPadding.value).toInt()
        title.setPaddingRelative(start, title.paddingTop, title.paddingEnd, title.paddingBottom)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 19f else MIUIX_MODULE_TITLE_SIZE_SP.toFloat())
        title.typeface = miuixTypeface(if (compact) 500 else MIUIX_MODULE_TITLE_WEIGHT)
        title.translationY = moduleTopBarContentOffsetPx(title.context).toFloat()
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
            applyModuleTitleTypography(tv, compact = false)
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
