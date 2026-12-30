package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import com.example.budgetapp.design.BookaTheme
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CouiLargeTopAppBarHost
import com.example.budgetapp.design.CouiWindowBottomSheetHost
import com.example.budgetapp.design.CouiWindowDialogHost
import com.example.budgetapp.design.GlassDialogButton
import com.example.budgetapp.design.GlassDialogButtonRole
import com.example.budgetapp.design.GlassIconButton
import com.example.budgetapp.design.GlassTopAppBar
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.LocalBookaInCouiDialog
import com.example.budgetapp.design.Scaffold as BookaScaffold
import com.example.budgetapp.design.Symbol
import com.example.budgetapp.design.TabRowColors
import com.example.budgetapp.design.TabRowDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.TextButtonColors
import com.example.budgetapp.design.TextFieldDefaults as BookaTextFieldDefaults
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.util.HapticUtils
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.sheet.CouiSheetButton
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.textfield.TextField as CouiTextField
import com.itos.coui.textfield.UnderlinedTextField as CouiUnderlinedTextField
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarScrollBehavior
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.TextButton as MiuixBaseTextButton
import top.yukonga.miuix.kmp.basic.TextButtonColors as MiuixTextButtonColors
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixBaseSmallTitle
import top.yukonga.miuix.kmp.glass.GlassBottomSheet as MiuixGlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog as MiuixGlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassTextField as MiuixGlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme as MiuixNativeTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

internal val LocalMiuixInRootScaffold = compositionLocalOf { false }

/** 是否位于应用自己的玻璃弹窗/底部面板内容中（用于把内嵌 TextButton 自动换成官方 GlassDialogButton）。 */
internal val LocalMiuixInGlassSurface = compositionLocalOf { false }

/**
 * 双主题 IME 避让：COUI 走官方 [rememberCouiImeInsets]（防 ADJUST_PAN 叠加与弹窗夺焦跳动），
 * MIUIX 保持原 [imePadding]。
 */
@Composable
internal fun Modifier.bookaImePadding(): Modifier =
    if (BookaTheme.isCoui) this.windowInsetsPadding(rememberCouiImeInsets())
    else this.imePadding()

/**
 * 双主题纵向滚动与回弹：COUI 走官方 [couiVerticalScroll]，MIUIX 保持原 [verticalScroll]。
 */
@Composable
internal fun Modifier.bookaVerticalScroll(state: ScrollState): Modifier =
    if (BookaTheme.isCoui) this.couiVerticalScroll(state)
    else this.verticalScroll(state)

/**
 * 双主题列表越界回弹：每次调用在所属 LazyColumn 内独立创建，严禁跨列表共享。
 */
@Composable
internal fun rememberBookaOverscrollEffect(): OverscrollEffect? =
    if (BookaTheme.isCoui) rememberCouiOverscrollEffect()
    else rememberOverscrollEffect()

/**
 * 双主题列表惯性行为扩展点：COUI-Kit 17.0.3 的 `rememberCouiScrollFlingBehavior` 为 internal，
 * 暂回落默认惯性曲线，待官方公开后在此单点接入（避免 internal 抑制）。
 */
@Composable
internal fun rememberBookaScrollFlingBehavior(@Suppress("UNUSED_PARAMETER") overscrollEffect: OverscrollEffect?): FlingBehavior =
    ScrollableDefaults.flingBehavior()

/**
 * 在 miuix 越界回弹基础上，滑到页面顶部或底部边界时触发一次轻震（HyperOS/MIUIX 风格）。
 */
@Composable
internal fun Modifier.scrollEdgeHaptic(): Modifier {
    // COUI 模式不套用 Miuix 的纵向回弹修饰符，避免混入 Miuix 交互视觉；滚动仍保留系统默认回弹。
    if (BookaTheme.isCoui) return this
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
    // 弹层（GlassDialog / GlassBottomSheet）内的操作按钮使用 GlassDialogButton；COUI 下同样是 COUI 按钮。
    if (LocalMiuixInGlassSurface.current &&
        cornerRadius == ButtonDefaults.CornerRadius &&
        minWidth == ButtonDefaults.MinWidth &&
        minHeight == ButtonDefaults.MinHeight &&
        insideMargin == ButtonDefaults.InsideMargin
    ) {
        val scheme = BookaTheme.colorScheme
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
            Text(text = text, style = BookaTheme.textStyles.button)
        }
        return
    }
    if (BookaTheme.isCoui) {
        val couiScheme = CouiTheme.colorScheme
        val style = when {
            colors.containerColor == Color.Transparent -> CouiButtonStyle.Transparent
            colors.containerColor == couiScheme.accent || colors.containerColor == couiScheme.controlAccent ->
                CouiButtonStyle.Primary
            else -> CouiButtonStyle.Secondary
        }
        val couiColors = when (style) {
            CouiButtonStyle.Primary -> CouiButtonDefaults.primaryColors()
            CouiButtonStyle.Transparent -> CouiButtonDefaults.transparentColors().copy(
                content = colors.contentColor,
                disabledContent = colors.disabledContentColor
            )
            CouiButtonStyle.Secondary -> if (colors.containerColor == couiScheme.container) {
                CouiButtonDefaults.secondaryColors().copy(
                    content = colors.contentColor,
                    disabledContent = colors.disabledContentColor
                )
            } else {
                CouiButtonDefaults.secondaryColors().copy(
                    surface = colors.containerColor,
                    content = colors.contentColor,
                    disabledSurface = colors.disabledContainerColor,
                    disabledContent = colors.disabledContentColor
                )
            }
        }
        CouiButton(
            modifier = modifier.defaultMinSize(minWidth = minWidth, minHeight = minHeight),
            onClick = resolvedOnClick,
            enabled = enabled,
            style = style,
            colors = couiColors,
            contentPadding = insideMargin
        ) {
            CouiText(
                text = text,
                kind = CouiTextKind.Button,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        return
    }
    val miuixColors: MiuixTextButtonColors = MiuixButtonDefaults.textButtonColors(
        color = colors.containerColor,
        disabledColor = colors.disabledContainerColor,
        textColor = colors.contentColor,
        disabledTextColor = colors.disabledContentColor
    )
    MiuixBaseTextButton(
        text = text,
        onClick = resolvedOnClick,
        modifier = modifier,
        enabled = enabled,
        colors = miuixColors,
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
    cornerRadius: Dp = BookaTextFieldDefaults.CornerRadius
) {
    if (BookaTheme.isCoui) {
        val resolvedPlaceholder = label.ifBlank { null }
        val resolvedMaxLines = if (singleLine) 1 else maxLines.coerceAtLeast(minLines.coerceAtLeast(1))
        if (LocalBookaInCouiDialog.current && singleLine) {
            // ColorOS 弹窗单行输入：使用官方 UnderlinedTextField（水平 0.dp 对齐 Dialog contentPadding），label 作为 placeholder。
            CouiUnderlinedTextField(
                modifier = modifier.fillMaxWidth(),
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                readOnly = readOnly,
                title = null,
                placeholder = resolvedPlaceholder,
                clearable = true,
                clearContentDescription = "清除",
                contentPadding = PaddingValues(vertical = 15.dp),
                minLines = 1,
                maxLines = 1,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation
            )
            return
        }
        val couiColors = CouiTheme.colorScheme
        val isDark = CouiTheme.isDark
        val fieldShape = if (cornerRadius == BookaTextFieldDefaults.CornerRadius) {
            RoundedCornerShape(14.dp)
        } else {
            RoundedCornerShape(cornerRadius)
        }
        val fieldBg = couiColors.onSurface.copy(alpha = if (isDark) 0.09f else 0.05f)
        val fieldBorder = couiColors.outlineVariant
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(fieldShape)
                .background(fieldBg)
                .border(0.5.dp, fieldBorder, fieldShape)
        ) {
            CouiTextField(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                readOnly = readOnly,
                title = null,
                placeholder = resolvedPlaceholder,
                minLines = minLines.coerceAtLeast(1),
                maxLines = resolvedMaxLines,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation
            )
        }
        return
    }
    MiuixGlassTextField(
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
        Text(text = text, style = BookaTheme.textStyles.button)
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
 * 只在 Initial 阶段旁路观察指针，普通点击/按下动效仍交给官方组件，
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
            tint = if (BookaTheme.isCoui) Color.Unspecified else BookaTheme.colorScheme.onSurface,
            modifier = Modifier.size(MiuixTopBarActionIconSize).then(iconModifier)
        )
    }
    val resolvedLongClick: (() -> Unit)? = onLongClick?.let { action ->
        {
            HapticUtils.longPress(hostView)
            action()
        }
    }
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
        stroke = if (BookaTheme.isCoui) null else rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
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
            tint = if (BookaTheme.isCoui) Color.Unspecified else BookaTheme.colorScheme.onSurface,
            modifier = Modifier.size(MiuixTopBarActionIconSize).then(iconModifier)
        )
    }
    val resolvedLongClick: (() -> Unit)? = onLongClick?.let { action ->
        {
            HapticUtils.longPress(hostView)
            action()
        }
    }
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
        stroke = if (BookaTheme.isCoui) null else rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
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
    bottomBar: @Composable () -> Unit = {},
    useLargeTitle: Boolean = false,
    couiScrollBehavior: CouiTopAppBarScrollBehavior? = null,
    showAlternateButtons: Boolean? = null,
    alternateNavigationIcon: (@Composable () -> Unit)? = null,
    alternateActions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    if (BookaTheme.isCoui) {
        val couiBody: @Composable () -> Unit = {
            val bgColor = BookaTheme.colorScheme.background
            val density = LocalDensity.current
            val largeScrollBehavior = if (useLargeTitle) {
                couiScrollBehavior ?: CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(listState)
            } else null
            BookaScaffold(
                modifier = if (largeScrollBehavior != null) {
                    Modifier.nestedScroll(largeScrollBehavior.nestedScrollConnection)
                } else Modifier,
                containerColor = bgColor,
                topBar = {
                    val navIcon: @Composable () -> Unit = {
                        MiuixTopBarCircleButton(
                            symbol = MiuixIcons.Symbol.ChevronBackward,
                            contentDescription = "返回",
                            onClick = onBack,
                            modifier = Modifier.padding(start = MiuixTopBarActionEdgePadding)
                        )
                    }
                    val useAlternate = showAlternateButtons == true
                    val resolvedNavIcon = if (useAlternate && alternateNavigationIcon != null) {
                        alternateNavigationIcon
                    } else {
                        navIcon
                    }
                    val resolvedActions = if (useAlternate && alternateActions != null) {
                        alternateActions
                    } else {
                        actions
                    }
                    if (largeScrollBehavior != null) {
                        CouiLargeTopAppBarHost(
                            title = title,
                            scrollBehavior = largeScrollBehavior,
                            navigationIcon = resolvedNavIcon,
                            actions = resolvedActions
                        )
                    } else {
                        GlassTopAppBar(
                            title = title,
                            navigationIcon = navIcon,
                            actions = actions,
                            showAlternateButtons = showAlternateButtons,
                            alternateNavigationIcon = alternateNavigationIcon,
                            alternateActions = alternateActions
                        )
                    }
                },
                bottomBar = bottomBar,
                floatingActionButton = floatingActionButton
            ) { innerPadding ->
                val resolvedPadding = if (largeScrollBehavior != null) {
                    remember(largeScrollBehavior.state, innerPadding, density) {
                        largeScrollBehavior.state.contentPadding(innerPadding, density)
                    }
                } else innerPadding
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(bgColor)
                        .consumeWindowInsets(innerPadding)
                ) {
                    content(resolvedPadding, listState)
                }
            }
        }
        // 主题设置页传入 colorMode 时在局部重建 CouiTheme，让深浅色切换即时生效；
        // 普通页面不重复嵌套窗口背景源，直接复用根部 COUI 主题。
        if (colorMode != null) {
            BudgetMiuixTheme(miuixColorMode = colorMode) { couiBody() }
        } else {
            couiBody()
        }
        return
    }
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    BudgetMiuixTheme(
        miuixColorMode = colorMode,
        colorSourceOverride = colorSourceOverride,
        seedColorOverride = seedColorOverride,
        paletteStyleIndexOverride = paletteStyleIndexOverride,
        monetUsePaletteOverride = monetUsePaletteOverride,
        tiltLightEnabledOverride = tiltLightEnabledOverride
    ) {
        val bgColor = BookaTheme.colorScheme.background
        val backdrop = rememberMiuixBackdrop(backgroundColor = bgColor)

        CompositionLocalProvider(
            LocalMiuixBackdrop provides backdrop,
            LocalMiuixInRootScaffold provides true
        ) {
            MiuixScaffold(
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
                        actions = actions,
                        showAlternateButtons = showAlternateButtons,
                        alternateNavigationIcon = alternateNavigationIcon,
                        alternateActions = alternateActions
                    )
                },
                bottomBar = bottomBar,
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
                        .then(
                            if (BookaTheme.isCoui) Modifier
                            else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                        )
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
        BookaTheme.colorScheme.onSurfaceVariantSummary
    } else {
        BookaTheme.colorScheme.onSurface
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
    val resolvedColor = if (textColor != Color.Unspecified) textColor else BookaTheme.colorScheme.onBackgroundVariant
    if (BookaTheme.isCoui) {
        val couiColor = if (textColor != Color.Unspecified) textColor else CouiPageDefaults.themeColors().summary
        CouiText(
            text = text,
            modifier = modifier.padding(insideMargin),
            kind = CouiTextKind.GroupTitle,
            color = couiColor,
            textAlign = TextAlign.Start
        )
    } else {
        MiuixBaseSmallTitle(
            text = text,
            modifier = modifier,
            textColor = resolvedColor,
            insideMargin = insideMargin
        )
    }
}

@Composable
fun TabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    colors: TabRowColors = TabRowDefaults.tabRowColors(),
    onTabSelected: (Int) -> Unit
) {
    if (BookaTheme.isCoui) {
        if (tabs.isEmpty()) return
        SegmentedControl(
            modifier = modifier.fillMaxWidth(),
            labels = tabs,
            selectedIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex),
            onSelected = onTabSelected
        )
    } else {
        MiuixSlidingTabRow(
            tabs = tabs,
            selectedTabIndex = selectedTabIndex,
            onTabSelected = onTabSelected,
            modifier = modifier
        )
    }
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
    // 弹窗显示期间禁用宿主窗口的系统 pan/resize，避免双重抬升（issue #4）
    DialogSoftInputGuardEffect(active = show)
    val glassContent: @Composable () -> Unit = {
        CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
            content()
        }
    }
    if (BookaTheme.isCoui) {
        CouiWindowDialogHost(
            visible = show,
            title = title,
            summary = summary,
            onDismissRequest = onDismissRequest ?: {},
            content = glassContent
        )
        return
    }
    val inRootScaffold = LocalMiuixInRootScaffold.current
    if (!inRootScaffold) {
        if (!show) return
        BudgetMiuixTheme {
            val backdrop = LocalMiuixBackdrop.current
            MiuixScaffold(containerColor = Color.Transparent) {
                CompositionLocalProvider(
                    LocalMiuixInRootScaffold provides true,
                    LocalMiuixBackdrop provides backdrop
                ) {
                    val stroke = rememberOs4EdgeStroke(GlassDialogDefaults.stroke())
                    MiuixGlassDialog(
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
    MiuixGlassDialog(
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
    scrollableContent: Boolean = false,
    leadingButton: CouiSheetButton? = null,
    trailingButton: CouiSheetButton? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    DialogSoftInputGuardEffect(active = show)
    if (BookaTheme.isCoui) {
        CouiWindowBottomSheetHost(
            visible = show,
            title = title,
            startAction = startAction,
            endAction = endAction,
            allowDismiss = allowDismiss,
            backgroundColor = backgroundColor,
            scrollableContent = scrollableContent,
            leadingButton = leadingButton,
            trailingButton = trailingButton,
            onDismissRequest = onDismissRequest ?: {}
        ) {
            CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
                content()
            }
        }
        return
    }
    val inRootScaffold = LocalMiuixInRootScaffold.current
    val useProgressiveBlur = backgroundColor == null && LocalMiuixBlurActive.current
    if (!inRootScaffold) {
        if (!show) return
        BudgetMiuixTheme {
            val backdrop = if (backgroundColor != null) null else LocalMiuixBackdrop.current
            MiuixScaffold(containerColor = Color.Transparent) {
                CompositionLocalProvider(
                    LocalMiuixInRootScaffold provides true,
                    LocalMiuixBackdrop provides backdrop
                ) {
                    val stroke = rememberOs4EdgeStroke(GlassBottomSheetDefaults.stroke())
                    val sheetContent: @Composable () -> Unit = {
                        MiuixGlassBottomSheet(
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
                        val originalColors = MiuixNativeTheme.colorScheme
                        val oledColors = originalColors.copy(
                            background = backgroundColor,
                            surface = backgroundColor,
                            surfaceContainer = backgroundColor
                        )
                        MiuixNativeTheme(colors = oledColors) {
                            MiuixGlassBottomSheet(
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
                                MiuixNativeTheme(colors = originalColors) {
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
        val originalColors = MiuixNativeTheme.colorScheme
        val oledColors = originalColors.copy(
            background = backgroundColor,
            surface = backgroundColor,
            surfaceContainer = backgroundColor
        )
        MiuixNativeTheme(colors = oledColors) {
            MiuixGlassBottomSheet(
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
                MiuixNativeTheme(colors = originalColors) {
                    Box(modifier = Modifier.padding(innerPadding)) {
                        CompositionLocalProvider(LocalMiuixInGlassSurface provides true) {
                            content()
                        }
                    }
                }
            }
        }
    } else {
        MiuixGlassBottomSheet(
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
    val scheme = BookaTheme.colorScheme
    val resolvedBg = when {
        fallbackBg != Color.Unspecified -> fallbackBg
        highlighted -> scheme.primary.copy(alpha = 0.14f)
        else -> scheme.surfaceVariant.copy(alpha = 0.45f)
    }
    return this
        .clip(shape)
        .background(resolvedBg)
}