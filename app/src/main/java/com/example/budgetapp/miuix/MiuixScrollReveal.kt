package com.example.budgetapp.miuix

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 卡片滑入可视区时的轻量弹出动画。
 *
 * 在 LazyColumn 的 item 内使用时：滑出视口后 item 会被释放，
 * 再次滑入时重新进入组合并自动重播动画，无边界抖动、无布局重测开销。
 */
fun Modifier.miuixScrollReveal(
    translationYOffset: Dp = 18.dp,
    initialScale: Float = 0.96f,
    initialAlpha: Float = 0.15f
): Modifier = composed {
    val context = LocalContext.current
    val animationsDisabled = remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
    if (animationsDisabled) {
        this
    } else {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        this.graphicsLayer {
            val p = progress.value
            val clamped = p.coerceIn(0f, 1f)
            alpha = initialAlpha + (1f - initialAlpha) * clamped
            val scale = initialScale + (1f - initialScale) * p
            scaleX = scale
            scaleY = scale
            translationY = translationYOffset.toPx() * (1f - p)
        }
    }
}
