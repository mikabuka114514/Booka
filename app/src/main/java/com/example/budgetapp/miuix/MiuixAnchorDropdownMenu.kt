package com.example.budgetapp.miuix

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.budgetapp.design.BookaNativeCouiMenu
import com.example.budgetapp.design.BookaTheme
import com.example.budgetapp.design.HorizontalDivider
import com.itos.coui.menu.CouiMenuItem
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassSecondaryPopup
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.layout.CascadingPopupDefaults
import java.util.WeakHashMap

/** 跨引擎记录菜单锚点按钮的窗口坐标，避免在 COUI 模式下读取 miuix-glass 内部属性。 */
private val popupAnchorBounds = WeakHashMap<GlassPopupAnchor, Rect>()

private fun registerPopupAnchorBounds(anchor: GlassPopupAnchor, bounds: Rect) {
    if (bounds.width > 0f && bounds.height > 0f) {
        popupAnchorBounds[anchor] = bounds
    }
}

private fun lookupPopupAnchorBounds(anchor: GlassPopupAnchor): Rect? = popupAnchorBounds[anchor]

/** 同步记录窗口坐标并挂载原版 [glassPopupAnchor]，使 COUI / MIUIX 双引擎菜单都精确锚定到触发按钮。 */
@Composable
internal fun Modifier.trackPopupAnchor(
    anchor: GlassPopupAnchor,
    cornerRadius: Dp = 21.dp,
    floating: Boolean = false
): Modifier = this
    .onGloballyPositioned { coords ->
        if (coords.isAttached) {
            registerPopupAnchorBounds(anchor, coords.boundsInWindow())
        }
    }
    .then(
        if (BookaTheme.isCoui) Modifier
        else Modifier.glassPopupAnchor(anchor, cornerRadius = cornerRadius, floating = floating)
    )

/**
 * 下拉菜单条目：默认点击后关闭菜单并执行 [onClick]；带 [submenu] 的条目点击后以官方二级菜单展开。
 */
data class MiuixMenuEntry(
    val label: String,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val showArrow: Boolean = false,
    val enabled: Boolean = true,
    val closeOnClick: Boolean = true,
    val onClick: () -> Unit = {},
    val submenu: List<MiuixMenuEntry>? = null
)

/**
 * 顶栏锚点下拉菜单：使用 Miuix 官方 [GlassTransformPopup] + [GlassPopupItem]，
 * 菜单由锚点按钮原位变形展开（与明细页「更多」菜单同款动画），背景以页面 backdrop 采样实现真实玻璃模糊；
 * 带 [MiuixMenuEntry.submenu] 的条目通过官方 [GlassSecondaryPopup] 叠加展开二级菜单（一级菜单缩小压暗），
 * 二级菜单 backdrop 按官方 GlassIconDropdownMenu 的做法把页面背景与一级菜单画面合成，模糊不掉背后的一级菜单。
 * 需要放在页面根部的 BoxScope 内调用，避免被锚点所在容器裁剪。
 *
 * @param anchor 锚点按钮的 [GlassPopupAnchor]（按钮需挂 `Modifier.glassPopupAnchor(anchor, ...)`）。
 */
@Composable
fun BoxScope.MiuixAnchorDropdownMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    entries: List<MiuixMenuEntry>,
    maxHeight: Dp = 480.dp,
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) return
    if (BookaTheme.isCoui) {
        CouiAnchorDropdownMenu(
            show = show,
            onDismissRequest = onDismissRequest,
            anchor = anchor,
            entries = entries,
            maxHeight = maxHeight
        )
        return
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val pageBackdrop = LocalMiuixBackdrop.current

    var submenuIndex by remember { mutableStateOf(-1) }
    var submenuPresent by remember { mutableStateOf(false) }
    var submenuAnchor by remember { mutableStateOf(Rect.Zero) }
    var submenuSnapshot by remember { mutableStateOf<MiuixMenuEntry?>(null) }
    val rowBounds = remember { mutableStateMapOf<Int, Rect>() }
    var menuWidth by remember { mutableStateOf(0.dp) }

    val submenuOpen = submenuIndex >= 0
    val submenuEntry = entries.getOrNull(submenuIndex)?.takeIf { !it.submenu.isNullOrEmpty() }
    if (submenuEntry != null) submenuSnapshot = submenuEntry
    val visibleSubmenu = submenuEntry ?: submenuSnapshot

    val arrowTurn = CascadingPopupDefaults.arrowRotation(layoutDirection)
    val submenuArrow = animateFloatAsState(
        targetValue = if (submenuOpen) arrowTurn else 0f,
        animationSpec = CascadingPopupDefaults.arrowSpring(submenuOpen),
        label = "anchorMenuSubmenuArrow"
    )
    val arrowRotation: () -> Float = { submenuArrow.value * (1f - anchor.secondaryBackProgress) }

    val closeAll: () -> Unit = {
        submenuIndex = -1
        onDismissRequest()
    }

    // 二级菜单叠加在一级菜单之上：录制一级菜单画面并与页面 backdrop 合成，
    // 让二级菜单的玻璃同时模糊到页面内容与背后的一级菜单（官方 GlassIconDropdownMenu 同款做法）。
    val secondaryActive = (show && submenuOpen) || submenuPresent
    val primaryBackdrop = if (secondaryActive && LocalMiuixBlurActive.current) rememberLayerBackdrop() else null
    val secondaryBackdrop: Backdrop? = if (primaryBackdrop != null) {
        remember(pageBackdrop, primaryBackdrop) {
            object : Backdrop {
                override val isCoordinatesDependent = true
                override val offsetResidualX: Float get() = pageBackdrop?.offsetResidualX ?: 0f
                override val offsetResidualY: Float get() = pageBackdrop?.offsetResidualY ?: 0f
                override fun DrawScope.drawBackdrop(
                    density: Density,
                    coordinates: LayoutCoordinates?,
                    layerBlock: (GraphicsLayerScope.() -> Unit)?,
                    downscaleFactor: Float
                ) {
                    if (pageBackdrop != null) {
                        with(pageBackdrop) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
                    }
                    with(primaryBackdrop) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
                }
            }
        }
    } else {
        pageBackdrop
    }

    Box(
        modifier = Modifier.matchParentSize().then(
            if (primaryBackdrop != null) Modifier.miuixLayerBackdrop(primaryBackdrop) else Modifier
        )
    ) {
        GlassTransformPopup(
            show = show,
            onDismissRequest = { closeAll() },
            anchor = anchor,
            backdrop = pageBackdrop,
            anchorContent = {},
            modifier = modifier,
            stacked = submenuOpen,
            sizing = GlassPopupSizing(maxHeight = maxHeight),
            horizontalAlignment = Alignment.End,
            onMeasured = { menuWidth = with(density) { it.width.toDp() } }
        ) {
            entries.forEachIndexed { index, entry ->
                if (!entry.submenu.isNullOrEmpty()) {
                    GlassPopupItem(
                        text = entry.label,
                        icon = entry.icon,
                        onClick = {
                            if (!submenuPresent) {
                                submenuAnchor = rowBounds[index] ?: Rect.Zero
                                submenuPresent = true
                                submenuIndex = index
                            }
                        },
                        modifier = Modifier.onGloballyPositioned {
                            if (!submenuPresent) rowBounds[index] = it.boundsInWindow()
                        },
                        enabled = entry.enabled,
                        showArrow = true,
                        arrowRotation = arrowRotation
                    )
                } else {
                    GlassPopupItem(
                        text = entry.label,
                        icon = entry.icon,
                        onClick = {
                            entry.onClick()
                            if (entry.closeOnClick) closeAll()
                        },
                        enabled = entry.enabled,
                        selected = entry.selected,
                        showArrow = entry.showArrow
                    )
                }
            }
        }
        GlassSecondaryPopup(
            show = show && submenuOpen,
            onDismissRequest = { submenuIndex = -1 },
            anchorBounds = submenuAnchor,
            backdrop = secondaryBackdrop,
            materialAnchor = anchor,
            sizing = GlassPopupSizing(
                minWidth = if (menuWidth > 0.dp) menuWidth else GlassPopupDefaults.MinWidth,
                maxHeight = maxHeight
            ),
            onDismissFinished = { submenuPresent = false }
        ) {
            val header = visibleSubmenu
            if (header != null) {
                GlassPopupItem(
                    text = header.label,
                    icon = header.icon,
                    onClick = { submenuIndex = -1 },
                    showArrow = true,
                    arrowRotation = arrowRotation
                )
                HorizontalDivider(
                    modifier = Modifier.padding(
                        horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                        vertical = GlassPopupDefaults.DividerPaddingVertical
                    ),
                    thickness = GlassPopupDefaults.DividerThickness
                )
                header.submenu.orEmpty().forEach { sub ->
                    GlassPopupItem(
                        text = sub.label,
                        icon = sub.icon,
                        selected = sub.selected,
                        enabled = sub.enabled,
                        onClick = {
                            sub.onClick()
                            if (sub.closeOnClick) closeAll()
                        }
                    )
                }
            }
        }
    }
}
@Composable
private fun BoxScope.CouiAnchorDropdownMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    entries: List<MiuixMenuEntry>,
    maxHeight: Dp
) {
    // 映射为 COUI 官方 Menu + CouiMenuItem（原生两级子菜单、背景模糊、投影与退场动画），
    // 按官方「按钮菜单」契约省略 anchor，并用与触发按钮窗口坐标一致的 Box 包裹 Menu 使其精确对齐按钮。
    val density = LocalDensity.current
    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
    val actionMap = remember(entries) {
        val map = LinkedHashMap<String, MiuixMenuEntry>()
        entries.forEachIndexed { idx, entry ->
            map["p_$idx"] = entry
            entry.submenu?.forEachIndexed { sIdx, sub ->
                map["s_${idx}_$sIdx"] = sub
            }
        }
        map
    }
    val couiItems = remember(entries) {
        entries.mapIndexed { idx, entry ->
            val children = entry.submenu?.mapIndexed { sIdx, sub ->
                CouiMenuItem(
                    value = "s_${idx}_$sIdx",
                    text = sub.label,
                    icon = sub.icon,
                    selected = sub.selected,
                    enabled = sub.enabled
                )
            }
            CouiMenuItem(
                value = "p_$idx",
                text = entry.label,
                icon = entry.icon,
                selected = entry.selected,
                enabled = entry.enabled,
                children = children.orEmpty()
            )
        }
    }
    val anchorRect = remember(show, anchor) { lookupPopupAnchorBounds(anchor) } ?: lookupPopupAnchorBounds(anchor)
    val hasValidAnchor = anchorRect != null && anchorRect.width > 0f && anchorRect.height > 0f
    Box(
        modifier = Modifier
            .matchParentSize()
            .onGloballyPositioned { rootTopLeft = it.boundsInWindow().topLeft }
    ) {
        val anchorBoxModifier = if (hasValidAnchor && anchorRect != null) {
            val wDp = with(density) { anchorRect.width.toDp() }
            val hDp = with(density) { anchorRect.height.toDp() }
            Modifier
                .offset {
                    IntOffset(
                        (anchorRect.left - rootTopLeft.x).roundToInt(),
                        (anchorRect.top - rootTopLeft.y).roundToInt()
                    )
                }
                .size(wDp, hDp)
        } else {
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 56.dp, end = 12.dp)
                .size(42.dp)
        }
        Box(modifier = anchorBoxModifier) {
            BookaNativeCouiMenu(
                expanded = show,
                onDismissRequest = onDismissRequest,
                items = couiItems,
                modifier = Modifier.heightIn(max = maxHeight),
                showSelectionCheckmark = true,
                onItemClick = { clicked ->
                    val entry = actionMap[clicked.value] ?: return@BookaNativeCouiMenu
                    entry.onClick()
                    if (entry.closeOnClick) {
                        onDismissRequest()
                    }
                }
            )
        }
    }
}
