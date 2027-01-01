package com.example.budgetapp.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.keepalive.AccessibilityStatusHelper
import com.example.budgetapp.keepalive.KeepAliveSettings
import com.example.budgetapp.miuix.MiuixRecordEditorActivity
import com.example.budgetapp.util.AppIconManager
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

/**
 * 后台保活前台服务：用户离开应用后展示常驻通知，显示今日支出与收入，
 * 降低被系统清理的概率。不读取屏幕或通知内容；关闭总开关后立即停止。
 *
 * 通知使用系统原生样式（标题 + 副标题 + 展开后的「记一笔」操作），
 * 不再使用 DecoratedCustomViewStyle 自定义双栏布局，折叠态高度与普通通知一致。
 */
class KeepAliveService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var todayExpense = 0.0
    private var todayIncome = 0.0
    private var observedDayKey = -1
    private var expenseLive: LiveData<Double?>? = null
    private var incomeLive: LiveData<Double?>? = null
    private var timeReceiverRegistered = false
    private var channelReady = false
    private var currentNotificationId = NOTIFICATION_ID
    private var quietNotification = false
    private var isForegroundStarted = false
    private var lastRenderedSignature: String? = null
    private var cachedA11yStatus = AccessibilityStatusHelper.Status.RUNNING
    private var lastObservedA11yStatus: AccessibilityStatusHelper.Status? = null
    private var lastDisconnectAlertElapsedMs = 0L
    private var lastA11yCheckElapsedMs = 0L

    private val expenseObserver = Observer<Double?> { value ->
        todayExpense = value ?: 0.0
        scheduleNotificationUpdate()
    }

    private val incomeObserver = Observer<Double?> { value ->
        todayIncome = value ?: 0.0
        scheduleNotificationUpdate()
    }

    private val notificationUpdateRunnable = Runnable {
        try {
            val signature = computeRenderSignature(quietNotification)
            if (signature == lastRenderedSignature) {
                return@Runnable
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(currentNotificationId, buildNotification(quietNotification))
            lastRenderedSignature = signature
        } catch (t: Throwable) {
            Log.w(TAG, "update notification failed", t)
        }
    }

    private val periodicStatusCheckRunnable: Runnable = Runnable {
        if (!running) return@Runnable
        try {
            val previous = cachedA11yStatus
            val current = queryA11yStatus(forceRefresh = true)
            syncA11yDisconnectAlert(previous, current)
            if (current != previous) {
                scheduleNotificationUpdate()
            }
        } catch (_: Throwable) {
        }
        mainHandler.postDelayed(periodicStatusCheckRunnable, PERIODIC_STATUS_CHECK_MS)
    }

    private val midnightRunnable = Runnable {
        refreshForCurrentDay()
        scheduleMidnightRefresh()
    }

    private val timeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_SCREEN_ON -> refreshForCurrentDay()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        instance = this
        try {
            startInForeground(force = true)
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed", t)
            running = false
            instance = null
            stopSelf()
            return
        }
        try {
            refreshForCurrentDay()
        } catch (t: Throwable) {
            Log.w(TAG, "observe today summary failed", t)
        }
        scheduleMidnightRefresh()
        registerTimeChangeReceiver()
        try {
            // 保活进程活着时顺带刷新截图监听观察者（无通知，不再单独起前台服务）。
            com.example.budgetapp.capture.ScreenshotBubbleWatcher.sync(this)
        } catch (_: Throwable) {
        }
        mainHandler.postDelayed(periodicStatusCheckRunnable, PERIODIC_STATUS_CHECK_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 无论开关状态如何，由 startForegroundService() 触发后都必须先完成 startForeground()，
        // 否则系统会在超时后抛出 ForegroundServiceDidNotStartInTimeException。
        try {
            // 首次（或外部截图服务显式拉起时）强制确保前台状态；普通重复启动不再反复 startForeground 重建通知。
            startInForeground(force = !isForegroundStarted || intent?.action == ACTION_TRIGGER_SCREENSHOT)
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed in onStartCommand", t)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!KeepAliveSettings.isEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_TRIGGER_SCREENSHOT) {
            triggerScreenshotRecognition()
            return START_STICKY
        }
        try {
            refreshForCurrentDay()
        } catch (t: Throwable) {
            Log.w(TAG, "observe today summary failed in onStartCommand", t)
        }
        return START_STICKY
    }

    /**
     * 收起系统通知栏/对话框后触发截屏识别。
     * ACTION_CLOSE_SYSTEM_DIALOGS 在 Android 12+ 需要系统级权限 BROADCAST_CLOSE_SYSTEM_DIALOGS，
     * 普通应用发送会被拒绝；此处仅尽力尝试，结果由 try/catch 兜底，不影响后续识别流程。
     */
    @SuppressLint("MissingPermission")
    private fun triggerScreenshotRecognition() {
        try {
            @Suppress("DEPRECATION")
            sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        } catch (_: Throwable) {
        }
        val triggered = try {
            com.google.android.accessibility.selecttospeak.SelectToSpeakService.requestManualScreenshotScan()
        } catch (t: Throwable) {
            Log.w(TAG, "requestManualScreenshotScan failed", t)
            false
        }
        if (!triggered) {
            mainHandler.postDelayed({
                try {
                    val intent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                } catch (t: Throwable) {
                    Log.w(TAG, "open accessibility settings failed", t)
                }
            }, 250L)
        }
    }

    private fun startInForeground(force: Boolean) {
        val targetQuiet = shouldUseQuietNotification()
        val modeChanged = targetQuiet != quietNotification
        if (!force && isForegroundStarted && !modeChanged) {
            // 已处于前台且通知模式未变：仅走合并防抖后的 NotificationManager.notify 刷新
            scheduleNotificationUpdate()
            return
        }
        quietNotification = targetQuiet
        val notificationId = if (quietNotification) NOTIFICATION_ID_QUIET else NOTIFICATION_ID
        currentNotificationId = notificationId
        try {
            ensureChannel()
            // 普通通知与前台静默通知使用不同 ID，切换样式时清掉另一条，避免残留在通知栏。
            val staleId = if (quietNotification) NOTIFICATION_ID else NOTIFICATION_ID_QUIET
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(staleId)
            startForegroundCompat(notificationId, buildNotification(quietNotification))
            isForegroundStarted = true
            lastRenderedSignature = computeRenderSignature(quietNotification)
        } catch (t: Throwable) {
            // 通知构建在个别机型/ROM 上可能失败；退回到极简通知再试一次，
            // 保证 startForeground() 在系统时限内成功调用。
            Log.e(TAG, "startForeground with standard notification failed, retry minimal", t)
            try {
                ensureChannel()
            } catch (_: Throwable) {
            }
            startForegroundCompat(notificationId, buildMinimalNotification(quietNotification))
            isForegroundStarted = true
            lastRenderedSignature = null
        }
    }

    private fun queryA11yStatus(forceRefresh: Boolean = false): AccessibilityStatusHelper.Status {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && lastA11yCheckElapsedMs > 0L && now - lastA11yCheckElapsedMs < A11Y_STATUS_CACHE_MS) {
            return cachedA11yStatus
        }
        lastA11yCheckElapsedMs = now
        cachedA11yStatus = try {
            AccessibilityStatusHelper.getStatus(this)
        } catch (_: Throwable) {
            AccessibilityStatusHelper.Status.RUNNING
        }
        if (lastObservedA11yStatus == null) {
            lastObservedA11yStatus = cachedA11yStatus
        }
        return cachedA11yStatus
    }

    /**
     * 仅在无障碍状态从「运行中 → 掉线」跳变时发送一次高可见告警通知（带冷却），
     * 恢复运行后立即撤回，避免持续打扰用户。
     */
    private fun syncA11yDisconnectAlert(
        previous: AccessibilityStatusHelper.Status,
        current: AccessibilityStatusHelper.Status,
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (current == AccessibilityStatusHelper.Status.RUNNING) {
            try {
                manager.cancel(ALERT_NOTIFICATION_ID)
            } catch (_: Throwable) {
            }
            lastObservedA11yStatus = current
            return
        }
        val wasRunning = previous == AccessibilityStatusHelper.Status.RUNNING ||
            lastObservedA11yStatus == AccessibilityStatusHelper.Status.RUNNING
        lastObservedA11yStatus = current
        if (!wasRunning) return

        val now = android.os.SystemClock.elapsedRealtime()
        if (lastDisconnectAlertElapsedMs > 0L && now - lastDisconnectAlertElapsedMs < ALERT_COOLDOWN_MS) {
            return
        }
        lastDisconnectAlertElapsedMs = now
        try {
            ensureChannel()
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openSettingsPi = PendingIntent.getActivity(
                this,
                REQUEST_CODE_ALERT_OPEN,
                Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                flags,
            )
            val openAppDetailsPi = PendingIntent.getActivity(
                this,
                REQUEST_CODE_ALERT_DETAILS,
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.parse("package:$packageName")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                flags,
            )
            val title = if (current == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND) {
                "无障碍服务已断开"
            } else {
                "无障碍开关已关闭"
            }
            val body = if (current == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND) {
                "服务进程可能被系统回收，点击重新开启或解除后台限制以恢复自动记账"
            } else {
                "点击前往系统无障碍设置重新开启自动记账"
            }
            val alert = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(openSettingsPi)
                .addAction(0, "去开启", openSettingsPi)
                .addAction(0, "排查限制", openAppDetailsPi)
                .build()
            manager.notify(ALERT_NOTIFICATION_ID, alert)
        } catch (t: Throwable) {
            Log.w(TAG, "post disconnect alert failed", t)
        }
    }

    private fun computeRenderSignature(quiet: Boolean): String {
        val a11yStatus = queryA11yStatus()
        val symbol = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getString("default_currency_symbol", "¥") ?: "¥"
        val showExpense = KeepAliveSettings.isNotificationShowExpense(this)
        val showIncome = KeepAliveSettings.isNotificationShowIncome(this)
        val leftAction = KeepAliveSettings.getNotificationLeftAction(this)
        val rightAction = KeepAliveSettings.getNotificationRightAction(this)
        val accentColor = try {
            com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(this).primary
        } catch (_: Throwable) {
            0
        }
        return listOf(
            quiet, AppIconManager.getCurrentIcon(this).key, a11yStatus.name, symbol, todayExpense, todayIncome,
            showExpense, showIncome, leftAction, rightAction, accentColor,
            KeepAliveSettings.isEnabled(this)
        ).joinToString("|")
    }

    private fun shouldUseQuietNotification(): Boolean =
        uiForeground && KeepAliveSettings.isHideNotificationInForegroundEnabled(this)

    /** 应用前后台状态或「前台隐藏通知」开关变化后，仅切换通知样式，不停止服务。 */
    private fun applyUiState() {
        if (!running) return
        mainHandler.post {
            if (!running) return@post
            try {
                startInForeground(force = false)
            } catch (t: Throwable) {
                Log.w(TAG, "applyUiState failed", t)
            }
        }
    }

    private fun startForegroundCompat(notificationId: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun ensureChannel() {
        if (channelReady) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID, "后台保活", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示今日支出与收入，并保持自动记账与提醒可用"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
            val quietChannel = NotificationChannel(
                CHANNEL_ID_QUIET, "后台保活（应用内隐藏）", NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "使用应用时以最低优先级显示保活通知，不占用状态栏"
                setShowBadge(false)
            }
            manager.createNotificationChannel(quietChannel)
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID, "无障碍断开提醒", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "当无障碍自动记账服务意外断开或被关闭时提醒一次"
                setShowBadge(true)
            }
            manager.createNotificationChannel(alertChannel)
        }
        channelReady = true
    }

    private fun buildMinimalNotification(quiet: Boolean): Notification {
        val channelId = if (quiet) CHANNEL_ID_QUIET else CHANNEL_ID
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_booka)
            .setContentTitle("后台保活运行中")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (quiet) NotificationCompat.PRIORITY_MIN else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        AppIconManager.getNotificationLargeIcon(this)?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    /** 按当前日期重新绑定今日收支查询；跨天后重新绑定以刷新日期区间。 */
    private fun refreshForCurrentDay() {
        val now = Calendar.getInstance()
        val dayKey = now.get(Calendar.YEAR) * 10000 +
            (now.get(Calendar.MONTH) + 1) * 100 +
            now.get(Calendar.DAY_OF_MONTH)
        if (dayKey == observedDayKey && expenseLive != null && incomeLive != null) return

        val dao = AppDatabase.getDatabase(applicationContext).transactionDao()
        val dayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayEnd = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        expenseLive?.removeObserver(expenseObserver)
        incomeLive?.removeObserver(incomeObserver)

        val newExpenseLive = dao.getTotalAmountByTypeLive(dayStart, dayEnd, 0)
        val newIncomeLive = dao.getTotalAmountByTypeLive(dayStart, dayEnd, 1)
        expenseLive = newExpenseLive
        incomeLive = newIncomeLive
        observedDayKey = dayKey
        newExpenseLive.observeForever(expenseObserver)
        newIncomeLive.observeForever(incomeObserver)
    }

    private fun scheduleNotificationUpdate() {
        mainHandler.removeCallbacks(notificationUpdateRunnable)
        mainHandler.postDelayed(notificationUpdateRunnable, 300L)
    }

    private fun scheduleMidnightRefresh() {
        mainHandler.removeCallbacks(midnightRunnable)
        val now = Calendar.getInstance()
        val nextMidnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, 1)
        }
        val delay = (nextMidnight.timeInMillis - now.timeInMillis).coerceAtLeast(1000L)
        mainHandler.postDelayed(midnightRunnable, delay)
    }

    private fun registerTimeChangeReceiver() {
        if (timeReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(timeChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(timeChangeReceiver, filter)
            }
            timeReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "register time change receiver failed", t)
        }
    }

    private fun buildNotification(quiet: Boolean): Notification {
        ensureChannel()
        val channelId = if (quiet) CHANNEL_ID_QUIET else CHANNEL_ID
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val a11yStatus = queryA11yStatus()
        val a11yRunning = a11yStatus == AccessibilityStatusHelper.Status.RUNNING
        if (!a11yRunning) {
            val reason = if (a11yStatus == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND) {
                "无障碍服务未绑定（可能被系统回收）"
            } else {
                "无障碍开关已关闭"
            }
            com.example.budgetapp.keepalive.AccessibilityExitTracker.recordDisconnected(this, reason)
        } else {
            com.example.budgetapp.keepalive.AccessibilityExitTracker.recordRestored(this, "无障碍运行中")
        }
        val contentIntent = if (!a11yRunning) {
            val settingsIntent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            PendingIntent.getActivity(this, 0, settingsIntent, flags)
        } else {
            PendingIntent.getActivity(this, 0, AppIconManager.createLaunchIntent(this), flags)
        }
        val accentColor = try {
            com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(this).primary
        } catch (_: Throwable) {
            0
        }
        // 掉线时退回系统原生通知样式，避免自定义 RemoteViews 收支数字遮住告警标题。
        if (!a11yRunning) {
            val title = if (a11yStatus == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND) {
                "无障碍已断开，点此恢复"
            } else {
                "无障碍开关已关闭，点此开启"
            }
            val subtitle = if (a11yStatus == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND) {
                "服务进程可能被系统回收，点击重新开关或排查后台限制"
            } else {
                "点击前往系统无障碍设置恢复自动记账"
            }
            val alertBuilder = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_stat_booka)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(if (quiet) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(contentIntent)
                .addAction(0, "去开启", contentIntent)
            AppIconManager.getNotificationLargeIcon(this)?.let { alertBuilder.setLargeIcon(it) }
            if (accentColor != 0) alertBuilder.setColor(accentColor)
            return alertBuilder.build()
        }
        // 展开通知后的「记一笔」快捷操作，直接进入记账编辑页（与悬浮交易窗/小组件同一入口）。
        val quickAddIntent = Intent(this, MiuixRecordEditorActivity::class.java).apply {
            putExtra(MiuixRecordEditorActivity.EXTRA_TX_ID, -1)
            putExtra(MiuixRecordEditorActivity.EXTRA_EPOCH_DAY, LocalDate.now().toEpochDay())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val quickAddPendingIntent = PendingIntent.getActivity(
            this, REQUEST_CODE_QUICK_ADD, quickAddIntent, flags,
        )
        val symbol = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getString("default_currency_symbol", "¥")
            ?.takeIf { it.isNotBlank() } ?: "¥"
        // 自定义布局：左侧竖排「支出 / 收入」（可分别开关），右侧两个可自定义快捷图标按钮。
        val showExpense = KeepAliveSettings.isNotificationShowExpense(this)
        val showIncome = KeepAliveSettings.isNotificationShowIncome(this)
        val leftAction = KeepAliveSettings.getNotificationLeftAction(this)
        val rightAction = KeepAliveSettings.getNotificationRightAction(this)
        val expenseText = formatAmount(symbol, todayExpense)
        val incomeText = formatAmount(symbol, todayIncome)
        val customViews = android.widget.RemoteViews(packageName, R.layout.notification_keep_alive).apply {
            setViewVisibility(R.id.row_keep_alive_expense, if (showExpense) android.view.View.VISIBLE else android.view.View.GONE)
            setViewVisibility(R.id.row_keep_alive_income, if (showIncome) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.tv_keep_alive_expense_value, expenseText)
            setTextViewText(R.id.tv_keep_alive_income_value, incomeText)
            bindActionButton(this, R.id.btn_keep_alive_left, leftAction, quickAddPendingIntent, REQUEST_CODE_LEFT_ACTION, flags)
            bindActionButton(this, R.id.btn_keep_alive_right, rightAction, quickAddPendingIntent, REQUEST_CODE_RIGHT_ACTION, flags)
        }
        val titleText = when {
            showExpense -> "今日支出 $expenseText"
            showIncome -> "今日收入 $incomeText"
            else -> "后台保活运行中"
        }
        val subtitleText = when {
            showExpense && showIncome -> "今日收入 $incomeText"
            else -> ""
        }
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_booka)
            .setContentTitle(titleText)
            .setContentText(subtitleText)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(customViews)
            .setCustomBigContentView(customViews)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (quiet) NotificationCompat.PRIORITY_MIN else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
        AppIconManager.getNotificationLargeIcon(this)?.let { builder.setLargeIcon(it) }
        if (accentColor != 0) builder.setColor(accentColor)
        return builder.build()
    }

    private fun bindActionButton(
        views: android.widget.RemoteViews,
        viewId: Int,
        action: String,
        quickAddPendingIntent: PendingIntent,
        requestCode: Int,
        flags: Int,
    ) {
        when (action) {
            KeepAliveSettings.ACTION_SCREENSHOT -> {
                views.setViewVisibility(viewId, android.view.View.VISIBLE)
                views.setImageViewResource(viewId, R.drawable.ic_notif_scan)
                val intent = Intent(this, KeepAliveService::class.java).apply {
                    this.action = ACTION_TRIGGER_SCREENSHOT
                }
                val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PendingIntent.getForegroundService(this, requestCode, intent, flags)
                } else {
                    PendingIntent.getService(this, requestCode, intent, flags)
                }
                views.setOnClickPendingIntent(viewId, pi)
            }
            KeepAliveSettings.ACTION_QUICK_ADD -> {
                views.setViewVisibility(viewId, android.view.View.VISIBLE)
                views.setImageViewResource(viewId, R.drawable.ic_add)
                views.setOnClickPendingIntent(viewId, quickAddPendingIntent)
            }
            KeepAliveSettings.ACTION_ACCESSIBILITY -> {
                views.setViewVisibility(viewId, android.view.View.VISIBLE)
                views.setImageViewResource(viewId, R.drawable.ic_notif_accessibility)
                val intent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val pi = PendingIntent.getActivity(this, requestCode, intent, flags)
                views.setOnClickPendingIntent(viewId, pi)
            }
            else -> {
                views.setViewVisibility(viewId, android.view.View.GONE)
            }
        }
    }

    private fun formatAmount(symbol: String, amount: Double): String =
        String.format(Locale.getDefault(), "%s%.2f", symbol, amount)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 服务作为 START_STICKY 的前台服务继续运行，无需在任务移除时再次
        // startForegroundService()，避免二次排队启动在新的系统计时器内来不及 startForeground()。
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "foreground service timed out, stopSelf: startId=$startId type=$fgsType")
        try {
            stopSelf()
        } catch (_: Throwable) {
        }
        super.onTimeout(startId, fgsType)
    }

    override fun onDestroy() {
        running = false
        isForegroundStarted = false
        lastRenderedSignature = null
        if (instance === this) instance = null
        mainHandler.removeCallbacksAndMessages(null)
        expenseLive?.removeObserver(expenseObserver)
        incomeLive?.removeObserver(incomeObserver)
        expenseLive = null
        incomeLive = null
        observedDayKey = -1
        if (timeReceiverRegistered) {
            try {
                unregisterReceiver(timeChangeReceiver)
            } catch (t: Throwable) {
                Log.w(TAG, "unregister time change receiver failed", t)
            }
            timeReceiverRegistered = false
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TallyKeepAlive"
        private const val CHANNEL_ID = "tally_keep_alive"
        private const val CHANNEL_ID_QUIET = "tally_keep_alive_quiet"
        private const val ALERT_CHANNEL_ID = "tally_a11y_alert"
        private const val NOTIFICATION_ID = 9999
        private const val NOTIFICATION_ID_QUIET = 9998
        private const val ALERT_NOTIFICATION_ID = 9997
        private const val REQUEST_CODE_QUICK_ADD = 1001
        private const val REQUEST_CODE_LEFT_ACTION = 1002
        private const val REQUEST_CODE_RIGHT_ACTION = 1003
        private const val REQUEST_CODE_ALERT_OPEN = 1004
        private const val REQUEST_CODE_ALERT_DETAILS = 1005
        const val ACTION_TRIGGER_SCREENSHOT = "com.example.budgetapp.action.TRIGGER_SCREENSHOT"
        private const val A11Y_STATUS_CACHE_MS = 2500L
        private const val PERIODIC_STATUS_CHECK_MS = 30_000L
        private const val ALERT_COOLDOWN_MS = 10 * 60_000L

        @Volatile
        private var running = false

        @Volatile
        private var instance: KeepAliveService? = null

        @Volatile
        private var uiForeground = false

        /**
         * 应用进入/离开前台时只切换通知样式，不停止服务。
         * 一旦保活开启就让前台服务常驻，避免在 onActivityStopped 里从后台
         * startForegroundService()：HyperOS 等 ROM 会冻结即将进入后台的进程，
         * 服务来不及 startForeground()，约 10 秒后进程会被系统以
         * ForegroundServiceDidNotStartInTimeException 杀掉。
         */
        @JvmStatic
        fun onUiForegroundChanged(context: Context, foreground: Boolean) {
            if (uiForeground == foreground) return
            uiForeground = foreground
            instance?.applyUiState()
        }

        /** 「前台隐藏保活通知」开关变化时立即刷新通知样式。 */
        @JvmStatic
        fun refreshNotificationMode(context: Context) {
            instance?.applyUiState()
        }

        /** 通知栏显示配置（开关/快捷按钮）变化时立即刷新通知内容。 */
        @JvmStatic
        fun refreshNotification(context: Context) {
            instance?.scheduleNotificationUpdate()
        }

        @JvmStatic
        fun startIfEnabled(context: Context) {
            if (!KeepAliveSettings.isEnabled(context)) return
            start(context)
        }

        @JvmStatic
        fun start(context: Context) {
            if (!KeepAliveSettings.isEnabled(context)) return
            if (running) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, KeepAliveService::class.java))
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to start keep-alive service", t)
            }
        }

        @JvmStatic
        fun stop(context: Context) {
            running = false
            try {
                context.stopService(Intent(context, KeepAliveService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to stop keep-alive service", t)
            }
        }
    }
}