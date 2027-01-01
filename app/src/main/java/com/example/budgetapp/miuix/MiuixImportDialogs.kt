package com.example.budgetapp.miuix

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ai.TransactionDraft
import com.example.budgetapp.database.Transaction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CardDefaults
import com.example.budgetapp.design.Checkbox
import com.example.budgetapp.design.COUI_SHEET_DISMISS_WAIT_MS
import com.example.budgetapp.design.CouiWindowBottomSheetHost
import com.example.budgetapp.design.Switch
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.util.ThemeConfig
import java.util.function.Consumer

/**
 * 账单导入预览（含 AI 全量校对、筛选、单条改分类）/ 完成底部弹窗（Miuix 风格）。
 * 供 Java 页面（SettingsActivity）直接调用。
 */
object MiuixImportDialogs {

    private const val PREVIEW_LIMIT = 8
    private val EXPENSE_COLOR = Color(0xFFEF6C6C)
    private val INCOME_COLOR = Color(0xFF4CAF50)
    private val TRANSFER_COLOR = Color(0xFF64B5F6)
    private val WARN_COLOR = Color(0xFFFFB74D)

    /** 回调给 Java 的 AI 批量校对接口：返回 index(String) -> TransactionDraft */
    interface AiProofreadRunner {
        fun run(records: List<Transaction>, onDone: (Map<String, TransactionDraft>?, String?) -> Unit)

        fun runWithProgress(
            records: List<Transaction>,
            onProgress: (processed: Int, total: Int) -> Unit,
            onDone: (Map<String, TransactionDraft>?, String?) -> Unit
        ) {
            run(records, onDone)
        }
    }

    private enum class PreviewFilter { ALL, MODIFIED, PENDING, DUPLICATE }

    private class PreviewItem(
        val index: Int,
        val transaction: Transaction,
        val originalCategory: String,
        val currentCategory: String,
        val subCategory: String,
        val reason: String = "",
        val aiModified: Boolean = false,
        val manualModified: Boolean = false,
        val needsReview: Boolean = false,
        val suggestedCategory: String = "",
        val suggestedSubCategory: String = "",
        val suggestedReason: String = "",
        val isDuplicate: Boolean = false
    ) {
        val isModified: Boolean get() = aiModified || manualModified
    }

    private fun isDefaultOrEmptyCategory(cat: String?): Boolean {
        val c = cat?.trim().orEmpty()
        return c.isEmpty() || c == "其他" || c == "其它" || c == "未分类" || c == "默认" || c == "其他支出" || c == "其他收入"
    }

    @JvmStatic
    fun showImportPreview(
        activity: Activity,
        sourceName: String,
        records: List<Transaction>?,
        expenseCategories: List<String>?,
        incomeCategories: List<String>?,
        aiProofreadRunner: AiProofreadRunner?,
        onConfirm: Runnable
    ) {
        showImportPreview(
            activity,
            sourceName,
            records,
            expenseCategories,
            incomeCategories,
            aiProofreadRunner,
            Consumer { onConfirm.run() }
        )
    }

    @JvmStatic
    @JvmOverloads
    fun showImportPreview(
        activity: Activity,
        sourceName: String,
        records: List<Transaction>?,
        expenseCategories: List<String>?,
        incomeCategories: List<String>?,
        aiProofreadRunner: AiProofreadRunner?,
        onConfirmWithDedupe: Consumer<Boolean>,
        onCancel: Runnable? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val safeRecords = records.orEmpty()
        val expCats = expenseCategories.orEmpty()
        val incCats = incomeCategories.orEmpty()

        var composeView: ComposeView? = null
        val cv = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    var visible by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    fun dismiss(after: (() -> Unit)? = null) {
                        if (!visible) return
                        visible = false
                        scope.launch {
                            delay(if (ThemeConfig.isCouiMode(activity)) COUI_SHEET_DISMISS_WAIT_MS else 220L)
                            composeView?.let { contentRoot.removeView(it) }
                            after?.invoke()
                        }
                    }

                    LaunchedEffect(Unit) { visible = true }
                    BackHandler(enabled = visible) { dismiss { onCancel?.run() } }

                    ImportBottomSheetOverlay(
                        visible = visible,
                        onDismissRequest = { dismiss { onCancel?.run() } }
                    ) {
                        ImportPreviewContent(
                            sourceName = sourceName,
                            records = safeRecords,
                            expenseCategories = expCats,
                            incomeCategories = incCats,
                            aiProofreadRunner = aiProofreadRunner,
                            onCancel = { dismiss { onCancel?.run() } },
                            onConfirm = { skipDuplicates -> dismiss { onConfirmWithDedupe.accept(skipDuplicates) } }
                        )
                    }
                }
            }
        }
        composeView = cv
        contentRoot.addView(
            cv,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @JvmStatic
    fun showBankPdfDedupeDialog(
        activity: Activity,
        label: String,
        keptCount: Int,
        skippedDups: List<Transaction>,
        onCancel: Runnable?,
        onConfirm: Consumer<List<Transaction>>
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return

        var composeView: ComposeView? = null
        val cv = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    var visible by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    val selected = remember { mutableStateListOf<Boolean>().apply { repeat(skippedDups.size) { add(false) } } }
                    val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT) }
                    val textPrimary = MiuixTheme.colorScheme.onSurface
                    val textSecondary = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    val cardBg = MiuixTheme.colorScheme.surfaceContainerHigh
                    val accent = MiuixTheme.colorScheme.primary

                    fun dismiss(after: (() -> Unit)? = null) {
                        if (!visible) return
                        visible = false
                        scope.launch {
                            delay(if (ThemeConfig.isCouiMode(activity)) COUI_SHEET_DISMISS_WAIT_MS else 220L)
                            composeView?.let { contentRoot.removeView(it) }
                            after?.invoke()
                        }
                    }

                    LaunchedEffect(Unit) { visible = true }
                    BackHandler(enabled = visible) { dismiss { onCancel?.run() } }

                    ImportBottomSheetOverlay(
                        visible = visible,
                        onDismissRequest = { dismiss { onCancel?.run() } }
                    ) {
                        Text(
                            text = "$label - 疑似重复流水",
                            color = textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "已保留 $keptCount 笔新流水。以下 ${skippedDups.size} 笔疑似与第三方支付渠道重复（±1天、同金额、同方向），默认跳过；如需恢复导入请手动勾选：",
                            color = textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .bookaVerticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            skippedDups.forEachIndexed { index, tx ->
                                val isChecked = selected[index]
                                val sign = if (tx.type == 1) "+" else "-"
                                val dateStr = sdf.format(Date(tx.date))
                                val note = tx.note?.trim().orEmpty()
                                val amountColor = if (tx.type == 1) INCOME_COLOR else EXPENSE_COLOR
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cardBg)
                                        .clickable { selected[index] = !isChecked }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        state = if (isChecked) ToggleableState.On else ToggleableState.Off,
                                        onClick = { selected[index] = !isChecked }
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = note.ifEmpty { "未命名流水" },
                                                color = textPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                            )
                                            Text(
                                                text = "$sign${String.format(Locale.ROOT, "%.2f", tx.amount)}",
                                                color = amountColor,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "$dateStr · ±1天内存在同金额同方向的渠道结算流水",
                                            color = textSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SheetActionButton(
                                text = "取消",
                                background = cardBg,
                                textColor = textPrimary,
                                modifier = Modifier.weight(1f),
                                onClick = { dismiss { onCancel?.run() } }
                            )
                            SheetActionButton(
                                text = "下一步：预览账单",
                                background = accent,
                                textColor = MiuixTheme.colorScheme.onPrimary,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val restored = skippedDups.filterIndexed { i, _ -> selected[i] }
                                    dismiss { onConfirm.accept(restored) }
                                }
                            )
                        }
                    }
                }
            }
        }
        composeView = cv
        contentRoot.addView(
            cv,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @JvmStatic
    fun showImportComplete(
        activity: Activity,
        sourceName: String,
        posted: Int,
        assetCount: Int,
        duplicate: Int,
        skipped: Int,
        batchId: Long,
        detailMessage: String?,
        onOpenImportBatches: Runnable?,
        onOpenAssets: Runnable?,
        onOpenLedger: Runnable?
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return

        var composeView: ComposeView? = null
        val cv = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    var visible by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    fun dismiss(after: (() -> Unit)? = null) {
                        if (!visible) return
                        visible = false
                        scope.launch {
                            delay(if (ThemeConfig.isCouiMode(activity)) COUI_SHEET_DISMISS_WAIT_MS else 220L)
                            composeView?.let { contentRoot.removeView(it) }
                            after?.invoke()
                        }
                    }

                    LaunchedEffect(Unit) { visible = true }
                    BackHandler(enabled = visible) { dismiss() }

                    ImportBottomSheetOverlay(
                        visible = visible,
                        onDismissRequest = { dismiss() }
                    ) {
                        ImportCompleteContent(
                            sourceName = sourceName,
                            posted = posted,
                            assetCount = assetCount,
                            duplicate = duplicate,
                            skipped = skipped,
                            batchId = batchId,
                            detailMessage = detailMessage.orEmpty(),
                            onOpenImportBatches = onOpenImportBatches?.let { r -> { dismiss { r.run() } } },
                            onOpenAssets = onOpenAssets?.let { r -> { dismiss { r.run() } } },
                            onClose = { dismiss() },
                            onOpenLedger = { dismiss { onOpenLedger?.run() } }
                        )
                    }
                }
            }
        }
        composeView = cv
        contentRoot.addView(
            cv,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    @Composable
    private fun ImportBottomSheetOverlay(
        visible: Boolean,
        onDismissRequest: () -> Unit,
        content: @Composable () -> Unit
    ) {
        if (MiuixTheme.isCoui) {
            CouiWindowBottomSheetHost(
                visible = visible,
                title = null,
                startAction = null,
                endAction = null,
                allowDismiss = true,
                backgroundColor = null,
                onDismissRequest = onDismissRequest,
                scrollableContent = false,
                content = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        content()
                    }
                }
            )
            return
        }
        val surfaceColor = MiuixTheme.colorScheme.surfaceContainer
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissRequest
                        )
                )
            }
            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(240)) { it / 2 } + fadeIn(tween(180)),
                exit = slideOutVertically(tween(200)) { it / 2 } + fadeOut(tween(160))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(surfaceColor)
                        .navigationBarsPadding()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f))
                    )
                    Spacer(Modifier.height(12.dp))
                    content()
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun ImportPreviewContent(
        sourceName: String,
        records: List<Transaction>,
        expenseCategories: List<String>,
        incomeCategories: List<String>,
        aiProofreadRunner: AiProofreadRunner?,
        onCancel: () -> Unit,
        onConfirm: (Boolean) -> Unit
    ) {
        var skipDuplicates by remember { mutableStateOf(true) }
        val textPrimary = MiuixTheme.colorScheme.onSurface
        val textSecondary = MiuixTheme.colorScheme.onSurfaceVariantSummary
        val cardBg = MiuixTheme.colorScheme.surfaceContainerHigh
        val accent = MiuixTheme.colorScheme.primary

        val importCtx = androidx.compose.ui.platform.LocalContext.current
        val semanticDupEnabled = remember {
            com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
                importCtx,
                com.example.budgetapp.ai.AiFeatureFlags.Feature.SEMANTIC_DEDUP
            )
        }
        val duplicateIndices = remember(records, semanticDupEnabled) {
            if (!semanticDupEnabled || records.size < 2) emptySet()
            else {
                val dups = mutableSetOf<Int>()
                for (i in 0 until records.size - 1) {
                    val rest = records.subList(i + 1, records.size)
                    if (com.example.budgetapp.ai.SemanticDuplicateMatcher
                            .findPotentialDuplicates(listOf(records[i]), rest)
                            .isNotEmpty()
                    ) {
                        dups.add(i)
                    }
                }
                dups
            }
        }
        val semanticDupCount = duplicateIndices.size
        val items = remember(records, duplicateIndices) {
            mutableStateListOf<PreviewItem>().apply {
                records.forEachIndexed { idx, t ->
                    val origCat = t.category?.trim().orEmpty()
                    add(
                        PreviewItem(
                            index = idx,
                            transaction = t,
                            originalCategory = origCat,
                            currentCategory = origCat,
                            subCategory = t.subCategory?.trim().orEmpty(),
                            needsReview = isDefaultOrEmptyCategory(origCat),
                            isDuplicate = idx in duplicateIndices
                        )
                    )
                }
            }
        }

        var filter by remember { mutableStateOf(PreviewFilter.ALL) }
        var aiRunning by remember { mutableStateOf(false) }
        var aiProgressText by remember { mutableStateOf("") }
        var suggestedItemIndex by remember { mutableStateOf<Int?>(null) }
        var aiStatus by remember { mutableStateOf("") }
        var editingItemIndex by remember { mutableStateOf<Int?>(null) }

        val modifiedCount = items.count { it.isModified }
        val pendingCount = items.count { it.needsReview && !it.manualModified }
        val duplicateCount = items.count { it.isDuplicate }

        val filteredItems = when (filter) {
            PreviewFilter.ALL -> items.take(PREVIEW_LIMIT)
            PreviewFilter.MODIFIED -> items.filter { it.isModified }
            PreviewFilter.PENDING -> items.filter { it.needsReview && !it.manualModified }
            PreviewFilter.DUPLICATE -> items.filter { it.isDuplicate }
        }

        val dayFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
        val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
        val grouped = filteredItems.groupBy { item ->
            if (item.transaction.date > 0L) dayFmt.format(Date(item.transaction.date)) else "未知日期"
        }

        // 标题栏
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .clickable(onClick = onCancel)
                    .align(Alignment.CenterStart),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "×", color = textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
            Text(
                text = "导入预览",
                color = textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Spacer(Modifier.height(12.dp))

        // 汇总卡片 + AI 校对按钮
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(14.dp),
            colors = CardDefaults.defaultColors(color = cardBg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "准备导入 ${items.size} 条记录",
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (aiStatus.isNotBlank()) aiStatus
                        else "来源：$sourceName · 点击单条可手动改分类" +
                            if (semanticDupCount > 0) " · 疑似重复 $semanticDupCount 笔" else "",
                        color = textSecondary,
                        fontSize = 12.sp
                    )
                }
                if (aiProofreadRunner != null &&
                    com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
                        importCtx,
                        com.example.budgetapp.ai.AiFeatureFlags.Feature.IMPORT_AI_PROOFREAD
                    )
                ) {
                    Spacer(Modifier.width(8.dp))
                    AiThinkingProcessButton()
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (aiRunning) textSecondary.copy(alpha = 0.25f) else accent.copy(alpha = 0.18f))
                            .clickable(enabled = !aiRunning) {
                                aiRunning = true
                                aiProgressText = ""
                                aiStatus = "AI 正在全量校对分类…"
                                aiProofreadRunner.runWithProgress(
                                    records,
                                    { processed, total ->
                                        if (total > 0) {
                                            val pct = (processed * 100) / total
                                            aiProgressText = "$processed/$total"
                                            aiStatus = "AI 校对中 $processed/$total ($pct%)…"
                                        }
                                    }
                                ) { resultMap, error ->
                                    aiRunning = false
                                    aiProgressText = ""
                                    if (resultMap == null) {
                                        aiStatus = error ?: "AI 校对失败，请稍后重试"
                                    } else {
                                        var changed = 0
                                        var reviewed = 0
                                        for (i in items.indices) {
                                            val item = items[i]
                                            val draft = resultMap[i.toString()] ?: continue
                                            reviewed++
                                            val newCat = draft.category?.trim().orEmpty()
                                            val newSub = draft.subCategory?.trim().orEmpty()
                                            val reason = draft.classificationReason?.trim().orEmpty()
                                            val isChanged = if (!item.manualModified) {
                                                applyAiProofreadDraft(item.transaction, item.currentCategory, draft)
                                            } else {
                                                false
                                            }
                                            if (isChanged) {
                                                changed++
                                                val displayNewCat = newCat.ifEmpty { item.currentCategory }
                                                val displayNewSub = if (newCat.isNotEmpty()) newSub else item.subCategory
                                                items[i] = PreviewItem(
                                                    index = item.index,
                                                    transaction = item.transaction,
                                                    originalCategory = item.originalCategory,
                                                    currentCategory = displayNewCat,
                                                    subCategory = displayNewSub,
                                                    reason = reason,
                                                    aiModified = true,
                                                    manualModified = false,
                                                    needsReview = draft.categoryFallback || draft.confidence < 0.85,
                                                    suggestedCategory = draft.suggestedCategory?.trim().orEmpty(),
                                                    suggestedSubCategory = draft.suggestedSubCategory?.trim().orEmpty(),
                                                    suggestedReason = draft.suggestedCategoryReason?.trim().orEmpty(),
                                                    isDuplicate = item.isDuplicate
                                                )
                                            } else if (draft.categoryFallback || draft.confidence < 0.85 || !draft.suggestedCategory.isNullOrBlank()) {
                                                items[i] = PreviewItem(
                                                    index = item.index,
                                                    transaction = item.transaction,
                                                    originalCategory = item.originalCategory,
                                                    currentCategory = item.currentCategory,
                                                    subCategory = item.subCategory,
                                                    reason = reason,
                                                    aiModified = item.aiModified,
                                                    manualModified = item.manualModified,
                                                    needsReview = true,
                                                    suggestedCategory = draft.suggestedCategory?.trim().orEmpty(),
                                                    suggestedSubCategory = draft.suggestedSubCategory?.trim().orEmpty(),
                                                    suggestedReason = draft.suggestedCategoryReason?.trim().orEmpty(),
                                                    isDuplicate = item.isDuplicate
                                                )
                                            }
                                        }
                                        aiStatus = "已校对 $reviewed 条 · 修改 $changed 条"
                                        if (changed > 0) filter = PreviewFilter.MODIFIED
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (aiRunning) {
                                if (aiProgressText.isNotBlank()) aiProgressText else "校对中…"
                            } else {
                                "AI 校对"
                            },
                            color = if (aiRunning) textSecondary else accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 筛选条
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                text = "全部 (${items.size})",
                selected = filter == PreviewFilter.ALL,
                accent = accent,
                cardBg = cardBg,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { filter = PreviewFilter.ALL }
            )
            FilterChip(
                text = "已修改 ($modifiedCount)",
                selected = filter == PreviewFilter.MODIFIED,
                accent = accent,
                cardBg = cardBg,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { filter = PreviewFilter.MODIFIED }
            )
            FilterChip(
                text = "待处理 ($pendingCount)",
                selected = filter == PreviewFilter.PENDING,
                accent = WARN_COLOR,
                cardBg = cardBg,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                onClick = { filter = PreviewFilter.PENDING }
            )
            if (duplicateCount > 0) {
                FilterChip(
                    text = "重复 ($duplicateCount)",
                    selected = filter == PreviewFilter.DUPLICATE,
                    accent = TRANSFER_COLOR,
                    cardBg = cardBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    onClick = { filter = PreviewFilter.DUPLICATE }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // 预览列表
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .bookaVerticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "当前筛选下暂无记录", color = textSecondary, fontSize = 13.sp)
                }
            } else {
                grouped.forEach { (dateLabel, dayItems) ->
                    Text(
                        text = dateLabel,
                        color = textSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                    )
                    dayItems.forEach { item ->
                        val t = item.transaction
                        val amountColor = when (t.type) {
                            1 -> INCOME_COLOR
                            2 -> TRANSFER_COLOR
                            else -> EXPENSE_COLOR
                        }
                        val sign = when (t.type) {
                            1 -> "+"
                            2 -> ""
                            else -> "-"
                        }
                        val displayCat = item.currentCategory.ifBlank {
                            when (t.type) {
                                1 -> "收入"
                                2 -> "转账"
                                else -> "其他"
                            }
                        }
                        val catText = if (item.isModified && item.originalCategory != item.currentCategory) {
                            "${item.originalCategory.ifBlank { "未分类" }} → $displayCat"
                        } else {
                            displayCat
                        }
                        val desc = listOfNotNull(
                            t.note?.takeIf { it.isNotBlank() },
                            t.remark?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        val timeText = if (t.date > 0L) timeFmt.format(Date(t.date)) else "--:--"

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(cardBg)
                                .clickable { editingItemIndex = item.index }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = catText,
                                        color = if (item.isModified) accent else textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.needsReview && !item.manualModified) {
                                        Spacer(Modifier.width(6.dp))
                                        MiuixTagBadge(
                                            text = "待处理",
                                            color = WARN_COLOR,
                                            backgroundColor = WARN_COLOR.copy(alpha = 0.16f),
                                            cornerRadius = 4.dp,
                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 10.sp
                                        )
                                    }
                                    if (item.isDuplicate) {
                                        Spacer(Modifier.width(6.dp))
                                        MiuixTagBadge(
                                            text = "疑似重复",
                                            color = TRANSFER_COLOR,
                                            backgroundColor = TRANSFER_COLOR.copy(alpha = 0.16f),
                                            cornerRadius = 4.dp,
                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales.let { if (it.isEmpty) java.util.Locale.getDefault() else it[0] }, "%s¥%.2f", sign, t.amount),
                                    color = amountColor,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = timeText, color = textSecondary, fontSize = 12.sp)
                                if (desc.isNotBlank()) {
                                    Text(
                                        text = "  $desc",
                                        color = textSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (item.reason.isNotBlank() && (item.aiModified || item.needsReview)) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "AI：${item.reason}",
                                    color = textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (item.suggestedCategory.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "建议新分类：${item.suggestedCategory}" +
                                        if (item.suggestedSubCategory.isNotBlank()) " / ${item.suggestedSubCategory}" else "" +
                                        " · 点此创建",
                                    color = accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(accent.copy(alpha = 0.12f))
                                        .clickable { suggestedItemIndex = items.indexOf(item) }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 单条分类选择面板
        val targetSuggestedIdx = suggestedItemIndex
        val targetSuggestedItem = if (targetSuggestedIdx != null && targetSuggestedIdx in items.indices) {
            items[targetSuggestedIdx]
        } else {
            null
        }
        MiuixSuggestedCategoryDialog(
            show = targetSuggestedItem != null && targetSuggestedItem.suggestedCategory.isNotBlank(),
            type = targetSuggestedItem?.transaction?.type ?: 0,
            suggestedCategory = targetSuggestedItem?.suggestedCategory.orEmpty(),
            suggestedSubCategory = targetSuggestedItem?.suggestedSubCategory.orEmpty(),
            reason = targetSuggestedItem?.suggestedReason.orEmpty(),
            onDismiss = { suggestedItemIndex = null },
            onCreated = { cat, sub ->
                val idx = suggestedItemIndex
                suggestedItemIndex = null
                if (idx != null && idx in items.indices) {
                    val cur = items[idx]
                    cur.transaction.category = cat
                    cur.transaction.subCategory = sub
                    items[idx] = PreviewItem(
                        index = cur.index,
                        transaction = cur.transaction,
                        originalCategory = cur.originalCategory,
                        currentCategory = cat,
                        subCategory = sub,
                        reason = cur.reason,
                        aiModified = true,
                        manualModified = true,
                        needsReview = false,
                        isDuplicate = cur.isDuplicate
                    )
                }
            }
        )
        editingItemIndex?.let { targetIdx ->
            val target = items.getOrNull(targetIdx)
            if (target != null) {
                val cats = if (target.transaction.type == 1) incomeCategories else expenseCategories
                if (cats.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "选择分类（${target.transaction.note?.ifBlank { "未命名" } ?: "未命名"}）",
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "收起",
                                color = textSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable { editingItemIndex = null }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            cats.forEach { cat ->
                                val selected = cat == target.currentCategory
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) accent else MiuixTheme.colorScheme.surfaceContainer)
                                        .clickable {
                                            target.transaction.category = cat
                                            target.transaction.subCategory = ""
                                            items[targetIdx] = PreviewItem(
                                                index = target.index,
                                                transaction = target.transaction,
                                                originalCategory = target.originalCategory,
                                                currentCategory = cat,
                                                subCategory = "",
                                                reason = target.reason,
                                                aiModified = target.aiModified,
                                                manualModified = true,
                                                needsReview = false,
                                                isDuplicate = target.isDuplicate
                                            )
                                            editingItemIndex = null
                                        }
                                        .padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary else textPrimary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .clickable { skipDuplicates = !skipDuplicates }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "跳过重复账单",
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (skipDuplicates) {
                        if (duplicateCount > 0) "自动过滤重复记录（当前批次疑似重复 $duplicateCount 条）"
                        else "自动过滤与现有流水重复的记录"
                    } else {
                        "全部导入，不自动过滤重复记录"
                    },
                    color = textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
            Switch(
                checked = skipDuplicates,
                onCheckedChange = { skipDuplicates = it }
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetActionButton(
                text = "取消",
                background = cardBg,
                textColor = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = onCancel
            )
            SheetActionButton(
                text = "确认导入",
                background = accent,
                textColor = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.weight(1f),
                onClick = { onConfirm(skipDuplicates) }
            )
        }
    }

    @Composable
    private fun FilterChip(
        text: String,
        selected: Boolean,
        accent: Color,
        cardBg: Color,
        textPrimary: Color,
        textSecondary: Color,
        onClick: () -> Unit
    ) {
        MiuixSelectableChip(
            text = text,
            selected = selected,
            onClick = onClick,
            selectedContainerColor = accent.copy(alpha = 0.2f),
            unselectedContainerColor = cardBg,
            selectedContentColor = accent,
            unselectedContentColor = textSecondary,
            selectedFontWeight = FontWeight.SemiBold,
            textStyle = TextStyle(fontSize = 12.sp),
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        )
    }

    @Composable
    private fun ImportCompleteContent(
        sourceName: String,
        posted: Int,
        assetCount: Int,
        duplicate: Int,
        skipped: Int,
        batchId: Long,
        detailMessage: String,
        onOpenImportBatches: (() -> Unit)?,
        onOpenAssets: (() -> Unit)?,
        onClose: () -> Unit,
        onOpenLedger: () -> Unit
    ) {
        val textPrimary = MiuixTheme.colorScheme.onSurface
        val textSecondary = MiuixTheme.colorScheme.onSurfaceVariantSummary
        val cardBg = MiuixTheme.colorScheme.surfaceContainerHigh
        val accent = MiuixTheme.colorScheme.primary

        Text(
            text = "导入完成",
            color = textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "已从 $sourceName 导入 $posted 条流水",
                color = textPrimary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            if (assetCount > 0) {
                Text(
                    text = "新建付款账户 $assetCount 个",
                    color = textSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
            if (duplicate > 0) {
                Text(
                    text = "$duplicate 条与现有账单重复，已跳过",
                    color = textSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
            if (skipped > 0) {
                Text(
                    text = "$skipped 条无法可靠导入，已单独剔除，可手工补录",
                    color = textSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
            if (batchId > 0) {
                Text(
                    text = "如需撤销本次导入，可到导入记录中删除。",
                    color = textSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            } else if (detailMessage.isNotBlank() && posted == 0 && duplicate == 0 && skipped == 0) {
                Text(
                    text = detailMessage,
                    color = textSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (onOpenImportBatches != null) {
                SheetActionRow(
                    title = "查看导入记录",
                    background = cardBg,
                    textColor = textPrimary,
                    arrowColor = textSecondary,
                    onClick = onOpenImportBatches
                )
            }
            if (onOpenAssets != null) {
                SheetActionRow(
                    title = "核对账户余额",
                    background = cardBg,
                    textColor = textPrimary,
                    arrowColor = textSecondary,
                    onClick = onOpenAssets
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SheetActionButton(
                text = "关闭",
                background = cardBg,
                textColor = textPrimary,
                modifier = Modifier.weight(1f),
                onClick = onClose
            )
            SheetActionButton(
                text = "查看账本",
                background = accent,
                textColor = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.weight(1f),
                onClick = onOpenLedger
            )
        }
    }

    @Composable
    private fun SheetActionRow(
        title: String,
        background: Color,
        textColor: Color,
        arrowColor: Color,
        onClick: () -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(background)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(text = "›", color = arrowColor, fontSize = 20.sp)
        }
    }

    @Composable
    private fun SheetActionButton(
        text: String,
        background: Color,
        textColor: Color,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Box(
            modifier = modifier
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(background)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(text = text, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }

    /**
     * 将 AI 校对结果应用到单条预览交易，返回是否发生实际变更。
     * - 改为转账（type=2 / isTransfer）时同步置位 excludeFromStats 与 excludeFromBudget。
     * - 从“资产互转”（type=2）改回普通收支（type=0/1）时同步清除排除位，避免误清其他来源的排除标记。
     */
    internal fun applyAiProofreadDraft(
        tx: Transaction,
        currentCategory: String,
        draft: TransactionDraft
    ): Boolean {
        val newCat = draft.category?.trim().orEmpty()
        val newSub = draft.subCategory?.trim().orEmpty()
        val isTransfer = draft.type == 2 || draft.isTransfer
        val revertTransfer = !isTransfer &&
            (draft.type == 0 || draft.type == 1) &&
            tx.type == 2 &&
            currentCategory == "资产互转" &&
            newCat.isNotEmpty() &&
            newCat != "资产互转"
        val typeChanged = (isTransfer && tx.type != 2) || revertTransfer
        val isChanged = (newCat.isNotEmpty() && newCat != currentCategory) || typeChanged
        if (!isChanged) return false
        if (newCat.isNotEmpty()) {
            tx.category = newCat
            tx.subCategory = newSub
        }
        if (isTransfer) {
            tx.type = 2
            tx.excludeFromStats = true
            tx.excludeFromBudget = true
        } else if (revertTransfer) {
            tx.type = draft.type
            tx.excludeFromStats = false
            tx.excludeFromBudget = false
        }
        return true
    }
}
