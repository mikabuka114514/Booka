package com.example.budgetapp.miuix

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.MotionPolicy
import com.example.budgetapp.util.TopBarIconItem
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import kotlinx.coroutines.isActive
import com.example.budgetapp.design.Switch
import com.example.budgetapp.design.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import kotlin.math.roundToInt

private val TopBarCardEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

private data class TopBarDropTarget(
    val page: TopBarIconPage,
    val index: Int,
    val indicatorRootY: Float?
)

/**
 * 设置 → 外观与交互 → 顶栏图标。
 *
 * 按底栏大板块列出各页面，点击展开后可直接开关该页顶栏按钮；
 * 按住右侧六点把手可在板块内拖动排序，也可以把按钮拖到其他板块卡片上，移到那个页面的顶栏。
 * 开启的按钮直接显示在顶栏；关闭的按钮会收进该页右上角的「更多」菜单中。
 */
@Composable
internal fun MiuixTopBarIconSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current
    val cardAnimMs = MotionPolicy.durationOrZero(context, 280)
    val visiblePages = remember(context) { resolveVisiblePages(context) }
    val allState = TopBarIconPrefs.rememberAllState()
    var expandedPages by remember { mutableStateOf(setOf<TopBarIconPage>()) }

    val scrollState = rememberScrollState()
    var viewportCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val sectionCoords = remember { mutableMapOf<TopBarIconPage, LayoutCoordinates>() }
    val rowCoords = remember { mutableMapOf<String, LayoutCoordinates>() }

    var dragItemId by remember { mutableStateOf<String?>(null) }
    var dragPointerRootY by remember { mutableFloatStateOf(0f) }
    var dropPage by remember { mutableStateOf<TopBarIconPage?>(null) }
    var dropIndex by remember { mutableIntStateOf(0) }
    var dropIndicatorRootY by remember { mutableFloatStateOf(Float.NaN) }

    val rowGapPx = with(density) { 2.dp.toPx() }

    fun computeTarget(pointerY: Float, dragId: String): TopBarDropTarget? {
        val sections = visiblePages.mapNotNull { page ->
            sectionCoords[page]?.let { page to it.boundsInRoot() }
        }
        if (sections.isEmpty()) return null
        val targetSection = sections.firstOrNull { pointerY < it.second.bottom } ?: sections.last()
        val targetPage = targetSection.first
        val targetSectionRect = targetSection.second
        val targetItems = allState.itemsForPage(targetPage).filter { it.id != dragId }
        val expanded = targetPage in expandedPages
        var index = targetItems.size
        var indicatorY: Float? = null
        if (expanded) {
            for ((i, item) in targetItems.withIndex()) {
                val rect = rowCoords[item.id]?.boundsInRoot() ?: continue
                if (pointerY < rect.center.y) {
                    index = i
                    indicatorY = rect.top - rowGapPx
                    break
                }
            }
            if (indicatorY == null) {
                if (targetItems.isNotEmpty()) {
                    val lastRect = rowCoords[targetItems.last().id]?.boundsInRoot()
                    indicatorY = lastRect?.bottom?.plus(rowGapPx)
                } else {
                    indicatorY = targetSectionRect.bottom - with(density) { 6.dp.toPx() }
                }
            }
        } else {
            index = targetItems.size
            indicatorY = targetSectionRect.bottom
        }
        val dragged = allState.orderedItems.firstOrNull { it.id == dragId }
        if (dragged != null) {
            val sourcePage = allState.assignedPage(dragged)
            val sourceItems = allState.itemsForPage(sourcePage)
            val sourceIndex = sourceItems.indexOfFirst { it.id == dragId }
            if (targetPage == sourcePage && index == sourceIndex) {
                indicatorY = null
            }
        }
        return TopBarDropTarget(targetPage, index, indicatorY)
    }

    fun updateTarget(pointerY: Float) {
        val dragId = dragItemId ?: return
        val target = computeTarget(pointerY, dragId)
        val pageChanged = target != null && target.page != dropPage
        dropPage = target?.page
        dropIndex = target?.index ?: 0
        dropIndicatorRootY = target?.indicatorRootY ?: Float.NaN
        if (pageChanged) {
            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
        }
    }

    fun finishDrag() {
        val id = dragItemId
        if (id != null) {
            val target = dropPage
            val index = dropIndex
            val dragged = allState.orderedItems.firstOrNull { it.id == id }
            if (target != null && dragged != null) {
                val sourcePage = allState.assignedPage(dragged)
                val orderIds = allState.orderedItems.map { it.id }.toMutableList()
                if (orderIds.remove(id)) {
                    val targetIds = allState.orderedItems
                        .filter { it.id != id && allState.assignedPage(it) == target }
                        .map { it.id }
                    val insertAt = index.coerceIn(0, targetIds.size)
                    when {
                        targetIds.isEmpty() -> orderIds.add(id)
                        insertAt >= targetIds.size -> {
                            val anchor = orderIds.indexOf(targetIds.last())
                            if (anchor >= 0) orderIds.add(anchor + 1, id) else orderIds.add(id)
                        }
                        else -> {
                            val anchor = orderIds.indexOf(targetIds[insertAt])
                            if (anchor >= 0) orderIds.add(anchor, id) else orderIds.add(id)
                        }
                    }
                    val pageMap = allState.orderedItems
                        .associate { it.id to allState.assignedPage(it) }
                        .toMutableMap()
                    pageMap[id] = target
                    val movedAcross = target != sourcePage
                    val orderChanged = orderIds != allState.orderedItems.map { it.id }
                    if (movedAcross || orderChanged) {
                        TopBarIconPrefs.setLayout(context, orderIds, pageMap)
                        if (movedAcross) {
                            expandedPages = expandedPages + target
                            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        }
                    }
                }
            }
            dragItemId = null
            dropPage = null
            dropIndicatorRootY = Float.NaN
        }
    }

    fun startDrag(item: TopBarIconItem, pointerRootY: Float) {
        dragItemId = item.id
        dragPointerRootY = pointerRootY
        dropPage = null
        dropIndex = 0
        dropIndicatorRootY = Float.NaN
        HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
        updateTarget(pointerRootY)
    }

    fun onDragDelta(deltaY: Float) {
        if (dragItemId == null) return
        dragPointerRootY += deltaY
        updateTarget(dragPointerRootY)
    }

    // 拖到列表上下边缘时自动滚动，并持续重新计算落点
    LaunchedEffect(dragItemId) {
        if (dragItemId == null) return@LaunchedEffect
        val edge = with(density) { 72.dp.toPx() }
        val speed = with(density) { 9.dp.toPx() }
        while (isActive) {
            withFrameNanos { }
            val viewport = viewportCoords?.boundsInRoot() ?: continue
            val y = dragPointerRootY
            val direction = when {
                y < viewport.top + edge && scrollState.value > 0 -> -1f
                y > viewport.bottom - edge && scrollState.value < scrollState.maxValue -> 1f
                else -> 0f
            }
            if (direction != 0f) {
                val consumed = scrollState.scrollBy(direction * speed)
                if (consumed != 0f) {
                    updateTarget(dragPointerRootY)
                }
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "顶栏图标",
        onBack = onBack
    ) { paddingValues, _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { viewportCoords = it }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .bookaVerticalScroll(scrollState)
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = paddingValues.calculateTopPadding() + 10.dp,
                        bottom = paddingValues.calculateBottomPadding() + 20.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "开启的按钮会直接显示在当前所属页面的顶栏；关闭后会收进该页面右上角的「更多」菜单里，仍可随时点击使用。按住右侧小圆点拖动，可在板块内调整顺序；也可以拖到其他板块卡片上，把按钮移到那个页面的顶栏。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
                SmallTitle(text = "底栏板块")
                visiblePages.forEach { page ->
                    key(page) {
                        val pageItems = allState.itemsForPage(page)
                        TopBarSectionCard(
                            page = page,
                            items = pageItems,
                            shown = { id -> allState.isShown(id) },
                            expanded = page in expandedPages,
                            isDropTarget = dragItemId != null && dropPage == page,
                            animMs = cardAnimMs,
                            draggingItemId = dragItemId,
                            onToggleExpanded = {
                                expandedPages = if (page in expandedPages) {
                                    expandedPages - page
                                } else {
                                    expandedPages + page
                                }
                            },
                            onSectionPositioned = { coords -> sectionCoords[page] = coords },
                            onRowPositioned = { id, coords -> rowCoords[id] = coords },
                            onShownChange = { item, checked ->
                                TopBarIconPrefs.setShown(context, item.id, checked)
                            },
                            onDragStart = { item, rootY -> startDrag(item, rootY) },
                            onDrag = { deltaY -> onDragDelta(deltaY) },
                            onDragEnd = { finishDrag() },
                            onDragCancel = { finishDrag() }
                        )
                    }
                }
                TextButton(
                    text = "全部恢复默认",
                    onClick = {
                        TopBarIconPrefs.resetAll(context)
                        expandedPages = emptySet()
                        MiuixToastHelper.showShort(context, "已恢复默认顶栏图标")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                )
            }

            val indicatorY = dropIndicatorRootY
            if (dragItemId != null && !indicatorY.isNaN()) {
                val viewport = viewportCoords?.boundsInRoot()
                val rootTop = viewportCoords?.positionInRoot()?.y ?: 0f
                val yInViewport = indicatorY - rootTop
                if (viewport != null && yInViewport >= 0f && yInViewport <= viewport.height) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp)
                            .offset { IntOffset(0, (yInViewport - 1.dp.toPx()).roundToInt()) }
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                    )
                }
            }

            val currentDragId = dragItemId
            if (currentDragId != null) {
                val draggedItem = allState.orderedItems.firstOrNull { it.id == currentDragId }
                if (draggedItem != null) {
                    val rootTop = viewportCoords?.positionInRoot()?.y ?: 0f
                    val topPx = dragPointerRootY - rootTop - with(density) { 34.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, topPx.roundToInt()) }
                            .padding(horizontal = 12.dp)
                            .zIndex(10f)
                    ) {
                        TopBarFloatingRow(
                            item = draggedItem,
                            shown = allState.isShown(currentDragId),
                            movingTo = dropPage?.takeIf { it != allState.assignedPage(draggedItem) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBarSectionCard(
    page: TopBarIconPage,
    items: List<TopBarIconItem>,
    shown: (String) -> Boolean,
    expanded: Boolean,
    isDropTarget: Boolean,
    animMs: Int,
    draggingItemId: String?,
    onToggleExpanded: () -> Unit,
    onSectionPositioned: (LayoutCoordinates) -> Unit,
    onRowPositioned: (String, LayoutCoordinates) -> Unit,
    onShownChange: (TopBarIconItem, Boolean) -> Unit,
    onDragStart: (TopBarIconItem, Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val hostView = LocalView.current
    val expandable = items.isNotEmpty()
    val hiddenCount = items.count { !shown(it.id) }
    val summary = when {
        !expandable -> "暂无按钮，可把其他板块的按钮拖到这里"
        hiddenCount == 0 -> "${items.size} 个按钮全部直接显示在顶栏"
        else -> "${items.size - hiddenCount} 个显示在顶栏 · $hiddenCount 个收进「更多」"
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(animMs, easing = TopBarCardEase),
        label = "top_bar_expand_${page.key}"
    )
    val shape = RoundedCornerShape(MiuixSubPageCardCornerRadius)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned(onSectionPositioned)
            .then(
                if (isDropTarget) {
                    Modifier.border(1.5.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.75f), shape)
                } else {
                    Modifier
                }
            )
    ) {
    MiuixSubPageCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(animMs, easing = TopBarCardEase))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (expandable) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = if (expanded) "收起" else "展开"
                        ) {
                            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
                            onToggleExpanded()
                        }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconBadge(page.badgeSymbol(), page.badgeColor())
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = page.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = summary,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            if (expandable) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.ChevronForward,
                    contentDescription = if (expanded) "收起" else "展开",
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = 90f + chevronRotation },
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
        AnimatedVisibility(
            visible = expanded && expandable,
            enter = expandVertically(animationSpec = tween(animMs, easing = TopBarCardEase)) +
                fadeIn(animationSpec = tween(animMs, easing = TopBarCardEase)),
            exit = shrinkVertically(animationSpec = tween(animMs, easing = TopBarCardEase)) +
                fadeOut(animationSpec = tween(animMs, easing = TopBarCardEase))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(0.5.dp)
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                )
                items.forEach { iconItem ->
                    key(iconItem.id) {
                        TopBarIconSettingRow(
                            item = iconItem,
                            shown = shown(iconItem.id),
                            movedFrom = iconItem.homePage.takeIf { it != page },
                            dragging = draggingItemId == iconItem.id,
                            onShownChange = { checked -> onShownChange(iconItem, checked) },
                            onPositioned = { coords -> onRowPositioned(iconItem.id, coords) },
                            onDragStart = { rootY -> onDragStart(iconItem, rootY) },
                            onDrag = onDrag,
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragCancel
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TopBarIconSettingRow(
    item: TopBarIconItem,
    shown: Boolean,
    movedFrom: TopBarIconPage?,
    dragging: Boolean,
    onShownChange: (Boolean) -> Unit,
    onPositioned: (LayoutCoordinates) -> Unit,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val hostView = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned(onPositioned)
            .graphicsLayer { alpha = if (dragging) 0.35f else 1f }
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp)
        ) {
            Text(
                text = item.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = buildString {
                    append(if (shown) "直接显示在顶栏" else "已收进「更多」菜单")
                    if (movedFrom != null) append(" · 来自「${movedFrom.title}」")
                    append(" · ${item.summary}")
                },
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Switch(
            checked = shown,
            onCheckedChange = { checked ->
                HapticUtils.toggle(hostView, checked)
                onShownChange(checked)
            }
        )
        Spacer(Modifier.width(4.dp))
        TopBarDragHandle(
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel
        )
    }
}

@Composable
private fun TopBarDragHandle(
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)
    Box(
        modifier = Modifier
            .size(40.dp)
            .onGloballyPositioned { handleCoords = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val rootY = handleCoords?.localToRoot(offset)?.y ?: return@detectDragGestures
                        currentOnDragStart(rootY)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentOnDrag(dragAmount.y)
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragCancel() }
                )
            }
            .semantics { contentDescription = "按住拖动调整顺序或移动到其他板块" },
        contentAlignment = Alignment.Center
    ) {
        DragDotsIcon(tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

/** 2 列 × 3 行的六点拖拽把手。 */
@Composable
private fun DragDotsIcon(tint: Color) {
    Canvas(modifier = Modifier.size(width = 10.dp, height = 16.dp)) {
        val radius = 1.6.dp.toPx()
        val colGap = 4.4.dp.toPx()
        val rowGap = 5.2.dp.toPx()
        val startX = size.width / 2f - colGap / 2f
        val startY = size.height / 2f - rowGap
        for (row in 0..2) {
            for (col in 0..1) {
                drawCircle(
                    color = tint,
                    radius = radius,
                    center = Offset(startX + col * colGap, startY + row * rowGap)
                )
            }
        }
    }
}

@Composable
private fun TopBarFloatingRow(
    item: TopBarIconItem,
    shown: Boolean,
    movingTo: TopBarIconPage?
) {
    val shape = if (MiuixTheme.isCoui) com.itos.coui.layout.CouiPageDefaults.shape else RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, shape)
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .border(1.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.5f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = if (movingTo != null) {
                    "松手移到「${movingTo.title}」 · ${item.summary}"
                } else if (shown) {
                    "直接显示在顶栏 · ${item.summary}"
                } else {
                    "已收进「更多」菜单 · ${item.summary}"
                },
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(Modifier.width(8.dp))
        DragDotsIcon(tint = MiuixTheme.colorScheme.onSurface)
    }
}

private fun TopBarIconPage.badgeSymbol(): VariableSymbol = when (this) {
    TopBarIconPage.RECORD -> MiuixIcons.Symbol.HomeScreen
    TopBarIconPage.BUDGET -> MiuixIcons.Symbol.Wallet
    TopBarIconPage.ASSETS -> MiuixIcons.Symbol.Layers
    TopBarIconPage.DETAILS -> MiuixIcons.Symbol.Notes
    TopBarIconPage.STATS -> MiuixIcons.Symbol.DigitalStatistics
}

private fun TopBarIconPage.badgeColor(): Color = when (this) {
    TopBarIconPage.RECORD -> Color(0xFF2F7BFF)
    TopBarIconPage.BUDGET -> Color(0xFFFF8F1F)
    TopBarIconPage.ASSETS -> Color(0xFF24B54B)
    TopBarIconPage.DETAILS -> Color(0xFF6B7280)
    TopBarIconPage.STATS -> Color(0xFF7B61FF)
}

private fun resolveVisiblePages(context: Context): List<TopBarIconPage> {
    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    val showBudget = runCatching { prefs.getBoolean("is_budget_enabled", false) }.getOrDefault(false)
    val config = AssistantConfig(context)
    return buildList {
        add(TopBarIconPage.RECORD)
        if (showBudget) add(TopBarIconPage.BUDGET)
        if (config.isAssetsEnabled) add(TopBarIconPage.ASSETS)
        if (config.isDetailsEnabled) add(TopBarIconPage.DETAILS)
        add(TopBarIconPage.STATS)
    }
}