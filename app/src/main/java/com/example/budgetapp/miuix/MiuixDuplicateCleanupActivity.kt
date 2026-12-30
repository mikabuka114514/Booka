package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.SimilarFilter
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.batch.BulkDeleteResult
import com.example.budgetapp.batch.TransactionMergeManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TransactionDedupEngine
import com.example.budgetapp.design.Button
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 疑似重复账单处理页：
 * - 支持开关自动通道防重复记账
 * - 扫描时间窗口支持常用快捷选择与自定义时长（分钟 / 小时 / 天）
 * - 一键处理重复项统一委托给 TransactionDedupEngine.deleteDuplicates（BulkTransactionManager 白名单事务路径）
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
        MiuixOs4SystemBars.apply(this)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                DuplicateCleanupScreen(onBack = { controller.dismiss() })
            }
        }
    }
}

private enum class CustomWindowUnit(
    val label: String,
    val unitMillis: Long,
    val maxValue: Int
) {
    MINUTES("分钟", 60_000L, 43_200),
    HOURS("小时", 60L * 60_000L, 720),
    DAYS("天", 24L * 60L * 60_000L, 30)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DuplicateCleanupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val db = remember { AppDatabase.getDatabase(context) }

    var dedupEnabled by remember { mutableStateOf(TransactionDedupEngine.isDedupEnabled(context)) }
    var windowMillis by remember { mutableLongStateOf(TransactionDedupEngine.getScanWindowMillis(context)) }
    var groups by remember { mutableStateOf<List<TransactionDedupEngine.DuplicateGroup>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var scanToken by remember { mutableIntStateOf(0) }
    var showCleanAllConfirm by remember { mutableStateOf(false) }
    var pendingCleanGroup by remember { mutableStateOf<TransactionDedupEngine.DuplicateGroup?>(null) }
    var pendingMergeGroup by remember { mutableStateOf<TransactionDedupEngine.DuplicateGroup?>(null) }
    var showCustomWindowDialog by remember { mutableStateOf(false) }
    var customInputText by remember { mutableStateOf("10") }
    var customUnit by remember { mutableStateOf(CustomWindowUnit.MINUTES) }

    val quickWindowOptions = remember {
        listOf(
            1L * 60_000L to "1 分钟",
            3L * 60_000L to "3 分钟",
            5L * 60_000L to "5 分钟",
            15L * 60_000L to "15 分钟",
            30L * 60_000L to "30 分钟",
            60L * 60_000L to "1 小时",
            TransactionDedupEngine.WINDOW_SAME_DAY to "同一天"
        )
    }
    val isCustomWindowSelected = quickWindowOptions.none { it.first == windowMillis }

    val updateScanWindow: (Long) -> Unit = { newMillis ->
        val normalized = TransactionDedupEngine.normalizeScanWindowMillis(newMillis)
        windowMillis = normalized
        TransactionDedupEngine.setScanWindowMillis(context, normalized)
    }

    val openCustomWindowDialog: () -> Unit = {
        val current = TransactionDedupEngine.normalizeScanWindowMillis(windowMillis)
        if (current == TransactionDedupEngine.WINDOW_SAME_DAY) {
            customUnit = CustomWindowUnit.MINUTES
            customInputText = "10"
        } else {
            val totalMinutes = current / 60_000L
            val minutesPerDay = 24L * 60L
            when {
                totalMinutes % minutesPerDay == 0L -> {
                    customUnit = CustomWindowUnit.DAYS
                    customInputText = (totalMinutes / minutesPerDay).toString()
                }
                totalMinutes % 60L == 0L -> {
                    customUnit = CustomWindowUnit.HOURS
                    customInputText = (totalMinutes / 60L).toString()
                }
                else -> {
                    customUnit = CustomWindowUnit.MINUTES
                    customInputText = totalMinutes.toString()
                }
            }
        }
        showCustomWindowDialog = true
    }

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
    val exactGroupCount = remember(groups) {
        groups.count { TransactionDedupEngine.isExactDuplicateGroup(it) }
    }
    val normalGroupCount = groups.size - exactGroupCount

    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    val cleanTransactions: (List<Transaction>) -> Unit = { toDelete ->
        if (!cleaning && toDelete.isNotEmpty()) {
            cleaning = true
            TransactionDedupEngine.deleteDuplicates(context, toDelete) { result ->
                cleaning = false
                if (result.deletedCount > 0) {
                    HapticUtils.confirm(hostView)
                } else {
                    HapticUtils.reject(hostView)
                }
                MiuixToastHelper.showShort(context, formatCleanResult(result))
                scanToken++
            }
        }
    }

    val mergeGroup: (TransactionDedupEngine.DuplicateGroup) -> Unit = { group ->
        if (!cleaning && group.transactions.size >= 2) {
            cleaning = true
            TransactionMergeManager.merge(
                context,
                group.transactions.map { it.id },
                TransactionMergeManager.Callback { result ->
                    cleaning = false
                    if (result.success) HapticUtils.confirm(hostView) else HapticUtils.reject(hostView)
                    MiuixToastHelper.showLong(context, result.message)
                    scanToken++
                }
            )
        }
    }

    MiuixAdaptiveScaffold(title = "疑似重复账单处理", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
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
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SimilarFilter, Color(0xFFEF4444)) },
                        checked = dedupEnabled,
                        onCheckedChange = { checked ->
                            dedupEnabled = checked
                            HapticUtils.toggle(hostView, checked)
                            TransactionDedupEngine.setDedupEnabled(context, checked)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "扫描时间窗口")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "当前窗口：${TransactionDedupEngine.formatScanWindowLabel(windowMillis)}",
                                style = MiuixTheme.textStyles.headline2,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "同收支类型且金额一致的账单在该时间窗口内会归为一组",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickWindowOptions.forEach { (presetMillis, label) ->
                                ScanWindowChip(
                                    text = label,
                                    selected = windowMillis == presetMillis,
                                    onClick = {
                                        HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                                        updateScanWindow(presetMillis)
                                    }
                                )
                            }
                            ScanWindowChip(
                                text = if (isCustomWindowSelected) {
                                    "自定义（${TransactionDedupEngine.formatScanWindowLabel(windowMillis)}）"
                                } else {
                                    "自定义…"
                                },
                                selected = isCustomWindowSelected,
                                onClick = {
                                    HapticUtils.tick(hostView, HapticUtils.Scope.TAB_FILTER)
                                    openCustomWindowDialog()
                                }
                            )
                        }
                    }
                }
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
                                    Text(
                                        text = "完全相同的业务内容 $exactGroupCount 组，同账本、同账户、同方向、同金额、同一分钟的普通疑似重复 $normalGroupCount 组。",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !cleaning && !scanning,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        showCleanAllConfirm = true
                                    }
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
                            onCleanGroup = { pendingCleanGroup = group },
                            onMergeGroup = { pendingMergeGroup = group }
                        )
                    }
                }
            }
        }

        if (MiuixTheme.isCoui) {
            CouiConfirmDialog(
                visible = showCleanAllConfirm,
                title = "处理全部推荐重复项",
                message = "将清理 ${removableList.size} 笔疑似重复账单，每组保留 1 笔推荐记录；涉及复杂关联的账单会自动跳过。",
                confirmText = "清理",
                cancelText = "取消",
                isDestructive = true,
                onConfirm = {
                    showCleanAllConfirm = false
                    cleanTransactions(removableList)
                },
                onDismissRequest = { showCleanAllConfirm = false }
            )
        } else {
            WindowDialog(
                show = showCleanAllConfirm,
                title = "处理全部推荐重复项",
                summary = "将清理 ${removableList.size} 笔疑似重复账单，每组保留 1 笔推荐记录；涉及复杂关联的账单会自动跳过。",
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
        }

        val groupToClean = pendingCleanGroup
        val cleanGroupSummary = groupToClean?.let { group ->
            val cleanCount = group.transactions.count { it.id != group.recommendedKeepId }
            "将清理本组 $cleanCount 笔疑似重复账单，保留 1 笔推荐记录；涉及复杂关联的账单会自动跳过。"
        }
        val onConfirmCleanGroup = {
            val target = pendingCleanGroup
            pendingCleanGroup = null
            if (target != null) {
                cleanTransactions(target.transactions.filter { it.id != target.recommendedKeepId })
            }
        }
        if (MiuixTheme.isCoui) {
            CouiConfirmDialog(
                visible = groupToClean != null,
                title = "处理本组疑似重复账单",
                message = cleanGroupSummary,
                confirmText = "清理",
                cancelText = "取消",
                isDestructive = true,
                onConfirm = onConfirmCleanGroup,
                onDismissRequest = { pendingCleanGroup = null }
            )
        } else {
            WindowDialog(
                show = groupToClean != null,
                title = "处理本组疑似重复账单",
                summary = cleanGroupSummary,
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
                        onClick = onConfirmCleanGroup,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val groupToMerge = pendingMergeGroup
        val mergeGroupSummary = groupToMerge?.let { group ->
            "将把本组 ${group.transactions.size} 笔疑似重复账单合并为一笔，金额求和；" +
                "仅同账本、同收支类型、同账户、同币种的简单账单可合并，不满足时会整组跳过。合并后 5 分钟内可在批量编辑页撤销。"
        }
        val onConfirmMergeGroup = {
            val target = pendingMergeGroup
            pendingMergeGroup = null
            if (target != null) mergeGroup(target)
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = groupToMerge != null,
                title = "合并本组疑似重复账单",
                message = mergeGroupSummary,
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { pendingMergeGroup = null },
                            enabled = !cleaning,
                            style = CouiButtonStyle.Secondary
                        ),
                        CouiDialogAction(
                            text = "合并本组",
                            onClick = onConfirmMergeGroup,
                            enabled = !cleaning,
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { if (!cleaning) pendingMergeGroup = null }
            )
        } else {
            WindowDialog(
                show = groupToMerge != null,
                title = "合并本组疑似重复账单",
                summary = mergeGroupSummary,
                onDismissRequest = { if (!cleaning) pendingMergeGroup = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { pendingMergeGroup = null },
                        modifier = Modifier.weight(1f),
                        enabled = !cleaning
                    )
                    TextButton(
                        text = "合并本组",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onConfirmMergeGroup,
                        modifier = Modifier.weight(1f),
                        enabled = !cleaning
                    )
                }
            }
        }

        val units = CustomWindowUnit.entries
        val customWindowBody: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MiuixSlidingTabRow(
                    tabs = units.map { it.label },
                    selectedTabIndex = units.indexOf(customUnit).coerceAtLeast(0),
                    onTabSelected = { index -> customUnit = units[index] }
                )
                TextField(
                    value = customInputText,
                    onValueChange = { raw ->
                        customInputText = raw.filter { it.isDigit() }.take(5)
                    },
                    label = "时长（${customUnit.label}）",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        val onApplyCustomWindow: () -> Unit = {
            val value = customInputText.toIntOrNull()
            if (value == null || value !in 1..customUnit.maxValue) {
                HapticUtils.reject(hostView)
                MiuixToastHelper.showShort(
                    context,
                    "请输入 1–${customUnit.maxValue} ${customUnit.label}之间的整数"
                )
            } else {
                HapticUtils.confirm(hostView)
                showCustomWindowDialog = false
                updateScanWindow(value.toLong() * customUnit.unitMillis)
            }
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = showCustomWindowDialog,
                title = "自定义扫描时间窗口",
                message = "范围 1–${customUnit.maxValue} ${customUnit.label}（最长 30 天）",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { showCustomWindowDialog = false },
                            style = CouiButtonStyle.Secondary
                        ),
                        CouiDialogAction(
                            text = "应用",
                            onClick = onApplyCustomWindow,
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { showCustomWindowDialog = false }
            ) {
                customWindowBody()
            }
        } else {
            WindowDialog(
                show = showCustomWindowDialog,
                title = "自定义扫描时间窗口",
                summary = "范围 1–${customUnit.maxValue} ${customUnit.label}（最长 30 天）",
                onDismissRequest = { showCustomWindowDialog = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    customWindowBody()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { showCustomWindowDialog = false },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "应用",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = onApplyCustomWindow,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanWindowChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    MiuixSelectableChip(text = text, selected = selected, onClick = onClick)
}

@Composable
private fun DuplicateGroupCard(
    group: TransactionDedupEngine.DuplicateGroup,
    fmt: SimpleDateFormat,
    busy: Boolean,
    onCleanGroup: () -> Unit,
    onMergeGroup: () -> Unit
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
                    text = "合并本组",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    enabled = !busy && group.transactions.size >= 2,
                    onClick = onMergeGroup
                )
                TextButton(
                    text = "清理本组",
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
    MiuixTagBadge(
        text = if (isRecommendedKeep) "推荐保留" else "待清理",
        color = contentColor,
        backgroundColor = containerColor,
        cornerRadius = 6.dp,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
        fontSize = 11.sp
    )
}

private fun formatCleanResult(result: BulkDeleteResult): String {
    return if (result.skippedCount > 0) {
        "已清理 ${result.deletedCount} 笔，跳过 ${result.skippedCount} 笔复杂账单"
    } else {
        "已清理 ${result.deletedCount} 笔疑似重复账单"
    }
}