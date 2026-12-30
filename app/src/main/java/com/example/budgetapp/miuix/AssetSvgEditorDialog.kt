package com.example.budgetapp.miuix

import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction

/**
 * 资产自定义 SVG 图标编辑弹窗（Miuix 玻璃弹窗）。
 *
 * 全部内容使用 Miuix 原生组件：TextField 输入源码、实时预览卡片与底部 TextButton 操作，
 * 不再使用旧版 XML 卡片（避免在玻璃弹窗内再套一层圆角卡片与自绘蓝色按钮）。
 */
@Composable
fun AssetSvgEditorDialog(
    show: Boolean,
    assetName: String,
    currentSvg: String,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val colors = MiuixTheme.colorScheme

    var svgCode by remember { mutableStateOf(AssetIconHelper.normalizeSvg(currentSvg)) }
    LaunchedEffect(show) {
        if (show) {
            svgCode = AssetIconHelper.normalizeSvg(currentSvg)
        }
    }

    val normalized = svgCode.trim()
    val svgValid = remember(normalized) {
        normalized.isEmpty() || AssetIconHelper.createSvgDrawable(context, normalized) != null
    }

    val previewHeadline = when {
        normalized.isEmpty() -> "未设置图标"
        svgValid -> "预览正常"
        else -> "SVG 解析失败"
    }
    val previewDetail = when {
        normalized.isEmpty() -> "粘贴 SVG 源码后会自动生成预览"
        svgValid -> "图标将按 ${AssetIconHelper.ICON_SIZE_DP}dp 固定尺寸等比显示"
        else -> "请检查代码是否完整，需包含完整的 <svg>…</svg> 标签"
    }
    val summary = if (assetName.isBlank()) {
        "把 SVG 源码粘贴到下方，应用会自动解析并按固定尺寸等比显示。"
    } else {
        "为「$assetName」设置自定义图标，粘贴 SVG 源码后会自动解析并预览。"
    }

    val onOpenIconfont = {
        try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.iconfont.cn/")
            )
            context.startActivity(intent)
        } catch (e: Exception) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(context, "无法打开浏览器")
        }
    }
    val onSaveSvg: () -> Unit = {
        if (normalized.isNotEmpty() &&
            AssetIconHelper.createSvgDrawable(context, normalized) == null
        ) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(context, "SVG 解析失败，请检查代码")
        } else {
            HapticUtils.confirm(hostView)
            onSaved(normalized)
            onDismiss()
        }
    }
    val svgEditorBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 实时预览卡片
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (normalized.isNotEmpty() && svgValid) {
                        AndroidView(
                            factory = { ctx -> ImageView(ctx) },
                            update = { imageView ->
                                AssetIconHelper.bindSvgIcon(imageView, normalized)
                            },
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = previewHeadline,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (normalized.isNotEmpty() && !svgValid) colors.error else colors.onSurface
                    )
                    Text(
                        text = previewDetail,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = colors.onSurfaceVariantSummary
                    )
                }
            }

            TextField(
                value = svgCode,
                onValueChange = { svgCode = it },
                label = "SVG 源码",
                singleLine = false,
                minLines = 4,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = show,
            title = "自定义 SVG 图标",
            message = summary,
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "获取图标",
                        onClick = onOpenIconfont,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "清空",
                        onClick = { svgCode = "" },
                        enabled = svgCode.isNotEmpty(),
                        style = CouiButtonStyle.Secondary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "保存",
                        onClick = onSaveSvg,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = onDismiss
        ) {
            svgEditorBody()
        }
    } else {
        WindowDialog(
            show = show,
            title = "自定义 SVG 图标",
            summary = summary,
            onDismissRequest = onDismiss
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                svgEditorBody()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "获取图标",
                        onClick = onOpenIconfont,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "清空",
                        onClick = { svgCode = "" },
                        enabled = svgCode.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "保存",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onSaveSvg,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}