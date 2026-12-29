package com.example.budgetapp.design

import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.dialog.InputDialog as CouiInputDialog
import com.itos.coui.dialog.LoadingDialog as CouiLoadingDialog
import com.itos.coui.dialog.SingleChoiceDialog as CouiSingleChoiceDialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiGlassPanelDefaults
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.couiGlassPanel
import com.itos.coui.shape.CouiShape
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.sheet.BottomSheet as CouiBottomSheet
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor

// 镜像 CouiDialogDefaults 内部常量（17.0.3-alpha2 公开字节码值，避免 internal API 抑制），
// 供 CouiWindowDialogHost 与其他 COUI 浮层动效统一复用。
internal const val COUI_DIALOG_ENTER_MS = 250
internal const val COUI_DIALOG_CENTER_EXIT_MS = 150
internal const val COUI_DIALOG_DISMISS_WAIT_MS = 320L
internal const val COUI_SHEET_DISMISS_WAIT_MS = 450L
internal val COUI_DIALOG_ENTER_EASING = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
internal val COUI_DIALOG_EXIT_EASING = CubicBezierEasing(0.3f, 0f, 1f, 1f)

/** 标记当前子树是否处于 COUI 自定义弹窗正文中，用于让单行输入自动切换为 UnderlinedTextField。 */
val LocalBookaInCouiDialog = compositionLocalOf { false }

@Composable
internal fun rememberCouiDialogPlacement(): CouiDialogPlacement {
    val isLargeScreen = LocalConfiguration.current.screenWidthDp >= 600
    return if (isLargeScreen) CouiDialogPlacement.Center else CouiDialogPlacement.Bottom
}

/** 公开 API 封装：COUI 原生确认弹窗（自动启用 API 33+ 窗口背景材质与大屏居中）。 */
@Composable
fun CouiConfirmDialog(
    visible: Boolean,
    title: String?,
    message: String?,
    confirmText: String,
    cancelText: String? = null,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(dark)
    } else null
    val confirmColors = if (isDestructive) {
        CouiButtonDefaults.secondaryColors().copy(
            content = BookaTheme.colorScheme.error,
            disabledContent = BookaTheme.colorScheme.error.copy(alpha = 0.38f)
        )
    } else null
    val confirmAction = CouiDialogAction(
        text = confirmText.ifBlank { "确定" },
        onClick = onConfirm,
        style = if (isDestructive) CouiButtonStyle.Secondary else CouiButtonStyle.Primary,
        colors = confirmColors
    )
    val dismissAction = cancelText?.takeIf { it.isNotBlank() }?.let {
        CouiDialogAction(text = it, onClick = onDismissRequest, style = CouiButtonStyle.Secondary)
    }
    CouiDialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = title,
        message = message,
        placement = rememberCouiDialogPlacement(),
        confirmAction = confirmAction,
        dismissAction = dismissAction,
        material = material,
        backdrop = backdrop
    )
}

/** 公开 API 封装：COUI 原生多行操作弹窗（`actionRows` 需 1..4 行且每行非空）。 */
@Composable
fun CouiActionDialogHost(
    visible: Boolean,
    title: String?,
    message: String? = null,
    actionRows: List<List<CouiDialogAction>>,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(dark)
    } else null
    CouiDialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = title,
        message = message,
        actionRows = actionRows,
        placement = rememberCouiDialogPlacement(),
        material = material,
        backdrop = backdrop,
        content = {
            CompositionLocalProvider(LocalBookaInCouiDialog provides true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CouiDialogDefaults.contentPadding)
                ) {
                    content()
                }
            }
        }
    )
}

/** 公开 API 封装：COUI 原生输入弹窗（保持常驻组合，保留入退场动画与材质）。 */
@Composable
fun CouiInputDialogHost(
    visible: Boolean,
    state: TextFieldState,
    title: String?,
    confirmText: String,
    cancelText: String,
    placeholder: String? = null,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(dark)
    } else null
    CouiInputDialog(
        state = state,
        visible = visible,
        title = title,
        placeholder = placeholder,
        clearContentDescription = "清除",
        onDismissRequest = onDismissRequest,
        placement = rememberCouiDialogPlacement(),
        confirmAction = CouiDialogAction(
            text = confirmText.ifBlank { "确定" },
            onClick = onConfirm,
            enabled = confirmEnabled,
            style = CouiButtonStyle.Primary
        ),
        dismissAction = CouiDialogAction(
            text = cancelText.ifBlank { "取消" },
            onClick = onDismissRequest,
            style = CouiButtonStyle.Secondary
        ),
        material = material,
        backdrop = backdrop
    )
}

/** 公开 API 封装：COUI 原生加载弹窗。 */
@Composable
fun CouiLoadingDialogHost(
    visible: Boolean,
    message: String,
    onDismissRequest: (() -> Unit)? = null
) {
    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(dark)
    } else null
    CouiLoadingDialog(
        visible = visible,
        message = message.ifBlank { "加载中…" },
        onDismissRequest = onDismissRequest,
        material = material,
        backdrop = backdrop
    )
}

/** 公开 API 封装：COUI 原生单选/列表弹窗。 */
@Composable
fun <T : Any> CouiSingleChoiceDialogHost(
    visible: Boolean,
    title: String?,
    items: List<CouiSingleChoiceItem<T>>,
    selectedValue: T,
    onItemSelected: (T) -> Unit,
    onDismissRequest: () -> Unit,
    message: String? = null
) {
    val backdrop = rememberCouiWindowBackdrop()
    CouiSingleChoiceDialog(
        visible = visible,
        title = title.orEmpty(),
        message = message,
        items = items,
        selectedValue = selectedValue,
        onItemSelected = onItemSelected,
        onDismissRequest = onDismissRequest,
        placement = rememberCouiDialogPlacement(),
        backdrop = backdrop
    )
}

/**
 * COUI 自定义正文弹窗宿主（100% 公开 API，无任何 internal 抑制）：
 * - 基于 Compose 公开 [ComposeDialog] + COUI 公开 [CouiDialogDefaults] 尺寸/色板/时长。
 * - API 34+ 且有窗口背景源时启用公开 `couiGlassPanel` 玻璃材质；低版本或渲染器创建失败自动回退纯色卡片。
 * - 常规确认/多行操作/输入/单选/加载请优先使用 [CouiConfirmDialog]、[CouiActionDialogHost]、
 *   [CouiInputDialogHost]、[CouiSingleChoiceDialogHost]、[CouiLoadingDialogHost]。
 */
@Composable
fun CouiWindowDialogHost(
    visible: Boolean,
    title: String?,
    summary: String?,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    var mounted by remember { mutableStateOf(visible) }
    val placement = rememberCouiDialogPlacement()
    val density = LocalDensity.current.density
    val fallbackHeightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    var containerHeightPx by remember { androidx.compose.runtime.mutableFloatStateOf(fallbackHeightPx) }
    val scaleAnim = remember { Animatable(0.8f) }
    val alphaAnim = remember { Animatable(0f) }
    val translationAnim = remember { Animatable(fallbackHeightPx) }
    val scrimAnim = remember { Animatable(0f) }

    LaunchedEffect(visible, placement) {
        val targetHeight = containerHeightPx.takeIf { it > 0f } ?: fallbackHeightPx
        if (visible) {
            val wasMounted = mounted
            mounted = true
            if (!wasMounted) {
                scaleAnim.snapTo(if (placement == CouiDialogPlacement.Bottom) 1f else 0.8f)
                alphaAnim.snapTo(if (placement == CouiDialogPlacement.Bottom) 1f else 0f)
                translationAnim.snapTo(if (placement == CouiDialogPlacement.Bottom) targetHeight else 0f)
                scrimAnim.snapTo(0f)
            }
            val enterSpec = tween<Float>(COUI_DIALOG_ENTER_MS, easing = COUI_DIALOG_ENTER_EASING)
            coroutineScope {
                launch { scrimAnim.animateTo(1f, animationSpec = enterSpec) }
                if (placement == CouiDialogPlacement.Bottom) {
                    // 对齐 CouiDialogWindow(Bottom)：仅纵向全高度位移动画，scale/alpha 恒为 1f。
                    launch { scaleAnim.snapTo(1f) }
                    launch { alphaAnim.snapTo(1f) }
                    launch { translationAnim.animateTo(0f, animationSpec = enterSpec) }
                } else {
                    // 对齐 CouiDialogWindow(Center)：scale 0.8→1 + alpha 0→1（250ms）。
                    launch { translationAnim.snapTo(0f) }
                    launch { scaleAnim.animateTo(1f, animationSpec = enterSpec) }
                    launch { alphaAnim.animateTo(1f, animationSpec = enterSpec) }
                }
            }
        } else if (mounted) {
            val exitDurationMs = if (placement == CouiDialogPlacement.Center) {
                COUI_DIALOG_CENTER_EXIT_MS
            } else {
                COUI_DIALOG_ENTER_MS
            }
            val exitSpec = tween<Float>(exitDurationMs, easing = COUI_DIALOG_EXIT_EASING)
            coroutineScope {
                launch { scrimAnim.animateTo(0f, animationSpec = exitSpec) }
                if (placement == CouiDialogPlacement.Bottom) {
                    // 对齐 CouiDialogWindow(Bottom)：仅向下滑出窗口高度，scale/alpha 恒为 1f。
                    launch { translationAnim.animateTo(targetHeight, animationSpec = exitSpec) }
                } else {
                    // 对齐 CouiDialogWindow(Center)：退场仅 150ms 淡出，无缩放。
                    launch { alphaAnim.animateTo(0f, animationSpec = exitSpec) }
                }
            }
            mounted = false
        }
    }
    if (!mounted) return

    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val colors = CouiDialogDefaults.themeColors(dark)
    val contourGlow = LocalCouiContourGlowEnabled.current
    val renderer = remember(dark, backdrop != null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && backdrop != null) {
            runCatching { CouiFloatingRenderer.standalone() }.getOrNull()
        } else {
            null
        }
    }

    ComposeDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { window ->
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0f)
                window.setWindowAnimations(0)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { if (it.height > 0) containerHeightPx = it.height.toFloat() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = colors.dimAmount * scrimAnim.value))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissRequest
                    )
            )

            val dialogShape = remember { CouiShape(CouiDialogDefaults.cornerRadius, 3f) }
            val surfaceModifier = if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                backdrop != null &&
                renderer != null &&
                CouiDialogDefaults.isMaterialSupported()
            ) {
                Modifier
                    .couiGlassPanel(
                        backdrop = backdrop,
                        renderer = renderer,
                        dark = dark,
                        shape = dialogShape,
                        material = CouiGlassPanelDefaults.material(dark = dark),
                        shadow = CouiGlassPanelDefaults.shadow(
                            dark = dark,
                            density = density,
                            contourGlowEnabled = contourGlow
                        ),
                        contourGlowEnabled = contourGlow,
                        // 透明度由外层 graphicsLayer 统一驱动，避免 progress² 双重衰减。
                        alpha = 1f
                    )
            } else {
                // API 31–33 或 GL 渲染器创建失败：使用 COUI 纯色卡片 + 轻投影/细轮廓保证浅暗模式边界清晰。
                Modifier
                    .shadow(
                        elevation = if (dark) 0.dp else 8.dp,
                        shape = CouiDialogDefaults.shape,
                        clip = false
                    )
                    .clip(CouiDialogDefaults.shape)
                    .background(colors.surface)
                    .border(
                        width = 0.5.dp,
                        color = CouiTheme.colorScheme.outlineVariant,
                        shape = CouiDialogDefaults.shape
                    )
            }

            val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            val maxHeight = if (isLandscape) {
                CouiDialogDefaults.landscapeMaxHeight
            } else {
                CouiDialogDefaults.maxHeight
            }
            val cardAlignment = if (placement == CouiDialogPlacement.Center) {
                Alignment.Center
            } else {
                Alignment.BottomCenter
            }
            val verticalMargin = if (placement == CouiDialogPlacement.Center) {
                24.dp
            } else {
                CouiDialogDefaults.bottomMargin
            }

            Column(
                modifier = Modifier
                    .align(cardAlignment)
                    .navigationBarsPadding()
                    .then(if (LocalWindowInfo.current.isWindowFocused) Modifier.imePadding() else Modifier)
                    .padding(horizontal = CouiDialogDefaults.horizontalMargin, vertical = verticalMargin)
                    .widthIn(max = CouiDialogDefaults.maxWidth)
                    .heightIn(max = maxHeight)
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (placement == CouiDialogPlacement.Bottom) {
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 1f
                            translationY = translationAnim.value
                        } else {
                            scaleX = scaleAnim.value
                            scaleY = scaleAnim.value
                            alpha = alphaAnim.value
                            translationY = 0f
                        }
                    }
                    .then(surfaceModifier)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                CompositionLocalProvider(
                    LocalBookaInCouiDialog provides true,
                    LocalCouiContentColor provides colors.title,
                    // 不锁死 LocalBookaContentColor，让弹窗内主按钮等槽位正确继承 LocalCouiContentColor（如蓝底白字）。
                    LocalBookaContentColor provides Color.Unspecified
                ) {
                    if (!title.isNullOrEmpty()) {
                        BasicText(
                            text = title,
                            style = TextStyle(
                                color = colors.title,
                                fontFamily = CouiTheme.typography.dialogTitleFontFamily,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 25.sp,
                                textAlign = TextAlign.Center
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = CouiDialogDefaults.contentPadding)
                                .padding(
                                    top = CouiDialogDefaults.titleTop,
                                    bottom = CouiDialogDefaults.titleBottom
                                )
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .couiVerticalScroll(rememberScrollState())
                    ) {
                        if (!summary.isNullOrEmpty()) {
                            BasicText(
                                text = summary,
                                style = TextStyle(
                                    color = colors.message,
                                    fontFamily = CouiTheme.typography.dialogMessageFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Normal,
                                    lineHeight = 22.sp,
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CouiDialogDefaults.contentPadding)
                                    .padding(
                                        top = if (title.isNullOrEmpty()) {
                                            CouiDialogDefaults.messageTopWithoutTitle
                                        } else {
                                            0.dp
                                        },
                                        bottom = if (title.isNullOrEmpty()) {
                                            CouiDialogDefaults.messageBottomWithoutTitle
                                        } else {
                                            CouiDialogDefaults.messageBottom
                                        }
                                    )
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = CouiDialogDefaults.contentPadding,
                                    end = CouiDialogDefaults.contentPadding,
                                    top = if (title.isNullOrEmpty() && summary.isNullOrEmpty()) {
                                        CouiDialogDefaults.contentPadding
                                    } else {
                                        0.dp
                                    },
                                    bottom = CouiDialogDefaults.contentPadding
                                )
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

/** COUI 原生底部面板宿主。 */
@Composable
fun CouiWindowBottomSheetHost(
    visible: Boolean,
    title: String?,
    startAction: (@Composable () -> Unit)?,
    endAction: (@Composable () -> Unit)?,
    allowDismiss: Boolean,
    backgroundColor: Color?,
    onDismissRequest: () -> Unit,
    scrollableContent: Boolean = false,
    content: @Composable () -> Unit
) {
    val visibleState = remember { mutableStateOf(visible) }
    LaunchedEffect(visible) { visibleState.value = visible }
    val backdrop = rememberCouiWindowBackdrop()
    val placement = rememberCouiDialogPlacement()
    val sheetColors = CouiSheetDefaults.colors(CouiTheme.isDark).let { base ->
        if (backgroundColor != null) base.copy(surface = backgroundColor) else base
    }
    CouiBottomSheet(
        visible = visibleState,
        onDismissRequest = {
            if (allowDismiss) {
                onDismissRequest()
            } else {
                // 不可关闭面板被下拉时恢复可见，避免内部状态与宿主 show 脱节
                visibleState.value = true
            }
        },
        placement = placement,
        colors = sheetColors,
        titleContent = if (title != null || startAction != null || endAction != null) {
            {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    startAction?.invoke()
                    if (!title.isNullOrBlank()) {
                        CouiText(
                            text = title,
                            kind = CouiTextKind.SheetTitle,
                            color = CouiTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    endAction?.invoke()
                }
            }
        } else null,
        backdrop = backdrop,
        scrollableContent = scrollableContent
    ) {
        content()
    }
}
