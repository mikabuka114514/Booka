package com.example.budgetapp.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 基于系统 LocationManager + Geocoder 的轻量定位工具。
 * 无额外第三方依赖，兼容无 GMS 的国内 ROM。
 */
object LocationHelper {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    val REQUIRED_PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /**
     * 获取当前位置并反地理编码为可读地址，回调始终在主线程执行。
     */
    @SuppressLint("MissingPermission")
    fun fetchCurrentAddress(
        context: Context,
        onResult: (address: String?, error: String?) -> Unit
    ) {
        val appContext = context.applicationContext
        if (!hasLocationPermission(appContext)) {
            mainHandler.post { onResult(null, "未授予定位权限") }
            return
        }

        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            mainHandler.post { onResult(null, "设备不支持定位服务") }
            return
        }

        val enabledProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.FUSED_PROVIDER)
                }
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
        }

        if (enabledProviders.isEmpty()) {
            mainHandler.post { onResult(null, "请先开启系统定位服务") }
            return
        }

        // 先尝试 5 分钟内的缓存定位，秒出结果
        val bestLastKnown = enabledProviders
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }

        if (bestLastKnown != null && System.currentTimeMillis() - bestLastKnown.time <= 5 * 60 * 1000L) {
            resolveAddress(appContext, bestLastKnown, onResult)
            return
        }

        val done = AtomicBoolean(false)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (done.compareAndSet(false, true)) {
                    runCatching { lm.removeUpdates(this) }
                    resolveAddress(appContext, location, onResult)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        val timeoutRunnable = Runnable {
            if (done.compareAndSet(false, true)) {
                runCatching { lm.removeUpdates(listener) }
                if (bestLastKnown != null) {
                    resolveAddress(appContext, bestLastKnown, onResult)
                } else {
                    onResult(null, "定位超时，请重试或手动输入")
                }
            }
        }

        try {
            for (provider in enabledProviders) {
                lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
            }
            mainHandler.postDelayed(timeoutRunnable, 10_000L)
        } catch (e: Exception) {
            if (done.compareAndSet(false, true)) {
                if (bestLastKnown != null) {
                    resolveAddress(appContext, bestLastKnown, onResult)
                } else {
                    mainHandler.post { onResult(null, "定位失败：${e.message ?: "未知错误"}") }
                }
            }
        }
    }

    private fun resolveAddress(
        context: Context,
        location: Location,
        onResult: (address: String?, error: String?) -> Unit
    ) {
        executor.execute {
            val formatted = try {
                if (Geocoder.isPresent()) {
                    val geocoder = Geocoder(context, Locale.CHINA)
                    @Suppress("DEPRECATION")
                    val list = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                    list?.firstOrNull()?.let { formatAddress(it) }
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }

            val finalAddress = formatted?.takeIf { it.isNotBlank() }
                ?: String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude)

            mainHandler.post { onResult(finalAddress, null) }
        }
    }

    private fun formatAddress(addr: Address): String {
        val line = addr.getAddressLine(0)
        val parts = listOfNotNull(
            addr.locality?.takeIf { it.isNotBlank() },
            addr.subLocality?.takeIf { it.isNotBlank() },
            addr.thoroughfare?.takeIf { it.isNotBlank() },
            addr.subThoroughfare?.takeIf { it.isNotBlank() }
        ).distinct()

        val joined = parts.joinToString("")
        if (joined.isNotBlank()) return joined
        if (!line.isNullOrBlank()) return line.replaceFirst(Regex("^中国"), "").trim()
        return addr.featureName.orEmpty().trim()
    }
}
