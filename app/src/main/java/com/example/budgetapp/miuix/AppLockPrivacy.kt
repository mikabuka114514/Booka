package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.design.Text
import com.example.budgetapp.util.AppLock
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 应用锁隐私遮罩状态：页面进入后台/息屏时展示，回到前台且已解锁后隐藏。
 */
object AppLockPrivacyState {
    var masked: Boolean by mutableStateOf(false)
        private set

    @JvmStatic
    fun show() {
        masked = true
    }

    @JvmStatic
    fun hide() {
        masked = false
    }
}

/**
 * 覆盖主框架的毛玻璃隐私遮罩，避免最近任务预览或返回前台瞬间泄露账本内容。
 */
@Composable
fun AppLockPrivacyOverlay(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val passwordSet = remember(AppLockPrivacyState.masked) { AppLock.isPasswordSet(context) }
    val scheme = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isCoui) scheme.background else scheme.background.copy(alpha = 0.90f))
            .pointerInput(Unit) {
                detectTapGestures { }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 36.dp)
                .clip(if (isCoui) com.itos.coui.shape.CouiShape(28.dp, 3f) else RoundedCornerShape(28.dp))
                .background(if (isCoui) scheme.surfaceContainer else scheme.surfaceContainerHigh.copy(alpha = 0.96f))
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "内容已隐藏",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface
            )
            Text(
                text = if (passwordSet) "返回应用并完成应用锁验证后即可查看" else "返回应用后即可查看",
                fontSize = 12.5.sp,
                color = scheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )
        }
    }
}
