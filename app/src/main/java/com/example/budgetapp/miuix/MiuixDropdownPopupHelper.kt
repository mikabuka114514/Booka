package com.example.budgetapp.miuix

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Spinner
import androidx.activity.ComponentDialog
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.example.budgetapp.R
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CardDefaults
import com.example.budgetapp.design.COUI_DIALOG_DISMISS_WAIT_MS
import com.example.budgetapp.design.CouiSingleChoiceDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.dialog.CouiSingleChoiceItem
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.max

/**
 * 将项目内所有 Spinner 下拉框统一为 Miuix 官方 Card / Text 组合的浮层列表：
 * - 内容自适应宽度 + 左右边缘智能对齐，贴底悬浮窗自动向上弹出
 * - 资产项采用「左图标与名称 + 右弱化余额 + 选中 ✓」分栏排布
 * - 48dp 行高 + 主色选中态圆角高亮 + 锚点缩放淡入动效
 */
private data class DropdownRow(
    val label: String,
    val svgIcon: String?,
    val balanceText: String?
)

object MiuixDropdownPopupHelper {

    private class MiuixDropdownDialog(context: Context) :
        ComponentDialog(context, R.style.Theme_BudgetApp_PickerSheet)

    @SuppressLint("ClickableViewAccessibility")
    @JvmStatic
    fun attach(spinner: Spinner?) {
        if (spinner == null) return
        val touchSlop = ViewConfiguration.get(spinner.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var moved = false

        spinner.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        moved = true
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved && v.isEnabled) {
                        HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
                        show(spinner)
                    }
                    true
                }

                else -> true
            }
        }
    }

    @JvmStatic
    fun show(spinner: Spinner) {
        val adapter = spinner.adapter ?: return
        val count = adapter.count
        if (count <= 0) return

        val context = spinner.context
        val density = context.resources.displayMetrics.density
        val scaledDensity = context.resources.displayMetrics.scaledDensity
        val screenWidth = context.resources.displayMetrics.widthPixels
        val screenHeight = context.resources.displayMetrics.heightPixels
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()

        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val isCurrencyEnabled = prefs.getBoolean("enable_currency", false)
        val decimalFormat = DecimalFormat("#,##0.00")
        val selectedPos = spinner.selectedItemPosition

        // 预测量最长选项宽度，让弹窗宽度自然贴合内容（账本紧凑、资产舒展）
        val titlePaint = Paint().apply {
            textSize = 14.5f * scaledDensity
            typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint().apply {
            textSize = 12.5f * scaledDensity
        }
        var measuredMaxRowWidth = 0f
        val rows = ArrayList<DropdownRow>(count)
        for (i in 0 until count) {
            val item = adapter.getItem(i)
            if (item is AssetAccount) {
                val label = item.name ?: "不关联资产"
                val sym = if (isCurrencyEnabled && !item.currencySymbol.isNullOrEmpty()) item.currencySymbol else ""
                val balanceText = if (item.id != 0) "$sym${decimalFormat.format(item.amount)}" else null
                rows.add(
                    DropdownRow(
                        label = label,
                        svgIcon = item.svgIcon?.takeIf { it.isNotEmpty() },
                        balanceText = balanceText
                    )
                )
                val nameW = titlePaint.measureText(label)
                val iconW = if (!item.svgIcon.isNullOrEmpty()) dp(28).toFloat() else 0f
                val balW = if (balanceText != null) subPaint.measureText(balanceText) + dp(14) else 0f
                val rowW = iconW + nameW + balW + dp(66)
                if (rowW > measuredMaxRowWidth) measuredMaxRowWidth = rowW
            } else {
                val label = item?.toString()?.trim().orEmpty()
                rows.add(DropdownRow(label = label, svgIcon = null, balanceText = null))
                val rowW = titlePaint.measureText(label) + dp(66)
                if (rowW > measuredMaxRowWidth) measuredMaxRowWidth = rowW
            }
        }

        val minWidthPx = max(spinner.width, dp(164))
        val maxWidthPx = (screenWidth - dp(32)).coerceAtMost(dp(300)).coerceAtLeast(minWidthPx)
        val finalWidth = measuredMaxRowWidth.toInt().coerceIn(minWidthPx, maxWidthPx)

        val maxHeightPx = dp(296)
        val listHeightPx = (dp(14) + count * dp(50)).coerceAtMost(maxHeightPx)

        // 智能定位：下方够高则向下展开，否则向上展开；横向按锚点左右半屏对齐
        val loc = IntArray(2)
        spinner.getLocationOnScreen(loc)
        val anchorX = loc[0]
        val anchorY = loc[1]
        val anchorCenterX = anchorX + spinner.width / 2
        val alignRight = anchorCenterX > screenWidth / 2

        val spaceBelow = screenHeight - (anchorY + spinner.height)
        val gap = dp(6)
        val showAbove = spaceBelow < listHeightPx + dp(24) && anchorY > listHeightPx + dp(24)

        val rawX = if (alignRight) (anchorX + spinner.width - finalWidth) else anchorX
        val x = rawX.coerceIn(dp(12), (screenWidth - finalWidth - dp(12)).coerceAtLeast(dp(12)))
        val y = if (showAbove) {
            (anchorY - listHeightPx - gap).coerceAtLeast(dp(24))
        } else {
            anchorY + spinner.height + gap
        }

        val dialog = MiuixDropdownDialog(context)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    if (MiuixTheme.isCoui) {
                        val choiceItems = remember(rows) {
                            rows.mapIndexed { idx, row ->
                                val text = if (!row.balanceText.isNullOrBlank()) {
                                    "${row.label}  ${row.balanceText}"
                                } else {
                                    row.label
                                }
                                CouiSingleChoiceItem(idx, text)
                            }
                        }
                        var couiVisible by remember { mutableStateOf(false) }
                        var closing by remember { mutableStateOf(false) }
                        val hostView = LocalView.current
                        LaunchedEffect(Unit) { couiVisible = true }
                        val requestClose: (Int?) -> Unit = { selectedIdx ->
                            if (!closing) {
                                closing = true
                                selectedIdx?.let { spinner.setSelection(it) }
                                couiVisible = false
                                hostView.postDelayed({
                                    runCatching { if (dialog.isShowing) dialog.dismiss() }
                                }, COUI_DIALOG_DISMISS_WAIT_MS)
                            }
                        }
                        CouiSingleChoiceDialogHost(
                            visible = couiVisible,
                            title = spinner.prompt?.toString()?.takeIf { it.isNotBlank() },
                            items = choiceItems,
                            selectedValue = selectedPos.coerceIn(0, (rows.size - 1).coerceAtLeast(0)),
                            onItemSelected = { index -> requestClose(index) },
                            onDismissRequest = { requestClose(null) }
                        )
                    } else {
                        MiuixDropdownListContent(
                            rows = rows,
                            selectedIndex = selectedPos,
                            widthPx = finalWidth,
                            listHeightPx = listHeightPx,
                            xPx = x,
                            yPx = y,
                            alignRight = alignRight,
                            showAbove = showAbove,
                            onSelect = { index ->
                                spinner.setSelection(index)
                                dialog.dismiss()
                            },
                            onDismiss = { dialog.dismiss() }
                        )
                    }
                }
            }
        }
        dialog.setContentView(composeView)
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            window.setWindowAnimations(0)
            WindowCompat.setDecorFitsSystemWindows(window, false)
        }
        dialog.show()
    }
}

@Composable
private fun MiuixDropdownListContent(
    rows: List<DropdownRow>,
    selectedIndex: Int,
    widthPx: Int,
    listHeightPx: Int,
    xPx: Int,
    yPx: Int,
    alignRight: Boolean,
    showAbove: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val hostView = LocalView.current
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(155)) }

    val widthDp = with(density) { widthPx.toDp() }
    val heightDp = with(density) { (listHeightPx + 14.dp.toPx()).toDp() }
    val xDp = with(density) { xPx.toDp() }
    val yDp = with(density) { yPx.toDp() }
    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        if (selectedIndex > 3) {
            scrollState.scrollTo(((selectedIndex - 2) * with(density) { 50.dp.toPx() }).toInt().coerceAtLeast(0))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Card(
            modifier = Modifier
                .offset(x = xDp, y = yDp)
                .width(widthDp)
                .height(heightDp)
                .graphicsLayer {
                    alpha = enter.value
                    val scale = 0.92f + 0.08f * enter.value
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(
                        if (alignRight) 1f else 0f,
                        if (showAbove) 1f else 0f
                    )
                },
            cornerRadius = 22.dp,
            insideMargin = PaddingValues(7.dp),
            colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainerHigh)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .bookaVerticalScroll(scrollState)
            ) {
                rows.forEachIndexed { index, row ->
                    DropdownRowItem(
                        row = row,
                        selected = index == selectedIndex,
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            onSelect(index)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DropdownRowItem(
    row: DropdownRow,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else ComposeColor.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!row.svgIcon.isNullOrEmpty()) {
            AndroidView(
                factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                update = { iv -> AssetIconHelper.bindSvgIcon(iv, row.svgIcon) },
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = row.label,
            fontSize = 14.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (row.balanceText != null) {
            Text(
                text = row.balanceText,
                fontSize = 12.5.sp,
                color = if (selected) colors.primary.copy(alpha = 0.8f) else colors.onSurfaceVariantSummary,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
        if (selected) {
            Text(
                text = "✓",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}
