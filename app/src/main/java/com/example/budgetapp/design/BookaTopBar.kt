package com.example.budgetapp.design

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarScrollBehavior
import com.itos.coui.topappbar.LargeTopAppBar as CouiLargeTopAppBar
import com.itos.coui.topappbar.TopAppBar as CouiTopAppBar
import com.itos.coui.topappbar.TopAppBarButton as CouiTopAppBarButton
import com.itos.coui.topappbar.TopAppBarSurface as CouiTopAppBarSurface
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButton as MiuixGlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole as MiuixDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton as MiuixGlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar as MiuixGlassTopAppBar
import top.yukonga.miuix.kmp.material.EdgeStroke

/** 标记当前是否位于 COUI 顶栏槽位内（保证仅在顶栏背景源有效时调用 TopAppBarButton）。 */
private val LocalBookaInCouiTopBar = compositionLocalOf { false }

enum class GlassDialogButtonRole { Normal, Primary, Destructive }

/**
 * 跨引擎顶栏：
 * - Miuix：使用原生 GlassTopAppBar（OS4 玻璃材质）；
 * - COUI：使用 COUI 官方 TopAppBar（52dp 工具栏高度与 Miuix 折叠高度一致，不改变正文起始位置）。
 */
@Composable
fun GlassTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    progressiveBlur: Boolean = false,
    backdrop: Backdrop? = null,
    largeTitle: String? = null,
    subtitle: String? = null,
    scrollBehavior: ScrollBehavior? = null,
    bandBrush: Brush? = null,
    titleAlpha: (() -> Float)? = null,
    stroke: EdgeStroke? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    showAlternateButtons: Boolean? = null,
    alternateNavigationIcon: (@Composable () -> Unit)? = null,
    alternateActions: (@Composable RowScope.() -> Unit)? = null
) {
    if (!BookaTheme.isCoui) {
        MiuixGlassTopAppBar(
            title = title,
            modifier = modifier,
            contentModifier = contentModifier,
            progressiveBlur = progressiveBlur,
            backdrop = backdrop,
            largeTitle = largeTitle ?: title,
            subtitle = subtitle ?: "",
            scrollBehavior = scrollBehavior,
            bandBrush = bandBrush ?: Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)),
            titleAlpha = titleAlpha ?: { 1f },
            stroke = stroke,
            navigationIcon = navigationIcon ?: {},
            actions = actions,
            showAlternateButtons = showAlternateButtons,
            alternateNavigationIcon = alternateNavigationIcon,
            alternateActions = alternateActions
        )
    } else {
        val useAlternate = showAlternateButtons == true
        val resolvedNavigationIcon = if (useAlternate && alternateNavigationIcon != null) {
            alternateNavigationIcon
        } else {
            navigationIcon
        }
        val resolvedActions = if (useAlternate && alternateActions != null) {
            alternateActions
        } else {
            actions
        }
        if (largeTitle != null || subtitle != null) {
            val titleText = largeTitle ?: title
            val couiColors = CouiTheme.colorScheme
            // 使用 COUI 官方 TopAppBarSurface 绘制渐进模糊底栏，内部使用官方 windowInsets 避让状态栏与横向安全区。
            CouiTopAppBarSurface(
                modifier = modifier.fillMaxWidth()
            ) {
                CompositionLocalProvider(LocalBookaInCouiTopBar provides true) {
                    Row(
                        modifier = Modifier
                            .then(contentModifier)
                            .fillMaxWidth()
                            .windowInsetsPadding(CouiTopAppBarDefaults.windowInsets)
                            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .let { mod ->
                                    if (titleAlpha != null) {
                                        mod.graphicsLayer { alpha = titleAlpha().coerceIn(0f, 1f) }
                                    } else {
                                        mod
                                    }
                                }
                        ) {
                            CouiText(
                                text = titleText,
                                kind = CouiTextKind.HomeTitle,
                                color = couiColors.onSurface,
                                maxLines = 1
                            )
                            if (subtitle != null) {
                                CouiText(
                                    text = subtitle,
                                    kind = CouiTextKind.ItemSummary,
                                    color = couiColors.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.Top,
                            content = resolvedActions
                        )
                    }
                }
            }
        } else {
            CouiTopAppBar(
                modifier = modifier,
                title = {
                    CouiText(
                        text = title,
                        kind = CouiTextKind.TopBar,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    CompositionLocalProvider(LocalBookaInCouiTopBar provides true) {
                        resolvedNavigationIcon?.invoke()
                    }
                },
                actions = {
                    CompositionLocalProvider(LocalBookaInCouiTopBar provides true) {
                        resolvedActions()
                    }
                }
            )
        }
    }
}

/** COUI 折叠大标题顶栏（绑定列表滚动状态，保留 API 34+ TopAppBarButton 背景源上下文）。 */
@Composable
fun CouiLargeTopAppBarHost(
    title: String,
    scrollBehavior: CouiTopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    CouiLargeTopAppBar(
        modifier = modifier,
        title = {
            BasicText(
                text = title,
                style = LocalCouiTextStyle.current,
                maxLines = 1
            )
        },
        navigationIcon = {
            CompositionLocalProvider(LocalBookaInCouiTopBar provides true) {
                navigationIcon?.invoke()
            }
        },
        actions = {
            CompositionLocalProvider(LocalBookaInCouiTopBar provides true) {
                actions()
            }
        },
        scrollBehavior = scrollBehavior
    )
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    size: Dp = 42.dp,
    stroke: EdgeStroke? = null,
    content: @Composable () -> Unit
) {
    if (!BookaTheme.isCoui) {
        MiuixGlassIconButton(
            onClick = onClick,
            modifier = modifier,
            backdrop = backdrop,
            size = size,
            stroke = stroke,
            content = content
        )
    } else {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && LocalBookaInCouiTopBar.current) {
            // API 34+ 且位于 COUI 顶栏背景源内：使用官方玻璃 TopAppBarButton。
            CouiTopAppBarButton(
                modifier = modifier,
                onClick = onClick
            ) {
                content()
            }
        } else {
            // API 31–33 或无顶栏背景源时降级为 COUI 原生圆形 Button（保留按压形变、跟手光与触感）。
            CouiButton(
                modifier = modifier.size(size),
                onClick = onClick,
                style = CouiButtonStyle.Secondary,
                contentPadding = PaddingValues(0.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
fun GlassDialogButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
    minHeight: Dp = 44.dp,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit
) {
    if (!BookaTheme.isCoui) {
        val miuixRole = when (role) {
            GlassDialogButtonRole.Normal -> MiuixDialogButtonRole.Normal
            GlassDialogButtonRole.Primary -> MiuixDialogButtonRole.Primary
            GlassDialogButtonRole.Destructive -> MiuixDialogButtonRole.Destructive
        }
        MiuixGlassDialogButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            role = miuixRole,
            minHeight = minHeight,
            insideMargin = insideMargin,
            content = content
        )
    } else {
        val errorColor = BookaTheme.colorScheme.error
        val style = when (role) {
            GlassDialogButtonRole.Primary -> CouiButtonStyle.Primary
            else -> CouiButtonStyle.Secondary
        }
        val colors = if (role == GlassDialogButtonRole.Destructive) {
            CouiButtonDefaults.secondaryColors().copy(
                content = errorColor,
                disabledContent = errorColor.copy(alpha = 0.38f)
            )
        } else {
            null
        }
        if (colors != null) {
            CouiButton(
                modifier = modifier.heightIn(min = minHeight),
                onClick = onClick,
                enabled = enabled,
                style = style,
                colors = colors,
                contentPadding = insideMargin,
                content = content
            )
        } else {
            CouiButton(
                modifier = modifier.heightIn(min = minHeight),
                onClick = onClick,
                enabled = enabled,
                style = style,
                contentPadding = insideMargin,
                content = content
            )
        }
    }
}
