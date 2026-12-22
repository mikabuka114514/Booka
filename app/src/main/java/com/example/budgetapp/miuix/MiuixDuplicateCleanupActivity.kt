package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.TransactionDedupEngine
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 重复账单扫描与清理页：
 * - 支持开关自动通道防重复记账
 * - 按 3 分钟 / 5 分钟 / 同一天扫描历史疑似重复组
 * - 一键清理重复项统一委托给 TransactionDedupEngine.deleteDuplicates（BulkTransactionManager 白名单事务路径）
 */
class MiuixDuplicateCleanupActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixDuplicateCleanupActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixViewStyler.applySystemBars(this)
        setContent { DuplicateCleanupScreen(onBack = { finish() }) }
    }
}

@Composable
private fun DuplicateCleanupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }

    var dedupEnabled by remember { mutableStateOf(TransactionDedupEngine.isDedupEnabled(context)) }
    var windowMillis by remember { mutableLongStateOf(5L * 60_000L) }
    var groups by remember { mutableStateOf<List<TransactionDedupEngine.DuplicateGroup>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var scanToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(windowMillis, scanToken) {
        scanning = true
        AppDatabase.databaseWriteExecutor.execute {
            val all = db.transactionDao().getAllTransactionsSync().orEmpty()
            val found = TransactionDedupEngine.findDuplicateGroups(all, windowMillis)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                groups = found
                scanning = false
            }
        }
    }

    val removableList = remember(groups) {
        groups.flatMap { group ->
            group.transactions.filter { it.id != group.recommendedKeepId }
        }
    }

    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    MiuixAdaptiveScaffold(title = "重复账单清理", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "自动防重复记账",
                        summary = "无障碍自动入库前按时间窗口查重并智能合并字段",
                        checked = dedupEnabled,
                        onCheckedChange = { checked ->
                            dedupEnabled = checked
                            TransactionDedupEngine.setDedupEnabled(context, checked)
                        }
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "扫描时间窗口",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val options = listOf(
                                3L * 60_000L to "3 分钟",
                                5L * 60_000L to "5 分钟",
                                TransactionDedupEngine.WINDOW_SAME_DAY to "同一天"
                            )
                            options.forEach { (ms, label) ->
                                val selected = windowMillis == ms
                                if (selected) {
                                    Button(onClick = { windowMillis = ms }) {
                                        Text(text = label, fontSize = 13.sp)
                                    }
                                } else {
                                    TextButton(
                                        text = label,
                                        onClick = { windowMillis = ms }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (removableList.isNotEmpty()) {
                item {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !cleaning && !scanning,
                        onClick = {
                            cleaning = true
                            TransactionDedupEngine.deleteDuplicates(context, removableList) { result ->
                                cleaning = false
                                val msg = if (result.skippedCount > 0) {
                                    "已清理 ${result.deletedCount} 笔，跳过 ${result.skippedCount} 笔复杂账单"
                                } else {
                                    "已清理 ${result.deletedCount} 笔重复账单"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                scanToken++
                            }
                        }
                    ) {
                        Text(
                            text = if (cleaning) "正在清理..." else "一键清理全部推荐重复项（${removableList.size} 笔）",
                            fontSize = 14.sp
                        )
                    }
                }
            }

            if (scanning) {
                item {
                    Text(
                        text = "正在扫描历史账单...",
                        modifier = Modifier.padding(vertical = 24.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            } else if (groups.isEmpty()) {
                item {
                    Text(
                        text = "当前时间窗口下未发现疑似重复账单",
                        modifier = Modifier.padding(vertical = 24.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            } else {
                items(groups, key = { it.groupKey }) { group ->
                    DuplicateGroupCard(
                        group = group,
                        fmt = fmt,
                        busy = cleaning,
                        onCleanGroup = {
                            val toDelete = group.transactions.filter { it.id != group.recommendedKeepId }
                            cleaning = true
                            TransactionDedupEngine.deleteDuplicates(context, toDelete) { result ->
                                cleaning = false
                                Toast.makeText(
                                    context,
                                    "已清理 ${result.deletedCount} 笔重复账单",
                                    Toast.LENGTH_SHORT
                                ).show()
                                scanToken++
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: TransactionDedupEngine.DuplicateGroup,
    fmt: SimpleDateFormat,
    busy: Boolean,
    onCleanGroup: () -> Unit
) {
    val typeLabel = if (group.type == 1) "收入" else "支出"
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$typeLabel ¥%.2f · ${group.transactions.size} 笔".format(group.amount),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                TextButton(
                    text = "清理本组",
                    enabled = !busy,
                    onClick = onCleanGroup
                )
            }

            group.transactions.forEach { tx ->
                DuplicateTxRow(
                    tx = tx,
                    fmt = fmt,
                    isRecommendedKeep = tx.id == group.recommendedKeepId
                )
            }
        }
    }
}

@Composable
private fun DuplicateTxRow(
    tx: Transaction,
    fmt: SimpleDateFormat,
    isRecommendedKeep: Boolean
) {
    val catText = listOfNotNull(
        tx.category?.takeIf { it.isNotBlank() },
        tx.subCategory?.takeIf { it.isNotBlank() }
    ).joinToString(" / ").ifBlank { "未分类" }
    val desc = tx.remark?.takeIf { it.isNotBlank() }
        ?: tx.note?.takeIf { it.isNotBlank() }
        ?: "无备注"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = (if (isRecommendedKeep) "【保留】" else "【待删】") + "$catText · $desc",
            fontSize = 13.sp,
            fontWeight = if (isRecommendedKeep) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isRecommendedKeep) {
                MiuixTheme.colorScheme.primary
            } else {
                MiuixTheme.colorScheme.onSurface
            }
        )
        Text(
            text = fmt.format(Date(tx.date)),
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}
