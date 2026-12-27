package com.example.budgetapp.miuix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import top.yukonga.miuix.kmp.basic.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.livedata.observeAsState
import com.example.budgetapp.BackupManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.util.AiCategoryRuleManager
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.LedgerItemScope
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 账本内容隔离（轻量版）：
 * 分类 / 标签 / 商户支持在当前账本内单独隐藏，也支持彻底删除（全账本）；
 * 新建项会绑定到创建时所在账本，并在此以角标展示归属。
 */
@Composable
internal fun MiuixLedgerIsolationScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    var refresh by remember { mutableIntStateOf(0) }
    var kindTab by remember { mutableIntStateOf(0) } // 0=分类 1=标签 2=商户
    var filterMode by remember { mutableIntStateOf(0) } // 0=全部 1=当前账本可用 2=本账本隐藏
    var selected by remember { mutableStateOf(setOf<String>()) }
    var pendingDelete by remember { mutableStateOf(false) }

    val activeLedgerId by viewModel.activeLedgerId.observeAsState(LedgerManager.getActiveLedgerId(context))
    val scopeLedgerId = remember(refresh, activeLedgerId) { LedgerItemScope.activeScopeLedgerId(context) }
    val activeLedgerName = remember(refresh, activeLedgerId, allLedgers) {
        if (activeLedgerId == LedgerManager.TOTAL_LEDGER_ID) {
            "总账本"
        } else {
            LedgerManager.findLedgerName(activeLedgerId, allLedgers).ifBlank { "账本 #$activeLedgerId" }
        }
    }

    fun currentKind() = when (kindTab) {
        1 -> LedgerItemScope.KIND_TAG
        2 -> LedgerItemScope.KIND_MERCHANT
        else -> LedgerItemScope.KIND_EXPENSE_CATEGORY
    }

    val expenseCats = remember(refresh) { CategoryManager.getExpenseCategories(context) }
    val incomeCats = remember(refresh) { CategoryManager.getIncomeCategories(context) }
    val tagCounts = remember(allTransactions, refresh) {
        val counts = LinkedHashMap<String, Int>()
        for (tx in allTransactions) {
            if (!tx.isSettled) continue
            for (tag in TagManager.parseTags(tx.tags)) {
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        for (tag in TagManager.getRecentTags(context)) {
            if (!counts.containsKey(tag)) counts[tag] = 0
        }
        counts
    }
    val merchantKeywords = remember(refresh) {
        AiCategoryRuleManager.getRules(context).mapNotNull { it.keyword?.trim() }
            .filter { it.isNotEmpty() }.distinct()
    }

    val rawItems: List<Pair<String, String>> = when (kindTab) {
        1 -> tagCounts.keys.map { it to (if (tagCounts[it] ?: 0 > 0) "${tagCounts[it]} 笔账单" else "仅常用标签") }
        2 -> merchantKeywords.map { it to "商户/品牌自动分类规则" }
        else -> (expenseCats.map { "支出·$it" to "" } + incomeCats.map { "收入·$it" to "" })
    }

    fun itemKeyFor(tab: Int, display: String): String {
        return when (tab) {
            1 -> display
            2 -> display
            else -> display.substringAfter("·")
        }
    }

    val kind = currentKind()
    val visibleItems = rawItems.filter { (display, _) ->
        val itemKey = itemKeyFor(kindTab, display)
        when (filterMode) {
            1 -> scopeLedgerId > 0L && LedgerItemScope.isAvailableForLedger(context, kind, itemKey, scopeLedgerId)
            2 -> scopeLedgerId > 0L && LedgerItemScope.isHiddenInLedger(context, kind, itemKey, scopeLedgerId)
            else -> true
        }
    }

    MiuixAdaptiveScaffold(title = "账本内容隔离", onBack = onBack) { paddingValues, listState ->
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
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MaterialText(
                            text = if (scopeLedgerId > 0L) "当前账本：$activeLedgerName" else "当前未处于具体账本",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        MaterialText(
                            text = if (scopeLedgerId > 0L) {
                                "可把分类 / 标签 / 商户仅从当前账本隐藏，或彻底删除（全账本）；新建项会绑定到创建时的账本。"
                            } else {
                                "请在底部账本切换中选择一个具体账本后再设置隐藏；总账本视图展示全部内容。"
                            },
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("支出/收入分类", "标签", "商户规则").forEachIndexed { idx, label ->
                        TextButton(
                            text = label,
                            onClick = {
                                kindTab = idx
                                selected = emptySet()
                                filterMode = 0
                            },
                            colors = if (kindTab == idx) ButtonDefaults.textButtonColorsPrimary()
                            else ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("全部", "本账本可用", "本账本已隐藏").forEachIndexed { idx, label ->
                        TextButton(
                            text = label,
                            onClick = { filterMode = idx; selected = emptySet() },
                            colors = if (filterMode == idx) ButtonDefaults.textButtonColorsPrimary()
                            else ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val allKeys = visibleItems.map { itemKeyFor(kindTab, it.first) }.toSet()
                        val allSelected = allKeys.isNotEmpty() && selected.containsAll(allKeys)
                        TextButton(
                            text = if (allSelected) "取消全选" else "全选当前列表",
                            onClick = {
                                selected = if (allSelected) emptySet()
                                else {
                                    // 选中当前列表全部显示项对应的原始键
                                    val keys = visibleItems.map { (display, _) ->
                                        itemKeyFor(kindTab, display)
                                    }.toSet()
                                    keys
                                }
                            }
                        )
                        MaterialText(
                            text = "已选 ${selected.size} 项",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }

            if (visibleItems.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        MaterialText(
                            text = "当前筛选条件下没有项目",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            visibleItems.forEachIndexed { index, (display, subtitle) ->
                                val itemKey = itemKeyFor(kindTab, display)
                                val checked = selected.contains(itemKey)
                                val hidden = scopeLedgerId > 0L &&
                                        LedgerItemScope.isHiddenInLedger(context, kind, itemKey, scopeLedgerId)
                                val origin = LedgerItemScope.getOriginLedgerId(context, kind, itemKey)
                                val badge = when {
                                    hidden -> "本账本已隐藏"
                                    scopeLedgerId > 0L && origin == scopeLedgerId -> "本账本专属"
                                    origin > 0L && origin != scopeLedgerId -> "其他账本（${LedgerManager.findLedgerName(origin, allLedgers).ifBlank { "#$origin" }}）"
                                    else -> "通用"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selected = if (checked) selected - itemKey else selected + itemKey
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MaterialText(
                                        text = if (checked) "已选" else "选择",
                                        fontSize = 12.sp,
                                        color = if (checked) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        MaterialText(
                                            text = display,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        MaterialText(
                                            text = listOf(subtitle, badge).filter { it.isNotBlank() }.joinToString(" · "),
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    if (scopeLedgerId > 0L) {
                                        TextButton(
                                            text = if (hidden) "取消隐藏" else "隐藏",
                                            onClick = {
                                                if (hidden) {
                                                    LedgerItemScope.unhideInLedger(context, kind, itemKey, scopeLedgerId)
                                                } else {
                                                    LedgerItemScope.hideInLedger(context, kind, itemKey, scopeLedgerId)
                                                }
                                                refresh++
                                            }
                                        )
                                    }
                                }
                                if (index < visibleItems.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (scopeLedgerId > 0L) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "隐藏所选",
                                onClick = {
                                    if (selected.isEmpty()) return@TextButton
                                    selected.forEach { key ->
                                        LedgerItemScope.hideInLedger(context, kind, key, scopeLedgerId)
                                    }
                                    selected = emptySet()
                                    refresh++
                                },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "取消隐藏所选",
                                onClick = {
                                    if (selected.isEmpty()) return@TextButton
                                    selected.forEach { key ->
                                        LedgerItemScope.unhideInLedger(context, kind, key, scopeLedgerId)
                                    }
                                    selected = emptySet()
                                    refresh++
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    TextButton(
                        text = "彻底删除所选（全账本）",
                        onClick = {
                            if (selected.isNotEmpty()) pendingDelete = true
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (pendingDelete) {
        WindowDialog(
            show = true,
            title = "彻底删除所选项目？",
            summary = "这会从全账本删除所选的 ${selected.size} 个项目（分类会从分类预设移除，标签会从关联账单移除，商户规则会被删除），不可撤销。",
            onDismissRequest = { pendingDelete = false }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = "取消",
                    onClick = { pendingDelete = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "全账本删除",
                    onClick = {
                        val targets = selected
                        pendingDelete = false
                        selected = emptySet()
                        when (kindTab) {
                            0 -> {
                                val ex = targets.filter { expenseCats.contains(it) }
                                if (ex.isNotEmpty()) {
                                    CategoryManager.saveExpenseCategories(
                                        context, expenseCats.filterNot { targets.contains(it) }
                                    )
                                }
                                val inc = targets.filter { incomeCats.contains(it) }
                                if (inc.isNotEmpty()) {
                                    CategoryManager.saveIncomeCategories(
                                        context, incomeCats.filterNot { targets.contains(it) }
                                    )
                                }
                            }
                            1 -> {
                                val snapshot = allTransactions.filter { tx ->
                                    targets.any { TagManager.hasTag(tx, it) }
                                }
                                AppDatabase.databaseWriteExecutor.execute {
                                    val dao = AppDatabase.getDatabase(context).transactionDao()
                                    for (tx in snapshot) {
                                        val remaining = TagManager.parseTags(tx.tags)
                                            .filterNot { tag -> targets.any { it.equals(tag, ignoreCase = true) } }
                                        tx.tags = TagManager.encodeTags(remaining)
                                        dao.update(tx)
                                    }
                                    targets.forEach { tag ->
                                        TagManager.removeRecentTag(context, tag)
                                        LedgerItemScope.removeFromScope(context, LedgerItemScope.KIND_TAG, tag)
                                    }
                                    BackupManager.triggerAutoUploadIfEnabled(context)
                                }
                            }
                            else -> {
                                val rules = AiCategoryRuleManager.getRules(context)
                                    .filterNot { rule -> targets.contains(rule.keyword?.trim()) }
                                AiCategoryRuleManager.replaceAllRules(context, rules)
                                targets.forEach { kw ->
                                    LedgerItemScope.removeFromScope(context, LedgerItemScope.KIND_MERCHANT, kw)
                                }
                            }
                        }
                        refresh++
                        MiuixToastHelper.showShort(context, "已从全账本删除 ${targets.size} 个项目")
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
