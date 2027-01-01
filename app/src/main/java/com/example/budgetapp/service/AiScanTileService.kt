package com.example.budgetapp.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.budgetapp.capture.CaptureActivity
import com.example.budgetapp.pack.FeaturePackManager

/**
 * 控制中心「AI 一键识屏」磁贴：点击后收起下拉栏并触发透明截图入口。
 * 内置 4 秒冷却防抖，并在监听时同步本地 OCR / 识屏可用状态副标题。
 */
class AiScanTileService : TileService() {

    companion object {
        private const val CLICK_COOLDOWN_MS = 4000L
        @Volatile
        private var lastClickElapsedMs: Long = 0L
    }

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val ocrReady = try {
            FeaturePackManager.isOcrAvailable(applicationContext)
        } catch (_: Throwable) {
            false
        }
        // 磁贴始终可点：即使本地 OCR 组件未安装，截图仍可走 AI 视觉/云识别兜底；
        // 只在副标题提示本地 OCR 状态，不把磁贴置灰误导用户。
        tile.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (ocrReady) "本地 OCR / AI" else "本地 OCR 未安装"
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val now = SystemClock.elapsedRealtime()
        val last = lastClickElapsedMs
        if (last > 0L && now - last < CLICK_COOLDOWN_MS) {
            Toast.makeText(this, "识屏冷却中，请稍后再试", Toast.LENGTH_SHORT).show()
            return
        }
        lastClickElapsedMs = now

        // 趁控制中心收起动画期间提前异步预热本地向量模型，降低识屏后首次分类耗时
        if (com.example.budgetapp.vector.VectorConfig.isEnabled(applicationContext)) {
            com.example.budgetapp.vector.BgeEmbedder.get(applicationContext).warmUpAsync()
        }

        val intent = CaptureActivity.createIntent(this).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
