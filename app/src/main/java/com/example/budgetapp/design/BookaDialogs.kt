@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.example.budgetapp.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.itos.coui.dialog.CouiDialogWindow
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.dialog.DialogText
import com.itos.coui.dialog.DialogTextKind
import com.itos.coui.dialog.DialogTitle
import com.itos.coui.dialog.InputDialog as CouiInputDialog
import com.itos.coui.dialog.LoadingDialog as CouiLoadingDialog
import com.itos.coui.dialog.SingleChoiceDialog as CouiSingleChoiceDialog
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.sheet.BottomSheet as CouiBottomSheet
import com.itos.coui.sheet.CouiSheetDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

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
 * COUI 弹窗宿主（仅用于正文自绘按钮的通用 WindowDialog 桥接，保持常驻组合以保留进退场动画）。
 * 常规确认/输入/单选/加载请优先使用 [CouiConfirmDialog]、[CouiInputDialogHost]、[CouiSingleChoiceDialogHost]、[CouiLoadingDialogHost]。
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
    val material = if (CouiDialogDefaults.isMaterialSupported() && backdrop != null) {
        CouiDialogDefaults.material(dark)
    } else {
        null
    }
    val colors = CouiDialogDefaults.themeColors(dark)
    CouiDialogWindow(
        onDismissRequest = onDismissRequest,
        colors = colors,
        dark = dark,
        placement = rememberCouiDialogPlacement(),
        material = material,
        backdrop = backdrop,
        visible = visible,
        themeTint = CouiTheme.materialTintFor(dark)
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (!title.isNullOrEmpty()) {
                DialogTitle(title, colors.title)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (!summary.isNullOrEmpty()) {
                    DialogText(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CouiDialogDefaults.contentPadding)
                            .padding(
                                top = if (title.isNullOrEmpty()) CouiDialogDefaults.messageTopWithoutTitle else 0.dp,
                                bottom = if (title.isNullOrEmpty()) {
                                    CouiDialogDefaults.messageBottomWithoutTitle
                                } else {
                                    CouiDialogDefaults.messageBottom
                                }
                            ),
                        text = summary,
                        kind = DialogTextKind.Message,
                        color = colors.message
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
