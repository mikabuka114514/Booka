package com.example.budgetapp.miuix

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.budgetapp.design.AppThemeRoot
import com.example.budgetapp.design.BookaTheme as DesignTheme
import com.example.budgetapp.util.ThemeConfig
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

val LocalMiuixBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalMiuixTiltLightEnabled = compositionLocalOf { false }

/** 背景模糊实际生效值 = 用户偏好 && 运行时着色器能力（Android 13+）。关闭时玻璃组件按 backdrop=null 回退为实色。 */
val LocalMiuixBlurActive = compositionLocalOf { false }

/** 仅在模糊生效时创建页面采样源；关闭模糊或设备能力不足时返回 null，停止录制。 */
@Composable
fun rememberMiuixBackdrop(backgroundColor: Color = Color.Unspecified): LayerBackdrop? {
    if (!LocalMiuixBlurActive.current) return null
    return if (backgroundColor == Color.Unspecified) {
        rememberLayerBackdrop()
    } else {
        rememberLayerBackdrop(backgroundColor = backgroundColor)
    }
}

/** 按需挂载 layerBackdrop 录制层；[backdrop] 为 null（模糊关闭）时不再录制。 */
fun Modifier.miuixLayerBackdrop(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) this.layerBackdrop(backdrop) else this

object FinanceColors {
    // Harmonized semantic finance tokens (Chinese accounting convention: 收入红 / 支出绿)
    val RedLight = Color(0xFFE53935)
    val RedDark = Color(0xFFFF6B60)
    val GreenLight = Color(0xFF24B47E)
    val GreenDark = Color(0xFF4CD99A)
    val WarningLight = Color(0xFFFB8C00)
    val WarningDark = Color(0xFFFFB74D)

    val ExpenseLight = GreenLight
    val ExpenseDark = GreenDark
    val IncomeLight = RedLight
    val IncomeDark = RedDark

    val SuccessLight = Color(0xFF2E9E5B)
    val SuccessDark = Color(0xFF4CD99A)
    val AmberLight = Color(0xFFFF9500)
    val AmberDark = Color(0xFFFFB74D)

    val destructive: Color
        @Composable get() = DesignTheme.colorScheme.error

    val success: Color
        @Composable get() {
            val dark = DesignTheme.isDark
            return if (dark) SuccessDark else SuccessLight
        }

    val amber: Color
        @Composable get() {
            val dark = DesignTheme.isDark
            return if (dark) AmberDark else AmberLight
        }

    val incomeRed: Color
        @Composable get() {
            val dark = DesignTheme.isDark
            return if (dark) RedDark else RedLight
        }

    val expenseGreen: Color
        @Composable get() {
            val dark = DesignTheme.isDark
            return if (dark) GreenDark else GreenLight
        }

    val warning: Color
        @Composable get() {
            val dark = DesignTheme.isDark
            return if (dark) WarningDark else WarningLight
        }
}

@Composable
fun isMiuixDarkTheme(miuixColorMode: Int): Boolean =
    ThemeConfig.resolveEffectiveDark(miuixColorMode, isSystemInDarkTheme())

/**
 * 兼容旧入口：统一委托至 [AppThemeRoot]，避免项目内存在两套互相覆盖的主题 Provider。
 */
@Composable
fun BudgetMiuixTheme(
    miuixColorMode: Int? = null,
    colorSourceOverride: Int? = null,
    seedColorOverride: Int? = null,
    paletteStyleIndexOverride: Int? = null,
    monetUsePaletteOverride: Boolean? = null,
    tiltLightEnabledOverride: Boolean? = null,
    isolateMenuBackdrop: Boolean = true,
    content: @Composable () -> Unit
) {
    AppThemeRoot(
        miuixColorModeOverride = miuixColorMode,
        colorSourceOverride = colorSourceOverride,
        seedColorOverride = seedColorOverride,
        paletteStyleIndexOverride = paletteStyleIndexOverride,
        monetUsePaletteOverride = monetUsePaletteOverride,
        tiltLightEnabledOverride = tiltLightEnabledOverride,
        isolateMenuBackdrop = isolateMenuBackdrop,
        content = content
    )
}


