package com.example.budgetapp.miuix

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.budgetapp.R
import com.example.budgetapp.util.MotionPolicy
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 内存级卡片快照暂存池：用于容器转场期间承载被点击卡片的“原来数据”上滑淡出 / 下滑淡入效果，
 * 避免通过 Intent 传递 Bitmap 触发 Binder 限制；最多保留 2 份，退出转场自动清理。
 */
internal object CardSnapshotStore {
    private val idGen = AtomicLong(1L)
    private val cache = LinkedHashMap<String, Bitmap>(4, 0.75f, true)

    @Synchronized
    fun put(bitmap: Bitmap): String {
        val key = "card_snap_${idGen.getAndIncrement()}"
        cache[key] = bitmap
        while (cache.size > 2) {
            val oldestKey = cache.keys.firstOrNull() ?: break
            cache.remove(oldestKey)
        }
        return key
    }

    @Synchronized
    fun get(key: String?): Bitmap? {
        if (key.isNullOrEmpty()) return null
        return cache[key]?.takeIf { !it.isRecycled }
    }

    @Synchronized
    fun remove(key: String?) {
        if (!key.isNullOrEmpty()) {
            cache.remove(key)
        }
    }
}

/**
 * 被点击卡片/按钮在窗口坐标系中的矩形区域、圆角与可选内容快照，用于驱动 HyperOS 风格的共享容器一镜到底展开/收回动画。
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
        intent.putExtra(EXTRA_PIN_SNAPSHOT_IN_PLACE, pinSnapshotInPlace)
        if (startSurfaceColorArgb != null) {
            intent.putExtra(EXTRA_HAS_START_SURFACE_COLOR, true)
            intent.putExtra(EXTRA_START_SURFACE_COLOR_ARGB, startSurfaceColorArgb)
        }
        if (!snapshotKey.isNullOrEmpty()) {
            intent.putExtra(EXTRA_SNAPSHOT_KEY, snapshotKey)
        }
    }

    companion object {
        /**
         * 标记包含 Miuix OS4 layerBackdrop 模糊层的宿主 ComposeView：
         * 禁止对其执行软件 Canvas 的 view.draw(canvas) 离屏截图，避免污染硬件 RenderEffect 导致顶栏/模糊层失效。
         */
        @JvmStatic
        fun markBlurHost(view: View?) {
            view?.setTag(R.id.tag_miuix_blur_host, java.lang.Boolean.TRUE)
        }

        /** 沿 Android View 父链向上查找是否处于已标记的模糊宿主内。 */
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
        private const val EXTRA_SNAPSHOT_KEY = "miuix_card_transform_snapshot_key"
        private const val EXTRA_PIN_SNAPSHOT_IN_PLACE = "miuix_card_transform_pin_snapshot_in_place"
        private const val EXTRA_HAS_START_SURFACE_COLOR = "miuix_card_transform_has_start_surface_color"
        private const val EXTRA_START_SURFACE_COLOR_ARGB = "miuix_card_transform_start_surface_color_argb"

        private fun captureViewSnapshot(view: View): String? = runCatching {
            if (isBlurHost(view)) return null
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0 || w > 2400 || h > 2400) return null
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            view.draw(canvas)
            CardSnapshotStore.put(bmp)
        }.getOrNull()

        private fun captureComposeRegionSnapshot(hostView: View?, coords: LayoutCoordinates): String? = runCatching {
            if (hostView == null || !coords.isAttached) return null
            if (isBlurHost(hostView)) return null
            val rootRect = coords.boundsInRoot()
            val w = rootRect.width.roundToInt()
            val h = rootRect.height.roundToInt()
            if (w <= 0 || h <= 0 || w > 2400 || h > 2400) return null
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.translate(-rootRect.left, -rootRect.top)
            hostView.draw(canvas)
            CardSnapshotStore.put(bmp)
        }.getOrNull()

        @JvmStatic
        @JvmOverloads
        fun fromView(view: View?, cornerRadiusDp: Float = 16f): CardSourceBounds? {
            if (view == null || view.width <= 0 || view.height <= 0) return null
            val loc = IntArray(2)
            view.getLocationInWindow(loc)
            val snapKey = captureViewSnapshot(view)
            return CardSourceBounds(
                left = loc[0],
                top = loc[1],
                width = view.width,
                height = view.height,
                cornerRadiusDp = cornerRadiusDp,
                snapshotKey = snapKey
            )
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
                cornerRadiusDp = cornerRadiusDp,
                snapshotKey = null
            )
        }

        fun fromLayoutCoordinates(
            coords: LayoutCoordinates?,
            cornerRadiusDp: Float = 16f,
            hostView: View? = null,
            pinSnapshotInPlace: Boolean = false,
            startSurfaceColorArgb: Int? = null
        ): CardSourceBounds? {
            if (coords == null || !coords.isAttached) return null
            val rect = coords.boundsInWindow()
            val w = rect.width.roundToInt()
            val h = rect.height.roundToInt()
            if (w <= 0 || h <= 0) return null
            val snapKey = captureComposeRegionSnapshot(hostView, coords)
            return CardSourceBounds(
                left = rect.left.roundToInt(),
                top = rect.top.roundToInt(),
                width = w,
                height = h,
                cornerRadiusDp = cornerRadiusDp,
                snapshotKey = snapKey,
                pinSnapshotInPlace = pinSnapshotInPlace,
                startSurfaceColorArgb = startSurfaceColorArgb
            )
        }

        @JvmStatic
        fun readFromIntent(intent: Intent?): CardSourceBounds? {
            if (intent == null || !intent.getBooleanExtra(EXTRA_HAS_BOUNDS, false)) return null
            val w = intent.getIntExtra(EXTRA_WIDTH, 0)
            val h = intent.getIntExtra(EXTRA_HEIGHT, 0)
            if (w <= 0 || h <= 0) return null
            val hasStartColor = intent.getBooleanExtra(EXTRA_HAS_START_SURFACE_COLOR, false)
            return CardSourceBounds(
                left = intent.getIntExtra(EXTRA_LEFT, 0),
                top = intent.getIntExtra(EXTRA_TOP, 0),
                width = w,
                height = h,
                cornerRadiusDp = intent.getFloatExtra(EXTRA_RADIUS_DP, 16f),
                snapshotKey = intent.getStringExtra(EXTRA_SNAPSHOT_KEY),
                pinSnapshotInPlace = intent.getBooleanExtra(EXTRA_PIN_SNAPSHOT_IN_PLACE, false),
                startSurfaceColorArgb = if (hasStartColor) {
                    intent.getIntExtra(EXTRA_START_SURFACE_COLOR_ARGB, 0)
                } else null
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

        @JvmStatic
        fun startActivity(context: Context, intent: Intent, bounds: CardSourceBounds?) {
            val resolvedBounds = bounds ?: MiuixSeamlessClickTracker.consumeForLaunch(context, intent)
            resolvedBounds?.writeToIntent(intent)
            context.startActivity(intent)
            if (resolvedBounds != null) {
                findActivity(context)?.let { act ->
                    disableActivityTransition(act, isOpen = true)
                }
            }
        }

        @JvmStatic
        fun disableActivityTransition(activity: Activity, isOpen: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val type = if (isOpen) Activity.OVERRIDE_TRANSITION_OPEN else Activity.OVERRIDE_TRANSITION_CLOSE
                activity.overrideActivityTransition(type, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        }
    }
}

/**
 * 容器转场控制句柄：页面内返回按钮、保存/删除回调调用 `dismiss()` 即可先执行反向收回动画再 finish。
 */
class CardTransformController(
    private val onRequestDismiss: () -> Unit
) {
    fun dismiss() = onRequestDismiss()
}

/**
 * HyperOS / Miuix OS4 风格容器一镜到底展开 / 收回转场包裹器：
 * - 当 [sourceBounds] 非空（或可从全局点击源捕获器自动恢复点击按钮/卡片锚点）时，
 *   从源矩形/圆角或胶囊中心以临界阻尼弹簧（无过冲、无截断顿挫）丝滑展开铺满全屏；
 * - 退出时（系统返回 / 顶栏返回 / 保存 / 删除）平滑反向收回原处后回调 [onDismissed]；
 * - 动画进度仅在 draw / placement / graphicsLayer 阶段读取，转场全程不对业务页面做任何重组与重排，
 *   仅在 GPU 合成层做圆角路径裁剪、背景插值与快照交叉淡入淡出，保证高帧率丝滑；
 * - 系统「减弱动画」开启时自动降级为直接切换。
 */
@Composable
fun MiuixCardExpandContainer(
    sourceBounds: CardSourceBounds?,
    onDismissed: () -> Unit,
    pageBackgroundColor: Color? = null,
    themeColorMode: Int? = null,
    content: @Composable (CardTransformController) -> Unit
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { CardSourceBounds.findActivity(context) }
    val reducedMotion = remember(context) {
        MotionPolicy.isReducedMotion(context) || !ValueAnimator.areAnimatorsEnabled()
    }
    val effectiveSourceBounds = remember(sourceBounds, hostActivity) {
        sourceBounds ?: hostActivity?.let { MiuixSeamlessClickTracker.consumeForTarget(it) }
    }
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val dismissing = remember { AtomicBoolean(false) }

    val triggerDismiss: () -> Unit = remember(onDismissed, effectiveSourceBounds, reducedMotion) {
        {
            if (dismissing.compareAndSet(false, true)) {
                hostActivity?.let { CardSourceBounds.disableActivityTransition(it, isOpen = false) }
                if (reducedMotion) {
                    onDismissed()
                } else {
                    scope.launch {
                        progress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 1f,
                                stiffness = 300f,
                                visibilityThreshold = 0.0005f
                            )
                        )
                        onDismissed()
                    }
                }
            }
        }
    }

    val controller = remember(triggerDismiss) { CardTransformController(triggerDismiss) }

    LaunchedEffect(Unit) {
        hostActivity?.let { CardSourceBounds.disableActivityTransition(it, isOpen = true) }
        if (!reducedMotion) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 1f,
                    stiffness = 260f,
                    visibilityThreshold = 0.0005f
                )
            )
        } else {
            progress.snapTo(1f)
        }
    }

    BackHandler(enabled = true) {
        triggerDismiss()
    }

    BudgetMiuixTheme(miuixColorMode = themeColorMode) {
        val surfaceBg = pageBackgroundColor ?: MiuixTheme.colorScheme.background
        val bounds = effectiveSourceBounds

        if (bounds == null) {
            // 无锚点兜底：干净交叉淡入 + 极轻微缩放归位（不加暗底，避免半透明期间压暗页面色彩）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.96f + 0.04f * p
                        scaleX = s
                        scaleY = s
                    }
                    .background(surfaceBg)
            ) {
                content(controller)
            }
            return@BudgetMiuixTheme
        }

        val view = LocalView.current
        val density = LocalDensity.current
        val cardSurface = MiuixTheme.colorScheme.surfaceContainer

        val snapshotImageBitmap = remember(bounds.snapshotKey) {
            CardSnapshotStore.get(bounds.snapshotKey)?.asImageBitmap()
        }
        DisposableEffect(bounds.snapshotKey) {
            onDispose {
                CardSnapshotStore.remove(bounds.snapshotKey)
            }
        }

        // 设备屏幕物理圆角：展开/收起全程由按钮圆角平滑过渡至屏幕大圆角
        val screenCornerRadiusPx = remember(view, density) {
            val defaultPx = with(density) { 38.dp.toPx() }
            val minPx = with(density) { 30.dp.toPx() }
            val maxPx = with(density) { 48.dp.toPx() }
            val hwPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.rootWindowInsets
                    ?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                    ?.radius
                    ?.toFloat()
                    ?.takeIf { it > 0f }
            } else {
                null
            }
            (hwPx ?: defaultPx).coerceIn(minPx, maxPx)
        }
        val startCornerRadiusPx = remember(bounds.cornerRadiusDp, bounds.pinSnapshotInPlace, density) {
            val minDp = if (bounds.pinSnapshotInPlace) 12f else 16f
            with(density) { bounds.cornerRadiusDp.coerceAtLeast(minDp).dp.toPx() }
        }
        val isCircleOrPillAnchor = bounds.pinSnapshotInPlace && bounds.cornerRadiusDp >= 20f
        val snapshotExtraLiftPx = remember(density) { with(density) { 20.dp.toPx() } }
        val sourceWidthDp = remember(bounds.width, density) { with(density) { bounds.width.toDp() } }
        val sourceHeightDp = remember(bounds.height, density) { with(density) { bounds.height.toDp() } }

        val pin = bounds.pinSnapshotInPlace
        val srcLeft = bounds.left.toFloat()
        val srcTop = bounds.top.toFloat()
        val srcW = bounds.width.toFloat()
        val srcH = bounds.height.toFloat()
        val startPortalSurface = when {
            bounds.startSurfaceColorArgb != null -> Color(bounds.startSurfaceColorArgb)
            pageBackgroundColor != null -> surfaceBg
            pin -> surfaceBg
            else -> cardSurface
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    val fullW = size.width
                    val fullH = size.height
                    val curLeft: Float
                    val curTop: Float
                    val curRight: Float
                    val curBottom: Float
                    val curRadiusPx: Float
                    if (pin) {
                        val cx = srcLeft + srcW * 0.5f
                        val cy = srcTop + srcH * 0.5f
                        val startHalfW = srcW * 0.5f
                        val startHalfH = srcH * 0.5f
                        val maxHalfW = maxOf(cx, fullW - cx)
                        val maxHalfH = maxOf(cy, fullH - cy)
                        val maxDist = hypot(maxHalfW.toDouble(), maxHalfH.toDouble()).toFloat()
                        val d = maxDist * p.pow(1.18f)

                        val rawLeft = cx - (startHalfW + d)
                        val rawTop = cy - (startHalfH + d)
                        val rawRight = cx + (startHalfW + d)
                        val rawBottom = cy + (startHalfH + d)

                        val settleT = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
                        val settle = settleT * settleT * (3f - 2f * settleT)

                        curLeft = rawLeft * (1f - settle)
                        curTop = rawTop * (1f - settle)
                        curRight = rawRight + (fullW - rawRight) * settle
                        curBottom = rawBottom + (fullH - rawBottom) * settle

                        val bloomRadius = if (isCircleOrPillAnchor) {
                            minOf(startHalfW + d, startHalfH + d)
                        } else {
                            startCornerRadiusPx + d * 0.35f
                        }
                        curRadiusPx = bloomRadius * (1f - settle) + screenCornerRadiusPx * settle
                    } else {
                        curLeft = srcLeft * (1f - p)
                        curTop = srcTop * (1f - p)
                        curRight = curLeft + srcW + (fullW - srcW) * p
                        curBottom = curTop + srcH + (fullH - srcH) * p
                        curRadiusPx = startCornerRadiusPx + (screenCornerRadiusPx - startCornerRadiusPx) * p
                    }

                    val l = if (pin) curLeft else curLeft.coerceIn(0f, fullW)
                    val t = if (pin) curTop else curTop.coerceIn(0f, fullH)
                    val r = if (pin) curRight else curRight.coerceIn(l, fullW)
                    val bt = if (pin) curBottom else curBottom.coerceIn(t, fullH)
                    val maxR = (minOf(r - l, bt - t) * 0.5f).coerceAtLeast(0f)
                    val rad = curRadiusPx.coerceIn(0f, maxR)

                    // 完全展开后去掉圆角裁剪，保证阴影、弹层与边缘绘制完整清晰；
                    // 动画期间每帧传入新实例以触发 RenderNode 抗锯齿轮廓裁剪更新。
                    clip = p < 0.995f
                    shape = PortalMorphShape(l, t, r, bt, rad)
                }
                .drawBehind {
                    val p = progress.value.coerceIn(0f, 1f)
                    val colorP = if (pin) ((p - 0.18f) / 0.50f).coerceIn(0f, 1f) else p
                    drawRect(color = lerp(startPortalSurface, surfaceBg, colorP))
                }
        ) {
            // 目标页内容层：透明度在 graphicsLayer 绘制阶段读取，不触发内容重组
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value.coerceIn(0f, 1f)
                        val contentStart = if (pin) 0.18f else 0.12f
                        val contentSpan = if (pin) 0.26f else 0.32f
                        val contentT = ((p - contentStart) / contentSpan).coerceIn(0f, 1f)
                        alpha = contentT * contentT * (3f - 2f * contentT)
                    }
            ) {
                content(controller)
            }

            // 来源快照层：固定在原矩形交叉淡出（非原地绽放模式带轻微上移消散），零拉伸错位
            if (snapshotImageBitmap != null) {
                Image(
                    bitmap = snapshotImageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .offset { IntOffset(srcLeft.roundToInt(), srcTop.roundToInt()) }
                        .size(width = sourceWidthDp, height = sourceHeightDp)
                        .clip(RoundedCornerShape(bounds.cornerRadiusDp.dp))
                        .graphicsLayer {
                            val p = progress.value.coerceIn(0f, 1f)
                            val snapT = (p / 0.34f).coerceIn(0f, 1f)
                            val smooth = snapT * snapT * (3f - 2f * snapT)
                            alpha = 1f - smooth
                            if (!pin) {
                                translationY = -snapshotExtraLiftPx * smooth
                            }
                        }
                )
            }
        }
    }
}

/**
 * 仅在 graphicsLayer 块内逐帧创建的圆角矩形 Shape（不覆写 equals，确保实例不相等以刷新 RenderNode 轮廓）。
 */
private class PortalMorphShape(
    private val l: Float,
    private val t: Float,
    private val r: Float,
    private val b: Float,
    private val radiusPx: Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        return Outline.Rounded(
            RoundRect(
                left = l,
                top = t,
                right = r,
                bottom = b,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }
}

/**
 * 通用页面容器转场包装器：自动读取显式 CardSourceBounds（缺省时由全局点击源捕获器自动恢复），
 * 统一驱动展开/收回动画与系统窗口动画屏蔽，onDismissed 时安全 finish。
 */
@Composable
fun MiuixSeamlessPage(
    activity: Activity,
    pageBackgroundColor: Color? = null,
    themeColorMode: Int? = null,
    content: @Composable (CardTransformController) -> Unit
) {
    val sourceBounds = remember(activity.intent) { CardSourceBounds.readFromIntent(activity.intent) }
    MiuixCardExpandContainer(
        sourceBounds = sourceBounds,
        onDismissed = {
            activity.finish()
            CardSourceBounds.disableActivityTransition(activity, isOpen = false)
        },
        pageBackgroundColor = pageBackgroundColor,
        themeColorMode = themeColorMode,
        content = content
    )
}

/**
 * 为传统 XML Activity 或顶层 ContentView（如 AiChatActivity）包裹 MiuixCardExpandContainer，
 * 复用同一套容器展开/收回与原地快照动画。
 */
object MiuixCardViewTransformHelper {
    @JvmStatic
    fun wrapActivityContent(
        activity: androidx.activity.ComponentActivity,
        onControllerReady: java.util.function.Consumer<CardTransformController>,
        onDismissed: Runnable
    ) {
        val contentParent = activity.findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        if (contentParent.childCount <= 0) return
        val existingChild = contentParent.getChildAt(0) ?: return
        contentParent.removeView(existingChild)

        val sourceBounds = CardSourceBounds.readFromIntent(activity.intent)
        val composeView = androidx.compose.ui.platform.ComposeView(activity).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            setContent {
                MiuixCardExpandContainer(
                    sourceBounds = sourceBounds,
                    onDismissed = { onDismissed.run() }
                ) { controller ->
                    onControllerReady.accept(controller)
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { existingChild },
                        modifier = Modifier.fillMaxSize(),
                        update = { view ->
                            androidx.core.view.ViewCompat.requestApplyInsets(view)
                        }
                    )
                }
            }
        }
        contentParent.addView(composeView)
    }
}
