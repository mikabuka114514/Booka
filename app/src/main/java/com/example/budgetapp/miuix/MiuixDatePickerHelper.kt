package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.budgetapp.R
import com.example.budgetapp.design.rememberCouiDialogPlacement
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.picker.CalendarPicker
import com.itos.coui.picker.CouiCalendarDefaults
import com.itos.coui.picker.CouiPickerDefaults
import com.itos.coui.picker.WheelPicker
import com.itos.coui.picker.couiPickerSelectionLines
import com.itos.coui.segmentbutton.SegmentedControl as CouiSegmentedControl
import com.itos.coui.sheet.BottomSheet as CouiBottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.budgetapp.design.NumberPicker
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun interface OnMiuixDatePickedListener {
    fun onDatePicked(year: Int, month: Int, day: Int)
}

fun interface OnMiuixTimePickedListener {
    fun onTimePicked(hour: Int, minute: Int)
}

fun interface OnMiuixDateTimePickedListener {
    fun onDateTimePicked(millis: Long)
}

object MiuixDatePickerHelper {

    @JvmStatic
    fun showDatePicker(
        context: Context,
        initialYear: Int,
        initialMonth: Int,
        initialDay: Int,
        listener: OnMiuixDatePickedListener
    ) {
        val y = initialYear.coerceIn(2000, 2050)
        val m = initialMonth.coerceIn(1, 12)
        if (ThemeConfig.isCouiMode(context)) {
            showCouiSheetDialog(context) { visibleState, requestClose ->
                CouiDatePickerSheet(
                    visibleState = visibleState,
                    initialYear = y,
                    initialMonth = m,
                    initialDay = initialDay,
                    onCancel = { requestClose {} },
                    onConfirm = { py, pm, pd ->
                        requestClose { listener.onDatePicked(py, pm, pd) }
                    }
                )
            }
            return
        }
        showPickerSheet(context) { requestDismiss ->
            MiuixDatePickerSheetContent(
                initialYear = y,
                initialMonth = m,
                initialDay = initialDay,
                onCancel = { requestDismiss {} },
                onConfirm = { py, pm, pd ->
                    requestDismiss { listener.onDatePicked(py, pm, pd) }
                }
            )
        }
    }

    @JvmStatic
    fun showTimePicker(
        context: Context,
        initialHour: Int,
        initialMinute: Int,
        listener: OnMiuixTimePickedListener
    ) {
        val h = initialHour.coerceIn(0, 23)
        val m = initialMinute.coerceIn(0, 59)
        if (ThemeConfig.isCouiMode(context)) {
            showCouiSheetDialog(context) { visibleState, requestClose ->
                CouiTimePickerSheet(
                    visibleState = visibleState,
                    initialHour = h,
                    initialMinute = m,
                    onCancel = { requestClose {} },
                    onConfirm = { ph, pm ->
                        requestClose { listener.onTimePicked(ph, pm) }
                    }
                )
            }
            return
        }
        showPickerSheet(context) { requestDismiss ->
            MiuixTimePickerSheetContent(
                initialHour = h,
                initialMinute = m,
                onCancel = { requestDismiss {} },
                onConfirm = { ph, pm ->
                    requestDismiss { listener.onTimePicked(ph, pm) }
                }
            )
        }
    }

    /**
     * 日期 + 时间一体选择，样式与 [showDatePicker] / [showTimePicker] 一致。
     */
    @JvmStatic
    fun showDateTimePicker(
        context: Context,
        initialMillis: Long,
        listener: OnMiuixDateTimePickedListener
    ) {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = initialMillis }
        val y = cal.get(java.util.Calendar.YEAR)
        val m = cal.get(java.util.Calendar.MONTH) + 1
        val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val min = cal.get(java.util.Calendar.MINUTE)
        if (ThemeConfig.isCouiMode(context)) {
            showCouiSheetDialog(context) { visibleState, requestClose ->
                CouiDateTimePickerSheet(
                    visibleState = visibleState,
                    initialYear = y,
                    initialMonth = m,
                    initialDay = d,
                    initialHour = h,
                    initialMinute = min,
                    onCancel = { requestClose {} },
                    onConfirm = { py, pm, pd, ph, pmin ->
                        val picked = java.util.Calendar.getInstance().apply {
                            set(py, pm - 1, pd, ph, pmin, 0)
                            set(java.util.Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        requestClose { listener.onDateTimePicked(picked) }
                    }
                )
            }
            return
        }
        showPickerSheet(context) { requestDismiss ->
            MiuixDateTimePickerSheetContent(
                initialYear = y,
                initialMonth = m,
                initialDay = d,
                initialHour = h,
                initialMinute = min,
                onCancel = { requestDismiss {} },
                onConfirm = { py, pm, pd, ph, pmin ->
                    val picked = java.util.Calendar.getInstance().apply {
                        set(py, pm - 1, pd, ph, pmin, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    requestDismiss { listener.onDateTimePicked(picked) }
                }
            )
        }
    }

    /**
     * 底部选择弹窗宿主：透明全屏 Dialog，禁用系统窗口动画，
     * 遮罩淡入淡出 + 卡片上滑 / 下滑收起动画统一由 [MiuixPickerSheetFrame] 驱动。
     */
    private fun showPickerSheet(
        context: Context,
        content: @Composable (requestDismiss: (afterDismiss: () -> Unit) -> Unit) -> Unit
    ) {
        val dialog = MiuixPickerSheetDialog(context)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixPickerSheetFrame(onClosed = { dialog.dismiss() }) { requestDismiss ->
                        content(requestDismiss)
                    }
                }
            }
        }
        dialog.setContentView(composeView)
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            // 系统窗口动画全部关闭，进场 / 退场只走 Compose 动画
            window.setWindowAnimations(0)
            @Suppress("DEPRECATION")
            window.setStatusBarColor(android.graphics.Color.TRANSPARENT)
            @Suppress("DEPRECATION")
            window.setNavigationBarColor(android.graphics.Color.TRANSPARENT)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
        dialog.show()
    }

    /**
     * COUI 原生底部选择面板宿主：绕过 MIUIX `MiuixPickerSheetFrame`，
     * 直接挂载常驻 `CouiBottomSheet` 并在退场动画完成后销毁透明宿主 Dialog。
     */
    private fun showCouiSheetDialog(
        context: Context,
        content: @Composable (
            visibleState: MutableState<Boolean>,
            requestClose: (afterDismiss: () -> Unit) -> Unit
        ) -> Unit
    ) {
        val dialog = MiuixPickerSheetDialog(context)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    val visibleState = remember { mutableStateOf(false) }
                    var hasOpened by remember { mutableStateOf(false) }
                    var closed by remember { mutableStateOf(false) }
                    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

                    val requestClose: (afterDismiss: () -> Unit) -> Unit = { afterDismiss ->
                        if (!closed && visibleState.value) {
                            pendingAction = afterDismiss
                            visibleState.value = false
                        }
                    }

                    LaunchedEffect(Unit) {
                        visibleState.value = true
                        hasOpened = true
                    }
                    LaunchedEffect(visibleState.value, hasOpened) {
                        if (hasOpened && !visibleState.value && !closed) {
                            closed = true
                            delay(320L)
                            dialog.dismiss()
                            pendingAction?.invoke()
                            pendingAction = null
                        }
                    }

                    content(visibleState, requestClose)
                }
            }
        }
        dialog.setContentView(composeView)
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            window.setWindowAnimations(0)
            @Suppress("DEPRECATION")
            window.setStatusBarColor(android.graphics.Color.TRANSPARENT)
            @Suppress("DEPRECATION")
            window.setNavigationBarColor(android.graphics.Color.TRANSPARENT)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
        dialog.show()
    }
}

/**
 * 继承 ComponentDialog 以提供 ViewTreeLifecycleOwner / OnBackPressedDispatcherOwner，
 * ComposeView 才能正常挂载并支持 BackHandler。
 */
private class MiuixPickerSheetDialog(context: Context) : ComponentDialog(context, R.style.Theme_BudgetApp_PickerSheet)

private val PickerSheetHyperOsEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * 弹窗进出场动画容器：半透明遮罩与卡片为兄弟节点；
 * 进场 = 遮罩淡入 + 卡片自底部上滑；收起 = 遮罩淡出 + 卡片下滑至屏幕外，动画结束后再关闭 Dialog。
 */
@Composable
private fun MiuixPickerSheetFrame(
    onClosed: () -> Unit,
    content: @Composable (requestDismiss: (afterDismiss: () -> Unit) -> Unit) -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scrimAlpha = remember { Animatable(0f) }
    val sheetOffsetY = remember { Animatable(with(density) { 600.dp.toPx() }) }
    var sheetHeightPx by remember { mutableFloatStateOf(with(density) { 600.dp.toPx() }) }
    var isClosing by remember { mutableStateOf(false) }
    val scrimMax = 0.42f

    // 统一关闭入口：先播放收起动画（遮罩淡出 + 卡片下滑），结束后关闭弹窗并执行后续动作
    val requestDismiss: (afterDismiss: () -> Unit) -> Unit = { afterDismiss ->
        if (!isClosing) {
            isClosing = true
            scope.launch {
                launch { scrimAlpha.animateTo(0f, tween(220, easing = PickerSheetHyperOsEase)) }
                sheetOffsetY.animateTo(sheetHeightPx, tween(260, easing = PickerSheetHyperOsEase))
                onClosed()
                afterDismiss()
            }
        }
    }

    // 系统返回键 / 手势返回同样走收起动画
    BackHandler(enabled = !isClosing) { requestDismiss {} }

    LaunchedEffect(Unit) {
        launch { scrimAlpha.animateTo(scrimMax, tween(220)) }
        launch { sheetOffsetY.animateTo(0f, tween(280, easing = PickerSheetHyperOsEase)) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 遮罩：与弹窗卡片为兄弟节点，点击遮罩取消
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha.value.coerceIn(0f, 0.45f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { requestDismiss {} }
                )
        )

        // 底部圆角弹窗卡片
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                .graphicsLayer { translationY = sheetOffsetY.value }
        ) {
            content(requestDismiss)
        }
    }
}

@Composable
private fun MiuixDatePickerSheetContent(
    initialYear: Int,
    initialMonth: Int,
    initialDay: Int,
    onCancel: () -> Unit,
    onConfirm: (Int, Int, Int) -> Unit
) {
    val hostView = LocalView.current
    var year by remember { mutableIntStateOf(initialYear) }
    var month by remember { mutableIntStateOf(initialMonth) }
    val maxDay = remember(year, month) { YearMonth.of(year, month).lengthOfMonth() }
    var day by remember { mutableIntStateOf(initialDay.coerceIn(1, maxDay)) }
    if (day > maxDay) {
        day = maxDay
    }

    val previewText = remember(year, month, day) {
        try {
            val d = LocalDate.of(year, month, day.coerceIn(1, maxDay))
            d.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA))
        } catch (_: Exception) {
            "${year}年${month}月${day}日"
        }
    }

    val isDark = MiuixTheme.isDark
    val baseScheme = MiuixTheme.colorScheme
    val sheetBg = if (MiuixTheme.isCoui) {
        CouiSheetDefaults.colors(isDark).surface
    } else if (isDark) {
        baseScheme.surfaceContainerHigh
    } else {
        baseScheme.surfaceContainer
    }
    MiuixSubPageCard(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            cornerRadius = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(sheetBg)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            Text(
                text = "选择日期",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = previewText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(18.dp))

            val pickerTextStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (MiuixTheme.isCoui) Modifier.couiPickerSelectionLines(CouiTheme.colorScheme.outlineVariant)
                            else Modifier
                        ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NumberPicker(
                        value = year,
                        onValueChange = {
                            year = it
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                        },
                        range = 2000..2050,
                        label = { "${it}年" },
                        wrapAround = false,
                        textStyle = pickerTextStyle,
                        itemHeight = 42.dp,
                        modifier = Modifier.weight(1.35f)
                    )
                    NumberPicker(
                        value = month,
                        onValueChange = {
                            month = it
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                        },
                        range = 1..12,
                        label = { "${it}月" },
                        wrapAround = true,
                        textStyle = pickerTextStyle,
                        itemHeight = 42.dp,
                        modifier = Modifier.weight(1f)
                    )
                    NumberPicker(
                        value = day.coerceIn(1, maxDay),
                        onValueChange = {
                            day = it
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                        },
                        range = 1..maxDay,
                        label = { "${it}日" },
                        wrapAround = true,
                        textStyle = pickerTextStyle,
                        itemHeight = 42.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MiuixGlassTextButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                MiuixGlassTextButton(
                    text = "确定",
                    onClick = {
                        com.example.budgetapp.util.HapticUtils.confirm(hostView, com.example.budgetapp.util.HapticUtils.Scope.PICKER)
                        onConfirm(year, month, day.coerceIn(1, maxDay))
                    },
                    modifier = Modifier.weight(1f),
                    primary = true
                )
            }
            }
        }
}

@Composable
private fun MiuixTimePickerSheetContent(
    initialHour: Int,
    initialMinute: Int,
    onCancel: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val hostView = LocalView.current
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }

    val previewText = remember(hour, minute) {
        String.format(Locale.CHINA, "%02d:%02d", hour, minute)
    }

    val isDark = MiuixTheme.isDark
    val baseScheme = MiuixTheme.colorScheme
    val sheetBg = if (MiuixTheme.isCoui) {
        CouiSheetDefaults.colors(isDark).surface
    } else if (isDark) {
        baseScheme.surfaceContainerHigh
    } else {
        baseScheme.surfaceContainer
    }
    MiuixSubPageCard(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            cornerRadius = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(sheetBg)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            Text(
                text = "选择时间",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = previewText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(18.dp))

            val pickerTextStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (MiuixTheme.isCoui) Modifier.couiPickerSelectionLines(CouiTheme.colorScheme.outlineVariant)
                            else Modifier
                        ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NumberPicker(
                        value = hour,
                        onValueChange = {
                            hour = it
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                        },
                        range = 0..23,
                        label = { String.format(Locale.CHINA, "%02d 时", it) },
                        wrapAround = true,
                        textStyle = pickerTextStyle,
                        itemHeight = 42.dp,
                        modifier = Modifier.weight(1f)
                    )
                    NumberPicker(
                        value = minute,
                        onValueChange = {
                            minute = it
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                        },
                        range = 0..59,
                        label = { String.format(Locale.CHINA, "%02d 分", it) },
                        wrapAround = true,
                        textStyle = pickerTextStyle,
                        itemHeight = 42.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MiuixGlassTextButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                MiuixGlassTextButton(
                    text = "确定",
                    onClick = {
                        com.example.budgetapp.util.HapticUtils.confirm(hostView, com.example.budgetapp.util.HapticUtils.Scope.PICKER)
                        onConfirm(hour, minute)
                    },
                    modifier = Modifier.weight(1f),
                    primary = true
                )
            }
            }
        }
}

@Composable
private fun MiuixDateTimePickerSheetContent(
    initialYear: Int,
    initialMonth: Int,
    initialDay: Int,
    initialHour: Int,
    initialMinute: Int,
    onCancel: () -> Unit,
    onConfirm: (year: Int, month: Int, day: Int, hour: Int, minute: Int) -> Unit
) {
    val hostView = LocalView.current
    var year by remember { mutableIntStateOf(initialYear.coerceIn(2000, 2050)) }
    var month by remember { mutableIntStateOf(initialMonth.coerceIn(1, 12)) }
    val maxDay = remember(year, month) { YearMonth.of(year, month).lengthOfMonth() }
    var day by remember { mutableIntStateOf(initialDay.coerceIn(1, maxDay)) }
    if (day > maxDay) day = maxDay
    var hour by remember { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var minute by remember { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }
    var tabIndex by remember { mutableIntStateOf(0) }

    val previewText = remember(year, month, day, hour, minute) {
        val d = try {
            LocalDate.of(year, month, day.coerceIn(1, maxDay))
                .format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA))
        } catch (_: Exception) {
            "${year}年${month}月${day}日"
        }
        String.format(Locale.CHINA, "%s %02d:%02d", d, hour, minute)
    }

    val isDark = MiuixTheme.isDark
    val baseScheme = MiuixTheme.colorScheme
    val sheetBg = if (MiuixTheme.isCoui) {
        CouiSheetDefaults.colors(isDark).surface
    } else if (isDark) {
        baseScheme.surfaceContainerHigh
    } else {
        baseScheme.surfaceContainer
    }
    MiuixSubPageCard(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            cornerRadius = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(sheetBg)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "选择日期与时间",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = previewText,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(modifier = Modifier.height(14.dp))

                MiuixSlidingTabRow(
                    tabs = listOf("日期", "时间"),
                    selectedTabIndex = tabIndex,
                    onTabSelected = { tabIndex = it }
                )
                Spacer(modifier = Modifier.height(14.dp))

                val pickerTextStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    if (tabIndex == 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (MiuixTheme.isCoui) Modifier.couiPickerSelectionLines(CouiTheme.colorScheme.outlineVariant)
                                    else Modifier
                                ),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NumberPicker(
                                value = year,
                                onValueChange = {
                                    year = it
                                    com.example.budgetapp.util.HapticUtils.tick(hostView)
                                },
                                range = 2000..2050,
                                label = { "${it}年" },
                                wrapAround = false,
                                textStyle = pickerTextStyle,
                                itemHeight = 42.dp,
                                modifier = Modifier.weight(1.35f)
                            )
                            NumberPicker(
                                value = month,
                                onValueChange = {
                                    month = it
                                    com.example.budgetapp.util.HapticUtils.tick(hostView)
                                },
                                range = 1..12,
                                label = { "${it}月" },
                                wrapAround = true,
                                textStyle = pickerTextStyle,
                                itemHeight = 42.dp,
                                modifier = Modifier.weight(1f)
                            )
                            NumberPicker(
                                value = day.coerceIn(1, maxDay),
                                onValueChange = {
                                    day = it
                                    com.example.budgetapp.util.HapticUtils.tick(hostView)
                                },
                                range = 1..maxDay,
                                label = { "${it}日" },
                                wrapAround = true,
                                textStyle = pickerTextStyle,
                                itemHeight = 42.dp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (MiuixTheme.isCoui) Modifier.couiPickerSelectionLines(CouiTheme.colorScheme.outlineVariant)
                                    else Modifier
                                ),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NumberPicker(
                                value = hour,
                                onValueChange = {
                                    hour = it
                                    com.example.budgetapp.util.HapticUtils.tick(hostView)
                                },
                                range = 0..23,
                                label = { String.format(Locale.CHINA, "%02d 时", it) },
                                wrapAround = true,
                                textStyle = pickerTextStyle,
                                itemHeight = 42.dp,
                                modifier = Modifier.weight(1f)
                            )
                            NumberPicker(
                                value = minute,
                                onValueChange = {
                                    minute = it
                                    com.example.budgetapp.util.HapticUtils.tick(hostView)
                                },
                                range = 0..59,
                                label = { String.format(Locale.CHINA, "%02d 分", it) },
                                wrapAround = true,
                                textStyle = pickerTextStyle,
                                itemHeight = 42.dp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MiuixGlassTextButton(
                        text = "取消",
                        onClick = onCancel,
                        modifier = Modifier.weight(1f)
                    )
                    MiuixGlassTextButton(
                        text = "此刻",
                        onClick = {
                            val now = java.util.Calendar.getInstance()
                            year = now.get(java.util.Calendar.YEAR).coerceIn(2000, 2050)
                            month = now.get(java.util.Calendar.MONTH) + 1
                            day = now.get(java.util.Calendar.DAY_OF_MONTH)
                            hour = now.get(java.util.Calendar.HOUR_OF_DAY)
                            minute = now.get(java.util.Calendar.MINUTE)
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MiuixGlassTextButton(
                        text = "确定",
                        onClick = {
                            com.example.budgetapp.util.HapticUtils.confirm(hostView, com.example.budgetapp.util.HapticUtils.Scope.PICKER)
                            onConfirm(year, month, day.coerceIn(1, maxDay), hour, minute)
                        },
                        modifier = Modifier.weight(1f),
                        primary = true
                    )
                }
            }
        }
}

private val CouiMinPickerDate: LocalDate = LocalDate.of(2000, 1, 1)
private val CouiMaxPickerDate: LocalDate = LocalDate.of(2050, 12, 31)

@Composable
private fun CouiDatePickerSheet(
    visibleState: MutableState<Boolean>,
    initialYear: Int,
    initialMonth: Int,
    initialDay: Int,
    onCancel: () -> Unit,
    onConfirm: (Int, Int, Int) -> Unit
) {
    val hostView = LocalView.current
    val isDark = CouiTheme.isDark
    val backdrop = rememberCouiWindowBackdrop()
    val placement = rememberCouiDialogPlacement()
    var draftDate by remember {
        val maxDay = YearMonth.of(initialYear, initialMonth).lengthOfMonth()
        mutableStateOf(
            LocalDate.of(initialYear, initialMonth, initialDay.coerceIn(1, maxDay))
                .coerceIn(CouiMinPickerDate, CouiMaxPickerDate)
        )
    }

    CouiBottomSheet(
        visible = visibleState,
        onDismissRequest = onCancel,
        placement = placement,
        backdrop = backdrop,
        leadingButton = CouiSheetButton(
            onClick = onCancel,
            label = "取消",
            enabled = visibleState.value
        ),
        trailingButton = CouiSheetButton(
            onClick = {
                HapticUtils.confirm(hostView, HapticUtils.Scope.PICKER)
                onConfirm(draftDate.year, draftDate.monthValue, draftDate.dayOfMonth)
            },
            label = "确定",
            enabled = visibleState.value
        ),
        titleContent = {
            CouiText(
                text = "选择日期",
                kind = CouiTextKind.SheetTitle,
                color = CouiTheme.colorScheme.onSurface
            )
        },
        scrollableContent = false
    ) {
        CalendarPicker(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            value = draftDate,
            onValueChange = { picked ->
                draftDate = picked.coerceIn(CouiMinPickerDate, CouiMaxPickerDate)
                HapticUtils.tick(hostView)
            },
            dark = isDark,
            accent = CouiTheme.colorScheme.accent,
            previousDescription = "上个月",
            nextDescription = "下个月",
            changeMonthDescription = "选择年月",
            yearLabel = "年",
            monthLabel = "月",
            dayLabel = "日",
            minDate = CouiMinPickerDate,
            maxDate = CouiMaxPickerDate,
            today = LocalDate.now(),
            colors = CouiCalendarDefaults.colors(isDark)
        )
    }
}

@Composable
private fun CouiTimePickerSheet(
    visibleState: MutableState<Boolean>,
    initialHour: Int,
    initialMinute: Int,
    onCancel: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val hostView = LocalView.current
    val isDark = CouiTheme.isDark
    val backdrop = rememberCouiWindowBackdrop()
    val placement = rememberCouiDialogPlacement()
    val totalMinutes = remember { mutableIntStateOf(initialHour * 60 + initialMinute) }

    CouiBottomSheet(
        visible = visibleState,
        onDismissRequest = onCancel,
        placement = placement,
        backdrop = backdrop,
        leadingButton = CouiSheetButton(
            onClick = onCancel,
            label = "取消",
            enabled = visibleState.value
        ),
        trailingButton = CouiSheetButton(
            onClick = {
                HapticUtils.confirm(hostView, HapticUtils.Scope.PICKER)
                onConfirm(totalMinutes.intValue / 60, totalMinutes.intValue % 60)
            },
            label = "确定",
            enabled = visibleState.value
        ),
        titleContent = {
            CouiText(
                text = "选择时间",
                kind = CouiTextKind.SheetTitle,
                color = CouiTheme.colorScheme.onSurface
            )
        },
        scrollableContent = false
    ) {
        CouiTimeWheelRow(
            totalMinutes = totalMinutes,
            isDark = isDark,
            onTick = { HapticUtils.tick(hostView) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun CouiDateTimePickerSheet(
    visibleState: MutableState<Boolean>,
    initialYear: Int,
    initialMonth: Int,
    initialDay: Int,
    initialHour: Int,
    initialMinute: Int,
    onCancel: () -> Unit,
    onConfirm: (year: Int, month: Int, day: Int, hour: Int, minute: Int) -> Unit
) {
    val hostView = LocalView.current
    val isDark = CouiTheme.isDark
    val backdrop = rememberCouiWindowBackdrop()
    val placement = rememberCouiDialogPlacement()
    val clampedYear = initialYear.coerceIn(2000, 2050)
    val clampedMonth = initialMonth.coerceIn(1, 12)
    val maxDay = YearMonth.of(clampedYear, clampedMonth).lengthOfMonth()
    var draftDate by remember {
        mutableStateOf(
            LocalDate.of(clampedYear, clampedMonth, initialDay.coerceIn(1, maxDay))
                .coerceIn(CouiMinPickerDate, CouiMaxPickerDate)
        )
    }
    val totalMinutes = remember {
        mutableIntStateOf(initialHour.coerceIn(0, 23) * 60 + initialMinute.coerceIn(0, 59))
    }
    var tabIndex by remember { mutableIntStateOf(0) }

    val previewText = remember(draftDate, totalMinutes.intValue) {
        val dateStr = draftDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA))
        String.format(Locale.CHINA, "%s %02d:%02d", dateStr, totalMinutes.intValue / 60, totalMinutes.intValue % 60)
    }

    CouiBottomSheet(
        visible = visibleState,
        onDismissRequest = onCancel,
        placement = placement,
        backdrop = backdrop,
        leadingButton = CouiSheetButton(
            onClick = onCancel,
            label = "取消",
            enabled = visibleState.value
        ),
        trailingButton = CouiSheetButton(
            onClick = {
                HapticUtils.confirm(hostView, HapticUtils.Scope.PICKER)
                onConfirm(
                    draftDate.year,
                    draftDate.monthValue,
                    draftDate.dayOfMonth,
                    totalMinutes.intValue / 60,
                    totalMinutes.intValue % 60
                )
            },
            label = "确定",
            enabled = visibleState.value
        ),
        titleContent = {
            CouiText(
                text = "选择日期与时间",
                kind = CouiTextKind.SheetTitle,
                color = CouiTheme.colorScheme.onSurface
            )
        },
        scrollableContent = false
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CouiText(
                text = previewText,
                kind = CouiTextKind.ItemSummary,
                color = CouiTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            CouiSegmentedControl(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                labels = listOf("日期", "时间"),
                selectedIndex = tabIndex,
                onSelected = { tabIndex = it },
                dark = isDark
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (tabIndex == 0) {
                CalendarPicker(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    value = draftDate,
                    onValueChange = { picked ->
                        draftDate = picked.coerceIn(CouiMinPickerDate, CouiMaxPickerDate)
                        HapticUtils.tick(hostView)
                    },
                    dark = isDark,
                    accent = CouiTheme.colorScheme.accent,
                    previousDescription = "上个月",
                    nextDescription = "下个月",
                    changeMonthDescription = "选择年月",
                    yearLabel = "年",
                    monthLabel = "月",
                    dayLabel = "日",
                    minDate = CouiMinPickerDate,
                    maxDate = CouiMaxPickerDate,
                    today = LocalDate.now(),
                    colors = CouiCalendarDefaults.colors(isDark)
                )
            } else {
                CouiTimeWheelRow(
                    totalMinutes = totalMinutes,
                    isDark = isDark,
                    onTick = { HapticUtils.tick(hostView) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            CouiButton(
                onClick = {
                    val now = java.util.Calendar.getInstance()
                    draftDate = LocalDate.now().coerceIn(CouiMinPickerDate, CouiMaxPickerDate)
                    totalMinutes.intValue = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 +
                        now.get(java.util.Calendar.MINUTE)
                    HapticUtils.tick(hostView)
                },
                style = CouiButtonStyle.Secondary,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                CouiText(text = "此刻", kind = CouiTextKind.Button)
            }
        }
    }
}

@Composable
private fun CouiTimeWheelRow(
    totalMinutes: androidx.compose.runtime.MutableIntState,
    isDark: Boolean,
    onTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val twoDigits: (Int) -> String = { String.format(Locale.CHINA, "%02d", it) }
    val wheelColors = CouiPickerDefaults.wheelColors(isDark)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier
                .couiPickerSelectionLines(CouiTheme.colorScheme.outlineVariant)
                .padding(vertical = CouiPickerDefaults.padding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WheelPicker(
                modifier = Modifier.weight(1f),
                value = totalMinutes.intValue / 60,
                onValueChange = { hour ->
                    totalMinutes.intValue = hour * 60 + totalMinutes.intValue % 60
                    onTick()
                },
                valueRange = 0..23,
                label = "时",
                dark = isDark,
                formatter = twoDigits,
                colors = wheelColors,
                visualWidth = 76.dp,
                visualAlignment = Alignment.End
            )
            WheelPicker(
                modifier = Modifier.weight(1f),
                value = totalMinutes.intValue % 60,
                onValueChange = { minute ->
                    totalMinutes.intValue = (totalMinutes.intValue / 60) * 60 + minute
                    onTick()
                },
                valueRange = 0..59,
                label = "分",
                dark = isDark,
                formatter = twoDigits,
                colors = wheelColors,
                visualWidth = 76.dp,
                visualAlignment = Alignment.Start
            )
        }
    }
}

