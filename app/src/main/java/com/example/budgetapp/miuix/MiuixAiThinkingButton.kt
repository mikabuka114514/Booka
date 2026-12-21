package com.example.budgetapp.miuix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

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
            .clip(RoundedCornerShape(10.dp))
            .clickable { showDialog = true },
        color = MiuixTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = "思考过程",
            color = MiuixTheme.colorScheme.onSecondaryContainer,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }

    if (showDialog) {
        WindowDialog(
            show = true,
            title = "思考过程",
            onDismissRequest = { showDialog = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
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
}
