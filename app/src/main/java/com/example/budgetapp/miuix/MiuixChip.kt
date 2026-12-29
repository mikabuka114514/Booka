package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme

/**
 * 全项目统一的可选中胶囊 / Chip：
 * 使用 MiuixTheme 主色与容器色，替代各页面各自的 RoundedCornerShape + background + clickable 手写实现。
 * 支持可选前置图标与可选描边，覆盖快捷芯片、分类芯片、标签芯片等形态。
 */
@Composable
fun MiuixSelectableChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedContainerColor: Color = MiuixTheme.colorScheme.primary.copy(alpha = 0.16f),
    unselectedContainerColor: Color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
    selectedContentColor: Color = MiuixTheme.colorScheme.primary,
    unselectedContentColor: Color = MiuixTheme.colorScheme.onSurface,
    selectedFontWeight: FontWeight = FontWeight.SemiBold,
    unselectedFontWeight: FontWeight = FontWeight.Normal,
    textStyle: TextStyle = MiuixTheme.textStyles.body2,
    cornerRadius: Dp = 10.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
    borderColor: Color? = null,
    borderWidth: Dp = 0.dp,
    leadingIcon: (@Composable () -> Unit)? = null,
    iconSpacing: Dp = 5.dp,
    contentAlignment: Alignment.Horizontal = Alignment.Start,
    role: Role? = null
) {
    if (MiuixTheme.isCoui) {
        val couiShape = if (cornerRadius >= 999.dp) CouiCapsuleShape else CouiShape(cornerRadius, 2f)
        val container = if (selected) selectedContainerColor else unselectedContainerColor
        val contentTint = if (selected) selectedContentColor else unselectedContentColor
        val source = remember { MutableInteractionSource() }
        val interactionModifier = if (role != null) {
            Modifier.selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                role = role,
                onClick = onClick
            )
        } else {
            Modifier.clickable(
                interactionSource = source,
                indication = null,
                onClick = onClick
            )
        }
        val chipModifier = modifier
            .clip(couiShape)
            .background(container)
            .then(
                if (borderColor != null && borderWidth > 0.dp) {
                    Modifier.border(width = borderWidth, color = borderColor, shape = couiShape)
                } else {
                    Modifier
                }
            )
            // 官方 CouiChip 文档明确仅用于静态 FlowRow 历史标签（不保留选中态，按住拖动会跟手形变并接管手势），
            // 放在横向 LazyRow / horizontalScroll 内会干扰滑动；此处改用 COUI 胶囊轮廓 + 列表按压遮罩。
            .couiButtonFeedback(CouiTheme.isDark, source, enabled = true, list = true)
            .then(interactionModifier)
            .padding(contentPadding)
        Row(
            modifier = chipModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                space = if (leadingIcon != null) iconSpacing else 0.dp,
                alignment = contentAlignment
            )
        ) {
            leadingIcon?.invoke()
            Text(
                text = text,
                style = textStyle,
                fontWeight = if (selected) selectedFontWeight else unselectedFontWeight,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val shape = RoundedCornerShape(cornerRadius)
    val interactionModifier = if (role != null) {
        Modifier.selectable(selected = selected, role = role, onClick = onClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    val chipModifier = modifier
        .clip(shape)
        .background(if (selected) selectedContainerColor else unselectedContainerColor)
        .then(
            if (borderColor != null && borderWidth > 0.dp) {
                Modifier.border(width = borderWidth, color = borderColor, shape = shape)
            } else {
                Modifier
            }
        )
        .then(interactionModifier)
        .padding(contentPadding)
    Row(
        modifier = chipModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            space = if (leadingIcon != null) iconSpacing else 0.dp,
            alignment = contentAlignment
        )
    ) {
        leadingIcon?.invoke()
        Text(
            text = text,
            style = textStyle,
            fontWeight = if (selected) selectedFontWeight else unselectedFontWeight,
            color = if (selected) selectedContentColor else unselectedContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 统一的内联圆角容器：替代各页面手写的
 * clip(RoundedCornerShape) + background (+ border) (+ clickable) + padding。
 * 用于卡片内部的次级分组、选择框与轻量面板；整页或分组卡片仍使用 MiuixSubPageCard / Card。
 */
@Composable
fun MiuixTonalContainer(
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f),
    cornerRadius: Dp = 14.dp,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(color)
            .then(
                if (borderColor != null) {
                    Modifier.border(width = borderWidth, color = borderColor, shape = shape)
                } else {
                    Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * 统一的小号状态标签（不可点击），替代各页面手写的圆角底 + 小字实现。
 */
@Composable
fun MiuixTagBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    backgroundColor: Color = color.copy(alpha = 0.12f),
    cornerRadius: Dp = 6.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
    fontWeight: FontWeight = FontWeight.Normal,
    fontSize: TextUnit = 11.sp
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(backgroundColor)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
