package com.example.budgetapp.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.layout.Scaffold as CouiScaffold
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardColors as MiuixCardColors
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface

/** 跨引擎卡片配色（COUI 下由语义色板提供，Miuix 下转换回 Miuix CardColors）。 */
class CardColors internal constructor(
    internal val color: Color,
    internal val contentColor: Color
)

object CardDefaults {
    val CornerRadius: Dp = 16.dp
    val InsideMargin: PaddingValues = PaddingValues(0.dp)

    @Composable
    fun defaultColors(
        color: Color = Color.Unspecified,
        contentColor: Color = Color.Unspecified
    ): CardColors {
        val scheme = BookaTheme.colorScheme
        return CardColors(
            color = if (color == Color.Unspecified) scheme.surfaceContainer else color,
            contentColor = if (contentColor == Color.Unspecified) scheme.onSurface else contentColor
        )
    }
}

/**
 * 跨引擎卡片：Miuix 下使用原生 Card；COUI 下使用 COUI 圆角卡片表面与统一 16dp 圆角、
 * 保持与 Miuix Card 完全一致的内边距/尺寸，不改变任何页面布局。
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardDefaults.CornerRadius,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    colors: CardColors = CardDefaults.defaultColors(),
    content: @Composable ColumnScope.() -> Unit
) {
    if (!BookaTheme.isCoui) {
        val miuixColors: MiuixCardColors = MiuixCardDefaults.defaultColors(
            color = colors.color,
            contentColor = colors.contentColor
        )
        MiuixCard(
            modifier = modifier,
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = miuixColors,
            content = content
        )
    } else {
        // 仅提供 COUI 官方 LocalCouiContentColor，清空 LocalBookaContentColor 避免嵌套按钮/槽位被外层卡片色覆盖。
        CompositionLocalProvider(
            LocalCouiContentColor provides colors.contentColor,
            LocalBookaContentColor provides Color.Unspecified
        ) {
            val shape = if (cornerRadius == CardDefaults.CornerRadius) {
                CouiPageDefaults.shape
            } else {
                remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
            }
            Column(
                modifier = modifier
                    .clip(shape)
                    .background(colors.color)
                    .padding(insideMargin),
                content = content
            )
        }
    }
}

/** 跨引擎 Scaffold：COUI 下始终使用 COUI 官方 Scaffold（自动提供正文背景源给 COUI 顶栏/底栏/FAB）。 */
@Composable
fun Scaffold(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    topBar: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    if (!BookaTheme.isCoui) {
        MiuixScaffold(
            modifier = modifier,
            topBar = topBar ?: {},
            bottomBar = bottomBar,
            floatingActionButton = floatingActionButton,
            containerColor = containerColor,
            content = content
        )
    } else {
        val bg = if (containerColor == Color.Unspecified) CouiPageDefaults.themeColors().background else containerColor
        CouiScaffold(
            modifier = modifier.fillMaxSize(),
            topBar = topBar ?: {},
            bottomBar = bottomBar,
            containerColor = bg,
            floatingActionButton = { floatingActionButton() },
            content = content
        )
    }
}

@Composable
fun Surface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(0.dp),
    color: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    content: @Composable () -> Unit
) {
    if (!BookaTheme.isCoui) {
        MiuixSurface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = contentColor,
            content = content
        )
    } else {
        val couiScheme = CouiTheme.colorScheme
        val bg = if (color == Color.Unspecified) couiScheme.card else color
        val fg = if (contentColor == Color.Unspecified) couiScheme.onSurface else contentColor
        CompositionLocalProvider(
            LocalCouiContentColor provides fg,
            LocalBookaContentColor provides Color.Unspecified
        ) {
            Box(
                modifier = modifier
                    .clip(shape)
                    .background(bg)
            ) {
                content()
            }
        }
    }
}

/** 设置页搜索空态/提示用的基础信息组件：COUI 下直接使用官方 Item + CouiTextKind。 */
@Composable
fun BasicComponent(
    title: String,
    summary: String? = null,
    modifier: Modifier = Modifier,
    startAction: (@Composable () -> Unit)? = null
) {
    if (BookaTheme.isCoui) {
        val colors = CouiPageDefaults.themeColors()
        CouiItem(
            modifier = modifier,
            icon = startAction,
            title = { CouiText(text = title, kind = CouiTextKind.ItemTitle, color = colors.title) },
            summary = if (!summary.isNullOrBlank()) {
                { CouiText(text = summary, kind = CouiTextKind.ItemSummary, color = colors.summary) }
            } else null
        )
        return
    }
    val scheme = BookaTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (startAction != null) {
            startAction()
            Spacer(modifier = Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = BookaTheme.textStyles.headline2, color = scheme.onSurface)
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = BookaTheme.textStyles.footnote1,
                    color = scheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}