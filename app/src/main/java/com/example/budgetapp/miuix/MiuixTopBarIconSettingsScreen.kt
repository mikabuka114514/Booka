package com.example.budgetapp.miuix

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.MotionPolicy
import com.example.budgetapp.util.TopBarIconItem
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import android.content.Context

private val TopBarCardEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * 设置 → 外观与交互 → 顶栏图标。
 *
 * 按底栏大板块列出各页面，点击展开后可直接开关该页顶栏按钮并调整顺序：
 * 开启的按钮直接显示在顶栏；关闭的按钮会收进该页右上角的「更多」菜单中。
 */
@Composable
internal fun MiuixTopBarIconSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cardAnimMs = MotionPolicy.durationOrZero(context, 280)
    val visiblePages = remember(context) { resolveVisiblePages(context) }
    var expandedPages by remember { mutableStateOf(setOf<TopBarIconPage>()) }

    MiuixAdaptiveScaffold(
        title = "顶栏图标",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "top_bar_icon_intro") {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "开启的按钮会直接显示在对应页面的顶栏；关闭后会收进该页面右上角的「更多」菜单里，仍可随时点击使用。点击板块展开后，可开关按钮并用箭头调整它们在顶栏和「更多」中的顺序。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
            item(key = "top_bar_icon_section_title") {
                SmallTitle(text = "底栏板块")
            }
            visiblePages.forEach { page ->
                item(key = "top_bar_icon_section_${page.key}") {
                    TopBarSectionCard(
                        page = page,
                        expanded = page in expandedPages,
                        animMs = cardAnimMs,
                        onToggleExpanded = {
                            expandedPages = if (page in expandedPages) {
                                expandedPages - page
                            } else {
                                expandedPages + page
                            }
                        }
                    )
                }
            }
            item(key = "top_bar_icon_reset") {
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
        }
    }
}

@Composable
private fun TopBarSectionCard(
    page: TopBarIconPage,
    expanded: Boolean,
    animMs: Int,
    onToggleExpanded: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val state = TopBarIconPrefs.rememberState(page)
    val items = state.orderedItems
    val expandable = items.isNotEmpty()
    val hiddenCount = state.hiddenIds.size
    val summary = when {
        !expandable -> "顶栏固定显示「更多」按钮，暂无可自定义项"
        hiddenCount == 0 -> "${items.size} 个按钮全部直接显示在顶栏"
        else -> "${items.size - hiddenCount} 个显示在顶栏 · $hiddenCount 个收进「更多」"
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(animMs, easing = TopBarCardEase),
        label = "top_bar_expand_${page.key}"
    )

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
                items.forEachIndexed { index, iconItem ->
                    TopBarIconSettingRow(
                        item = iconItem,
                        shown = state.isShown(iconItem.id),
                        canMoveUp = index > 0,
                        canMoveDown = index < items.lastIndex,
                        onShownChange = { checked ->
                            TopBarIconPrefs.setShown(context, page, iconItem.id, checked)
                        },
                        onMove = { delta ->
                            TopBarIconPrefs.moveItem(context, page, iconItem.id, delta)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBarIconSettingRow(
    item: TopBarIconItem,
    shown: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onShownChange: (Boolean) -> Unit,
    onMove: (Int) -> Unit
) {
    val hostView = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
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
                text = if (shown) {
                    "直接显示在顶栏 · ${item.summary}"
                } else {
                    "已收进「更多」菜单 · ${item.summary}"
                },
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        TopBarMoveButton(up = true, enabled = canMoveUp) {
            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
            onMove(-1)
        }
        TopBarMoveButton(up = false, enabled = canMoveDown) {
            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
            onMove(1)
        }
        Spacer(Modifier.width(6.dp))
        Switch(
            checked = shown,
            onCheckedChange = { checked ->
                HapticUtils.toggle(hostView, checked)
                onShownChange(checked)
            }
        )
    }
}

@Composable
private fun TopBarMoveButton(
    up: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val tint = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = if (up) "上移" else "下移",
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        MiuixSymbolIcon(
            symbol = MiuixIcons.Symbol.ArrowDown,
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = if (up) 180f else 0f },
            tint = tint
        )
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