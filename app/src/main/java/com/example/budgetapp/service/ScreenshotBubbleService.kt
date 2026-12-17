package com.example.budgetapp.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowMetrics
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.capture.ScreenshotBubbleSettings
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.ui.AiChatDialogActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.hypot

/**
 * 系统截屏监听与「AI识别」悬浮窗：
 * - 通过 MediaStore ContentObserver 发现用户刚刚拍下的系统截图（例如 DCIM/Screenshots、Pictures/Screenshots）；
 * - 在屏幕右下角弹出轻量的「✦ AI识别」胶囊悬浮窗，几秒后自动收起，也可右滑/下拉划走；
 * - 点击悬浮窗后把该截图作为 ACTION_SEND 发给 AiChatDialogActivity，以浮层弹窗形式进入 AI 识别记账流程，关闭后回到当前应用。
 *
 * 依赖两项权限：悬浮窗权限（SYSTEM_ALERT_WINDOW）与媒体读取权限（READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE），
 * 由设置页在开启开关时引导申请；缺少权限时本服务只保活、不弹窗、不崩溃。
 */
class ScreenshotBubbleService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handledLock = Any()

    /** 已处理过的 MediaStore 行 id -> 处理时间，防止同一次截屏被多次 onChange 重复弹窗。 */
    private val handledIds = HashMap<Long, Long>()

    private var observer: ContentObserver? = null
    private var bubbleView: View? = null
    private var bubbleWm: WindowManager? = null
    private var currentUri: Uri? = null
    private var serviceStartedAtMs = 0L

    private val dismissRunnable = Runnable { dismissBubble() }

    override fun onCreate() {
        super.onCreate()
        serviceStartedAtMs = System.currentTimeMillis()
        isRunning = true
        if (!startInForeground()) {
            isRunning = false
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ScreenshotBubbleSettings.isEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startInForeground()
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed in onStartCommand", t)
            stopSelf()
            return START_NOT_STICKY
        }
        registerScreenshotObserver()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInForeground(): Boolean {
        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to start screenshot bubble foreground service", t)
            false
        }
    }

    private fun registerScreenshotObserver() {
        unregisterScreenshotObserver()
        if (!ScreenshotBubbleSettings.hasMediaPermission(this)) {
            Log.w(TAG, "media read permission missing, screenshot observer not registered")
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
            contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                contentObserver,
            )
            observer = contentObserver
        } catch (t: Throwable) {
            Log.e(TAG, "register screenshot observer failed", t)
        }
    }

    private fun unregisterScreenshotObserver() {
        val old = observer ?: return
        observer = null
        try {
            contentResolver.unregisterContentObserver(old)
        } catch (_: Throwable) {
        }
    }

    private fun handleMediaChange(changedUri: Uri?) {
        if (!ScreenshotBubbleSettings.isEnabled(this)) return
        scope.launch {
            try {
                val candidate = resolveScreenshotCandidate(changedUri) ?: return@launch
                if (!markCandidateIfNew(candidate)) return@launch
                mainHandler.post { showBubble(candidate.uri) }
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

    private fun resolveScreenshotCandidate(changedUri: Uri?): ScreenshotCandidate? {
        val rowId = changedUri?.lastPathSegment?.toLongOrNull()
        if (rowId != null) {
            val rowUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, rowId)
            queryRow(rowUri)?.let { return it }
        }
        // onChange 没有携带具体行（某些 ROM 发的是集合 Uri），退化为查最新一条图片。
        val latestUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return queryRow(latestUri)
    }

    private fun queryRow(uri: Uri): ScreenshotCandidate? {
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            pathColumn,
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC"
        try {
            contentResolver.query(uri, projection, null, null, sortOrder)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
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
                // 只响应服务启动之后新产生的截图，避免服务重启时误弹旧图。
                if (timestampMs < serviceStartedAtMs - STARTUP_GRACE_MS) return null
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

    private fun showBubble(uri: Uri) {
        if (!ScreenshotBubbleSettings.isEnabled(this)) return
        if (!ScreenshotBubbleSettings.canDrawOverlays(this)) return
        mainHandler.post {
            dismissBubble()
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
                val themeCtx = ContextThemeWrapper(this, R.style.Theme_BudgetApp)
                val density = resources.displayMetrics.density
                fun dp(value: Int): Int = (value * density + 0.5f).toInt()

                val palette = MiuixViewStyler.resolvePalette(themeCtx)
                val primary = palette.primary
                val onPrimary = palette.onPrimary

                val pill = LinearLayout(themeCtx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(15), dp(10), dp(18), dp(10))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(24).toFloat()
                        setColor(primary)
                        setStroke(dp(1), ColorUtils.setAlphaComponent(onPrimary, 56))
                    }
                    elevation = dp(6).toFloat()
                    isClickable = true
                    isFocusable = false
                    contentDescription = "AI识别截图账单"
                }

                val star = TextView(themeCtx).apply {
                    text = "✦"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(onPrimary)
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                }
                val label = TextView(themeCtx).apply {
                    text = "AI识别"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(onPrimary)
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
                                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    dismissBubble()
                                    launchAiRecognition(targetUri)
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

    private fun launchAiRecognition(uri: Uri) {
        try {
            val intent = Intent(this, AiChatDialogActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            startActivity(intent)
        } catch (t: Throwable) {
            Log.e(TAG, "launch AI chat failed", t)
            Toast.makeText(applicationContext, "无法打开 AI 记账：${t.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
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

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "截图识别悬浮窗", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "监听系统截屏并在右下角显示 AI 识别入口时显示"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_record)
            .setContentTitle("布卡记账正在监听截屏")
            .setContentText("截屏后会在右下角显示「AI识别」悬浮窗")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent)
            .build()
    }

    override fun onDestroy() {
        unregisterScreenshotObserver()
        dismissBubble()
        scope.cancel()
        isRunning = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TallyScreenshotBubble"
        private const val CHANNEL_ID = "tally_screenshot_bubble"
        private const val NOTIFICATION_ID = 1002
        private const val STARTUP_GRACE_MS = 5_000L
        private const val DEDUP_WINDOW_MS = 60_000L
        private const val AUTO_DISMISS_MS = 10_000L

        @Volatile
        var isRunning: Boolean = false
            private set

        @JvmStatic
        fun startIfEnabled(context: Context) {
            if (!ScreenshotBubbleSettings.isEnabled(context) || !ScreenshotBubbleSettings.isReady(context)) return
            if (isRunning) return
            start(context)
        }

        /** 显式启动 / 刷新：即使服务已在运行也会重新走一遍 onStartCommand，用于权限刚授予后补注册监听。 */
        @JvmStatic
        fun start(context: Context) {
            if (!ScreenshotBubbleSettings.isEnabled(context)) return
            if (!ScreenshotBubbleSettings.isReady(context)) return
            try {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, ScreenshotBubbleService::class.java),
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to start screenshot bubble service", t)
            }
        }

        @JvmStatic
        fun stop(context: Context) {
            try {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, ScreenshotBubbleService::class.java)
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to stop screenshot bubble service", t)
            }
        }
    }
}