package com.example.budgetapp.miuix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ai.AiThinkingStore
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.Surface
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction

/**
 * 可复用的 Miuix「思考过程」按钮与弹窗，用于放在各 AI 调用点旁边。
 * 仅在用户开启「展示思考过程」开关时显示。
 */
@Composable
fun AiThinkingProcessButton(
    scope: String = "default",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val enabled = remember { AiThinkingStore.isShowThinkingProcess(context) }
    if (!enabled) return

    var showDialog by remember { mutableStateOf(false) }
    val latest = remember(showDialog, scope) {
        AiThinkingStore.getLatest(scope) ?: AiThinkingStore.getLatest(null)
    }

    Surface(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(CircleShape)
            .clickable { showDialog = true },
        color = MiuixTheme.colorScheme.surfaceContainerHigh,
        shape = CircleShape
    ) {
        Text(
            text = "思考过程",
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }

    if (MiuixTheme.isCoui) {
        val emptyMsg = "暂无思考过程记录。\n\n请确认已在「AI 记账配置」中开启「允许模型思考」，且当前模型支持返回 reasoning_content 或 <think> 内容。"
        if (latest == null) {
            CouiConfirmDialog(
                visible = showDialog,
                title = "思考过程",
                message = emptyMsg,
                confirmText = "关闭",
                onConfirm = { showDialog = false },
                onDismissRequest = { showDialog = false }
            )
        } else {
            CouiActionDialogHost(
                visible = showDialog,
                title = "思考过程",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "关闭",
                            onClick = { showDialog = false },
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { showDialog = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (latest.model.isNotEmpty()) {
                        Text(
                            text = "模型：${latest.model}",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    Text(
                        text = latest.thinking,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
        return
    }

    WindowDialog(
        show = showDialog,
        title = "思考过程",
        onDismissRequest = { showDialog = false }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .bookaVerticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (latest == null) {
                Text(
                    text = "暂无思考过程记录。\n\n请确认已在「AI 记账配置」中开启「允许模型思考」，且当前模型支持返回 reasoning_content 或 <think> 内容。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                if (latest.model.isNotEmpty()) {
                    Text(
                        text = "模型：${latest.model}",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                Text(
                    text = latest.thinking,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    text = "关闭",
                    onClick = { showDialog = false }
                )
            }
        }
    }
}
