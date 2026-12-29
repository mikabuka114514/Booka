package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import com.example.budgetapp.R
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * 跨 Activity 启动上下文（仅用于记录来源位置信息兼容旧调用，不再驱动跨窗口假容器裁剪）。
 *
 * 跨窗口一镜到底依赖透明窗口 + 系统窗口缩放叠加 + 延迟 finish，在 HyperOS/MIUIX 上会同时出现
 * 系统滑入/缩放、窗口圆角裁切和 Compose 路径裁剪三套动画叠加，导致半透明透底、行内容被裁断与黑块。
 * 现在跨 Activity 统一使用不透明窗口配合主题 `windowAnimationStyle` 的方向性平移视差转场，
 * 页内多级导航则继续使用 Miuix 官方 `NavTransitions`。
 */
data class CardSourceBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val cornerRadiusDp: Float = 16f,
    val snapshotKey: String? = null,
    val pinSnapshotInPlace: Boolean = false,
    val startSurfaceColorArgb: Int? = null
) {
    fun writeToIntent(intent: Intent) {
        intent.putExtra(EXTRA_HAS_BOUNDS, true)
        intent.putExtra(EXTRA_LEFT, left)
        intent.putExtra(EXTRA_TOP, top)
        intent.putExtra(EXTRA_WIDTH, width)
        intent.putExtra(EXTRA_HEIGHT, height)
        intent.putExtra(EXTRA_RADIUS_DP, cornerRadiusDp)
    }

    companion object {
        /** 保留给模糊层宿主标记兼容，不触发任何离屏软件截图。 */
        @JvmStatic
        fun markBlurHost(view: View?) {
            view?.setTag(R.id.tag_miuix_blur_host, java.lang.Boolean.TRUE)
        }

        fun isBlurHost(view: View?): Boolean {
            var cur: Any? = view
            while (cur is View) {
                if (cur.getTag(R.id.tag_miuix_blur_host) == java.lang.Boolean.TRUE) return true
                cur = cur.parent
            }
            return false
        }

        private const val EXTRA_HAS_BOUNDS = "miuix_card_transform_has_bounds"
        private const val EXTRA_LEFT = "miuix_card_transform_left"
        private const val EXTRA_TOP = "miuix_card_transform_top"
        private const val EXTRA_WIDTH = "miuix_card_transform_width"
        private const val EXTRA_HEIGHT = "miuix_card_transform_height"
        private const val EXTRA_RADIUS_DP = "miuix_card_transform_radius_dp"

        @JvmStatic
        @JvmOverloads
        fun fromView(view: View?, cornerRadiusDp: Float = 16f): CardSourceBounds? {
            return fromViewNoSnapshot(view, cornerRadiusDp)
        }

        @JvmStatic
        @JvmOverloads
        fun fromViewNoSnapshot(view: View?, cornerRadiusDp: Float = 16f): CardSourceBounds? {
            if (view == null || view.width <= 0 || view.height <= 0) return null
            val loc = IntArray(2)
            view.getLocationInWindow(loc)
            return CardSourceBounds(
                left = loc[0],
                top = loc[1],
                width = view.width,
                height = view.height,
                cornerRadiusDp = cornerRadiusDp
            )
        }

        @JvmStatic
        @JvmOverloads
        fun fromLayoutCoordinates(
            coords: LayoutCoordinates?,
            cornerRadiusDp: Float = 16f,
            hostView: View? = null,
            pinSnapshotInPlace: Boolean = false,
            startSurfaceColorArgb: Int? = null
        ): CardSourceBounds? {
            if (coords == null || !coords.isAttached) return null
            val rect: Rect = coords.boundsInWindow()
            val w = rect.width.roundToInt()
            val h = rect.height.roundToInt()
            if (w <= 0 || h <= 0) return null
            return CardSourceBounds(
                left = rect.left.roundToInt(),
                top = rect.top.roundToInt(),
                width = w,
                height = h,
                cornerRadiusDp = cornerRadiusDp
            )
        }

        @JvmStatic
        fun readFromIntent(intent: Intent?): CardSourceBounds? {
            if (intent == null || !intent.getBooleanExtra(EXTRA_HAS_BOUNDS, false)) return null
            val w = intent.getIntExtra(EXTRA_WIDTH, 0)
            val h = intent.getIntExtra(EXTRA_HEIGHT, 0)
            if (w <= 0 || h <= 0) return null
            return CardSourceBounds(
                left = intent.getIntExtra(EXTRA_LEFT, 0),
                top = intent.getIntExtra(EXTRA_TOP, 0),
                width = w,
                height = h,
                cornerRadiusDp = intent.getFloatExtra(EXTRA_RADIUS_DP, 16f)
            )
        }

        @JvmStatic
        fun findActivity(context: Context?): Activity? {
            var cur = context
            while (cur is ContextWrapper) {
                if (cur is Activity) return cur
                cur = cur.baseContext
            }
            return cur as? Activity
        }

        /** 统一普通不透明窗口启动，交主题 windowAnimationStyle 完成进入/退出动画。 */
        @JvmStatic
        @JvmOverloads
        fun startActivity(context: Context, intent: Intent, bounds: CardSourceBounds? = null) {
            if (bounds != null) {
                bounds.writeToIntent(intent)
            }
            context.startActivity(intent)
        }
    }
}

/** 页面关闭控制器：立即回调关闭，不再等待收回弹簧结束。 */
class CardTransformController(
    private val onRequestDismiss: () -> Unit
) {
    fun dismiss() {
        onRequestDismiss()
    }
}

/**
 * 页面容器：保持原有签名兼容所有 Activity 包装点，内部直接渲染不透明背景与页面内容，
 * 关闭时立即回调 onDismissed（finish），由系统窗口动画负责进出场。
 */
@Composable
fun MiuixCardExpandContainer(
    sourceBounds: CardSourceBounds?,
    onDismissed: () -> Unit,
    pageBackgroundColor: Color? = null,
    themeColorMode: Int? = null,
    content: @Composable (CardTransformController) -> Unit
) {
    val dismissed = remember { AtomicBoolean(false) }
    val currentOnDismissed by rememberUpdatedState(onDismissed)
    val triggerDismiss = remember(dismissed) {
        {
            if (dismissed.compareAndSet(false, true)) {
                currentOnDismissed()
            }
        }
    }

    BackHandler(enabled = true) {
        triggerDismiss()
    }

    val controller = remember(triggerDismiss) { CardTransformController(triggerDismiss) }

    BudgetMiuixTheme(miuixColorMode = themeColorMode) {
        val surfaceBg = pageBackgroundColor ?: MiuixTheme.colorScheme.background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(surfaceBg)
        ) {
            content(controller)
            if (AppLockPrivacyState.masked) {
                AppLockPrivacyOverlay(modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * 通用页面容器包装：不拦截或覆盖窗口动画，仅提供关闭回调与主题包裹。
 */
@Composable
fun MiuixSeamlessPage(
    activity: Activity,
    pageBackgroundColor: Color? = null,
    themeColorMode: Int? = null,
    content: @Composable (CardTransformController) -> Unit
) {
    MiuixCardExpandContainer(
        sourceBounds = null,
        onDismissed = { activity.finish() },
        pageBackgroundColor = pageBackgroundColor,
        themeColorMode = themeColorMode,
        content = content
    )
}

/**
 * 兼容既有 Activity 的关闭回调注册：不再对 setContent 的 ComposeView 做 removeView/二次包裹
 * （避免重挂父容器导致渲染与返回状态异常），直接把立即关闭的控制器交给调用方。
 */
object MiuixCardViewTransformHelper {
    @JvmStatic
    fun wrapActivityContent(
        activity: androidx.activity.ComponentActivity,
        onControllerReady: java.util.function.Consumer<CardTransformController>,
        onDismissed: Runnable
    ) {
        onControllerReady.accept(
            CardTransformController { onDismissed.run() }
        )
    }
}
