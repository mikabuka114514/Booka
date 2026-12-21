package com.example.budgetapp.miuix

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.ThemeConfig
import java.util.function.Consumer
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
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
                                    TextButton(
                                        text = cancelText,
                                        onClick = { dismiss() },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                TextButton(
                                    text = confirmText,
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    onClick = {
                                        dismiss()
                                        onConfirm?.run()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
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
                                    .verticalScroll(rememberScrollState())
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
                            TextButton(
                                text = cancelText,
                                onClick = { dismissAndRemove() },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = confirmText,
                                colors = if (isDestructive) {
                                    ButtonDefaults.textButtonColors(
                                        color = MiuixTheme.colorScheme.errorContainer,
                                        textColor = MiuixTheme.colorScheme.onErrorContainer
                                    )
                                } else {
                                    ButtonDefaults.textButtonColorsPrimary()
                                },
                                onClick = {
                                    dismissAndRemove()
                                    onConfirm.run()
                                },
                                modifier = Modifier.weight(1f)
                            )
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
                    WindowDialog(
                        show = show,
                        title = "添加照片备注",
                        onDismissRequest = { dismissAndRemove { onCancel.run() } }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                text = "拍照",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { dismissAndRemove { onCamera.run() } },
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(
                                text = "从相册选择",
                                onClick = { dismissAndRemove { onGallery.run() } },
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(
                                text = "取消",
                                onClick = { dismissAndRemove { onCancel.run() } },
                                modifier = Modifier.fillMaxWidth()
                            )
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
        val isDark = ThemeConfig.isMiuixEffectiveDark(activity)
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
                }, 200L)
            }
        }

        composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    var inputText by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) { show = true }
                    BackHandler(enabled = show) { dismissAndRemove() }

                    AnimatedVisibility(
                        visible = show,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(150))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (isDark) 0.48f else 0.30f))
                                .imePadding()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { dismissAndRemove() }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedVisibility(
                                visible = show,
                                enter = scaleIn(tween(200), initialScale = 0.94f) + fadeIn(tween(180)),
                                exit = scaleOut(tween(150), targetScale = 0.96f) + fadeOut(tween(150))
                            ) {
                                val shape = RoundedCornerShape(28.dp)
                                val surfaceModifier = Modifier.background(MiuixTheme.colorScheme.surfaceContainer)

                                Column(
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp, vertical = 20.dp)
                                        .fillMaxWidth()
                                        .widthIn(max = 420.dp)
                                        .clip(shape)
                                        .then(surfaceModifier)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {}
                                        )
                                        .padding(horizontal = 24.dp, vertical = 22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    TextField(
                                        value = inputText,
                                        onValueChange = { inputText = it },
                                        label = hint,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        TextButton(
                                            text = cancelText,
                                            colors = if (!isDark) {
                                                ButtonDefaults.textButtonColors(
                                                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.09f),
                                                    textColor = MiuixTheme.colorScheme.onSurface
                                                )
                                            } else {
                                                ButtonDefaults.textButtonColors()
                                            },
                                            onClick = { dismissAndRemove() },
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            text = confirmText,
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                            onClick = {
                                                val trimmed = inputText.trim()
                                                if (trimmed.isEmpty()) {
                                                    MiuixToastHelper.showShort(activity, "请输入名称")
                                                } else {
                                                    dismissAndRemove { onConfirm.accept(trimmed) }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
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
                    WindowDialog(
                        show = show,
                        title = title,
                        onDismissRequest = { dismissAndRemove() }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            actions.forEachIndexed { index, label ->
                                TextButton(
                                    text = label,
                                    onClick = { dismissAndRemove { onAction.accept(index) } },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            TextButton(
                                text = "取消",
                                onClick = { dismissAndRemove() },
                                modifier = Modifier.fillMaxWidth()
                            )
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
