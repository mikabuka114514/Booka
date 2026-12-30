package com.example.budgetapp.miuix.record

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixTagBadge
import com.example.budgetapp.miuix.MiuixToastHelper
import com.example.budgetapp.miuix.MiuixTopBarActionIconSize
import com.example.budgetapp.miuix.WindowBottomSheet
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.sheet.CouiSheetButton
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.bookaVerticalScroll
import com.example.budgetapp.refund.RefundMatchEngine
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.GlassDialogButton
import com.example.budgetapp.design.GlassDialogButtonRole
import com.example.budgetapp.design.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import com.example.budgetapp.design.LocalContentColor
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 「账单详情」底部弹窗（记账页点击账单后展示，替代直接进入编辑页）。
 *
 * 遵循 Miuix 规范：MiuixSubPageCard 承载卡片、MiuixTheme.textStyles 字阶、
 * 状态标签使用 12% 底色 + 6dp 圆角、玻璃弹窗上的操作按钮使用官方 GlassDialogButton、
 * 危险操作走 WindowDialog 确认、Toast 使用 MiuixToastHelper；描述类文本完整换行，不做单行省略折叠。
 */
@Composable
internal fun MiuixBillDetailSheet(
    bill: Transaction?,
    asset: AssetAccount?,
    ledgerName: String?,
    viewModel: FinanceViewModel,
    onDismiss: () -> Unit,
    onEdit: (Transaction) -> Unit,
    onOpenDay: (Transaction) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isDark = MiuixTheme.isDark
    val colors = MiuixTheme.colorScheme

    // 关闭动画期间保留最后一份内容，避免弹窗先变空再收起。
    var cachedBill by remember { mutableStateOf<Transaction?>(null) }
    if (bill != null) cachedBill = bill
    val tx = bill ?: cachedBill
    var cachedAsset by remember { mutableStateOf<AssetAccount?>(null) }
    if (asset != null) cachedAsset = asset
    val shownAsset = asset ?: cachedAsset

    var showDeleteConfirm by remember { mutableStateOf(false) }
    // 【退款关联】收入类账单（退款/押金退回）自动找近 90 天疑似原单，只做提示与手动抵扣
    var refundCandidates by remember { mutableStateOf<List<RefundMatchEngine.Candidate>>(emptyList()) }
    var refundOffsetTarget by remember { mutableStateOf<RefundMatchEngine.Candidate?>(null) }
    LaunchedEffect(tx?.id, tx?.type, tx?.amount, tx?.note, tx?.remark) {
        val current = tx
        refundCandidates = emptyList()
        if (current == null || current.amount <= 0.0 || !looksLikeRefund(current)) return@LaunchedEffect
        if (!com.example.budgetapp.util.AssistantConfig(context).isRefundMatchHintEnabled()) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) {
            runCatching {
                val dao = AppDatabase.getDatabase(context.applicationContext).transactionDao()
                RefundMatchEngine.findCandidates(
                    current.amount,
                    current.note,
                    current.remark,
                    current.date,
                    dao.getRefundCandidateExpensesSync(
                        current.date - RefundMatchEngine.WINDOW_MS,
                        current.date + RefundMatchEngine.FORWARD_TOLERANCE_MS
                    ).orEmpty()
                ).filter { it.expense.id != current.id }
            }.getOrDefault(emptyList())
        }
        refundCandidates = found
    }

    WindowBottomSheet(
        show = bill != null,
        title = "账单详情",
        backgroundColor = if (isDark) Color.Black else null,
        leadingButton = CouiSheetButton(
            onClick = {
                HapticUtils.tap(hostView)
                onDismiss()
            },
            icon = {
                CouiIcon(
                    imageVector = CouiIcons.Outlined.Close,
                    contentDescription = "关闭"
                )
            },
            enabled = bill != null
        ),
        startAction = {
            // 使用官方 GlassIconButton：在 GlassBottomSheet 标题栏内自动继承抽屉的玻璃材质、44dp 尺寸与按压反馈
            GlassIconButton(
                onClick = {
                    HapticUtils.tap(hostView)
                    onDismiss()
                }
            ) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Close1,
                    contentDescription = "关闭",
                    modifier = Modifier.size(MiuixTopBarActionIconSize),
                    tint = colors.onSurface
                )
            }
        },
        onDismissRequest = onDismiss
    ) {
        if (tx != null) {
            BillDetailBody(
                tx = tx,
                asset = shownAsset,
                ledgerName = ledgerName,
                refundCandidates = refundCandidates,
                onOffsetRefund = { candidate -> refundOffsetTarget = candidate },
                onEdit = { onEdit(tx) },
                onCopy = {
                    HapticUtils.confirm(hostView)
                    val cloned = cloneTransaction(tx).apply {
                        id = 0
                        isSettled = true
                        recurringRuleId = 0
                        scheduledExecuteTime = 0L
                        reimburseStatus = Transaction.REIMBURSE_NONE
                        reimbursedAmount = 0.0
                        reimburseTime = 0L
                        reimburseAssetId = 0
                        transferBalanceApplied = false
                    }
                    viewModel.addTransactionWithAssetSync(cloned) { ok ->
                        if (ok == true) {
                            MiuixToastHelper.showShort(context, "已复制账单")
                            onDismiss()
                        }
                    }
                },
                onToggleReimburse = {
                    HapticUtils.tap(hostView)
                    val updated = cloneTransaction(tx)
                    val wasPending = tx.reimburseStatus == Transaction.REIMBURSE_PENDING
                    updated.reimburseStatus = when {
                        wasPending -> if (tx.reimbursedAmount > 0.004) {
                            Transaction.REIMBURSE_DONE
                        } else {
                            Transaction.REIMBURSE_NONE
                        }
                        else -> Transaction.REIMBURSE_PENDING
                    }
                    viewModel.updateTransaction(updated)
                    MiuixToastHelper.showShort(
                        context,
                        if (wasPending) "已取消待报销" else "已标记为待报销"
                    )
                },
                onToggleStats = {
                    HapticUtils.tap(hostView)
                    val updated = cloneTransaction(tx).apply {
                        excludeFromStats = !tx.excludeFromStats
                    }
                    viewModel.updateTransaction(updated)
                    MiuixToastHelper.showShort(
                        context,
                        if (updated.excludeFromStats) "已设为不计入收支统计" else "已恢复计入收支统计"
                    )
                },
                onOpenDay = { onOpenDay(tx) },
                onRequestDelete = { showDeleteConfirm = true }
            )
        }
    }

    var lastDeleteTx by remember { mutableStateOf(tx) }
    LaunchedEffect(showDeleteConfirm, tx) {
        if (showDeleteConfirm && tx != null) lastDeleteTx = tx
    }
    val deleteTx = if (showDeleteConfirm && tx != null) tx else lastDeleteTx
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = showDeleteConfirm && tx != null,
            title = "删除账单",
            message = "确定要删除这条记录吗？删除后将无法恢复。",
            confirmText = "删除",
            cancelText = "取消",
            isDestructive = true,
            onConfirm = {
                val target = deleteTx ?: return@CouiConfirmDialog
                viewModel.deleteTransaction(target) { ok ->
                    showDeleteConfirm = false
                    if (ok == true) {
                        MiuixToastHelper.showShort(context, "账单已删除")
                        onDismiss()
                    }
                }
            },
            onDismissRequest = { showDeleteConfirm = false }
        )
    } else {
        WindowDialog(
            show = showDeleteConfirm && tx != null,
            title = "删除账单",
            summary = "确定要删除这条记录吗？删除后将无法恢复。",
            onDismissRequest = { showDeleteConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassDialogButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        val target = deleteTx ?: return@GlassDialogButton
                        viewModel.deleteTransaction(target) { ok ->
                            showDeleteConfirm = false
                            if (ok == true) {
                                MiuixToastHelper.showShort(context, "账单已删除")
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive
                ) {
                    Text("删除", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
    var lastRefundTarget by remember { mutableStateOf(refundOffsetTarget) }
    var lastRefundTx by remember { mutableStateOf(tx) }
    LaunchedEffect(refundOffsetTarget, tx) {
        if (refundOffsetTarget != null && tx != null) {
            lastRefundTarget = refundOffsetTarget
            lastRefundTx = tx
        }
    }
    val activeRefundCandidate = refundOffsetTarget ?: lastRefundTarget
    val activeRefundTx = if (refundOffsetTarget != null && tx != null) tx else lastRefundTx
    val refundSummary = if (activeRefundCandidate != null && activeRefundTx != null) {
        val expense = activeRefundCandidate.expense
        val offsetAmount = minOf(activeRefundTx.amount, expense.getRemainingReimbursableAmount())
            .coerceAtLeast(0.0)
        val expenseSymbol = expense.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
        val expenseDate = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(expense.date))
        Triple(
            expense,
            offsetAmount,
            String.format(
                Locale.CHINA,
                "把本笔退款的 %s%.2f 抵扣到「%s」%s%.2f（%s）的支出。\n抵扣后原单净支出减少，账户余额不变（退款流水已另行入账，不会重复加钱）。",
                expenseSymbol,
                offsetAmount,
                expense.note?.takeIf { it.isNotBlank() } ?: "未命名商户",
                expenseSymbol,
                expense.amount,
                expenseDate
            )
        )
    } else null
    val onConfirmOffset: () -> Unit = {
        val refundId = activeRefundTx?.id
        val summaryTriple = refundSummary
        if (refundId != null && summaryTriple != null) {
            refundOffsetTarget = null
            HapticUtils.confirm(hostView)
            viewModel.offsetRefundToOriginal(summaryTriple.first.id, refundId, summaryTriple.second) { ok ->
                if (ok == true) {
                    MiuixToastHelper.showShort(context, "已抵扣原单")
                    onDismiss()
                } else {
                    MiuixToastHelper.showShort(context, "抵扣失败，请稍后重试")
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = refundOffsetTarget != null && tx != null,
            title = "抵扣原单",
            message = refundSummary?.third,
            confirmText = "确认抵扣",
            cancelText = "取消",
            onConfirm = onConfirmOffset,
            onDismissRequest = { refundOffsetTarget = null }
        )
    } else {
        WindowDialog(
            show = refundOffsetTarget != null && tx != null,
            title = "抵扣原单",
            summary = refundSummary?.third,
            onDismissRequest = { refundOffsetTarget = null }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassDialogButton(
                    onClick = { refundOffsetTarget = null },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = onConfirmOffset,
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary
                ) {
                    Text("确认抵扣", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun BillDetailBody(
    tx: Transaction,
    asset: AssetAccount?,
    ledgerName: String?,
    refundCandidates: List<RefundMatchEngine.Candidate>,
    onOffsetRefund: (RefundMatchEngine.Candidate) -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onToggleReimburse: () -> Unit,
    onToggleStats: () -> Unit,
    onOpenDay: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val symbol = tx.currencySymbol?.takeIf { it.isNotEmpty() } ?: "¥"
    val isTransfer = tx.type == 2 || tx.category == "资产互转"
    val amountColor = when {
        !tx.isSettled -> colors.disabledOnSurface
        tx.type == 1 -> FinanceColors.incomeRed
        tx.type == 0 -> FinanceColors.expenseGreen
        else -> colors.onSurface
    }
    val sign = when (tx.type) {
        1 -> "+"
        0 -> "-"
        else -> ""
    }
    val amountText = remember(tx.type, tx.amount, symbol) {
        String.format(Locale.CHINA, "%s%s%.2f", sign, symbol, tx.amount)
    }
    val timeShort = remember(tx.date) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(tx.date))
    }
    val timeFull = remember(tx.date) {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(tx.date))
    }
    val merchantText = remember(tx.note) { ThemeConfig.stripLeadingNoteTime(tx.note) }
    val remarkText = remember(tx.note, tx.remark) { ThemeConfig.extractEditableRemark(tx.note, tx.remark) }
    val catLabel = remember(tx.category, tx.subCategory) {
        val cat = tx.category.orEmpty().ifBlank { "其他" }
        val sub = tx.subCategory.orEmpty()
        if (sub.isNotBlank()) "$cat · $sub" else cat
    }
    val visual = remember(tx.category, tx.type) {
        if (tx.type == 2 || tx.category == "资产互转") {
            QuickRecordVisuals.visualFor("杂项")
        } else {
            QuickRecordVisuals.visualFor(tx.category.orEmpty())
        }
    }

    val accountLabel = when (tx.type) {
        1 -> "收款账户"
        0 -> "付款账户"
        else -> "账户"
    }
    val accountLine = buildString {
        append(asset?.name ?: "不关联资产")
        if (asset != null) {
            val balanceWord = when (asset.type) {
                1 -> "欠款"
                2 -> "借出"
                else -> "余额"
            }
            val assetSymbol = asset.currencySymbol?.takeIf { it.isNotEmpty() } ?: symbol
            append(" · $balanceWord ${assetSymbol}${String.format(Locale.CHINA, "%.2f", abs(asset.amount))}")
        }
    }

    val isPending = tx.reimburseStatus == Transaction.REIMBURSE_PENDING
    var showReconcile by remember(tx.id) { mutableStateOf(false) }
    val reconciledOut = if (tx.type == 0) tx.reimbursedAmount.coerceAtLeast(0.0) else 0.0
    val netAmount = if (tx.type == 0) (tx.amount - reconciledOut).coerceAtLeast(0.0) else tx.amount
    val reimburseLinkedCount = if (reconciledOut > 0.004 || tx.reimburseStatus == Transaction.REIMBURSE_DONE) 1 else 0
    val candidateLinkedCount = if (tx.type == 1) refundCandidates.size else 0
    val relationCount = reimburseLinkedCount
    val actions = buildList {
        if (!isTransfer) {
            add(
                BillDetailAction(
                    label = "编辑",
                    symbol = MiuixIcons.Symbol.Edit,
                    style = BillActionStyle.PRIMARY,
                    onClick = onEdit
                )
            )
        }
        if (!isTransfer && tx.isSettled) {
            add(
                BillDetailAction(
                    label = "复制",
                    symbol = MiuixIcons.Symbol.Copy,
                    style = BillActionStyle.NORMAL,
                    onClick = onCopy
                )
            )
        }
        if (tx.isSettled && tx.type == 0 && tx.reimburseStatus != Transaction.REIMBURSE_DONE) {
            add(
                BillDetailAction(
                    label = if (isPending) "取消待报销" else "待报销",
                    symbol = MiuixIcons.Symbol.Financial,
                    style = BillActionStyle.NORMAL,
                    onClick = onToggleReimburse
                )
            )
        }
        if (tx.isSettled && (tx.type == 0 || tx.type == 1)) {
            val excluded = tx.excludeFromStats
            add(
                BillDetailAction(
                    label = if (excluded) "恢复计入" else "设为不计",
                    symbol = if (excluded) MiuixIcons.Symbol.Show else MiuixIcons.Symbol.Hide,
                    style = BillActionStyle.NORMAL,
                    onClick = onToggleStats
                )
            )
        }
        add(
            BillDetailAction(
                label = "当日明细",
                symbol = MiuixIcons.Symbol.Notes,
                style = BillActionStyle.NORMAL,
                onClick = onOpenDay
            )
        )
        add(
            BillDetailAction(
                label = "删除",
                symbol = MiuixIcons.Symbol.Delete,
                style = BillActionStyle.DANGER,
                onClick = onRequestDelete
            )
        )
    }

    // 明细字段卡（按存在的数据动态生成行）
    val detailRows = buildList {
        add(accountLabel to (asset?.name ?: "不关联资产"))
        add("交易时间" to timeFull)
        if (merchantText.isNotEmpty()) add("商户 / 对手方" to merchantText)
        if (ledgerName != null && ledgerName.isNotBlank()) add("所属账本" to ledgerName)
        if (tx.type == 0) {
            add("预算统计" to if (tx.excludeFromBudget) "不计入本月预算" else "计入本月预算")
        }
        if (tx.type == 0 || tx.type == 1) {
            add("收支统计" to if (tx.excludeFromStats) "不计收支" else "计入收支")
        }
        if (tx.type == 0 && (tx.reimburseStatus != Transaction.REIMBURSE_NONE || tx.reimbursedAmount > 0.004)) {
            val reimburseText = when {
                tx.reimburseStatus == Transaction.REIMBURSE_PENDING && tx.reimbursedAmount > 0.004 ->
                    "待报销 · 已报 ${symbol}${String.format(Locale.CHINA, "%.2f", tx.reimbursedAmount)}"
                tx.reimburseStatus == Transaction.REIMBURSE_PENDING -> "待报销"
                tx.reimbursedAmount > 0.004 ->
                    "已报销 / 抵扣 ${symbol}${String.format(Locale.CHINA, "%.2f", tx.reimbursedAmount)}"
                else -> "已报销"
            }
            add("报销状态" to reimburseText)
        }
        if (tx.amortizeMonths >= 2) add("按月摊销" to "${tx.amortizeMonths} 个月")
        if (tx.recurringRuleId > 0) {
            add("周期账单" to if (tx.isSettled) "已生效" else "待生效")
        }
        if (tx.hasTags()) {
            val tagText = TagManager.parseTags(tx.tags).joinToString("  ") { "#$it" }
            if (tagText.isNotBlank()) add("标签" to tagText)
        }
        if (tx.payerLabel.isNotBlank()) add("付款人" to tx.payerLabel)
        if (tx.location.isNotBlank()) add("位置" to tx.location)
        if (!tx.photoPath.isNullOrBlank()) add("照片备注" to "已添加")
        if (remarkText.isNotEmpty() && remarkText != merchantText) add("备注" to remarkText)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .heightIn(max = 620.dp)
            .bookaVerticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部摘要卡
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(visual.background),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(visual.iconRes),
                            contentDescription = null,
                            tint = QuickRecordVisuals.Ink,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = catLabel,
                                style = MiuixTheme.textStyles.headline1,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = amountText,
                                style = MiuixTheme.textStyles.headline1,
                                color = amountColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = timeShort,
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (!tx.isSettled) {
                                BillStatusTag(
                                    text = "待生效",
                                    color = colors.primary
                                )
                            }
                            if (merchantText.isNotEmpty()) {
                                BillStatusTag(
                                    text = merchantText,
                                    color = colors.primary,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                        Text(
                            text = accountLine,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (remarkText.isNotEmpty() && remarkText != merchantText) {
                    Text(
                        text = remarkText,
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurface,
                        maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 「关联与对账」统一卡片：展示净额、已抵扣/报销、关联笔数，点开查看对账明细
        if (tx.type == 0 || tx.type == 1) {
            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showReconcile = !showReconcile }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "关联与对账",
                                style = MiuixTheme.textStyles.body2,
                                color = colors.primary
                            )
                            Text(
                                text = buildString {
                                    append("关联 $relationCount 笔 · 对账净额 ${symbol}${String.format(Locale.CHINA, "%.2f", netAmount)}")
                                    if (tx.type == 1 && candidateLinkedCount > 0) {
                                        append(" · 候选 $candidateLinkedCount 笔")
                                    }
                                },
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.onSurfaceVariantSummary
                            )
                        }
                        Text(
                            text = if (showReconcile) "收起" else "查看",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colors.primary
                        )
                    }
                    if (showReconcile) {
                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))
                        ReconcileRow("原始金额", "$symbol${String.format(Locale.CHINA, "%.2f", tx.amount)}")
                        if (tx.type == 0) {
                            ReconcileRow(
                                "已报销 / 抵扣",
                                "-$symbol${String.format(Locale.CHINA, "%.2f", reconciledOut)}"
                            )
                            ReconcileRow(
                                "对账净额",
                                "$symbol${String.format(Locale.CHINA, "%.2f", netAmount)}"
                            )
                            val statusText = when {
                                tx.reimburseStatus == Transaction.REIMBURSE_PENDING -> "待报销"
                                tx.reimburseStatus == Transaction.REIMBURSE_DONE -> "已报销"
                                reconciledOut > 0.004 -> "已部分抵扣"
                                else -> "未关联报销 / 退款"
                            }
                            ReconcileRow("报销关联", statusText)
                        } else {
                            ReconcileRow(
                                "疑似退款原单",
                                if (candidateLinkedCount > 0) "$candidateLinkedCount 笔候选（仅提示，不自动抵扣）"
                                else "暂无候选原单"
                            )
                            ReconcileRow(
                                "退款处理",
                                "退款入账后不会再次改动资产余额；抵扣只冲减原单净支出"
                            )
                        }
                        Text(
                            text = if (tx.type == 0) {
                                "提示：在报销单中按整单到账 / 撤销时由报销单统一核对，不重复记收入。"
                            } else {
                                "提示：可在下方「疑似退款原单」中手动选择原单抵扣，避免重复计入收支。"
                            },
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary
                        )
                        Text(
                            text = if (tx.type == 0) "打开报销与退款管理 ›" else "打开关联冲抵管理 ›",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    com.example.budgetapp.miuix.MiuixReimburseActivity.start(
                                        context
                                    )
                                }
                                .padding(horizontal = 2.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // 疑似原单（仅退款 / 押金退回类收入出现）：只给候选与手动抵扣入口
        if (refundCandidates.isNotEmpty()) {
            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "疑似退款原单",
                        style = MiuixTheme.textStyles.body2,
                        color = colors.primary
                    )
                    Text(
                        text = "下面这些支出与这笔退款的金额 / 商户高度接近。抵扣只冲减原单净支出，不改动账户余额。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary
                    )
                    refundCandidates.forEach { candidate ->
                        val expense = candidate.expense
                        val expenseSymbol = expense.currencySymbol?.takeIf { it.isNotBlank() } ?: symbol
                        val expenseDate = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(expense.date))
                        val remaining = expense.getRemainingReimbursableAmount()
                        val merchant = expense.note?.takeIf { it.isNotBlank() } ?: "未命名商户"
                        val offsetAmount = minOf(tx.amount, remaining).coerceAtLeast(0.0)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.CHINA,
                                        "%s · %s%.2f",
                                        merchant,
                                        expenseSymbol,
                                        expense.amount
                                    ),
                                    style = MiuixTheme.textStyles.body2,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = String.format(
                                        Locale.CHINA,
                                        "%s · %s · 可抵扣 %s%.2f",
                                        expenseDate,
                                        candidate.reason,
                                        expenseSymbol,
                                        offsetAmount
                                    ),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = colors.onSurfaceVariantSummary
                                )
                                if (expense.category?.isNotBlank() == true) {
                                    Text(
                                        text = expense.category.orEmpty() +
                                            (expense.subCategory?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = colors.onSurfaceVariantSummary
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "抵扣",
                                style = MiuixTheme.textStyles.footnote1,
                                color = colors.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOffsetRefund(candidate) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // 操作按钮网格（3 列，官方 GlassDialogButton）
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(3).forEach { rowActions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowActions.forEach { action ->
                        BillDetailActionButton(action = action, modifier = Modifier.weight(1f))
                    }
                    repeat(3 - rowActions.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 明细字段卡
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
            ) {
                detailRows.forEachIndexed { index, (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.width(96.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = value,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurface,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (index < detailRows.lastIndex) {
                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReconcileRow(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier.width(96.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Miuix 规范状态标签：12% 底色 + 6dp 圆角。 */
@Composable
private fun BillStatusTag(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    MiuixTagBadge(
        text = text,
        color = color,
        backgroundColor = color.copy(alpha = 0.12f),
        cornerRadius = 6.dp,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
        modifier = modifier,
        fontSize = 11.sp
    )
}

private enum class BillActionStyle { PRIMARY, NORMAL, DANGER }

private data class BillDetailAction(
    val label: String,
    val symbol: VariableSymbol,
    val style: BillActionStyle,
    val onClick: () -> Unit
)

@Composable
private fun BillDetailActionButton(
    action: BillDetailAction,
    modifier: Modifier = Modifier
) {
    val role = when (action.style) {
        BillActionStyle.PRIMARY -> GlassDialogButtonRole.Primary
        BillActionStyle.NORMAL -> GlassDialogButtonRole.Normal
        BillActionStyle.DANGER -> GlassDialogButtonRole.Destructive
    }
    // 账单详情是玻璃底部弹窗（与 GlassDialog 共用 dialogGlass 材质），
    // 操作按钮使用官方 GlassDialogButton 的色调填充，避免普通 Button 的浅色底在玻璃上几乎不可见。
    GlassDialogButton(
        onClick = action.onClick,
        modifier = modifier,
        role = role,
        minHeight = 48.dp,
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    ) {
        MiuixSymbolIcon(
            symbol = action.symbol,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = LocalContentColor.current
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = action.label,
            style = MiuixTheme.textStyles.footnote1,
            textAlign = TextAlign.Center
        )
    }
}

/** 判断一条账单是否可能是退款 / 押金退回：收入，或分类语义上属于退回类的支出冲正流水。 */
private fun looksLikeRefund(tx: Transaction): Boolean {
    if (tx.type == 1) return true
    if (tx.type != 0) return false
    val text = (tx.category.orEmpty() + tx.subCategory.orEmpty())
    return text.contains("退款") || text.contains("退回") || text.contains("撤销") ||
        text.contains("返现") || text.contains("押金")
}

/** 深拷贝一条账单用于复制或字段开关回写（保留 id，复制场景调用方再将 id 置 0）。 */
private fun cloneTransaction(src: Transaction): Transaction {
    val copy = Transaction(src.date, src.type, src.category, src.amount, src.note, src.remark)
    copy.id = src.id
    copy.assetId = src.assetId
    copy.currencySymbol = src.currencySymbol
    copy.photoPath = src.photoPath
    copy.subCategory = src.subCategory
    copy.targetObject = src.targetObject
    copy.location = src.location
    copy.payerLabel = src.payerLabel
    copy.excludeFromBudget = src.excludeFromBudget
    copy.excludeFromStats = src.excludeFromStats
    copy.originalAmount = src.originalAmount
    copy.reconciled = src.reconciled
    copy.isSettled = src.isSettled
    copy.recurringRuleId = src.recurringRuleId
    copy.scheduledExecuteTime = src.scheduledExecuteTime
    copy.ledgerId = src.ledgerId
    copy.reimburseStatus = src.reimburseStatus
    copy.reimbursedAmount = src.reimbursedAmount
    copy.reimburseTime = src.reimburseTime
    copy.reimburseAssetId = src.reimburseAssetId
    copy.amortizeMonths = src.amortizeMonths
    copy.tags = src.tags
    copy.targetAssetId = src.targetAssetId
    copy.targetAmount = src.targetAmount
    copy.transferBalanceApplied = src.transferBalanceApplied
    return copy
}
