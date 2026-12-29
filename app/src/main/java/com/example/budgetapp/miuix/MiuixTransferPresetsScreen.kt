package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.util.TransferPresetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.function.Consumer

/**
 * 常用转账组合管理设置页：查看、重命名与删除转账页保存的快捷组合。
 * 数据存于 app_prefs 的 transfer_quick_presets_v1_json，随备份同步。
 */
@Composable
internal fun MiuixTransferPresetsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var presets by remember { mutableStateOf(TransferPresetStore.load(context)) }
    var assetNames by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    val isDark = MiuixTheme.isDark

    LaunchedEffect(Unit) {
        assetNames = withContext(Dispatchers.IO) {
            try {
                AppDatabase.getDatabase(context.applicationContext)
                    .assetAccountDao()
                    .getAllAssetsSync()
                    .associate { it.id to it.name }
            } catch (_: Throwable) {
                emptyMap()
            }
        }
    }

    fun refresh() {
        presets = TransferPresetStore.load(context)
    }

    fun assetLabel(id: Int): String = assetNames[id] ?: "账户 #$id"

    fun feeLabel(preset: TransferPresetStore.Preset): String {
        return when {
            preset.rate > 0.0 -> String.format(Locale.CHINA, "费率 %.2f‱", preset.rate)
            preset.fee > 0.0 -> String.format(Locale.CHINA, "手续费 %.2f", preset.fee)
            else -> "无手续费"
        }
    }

    MiuixAdaptiveScaffold(
        title = "常用转账组合",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "transfer_preset_summary") {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "共 ${presets.size} 组常用转账组合",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "在资产互转页点击「保存当前为常用组合」即可添加；组合会保存默认用途与手续费设置，并随备份同步。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
            item(key = "transfer_preset_list") {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (presets.isEmpty()) {
                            Text(
                                text = "还没有常用转账组合，请到资产互转页添加。",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        presets.forEach { preset ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        MiuixTheme.colorScheme.onSurface.copy(
                                            alpha = if (isDark) 0.08f else 0.05f
                                        )
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.name.ifBlank {
                                                "${assetLabel(preset.fromId)} → ${assetLabel(preset.toId)}"
                                            },
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${assetLabel(preset.fromId)} → ${assetLabel(preset.toId)}",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    Text(
                                        text = feeLabel(preset),
                                        fontSize = 11.5.sp,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                }
                                if (preset.note.isNotBlank()) {
                                    Text(
                                        text = "默认用途：${preset.note}",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(
                                        text = "重命名",
                                        onClick = {
                                            val act = context as? android.app.Activity ?: return@TextButton
                                            MiuixDialogHelper.showTextInputDialog(
                                                act,
                                                "重命名常用组合",
                                                "新名称（留空可取消）",
                                                "保存",
                                                "取消",
                                                Consumer { input ->
                                                    val newName = input.trim()
                                                    if (newName.isEmpty() || newName == preset.name) {
                                                        return@Consumer
                                                    }
                                                    TransferPresetStore.rename(context, preset.name, newName)
                                                    refresh()
                                                    MiuixToastHelper.showShort(context, "已重命名为「$newName」")
                                                }
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.textButtonColorsPrimary()
                                    )
                                    TextButton(
                                        text = "删除",
                                        onClick = {
                                            val act = context as? android.app.Activity ?: return@TextButton
                                            MiuixDialogHelper.showConfirmDialog(
                                                activity = act,
                                                title = "删除常用转账组合",
                                                summary = "确定删除「${preset.name}」吗？此操作不影响已保存的账单。",
                                                confirmText = "删除",
                                                cancelText = "取消",
                                                isDestructive = true,
                                                onConfirm = Runnable {
                                                    TransferPresetStore.removeByName(context, preset.name)
                                                    refresh()
                                                    MiuixToastHelper.showShort(context, "已删除常用组合")
                                                }
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.textButtonColorsPrimary()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
