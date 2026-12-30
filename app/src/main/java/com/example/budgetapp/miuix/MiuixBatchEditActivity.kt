package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.itos.coui.floatingtoolbar.CouiFloatingToolbarItem
import com.itos.coui.floatingtoolbar.FloatingToolbar as CouiFloatingToolbar
import com.itos.coui.icons.CouiIcons
import top.yukonga.miuix.kmp.glass.GlassActionBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.example.budgetapp.batch.BulkDeleteResult
import com.example.budgetapp.batch.BulkEditResult
import com.example.budgetapp.batch.BulkEditSpec
import com.example.budgetapp.batch.BulkTransactionManager
import com.example.budgetapp.batch.BulkUndoResult
import com.example.budgetapp.batch.ReconcileMarkerManager
import com.example.budgetapp.batch.TransactionMergeManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.BatchTransactionExporter
import com.example.budgetapp.util.HapticUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.launch
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.CouiSingleChoiceDialogHost
import com.example.budgetapp.design.Switch
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 交易多选批量编辑页（Miuix / Compose）。
 *
 * - 只展示当前有效账本中 isSettled 的真实交易；不直接访问 Room，全部通过 FinanceViewModel.allTransactions 观察。
 * - 支持本地关键字过滤、全选当前结果 / 清空、逐行点击选择。
 * - 内联“批量修改”表单：五类字段各自独立开关，仅应用启用项。
 * - “删除所选”二次确认后由 BulkTransactionManager 逐笔校验并跳过复杂账单；返回可撤销时展示“撤销删除”。
 */
class MiuixBatchEditActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_INITIAL_ID = "extra_initial_selection_id"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixBatchEditActivity::class.java))
        }

        /** 从明细长按进入时预选被长按的那一笔（若它属于当前有效账本且已结算）。 */
        @JvmStatic
        fun startWithSelection(context: Context, transactionId: Int) {
            context.startActivity(
                Intent(context, MiuixBatchEditActivity::class.java)
                    .putExtra(EXTRA_INITIAL_ID, transactionId)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MiuixOs4SystemBars.apply(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val initialSelectionId = intent.getIntExtra(EXTRA_INITIAL_ID, 0)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                MiuixBatchEditScreen(
                    viewModel = viewModel,
                    onBack = { controller.dismiss() },
                    initialSelectionId = initialSelectionId
                )
            }
        }
    }
}

@Composable
internal fun MiuixBatchEditScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    initialSelectionId: Int = 0
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val appContext = remember { context.applicationContext }
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val showCurrency = remember { prefs.getBoolean("enable_currency", false) }
    val defaultSymbol = remember { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val sym = if (showCurrency) defaultSymbol else ""
    val isDark = MiuixTheme.isDark
    val expenseColor = if (isDark) FinanceColors.GreenDark else FinanceColors.GreenLight
    val incomeColor = if (isDark) FinanceColors.RedDark else FinanceColors.RedLight
    val warningColor = if (isDark) FinanceColors.WarningDark else FinanceColors.WarningLight
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }
    val scope = rememberCoroutineScope()

    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.associateBy { it.id } }

    // 只展示当前有效账本中已结算的真实交易；未结算的预生成账单不进入列表也不可被选中。
    val settledList = remember(allTransactions) {
        allTransactions
            .filter { it.isSettled }
            .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.id })
    }

    var keyword by remember { mutableStateOf("") }
    val trimmedKeyword = keyword.trim()
    val filteredList = remember(settledList, trimmedKeyword) {
        if (trimmedKeyword.isEmpty()) settledList else settledList.filter { matchesKeyword(it, trimmedKeyword) }
    }
    val visibleIds = remember(filteredList) { filteredList.map { it.id }.toSet() }

    var selectedIds by remember {
        mutableStateOf(if (initialSelectionId > 0) setOf(initialSelectionId) else emptySet())
    }
    // 任何时刻只允许操作当前可见（筛选结果内）的交易，避免隐藏筛选结果被误改/误删。
    val effectiveSelectedIds = remember(selectedIds, visibleIds) { selectedIds.intersect(visibleIds) }
    val selectedCount = effectiveSelectedIds.size
    val selectedTransactions = remember(effectiveSelectedIds, settledList) {
        settledList.filter { it.id in effectiveSelectedIds }
    }
    // 关联抵扣仅接受恰好 1 笔可抵扣支出 + 1 笔已入账收入（自动按退款流水金额与原单剩余可抵额取小）
    val refundAssociatePair = remember(selectedTransactions) {
        if (selectedTransactions.size == 2) {
            val expense = selectedTransactions.firstOrNull {
                it.type == 0 && it.isSettled && it.remainingReimbursableAmount > 0.004
            }
            val income = selectedTransactions.firstOrNull { it.type == 1 && it.isSettled }
            if (expense != null && income != null) expense to income else null
        } else null
    }

    var showEditPanel by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var undoAvailable by remember { mutableStateOf(false) }
    var lastDeletedCount by remember { mutableStateOf(0) }
    var mergePreview by remember { mutableStateOf<TransactionMergeManager.MergePreview?>(null) }
    var showMergeConfirm by remember { mutableStateOf(false) }
    var mergeUndoAvailable by remember { mutableStateOf(false) }
    var lastMergedCount by remember { mutableStateOf(0) }

    var editCategoryEnabled by remember { mutableStateOf(false) }
    var editCategory by remember { mutableStateOf("") }
    var editSubCategoryEnabled by remember { mutableStateOf(false) }
    var editSubCategory by remember { mutableStateOf("") }
    var editTagsEnabled by remember { mutableStateOf(false) }
    var editTags by remember { mutableStateOf("") }
    var editRemarkEnabled by remember { mutableStateOf(false) }
    var editRemark by remember { mutableStateOf("") }
    var editExcludeEnabled by remember { mutableStateOf(false) }
    var editExcludeValue by remember { mutableStateOf(false) }
    var editExcludeStatsEnabled by remember { mutableStateOf(false) }
    var editExcludeStatsValue by remember { mutableStateOf(false) }
    var editReconciledEnabled by remember { mutableStateOf(false) }
    var editReconciledValue by remember { mutableStateOf(false) }
    var showMigrateDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var availableLedgers by remember { mutableStateOf<List<LedgerEntity>>(emptyList()) }
    val allSelectedReconciled = remember(selectedTransactions) {
        selectedTransactions.isNotEmpty() && selectedTransactions.all { it.reconciled }
    }
    val allSelectedExcludedStats = remember(selectedTransactions) {
        selectedTransactions.isNotEmpty() && selectedTransactions.all { it.excludeFromStats }
    }
    val allSelectedExcludedBudget = remember(selectedTransactions) {
        selectedTransactions.isNotEmpty() && selectedTransactions.all { it.excludeFromBudget }
    }
    LaunchedEffect(Unit) {
        availableLedgers = withContext(Dispatchers.IO) {
            try {
                AppDatabase.getDatabase(appContext).ledgerDao().getAllLedgersSync()
                    .filter { it.id > 0 && it.type != LedgerEntity.TYPE_AA }
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    // 筛选词或底层数据变化后，自动剔除已不可见的选中项。
    LaunchedEffect(visibleIds) {
        if (selectedIds.any { it !in visibleIds }) {
            selectedIds = selectedIds.filter { it in visibleIds }.toSet()
        }
    }
    LaunchedEffect(selectedCount) {
        if (selectedCount == 0) {
            showEditPanel = false
        }
    }

    fun toggleSelection(id: Int) {
        if (busy) return
        HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun resetEditForm() {
        editCategoryEnabled = false
        editCategory = ""
        editSubCategoryEnabled = false
        editSubCategory = ""
        editTagsEnabled = false
        editTags = ""
        editRemarkEnabled = false
        editRemark = ""
        editExcludeEnabled = false
        editExcludeValue = false
        editExcludeStatsEnabled = false
        editExcludeStatsValue = false
        editReconciledEnabled = false
        editReconciledValue = false
    }

    fun buildEditSpec(): BulkEditSpec? {
        val spec = BulkEditSpec()
        if (editCategoryEnabled) {
            spec.hasCategory = true
            spec.category = editCategory
        }
        if (editSubCategoryEnabled) {
            spec.hasSubCategory = true
            spec.subCategory = editSubCategory
        }
        if (editTagsEnabled) {
            spec.hasTags = true
            spec.tags = editTags
        }
        if (editRemarkEnabled) {
            spec.hasRemark = true
            spec.remark = editRemark
        }
        if (editExcludeEnabled) {
            spec.hasExcludeFromBudget = true
            spec.excludeFromBudget = editExcludeValue
        }
        if (editExcludeStatsEnabled) {
            spec.hasExcludeFromStats = true
            spec.excludeFromStats = editExcludeStatsValue
        }
        if (editReconciledEnabled) {
            spec.hasReconciled = true
            spec.reconciled = editReconciledValue
        }
        val error = spec.validate()
        if (error != null) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, error)
            return null
        }
        return spec
    }

    fun applyEdit() {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要修改的交易")
            return
        }
        val spec = buildEditSpec() ?: return
        val ids = effectiveSelectedIds.toList()
        busy = true
        BulkTransactionManager.applyEdits(
            appContext,
            ids,
            spec,
            BulkTransactionManager.Callback<BulkEditResult> { result ->
                busy = false
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.failedCount == 0 && result.successCount > 0) {
                    HapticUtils.confirm(hostView)
                    selectedIds = emptySet()
                    showEditPanel = false
                    resetEditForm()
                } else {
                    HapticUtils.reject(hostView)
                }
            }
        )
    }

    fun confirmDelete() {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要删除的交易")
            return
        }
        showDeleteConfirm = false
        val ids = effectiveSelectedIds.toList()
        busy = true
        BulkTransactionManager.deleteEligible(
            appContext,
            ids,
            BulkTransactionManager.Callback<BulkDeleteResult> { result ->
                busy = false
                undoAvailable = result.undoAvailable && result.deletedCount > 0
                lastDeletedCount = result.deletedCount
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.failedCount == 0 && result.deletedCount > 0) {
                    HapticUtils.confirm(hostView)
                    selectedIds = emptySet()
                    showEditPanel = false
                } else {
                    HapticUtils.reject(hostView)
                }
            }
        )
    }

    fun performUndo() {
        if (busy) return
        busy = true
        BulkTransactionManager.undoLastDelete(
            appContext,
            BulkTransactionManager.Callback<BulkUndoResult> { result ->
                busy = false
                if (result.success) HapticUtils.confirm(hostView) else HapticUtils.reject(hostView)
                // 无论成功、过期还是 id 冲突，本次尝试后都不再展示旧的撤销入口；消息由 Toast 明确说明。
                undoAvailable = false
                lastDeletedCount = 0
                MiuixToastHelper.showLong(appContext, result.message)
            }
        )
    }

    fun requestMergePreview() {
        if (busy) return
        if (effectiveSelectedIds.size < 2) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请至少选择两笔账单再合并")
            return
        }
        val ids = effectiveSelectedIds.toList()
        busy = true
        TransactionMergeManager.preview(
            appContext,
            ids,
            TransactionMergeManager.Callback { preview ->
                busy = false
                if (preview.ok) {
                    mergePreview = preview
                    showMergeConfirm = true
                } else {
                    HapticUtils.reject(hostView)
                    MiuixToastHelper.showLong(appContext, preview.message)
                }
            }
        )
    }

    fun confirmMerge() {
        if (busy) return
        showMergeConfirm = false
        val ids = effectiveSelectedIds.toList()
        busy = true
        TransactionMergeManager.merge(
            appContext,
            ids,
            TransactionMergeManager.Callback { result ->
                busy = false
                mergeUndoAvailable = result.undoAvailable && result.success
                lastMergedCount = result.mergedCount
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.success) {
                    HapticUtils.confirm(hostView)
                    selectedIds = emptySet()
                    showEditPanel = false
                    mergePreview = null
                } else {
                    HapticUtils.reject(hostView)
                }
            }
        )
    }

    fun markSelectedPendingReimburse() {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要标记的支出账单")
            return
        }
        val ids = effectiveSelectedIds.toList()
        busy = true
        ReconcileMarkerManager.markPendingReimburse(
            appContext,
            ids,
            ReconcileMarkerManager.Callback { result ->
                busy = false
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.success) {
                    HapticUtils.confirm(hostView)
                    selectedIds = emptySet()
                    showEditPanel = false
                } else {
                    HapticUtils.reject(hostView)
                }
            }
        )
    }

    fun toggleReconciled() {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要标记的账单")
            return
        }
        val ids = effectiveSelectedIds.toList()
        val nextValue = !allSelectedReconciled
        busy = true
        ReconcileMarkerManager.setReconciled(
            appContext, ids, nextValue,
            ReconcileMarkerManager.Callback { result ->
                busy = false
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.success) HapticUtils.confirm(hostView) else HapticUtils.reject(hostView)
            }
        )
    }

    fun quickToggleExclude(stats: Boolean) {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要修改的账单")
            return
        }
        val spec = BulkEditSpec()
        if (stats) {
            spec.hasExcludeFromStats = true
            spec.excludeFromStats = !allSelectedExcludedStats
        } else {
            spec.hasExcludeFromBudget = true
            spec.excludeFromBudget = !allSelectedExcludedBudget
        }
        val ids = effectiveSelectedIds.toList()
        busy = true
        BulkTransactionManager.applyEdits(
            appContext, ids, spec,
            BulkTransactionManager.Callback<BulkEditResult> { result ->
                busy = false
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.failedCount == 0 && result.successCount > 0) HapticUtils.confirm(hostView)
                else HapticUtils.reject(hostView)
            }
        )
    }

    fun migrateSelectedTo(targetLedgerId: Long) {
        if (busy) return
        if (effectiveSelectedIds.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要迁移的账单")
            return
        }
        showMigrateDialog = false
        val ids = effectiveSelectedIds.toList()
        busy = true
        BulkTransactionManager.migrateLedger(
            appContext, ids, targetLedgerId,
            BulkTransactionManager.Callback<BulkEditResult> { result ->
                busy = false
                MiuixToastHelper.showLong(appContext, result.message)
                if (result.failedCount == 0 && result.successCount > 0) {
                    HapticUtils.confirm(hostView)
                    selectedIds = emptySet()
                    showEditPanel = false
                } else {
                    HapticUtils.reject(hostView)
                }
            }
        )
    }

    fun exportSelected(mode: Int) {
        if (busy) return
        if (selectedTransactions.isEmpty()) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请先选择要导出的账单")
            return
        }
        showExportDialog = false
        busy = true
        BatchTransactionExporter.export(
            appContext, selectedTransactions, mode,
            object : BatchTransactionExporter.Callback {
                override fun onComplete(success: Boolean, outputPath: String?, message: String?) {
                    busy = false
                    if (success) HapticUtils.confirm(hostView) else HapticUtils.reject(hostView)
                    MiuixToastHelper.showLong(appContext, message ?: if (success) "导出成功" else "导出失败")
                }
            }
        )
    }

    fun associateSelectedRefund() {
        if (busy) return
        val pair = refundAssociatePair
        if (pair == null) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "请选择 1 笔有剩余可抵金额的支出 + 1 笔收入账单")
            return
        }
        val (expense, income) = pair
        val amount = minOf(income.amount, expense.remainingReimbursableAmount)
        if (amount <= 0.004) {
            HapticUtils.reject(hostView)
            MiuixToastHelper.showShort(appContext, "该支出已无可抵扣金额")
            return
        }
        busy = true
        // 统一走 FinanceViewModel.offsetRefundToOriginal：只写原单抵扣，绝不再动资产余额，并把退款收入置为不计统计
        viewModel.offsetRefundToOriginal(expense.id, income.id, amount) { ok ->
            busy = false
            if (ok) {
                HapticUtils.confirm(hostView)
                MiuixToastHelper.showLong(
                    appContext,
                    "已关联抵扣 ${String.format(Locale.CHINA, "%.2f", amount)}，退款收入已设为不计统计"
                )
                selectedIds = emptySet()
                showEditPanel = false
            } else {
                HapticUtils.reject(hostView)
                MiuixToastHelper.showLong(appContext, "关联抵扣失败，请检查原单剩余可抵金额")
            }
        }
    }

    fun performMergeUndo() {
        if (busy) return
        busy = true
        TransactionMergeManager.undoLastMerge(
            appContext,
            TransactionMergeManager.Callback { result ->
                busy = false
                if (result.success) HapticUtils.confirm(hostView) else HapticUtils.reject(hostView)
                mergeUndoAvailable = false
                lastMergedCount = 0
                MiuixToastHelper.showLong(appContext, result.message)
            }
        )
    }

    var showMoreActionsDialog by remember { mutableStateOf(false) }
    val useMiuixGlassActionBar = !MiuixTheme.isCoui
    val useCouiFloatingToolbar = MiuixTheme.isCoui && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val useLegacyActionCard = !useCouiFloatingToolbar && !useMiuixGlassActionBar
    val toolbarItems = if (useCouiFloatingToolbar) {
        listOf(
            CouiFloatingToolbarItem(
                value = "edit",
                label = if (showEditPanel) "收起" else "修改",
                icon = CouiIcons.Outlined.Pen,
                enabled = !busy && selectedCount > 0
            ),
            CouiFloatingToolbarItem(
                value = "reimburse",
                label = "待报销",
                icon = CouiIcons.Outlined.Info,
                enabled = !busy && selectedCount > 0
            ),
            CouiFloatingToolbarItem(
                value = "merge",
                label = "合并",
                icon = CouiIcons.Outlined.LayoutSpliced,
                enabled = !busy && selectedCount >= 2
            ),
            CouiFloatingToolbarItem(
                value = "delete",
                label = "删除",
                icon = CouiIcons.Outlined.Delete,
                enabled = !busy && selectedCount > 0
            ),
            CouiFloatingToolbarItem(
                value = "refund",
                label = "抵扣",
                icon = CouiIcons.Outlined.CloudLink,
                enabled = !busy && refundAssociatePair != null
            ),
            CouiFloatingToolbarItem(
                value = "reconcile",
                label = if (allSelectedReconciled) "取消核对" else "已核对",
                icon = CouiIcons.Outlined.Info,
                enabled = !busy && selectedCount > 0
            ),
            CouiFloatingToolbarItem(
                value = "migrate",
                label = "迁移",
                icon = CouiIcons.Outlined.Pen,
                enabled = !busy && selectedCount > 0
            ),
            CouiFloatingToolbarItem(
                value = "export",
                label = "导出",
                icon = CouiIcons.Outlined.Info,
                enabled = !busy && selectedCount > 0
            )
        )
    } else emptyList()

    val batchListState = rememberLazyListState()
    MiuixAdaptiveScaffold(
        title = "批量编辑",
        onBack = onBack,
        listState = batchListState,
        showAlternateButtons = selectedCount > 0,
        alternateNavigationIcon = {
            MiuixTopBarCircleButton(
                symbol = MiuixIcons.Symbol.Close1,
                contentDescription = "清空选择",
                onClick = {
                    if (!busy) {
                        selectedIds = emptySet()
                        showEditPanel = false
                    }
                },
                modifier = Modifier.padding(start = MiuixTopBarActionEdgePadding)
            )
        },
        alternateActions = {
            MiuixTopBarCircleButton(
                symbol = MiuixIcons.Symbol.SelectAll,
                contentDescription = "全选当前结果",
                onClick = {
                    if (!busy && filteredList.isNotEmpty()) {
                        selectedIds = filteredList.map { it.id }.toSet()
                    }
                },
                modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
            )
        },
        bottomBar = {
            if (useCouiFloatingToolbar) {
                CouiFloatingToolbar(
                    items = toolbarItems,
                    onItemClick = { action ->
                        when (action) {
                            "edit" -> if (!busy && effectiveSelectedIds.isNotEmpty()) {
                                showEditPanel = !showEditPanel
                                if (showEditPanel) {
                                    scope.launch { batchListState.animateScrollToItem(0) }
                                }
                            }
                            "reimburse" -> markSelectedPendingReimburse()
                            "merge" -> requestMergePreview()
                            "delete" -> if (!busy && effectiveSelectedIds.isNotEmpty()) {
                                showDeleteConfirm = true
                            }
                            "refund" -> associateSelectedRefund()
                            "reconcile" -> toggleReconciled()
                            "migrate" -> if (!busy && effectiveSelectedIds.isNotEmpty()) showMigrateDialog = true
                            "export" -> if (!busy && effectiveSelectedIds.isNotEmpty()) showExportDialog = true
                        }
                    },
                    visible = selectedCount > 0
                )
            } else if (useMiuixGlassActionBar) {
                val actionBarBackdrop = LocalMiuixBackdrop.current
                val editIcon = MiuixIcons.Symbol.Edit.toImageVector()
                val okIcon = MiuixIcons.Symbol.Ok.toImageVector()
                val shareIcon = MiuixIcons.Symbol.Share.toImageVector()
                val deleteIcon = MiuixIcons.Symbol.Delete.toImageVector()
                val moreIcon = MiuixIcons.Symbol.More.toImageVector()
                val actionItems = remember(
                    editIcon, okIcon, shareIcon, deleteIcon, moreIcon,
                    showEditPanel, allSelectedReconciled
                ) {
                    listOf(
                        GlassNavigationItem(
                            icon = editIcon,
                            label = if (showEditPanel) "收起" else "修改",
                            contentDescription = if (showEditPanel) "收起修改面板" else "批量修改"
                        ),
                        GlassNavigationItem(
                            icon = okIcon,
                            label = if (allSelectedReconciled) "取消核对" else "已核对",
                            contentDescription = if (allSelectedReconciled) "取消已核对标记" else "标记已核对"
                        ),
                        GlassNavigationItem(
                            icon = shareIcon,
                            label = "导出",
                            contentDescription = "导出所选账单"
                        ),
                        GlassNavigationItem(
                            icon = deleteIcon,
                            label = "删除",
                            contentDescription = "删除所选账单"
                        ),
                        GlassNavigationItem(
                            icon = moreIcon,
                            label = "更多",
                            contentDescription = "更多批量操作"
                        )
                    )
                }
                GlassActionBar(
                    items = actionItems,
                    onAction = { index ->
                        if (busy) return@GlassActionBar
                        when (index) {
                            0 -> if (effectiveSelectedIds.isNotEmpty()) {
                                showEditPanel = !showEditPanel
                                if (showEditPanel) {
                                    scope.launch { batchListState.animateScrollToItem(0) }
                                }
                            }
                            1 -> toggleReconciled()
                            2 -> if (effectiveSelectedIds.isNotEmpty()) showExportDialog = true
                            3 -> if (effectiveSelectedIds.isNotEmpty()) showDeleteConfirm = true
                            4 -> if (effectiveSelectedIds.isNotEmpty()) showMoreActionsDialog = true
                        }
                    },
                    backdrop = actionBarBackdrop,
                    visible = selectedCount > 0,
                    stroke = rememberOs4EdgeStroke(GlassNavigationBarDefaults.stroke())
                )
            }
        }
    ) { paddingValues, listState ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = paddingValues.calculateTopPadding() + 10.dp,
                    bottom = paddingValues.calculateBottomPadding() + 172.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 顶部状态与筛选
                item(key = "summary") {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "已选 $selectedCount / 当前 ${filteredList.size}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "仅展示当前账本中已结算的真实交易 · 共 ${settledList.size} 笔" +
                                    if (trimmedKeyword.isNotEmpty()) " · 筛选结果 ${filteredList.size} 笔" else "",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            TextField(
                                value = keyword,
                                onValueChange = { keyword = it },
                                label = "搜索备注 / 分类 / 金额",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(
                                    text = "全选当前结果",
                                    onClick = {
                                        if (!busy) {
                                            selectedIds = filteredList.map { it.id }.toSet()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy && filteredList.isNotEmpty(),
                                    colors = ButtonDefaults.textButtonColorsPrimary()
                                )
                                TextButton(
                                    text = "清空",
                                    onClick = {
                                        if (!busy) {
                                            selectedIds = emptySet()
                                            showEditPanel = false
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy && selectedCount > 0
                                )
                            }
                        }
                    }
                }

                // 内联批量修改表单
                if (showEditPanel && selectedCount > 0) {
                    item(key = "edit_panel") {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "批量修改（已选 $selectedCount 笔）",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "仅应用已开启的项目；未开启字段保持原样。金额、账户、类型、日期、账本与报销金额不会被修改。批量修改仅作用于已结算的收入/支出交易，其它类型会自动跳过。",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )

                                EditSwitchRow(
                                    title = "分类",
                                    subtitle = "替换一级分类（启用后必填）",
                                    checked = editCategoryEnabled,
                                    onCheckedChange = { editCategoryEnabled = it }
                                )
                                if (editCategoryEnabled) {
                                    TextField(
                                        value = editCategory,
                                        onValueChange = { editCategory = it.replace("\n", "") },
                                        label = "新的一级分类",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                EditSwitchRow(
                                    title = "二级分类",
                                    subtitle = "替换二级分类；留空表示清空",
                                    checked = editSubCategoryEnabled,
                                    onCheckedChange = { editSubCategoryEnabled = it }
                                )
                                if (editSubCategoryEnabled) {
                                    TextField(
                                        value = editSubCategory,
                                        onValueChange = { editSubCategory = it.replace("\n", "") },
                                        label = "新的二级分类（留空清空）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                EditSwitchRow(
                                    title = "标签",
                                    subtitle = "替换场景标签；逗号分隔，无需 #，留空表示清空",
                                    checked = editTagsEnabled,
                                    onCheckedChange = { editTagsEnabled = it }
                                )
                                if (editTagsEnabled) {
                                    TextField(
                                        value = editTags,
                                        onValueChange = { editTags = it.replace("\n", "") },
                                        label = "新标签（如：旅行,摄影；留空清空）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "保存时自动去掉 #、去重并限制为最多 5 个标签。",
                                        fontSize = 11.5.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }

                                EditSwitchRow(
                                    title = "备注",
                                    subtitle = "替换备注文本；留空表示清空（不会自动改动标签）",
                                    checked = editRemarkEnabled,
                                    onCheckedChange = { editRemarkEnabled = it }
                                )
                                if (editRemarkEnabled) {
                                    TextField(
                                        value = editRemark,
                                        onValueChange = { editRemark = it.replace("\n", "") },
                                        label = "新备注（留空清空）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                EditSwitchRow(
                                    title = "不计预算",
                                    subtitle = "设置这些账单是否计入预算",
                                    checked = editExcludeEnabled,
                                    onCheckedChange = { editExcludeEnabled = it }
                                )
                                if (editExcludeEnabled) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "新值：${if (editExcludeValue) "不计入预算" else "计入预算"}",
                                                fontSize = 13.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (editExcludeValue) "所选账单将标记为不计预算" else "所选账单将恢复计入预算",
                                                fontSize = 11.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        Switch(
                                            checked = editExcludeValue,
                                            onCheckedChange = {
                                                HapticUtils.toggle(hostView, it)
                                                editExcludeValue = it
                                            }
                                        )
                                    }
                                }

                                EditSwitchRow(
                                    title = "不计收支统计",
                                    subtitle = "独立于预算标记，不影响资产余额",
                                    checked = editExcludeStatsEnabled,
                                    onCheckedChange = { editExcludeStatsEnabled = it }
                                )
                                if (editExcludeStatsEnabled) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "新值：${if (editExcludeStatsValue) "不计入收支统计" else "计入收支统计"}",
                                                fontSize = 13.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                        Switch(
                                            checked = editExcludeStatsValue,
                                            onCheckedChange = {
                                                HapticUtils.toggle(hostView, it)
                                                editExcludeStatsValue = it
                                            }
                                        )
                                    }
                                }
                                EditSwitchRow(
                                    title = "已核对",
                                    subtitle = "已核对徽章，不影响余额、统计与预算",
                                    checked = editReconciledEnabled,
                                    onCheckedChange = { editReconciledEnabled = it }
                                )
                                if (editReconciledEnabled) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "新值：${if (editReconciledValue) "已核对" else "未核对"}",
                                                fontSize = 13.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                        Switch(
                                            checked = editReconciledValue,
                                            onCheckedChange = {
                                                HapticUtils.toggle(hostView, it)
                                                editReconciledValue = it
                                            }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TextButton(
                                        text = "取消",
                                        onClick = {
                                            if (!busy) {
                                                showEditPanel = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        enabled = !busy
                                    )
                                    TextButton(
                                        text = "应用修改",
                                        onClick = { applyEdit() },
                                        modifier = Modifier.weight(1f),
                                        enabled = !busy,
                                        colors = ButtonDefaults.textButtonColorsPrimary()
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredList.isEmpty()) {
                    item(key = "empty") {
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (settledList.isEmpty()) {
                                        "当前账本暂无可批量编辑的已结算交易"
                                    } else {
                                        "没有匹配「$trimmedKeyword」的交易"
                                    },
                                    fontSize = 14.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                } else {
                    items(items = filteredList, key = { it.id }) { tx ->
                        val isSelected = tx.id in effectiveSelectedIds
                        val assetName = assetMap[tx.assetId]?.name
                        val remark = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
                        val badges = localSkipBadges(tx, assetMap[tx.assetId]?.type)
                        val amountColor = when (tx.type) {
                            1 -> incomeColor
                            0 -> expenseColor
                            else -> MiuixTheme.colorScheme.onSurface
                        }
                        val prefix = when (tx.type) {
                            1 -> "+"
                            0 -> "-"
                            else -> ""
                        }
                        val dateText = remember(tx.date) { dateFmt.format(Date(tx.date)) }
                        val subParts = buildList {
                            add(dateText)
                            add(typeLabel(tx.type))
                            if (!assetName.isNullOrBlank()) add("账户：$assetName")
                            if (tx.originalAmount > tx.amount + 0.004) add("原价 ${"%.2f".format(tx.originalAmount)}")
                            if (remark.isNotEmpty()) add("备注：$remark")
                            if (tx.reconciled) add("已核对")
                        }

                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !busy) { toggleSelection(tx.id) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                SelectionCircle(
                                    selected = isSelected,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Spacer(Modifier.width(11.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = tx.category?.takeIf { it.isNotBlank() } ?: "未分类",
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        val subCategory = tx.subCategory.orEmpty().trim()
                                        if (subCategory.isNotEmpty()) {
                                            Spacer(Modifier.width(6.dp))
                                            MiuixTagBadge(
                                                text = subCategory,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                backgroundColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                                cornerRadius = 6.dp,
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = subParts.joinToString(" · "),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!tx.tags.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "# " + tx.tags.orEmpty(),
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (badges.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = badges.joinToString(" · "),
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = warningColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = String.format(Locale.CHINA, "%s%s%.2f", prefix, sym, tx.amount),
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = amountColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 底部操作栏（Miuix 使用 GlassActionBar，COUI API 34+ 使用 FloatingToolbar，此处仅在撤销/忙碌态或旧 COUI 降级态展示）
            if (useLegacyActionCard || undoAvailable || mergeUndoAvailable || busy) {
            MiuixSubPageCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = paddingValues.calculateBottomPadding() + 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (undoAvailable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "最近删除 $lastDeletedCount 笔，5 分钟内可撤销",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "撤销删除",
                                onClick = { performUndo() },
                                enabled = !busy,
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                    if (mergeUndoAvailable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "最近合并 $lastMergedCount 笔，5 分钟内可撤销",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "撤销合并",
                                onClick = { performMergeUndo() },
                                enabled = !busy,
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                    if (busy) {
                        Text(
                            text = if (undoAvailable || mergeUndoAvailable) "正在撤销，请稍候…" else "正在处理，请稍候…",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (useLegacyActionCard) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(
                            text = if (allSelectedReconciled) "取消核对" else "已核对",
                            onClick = { toggleReconciled() },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "迁移账本",
                            onClick = { if (!busy && selectedCount > 0) showMigrateDialog = true },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "导出所选",
                            onClick = { if (!busy && selectedCount > 0) showExportDialog = true },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(
                            text = if (allSelectedExcludedStats) "计收支" else "不计收支",
                            onClick = { quickToggleExclude(true) },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = if (allSelectedExcludedBudget) "计预算" else "不计预算",
                            onClick = { quickToggleExclude(false) },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "反选",
                            onClick = {
                                if (!busy) {
                                    selectedIds = filteredList.map { it.id }.toSet() - effectiveSelectedIds
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && filteredList.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(
                            text = "标记待报销",
                            onClick = { markSelectedPendingReimburse() },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "关联抵扣",
                            onClick = { associateSelectedRefund() },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && refundAssociatePair != null,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(
                            text = if (showEditPanel) "收起修改" else "批量修改",
                            onClick = {
                                if (!busy) {
                                    if (effectiveSelectedIds.isEmpty()) {
                                        MiuixToastHelper.showShort(appContext, "请先选择要修改的交易")
                                    } else {
                                        showEditPanel = !showEditPanel
                                        if (showEditPanel) {
                                            scope.launch { listState.animateScrollToItem(0) }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "合并所选",
                            onClick = { requestMergePreview() },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount >= 2,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = "删除所选",
                            onClick = {
                                if (!busy) {
                                    if (effectiveSelectedIds.isEmpty()) {
                                        MiuixToastHelper.showShort(appContext, "请先选择要删除的交易")
                                    } else {
                                        showDeleteConfirm = true
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !busy && selectedCount > 0
                        )
                    }
                    }
                }
            }
            }
        }

        // 更多批量操作弹窗（Miuix GlassActionBar 溢出操作）
        val moreActionsBody: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val moreItems = listOf(
                    Triple("合并所选（至少 2 笔）", !busy && selectedCount >= 2) {
                        showMoreActionsDialog = false
                        requestMergePreview()
                    },
                    Triple("迁移账本", !busy && selectedCount > 0) {
                        showMoreActionsDialog = false
                        showMigrateDialog = true
                    },
                    Triple("标记待报销", !busy && selectedCount > 0) {
                        showMoreActionsDialog = false
                        markSelectedPendingReimburse()
                    },
                    Triple("关联抵扣（1 笔支出 + 1 笔收入）", !busy && refundAssociatePair != null) {
                        showMoreActionsDialog = false
                        associateSelectedRefund()
                    },
                    Triple(if (allSelectedExcludedStats) "改为计收支" else "改为不计收支", !busy && selectedCount > 0) {
                        showMoreActionsDialog = false
                        quickToggleExclude(true)
                    },
                    Triple(if (allSelectedExcludedBudget) "改为计预算" else "改为不计预算", !busy && selectedCount > 0) {
                        showMoreActionsDialog = false
                        quickToggleExclude(false)
                    },
                    Triple("反选当前结果", !busy && filteredList.isNotEmpty()) {
                        showMoreActionsDialog = false
                        selectedIds = filteredList.map { it.id }.toSet() - effectiveSelectedIds
                    }
                )
                moreItems.forEach { (label, enabled, action) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .clickable(enabled = enabled, onClick = action)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 14.sp,
                            color = if (enabled) MiuixTheme.colorScheme.onSurface
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = showMoreActionsDialog,
                title = "更多批量操作（已选 $selectedCount 笔）",
                message = "选择要对当前所选账单执行的操作",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { if (!busy) showMoreActionsDialog = false },
                            enabled = !busy,
                            style = CouiButtonStyle.Secondary
                        )
                    )
                ),
                onDismissRequest = { if (!busy) showMoreActionsDialog = false }
            ) {
                moreActionsBody()
            }
        } else {
            WindowDialog(
                show = showMoreActionsDialog,
                title = "更多批量操作（已选 $selectedCount 笔）",
                summary = "选择要对当前所选账单执行的操作",
                onDismissRequest = { if (!busy) showMoreActionsDialog = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    moreActionsBody()
                    TextButton(
                        text = "取消",
                        onClick = { if (!busy) showMoreActionsDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy
                    )
                }
            }
        }

        // 迁移账本弹窗
        if (MiuixTheme.isCoui) {
            if (availableLedgers.isEmpty()) {
                CouiConfirmDialog(
                    visible = showMigrateDialog,
                    title = "迁移到其他账本",
                    message = "暂无可迁移的普通账本。",
                    confirmText = "知道了",
                    onConfirm = { if (!busy) showMigrateDialog = false },
                    onDismissRequest = { if (!busy) showMigrateDialog = false }
                )
            } else {
                CouiSingleChoiceDialogHost(
                    visible = showMigrateDialog,
                    title = "迁移到其他账本",
                    message = "仅修改账单所属账本，不改变金额、资产余额与报销/退款字段",
                    items = availableLedgers.map { ledger ->
                        CouiSingleChoiceItem(
                            value = ledger.id,
                            text = ledger.name + if (ledger.description.isNotBlank()) " · ${ledger.description}" else ""
                        )
                    },
                    selectedValue = -1L,
                    onItemSelected = { ledgerId -> if (!busy) migrateSelectedTo(ledgerId) },
                    onDismissRequest = { if (!busy) showMigrateDialog = false }
                )
            }
        } else {
            WindowDialog(
                show = showMigrateDialog,
                title = "迁移到其他账本",
                summary = "仅修改账单所属账本，不改变金额、资产余额与报销/退款字段",
                onDismissRequest = { if (!busy) showMigrateDialog = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (availableLedgers.isEmpty()) {
                        Text(
                            text = "暂无可迁移的普通账本",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    } else {
                        availableLedgers.forEach { ledger ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable(enabled = !busy) { migrateSelectedTo(ledger.id) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = ledger.name + if (ledger.description.isNotBlank()) " · ${ledger.description}" else "",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    TextButton(
                        text = "取消",
                        onClick = { if (!busy) showMigrateDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy
                    )
                }
            }
        }

        // 导出所选弹窗：合并 Excel / 每笔独立 Excel / 长图小票
        val exportOptions = listOf(
            BatchTransactionExporter.MODE_MERGED_EXCEL to "合并为一个 Excel 文件",
            BatchTransactionExporter.MODE_EACH_EXCEL to "每笔账单生成独立 Excel",
            BatchTransactionExporter.MODE_RECEIPT_IMAGE to "生成长图小票（PNG）"
        )
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = showExportDialog,
                title = "导出所选账单（${selectedTransactions.size} 笔）",
                message = "选择导出格式，文件保存在应用专属文档目录 exports 下",
                actionRows = exportOptions.map { (mode, label) ->
                    listOf(
                        CouiDialogAction(
                            text = label,
                            onClick = { exportSelected(mode) },
                            enabled = !busy,
                            style = CouiButtonStyle.Primary
                        )
                    )
                } + listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { if (!busy) showExportDialog = false },
                            enabled = !busy,
                            style = CouiButtonStyle.Secondary
                        )
                    )
                ),
                onDismissRequest = { if (!busy) showExportDialog = false }
            )
        } else {
            WindowDialog(
                show = showExportDialog,
                title = "导出所选账单（${selectedTransactions.size} 笔）",
                summary = "选择导出格式，文件保存在应用专属文档目录 exports 下",
                onDismissRequest = { if (!busy) showExportDialog = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    exportOptions.forEach { (mode, label) ->
                        TextButton(
                            text = label,
                            onClick = { exportSelected(mode) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                    TextButton(
                        text = "取消",
                        onClick = { if (!busy) showExportDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy
                    )
                }
            }
        }

        // 合并确认预览弹窗：展示合并后的金额、分类、时间与字段合并规则
        val preview = mergePreview
        var lastMergePreview by remember { mutableStateOf(preview) }
        if (preview != null) lastMergePreview = preview
        val activePreview = preview ?: lastMergePreview
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = showMergeConfirm && preview != null,
                title = "确认合并所选账单？",
                message = activePreview?.message ?: "",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { showMergeConfirm = false },
                            enabled = !busy,
                            style = CouiButtonStyle.Secondary
                        ),
                        CouiDialogAction(
                            text = "确认合并",
                            onClick = { confirmMerge() },
                            enabled = !busy,
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { if (!busy) showMergeConfirm = false },
                content = if (activePreview != null) {
                    {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "合并后：${if (activePreview.type == 1) "收入" else "支出"} " +
                                    String.format(Locale.CHINA, "%s%.2f", sym, activePreview.mergedAmount) +
                                    " · 分类「${activePreview.category.ifBlank { "未分类" }}」" +
                                    (if (activePreview.subCategory.isNotBlank()) " / ${activePreview.subCategory}" else ""),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "时间取最新一笔（${dateFmt.format(Date(activePreview.date))}），标签取并集（最多 5 个），备注去重拼接；" +
                                    "其它账单会被删除并新增一笔合并账单，同一账户的资产余额净变化为 0。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (activePreview.tags.isNotBlank()) {
                                Text(
                                    text = "合并后标签：${activePreview.tags}",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            if (activePreview.remark.isNotBlank()) {
                                Text(
                                    text = "合并后备注：${activePreview.remark}",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Text(
                                text = "仅同账本、同收支类型、同账户、同币种且未关联报销/退款/报销单/大件/存钱计划的简单账单可合并；" +
                                    "合并后 5 分钟内可撤销。",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else null
            )
        } else {
            WindowDialog(
                show = showMergeConfirm && preview != null,
                title = "确认合并所选账单？",
                summary = preview?.message ?: "",
                onDismissRequest = {
                    if (!busy) {
                        showMergeConfirm = false
                    }
                }
            ) {
                if (preview != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "合并后：${if (preview.type == 1) "收入" else "支出"} " +
                                String.format(Locale.CHINA, "%s%.2f", sym, preview.mergedAmount) +
                                " · 分类「${preview.category.ifBlank { "未分类" }}」" +
                                (if (preview.subCategory.isNotBlank()) " / ${preview.subCategory}" else ""),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "时间取最新一笔（${dateFmt.format(Date(preview.date))}），标签取并集（最多 5 个），备注去重拼接；" +
                                "其它账单会被删除并新增一笔合并账单，同一账户的资产余额净变化为 0。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (preview.tags.isNotBlank()) {
                            Text(
                                text = "合并后标签：${preview.tags}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        if (preview.remark.isNotBlank()) {
                            Text(
                                text = "合并后备注：${preview.remark}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Text(
                            text = "仅同账本、同收支类型、同账户、同币种且未关联报销/退款/报销单/大件/存钱计划的简单账单可合并；" +
                                "合并后 5 分钟内可撤销。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                text = "取消",
                                onClick = { showMergeConfirm = false },
                                modifier = Modifier.weight(1f),
                                enabled = !busy
                            )
                            TextButton(
                                text = "确认合并",
                                onClick = { confirmMerge() },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            }
        }

        // 二次确认删除弹窗
        if (MiuixTheme.isCoui) {
            val destructiveColors = CouiButtonDefaults.secondaryColors().copy(
                content = MiuixTheme.colorScheme.error,
                disabledContent = MiuixTheme.colorScheme.error.copy(alpha = 0.38f)
            )
            CouiActionDialogHost(
                visible = showDeleteConfirm,
                title = "确认删除所选账单？",
                message = "仅简单收支且未报销/未退款的账单会被删除，其余自动跳过",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { showDeleteConfirm = false },
                            enabled = !busy,
                            style = CouiButtonStyle.Secondary
                        ),
                        CouiDialogAction(
                            text = "确认删除",
                            onClick = { confirmDelete() },
                            enabled = !busy,
                            style = CouiButtonStyle.Secondary,
                            colors = destructiveColors
                        )
                    )
                ),
                onDismissRequest = { if (!busy) showDeleteConfirm = false }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "本次已选 $selectedCount 笔。删除时会逐笔重新校验：未结算、转账/借还、已报销/已退款、周期记账、按月摊销、已关联大件或存钱计划、涉及理财/分期账户等复杂账单会被自动跳过，不可删除的原因会在结果中提示。",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "删除后 5 分钟内可撤销最近一次成功删除；若原账单 ID 已被占用或关联账户状态已变化，将放弃整批撤销并提示。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            WindowDialog(
                show = showDeleteConfirm,
                title = "确认删除所选账单？",
                summary = "仅简单收支且未报销/未退款的账单会被删除，其余自动跳过",
                onDismissRequest = {
                    if (!busy) {
                        showDeleteConfirm = false
                    }
                }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "本次已选 $selectedCount 笔。删除时会逐笔重新校验：未结算、转账/借还、已报销/已退款、周期记账、按月摊销、已关联大件或存钱计划、涉及理财/分期账户等复杂账单会被自动跳过，不可删除的原因会在结果中提示。",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "删除后 5 分钟内可撤销最近一次成功删除；若原账单 ID 已被占用或关联账户状态已变化，将放弃整批撤销并提示。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { showDeleteConfirm = false },
                            modifier = Modifier.weight(1f),
                            enabled = !busy
                        )
                        TextButton(
                            text = "确认删除",
                            onClick = { confirmDelete() },
                            modifier = Modifier.weight(1f),
                            enabled = !busy,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = {
                HapticUtils.toggle(hostView, it)
                onCheckedChange(it)
            }
        )
    }
}

@Composable
private fun SelectionCircle(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(shape)
            .background(if (selected) MiuixTheme.colorScheme.primary else Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Text(
                text = "✓",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

private fun matchesKeyword(tx: Transaction, query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    val remark = ThemeConfig.extractEditableRemark(tx.note, tx.remark).orEmpty()
    val amount2 = String.format(Locale.CHINA, "%.2f", tx.amount)
    val amountGrouped = String.format(Locale.CHINA, "%,.2f", tx.amount)
    return tx.category.orEmpty().contains(q, ignoreCase = true) ||
        tx.subCategory.orEmpty().contains(q, ignoreCase = true) ||
        remark.contains(q, ignoreCase = true) ||
        tx.note.orEmpty().contains(q, ignoreCase = true) ||
        tx.remark.orEmpty().contains(q, ignoreCase = true) ||
        tx.tags.orEmpty().contains(q, ignoreCase = true) ||
        amount2.contains(q, ignoreCase = true) ||
        amountGrouped.contains(q, ignoreCase = true) ||
        tx.amount.toString().contains(q, ignoreCase = true)
}

private fun typeLabel(type: Int): String = when (type) {
    0 -> "支出"
    1 -> "收入"
    2 -> "转账"
    3 -> "负债借入"
    4 -> "借出"
    else -> "其他($type)"
}

/**
 * 仅用于列表提示的本地可判定跳过标记；最终是否可删仍以 Manager 在事务内重新读取和校验的结果为准。
 */
private fun localSkipBadges(tx: Transaction, linkedAssetType: Int?): List<String> {
    val badges = mutableListOf<String>()
    if (tx.type != 0 && tx.type != 1) {
        badges.add("转账/借还·批量操作跳过")
        return badges
    }
    if (tx.reimburseStatus == Transaction.REIMBURSE_DONE || tx.reimbursedAmount > 0.004) {
        badges.add("已报销/已退款·删除跳过")
    }
    if (tx.reimburseStatus != Transaction.REIMBURSE_NONE &&
        tx.reimburseStatus != Transaction.REIMBURSE_PENDING &&
        tx.reimburseStatus != Transaction.REIMBURSE_DONE
    ) {
        badges.add("报销状态异常·删除跳过")
    }
    if (tx.recurringRuleId > 0) {
        badges.add("周期账单·删除跳过")
    }
    if (tx.type == 0 && tx.amortizeMonths >= 2) {
        badges.add("按月摊销·删除跳过")
    }
    if (tx.assetId != 0 && linkedAssetType != null && linkedAssetType !in 0..2) {
        badges.add("理财/分期账户·删除跳过")
    }
    return badges
}
