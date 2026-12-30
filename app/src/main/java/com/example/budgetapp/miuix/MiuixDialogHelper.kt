package com.example.budgetapp.miuix

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.sp
import java.util.function.Consumer
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.CouiInputDialogHost
import com.example.budgetapp.design.CouiSingleChoiceDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.GlassDialogButton
import com.example.budgetapp.design.GlassDialogButtonRole
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import android.view.View
import androidx.compose.ui.viewinterop.AndroidView

/**
 * 供 Java/XML 页面把既有 XML 布局（按钮仍在 XML 内）嵌入 OS4 玻璃弹窗外壳。
 * 用法同 AlertDialog：create 后 show()/dismiss()；卡片容器由 GlassDialog 提供，XML 根背景会被清除避免双层卡片。
 */
class CustomViewDialog internal constructor(
    private val activity: Activity,
    private val view: View?,
    private var cancelable: Boolean,
    private val title: String? = null,
    private val summary: String? = null,
    private val confirmText: String? = null,
    private val cancelText: String? = null,
    private val onConfirm: Runnable? = null
) {
    private var visible by mutableStateOf(false)
    private var composeView: ComposeView? = null

    val isShowing: Boolean get() = composeView != null && visible

    fun setCancelable(value: Boolean) { cancelable = value }

    fun show() {
        if (composeView != null) return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        (view?.parent as? ViewGroup)?.removeView(view)
        view?.background = null
        val cv = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { visible = true }
                    if (MiuixTheme.isCoui && confirmText != null) {
                        if (view == null) {
                            CouiConfirmDialog(
                                visible = visible,
                                title = title,
                                message = summary?.ifEmpty { null },
                                confirmText = confirmText,
                                cancelText = cancelText,
                                onConfirm = {
                                    dismiss()
                                    onConfirm?.run()
                                },
                                onDismissRequest = { if (cancelable) dismiss() }
                            )
                        } else {
                            CouiActionDialogHost(
                                visible = visible,
                                title = title,
                                message = summary?.ifEmpty { null },
                                actionRows = listOf(
                                    buildList {
                                        if (cancelText != null) {
                                            add(
                                                CouiDialogAction(
                                                    text = cancelText,
                                                    onClick = { dismiss() },
                                                    style = CouiButtonStyle.Secondary
                                                )
                                            )
                                        }
                                        add(
                                            CouiDialogAction(
                                                text = confirmText,
                                                onClick = {
                                                    dismiss()
                                                    onConfirm?.run()
                                                },
                                                style = CouiButtonStyle.Primary
                                            )
                                        )
                                    }
                                ),
                                onDismissRequest = { if (cancelable) dismiss() }
                            ) {
                                AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        return@BudgetMiuixTheme
                    }
                    WindowDialog(
                        show = visible,
                        title = title,
                        summary = summary,
                        onDismissRequest = { if (cancelable) dismiss() }
                    ) {
                        if (view != null) {
                            AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth())
                        }
                        if (confirmText != null) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (cancelText != null) {
                                    GlassDialogButton(
                                        onClick = { dismiss() },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(cancelText, style = MiuixTheme.textStyles.button)
                                    }
                                }
                                GlassDialogButton(
                                    onClick = {
                                        dismiss()
                                        onConfirm?.run()
                                    },
                                    modifier = Modifier.weight(1f),
                                    role = GlassDialogButtonRole.Primary
                                ) {
                                    Text(confirmText, style = MiuixTheme.textStyles.button)
                                }
                            }
                        }
                    }
                }
            }
        }
        composeView = cv
        contentRoot.addView(
            cv,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    fun dismiss() {
        val cv = composeView ?: return
        composeView = null
        visible = false
        cv.postDelayed({ (cv.parent as? ViewGroup)?.removeView(cv) }, 320L)
    }
}

/**
 * 供传统 XML Activity 调用原生 Miuix 风格弹窗的桥接工具：
 * - 统一委托包级 `WindowDialog`（底层使用 Miuix 开源库原生弹窗动效 + 底部悬浮大圆角）
 * - 自定义壁纸模式下弹窗本体与内部所有 `TextButton` 均自动应用实时 GPU 高斯模糊 (`miuixLiveGlass`)
 */
object MiuixDialogHelper {

    @JvmStatic
    fun createCustomViewDialog(activity: Activity, view: View, cancelable: Boolean): CustomViewDialog =
        CustomViewDialog(activity, view, cancelable)

    /** 带标题/按钮的自定义视图弹窗；view 与 summary 可为 null（cancelText 为 null 时为单按钮信息弹窗）。 */
    @JvmStatic
    fun showViewDialog(
        activity: Activity,
        title: String?,
        summary: String?,
        view: View?,
        confirmText: String,
        cancelText: String?,
        onConfirm: Runnable?
    ) {
        CustomViewDialog(activity, view, true, title, summary, confirmText, cancelText, onConfirm).show()
    }

    @JvmStatic
    fun showConfirmDialog(
        activity: Activity,
        title: String,
        summary: String,
        confirmText: String,
        cancelText: String,
        isDestructive: Boolean,
        onConfirm: Runnable
    ) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                    afterDismiss?.invoke()
                }, 320L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    if (MiuixTheme.isCoui) {
                        CouiConfirmDialog(
                            visible = show,
                            title = title,
                            message = summary.ifEmpty { null },
                            confirmText = confirmText,
                            cancelText = cancelText,
                            isDestructive = isDestructive,
                            onConfirm = {
                                dismissAndRemove()
                                onConfirm.run()
                            },
                            onDismissRequest = { dismissAndRemove() }
                        )
                        return@BudgetMiuixTheme
                    }
                    val isLongSummary = summary.length > 160 || summary.count { it == '\n' } >= 5
                    WindowDialog(
                        show = show,
                        title = title,
                        summary = if (isLongSummary) null else summary.ifEmpty { null },
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        if (isLongSummary) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                                    .bookaVerticalScroll(rememberScrollState())
                                    .padding(bottom = 16.dp)
                            ) {
                                Text(
                                    text = summary,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlassDialogButton(
                                onClick = { dismissAndRemove() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(cancelText, style = MiuixTheme.textStyles.button)
                            }
                            GlassDialogButton(
                                onClick = {
                                    dismissAndRemove()
                                    onConfirm.run()
                                },
                                modifier = Modifier.weight(1f),
                                role = if (isDestructive) {
                                    GlassDialogButtonRole.Destructive
                                } else {
                                    GlassDialogButtonRole.Primary
                                }
                            ) {
                                Text(confirmText, style = MiuixTheme.textStyles.button)
                            }
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @JvmStatic
    fun showPhotoActionDialog(
        activity: Activity,
        onCamera: Runnable,
        onGallery: Runnable,
        onCancel: Runnable
    ) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                    afterDismiss?.invoke()
                }, 320L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    if (MiuixTheme.isCoui) {
                        CouiActionDialogHost(
                            visible = show,
                            title = "添加照片备注",
                            actionRows = listOf(
                                listOf(
                                    CouiDialogAction(
                                        text = "拍照",
                                        onClick = { dismissAndRemove { onCamera.run() } },
                                        style = CouiButtonStyle.Primary
                                    )
                                ),
                                listOf(
                                    CouiDialogAction(
                                        text = "从相册选择",
                                        onClick = { dismissAndRemove { onGallery.run() } },
                                        style = CouiButtonStyle.Secondary
                                    )
                                ),
                                listOf(
                                    CouiDialogAction(
                                        text = "取消",
                                        onClick = { dismissAndRemove { onCancel.run() } },
                                        style = CouiButtonStyle.Secondary
                                    )
                                )
                            ),
                            onDismissRequest = { dismissAndRemove { onCancel.run() } }
                        )
                        return@BudgetMiuixTheme
                    }
                    WindowDialog(
                        show = show,
                        title = "添加照片备注",
                        onDismissRequest = { dismissAndRemove { onCancel.run() } }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlassDialogButton(
                                onClick = { dismissAndRemove { onCamera.run() } },
                                modifier = Modifier.fillMaxWidth(),
                                role = GlassDialogButtonRole.Primary
                            ) {
                                Text("拍照", style = MiuixTheme.textStyles.button)
                            }
                            GlassDialogButton(
                                onClick = { dismissAndRemove { onGallery.run() } },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("从相册选择", style = MiuixTheme.textStyles.button)
                            }
                            GlassDialogButton(
                                onClick = { dismissAndRemove { onCancel.run() } },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("取消", style = MiuixTheme.textStyles.button)
                            }
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @JvmStatic
    fun showTextInputDialog(
        activity: Activity,
        title: String,
        hint: String,
        confirmText: String,
        cancelText: String,
        onConfirm: Consumer<String>
    ) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                    afterDismiss?.invoke()
                }, 320L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    if (MiuixTheme.isCoui) {
                        val draft = rememberTextFieldState()
                        LaunchedEffect(Unit) { show = true }
                        CouiInputDialogHost(
                            visible = show,
                            state = draft,
                            title = title,
                            placeholder = hint,
                            confirmText = confirmText,
                            cancelText = cancelText,
                            confirmEnabled = draft.text.isNotBlank(),
                            onConfirm = {
                                val trimmed = draft.text.toString().replace("\n", "").trim()
                                if (trimmed.isEmpty()) {
                                    MiuixToastHelper.showShort(activity, "请输入名称")
                                } else {
                                    dismissAndRemove { onConfirm.accept(trimmed) }
                                }
                            },
                            onDismissRequest = { dismissAndRemove() }
                        )
                        return@BudgetMiuixTheme
                    }
                    var inputText by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) { show = true }
                    BackHandler(enabled = show) { dismissAndRemove() }

                    WindowDialog(
                        show = show,
                        title = title,
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = inputText,
                                onValueChange = { inputText = it.replace("\n", "") },
                                label = hint,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GlassDialogButton(
                                    onClick = { dismissAndRemove() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(cancelText, style = MiuixTheme.textStyles.button)
                                }
                                GlassDialogButton(
                                    onClick = {
                                        val trimmed = inputText.trim()
                                        if (trimmed.isEmpty()) {
                                            MiuixToastHelper.showShort(activity, "请输入名称")
                                        } else {
                                            dismissAndRemove { onConfirm.accept(trimmed) }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    role = GlassDialogButtonRole.Primary
                                ) {
                                    Text(confirmText, style = MiuixTheme.textStyles.button)
                                }
                            }
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /**
     * 原生 Miuix 动作菜单弹窗（替代原生 AlertDialog.setItems 列表弹窗）。
     * 菜单项按传入顺序纵向排列，点击后先收起弹窗再回调 onAction(下标)。
     */
    @JvmStatic
    fun showActionMenuDialog(
        activity: Activity,
        title: String?,
        actions: Array<String>,
        onAction: Consumer<Int>
    ) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        var show by mutableStateOf(false)
        var cleanedUp = false

        lateinit var composeView: ComposeView
        fun dismissAndRemove(afterDismiss: (() -> Unit)? = null) {
            if (!show && cleanedUp) return
            show = false
            if (!cleanedUp) {
                cleanedUp = true
                composeView.postDelayed({
                    (composeView.parent as? ViewGroup)?.removeView(composeView)
                    afterDismiss?.invoke()
                }, 320L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    LaunchedEffect(Unit) { show = true }
                    if (MiuixTheme.isCoui) {
                        val items = remember(actions) {
                            actions.mapIndexed { idx, label -> CouiSingleChoiceItem(idx, label) }
                        }
                        CouiSingleChoiceDialogHost(
                            visible = show,
                            title = title,
                            items = items,
                            selectedValue = -1,
                            onItemSelected = { index ->
                                dismissAndRemove { onAction.accept(index) }
                            },
                            onDismissRequest = { dismissAndRemove() }
                        )
                        return@BudgetMiuixTheme
                    }
                    WindowDialog(
                        show = show,
                        title = title,
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            actions.forEachIndexed { index, label ->
                                GlassDialogButton(
                                    onClick = { dismissAndRemove { onAction.accept(index) } },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(label, style = MiuixTheme.textStyles.button)
                                }
                            }
                            GlassDialogButton(
                                onClick = { dismissAndRemove() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("取消", style = MiuixTheme.textStyles.button)
                            }
                        }
                    }
                }
            }
        }

        contentRoot.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }
}
