package com.example.budgetapp.miuix.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.budgetapp.assets.CardFaceCodec
import com.example.budgetapp.assets.CardFaceItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * 卡面目录、缩略图/全尺寸缓存与自定义卡面存储。
 * 全尺寸图缓存到 filesDir/card_faces_cache（跨启动离线可用），自定义图存 filesDir/card_faces。
 */
object CardFaceRepository {
    private const val TAG = "CardFaceRepo"
    private const val INDEX_ASSET = "card_face_index.json"
    private const val DEFAULT_CDN_BASE = "https://api.zyydxs.xyz/static/likejz/card-faces/v1/"
    private const val BG_MAX_DIM = 1080
    private const val CUSTOM_META_PREFS = "card_face_custom_meta"

    val cacheVersion = MutableStateFlow(0)

    private val catalogLock = Any()
    @Volatile
    private var cachedCatalog: List<CardFaceItem>? = null
    @Volatile
    private var cachedByKey: Map<String, CardFaceItem> = emptyMap()
    @Volatile
    private var cachedCdnBase: String = DEFAULT_CDN_BASE

    private val memoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 10).toInt().coerceIn(16 * 1024, 56 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val downloadLock = Any()
    private val pendingFullDownloads = HashMap<String, MutableList<() -> Unit>>()

    fun loadCatalog(context: Context): List<CardFaceItem> {
        cachedCatalog?.let { return it }
        synchronized(catalogLock) {
            cachedCatalog?.let { return it }
            val text = context.applicationContext.assets.open(INDEX_ASSET)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(text)
            cachedCdnBase = root.optString("cdnBase", DEFAULT_CDN_BASE).ifBlank { DEFAULT_CDN_BASE }
            val arr = root.optJSONArray("items")
            val list = ArrayList<CardFaceItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = o.optString("key", "")
                    val name = o.optString("name", "")
                    if (key.isBlank() || name.isBlank()) continue
                    list.add(
                        CardFaceItem(
                            key = key,
                            name = name,
                            bank = o.optString("bank", ""),
                            kind = o.optString("kind", "debit"),
                            category = o.optString("category", o.optString("kind", "debit")),
                            asset = o.optString("asset", ""),
                            thumb = o.optString("thumb", ""),
                            cdnThumb = o.optString("cdnThumb", ""),
                            cdnImage = o.optString("cdnImage", ""),
                            sha256 = o.optString("sha256", ""),
                            hot = o.optBoolean("hot", false),
                            isBrand = o.optBoolean("isBrand", false)
                        )
                    )
                }
            }
            cachedByKey = list.associateBy { it.key }
            cachedCatalog = list
            return list
        }
    }

    fun findCatalogItem(context: Context, key: String): CardFaceItem? {
        if (cachedByKey.isEmpty()) {
            runCatching { loadCatalog(context) }
        }
        return cachedByKey[key]
    }

    private fun hashHex(input: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return digest.joinToString("") { b -> String.format("%02x", b) }
    }

    private fun shortHash(input: String): String = hashHex(input.toByteArray(Charsets.UTF_8)).take(24)

    private fun customDir(context: Context): File = File(context.filesDir, "card_faces")

    private fun fullCacheFile(context: Context, catalogKey: String): File =
        File(File(context.filesDir, "card_faces_cache"), "full_${shortHash(catalogKey)}.webp")

    private fun thumbCacheFile(context: Context, catalogKey: String): File =
        File(File(context.cacheDir, "card_thumbs"), "thumb_${shortHash(catalogKey)}.webp")

    // ---------------- 自定义卡面（本地文件） ----------------

    fun listCustomCardFaces(context: Context): List<CardFaceItem> {
        val dir = customDir(context)
        val files = dir.listFiles { f -> f.isFile && CardFaceCodec.isCustomFileNameSafe(f.name) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        val prefs = context.getSharedPreferences(CUSTOM_META_PREFS, Context.MODE_PRIVATE)
        return files.mapIndexed { idx, file ->
            val defaultName = if (files.size == 1) "自定义卡面" else "自定义卡面 ${files.size - idx}"
            val label = prefs.getString("name_${file.name}", null)?.takeIf { it.isNotBlank() } ?: defaultName
            CardFaceItem(
                key = "custom:${file.name}",
                name = label,
                bank = "自定义",
                kind = "custom",
                category = "custom",
                asset = "",
                thumb = "",
                cdnThumb = "",
                cdnImage = "",
                sha256 = "",
                hot = false,
                isBrand = false
            )
        }
    }

    /**
     * 把相册图片下采样并居中裁剪为银行卡比例（约 1.586:1）后压缩为 WebP 存入 filesDir/card_faces。
     * 必须在后台线程调用。返回文件名（不含目录），失败返回 null。
     */
    fun saveCustomCardFace(context: Context, uri: Uri): String? {
        return try {
            val cr = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) > 1600 || bounds.outHeight / (sample * 2) > 1600) {
                sample *= 2
            }
            val decoded = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                })
            } ?: return null

            val aspect = 1.586f
            val srcW = decoded.width
            val srcH = decoded.height
            var cropW = srcW
            var cropH = srcH
            if (srcW.toFloat() / srcH > aspect) {
                cropW = (srcH * aspect).toInt().coerceAtLeast(1)
            } else {
                cropH = (srcW / aspect).toInt().coerceAtLeast(1)
            }
            val left = ((srcW - cropW) / 2).coerceAtLeast(0)
            val top = ((srcH - cropH) / 2).coerceAtLeast(0)
            val cropped = if (left == 0 && top == 0 && cropW == srcW && cropH == srcH) {
                decoded
            } else {
                Bitmap.createBitmap(decoded, left, top, cropW, cropH)
            }
            val outW = 1200
            val outH = (outW / aspect).toInt()
            val scaled = if (cropped.width == outW && cropped.height == outH) {
                cropped
            } else {
                Bitmap.createScaledBitmap(cropped, outW, outH, true)
            }

            val dir = customDir(context).apply { mkdirs() }
            val fileName = "custom_${System.currentTimeMillis()}_${(100..999).random()}.webp"
            val outFile = File(dir, fileName)
            try {
                val compressed = FileOutputStream(outFile).use { fos ->
                    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                    val ok = scaled.compress(format, 88, fos)
                    fos.flush()
                    ok
                }
                if (!compressed) {
                    outFile.delete()
                    return null
                }
            } finally {
                if (cropped !== decoded && !cropped.isRecycled) cropped.recycle()
                if (scaled !== cropped && !scaled.isRecycled) scaled.recycle()
                if (!decoded.isRecycled) decoded.recycle()
            }
            val prefs = context.getSharedPreferences(CUSTOM_META_PREFS, Context.MODE_PRIVATE)
            val existingCount = listCustomCardFaces(context).size
            val label = if (existingCount == 1) "自定义卡面" else "自定义卡面 $existingCount"
            prefs.edit().putString("name_$fileName", label).apply()
            cacheVersion.value = cacheVersion.value + 1
            fileName
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteCustomCardFaceFile(context: Context, fileName: String): Boolean {
        if (!CardFaceCodec.isCustomFileNameSafe(fileName)) return false
        val f = File(customDir(context), fileName)
        val ok = if (f.exists()) f.delete() else true
        if (ok) {
            memoryCache.remove("bg|${CardFaceCodec.customValue(fileName)}")
            memoryCache.remove("thumb|custom:$fileName")
            context.getSharedPreferences(CUSTOM_META_PREFS, Context.MODE_PRIVATE)
                .edit().remove("name_$fileName").apply()
            cacheVersion.value = cacheVersion.value + 1
        }
        return ok
    }

    // ---------------- 位图读取与缓存 ----------------

    private val thumbLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val thumbDownloadPermits = java.util.concurrent.Semaphore(6)
    private val fullLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun decodeFromInput(
        inputProvider: () -> InputStream?,
        maxDim: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // 注意：inJustDecodeBounds=true 时 decodeStream 只回填宽高、按约定返回 null，不能在这里用 ?: return null。
            val first = inputProvider() ?: return null
            first.use { BitmapFactory.decodeStream(it, null, bounds) }
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) {
                android.util.Log.w(TAG, "decodeFromInput bounds invalid: ${w}x${h}")
                return null
            }
            var sample = 1
            while (w / (sample * 2) > maxDim || h / (sample * 2) > maxDim) {
                sample *= 2
            }
            val second = inputProvider() ?: return null
            val bmp = second.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = config
                })
            }
            if (bmp == null) {
                android.util.Log.w(TAG, "decodeFromInput decodeStream returned null (${w}x${h}, sample=$sample)")
            }
            bmp
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "decodeFromInput failed: ${t.message}", t)
            null
        }
    }

    private fun decodeThumbFile(file: File): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null
        return decodeFromInput({ file.inputStream() }, 480, Bitmap.Config.RGB_565)
    }

    fun peekBackground(context: Context, cardFaceValue: String?): Bitmap? {
        if (CardFaceCodec.isDefault(cardFaceValue)) return null
        val cached = memoryCache.get("bg|$cardFaceValue")
        if (cached != null && !cached.isRecycled) return cached
        return null
    }

    fun peekThumb(item: CardFaceItem): Bitmap? {
        val cached = memoryCache.get("thumb|${item.key}")
        return if (cached != null && !cached.isRecycled) cached else null
    }

    /**
     * 读取资产卡背景全图（后台线程调用）。
     * 优先级：内存缓存 > 本地自定义图 > 已下载全图缓存（filesDir 持久化，离线秒开） >
     * 现场按需下载全图并落盘 > 已缓存缩略图临时顶替（离线弱网兜底）。
     */
    fun loadFullBitmapBlocking(context: Context, cardFaceValue: String?): Bitmap? {
        if (CardFaceCodec.isDefault(cardFaceValue)) return null
        val appCtx = context.applicationContext
        val memKey = "bg|$cardFaceValue"
        memoryCache.get(memKey)?.let { if (!it.isRecycled) return it }

        val customName = CardFaceCodec.customFileNameOf(cardFaceValue)
        if (customName != null) {
            val f = File(customDir(appCtx), customName)
            if (!f.exists()) return null
            val bmp = decodeFromInput({ f.inputStream() }, BG_MAX_DIM)
            if (bmp != null) memoryCache.put(memKey, bmp)
            return bmp
        }

        val key = CardFaceCodec.catalogKeyOf(cardFaceValue) ?: return null
        val fullFile = fullCacheFile(appCtx, key)
        val lock = fullLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            memoryCache.get(memKey)?.let { if (!it.isRecycled) return it }
            val cachedBmp = if (fullFile.exists() && fullFile.length() > 0L) {
                decodeFromInput({ fullFile.inputStream() }, BG_MAX_DIM)
            } else {
                null
            }
            if (cachedBmp != null) {
                memoryCache.put(memKey, cachedBmp)
                return cachedBmp
            }

            val item = findCatalogItem(appCtx, key) ?: return null
            if (item.cdnImage.isNotBlank() && downloadToFile(appCtx, item.cdnImage, fullFile)) {
                val bmp = decodeFromInput({ fullFile.inputStream() }, BG_MAX_DIM)
                if (bmp != null) {
                    memoryCache.put(memKey, bmp)
                    return bmp
                }
            }

            // 弱网/离线且尚未下载全图时，用已缓存缩略图兜底展示
            val thumbFallback = decodeThumbFile(thumbCacheFile(appCtx, key))
            if (thumbFallback != null) {
                memoryCache.put(memKey, thumbFallback)
            }
            return thumbFallback
        }
    }

    /**
     * 读取选择器缩略图（后台线程调用）。按需下载 + 内存 LruCache + 磁盘缓存，限制并发防卡顿。
     */
    fun loadThumbBitmapBlocking(context: Context, item: CardFaceItem): Bitmap? {
        val appCtx = context.applicationContext
        val memKey = "thumb|${item.key}"
        memoryCache.get(memKey)?.let { if (!it.isRecycled) return it }

        if (item.isCustom) {
            val fn = CardFaceCodec.customFileNameOf(item.cardFaceValue)
            val f = fn?.let { File(customDir(appCtx), it) }
            val bmp = if (f != null) decodeThumbFile(f) else null
            if (bmp != null) memoryCache.put(memKey, bmp)
            return bmp
        }

        val cacheFile = thumbCacheFile(appCtx, item.key)
        val lock = thumbLocks.getOrPut(item.key) { Any() }
        synchronized(lock) {
            memoryCache.get(memKey)?.let { if (!it.isRecycled) return it }
            decodeThumbFile(cacheFile)?.let { bmp ->
                memoryCache.put(memKey, bmp)
                return bmp
            }

            val url = item.cdnThumb.ifBlank { item.cdnImage }
            if (url.isBlank()) return null
            val ok = try {
                thumbDownloadPermits.acquire()
                try {
                    downloadToFile(appCtx, url, cacheFile)
                } finally {
                    thumbDownloadPermits.release()
                }
            } catch (_: InterruptedException) {
                false
            }
            if (!ok) return null
            val bmp = decodeThumbFile(cacheFile)
            if (bmp != null) memoryCache.put(memKey, bmp)
            return bmp
        }
    }

    fun prefetchFullImageAsync(context: Context, item: CardFaceItem) {
        ensureFullImageDownloadedAsync(context.applicationContext, item, onComplete = null)
    }

    /** 同步下载目录卡面全图到持久缓存（后台线程调用，供「使用」前预载，保证进入资产页即见高清原图）。 */
    fun prefetchFullImageBlocking(context: Context, item: CardFaceItem): Boolean {
        if (item.cdnImage.isBlank()) return false
        val appCtx = context.applicationContext
        val target = fullCacheFile(appCtx, item.key)
        if (target.exists() && target.length() > 0L) return true
        val lock = fullLocks.getOrPut(item.key) { Any() }
        synchronized(lock) {
            if (target.exists() && target.length() > 0L) return true
            val ok = downloadToFile(appCtx, item.cdnImage, target)
            if (ok) cacheVersion.value = cacheVersion.value + 1
            return ok
        }
    }

    private fun ensureFullImageDownloadedAsync(context: Context, item: CardFaceItem, onComplete: (() -> Unit)? = null) {
        if (item.cdnImage.isBlank()) {
            onComplete?.invoke()
            return
        }
        val appCtx = context.applicationContext
        val target = fullCacheFile(appCtx, item.key)
        if (target.exists() && target.length() > 0L) {
            onComplete?.invoke()
            return
        }
        synchronized(downloadLock) {
            val existing = pendingFullDownloads[item.key]
            if (existing != null) {
                if (onComplete != null) existing.add(onComplete)
                return
            }
            val list = ArrayList<() -> Unit>()
            if (onComplete != null) list.add(onComplete)
            pendingFullDownloads[item.key] = list
        }
        thread(name = "booka-cardface-dl") {
            val ok = downloadToFile(appCtx, item.cdnImage, target)
            val callbacks: List<() -> Unit>
            synchronized(downloadLock) {
                callbacks = pendingFullDownloads.remove(item.key) ?: emptyList()
            }
            if (ok) {
                val value = CardFaceCodec.forKey(item.key)
                memoryCache.remove("bg|$value")
                cacheVersion.value = cacheVersion.value + 1
            }
            callbacks.forEach { cb -> runCatching { cb() } }
        }
    }

    private fun downloadToFile(context: Context, urlPath: String, targetFile: File): Boolean {
        if (urlPath.isBlank()) return false
        val fullUrl = if (urlPath.startsWith("http://") || urlPath.startsWith("https://")) {
            urlPath
        } else {
            cachedCdnBase.trimEnd('/') + "/" + urlPath.trimStart('/')
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Booka-Android/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) return false
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) return false
            val bo = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bo)
            if (bo.outWidth <= 0 || bo.outHeight <= 0) return false

            targetFile.parentFile?.mkdirs()
            val tmp = File(targetFile.parentFile, targetFile.name + ".tmp")
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmp.renameTo(targetFile)) {
                tmp.copyTo(targetFile, overwrite = true)
                tmp.delete()
            }
            targetFile.exists() && targetFile.length() > 0L
        } catch (_: Throwable) {
            false
        } finally {
            conn?.disconnect()
        }
    }
}

@Composable
fun rememberCardFaceBackground(cardFaceValue: String?): Bitmap? {
    val context = LocalContext.current
    val appCtx = remember(context) { context.applicationContext }
    val version by CardFaceRepository.cacheVersion.collectAsState()
    var bitmap by remember(cardFaceValue) {
        mutableStateOf(CardFaceRepository.peekBackground(appCtx, cardFaceValue))
    }
    LaunchedEffect(cardFaceValue, version) {
        if (CardFaceCodec.isDefault(cardFaceValue)) {
            bitmap = null
        } else {
            bitmap = withContext(Dispatchers.IO) {
                CardFaceRepository.loadFullBitmapBlocking(appCtx, cardFaceValue)
            }
        }
    }
    return bitmap
}

@Composable
fun rememberCardFaceThumbnail(item: CardFaceItem, refreshTick: Int = 0): Bitmap? {
    val context = LocalContext.current
    val appCtx = remember(context) { context.applicationContext }
    var bitmap by remember(item.key, refreshTick) {
        mutableStateOf(CardFaceRepository.peekThumb(item))
    }
    LaunchedEffect(item.key, refreshTick) {
        bitmap = withContext(Dispatchers.IO) {
            CardFaceRepository.loadThumbBitmapBlocking(appCtx, item)
        }
    }
    return bitmap
}
