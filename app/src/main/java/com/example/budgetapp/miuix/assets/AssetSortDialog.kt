package com.example.budgetapp.miuix.assets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.budgetapp.assets.AssetAccountSortRules
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.bookaVerticalScroll
import com.example.budgetapp.util.HapticUtils
import kotlinx.coroutines.isActive
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import java.util.Locale

private val SortRowHeight = 52.dp
private val SortRowSpacing = 8.dp

/**
 * 资产页「账户排序」弹窗：
 * - 右侧把手按住拖动调整顺序（支持拖到列表上下边缘自动滚动）；
 * - 顶部三个快捷按钮可按金额降序 / 金额升序 / 名称排序一键重排，再继续手动微调；
 * - 点「完成」才把顺序写回数据库（sortOrder），取消/返回不改动现有顺序。
 */
@Composable
internal fun AssetSortDialog(
    show: Boolean,
    accounts: List<AssetAccount>,
    onDismiss: () -> Unit,
    onConfirm: (List<AssetAccount>) -> Unit
) {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val rowHeightPx = with(density) { SortRowHeight.toPx() }
    val rowStepPx = with(density) { (SortRowHeight + SortRowSpacing).toPx() }
    val edgeScrollPx = with(density) { 36.dp.toPx() }
    val scrollSpeedPx = with(density) { 10.dp.toPx() }

    // 每次打开都按传入的当前顺序重新开始；弹窗关闭后状态作废，不会影响已有排序
    val ordered = remember(show) {
        mutableStateListOf<AssetAccount>().also { list ->
            accounts.forEach { account -> list.add(account) }
        }
    }
    var draggingId by remember(show) { mutableStateOf<Int?>(null) }
    var draggingOffsetY by remember(show) { mutableFloatStateOf(0f) }
    val scrollState = remember(show) { ScrollState(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    fun moveDraggedBy(deltaY: Float) {
        val currentId = draggingId ?: return
        draggingOffsetY += deltaY
        var index = ordered.indexOfFirst { it.id == currentId }
        if (index < 0) return
        while (index < ordered.lastIndex && draggingOffsetY > rowStepPx / 2f) {
            val moved = ordered[index]
            ordered[index] = ordered[index + 1]
            ordered[index + 1] = moved
            draggingOffsetY -= rowStepPx
            index++
        }
        while (index > 0 && draggingOffsetY < -rowStepPx / 2f) {
            val moved = ordered[index]
            ordered[index] = ordered[index - 1]
            ordered[index - 1] = moved
            draggingOffsetY += rowStepPx
            index--
        }
    }

    fun applyQuickSort(mode: Int) {
        val sorted = AssetAccountSortRules.sorted(ordered, mode)
        ordered.clear()
        ordered.addAll(sorted)
        draggingId = null
        draggingOffsetY = 0f
        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
    }

    // 拖到列表可视区上下边缘时自动滚动，并同步调整拖动位移，避免长列表拖不到头
    LaunchedEffect(draggingId) {
        if (draggingId == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { }
            val currentId = draggingId ?: break
            if (viewportHeightPx <= 0) continue
            val index = ordered.indexOfFirst { it.id == currentId }
            if (index < 0) continue
            val top = index * rowStepPx - scrollState.value + draggingOffsetY
            val bottom = top + rowHeightPx
            val direction = when {
                top < edgeScrollPx && scrollState.value > 0 -> -1f
                bottom > viewportHeightPx - edgeScrollPx && scrollState.value < scrollState.maxValue -> 1f
                else -> 0f
            }
            if (direction != 0f) {
                val consumed = scrollState.scrollBy(direction * scrollSpeedPx)
                if (consumed != 0f) moveDraggedBy(consumed)
            }
        }
    }

    val sortBodyContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickSortChip(
                    text = "金额降序",
                    modifier = Modifier.weight(1f),
                    onClick = { applyQuickSort(AssetAccountSortRules.SORT_AMOUNT_DESC) }
                )
                QuickSortChip(
                    text = "金额升序",
                    modifier = Modifier.weight(1f),
                    onClick = { applyQuickSort(AssetAccountSortRules.SORT_AMOUNT_ASC) }
                )
                QuickSortChip(
                    text = "按名称",
                    modifier = Modifier.weight(1f),
                    onClick = { applyQuickSort(AssetAccountSortRules.SORT_NAME_ASC) }
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .onSizeChanged { viewportHeightPx = it.height }
                    .bookaVerticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(SortRowSpacing)
            ) {
                ordered.forEach { account ->
                    key(account.id) {
                        val dragging = draggingId == account.id
                        SortRow(
                            account = account,
                            dragging = dragging,
                            modifier = Modifier
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer {
                                    if (dragging) {
                                        translationY = draggingOffsetY
                                        scaleX = 1.015f
                                        scaleY = 1.015f
                                    }
                                },
                            onDragStart = {
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                draggingId = account.id
                                draggingOffsetY = 0f
                            },
                            onDrag = { deltaY -> moveDraggedBy(deltaY) },
                            onDragEnd = {
                                draggingId = null
                                draggingOffsetY = 0f
                            }
                        )
                    }
                }
            }
        }
    }
    val onConfirmSort = {
        HapticUtils.confirm(hostView)
        onConfirm(ordered.toList())
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = show,
            title = "账户排序",
            message = "拖动右侧把手调整顺序，或用下方按钮一键排序",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "完成",
                        onClick = onConfirmSort,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = onDismiss
        ) {
            sortBodyContent()
        }
    } else {
        WindowDialog(
            show = show,
            title = "账户排序",
            summary = "拖动右侧把手调整顺序，或用下方按钮一键排序",
            onDismissRequest = onDismiss
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                sortBodyContent()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "完成",
                        onClick = onConfirmSort,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSortChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .clip(shape)
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .border(0.75.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SortRow(
    account: AssetAccount,
    dragging: Boolean,
    modifier: Modifier = Modifier,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val primary = MiuixTheme.colorScheme.primary
    val shape = RoundedCornerShape(14.dp)
    val name = account.name?.takeIf { it.isNotBlank() } ?: "未命名账户"
    val symbol = if (!account.currencySymbol.isNullOrEmpty()) account.currencySymbol else "¥"
    val amountText = symbol + String.format(Locale.CHINA, "%.2f", AssetAccountSortRules.displayedAmount(account))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SortRowHeight)
            .clip(shape)
            .background(
                if (dragging) primary.copy(alpha = 0.16f)
                else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            )
            .border(
                width = if (dragging) 1.dp else 0.75.dp,
                color = if (dragging) primary.copy(alpha = 0.55f)
                else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                shape = shape
            )
            .padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AssetAccountAvatar(
            account = account,
            size = 32.dp,
            containerColor = MiuixTheme.colorScheme.surfaceContainer
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = name,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = amountText,
            fontSize = 12.5.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = SortRowHeight)
                .pointerInput(account.id) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            DragHandleIcon(tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

/** 三条横线的拖动把手。 */
@Composable
private fun DragHandleIcon(tint: Color) {
    Canvas(modifier = Modifier.size(width = 18.dp, height = 14.dp)) {
        val barHeight = 2.dp.toPx()
        val gap = 4.dp.toPx()
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)
        val startY = (size.height - (barHeight * 3 + gap * 2)) / 2f
        repeat(3) { index ->
            drawRoundRect(
                color = tint,
                topLeft = Offset(0f, startY + index * (barHeight + gap)),
                size = Size(size.width, barHeight),
                cornerRadius = radius
            )
        }
    }
}