package com.example.budgetapp.capture

import android.app.NotificationManager
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowMetrics
import android.widget.LinearLayout
import android.widget.TextView
import com.example.budgetapp.R
import com.example.budgetapp.automation.AutoAccountingEngine
import com.example.budgetapp.miuix.MiuixOs4GlassDrawable
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.hypot

/**
 * 系统截屏 AI 记账入口（一木记账式「先出小按钮、点击再识别」）：
 * - 通过 MediaStore ContentObserver 发现新系统截图（进程内监听，无前台服务、无常驻通知）；
 * - 截屏后在屏幕右下角弹出 OS4 柔光玻璃的「✦ AI 记账」小胶囊，10 秒不点自动收起，拖动可划走；
 * - 点击胶囊后才把该截图交给统一 AutoAccountingEngine（AI 视觉 → OCR/文本模型 → 离线解析），
 *   识别完成后弹出确认窗由用户确认是否入账，不自动入账；
 * - 依赖读取截图权限与悬浮窗权限（SYSTEM_ALERT_WINDOW），缺权限时不弹按钮。
 *
 * 观察者挂在应用进程内，由保活服务 / 无障碍服务 / 回到应用前台时随进程共同存活。
 */
object ScreenshotBubbleWatcher {
    private const val TAG = "TallyScreenshotAuto"
    private const val LEGACY_CHANNEL_ID = "tally_screenshot_bubble"
    private const val LEGACY_NOTIFICATION_ID = 1002
    private const val STARTUP_GRACE_MS = 5_000L
    private const val DEDUP_WINDOW_MS = 60_000L
    private const val AUTO_DISMISS_MS = 10_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handledLock = Any()
    private val handledIds = HashMap<Long, Long>()

    private var appContext: Context? = null
    private var observer: ContentObserver? = null
    private var watchingStartedAtMs = 0L

    private var bubbleView: View? = null
    private var bubbleWm: WindowManager? = null
    private var currentUri: Uri? = null

    private val dismissRunnable = Runnable { dismissBubble() }

    /** 清理旧版前台服务遗留的通知与通知渠道。 */
    @JvmStatic
    fun cleanupLegacyNotification(context: Context) {
        try {
            manager(context).cancel(LEGACY_NOTIFICATION_ID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager(context).deleteNotificationChannel(LEGACY_CHANNEL_ID)
            }
        } catch (_: Throwable) {
        }
    }

    private fun manager(context: Context): NotificationManager =
        context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @JvmStatic
    fun sync(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (ScreenshotBubbleSettings.isEnabled(app) && ScreenshotBubbleSettings.isReady(app)) {
                startInternal(app)
            } else {
                stopInternal()
            }
        } else {
            mainHandler.post { sync(app) }
        }
    }

    @JvmStatic
    fun startIfEnabled(context: Context) {
        val app = context.applicationContext
        mainHandler.post {
            if (ScreenshotBubbleSettings.isEnabled(app) && ScreenshotBubbleSettings.isReady(app)) {
                startInternal(app)
            }
        }
    }

    @JvmStatic
    fun start(context: Context) {
        val app = context.applicationContext
        mainHandler.post {
            stopInternal()
            if (ScreenshotBubbleSettings.isEnabled(app) && ScreenshotBubbleSettings.isReady(app)) {
                startInternal(app)
            }
        }
    }

    @JvmStatic
    fun stop(context: Context) {
        mainHandler.post { stopInternal() }
    }

    private fun startInternal(app: Context) {
        appContext = app
        if (observer != null) return
        if (!ScreenshotBubbleSettings.hasMediaPermission(app)) {
            Log.w(TAG, "media read permission missing, screenshot observer not registered")
            return
        }
        if (!ScreenshotBubbleSettings.canDrawOverlays(app)) {
            Log.w(TAG, "overlay permission missing, screenshot bubble cannot be shown")
            return
        }
        val contentObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                handleMediaChange(uri)
            }

            override fun onChange(selfChange: Boolean) {
                handleMediaChange(null)
            }
        }
        try {
            app.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                contentObserver,
            )
            observer = contentObserver
            watchingStartedAtMs = System.currentTimeMillis()
            Log.i(TAG, "screenshot observer registered, bubble will appear on new screenshots")
        } catch (t: Throwable) {
            Log.e(TAG, "register screenshot observer failed", t)
        }
    }

    private fun stopInternal() {
        val old = observer
        observer = null
        if (old != null) {
            try {
                appContext?.contentResolver?.unregisterContentObserver(old)
            } catch (_: Throwable) {
            }
        }
        watchingStartedAtMs = 0L
        dismissBubble()
        synchronized(handledLock) { handledIds.clear() }
    }

    private fun handleMediaChange(changedUri: Uri?) {
        val app = appContext ?: return
        if (observer == null) return
        if (!ScreenshotBubbleSettings.isEnabled(app)) return
        if (!ScreenshotBubbleSettings.canDrawOverlays(app)) return
        scope.launch {
            try {
                val candidate = resolveScreenshotCandidate(app, changedUri) ?: return@launch
                if (!markCandidateIfNew(candidate)) return@launch
                showBubble(app, candidate.uri)
            } catch (t: Throwable) {
                Log.w(TAG, "resolve screenshot candidate failed", t)
            }
        }
    }

    private data class ScreenshotCandidate(
        val id: Long,
        val uri: Uri,
        val displayName: String,
        val bucketPath: String,
        val timestampMs: Long,
    )

    private fun resolveScreenshotCandidate(app: Context, changedUri: Uri?): ScreenshotCandidate? {
        val rowId = changedUri?.lastPathSegment?.toLongOrNull()
        if (rowId != null) {
            val rowUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, rowId)
            queryRow(app, rowUri)?.let { return it }
        }
        return queryRow(app, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
    }

    private fun queryRow(app: Context, uri: Uri): ScreenshotCandidate? {
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.DATA
        }
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED,
                pathColumn,
                MediaStore.Images.Media.IS_PENDING,
            )
        } else {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_MODIFIED,
                pathColumn,
            )
        }
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC"
        try {
            app.contentResolver.query(uri, projection, null, null, sortOrder)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                // 跳过 MIUI 等系统截图写入中的 pending 行，等待写入完成后的下一次 onChange
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cursor.getInt(5) != 0) {
                    return null
                }
                val id = cursor.getLong(0)
                val displayName = cursor.getString(1).orEmpty()
                val addedMs = cursor.getLong(2) * 1000L
                val modifiedMs = cursor.getLong(3) * 1000L
                val rawPath = cursor.getString(4).orEmpty()
                val bucketPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    rawPath
                } else {
                    File(rawPath).parent.orEmpty()
                }
                val timestampMs = maxOf(addedMs, modifiedMs)
                // 只响应监听开始之后新产生的截图，避免重新注册观察者时误识别旧图。
                if (watchingStartedAtMs <= 0L || timestampMs < watchingStartedAtMs - STARTUP_GRACE_MS) return null
                if (!looksLikeScreenshot(displayName, bucketPath)) return null
                val itemUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                return ScreenshotCandidate(id, itemUri, displayName, bucketPath, timestampMs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "query media row failed: $uri", t)
        }
        return null
    }

    private fun looksLikeScreenshot(displayName: String, bucketPath: String): Boolean {
        val name = displayName.lowercase(Locale.ROOT)
        val path = bucketPath.lowercase(Locale.ROOT)
        if (path.contains("screenshot") || path.contains("截屏") || path.contains("屏幕截图") || path.contains("截图")) {
            return true
        }
        return name.startsWith("screenshot") ||
            name.startsWith("screen_shot") ||
            name.startsWith("screen-shot") ||
            name.startsWith("截屏") ||
            name.startsWith("屏幕截图") ||
            name.contains("screenshot") ||
            name.contains("screen_shot") ||
            name.contains("截屏") ||
            name.contains("屏幕截图")
    }

    private fun markCandidateIfNew(candidate: ScreenshotCandidate): Boolean {
        val now = System.currentTimeMillis()
        synchronized(handledLock) {
            handledIds.entries.removeAll { now - it.value > DEDUP_WINDOW_MS }
            val last = handledIds[candidate.id]
            if (last != null && now - last < DEDUP_WINDOW_MS) return false
            if (currentUri == candidate.uri) return false
            handledIds[candidate.id] = now
        }
        return true
    }

    /** 在主线程弹出 OS4 柔光玻璃「✦ AI 记账」小胶囊，等待用户点击。 */
    private fun showBubble(app: Context, uri: Uri) {
        mainHandler.post {
            if (!ScreenshotBubbleSettings.isEnabled(app)) return@post
            if (!ScreenshotBubbleSettings.canDrawOverlays(app)) return@post
            dismissBubble()
            try {
                val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
                val themeCtx = ContextThemeWrapper(app, R.style.Theme_BudgetApp)
                val density = app.resources.displayMetrics.density
                fun dp(value: Int): Int = (value * density + 0.5f).toInt()

                val palette = MiuixViewStyler.resolvePalette(themeCtx)
                val primary = palette.primary
                val onSurface = palette.onSurface

                val pill = LinearLayout(themeCtx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(15), dp(10), dp(18), dp(10))
                    // OS4 柔光玻璃质感：半透明主题玻璃底 + 渐变高光描边 + 柔光高光，不加窗口级模糊。
                    val isCoui = ThemeConfig.isCouiMode(themeCtx)
                    background = MiuixOs4GlassDrawable.create(
                        themeCtx,
                        palette,
                        dp(24).toFloat(),
                        palette.cardSurface,
                        if (palette.isDark) 206 else if (isCoui) 232 else 222,
                        primary,
                    )
                    elevation = dp(if (isCoui) 6 else 10).toFloat()
                    if (isCoui && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val shadowColor = Color.argb(if (palette.isDark) 120 else 36, 0, 0, 0)
                        outlineAmbientShadowColor = shadowColor
                        outlineSpotShadowColor = shadowColor
                    }
                    isClickable = true
                    isFocusable = false
                    contentDescription = "AI 记账截图识别"
                }

                val star = TextView(themeCtx).apply {
                    text = "✦"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(primary)
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                }
                val label = TextView(themeCtx).apply {
                    text = "AI 记账"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(onSurface)
                    includeFontPadding = false
                    setPadding(dp(6), 0, 0, 0)
                }
                pill.addView(star)
                pill.addView(label)

                val targetUri = uri
                val touchSlop = ViewConfiguration.get(themeCtx).scaledTouchSlop
                val dismissDistance = dp(32).toFloat()
                var downX = 0f
                var downY = 0f
                var dragged = false
                pill.setOnTouchListener(object : View.OnTouchListener {
                    override fun onTouch(v: View, event: MotionEvent): Boolean {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                downX = event.rawX
                                downY = event.rawY
                                dragged = false
                                v.animate().cancel()
                            }

                            MotionEvent.ACTION_MOVE -> {
                                val dx = event.rawX - downX
                                val dy = event.rawY - downY
                                if (!dragged && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                                    dragged = true
                                }
                                if (dragged) {
                                    v.alpha = (1f - (hypot(dx.toDouble(), dy.toDouble()) / dp(160)).toFloat()).coerceIn(0.2f, 1f)
                                }
                            }

                            MotionEvent.ACTION_UP -> {
                                val dx = event.rawX - downX
                                val dy = event.rawY - downY
                                if (dragged) {
                                    if (hypot(dx.toDouble(), dy.toDouble()) >= dismissDistance) {
                                        dismissBubble()
                                    } else {
                                        v.animate().alpha(1f).setDuration(120L).start()
                                    }
                                } else {
                                    HapticUtils.tap(v, HapticUtils.Scope.BUTTON_ACTION)
                                    dismissBubble()
                                    recognizeScreenshot(app, targetUri)
                                }
                            }

                            MotionEvent.ACTION_CANCEL -> {
                                v.animate().alpha(1f).setDuration(120L).start()
                            }
                        }
                        return true
                    }
                })

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_PHONE
                    },
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.END
                    x = dp(16)
                    y = dp(96) + readBottomInset(wm)
                }

                pill.alpha = 0f
                pill.translationY = dp(16).toFloat()
                wm.addView(pill, params)
                bubbleWm = wm
                bubbleView = pill
                currentUri = uri
                pill.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .start()

                mainHandler.removeCallbacks(dismissRunnable)
                mainHandler.postDelayed(dismissRunnable, AUTO_DISMISS_MS)
            } catch (t: Throwable) {
                Log.e(TAG, "show AI bubble failed", t)
            }
        }
    }

    private fun dismissBubble() {
        mainHandler.removeCallbacks(dismissRunnable)
        val view = bubbleView
        val wm = bubbleWm
        bubbleView = null
        bubbleWm = null
        currentUri = null
        if (view != null && wm != null) {
            try {
                wm.removeView(view)
            } catch (_: Throwable) {
            }
        }
    }

    /** 用户点击「AI 记账」后才读取截图字节并提交统一自动记账引擎。 */
    private fun recognizeScreenshot(app: Context, uri: Uri) {
        scope.launch {
            try {
                val bytes = app.contentResolver.openInputStream(uri)?.use { input ->
                    val maxBytes = 10 * 1024 * 1024
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) return@launch
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                if (bytes == null || bytes.isEmpty()) return@launch
                val mime = app.contentResolver.getType(uri) ?: "image/jpeg"
                val req = AutoAccountingEngine.Request()
                req.sourceKind = AutoAccountingEngine.SOURCE_SCREENSHOT
                req.sourceName = "系统截图"
                req.packageName = "screenshot"
                req.appName = "系统截图"
                req.imageBytes = bytes
                req.imageMime = mime
                req.photoPath = uri.toString()
                req.realtime = true
                req.receivedAt = System.currentTimeMillis()
                AutoAccountingEngine.processAsync(app, req, AutoAccountingEngine.Callback { results ->
                    val confirmItem = results?.firstOrNull { it != null && it.confirmItem != null }?.confirmItem
                    if (confirmItem != null) {
                        mainHandler.post {
                            // openConfirmPopup 内部加锁判重并在弹窗活动时安全入队，不再静默丢弃。
                            com.google.android.accessibility.selecttospeak.SelectToSpeakService
                                .openConfirmPopup(app, confirmItem)
                        }
                    }
                })
            } catch (t: Throwable) {
                Log.w(TAG, "auto ingest screenshot failed", t)
            }
        }
    }

    private fun readBottomInset(wm: WindowManager): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                val metrics: WindowMetrics = wm.currentWindowMetrics
                metrics.windowInsets.getInsets(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()
                ).bottom
            } catch (_: Throwable) {
                0
            }
        }
        return 0
    }
}