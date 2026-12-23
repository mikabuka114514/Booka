package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.budgetapp.batch.BulkDeleteResult
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.TransactionDedupEngine
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 重复账单扫描与清理页：
 * - 支持开关自动通道防重复记账
 * - 按 3 分钟 / 5 分钟 / 同一天扫描历史疑似重复组（Miuix 分段切换）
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
    var showCleanAllConfirm by remember { mutableStateOf(false) }
    var pendingCleanGroup by remember { mutableStateOf<TransactionDedupEngine.DuplicateGroup?>(null) }

    val windowOptions = remember {
        listOf(
            3L * 60_000L to "3 分钟",
            5L * 60_000L to "5 分钟",
            TransactionDedupEngine.WINDOW_SAME_DAY to "同一天"
        )
    }
    val selectedWindowIndex = windowOptions.indexOfFirst { it.first == windowMillis }.coerceAtLeast(0)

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

    val cleanTransactions: (List<Transaction>) -> Unit = { toDelete ->
        if (!cleaning && toDelete.isNotEmpty()) {
            cleaning = true
            TransactionDedupEngine.deleteDuplicates(context, toDelete) { result ->
                cleaning = false
                MiuixToastHelper.showShort(context, formatCleanResult(result))
                scanToken++
            }
        }
    }

    MiuixAdaptiveScaffold(title = "重复账单清理", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "自动防重复")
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
                SmallTitle(text = "扫描时间窗口")
                MiuixSlidingTabRow(
                    tabs = windowOptions.map { it.second },
                    selectedTabIndex = selectedWindowIndex,
                    onTabSelected = { index -> windowMillis = windowOptions[index].first }
                )
            }

            when {
                scanning -> item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "正在扫描历史账单…",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }

                groups.isEmpty() -> item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "当前时间窗口下未发现疑似重复账单",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }

                else -> {
                    item {
                        SmallTitle(text = "扫描结果")
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "发现 ${groups.size} 组疑似重复",
                                        style = MiuixTheme.textStyles.headline1,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "推荐保留 ${groups.size} 笔，可清理 ${removableList.size} 笔",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !cleaning && !scanning,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    onClick = { showCleanAllConfirm = true }
                                ) {
                                    Text(
                                        text = if (cleaning) "正在清理…" else "一键清理全部推荐重复项（${removableList.size} 笔）",
                                        style = MiuixTheme.textStyles.button
                                    )
                                }
                            }
                        }
                    }

                    items(groups, key = { it.groupKey }) { group ->
                        DuplicateGroupCard(
                            group = group,
                            fmt = fmt,
                            busy = cleaning,
                            onCleanGroup = { pendingCleanGroup = group }
                        )
                    }
                }
            }
        }

        WindowDialog(
            show = showCleanAllConfirm,
            title = "清理全部推荐重复项",
            summary = "将清理 ${removableList.size} 笔重复账单，每组保留 1 笔推荐记录；涉及复杂关联的账单会自动跳过。",
            onDismissRequest = { showCleanAllConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showCleanAllConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "清理",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        showCleanAllConfirm = false
                        cleanTransactions(removableList)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val groupToClean = pendingCleanGroup
        WindowDialog(
            show = groupToClean != null,
            title = "清理本组重复账单",
            summary = groupToClean?.let { group ->
                val cleanCount = group.transactions.count { it.id != group.recommendedKeepId }
                "将清理本组 $cleanCount 笔重复账单，保留 1 笔推荐记录；涉及复杂关联的账单会自动跳过。"
            },
            onDismissRequest = { pendingCleanGroup = null }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { pendingCleanGroup = null },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "清理",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val target = pendingCleanGroup
                        pendingCleanGroup = null
                        if (target != null) {
                            cleanTransactions(target.transactions.filter { it.id != target.recommendedKeepId })
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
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
    val cleanCount = group.transactions.count { it.id != group.recommendedKeepId }
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "$typeLabel ¥%.2f".format(Locale.CHINA, group.amount),
                        style = MiuixTheme.textStyles.headline1,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "共 ${group.transactions.size} 笔 · 建议清理 $cleanCount 笔",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                TextButton(
                    text = "清理本组",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    enabled = !busy,
                    onClick = onCleanGroup
                )
            }

            group.transactions.forEach { tx ->
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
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

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = catText,
                style = MiuixTheme.textStyles.headline2,
                color = MiuixTheme.colorScheme.onSurface
            )
            // 备注/单号等描述完整换行展示，不做单行省略（不折叠）
            Text(
                text = desc,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Text(
                text = fmt.format(Date(tx.date)),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        DuplicateStatusTag(isRecommendedKeep = isRecommendedKeep)
    }
}

@Composable
private fun DuplicateStatusTag(isRecommendedKeep: Boolean) {
    val containerColor = if (isRecommendedKeep) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MiuixTheme.colorScheme.error.copy(alpha = 0.12f)
    }
    val contentColor = if (isRecommendedKeep) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.error
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = if (isRecommendedKeep) "推荐保留" else "待清理",
            style = MiuixTheme.textStyles.footnote2,
            color = contentColor
        )
    }
}

private fun formatCleanResult(result: BulkDeleteResult): String {
    return if (result.skippedCount > 0) {
        "已清理 ${result.deletedCount} 笔，跳过 ${result.skippedCount} 笔复杂账单"
    } else {
        "已清理 ${result.deletedCount} 笔重复账单"
    }
}