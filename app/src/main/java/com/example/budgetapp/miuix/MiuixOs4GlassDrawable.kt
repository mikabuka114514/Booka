package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.TypedValue
import androidx.core.graphics.ColorUtils
import com.example.budgetapp.util.ThemeConfig

/**
 * OS4「柔光玻璃」圆角 / 胶囊 Drawable，用于悬浮窗、悬浮 Toast 等无法使用 Compose Glass 组件的浮层。
 *
 * 视觉 token 与 [MiuixViewStyler] 的 OS4 玻璃保持一致：
 * - 半透明主题玻璃底色：上亮下柔的纵向渐变，叠加一层极淡的主色柔光；
 * - 1dp 渐变高光描边：顶部亮、底部弱；
 * - 顶部柔光高光带；
 * - 实现 [getOutline]，配合 `View.elevation` 绘制柔和投影。
 */
class MiuixOs4GlassDrawable(
    private val cornerRadiusPx: Float,
    private val fillTopColor: Int,
    private val fillBottomColor: Int,
    private val borderTopColor: Int,
    private val borderBottomColor: Int,
    private val strokeWidthPx: Float,
    private val glowColor: Int,
    private val glossColor: Int,
    private val topCornerOnly: Boolean = false
) : Drawable() {

    /** 8 值圆角半径数组（左上、右上、右下、左下 各两个），供 topCornerOnly 模式使用。 */
    private val radii = FloatArray(8).also { r ->
        val bottom = if (topCornerOnly) 0f else cornerRadiusPx
        r[0] = cornerRadiusPx; r[1] = cornerRadiusPx
        r[2] = cornerRadiusPx; r[3] = cornerRadiusPx
        r[4] = bottom; r[5] = bottom
        r[6] = bottom; r[7] = bottom
    }
    private val strokeRadii = FloatArray(8)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
    }
    private val clipPath = Path()
    private val rect = RectF()
    private var lastW = -1f
    private var lastH = -1f

    private fun ensureShaders(w: Float, h: Float) {
        if (w == lastW && h == lastH) return
        lastW = w
        lastH = h
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            fillTopColor, fillBottomColor,
            Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            borderTopColor, borderBottomColor,
            Shader.TileMode.CLAMP
        )
        if (Color.alpha(glowColor) > 0) {
            glowPaint.shader = RadialGradient(
                w * 0.22f, h * 0.12f, maxOf(w, h) * 0.92f,
                intArrayOf(glowColor, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        if (Color.alpha(glossColor) > 0) {
            glossPaint.shader = LinearGradient(
                0f, 0f, 0f, h * 0.62f,
                glossColor, Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        ensureShaders(w, h)

        rect.set(b)
        clipPath.reset()
        if (topCornerOnly) {
            clipPath.addRoundRect(rect, radii, Path.Direction.CW)
        } else {
            clipPath.addRoundRect(rect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        }

        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(rect, fillPaint)
        if (Color.alpha(glowColor) > 0) canvas.drawRect(rect, glowPaint)
        if (Color.alpha(glossColor) > 0) canvas.drawRect(rect, glossPaint)
        canvas.restoreToCount(save)

        if (strokeWidthPx > 0f) {
            val half = strokeWidthPx * 0.5f
            rect.inset(half, half)
            if (topCornerOnly) {
                for (i in 0 until 8) {
                    strokeRadii[i] = (radii[i] - half).coerceAtLeast(0f)
                }
                clipPath.reset()
                clipPath.addRoundRect(rect, strokeRadii, Path.Direction.CW)
            } else {
                val strokeRadius = (cornerRadiusPx - half).coerceAtLeast(0f)
                clipPath.reset()
                clipPath.addRoundRect(rect, strokeRadius, strokeRadius, Path.Direction.CW)
            }
            canvas.drawPath(clipPath, borderPaint)
        }
    }

    override fun getOutline(outline: Outline) {
        val b = bounds
        if (b.isEmpty) return
        if (topCornerOnly) {
            outline.setRect(b)
        } else {
            outline.setRoundRect(b.left, b.top, b.right, b.bottom, cornerRadiusPx)
        }
    }

    override fun setAlpha(alpha: Int) {
        val a = alpha.coerceIn(0, 255)
        fillPaint.alpha = a
        glowPaint.alpha = a
        glossPaint.alpha = a
        borderPaint.alpha = a
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        glowPaint.colorFilter = colorFilter
        glossPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        @JvmStatic
        @JvmOverloads
        fun create(
            context: Context,
            palette: MiuixViewStyler.Palette,
            cornerRadiusPx: Float,
            tintBaseColor: Int = palette.cardSurface,
            tintAlpha: Int = if (palette.isDark) 198 else 214,
            accentColor: Int = palette.primary,
            topCornerOnly: Boolean = false
        ): MiuixOs4GlassDrawable {
            val topAlpha = (tintAlpha + 22).coerceAtMost(255)
            val bottomAlpha = (tintAlpha - 26).coerceAtLeast(0)
            val fillTop = ColorUtils.setAlphaComponent(tintBaseColor, topAlpha)
            val fillBottom = ColorUtils.setAlphaComponent(tintBaseColor, bottomAlpha)
            val (borderTop, borderBottom) = resolveNavGlassBorderColors(palette, ThemeConfig.isCouiMode(context))
            val strokePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 1f, context.resources.displayMetrics
            ).coerceAtLeast(1f)
            val glow = ColorUtils.setAlphaComponent(accentColor, if (palette.isDark) 40 else 30)
            val gloss = ColorUtils.setAlphaComponent(Color.WHITE, if (palette.isDark) 18 else 56)
            return MiuixOs4GlassDrawable(
                cornerRadiusPx = cornerRadiusPx,
                fillTopColor = fillTop,
                fillBottomColor = fillBottom,
                borderTopColor = borderTop,
                borderBottomColor = borderBottom,
                strokeWidthPx = strokePx,
                glowColor = glow,
                glossColor = gloss,
                topCornerOnly = topCornerOnly
            )
        }

        private fun resolveNavGlassBorderColors(palette: MiuixViewStyler.Palette, isCoui: Boolean): Pair<Int, Int> {
            // COUI 的 outlineVariant 本身是低透明黑色分割色，若强行 setAlphaComponent(115) 会变成突兀黑边。
            if (isCoui) {
                return if (palette.isDark) {
                    ColorUtils.setAlphaComponent(Color.WHITE, 46) to
                        ColorUtils.setAlphaComponent(Color.WHITE, 14)
                } else {
                    ColorUtils.setAlphaComponent(Color.WHITE, 235) to
                        ColorUtils.setAlphaComponent(Color.BLACK, 20)
                }
            }
            return if (palette.isDark) {
                ColorUtils.setAlphaComponent(palette.outline, 115) to
                    ColorUtils.setAlphaComponent(palette.outline, 31)
            } else {
                ColorUtils.setAlphaComponent(palette.cardSurface, 235) to
                    ColorUtils.setAlphaComponent(palette.outline, 115)
            }
        }
    }
}