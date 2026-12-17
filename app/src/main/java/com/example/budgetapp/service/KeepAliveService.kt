package com.example.budgetapp.service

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
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.example.budgetapp.MainActivity
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.keepalive.KeepAliveSettings
import java.util.Calendar
import java.util.Locale

/**
 * 后台保活前台服务：用户离开应用后展示常驻通知，显示今日支出与收入，
 * 降低被系统清理的概率。不读取屏幕或通知内容；关闭总开关后立即停止。
 */
class KeepAliveService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var todayExpense = 0.0
    private var todayIncome = 0.0
    private var observedDayKey = -1
    private var expenseLive: LiveData<Double?>? = null
    private var incomeLive: LiveData<Double?>? = null
    private var timeReceiverRegistered = false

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
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification())
        } catch (t: Throwable) {
            Log.w(TAG, "update notification failed", t)
        }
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
        try {
            startInForeground()
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed", t)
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
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!KeepAliveSettings.isEnabled(this)) {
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
        try {
            refreshForCurrentDay()
        } catch (t: Throwable) {
            Log.w(TAG, "observe today summary failed in onStartCommand", t)
        }
        return START_STICKY
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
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
        mainHandler.postDelayed(notificationUpdateRunnable, 80L)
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

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "后台保活", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示今日支出与收入，并保持自动记账与提醒可用"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val symbol = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getString("default_currency_symbol", "¥")
            ?.takeIf { it.isNotBlank() } ?: "¥"
        val customView = RemoteViews(packageName, R.layout.notification_keep_alive).apply {
            setTextViewText(R.id.notification_expense_amount, formatAmount(symbol, todayExpense))
            setTextViewText(R.id.notification_income_amount, formatAmount(symbol, todayIncome))
            setOnClickPendingIntent(R.id.notification_root, contentIntent)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_record)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(customView)
            .build()
    }

    private fun formatAmount(symbol: String, amount: Double): String =
        String.format(Locale.getDefault(), "%s%.2f", symbol, amount)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (KeepAliveSettings.isEnabled(this)) {
            try {
                ContextCompat.startForegroundService(this, Intent(this, KeepAliveService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "restart after task removed failed", t)
            }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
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
        private const val NOTIFICATION_ID = 9999

        @JvmStatic
        fun startIfEnabled(context: Context) {
            if (!KeepAliveSettings.isEnabled(context)) return
            start(context)
        }

        @JvmStatic
        fun start(context: Context) {
            if (!KeepAliveSettings.isEnabled(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, KeepAliveService::class.java))
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to start keep-alive service", t)
            }
        }

        @JvmStatic
        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, KeepAliveService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to stop keep-alive service", t)
            }
        }
    }
}