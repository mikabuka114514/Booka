package com.example.budgetapp.design

import androidx.compose.animation.core.CubicBezierEasing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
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
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.sheet.BottomSheet as CouiBottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

// 镜像 CouiDialogDefaults 内部常量（17.0.3 公开字节码值，避免 internal API 抑制），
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
    val materialSupported = CouiDialogDefaults.isMaterialSupported()
    val material = if (materialSupported && backdrop != null) {
        remember(dark) { CouiDialogDefaults.material(dark) }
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
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val materialSupported = CouiDialogDefaults.isMaterialSupported()
    val material = if (materialSupported && backdrop != null) {
        remember(dark) { CouiDialogDefaults.material(dark) }
    } else null
    if (content != null) {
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
    } else {
        CouiDialog(
            visible = visible,
            onDismissRequest = onDismissRequest,
            title = title,
            message = message,
            actionRows = actionRows,
            placement = rememberCouiDialogPlacement(),
            material = material,
            backdrop = backdrop
        )
    }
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
    val materialSupported = CouiDialogDefaults.isMaterialSupported()
    val material = if (materialSupported && backdrop != null) {
        remember(dark) { CouiDialogDefaults.material(dark) }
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
    val materialSupported = CouiDialogDefaults.isMaterialSupported()
    val material = if (materialSupported && backdrop != null) {
        remember(dark) { CouiDialogDefaults.material(dark) }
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
 * COUI 自定义正文弹窗宿主：直接委托官方 [CouiDialog]（API 33+ 自动走官方 Kawase 磨砂材质与 6 参混色，
 * 大屏居中、手机贴底，自动处理导航栏/IME 避让与退场动画）。
 * 常规确认/多行操作/输入/单选/加载请优先使用 [CouiConfirmDialog]、[CouiActionDialogHost]、
 * [CouiInputDialogHost]、[CouiSingleChoiceDialogHost]、[CouiLoadingDialogHost]。
 */
@Composable
fun CouiWindowDialogHost(
    visible: Boolean,
    title: String?,
    summary: String?,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    val backdrop = rememberCouiWindowBackdrop()
    val dark = CouiTheme.isDark
    val materialSupported = CouiDialogDefaults.isMaterialSupported()
    val material = if (materialSupported && backdrop != null) {
        remember(dark) { CouiDialogDefaults.material(dark) }
    } else null
    CouiDialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = title,
        message = summary,
        confirmAction = CouiDialogAction(
            text = "关闭",
            onClick = onDismissRequest,
            style = CouiButtonStyle.Secondary
        ),
        dismissAction = null,
        placement = rememberCouiDialogPlacement(),
        material = material,
        backdrop = backdrop,
        content = {
            CompositionLocalProvider(
                LocalBookaInCouiDialog provides true,
                // 不锁死 LocalBookaContentColor，让弹窗内主按钮等槽位正确继承 LocalCouiContentColor（如蓝底白字）。
                LocalBookaContentColor provides Color.Unspecified
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = CouiDialogDefaults.contentPadding,
                            end = CouiDialogDefaults.contentPadding,
                            bottom = CouiDialogDefaults.contentPadding
                        )
                ) {
                    content()
                }
            }
        }
    )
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
    leadingButton: CouiSheetButton? = null,
    trailingButton: CouiSheetButton? = null,
    content: @Composable () -> Unit
) {
    val visibleState = remember { mutableStateOf(visible) }
    LaunchedEffect(visible) { visibleState.value = visible }
    val backdrop = rememberCouiWindowBackdrop()
    val placement = rememberCouiDialogPlacement()
    val hasSheetButtons = leadingButton != null || trailingButton != null
    val resolvedTitleContent: (@Composable () -> Unit)? = when {
        hasSheetButtons && !title.isNullOrBlank() -> {
            {
                CouiText(
                    text = title,
                    kind = CouiTextKind.SheetTitle
                )
            }
        }
        !hasSheetButtons && (title != null || startAction != null || endAction != null) -> {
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
        }
        else -> null
    }
    val handleDismiss: () -> Unit = {
        if (allowDismiss) {
            onDismissRequest()
        } else {
            // 不可关闭面板被下拉时恢复可见，避免内部状态与宿主 show 脱节
            visibleState.value = true
        }
    }
    if (backgroundColor != null) {
        CouiBottomSheet(
            visible = visibleState,
            onDismissRequest = handleDismiss,
            placement = placement,
            colors = CouiSheetDefaults.colors(CouiTheme.isDark).copy(surface = backgroundColor),
            leadingButton = leadingButton,
            trailingButton = trailingButton,
            titleContent = resolvedTitleContent,
            backdrop = backdrop,
            scrollableContent = scrollableContent
        ) {
            content()
        }
    } else {
        CouiBottomSheet(
            visible = visibleState,
            onDismissRequest = handleDismiss,
            placement = placement,
            leadingButton = leadingButton,
            trailingButton = trailingButton,
            titleContent = resolvedTitleContent,
            backdrop = backdrop,
            scrollableContent = scrollableContent
        ) {
            content()
        }
    }
}
