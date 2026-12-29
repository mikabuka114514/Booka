package com.example.budgetapp.miuix.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.design.BookaTheme as MiuixTheme

internal val AssetAccountAvatarSize = 40.dp

/** 圆形头像内图标占直径的比例：既留出统一的圆形留白，又让内容饱满不显小。 */
private const val AVATAR_CONTENT_FRACTION = 0.78f

/**
 * 资产页统一的圆形账户图标：
 * - 无论预设图标还是自定义 SVG，都放在同尺寸的圆形底托里；
 * - 预设图标会先裁掉 PNG 自带的透明留白再等比缩放，修正部分图标（如银行卡、澳门钱包等）显得过小的问题。
 */
@Composable
internal fun AssetAccountAvatar(
    account: AssetAccount,
    modifier: Modifier = Modifier,
    size: Dp = AssetAccountAvatarSize,
    containerColor: Color = MiuixTheme.colorScheme.surfaceContainerHigh
) {
    val effectiveIcon = remember(account.svgIcon, account.name, account.type) {
        AssetIconHelper.effectiveIcon(account.svgIcon, account.name, account.type)
    }
    val preset = remember(effectiveIcon) { AssetIconHelper.findPreset(effectiveIcon) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        val contentSize = size * AVATAR_CONTENT_FRACTION
        when {
            preset != null -> AssetPresetIcon(
                iconRes = preset.iconRes,
                contentDescription = preset.label,
                modifier = Modifier.size(contentSize)
            )
            AssetIconHelper.hasSvgIcon(effectiveIcon) -> {
                AndroidView(
                    modifier = Modifier.size(contentSize),
                    factory = { ctx -> ImageView(ctx) },
                    update = { iv -> AssetIconHelper.bindSvgIcon(iv, effectiveIcon) }
                )
            }
        }
    }
}

/** 预设资产图标（自动裁掉透明留白后显示），供图标选择弹窗等场景复用。 */
@Composable
internal fun AssetPresetIcon(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val trimmed = remember(iconRes) { TrimmedAssetIconCache.get(context, iconRes) }
    if (trimmed != null) {
        Image(
            bitmap = trimmed,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High
        )
    } else {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    }
}

private object TrimmedAssetIconCache {
    private val cache = LruCache<Int, ImageBitmap>(128)

    fun get(context: Context, @DrawableRes resId: Int): ImageBitmap? {
        cache.get(resId)?.let { return it }
        val raw = try {
            BitmapFactory.decodeResource(context.resources, resId)
        } catch (_: Throwable) {
            null
        } ?: return null
        val processed = try {
            processIconBitmap(raw)
        } catch (_: Throwable) {
            null
        } ?: raw
        val image = processed.asImageBitmap()
        cache.put(resId, image)
        if (processed !== raw) {
            try {
                raw.recycle()
            } catch (_: Throwable) {
            }
        }
        return image
    }

    /** 先从边缘泛洪清除不透明白底，再裁掉四周透明像素，避免白底把图标主体挤小。 */
    private fun processIconBitmap(bitmap: Bitmap): Bitmap? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val changedBg = removeEdgeWhiteBackground(pixels, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null
        if (!changedBg && minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1) return null

        val outW = maxX - minX + 1
        val outH = maxY - minY + 1
        val outPixels = if (outW == w && outH == h) {
            pixels
        } else {
            IntArray(outW * outH).also { dst ->
                for (y in 0 until outH) {
                    System.arraycopy(pixels, (minY + y) * w + minX, dst, y * outW, outW)
                }
            }
        }
        return Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    /** 从四条边向内清除高亮度、低饱和度的背景像素（不误伤图标内部的白色图案/文字）。 */
    private fun removeEdgeWhiteBackground(pixels: IntArray, w: Int, h: Int): Boolean {
        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0
        var removed = false

        fun isEdgeBg(pixel: Int): Boolean {
            val a = (pixel ushr 24) and 0xFF
            if (a <= 24) return true
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            return r >= 235 && g >= 235 && b >= 235 && (max - min) <= 18
        }

        fun enqueue(x: Int, y: Int) {
            if (x < 0 || x >= w || y < 0 || y >= h) return
            val idx = y * w + x
            if (visited[idx]) return
            if (!isEdgeBg(pixels[idx])) return
            visited[idx] = true
            queue[tail++] = idx
        }

        for (x in 0 until w) {
            enqueue(x, 0)
            enqueue(x, h - 1)
        }
        for (y in 1 until h - 1) {
            enqueue(0, y)
            enqueue(w - 1, y)
        }

        while (head < tail) {
            val idx = queue[head++]
            val a = (pixels[idx] ushr 24) and 0xFF
            if (a > 0) {
                pixels[idx] = 0
                removed = true
            }
            val x = idx % w
            val y = idx / w
            enqueue(x - 1, y)
            enqueue(x + 1, y)
            enqueue(x, y - 1)
            enqueue(x, y + 1)
        }
        return removed
    }
}