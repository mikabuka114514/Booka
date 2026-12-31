package com.example.budgetapp.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.example.budgetapp.R
import com.example.budgetapp.capture.CaptureSettings
import com.example.budgetapp.capture.RootHelper
import com.example.budgetapp.util.AppIconManager
import com.example.budgetapp.util.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * 截取当前屏幕并把截图交给「AI 记账助手」：仅支持 Shizuku、Root 两条路径。
 * 已移除 MediaProjection 静态声明与运行时代码，避免被银行 App 风控拦截。
 */
class ScreenCaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val explicitRoot = intent?.getBooleanExtra(EXTRA_USE_ROOT, false) ?: false
        val explicitShizuku = intent?.getBooleanExtra(EXTRA_USE_SHIZUKU, false) ?: false
        val fromShortcut = intent?.getBooleanExtra(EXTRA_FROM_ACCESSIBILITY_SHORTCUT, false) ?: false
        val storedMode = CaptureSettings.getMode(this)
        val useRoot = explicitRoot || (!explicitShizuku && storedMode == CaptureSettings.MODE_ROOT)
        val useShizuku = !useRoot && (explicitShizuku || storedMode == CaptureSettings.MODE_SHIZUKU)

        if (!startAsForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        when {
            useRoot -> scope.launch {
                delay(if (fromShortcut) 900L else 500L)
                val bitmap = RootHelper.captureScreenshot()
                handleCaptured(bitmap, "Root 截图失败，请确认已授予 Root 权限")
                stopSelf(startId)
            }

            useShizuku -> scope.launch {
                delay(if (fromShortcut) 900L else 500L)
                val bitmap = ShizukuManager.captureScreenshot()
                handleCaptured(bitmap, "Shizuku 截图失败，请确认 Shizuku 正在运行且已授权")
                stopSelf(startId)
            }

            else -> {
                toast("当前版本已移除共享屏幕截图，请使用 Shizuku 或 Root 方案")
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(): Boolean {
        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to start capture foreground service", t)
            toast("无法启动截图服务：${t.message ?: "系统限制"}")
            false
        }
    }

    private fun handleCaptured(bitmap: Bitmap?, failureMessage: String) {
        if (bitmap == null) {
            toast(failureMessage)
            return
        }
        // 在 PNG 编码/落盘/异步识别之前立刻采集同帧主窗口快照，防止用户切页造成跨 App 串字。
        val primarySnapshot = com.google.android.accessibility.selecttospeak.SelectToSpeakService
            .capturePrimaryScreenSnapshot()
        var tempOcrFile: File? = null
        try {
            val dir = File(cacheDir, CapturesDir).apply { mkdirs() }
            pruneStaleCaptures(dir)
            val token = UUID.randomUUID().toString().replace("-", "")

            // OCR 输入优先走无损 PNG，避免首轮 JPEG q=92 与下游识别二次有损压缩叠加。
            var ocrFile = File(dir, "capture_${token}.png")
            var ocrMime = "image/png"
            var compressed = FileOutputStream(ocrFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!compressed || !ocrFile.exists() || ocrFile.length() <= 0L || ocrFile.length() > MAX_LOSSLESS_PNG_BYTES) {
                try { ocrFile.delete() } catch (_: Throwable) {}
                ocrFile = File(dir, "capture_${token}.jpg")
                ocrMime = "image/jpeg"
                compressed = FileOutputStream(ocrFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
                if (!compressed || !ocrFile.exists() || ocrFile.length() <= 0L || ocrFile.length() > MAX_JPEG_BYTES) {
                    try { ocrFile.delete() } catch (_: Throwable) {}
                    toast("截图编码失败，请重试")
                    return
                }
                Log.w(TAG, "Lossless PNG exceeded limit or failed, fallback to JPEG q=95 for OCR")
            }
            tempOcrFile = ocrFile

            val keepPhoto = com.example.budgetapp.util.AssistantConfig(applicationContext).isAutoScreenshotBillEnabled
            var persistedPhotoUri: String? = null
            if (keepPhoto) {
                // 凭证附件写入 filesDir/bill_photos（免疫 cacheDir 系统回收），与临时 OCR 图解耦。
                val photoDir = File(filesDir, BillPhotosDir).apply { mkdirs() }
                val photoFile = File(photoDir, "bill_${token}.jpg")
                val saved = try {
                    FileOutputStream(photoFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                } catch (_: Throwable) {
                    false
                }
                if (saved && photoFile.exists() && photoFile.length() > 0L) {
                    persistedPhotoUri = FileProvider.getUriForFile(
                        this, "$packageName.fileprovider", photoFile
                    ).toString()
                } else {
                    try { photoFile.delete() } catch (_: Throwable) {}
                    Log.w(TAG, "Failed to persist bill photo copy into filesDir/bill_photos")
                    toast("凭证副本保存失败，本次仅继续识图")
                }
            }

            val req = com.example.budgetapp.automation.AutoAccountingEngine.Request()
            req.sourceKind = com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_CAMERA_CAPTURE
            req.sourceName = "快捷截屏"
            req.packageName = packageName
            req.appName = "截屏"
            req.imageBytes = ocrFile.readBytes()
            req.imageMime = ocrMime
            req.photoPath = persistedPhotoUri
            req.primaryScreenSnapshot = primarySnapshot
            req.realtime = true
            req.receivedAt = System.currentTimeMillis()
            val fileToCleanup = ocrFile
            tempOcrFile = null // 交由引擎回调清理
            com.example.budgetapp.automation.AutoAccountingEngine.processAsync(
                applicationContext, req,
                com.example.budgetapp.automation.AutoAccountingEngine.Callback { results ->
                    try {
                        fileToCleanup.delete()
                    } catch (_: Throwable) {
                    }
                    val confirmItem = results?.firstOrNull { it != null && it.confirmItem != null }?.confirmItem
                    if (confirmItem != null) {
                        Handler(Looper.getMainLooper()).post {
                            com.google.android.accessibility.selecttospeak.SelectToSpeakService
                                .openConfirmPopup(applicationContext, confirmItem)
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            tempOcrFile?.delete()
            Log.e(TAG, "Auto recognize capture failed", t)
            toast("截图已生成但自动识别失败：${t.message ?: "未知错误"}")
        } finally {
            bitmap.recycle()
        }
    }

    /** 清理超过 5 分钟仍残留的临时截图，避免进程异常终止后堆积。 */
    private fun pruneStaleCaptures(dir: File) {
        try {
            val cutoff = System.currentTimeMillis() - STALE_CAPTURE_MS
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoff) {
                    try { f.delete() } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "截图记账", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "截取当前屏幕并识别为账单时显示"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, AppIconManager.createLaunchIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_booka)
            .setContentTitle("布卡记账正在截图")
            .setContentText("正在截取当前屏幕并准备识别账单…")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
        AppIconManager.getNotificationLargeIcon(this)?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    private fun toast(message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TallyScreenCapture"
        private const val CHANNEL_ID = "tally_screen_capture"
        private const val NOTIFICATION_ID = 1008
        const val CapturesDir = "captures"
        const val BillPhotosDir = "bill_photos"
        private const val STALE_CAPTURE_MS = 5L * 60L * 1000L
        private const val MAX_LOSSLESS_PNG_BYTES = 15L * 1024L * 1024L
        private const val MAX_JPEG_BYTES = 10L * 1024L * 1024L

        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "data"
        const val EXTRA_USE_SHIZUKU = "use_shizuku"
        const val EXTRA_USE_ROOT = "use_root"
        const val EXTRA_FROM_ACCESSIBILITY_SHORTCUT = "triggered_by_accessibility_shortcut"
    }
}
