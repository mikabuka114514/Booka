package com.example.budgetapp.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.motion.couiScaleVisibility
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.menu.CouiMenuAnchor
import com.itos.coui.menu.CouiMenuDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiNativeMenu
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt

/** COUI 原生弹出菜单入口（保持常驻组合以保留入退场动画、背景模糊与投影）。 */
@Composable
fun <T> BookaNativeCouiMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<CouiMenuItem<T>>,
    onItemClick: (CouiMenuItem<T>) -> Unit,
    modifier: Modifier = Modifier,
    anchor: CouiMenuAnchor? = null,
    showSelectionCheckmark: Boolean = true
) {
    CouiNativeMenu(
        modifier = modifier,
        anchor = anchor,
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        items = items,
        showSelectionCheckmark = showSelectionCheckmark,
        onItemClick = onItemClick
    )
}

/** COUI 菜单行（仅保留给极少数自定义 Popup 内容场景；常规菜单请用 [BookaNativeCouiMenu]）。 */
@Composable
fun BookaMenuRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    showArrow: Boolean = false,
    checkmark: Boolean = false
) {
    val scheme = BookaTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val contentColor = when {
        !enabled -> scheme.disabledOnSurface
        selected -> scheme.primary
        else -> scheme.onSurface
    }
    Row(
        modifier = modifier
            .padding(horizontal = 6.dp)
            .then(
                if (selected) {
                    Modifier
                        .clip(CouiMenuDefaults.itemShape)
                        .background(scheme.primary.copy(alpha = 0.12f))
                } else Modifier
            )
            .defaultMinSize(minHeight = 48.dp)
            .couiButtonFeedback(CouiTheme.isDark, source, enabled, list = true)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                lineHeight = 21.sp,
                maxLines = 1
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    color = if (enabled) scheme.onSurfaceVariantSummary else scheme.disabledOnSurface,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1
                )
            }
        }
        if (selected && checkmark) {
            Spacer(modifier = Modifier.width(8.dp))
            Canvas(modifier = Modifier.size(16.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.2f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.74f)
                    lineTo(size.width * 0.82f, size.height * 0.28f)
                }
                drawPath(
                    path = path,
                    color = scheme.primary,
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        } else if (showArrow) {
            Spacer(modifier = Modifier.width(8.dp))
            CouiIcon(
                modifier = Modifier.size(16.dp),
                imageVector = CouiIcons.Outlined.Next,
                contentDescription = null,
                tint = scheme.onSurfaceVariantSummary
            )
        }
    }
}

/** COUI 风格锚定菜单弹层（替代 Miuix GlassPopup / GlassTransformPopup 的展示层）。 */
@Composable
fun BookaPopupMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect? = null,
    preferAbove: Boolean = false,
    alignEnd: Boolean = true,
    minWidth: Dp = 200.dp,
    maxWidth: Dp = 300.dp,
    maxHeight: Dp = 420.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val motion = rememberCouiScaleVisibility(show)
    if (!motion.isPresent) return
    val scheme = BookaTheme.colorScheme
    val isDark = CouiTheme.isDark
    val density = LocalDensity.current
    val positionProvider = remember(anchorBounds, preferAbove, alignEnd, density) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBoundsArg: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val margin = with(density) { 8.dp.roundToPx() }
                val fallbackTop = with(density) { 96.dp.roundToPx() }
                val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
                val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
                if (anchorBounds != null && anchorBounds.width > 0f) {
                    val x = if (alignEnd) {
                        anchorBounds.right.roundToInt() - popupContentSize.width
                    } else {
                        anchorBounds.left.roundToInt()
                    }
                    val y = if (preferAbove) {
                        anchorBounds.top.roundToInt() - popupContentSize.height - margin
                    } else {
                        anchorBounds.bottom.roundToInt() + margin
                    }
                    return IntOffset(x.coerceIn(margin, maxX), y.coerceIn(margin, maxY))
                }
                val x = if (alignEnd) maxX else margin
                val y = if (preferAbove) maxY else fallbackTop.coerceIn(margin, maxY)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true)
    ) {
        Column(
            modifier = Modifier
                .couiScaleVisibility(motion)
                .widthIn(min = minWidth, max = maxWidth)
                .heightIn(max = maxHeight)
                .clip(CouiMenuDefaults.shape)
                .background(scheme.menuSurface)
                .border(
                    width = 0.5.dp,
                    color = CouiTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.14f else 0.08f),
                    shape = CouiMenuDefaults.shape
                )
                .padding(vertical = 6.dp),
            content = content
        )
    }
}