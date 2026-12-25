package com.example.budgetapp.miuix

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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
private object CardSnapshotStore {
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
            bounds?.writeToIntent(intent)
            context.startActivity(intent)
            if (bounds != null) {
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
 * HyperOS 风格卡片容器一镜到底展开 / 收回转场包裹器：
 * - 当 [sourceBounds] 非空时，从卡片/按钮精确位置与圆角以临界阻尼弹簧平滑展开铺满全屏，底层压暗；
 * - 退出时（系统返回 / 顶栏返回 / 保存 / 删除）平滑反向收回至原矩形与圆角后回调 [onDismissed]；
 * - 内容层固定按全屏尺寸布局一次，展开/收回期间仅做 GPU 裁剪与缩放淡入淡出，保证高帧率零重排卡顿。
 */
@Composable
fun MiuixCardExpandContainer(
    sourceBounds: CardSourceBounds?,
    onDismissed: () -> Unit,
    content: @Composable (CardTransformController) -> Unit
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val dismissing = remember { AtomicBoolean(false) }

    val triggerDismiss: () -> Unit = remember(onDismissed, sourceBounds) {
        {
            if (dismissing.compareAndSet(false, true)) {
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.96f,
                            stiffness = when {
                                sourceBounds == null -> 420f
                                sourceBounds.pinSnapshotInPlace -> 300f
                                else -> 480f
                            }
                        )
                    )
                    onDismissed()
                }
            }
        }
    }

    val controller = remember(triggerDismiss) { CardTransformController(triggerDismiss) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = when {
                    sourceBounds == null -> 0.92f
                    sourceBounds.pinSnapshotInPlace -> 0.94f
                    else -> 0.90f
                },
                stiffness = when {
                    sourceBounds == null -> 380f
                    sourceBounds.pinSnapshotInPlace -> 220f
                    else -> 380f
                }
            )
        )
    }

    BackHandler(enabled = true) {
        triggerDismiss()
    }

    if (sourceBounds == null) {
        // 无锚点时使用右侧推入 / 滑出过渡动画
        BudgetMiuixTheme {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val p = progress.value.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.22f * p))
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = fullW * (1f - p)
                        }
                ) {
                    content(controller)
                }
            }
        }
        return
    }

    BudgetMiuixTheme {
        val view = LocalView.current
        val density = LocalDensity.current
        val surfaceBg = MiuixTheme.colorScheme.background
        val cardSurface = MiuixTheme.colorScheme.surfaceContainer

        val snapshotImageBitmap = remember(sourceBounds.snapshotKey) {
            CardSnapshotStore.get(sourceBounds.snapshotKey)?.asImageBitmap()
        }
        DisposableEffect(sourceBounds.snapshotKey) {
            onDispose {
                CardSnapshotStore.remove(sourceBounds.snapshotKey)
            }
        }

        // 读取设备屏幕物理圆角（展开/收起全程由卡片/按钮圆角平滑过渡至屏幕大圆角）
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
        val startCornerRadiusPx = remember(sourceBounds.cornerRadiusDp, sourceBounds.pinSnapshotInPlace, density) {
            val minDp = if (sourceBounds.pinSnapshotInPlace) 12f else 16f
            with(density) { sourceBounds.cornerRadiusDp.coerceAtLeast(minDp).dp.toPx() }
        }
        val isCircleOrPillAnchor = sourceBounds.pinSnapshotInPlace && sourceBounds.cornerRadiusDp >= 20f
        val snapshotExtraLiftPx = remember(density) {
            with(density) { 24.dp.toPx() }
        }
        val sourceWidthDp = remember(sourceBounds.width, density) {
            with(density) { sourceBounds.width.toDp() }
        }
        val sourceHeightDp = remember(sourceBounds.height, density) {
            with(density) { sourceBounds.height.toDp() }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val fullH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val p = progress.value.coerceIn(0f, 1f)
            val isAnimating = p < 0.998f

            // 1. 底层柔和暗色蒙层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f * p))
            )

            // 2. 共享容器当前窗口坐标矩形：
            // - 按钮/底栏胶囊/汇总块（pinSnapshotInPlace = true）：以自身中心为不动圆心等距对称膨胀
            // - 普通列表卡片（pinSnapshotInPlace = false）：经典卡片容器线性展开
            val curLeft: Float
            val curTop: Float
            val curRight: Float
            val curBottom: Float
            val curRadiusPx: Float
            if (sourceBounds.pinSnapshotInPlace) {
                val cx = sourceBounds.left + sourceBounds.width * 0.5f
                val cy = sourceBounds.top + sourceBounds.height * 0.5f
                val startHalfW = sourceBounds.width * 0.5f
                val startHalfH = sourceBounds.height * 0.5f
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
                curLeft = sourceBounds.left * (1f - p)
                curTop = sourceBounds.top * (1f - p)
                curRight = curLeft + sourceBounds.width + (fullW - sourceBounds.width) * p
                curBottom = curTop + sourceBounds.height + (fullH - sourceBounds.height) * p
                curRadiusPx = startCornerRadiusPx + (screenCornerRadiusPx - startCornerRadiusPx) * p
            }
            val curW = (curRight - curLeft).coerceAtLeast(1f)
            val curH = (curBottom - curTop).coerceAtLeast(1f)

            val portalShape = object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density
                ): Outline {
                    val left = if (sourceBounds.pinSnapshotInPlace) curLeft else curLeft.coerceIn(0f, size.width)
                    val top = if (sourceBounds.pinSnapshotInPlace) curTop else curTop.coerceIn(0f, size.height)
                    val right = if (sourceBounds.pinSnapshotInPlace) curRight else curRight.coerceIn(left, size.width)
                    val bottom = if (sourceBounds.pinSnapshotInPlace) curBottom else curBottom.coerceIn(top, size.height)
                    val maxR = minOf(right - left, bottom - top) * 0.5f
                    val r = curRadiusPx.coerceIn(0f, maxR.coerceAtLeast(0f))
                    return Outline.Rounded(
                        RoundRect(
                            left = left,
                            top = top,
                            right = right,
                            bottom = bottom,
                            cornerRadius = CornerRadius(r, r)
                        )
                    )
                }
            }

            // 原快照交叉淡出曲线
            val snapT = (p / 0.38f).coerceIn(0f, 1f)
            val snapshotAlpha = if (snapshotImageBitmap != null) {
                1f - snapT * snapT * (3f - 2f * snapT)
            } else {
                0f
            }

            // 目标页内容交叉淡入曲线
            val contentStart = if (sourceBounds.pinSnapshotInPlace) 0.18f else 0.12f
            val contentSpan = if (sourceBounds.pinSnapshotInPlace) 0.26f else 0.32f
            val contentT = ((p - contentStart) / contentSpan).coerceIn(0f, 1f)
            val contentAlpha = contentT * contentT * (3f - 2f * contentT)

            val startPortalSurface = when {
                sourceBounds.startSurfaceColorArgb != null -> Color(sourceBounds.startSurfaceColorArgb)
                sourceBounds.pinSnapshotInPlace -> surfaceBg
                else -> cardSurface
            }
            val colorP = if (sourceBounds.pinSnapshotInPlace) {
                ((p - 0.18f) / 0.50f).coerceIn(0f, 1f)
            } else {
                p
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        clip = isAnimating
                        shape = portalShape
                    }
                    .background(lerp(startPortalSurface, surfaceBg, colorP))
            ) {
                // 目标页内容层
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = contentAlpha
                        }
                ) {
                    content(controller)
                }

                // 原来数据层：pinSnapshotInPlace 时原地固定淡出/淡入，否则随容器上滑淡出
                if (snapshotImageBitmap != null && snapshotAlpha > 0.005f) {
                    if (sourceBounds.pinSnapshotInPlace) {
                        Image(
                            bitmap = snapshotImageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .offset { IntOffset(sourceBounds.left, sourceBounds.top) }
                                .size(width = sourceWidthDp, height = sourceHeightDp)
                                .clip(RoundedCornerShape(sourceBounds.cornerRadiusDp.dp))
                                .graphicsLayer {
                                    alpha = snapshotAlpha
                                }
                        )
                    } else {
                        val snapX = curLeft + (curW - sourceBounds.width) * 0.5f
                        val snapY = curTop - snapshotExtraLiftPx * snapT
                        Image(
                            bitmap = snapshotImageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .offset { IntOffset(snapX.roundToInt(), snapY.roundToInt()) }
                                .size(width = sourceWidthDp, height = sourceHeightDp)
                                .graphicsLayer {
                                    alpha = snapshotAlpha
                                }
                        )
                    }
                }
            }
        }
    }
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
