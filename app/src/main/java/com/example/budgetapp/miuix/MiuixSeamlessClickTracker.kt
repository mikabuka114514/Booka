package com.example.budgetapp.miuix

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import androidx.cardview.widget.CardView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import com.example.budgetapp.MainActivity
import com.example.budgetapp.util.MotionPolicy
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 全局点击源捕获器：无侵入监听各 Activity Window 的触摸事件，在手指抬起（触发 onClick）的瞬间
 * 定位被点击的 Compose 可点击组件（通过语义树 OnClick 节点）或传统 XML 可点击 View，
 * 记录其窗口矩形、圆角、展开模式与快照，供随后启动的目标页 [MiuixCardExpandContainer] 自动消费，
 * 实现「点哪个按钮/卡片，新页面就从哪里展开，返回时再收回到哪里」的一镜到底无缝动画。
 */
object MiuixSeamlessClickTracker {

    private const val MAX_CLICK_AGE_MS = 2000L

    private val installedWindows: MutableSet<Window> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Window, Boolean>()))

    private val lock = Any()
    private var lastRecord: ClickRecord? = null

    private class ClickRecord(
        val sourceActivityRef: WeakReference<Activity>,
        val bounds: CardSourceBounds,
        val timestampMs: Long
    )

    private class TrackingWindowCallback(
        private val delegate: Window.Callback,
        private val activityRef: WeakReference<Activity>
    ) : Window.Callback by delegate {

        private var downX = 0f
        private var downY = 0f
        private var downTimeMs = 0L

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            runCatching {
                val activity = activityRef.get()
                if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            downTimeMs = event.eventTime
                        }
                        MotionEvent.ACTION_UP -> {
                            val dx = event.x - downX
                            val dy = event.y - downY
                            val slop = ViewConfiguration.get(activity).scaledTouchSlop * 1.5f
                            val duration = event.eventTime - downTimeMs
                            if (downTimeMs > 0L && duration <= 800L && hypot(dx.toDouble(), dy.toDouble()) <= slop) {
                                recordClick(activity, event.x, event.y)
                            } else {
                                // 滑动/长按结束时清除旧点击缓存，防止无关跳转误用旧锚点。
                                clearRecord()
                            }
                            downTimeMs = 0L
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            downTimeMs = 0L
                            clearRecord()
                        }
                    }
                }
            }
            return delegate.dispatchTouchEvent(event)
        }
    }

    @JvmStatic
    fun install(activity: Activity) {
        try {
            if (MotionPolicy.isReducedMotion(activity) || !ValueAnimator.areAnimatorsEnabled()) return
            val window = activity.window ?: return
            synchronized(installedWindows) {
                if (installedWindows.contains(window)) return
                val original = window.callback ?: return
                if (original !is TrackingWindowCallback) {
                    window.callback = TrackingWindowCallback(original, WeakReference(activity))
                }
                installedWindows.add(window)
            }
        } catch (_: Throwable) {
            // 监听安装失败不影响任何正常交互
        }
    }

    private fun clearRecord() {
        synchronized(lock) {
            lastRecord?.let { CardSnapshotStore.remove(it.bounds.snapshotKey) }
            lastRecord = null
        }
    }

    private fun recordClick(activity: Activity, x: Float, y: Float) {
        val decorView = activity.window?.decorView ?: return
        val screenW = decorView.width.toFloat().coerceAtLeast(1f)
        val screenH = decorView.height.toFloat().coerceAtLeast(1f)
        val density = activity.resources.displayMetrics.density
        val screenWidthDp = screenW / density.coerceAtLeast(0.5f)

        val composeViews = ArrayList<View>(2)
        collectComposeViews(decorView, composeViews)

        // 优先从后往前（顶层覆盖层优先）查找 Compose 可点击节点
        var bestNode: SemanticsNode? = null
        var bestHost: View? = null
        for (i in composeViews.lastIndex downTo 0) {
            val cv = composeViews[i]
            if (!cv.isShown || cv.width <= 0 || cv.height <= 0) continue
            val found = arrayOfNulls<SemanticsNode>(1)
            val owner = (cv as? ViewRootForTest)?.semanticsOwner ?: continue
            findBestComposeClickNode(owner.unmergedRootSemanticsNode, x, y, screenW, screenH, found)
            val candidate = found[0] ?: continue
            if (bestNode == null ||
                candidate.boundsInWindow.width * candidate.boundsInWindow.height <
                bestNode!!.boundsInWindow.width * bestNode!!.boundsInWindow.height
            ) {
                bestNode = candidate
                bestHost = cv
            }
        }

        val rectWindow: android.graphics.RectF
        val cornerRadiusDp: Float
        val pinInPlace: Boolean
        val snapshotKey: String?

        if (bestNode != null && bestHost != null) {
            val r = bestNode.boundsInWindow
            rectWindow = android.graphics.RectF(r.left, r.top, r.right, r.bottom)
            val wDp = rectWindow.width() / density
            val hDp = rectWindow.height() / density
            when {
                wDp <= 64f && abs(wDp - hDp) <= 10f -> {
                    // 圆形图标按钮：等径圆形原地绽放展开
                    cornerRadiusDp = minOf(wDp, hDp) * 0.5f
                    pinInPlace = true
                }
                wDp < screenWidthDp * 0.65f -> {
                    // 胶囊 / 中等宽按钮：原地绽放展开
                    cornerRadiusDp = if (hDp <= 60f) {
                        (hDp * 0.5f).coerceAtMost(24f)
                    } else {
                        14f
                    }
                    pinInPlace = true
                }
                else -> {
                    // 整行设置项 / 列表卡片 / 大卡片：从原矩形无缝容器展开
                    cornerRadiusDp = 16f
                    pinInPlace = false
                }
            }
            snapshotKey = captureComposeSnapshot(bestHost, rectWindow)
        } else {
            val targetView = findBestXmlClickView(decorView, x, y, screenW, screenH) ?: return
            val loc = IntArray(2)
            targetView.getLocationInWindow(loc)
            rectWindow = android.graphics.RectF(
                loc[0].toFloat(),
                loc[1].toFloat(),
                (loc[0] + targetView.width).toFloat(),
                (loc[1] + targetView.height).toFloat()
            )
            val wDp = rectWindow.width() / density
            val hDp = rectWindow.height() / density
            val xmlRadiusDp = extractXmlCornerRadiusDp(targetView, density)
            when {
                xmlRadiusDp != null && wDp <= 64f && abs(wDp - hDp) <= 10f -> {
                    cornerRadiusDp = minOf(wDp, hDp) * 0.5f
                    pinInPlace = true
                }
                wDp < screenWidthDp * 0.65f -> {
                    cornerRadiusDp = if (hDp <= 60f) {
                        xmlRadiusDp ?: (hDp * 0.5f).coerceAtMost(24f)
                    } else {
                        xmlRadiusDp ?: 14f
                    }
                    pinInPlace = true
                }
                else -> {
                    cornerRadiusDp = xmlRadiusDp ?: 16f
                    pinInPlace = false
                }
            }
            snapshotKey = captureViewSnapshot(targetView)
        }

        if (rectWindow.width() < 2f || rectWindow.height() < 2f) return
        val bounds = CardSourceBounds(
            left = rectWindow.left.roundToInt(),
            top = rectWindow.top.roundToInt(),
            width = rectWindow.width().roundToInt(),
            height = rectWindow.height().roundToInt(),
            cornerRadiusDp = cornerRadiusDp.coerceAtLeast(8f),
            snapshotKey = snapshotKey,
            pinSnapshotInPlace = pinInPlace
        )
        synchronized(lock) {
            lastRecord?.let { CardSnapshotStore.remove(it.bounds.snapshotKey) }
            lastRecord = ClickRecord(WeakReference(activity), bounds, SystemClock.uptimeMillis())
        }
    }

    private fun isValidTargetIntent(context: Context, intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.flags and Intent.FLAG_ACTIVITY_NO_ANIMATION != 0) return false
        if (intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0) return false
        if (intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0) return false
        val component = intent.component ?: return false
        if (component.packageName != context.packageName) return false
        if (component.className == MainActivity::class.java.name) return false
        return true
    }

    /** 目标 Activity 侧消费（用于未显式传 bounds 的 startActivity 跳转）。 */
    fun consumeForTarget(activity: Activity): CardSourceBounds? {
        if (!isValidTargetIntent(activity, activity.intent)) return null
        val record = synchronized(lock) {
            val current = lastRecord
            lastRecord = null
            current
        } ?: return null
        if (record.sourceActivityRef.get() === activity) {
            CardSnapshotStore.remove(record.bounds.snapshotKey)
            return null
        }
        if (SystemClock.uptimeMillis() - record.timestampMs > MAX_CLICK_AGE_MS) {
            CardSnapshotStore.remove(record.bounds.snapshotKey)
            return null
        }
        return record.bounds
    }

    /** 源页面侧消费（用于 [CardSourceBounds.startActivity] 在启动时即写入显式 bounds）。 */
    fun consumeForLaunch(context: Context, intent: Intent?): CardSourceBounds? {
        if (!isValidTargetIntent(context, intent)) return null
        val record = synchronized(lock) {
            val current = lastRecord
            lastRecord = null
            current
        } ?: return null
        if (SystemClock.uptimeMillis() - record.timestampMs > MAX_CLICK_AGE_MS) {
            CardSnapshotStore.remove(record.bounds.snapshotKey)
            return null
        }
        return record.bounds
    }

    private fun findBestComposeClickNode(
        node: SemanticsNode,
        x: Float,
        y: Float,
        screenW: Float,
        screenH: Float,
        best: Array<SemanticsNode?>
    ) {
        val config = node.config
        if (config.contains(SemanticsActions.OnClick) && !config.contains(SemanticsProperties.Disabled)) {
            val r = node.boundsInWindow
            val w = r.width
            val h = r.height
            if (w > 1f && h > 1f && x >= r.left && x < r.right && y >= r.top && y < r.bottom) {
                val isFullScreenContainer = w > screenW * 0.92f && h > screenH * 0.72f
                val cur = best[0]
                if (!isFullScreenContainer && (cur == null || w * h < cur.boundsInWindow.width * cur.boundsInWindow.height)) {
                    best[0] = node
                }
            }
        }
        for (child in node.children) {
            findBestComposeClickNode(child, x, y, screenW, screenH, best)
        }
    }

    private fun collectComposeViews(view: View, out: MutableList<View>) {
        if (view is ViewRootForTest) {
            out.add(view)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectComposeViews(view.getChildAt(i), out)
            }
        }
    }

    private fun findBestXmlClickView(
        root: View,
        x: Float,
        y: Float,
        screenW: Float,
        screenH: Float
    ): View? {
        val best = arrayOfNulls<View>(1)
        searchXmlClickView(root, x, y, screenW, screenH, best)
        return best[0]
    }

    private fun searchXmlClickView(
        view: View,
        x: Float,
        y: Float,
        screenW: Float,
        screenH: Float,
        best: Array<View?>
    ) {
        if (view.visibility != View.VISIBLE || !view.isShown) return
        if (view is ViewRootForTest) return
        if (view.isClickable && view.isEnabled) {
            val loc = IntArray(2)
            view.getLocationInWindow(loc)
            val left = loc[0].toFloat()
            val top = loc[1].toFloat()
            val w = view.width.toFloat()
            val h = view.height.toFloat()
            if (w > 1f && h > 1f && x >= left && x < left + w && y >= top && y < top + h) {
                val isFullScreenContainer = w > screenW * 0.92f && h > screenH * 0.72f
                val cur = best[0]
                if (!isFullScreenContainer && (cur == null || w * h < cur.width * cur.height)) {
                    best[0] = view
                }
            }
        }
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                searchXmlClickView(view.getChildAt(i), x, y, screenW, screenH, best)
            }
        }
    }

    private fun extractXmlCornerRadiusDp(view: View, density: Float): Float? {
        if (view is CardView) {
            return (view.radius / density).takeIf { it > 0f }
        }
        val bg = view.background
        if (bg is GradientDrawable) {
            runCatching {
                val r = bg.cornerRadius / density
                if (r > 0f) return r
            }
        }
        return null
    }

    private fun captureViewSnapshot(view: View): String? = runCatching {
        if (CardSourceBounds.isBlurHost(view)) return null
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0 || w > 2400 || h > 2400) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        CardSnapshotStore.put(bmp)
    }.getOrNull()

    private fun captureComposeSnapshot(host: View, rectInWindow: android.graphics.RectF): String? = runCatching {
        if (CardSourceBounds.isBlurHost(host)) return null
        val w = rectInWindow.width().roundToInt()
        val h = rectInWindow.height().roundToInt()
        if (w <= 0 || h <= 0 || w > 2400 || h > 2400) return null
        val loc = IntArray(2)
        host.getLocationInWindow(loc)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.translate(-(rectInWindow.left - loc[0]), -(rectInWindow.top - loc[1]))
        host.draw(canvas)
        CardSnapshotStore.put(bmp)
    }.getOrNull()
}
