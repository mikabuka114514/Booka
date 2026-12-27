package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.budgetapp.util.HapticUtils
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRowColors
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButtonColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixBaseSmallTitle
import top.yukonga.miuix.kmp.basic.TextButton as MiuixBaseTextButton

internal val LocalMiuixInRootScaffold = compositionLocalOf { false }

/** 是否位于应用自己的玻璃弹窗/底部面板内容中（用于把内嵌 TextButton 自动换成官方 GlassDialogButton）。 */
internal val LocalMiuixInGlassSurface = compositionLocalOf { false }

/**
 * 在 miuix 越界回弹基础上，滑到页面顶部或底部边界时触发一次轻震（HyperOS/MIUIX 风格）。
 */
@Composable
internal fun Modifier.scrollEdgeHaptic(): Modifier {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val gate = remember(density) { HapticUtils.ScrollEdgeGate(with(density) { 6.dp.toPx() }) }
    val onOffsetChanged = remember(hostView, gate) {
        { offset: Float ->
            if (gate.onOffsetChanged(offset)) {
                HapticUtils.scrollEdge(hostView)
            }
        }
    }
    return this.overScrollVertical(onOffsetChanged = onOffsetChanged)
}

@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    haptic: Boolean = true
) {
    val hostView = LocalView.current
    val resolvedOnClick: () -> Unit = {
        if (haptic) HapticUtils.tap(hostView)
        onClick()
    }
    // 弹层（GlassDialog / GlassBottomSheet）内的操作按钮必须使用官方 GlassDialogButton + Text；
    // 保持原有 TextButton 调用签名不变，按 colors 推断 Primary / Destructive 角色。
    // 显式定制了尺寸/圆角/内边距的调用仍回退基础 TextButton，避免破坏特殊排版。
    if (LocalMiuixInGlassSurface.current &&
        cornerRadius == ButtonDefaults.CornerRadius &&
        minWidth == ButtonDefaults.MinWidth &&
        minHeight == ButtonDefaults.MinHeight &&
        insideMargin == ButtonDefaults.InsideMargin
    ) {
        val scheme = MiuixTheme.colorScheme
        val role = when (colors) {
            ButtonDefaults.textButtonColorsPrimary() -> GlassDialogButtonRole.Primary
            ButtonDefaults.textButtonColors(
                color = scheme.errorContainer,
                textColor = scheme.onErrorContainer
            ) -> GlassDialogButtonRole.Destructive
            else -> GlassDialogButtonRole.Normal
        }
        GlassDialogButton(
            onClick = resolvedOnClick,
            modifier = modifier,
            enabled = enabled,
            role = role
        ) {
            Text(text = text, style = MiuixTheme.textStyles.button)
        }
        return
    }
    MiuixBaseTextButton(
        text = text,
        onClick = resolvedOnClick,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        cornerRadius = cornerRadius,
        minWidth = minWidth,
        minHeight = minHeight,
        insideMargin = insideMargin
    )
}

@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: String = "",
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    cornerRadius: Dp = TextFieldDefaults.CornerRadius
) {
    GlassTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        cornerRadius = cornerRadius,
        label = label,
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation
    )
}

/** OS4 玻璃弹窗/面板内操作按钮：官方 GlassDialogButton + Text，主操作使用 Primary 角色。 */
@Composable
fun MiuixGlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    val hostView = LocalView.current
    GlassDialogButton(
        onClick = {
            HapticUtils.tap(hostView)
            onClick()
        },
        modifier = modifier,
        role = if (primary) GlassDialogButtonRole.Primary else GlassDialogButtonRole.Normal
    ) {
        Text(text = text, style = MiuixTheme.textStyles.button)
    }
}

@Composable
fun MiuixGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions
    )
}

val MiuixSubPageCardCornerRadius: Dp = 16.dp

@Composable
fun MiuixSubPageCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MiuixSubPageCardCornerRadius,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        cornerRadius = cornerRadius,
        insideMargin = insideMargin,
        content = content
    )
}

/**
 * 给官方玻璃按钮补充长按动作，但不自己接管点击：
 * 只在 Initial 阶段旁路观察指针，普通点击/按下动效仍交给 Miuix 官方组件（GlassIconButton / GlassFloatingActionButton），
 * 长按触发后吞掉松手事件，避免抬手时又触发一次 onClick。
 */
@Composable
internal fun Modifier.miuixLongPressAction(
    role: Role = Role.Button,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null
): Modifier {
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    if (onLongClick == null) {
        return this.semantics { this.role = role }
    }
    val longClickLabel = onLongClickLabel ?: onClickLabel
    return this
        .semantics {
            this.role = role
            if (longClickLabel != null) {
                onLongClick(label = longClickLabel) {
                    currentOnLongClick?.invoke()
                    true
                }
            }
        }
        .pointerInput(Unit) {
            coroutineScope {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val pointerId = down.id
                    var longPressed = false
                    val timeoutJob = launch {
                        delay(viewConfiguration.longPressTimeoutMillis)
                        longPressed = true
                        currentOnLongClick?.invoke()
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (longPressed) change.consume()
                                break
                            }
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                break
                            }
                        }
                    } finally {
                        timeoutJob.cancel()
                    }
                }
            }
        }
}

@Composable
fun MiuixTopBarCircleButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    iconModifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    val backdrop = LocalMiuixBackdrop.current
    val iconContent: @Composable () -> Unit = {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(MiuixTopBarActionIconSize).then(iconModifier)
        )
    }
    val resolvedLongClick: (() -> Unit)? = onLongClick?.let { action ->
        {
            HapticUtils.longPress(hostView)
            action()
        }
    }
    // 按 Miuix 规范使用官方 GlassIconButton：在 GlassTopAppBar 内自动继承顶栏材质、描边、尺寸与按压缩放，
    // 非玻璃顶栏（如首页自绘标题栏）用传入的 backdrop 采样，无法采样时回退为 fill 实色药丸。
    GlassIconButton(
        onClick = {
            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
            onClick()
        },
        modifier = modifier.miuixLongPressAction(
            onClickLabel = contentDescription,
            onLongClickLabel = onLongClickLabel,
            onLongClick = resolvedLongClick
        ),
        backdrop = backdrop,
        stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
    ) {
        iconContent()
    }
}

@Composable
fun MiuixTopBarCircleButton(
    symbol: VariableSymbol,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    iconModifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    val backdrop = LocalMiuixBackdrop.current
    val iconContent: @Composable () -> Unit = {
        Symbol(
            symbol = symbol,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(MiuixTopBarActionIconSize).then(iconModifier)
        )
    }
    val resolvedLongClick: (() -> Unit)? = onLongClick?.let { action ->
        {
            HapticUtils.longPress(hostView)
            action()
        }
    }
    // 按 Miuix 规范使用官方 GlassIconButton：在 GlassTopAppBar 内自动继承顶栏材质、描边、尺寸与按压缩放，
    // 非玻璃顶栏（如首页自绘标题栏）用传入的 backdrop 采样，无法采样时回退为 fill 实色药丸。
    GlassIconButton(
        onClick = {
            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
            onClick()
        },
        modifier = modifier.miuixLongPressAction(
            onClickLabel = contentDescription,
            onLongClickLabel = onLongClickLabel,
            onLongClick = resolvedLongClick
        ),
        backdrop = backdrop,
        stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
    ) {
        iconContent()
    }
}

@Composable
fun MiuixAdaptiveScaffold(
    title: String,
    onBack: () -> Unit,
    colorMode: Int? = null,
    topBarStyleOverride: Int? = null,
    colorSourceOverride: Int? = null,
    seedColorOverride: Int? = null,
    paletteStyleIndexOverride: Int? = null,
    monetUsePaletteOverride: Boolean? = null,
    tiltLightEnabledOverride: Boolean? = null,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    BudgetMiuixTheme(
        miuixColorMode = colorMode,
        colorSourceOverride = colorSourceOverride,
        seedColorOverride = seedColorOverride,
        paletteStyleIndexOverride = paletteStyleIndexOverride,
        monetUsePaletteOverride = monetUsePaletteOverride,
        tiltLightEnabledOverride = tiltLightEnabledOverride
    ) {
        val bgColor = MiuixTheme.colorScheme.background
        val backdrop = rememberMiuixBackdrop(backgroundColor = bgColor)

        CompositionLocalProvider(
            LocalMiuixBackdrop provides backdrop,
            LocalMiuixInRootScaffold provides true
        ) {
            Scaffold(
                containerColor = bgColor,
                topBar = {
                    GlassTopAppBar(
                        title = title,
                        backdrop = backdrop,
                        scrollBehavior = scrollBehavior,
                        progressiveBlur = LocalMiuixBlurActive.current,
                        stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke()),
                        navigationIcon = {
                            MiuixTopBarCircleButton(
                                symbol = MiuixIcons.Symbol.ChevronBackward,
                                contentDescription = "返回",
                                onClick = onBack,
                                modifier = Modifier.padding(start = MiuixTopBarActionEdgePadding)
                            )
                        },
                        actions = actions
                    )
                },
                floatingActionButton = floatingActionButton
            ) { innerPadding ->
                val layerBackdropHostView = LocalView.current
                DisposableEffect(layerBackdropHostView) {
                    CardSourceBounds.markBlurHost(layerBackdropHostView)
                    onDispose { }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .miuixLayerBackdrop(backdrop)
                        .background(bgColor)
                        .scrollEdgeHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                ) {
                    content(innerPadding, listState)
                }
            }
        }
    }
}

@Composable
fun miuixBareWallpaperTextColor(isSecondary: Boolean = false): Color {
    return if (isSecondary) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
}

@Composable
fun miuixBareWallpaperShadow(): Shadow? = null

@Composable
fun SmallTitle(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
    insideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
) {
    MiuixBaseSmallTitle(
        text = text,
        modifier = modifier,
        textColor = if (textColor != Color.Unspecified) textColor else MiuixTheme.colorScheme.onBackgroundVariant,
        insideMargin = insideMargin
    )
}

@Composable
fun TabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    colors: TabRowColors = TabRowDefaults.tabRowColors(),
    onTabSelected: (Int) -> Unit
) {
    MiuixSlidingTabRow(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier
    )
}

@Composable
fun WindowDialog(
    show: MutableState<Boolean>,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    WindowDialog(
        show = show.value,
        title = title,
        summary = summary,
        onDismissRequest = {
            if (onDismissRequest != null) {
                onDismissRequest()
            } else {
                show.value = false
            }
        },
        content = content
    )
}

@Composable
fun WindowDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    // 弹窗显示期间禁用宿主窗口的系统 pan/resize，由 GlassDialog 内部 imePadding 单独避让，避免双重抬升（issue #4）
    DialogSoftInputGuardEffect(active = show)
    val inRootScaffold = LocalMiuixInRootScaffold.current
    val glassContent: @Composable () -> Unit = {
        CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
            content()
        }
    }
    if (!inRootScaffold) {
        if (!show) return
        BudgetMiuixTheme {
            val backdrop = LocalMiuixBackdrop.current
            Scaffold(containerColor = Color.Transparent) {
                CompositionLocalProvider(
                    LocalMiuixInRootScaffold provides true,
                    LocalMiuixBackdrop provides backdrop
                ) {
                    val stroke = rememberOs4EdgeStroke(GlassDialogDefaults.stroke())
                    GlassDialog(
                        onDismissRequest = onDismissRequest ?: {},
                        show = show,
                        backdrop = backdrop,
                        renderInRootScaffold = true,
                        title = title,
                        summary = summary,
                        stroke = stroke,
                        content = glassContent
                    )
                }
            }
        }
        return
    }
    val backdrop = LocalMiuixBackdrop.current
    val stroke = rememberOs4EdgeStroke(GlassDialogDefaults.stroke())
    GlassDialog(
        onDismissRequest = onDismissRequest ?: {},
        show = show,
        backdrop = backdrop,
        renderInRootScaffold = true,
        title = title,
        summary = summary,
        stroke = stroke,
        content = glassContent
    )
}

@Composable
fun WindowBottomSheet(
    show: Boolean,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    allowDismiss: Boolean = true,
    backgroundColor: Color? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    DialogSoftInputGuardEffect(active = show)
    val inRootScaffold = LocalMiuixInRootScaffold.current
    val useProgressiveBlur = backgroundColor == null && LocalMiuixBlurActive.current
    if (!inRootScaffold) {
        if (!show) return
        BudgetMiuixTheme {
            val backdrop = if (backgroundColor != null) null else LocalMiuixBackdrop.current
            Scaffold(containerColor = Color.Transparent) {
                CompositionLocalProvider(
                    LocalMiuixInRootScaffold provides true,
                    LocalMiuixBackdrop provides backdrop
                ) {
                    val stroke = rememberOs4EdgeStroke(GlassBottomSheetDefaults.stroke())
                    val sheetContent: @Composable () -> Unit = {
                        GlassBottomSheet(
                            onDismissRequest = onDismissRequest ?: {},
                            show = show,
                            backdrop = backdrop,
                            allowDismiss = allowDismiss,
                            renderInRootScaffold = true,
                            progressiveBlur = useProgressiveBlur,
                            title = title,
                            startAction = startAction,
                            endAction = endAction,
                            stroke = stroke
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
                                    content()
                                }
                            }
                        }
                    }
                    if (backgroundColor != null) {
                        val originalColors = MiuixTheme.colorScheme
                        val oledColors = originalColors.copy(
                            background = backgroundColor,
                            surface = backgroundColor,
                            surfaceContainer = backgroundColor
                        )
                        MiuixTheme(colors = oledColors) {
                            GlassBottomSheet(
                                onDismissRequest = onDismissRequest ?: {},
                                show = show,
                                backdrop = null,
                                allowDismiss = allowDismiss,
                                renderInRootScaffold = true,
                                progressiveBlur = false,
                                title = title,
                                startAction = startAction,
                                endAction = endAction,
                                stroke = stroke
                            ) { innerPadding ->
                                MiuixTheme(colors = originalColors) {
                                    Box(modifier = Modifier.padding(innerPadding)) {
                                        CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
                                            content()
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        sheetContent()
                    }
                }
            }
        }
        return
    }
    val resolvedBackdrop = if (backgroundColor != null) null else LocalMiuixBackdrop.current
    val stroke = rememberOs4EdgeStroke(GlassBottomSheetDefaults.stroke())
    if (backgroundColor != null) {
        val originalColors = MiuixTheme.colorScheme
        val oledColors = originalColors.copy(
            background = backgroundColor,
            surface = backgroundColor,
            surfaceContainer = backgroundColor
        )
        MiuixTheme(colors = oledColors) {
            GlassBottomSheet(
                onDismissRequest = onDismissRequest ?: {},
                show = show,
                backdrop = null,
                allowDismiss = allowDismiss,
                renderInRootScaffold = true,
                progressiveBlur = false,
                title = title,
                startAction = startAction,
                endAction = endAction,
                stroke = stroke
            ) { innerPadding ->
                MiuixTheme(colors = originalColors) {
                    Box(modifier = Modifier.padding(innerPadding)) {
                        CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
                            content()
                        }
                    }
                }
            }
        }
    } else {
        GlassBottomSheet(
            onDismissRequest = onDismissRequest ?: {},
            show = show,
            backdrop = resolvedBackdrop,
            allowDismiss = allowDismiss,
            renderInRootScaffold = true,
            progressiveBlur = useProgressiveBlur,
            title = title,
            startAction = startAction,
            endAction = endAction,
            stroke = stroke
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
                    content()
                }
            }
        }
    }
}

@Composable
fun Modifier.miuixDialogItemGlass(
    cornerRadius: Dp = 12.dp,
    fallbackBg: Color = Color.Unspecified,
    tintBaseColor: Color? = null,
    tintAlpha: Int? = null,
    highlighted: Boolean = false
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedBg = when {
        fallbackBg != Color.Unspecified -> fallbackBg
        highlighted -> MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
        else -> MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    return this
        .clip(shape)
        .background(resolvedBg)
}