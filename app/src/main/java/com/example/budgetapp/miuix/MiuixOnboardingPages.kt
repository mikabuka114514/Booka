package com.example.budgetapp.miuix

import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.R
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.design.Switch
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

@Composable
internal fun OnboardingPageHeader(
    title: String,
    subtitle: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onBackground,
            lineHeight = 32.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            lineHeight = 20.sp
        )
    }
}

@Composable
internal fun OnboardingCard(
    cardColor: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(if (MiuixTheme.isCoui) com.itos.coui.layout.CouiPageDefaults.shape else RoundedCornerShape(20.dp))
            .background(cardColor)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        content()
    }
}

@Composable
internal fun OnboardingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                lineHeight = 16.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
internal fun OnboardingPillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) MiuixTheme.colorScheme.primary
    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val textColor = if (selected) MiuixTheme.colorScheme.onPrimary
    else MiuixTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
internal fun CategoryChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    if (MiuixTheme.isCoui) {
        val couiScheme = com.itos.coui.theme.CouiTheme.colorScheme
        val baseColors = com.itos.coui.chip.CouiChipDefaults.colors(com.itos.coui.theme.CouiTheme.isDark)
        val chipColors = if (selected) {
            baseColors.copy(
                container = couiScheme.accent.copy(alpha = 0.16f),
                content = couiScheme.accentOnSurface
            )
        } else {
            baseColors
        }
        com.itos.coui.chip.Chip(
            onClick = onClick,
            colors = chipColors
        ) {
            com.itos.coui.text.Text(text = label, kind = com.itos.coui.text.CouiTextKind.Chip)
        }
        return
    }
    val bg = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    val borderColor = if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.5f)
    else Color.Transparent
    val textColor = if (selected) MiuixTheme.colorScheme.primary
    else MiuixTheme.colorScheme.onSurfaceVariantSummary

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = textColor
        )
    }
}

@Composable
private fun OnboardingActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                lineHeight = 16.sp
            )
        }
        Text(
            text = "去设置 ›",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.primary
        )
    }
}

/**
 * 第 1 页：欢迎与外观定调
 */
@Composable
internal fun OnboardingPageWelcome(
    cardColor: Color,
    colorMode: Int,
    onSelectColorMode: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .bookaVerticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OnboardingPageHeader(
            title = "欢迎使用记账",
            subtitle = "先挑一个顺眼的配色方案，切换后立即生效，之后也能在设置里随时调整。"
        )

        OnboardingCard(cardColor = cardColor) {
            Text(
                text = "外观与取色",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OnboardingPillOption(
                    label = "跟随系统",
                    selected = colorMode == ThemeConfig.MIUIX_COLOR_SYSTEM,
                    onClick = { onSelectColorMode(ThemeConfig.MIUIX_COLOR_SYSTEM) },
                    modifier = Modifier.weight(1f)
                )
                OnboardingPillOption(
                    label = "浅色",
                    selected = colorMode == ThemeConfig.MIUIX_COLOR_LIGHT,
                    onClick = { onSelectColorMode(ThemeConfig.MIUIX_COLOR_LIGHT) },
                    modifier = Modifier.weight(1f)
                )
                OnboardingPillOption(
                    label = "深色",
                    selected = colorMode == ThemeConfig.MIUIX_COLOR_DARK,
                    onClick = { onSelectColorMode(ThemeConfig.MIUIX_COLOR_DARK) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (!MiuixTheme.isCoui) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OnboardingPillOption(
                        label = "Monet 跟随系统",
                        selected = colorMode == ThemeConfig.MIUIX_COLOR_MONET_SYSTEM,
                        onClick = { onSelectColorMode(ThemeConfig.MIUIX_COLOR_MONET_SYSTEM) },
                        modifier = Modifier.weight(1f)
                    )
                    OnboardingPillOption(
                        label = "Monet 浅色",
                        selected = colorMode == ThemeConfig.MIUIX_COLOR_MONET_LIGHT,
                        onClick = { onSelectColorMode(ThemeConfig.MIUIX_COLOR_MONET_LIGHT) },
                        modifier = Modifier.weight(1f)
                    )
                    OnboardingPillOption(
                        label = "Monet 深色",
                        selected = colorMode == ThemeConfig.MIUIX_COLOR_MONET_DARK,
                        onClick = { onSelectColorMode(ThemeConfig.MIUIX_COLOR_MONET_DARK) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * 第 2 页：预算与常用分类
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingPageBasics(
    cardColor: Color,
    budgetEnabled: Boolean,
    onBudgetChange: (Boolean) -> Unit,
    budgetText: String,
    onBudgetTextChange: (String) -> Unit,
    presetCatEnabled: Boolean,
    onPresetCatChange: (Boolean) -> Unit,
    allExpenseOptions: List<String>,
    selectedExpenseCats: List<String>,
    onToggleExpenseCat: (String) -> Unit,
    allIncomeOptions: List<String>,
    selectedIncomeCats: List<String>,
    onToggleIncomeCat: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .bookaVerticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OnboardingPageHeader(
            title = "预算与常用分类",
            subtitle = "勾选你常用的收支分类，并按需设置每月预算。完成引导后统一保存。"
        )

        OnboardingCard(cardColor = cardColor) {
            OnboardingSwitchRow(
                title = "启用月度总预算",
                subtitle = "在首页与预算页实时跟踪本月剩余可用额度",
                checked = budgetEnabled,
                onCheckedChange = onBudgetChange
            )
            AnimatedVisibility(visible = budgetEnabled) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    TextField(
                        value = budgetText,
                        onValueChange = onBudgetTextChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = "每月预算金额（例如 3000）",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        cornerRadius = 12.dp
                    )
                }
            }
        }

        OnboardingCard(cardColor = cardColor) {
            OnboardingSwitchRow(
                title = "使用预设分类",
                subtitle = "自动为你开启常见支出与收入分类",
                checked = presetCatEnabled,
                onCheckedChange = onPresetCatChange
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "支出分类",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allExpenseOptions.forEach { cat ->
                    CategoryChipItem(
                        label = cat,
                        selected = selectedExpenseCats.contains(cat),
                        onClick = { onToggleExpenseCat(cat) }
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "收入分类",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allIncomeOptions.forEach { cat ->
                    CategoryChipItem(
                        label = cat,
                        selected = selectedIncomeCats.contains(cat),
                        onClick = { onToggleIncomeCat(cat) }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

/**
 * 第 3 页：快捷起航（记账助手、自动记账、导入与云备份）
 */
@Composable
internal fun OnboardingPageReady(
    cardColor: Color,
    aiEnabled: Boolean,
    onAiEnabledChange: (Boolean) -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenAutoTrack: () -> Unit,
    onOpenBackupImport: () -> Unit,
    onOpenWebDav: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .bookaVerticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OnboardingPageHeader(
            title = "准备就绪",
            subtitle = "你可以现在按需开启快捷记账或导入旧账单，也可以直接开始记账，稍后在设置里配置。"
        )

        OnboardingCard(cardColor = cardColor) {
            OnboardingSwitchRow(
                title = "启用 AI 记账助手",
                subtitle = "用自然语言快速记一笔，或从分享文本识别账单",
                checked = aiEnabled,
                onCheckedChange = onAiEnabledChange
            )
            Spacer(Modifier.height(6.dp))
            OnboardingActionRow(
                title = "AI 助手设置",
                subtitle = "配置模型接口与提示偏好",
                onClick = onOpenAiSettings
            )
            OnboardingActionRow(
                title = "自动记账与辅助服务",
                subtitle = "管理无障碍识账与支付渠道规则",
                onClick = onOpenAutoTrack
            )
        }

        OnboardingCard(cardColor = cardColor) {
            OnboardingActionRow(
                title = "导入历史账单",
                subtitle = "支持 ZIP、CSV 及第三方账单导入",
                onClick = onOpenBackupImport
            )
            OnboardingActionRow(
                title = "WebDAV 云备份",
                subtitle = "连接你的云盘自动同步数据",
                onClick = onOpenWebDav
            )
        }
    }
}

@Composable
private fun rememberHeroGradient(): Brush {
    if (MiuixTheme.isCoui) {
        val background = MiuixTheme.colorScheme.background
        return remember(background) { Brush.verticalGradient(listOf(background, background)) }
    }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val colors = if (isDark) {
        listOf(
            Color(0xFF231B1C),
            Color(0xFF221A2B),
            Color(0xFF1A1E2E)
        )
    } else {
        listOf(
            Color(0xFFFDF3EE),
            Color(0xFFF5E6F3),
            Color(0xFFDCE2FA)
        )
    }
    return remember(isDark) { Brush.verticalGradient(colors = colors) }
}

/**
 * 封面「开始」页（Miuix OOBE 风格）
 */
@Composable
internal fun OnboardingPageStart(
    onNext: () -> Unit
) {
    val context = LocalContext.current
    val appIcon = remember(context) {
        runCatching { context.packageManager.getApplicationIcon(context.applicationInfo) }.getOrNull()
    }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val isCoui = MiuixTheme.isCoui
    val titleColor = if (isCoui) MiuixTheme.colorScheme.onSurface else if (isDark) Color(0xFFF2F2F7) else Color(0xFF1C1B1F)
    val buttonBg = if (isCoui) MiuixTheme.colorScheme.primary else if (isDark) Color(0xFF4A4854) else Color(0xFF635F66)
    val arrowColor = if (isCoui) MiuixTheme.colorScheme.onPrimary else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(rememberHeroGradient())
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
                .padding(bottom = 84.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (appIcon != null) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setImageDrawable(appIcon)
                        }
                    },
                    modifier = Modifier.size(84.dp)
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = stringResource(id = R.string.app_name),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                textAlign = TextAlign.Center
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 72.dp)
                .size(64.dp)
                .clip(CircleShape)
                .background(buttonBg)
                .clickable { onNext() },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val w = size.width
                val h = size.height
                val stroke = 2.6.dp.toPx()
                drawLine(
                    color = arrowColor,
                    start = Offset(w * 0.14f, h * 0.5f),
                    end = Offset(w * 0.84f, h * 0.5f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = arrowColor,
                    start = Offset(w * 0.54f, h * 0.22f),
                    end = Offset(w * 0.86f, h * 0.5f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = arrowColor,
                    start = Offset(w * 0.54f, h * 0.78f),
                    end = Offset(w * 0.86f, h * 0.5f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * 收尾「结束」页（Miuix OOBE 风格）
 */
@Composable
internal fun OnboardingPageEnd(
    fromSettings: Boolean,
    onFinish: () -> Unit
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val isCoui = MiuixTheme.isCoui
    val titleColor = if (isCoui) MiuixTheme.colorScheme.onSurface else if (isDark) Color(0xFFF2F2F7) else Color(0xFF1C1B1F)
    val subColor = if (isCoui) MiuixTheme.colorScheme.onSurfaceVariantSummary else if (isDark) Color(0xFFBEBFC8) else Color(0xFF5D5A62)
    val buttonBg = if (isCoui) MiuixTheme.colorScheme.primary else if (isDark) Color(0xFF4A4854) else Color(0xFF635F66)
    val arrowColor = if (isCoui) MiuixTheme.colorScheme.onPrimary else Color.White
    val accent = MiuixTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(rememberHeroGradient())
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
                .padding(bottom = 84.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(34.dp)) {
                    val w = size.width
                    val h = size.height
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * 0.16f, h * 0.52f)
                        lineTo(w * 0.40f, h * 0.76f)
                        lineTo(w * 0.84f, h * 0.26f)
                    }
                    drawPath(
                        path = path,
                        color = accent,
                        style = Stroke(
                            width = 3.4.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = if (fromSettings) "设置已更新" else "一切就绪",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (fromSettings) "轻点下方按钮返回" else "轻点下方按钮，开始记录第一笔",
                fontSize = 14.sp,
                color = subColor,
                textAlign = TextAlign.Center
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 72.dp)
                .size(64.dp)
                .clip(CircleShape)
                .background(buttonBg)
                .clickable { onFinish() },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                val w = size.width
                val h = size.height
                val stroke = 2.6.dp.toPx()
                drawLine(
                    color = arrowColor,
                    start = Offset(w * 0.14f, h * 0.5f),
                    end = Offset(w * 0.84f, h * 0.5f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = arrowColor,
                    start = Offset(w * 0.54f, h * 0.22f),
                    end = Offset(w * 0.86f, h * 0.5f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = arrowColor,
                    start = Offset(w * 0.54f, h * 0.78f),
                    end = Offset(w * 0.86f, h * 0.5f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
