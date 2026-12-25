package com.example.budgetapp.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * 应用内 APK 下载与安装器。
 * 优先走 GitHub 加速镜像，失败后自动回退直连；下载到 cacheDir/updates/ 后通过 FileProvider 调起系统安装。
 */
object UpdateDownloader {

    private const val TAG = "BookaUpdate"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val BUFFER_SIZE = 16 * 1024

    data class Progress(
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) {
        val fraction: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    sealed interface DownloadResult {
        data class Success(val apkFile: File) : DownloadResult
        data class Failed(val message: String) : DownloadResult
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        version: String,
        onProgress: (Progress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // 清理旧版本安装包，避免占用缓存
        dir.listFiles()?.forEach { runCatching { it.delete() } }

        val safeVersion = version.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val targetFile = File(dir, "booka-v$safeVersion.apk")
        val tempFile = File(dir, "booka-v$safeVersion.apk.tmp")

        val candidates = buildCandidateUrls(apkUrl)
        var lastError: Throwable? = null

        for (url in candidates) {
            coroutineContext.ensureActive()
            var conn: HttpURLConnection? = null
            try {
                if (tempFile.exists()) tempFile.delete()
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Booka-UpdateDownload")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                val total = conn.contentLengthLong
                var downloaded = 0L
                var lastEmitTime = 0L
                onProgress(Progress(0L, total))

                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 100L || (total > 0L && downloaded >= total)) {
                                lastEmitTime = now
                                onProgress(Progress(downloaded, total))
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L || !tempFile.exists() || tempFile.length() <= 0L) {
                    throw IllegalStateException("下载的安装包为空")
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                Log.i(TAG, "apk downloaded via $url (${targetFile.length()} bytes)")
                return@withContext DownloadResult.Success(targetFile)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                runCatching { tempFile.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                Log.w(TAG, "apk download attempt failed: $url (${t.message})")
                lastError = t
            } finally {
                conn?.disconnect()
            }
        }

        DownloadResult.Failed(lastError?.message ?: "下载失败")
    }

    private fun buildCandidateUrls(apkUrl: String): List<String> {
        val trimmed = apkUrl.trim()
        if (trimmed.isEmpty() || !UpdateChecker.isAllowedApkDownloadUrl(trimmed)) return emptyList()
        return UpdateChecker.GITHUB_MIRROR_PREFIXES.map { it + trimmed } + trimmed
    }

    /** 校验下载 APK 的包名与签名证书 SHA-256 与当前已安装应用一致，防镜像篡改下发木马包。 */
    @Suppress("DEPRECATION")
    private fun verifyApkMatchesCurrentApp(context: Context, apkFile: File): Boolean {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: run {
                Log.e(TAG, "APK verification failed: unreadable archive")
                return false
            }
            if (archiveInfo.packageName != context.packageName) {
                Log.e(TAG, "APK verification failed: package mismatch (${archiveInfo.packageName})")
                return false
            }
            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val archiveDigests = signingCertSha256Set(archiveInfo)
            val installedDigests = signingCertSha256Set(installedInfo)
            val matched = archiveDigests.isNotEmpty() && installedDigests.isNotEmpty() &&
                archiveDigests.any { it in installedDigests }
            if (!matched) {
                Log.e(TAG, "APK verification failed: signing certificate mismatch")
            }
            matched
        } catch (t: Throwable) {
            Log.e(TAG, "APK verification error: ${t.message}", t)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun signingCertSha256Set(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo ?: return emptySet()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    /**
     * 调起系统安装器。若 Android 8.0+ 未授予「安装未知应用」权限，会跳转到对应设置页。
     * @return true 表示已成功发起安装或权限设置页；false 表示发起失败或安装包校验未通过。
     */
    fun installApk(context: Context, apkFile: File): Boolean {
        return try {
            if (!apkFile.isFile || !verifyApkMatchesCurrentApp(context, apkFile)) {
                runCatching { apkFile.delete() }
                return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return true
            }
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "installApk failed: ${t.message}", t)
            false
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format("%.1f MB", mb)
        } else {
            String.format("%.0f KB", bytes / 1024.0)
        }
    }
}
