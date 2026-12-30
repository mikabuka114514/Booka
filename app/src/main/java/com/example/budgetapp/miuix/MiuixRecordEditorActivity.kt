package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import com.example.budgetapp.design.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.ui.PhotoActionActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.LocationHelper
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.validation.OpenItemValidationPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.CouiInputDialogHost
import com.example.budgetapp.design.CouiSingleChoiceDialogHost
import com.example.budgetapp.design.Text
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 「编辑账单」类型切换时中部区域形态：支出/收入为分类卡片，负债/借出为对象输入卡片。 */
private sealed interface RecordEditorTypeZone {
    data class Categories(val isIncome: Boolean) : RecordEditorTypeZone
    data class Target(val isDebt: Boolean) : RecordEditorTypeZone
}

/** 表单校验通过后的派生值，供手动保存与退出自动保存共用。 */
private data class RecordEditorFormValues(
    val txType: Int,
    val amount: Double,
    val finalCategory: String,
    val finalTarget: String
)

/** 收敛记账编辑页的表单与弹窗状态，避免单函数过多 remember 局部变量引发编译器 FixStackAnalyzer OOM。 */
private class RecordEditorState(
    initialCategory: String,
    initialRecentTags: List<String>,
    initialCurrencySymbol: String,
    initialTimestampMillis: Long
) {
    var initializedFromExisting by mutableStateOf(false)
    var typeTabIndex by mutableIntStateOf(0) // 0=支出, 1=收入, 2=负债, 3=借出
    var amountText by mutableStateOf("")
    var discountOriginalAmount by mutableStateOf(0.0)
    var showDiscountDialog by mutableStateOf(false)
    var selectedCategory by mutableStateOf(initialCategory)
    var selectedSubCategory by mutableStateOf("")
    var customCategoryText by mutableStateOf("")
    var targetObjectText by mutableStateOf("")
    var locationText by mutableStateOf("")
    var payerLabelText by mutableStateOf("")
    var payerRoles by mutableStateOf<List<String>>(emptyList())
    var showPayerRoleManager by mutableStateOf(false)
    var payerRoleInput by mutableStateOf("")
    var payerRoleEditingOld by mutableStateOf<String?>(null)
    var remarkText by mutableStateOf("")
    var photoPath by mutableStateOf("")
    var excludeFromBudget by mutableStateOf(false)
    var excludeFromStats by mutableStateOf(false)
    var markPendingReimburse by mutableStateOf(false)
    var amortizeEnabled by mutableStateOf(false)
    var amortizeMonthsText by mutableStateOf("12")
    var syncToBigItem by mutableStateOf(false)
    var bigItemNameText by mutableStateOf("")
    var selectedTags by mutableStateOf<List<String>>(emptyList())
    var showTagBar by mutableStateOf(false)
    var showNewTagDialog by mutableStateOf(false)
    var newTagInput by mutableStateOf("")
    var recentTags by mutableStateOf(initialRecentTags)
    var currencySymbol by mutableStateOf(initialCurrencySymbol)
    var selectedAssetIndex by mutableIntStateOf(0)
    var selectedLedgerId by mutableLongStateOf(com.example.budgetapp.util.LedgerManager.DEFAULT_LEDGER_ID)
    var ledgerInitialized by mutableStateOf(false)
    var timestampMillis by mutableLongStateOf(initialTimestampMillis)
    var subCatPickerParent by mutableStateOf<String?>(null)
    var showDeleteConfirm by mutableStateOf(false)
    var showRevokeConfirm by mutableStateOf(false)
    var showReimburseDialog by mutableStateOf(false)
    var showRevokeReimburseDialog by mutableStateOf(false)
    var showCurrencyDialog by mutableStateOf(false)
    var showPhotoActionDialog by mutableStateOf(false)
    var showFullPhotoPreview by mutableStateOf(false)
    var baselineFormSignature by mutableStateOf<String?>(null)
    var autoSaving by mutableStateOf(false)
    var unsavedExitError by mutableStateOf<String?>(null)
    var payerPrefilled by mutableStateOf(false)
    var lastParentForSub by mutableStateOf<String?>(null)
}

private val EditorZoneEasing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
private const val EDITOR_ZONE_ANIM_MS = 280
private const val EDITOR_ZONE_EXIT_MS = 130

private fun editorRowEnter(animMs: Int): EnterTransition =
    expandVertically(tween(animMs, easing = EditorZoneEasing), expandFrom = Alignment.Top) +
        fadeIn(tween(animMs, easing = EditorZoneEasing))

private fun editorRowExit(exitMs: Int): ExitTransition =
    shrinkVertically(tween(exitMs, easing = EditorZoneEasing), shrinkTowards = Alignment.Top) +
        fadeOut(tween(exitMs))


/**
 * Full-screen Miuix page for creating or editing a transaction ("记一笔" / "编辑账单").
 */
class MiuixRecordEditorActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val editTxId = intent.getIntExtra(EXTRA_TX_ID, -1)
        val epochDay = intent.getLongExtra(EXTRA_EPOCH_DAY, LocalDate.now().toEpochDay())
        val initialDate = LocalDate.ofEpochDay(epochDay)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            val sessionKey = remember { (SystemClock.uptimeMillis() and 0x7fffffffL).toInt() }
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                com.example.budgetapp.miuix.record.QuickRecordSheet(
                    show = true,
                    viewModel = viewModel,
                    sessionKey = sessionKey,
                    initialDate = initialDate,
                    editTxId = editTxId,
                    onDismiss = { controller.dismiss() },
                    fullscreen = true
                )
            }
        }
    }

    companion object {
        const val EXTRA_TX_ID = "extra_tx_id"
        const val EXTRA_EPOCH_DAY = "extra_epoch_day"

        @JvmStatic
        fun startForNew(context: Context, date: LocalDate) {
            startForNewFromBounds(context, date, null)
        }

        @JvmStatic
        fun startForNewFromBounds(context: Context, date: LocalDate, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, -1)
                putExtra(EXTRA_EPOCH_DAY, date.toEpochDay())
            }
            CardSourceBounds.startActivity(context, intent, bounds)
        }

        @JvmStatic
        fun startForEdit(context: Context, transactionId: Int) {
            startForEditFromBounds(context, transactionId, null)
        }

        @JvmStatic
        fun startForEditFromBounds(context: Context, transactionId: Int, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixRecordEditorActivity::class.java).apply {
                putExtra(EXTRA_TX_ID, transactionId)
            }
            CardSourceBounds.startActivity(context, intent, bounds)
        }
    }
}

private fun sanitizeDecimalAmount(input: String): String {
    val filtered = input.filter { it.isDigit() || it == '.' }
    val dotIdx = filtered.indexOf('.')
    if (dotIdx < 0) return filtered
    val before = filtered.substring(0, dotIdx + 1)
    val after = filtered.substring(dotIdx + 1).replace(".", "").take(2)
    return before + after
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixRecordEditorScreen(
    editTxId: Int,
    initialDate: LocalDate,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val assistantConfig = remember { AssistantConfig(context) }

    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val isEditMode = editTxId > 0
    val selectableLedgers = remember(allLedgers, isEditMode) {
        if (isEditMode) {
            allLedgers.filter { it.isNormalMode }
        } else {
            allLedgers.filter { !it.isArchived }
        }
    }
    val isMultiLedgerEnabled = remember(context) {
        com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(context)
    }

    val existingTx = remember(editTxId, allTransactions) {
        if (editTxId > 0) allTransactions.firstOrNull { it.id == editTxId } else null
    }

    val isAssetEnabled = remember { assistantConfig.isAssetsEnabled }
    val isBudgetFeatureEnabled = remember { prefs.getBoolean("is_budget_enabled", false) }
    val isCurrencyEnabled = remember { prefs.getBoolean("enable_currency", false) }
    val isPhotoBackupEnabled = remember { prefs.getBoolean("enable_photo_backup", false) }
    val isSubCategoryEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }
    val rememberPayerEnabled = remember { com.example.budgetapp.util.PayerLabelMemory.isEnabled(context) }
    val isDark = MiuixTheme.isDark

    val selectableAssets = remember(allAssets) {
        buildList {
            add(AssetAccount("不关联资产", 0.0, 0).apply { id = 0 })
            allAssets.filter { it.type == 0 || it.type == 1 || it.type == 2 }.forEach { add(it) }
        }
    }

    val expenseCategories = remember { CategoryManager.getExpenseCategoriesForCurrentLedger(context) }
    val incomeCategories = remember { CategoryManager.getIncomeCategoriesForCurrentLedger(context) }

    val editorState = remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, initialDate.year)
            set(Calendar.MONTH, initialDate.monthValue - 1)
            set(Calendar.DAY_OF_MONTH, initialDate.dayOfMonth)
        }
        RecordEditorState(
            initialCategory = expenseCategories.firstOrNull() ?: "餐饮",
            initialRecentTags = com.example.budgetapp.util.TagManager.getRecentTagsForCurrentLedger(context),
            initialCurrencySymbol = prefs.getString("default_currency_symbol", "¥") ?: "¥",
            initialTimestampMillis = cal.timeInMillis
        )
    }
    val selectedLedgerEntity = remember(selectableLedgers, editorState.selectedLedgerId) {
        selectableLedgers.firstOrNull { it.id == editorState.selectedLedgerId }
    }
    LaunchedEffect(editorState.selectedLedgerId) {
        editorState.payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(context, editorState.selectedLedgerId)
    }
    val isAaLedgerSelected = !isEditMode && isMultiLedgerEnabled && (selectedLedgerEntity?.isAaMode == true)
    LaunchedEffect(isAaLedgerSelected) {
        if (isAaLedgerSelected && editorState.typeTabIndex != 0) {
            editorState.typeTabIndex = 0
            if (!expenseCategories.contains(editorState.selectedCategory)) {
                editorState.selectedCategory = expenseCategories.firstOrNull() ?: "餐饮"
                editorState.selectedSubCategory = ""
            }
        }
    }

    fun formSignature(): String = listOf(
        editorState.typeTabIndex.toString(),
        editorState.amountText,
        editorState.discountOriginalAmount.toString(),
        editorState.selectedCategory,
        editorState.selectedSubCategory,
        editorState.customCategoryText,
        editorState.targetObjectText,
        editorState.locationText,
        editorState.payerLabelText,
        editorState.remarkText,
        editorState.photoPath,
        editorState.excludeFromBudget.toString(),
        editorState.excludeFromStats.toString(),
        editorState.markPendingReimburse.toString(),
        editorState.amortizeEnabled.toString(),
        editorState.amortizeMonthsText,
        editorState.selectedTags.joinToString("\u0002"),
        editorState.currencySymbol,
        editorState.selectedAssetIndex.toString(),
        editorState.selectedLedgerId.toString(),
        editorState.timestampMillis.toString()
    ).joinToString("\u0001")

    fun validateForm(): Pair<RecordEditorFormValues?, String?> {
        val amount = editorState.amountText.toDoubleOrNull()
        val txType = when (editorState.typeTabIndex) {
            1 -> 1
            2 -> 3
            3 -> 4
            else -> 0
        }
        val error = OpenItemValidationPolicy.validateConvertibleFromTransaction(existingTx, txType)
            ?: OpenItemValidationPolicy.validateDraftForSave(
                txType,
                amount,
                editorState.selectedCategory,
                editorState.customCategoryText.trim(),
                editorState.targetObjectText.trim(),
                isAaLedgerSelected
            )
        if (error != null) {
            return null to error
        }
        val finalCategory = when (txType) {
            3 -> "借入"
            4 -> "借出"
            else -> if (editorState.selectedCategory == "自定义") editorState.customCategoryText.trim() else editorState.selectedCategory
        }
        val finalTarget = if (txType == 3 || txType == 4) editorState.targetObjectText.trim() else ""
        return RecordEditorFormValues(txType, amount ?: 0.0, finalCategory, finalTarget) to null
    }

    fun buildTransactionForSave(
        values: RecordEditorFormValues,
        assetId: Int,
        noteText: String
    ): Transaction {
        val txType = values.txType
        val amount = values.amount
        return Transaction(
            editorState.timestampMillis,
            txType,
            values.finalCategory,
            amount,
            noteText,
            editorState.remarkText.trim()
        ).apply {
            this.assetId = assetId
            this.currencySymbol = editorState.currencySymbol
            this.subCategory = if (txType == 0 || txType == 1) editorState.selectedSubCategory else ""
            this.targetObject = values.finalTarget
            this.excludeFromBudget = if (txType == 0) editorState.excludeFromBudget else false
            this.excludeFromStats = if (txType == 0 || txType == 1) editorState.excludeFromStats else false
            this.originalAmount = if (txType == 0 || txType == 1) {
                com.example.budgetapp.util.DiscountCalculator.normalizeOriginal(amount, editorState.discountOriginalAmount)
            } else 0.0
            this.reconciled = existingTx?.reconciled ?: false
            if (txType == 0) {
                val prevReimbursed = existingTx?.reimbursedAmount ?: 0.0
                val clampedReimbursed = prevReimbursed.coerceIn(0.0, amount)
                this.reimbursedAmount = clampedReimbursed
                this.reimburseTime = existingTx?.reimburseTime ?: 0L
                this.reimburseAssetId = existingTx?.reimburseAssetId ?: 0
                this.reimburseStatus = when {
                    amount - clampedReimbursed <= 0.005 && clampedReimbursed > 0.004 -> Transaction.REIMBURSE_DONE
                    editorState.markPendingReimburse -> Transaction.REIMBURSE_PENDING
                    clampedReimbursed > 0.004 -> Transaction.REIMBURSE_DONE
                    else -> Transaction.REIMBURSE_NONE
                }
            } else {
                this.reimburseStatus = Transaction.REIMBURSE_NONE
                this.reimbursedAmount = 0.0
                this.reimburseTime = 0L
                this.reimburseAssetId = 0
            }
            this.amortizeMonths = if (txType == 0 && editorState.amortizeEnabled) {
                (editorState.amortizeMonthsText.trim().toIntOrNull() ?: 12).coerceIn(2, 120)
            } else {
                0
            }
            val mergedTags = com.example.budgetapp.util.TagManager.mergeTagsWithRemark(editorState.selectedTags, editorState.remarkText)
            this.tags = com.example.budgetapp.util.TagManager.encodeTags(mergedTags)
            com.example.budgetapp.util.TagManager.recordUsedTags(context, mergedTags)
            this.photoPath = editorState.photoPath
            this.location = editorState.locationText.trim()
            this.payerLabel = editorState.payerLabelText.trim()
            this.ledgerId = if (isMultiLedgerEnabled && editorState.selectedLedgerId > 0L) {
                editorState.selectedLedgerId
            } else if (existingTx != null && existingTx.ledgerId > 0L) {
                existingTx.ledgerId
            } else {
                com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(context, allLedgers)
            }
            if (existingTx != null) {
                this.id = existingTx.id
                this.isSettled = existingTx.isSettled
                this.recurringRuleId = existingTx.recurringRuleId
                this.scheduledExecuteTime = existingTx.scheduledExecuteTime
            }
        }
    }

    // Pre-fill default ledger for new transaction
    LaunchedEffect(allLedgers, isEditMode) {
        if (!isEditMode && !editorState.ledgerInitialized && allLedgers.isNotEmpty()) {
            editorState.selectedLedgerId = com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(
                context, allLedgers
            )
            editorState.ledgerInitialized = true
        }
    }

    // Pre-fill default asset for new transaction
    LaunchedEffect(selectableAssets, isEditMode) {
        if (!isEditMode && editorState.selectedAssetIndex == 0 && selectableAssets.size > 1) {
            val defaultId = assistantConfig.defaultAssetId
            val idx = selectableAssets.indexOfFirst { it.id == defaultId }
            if (idx > 0) editorState.selectedAssetIndex = idx
        }
    }

    // Pre-fill last payer/role for new transaction from the selected ledger
    LaunchedEffect(allLedgers, isEditMode, editorState.selectedLedgerId, editorState.ledgerInitialized) {
        if (isEditMode || !rememberPayerEnabled || editorState.payerPrefilled) return@LaunchedEffect
        if (!editorState.ledgerInitialized) return@LaunchedEffect
        editorState.payerPrefilled = true
        val saved = com.example.budgetapp.util.PayerLabelMemory.getLastPayer(
            context, editorState.selectedLedgerId
        )
        if (saved.isNotEmpty() && editorState.payerLabelText.isBlank()) {
            editorState.payerLabelText = saved
        }
    }

    // Pre-fill existing transaction once loaded
    LaunchedEffect(existingTx, selectableAssets) {
        val tx = existingTx ?: return@LaunchedEffect
        if (editorState.initializedFromExisting) return@LaunchedEffect
        editorState.initializedFromExisting = true

        editorState.typeTabIndex = when (tx.type) {
            1 -> 1
            3 -> 2
            4 -> 3
            else -> 0
        }
        editorState.amountText = String.format(Locale.US, "%.2f", tx.amount)
        editorState.discountOriginalAmount = tx.originalAmount
        editorState.timestampMillis = tx.date
        editorState.remarkText = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
        editorState.photoPath = tx.photoPath ?: ""
            editorState.targetObjectText = tx.targetObject ?: ""
            editorState.locationText = tx.location ?: ""
            editorState.payerLabelText = tx.payerLabel ?: ""
        editorState.excludeFromBudget = tx.excludeFromBudget
        editorState.excludeFromStats = tx.excludeFromStats
        editorState.markPendingReimburse = tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING
        editorState.amortizeEnabled = tx.type == 0 && tx.amortizeMonths >= 2
        if (tx.amortizeMonths >= 2) {
            editorState.amortizeMonthsText = tx.amortizeMonths.toString()
        }
        editorState.selectedTags = com.example.budgetapp.util.TagManager.parseTags(tx.tags)
        if (!tx.currencySymbol.isNullOrEmpty()) {
            editorState.currencySymbol = tx.currencySymbol
        }
        editorState.selectedSubCategory = tx.subCategory ?: ""

        val listForType = if (editorState.typeTabIndex == 1) incomeCategories else expenseCategories
        val txCat = tx.category ?: ""
        if (editorState.typeTabIndex == 0 || editorState.typeTabIndex == 1) {
            if (listForType.contains(txCat)) {
                editorState.selectedCategory = txCat
            } else if (txCat.isNotEmpty()) {
                editorState.selectedCategory = "自定义"
                editorState.customCategoryText = txCat
            }
        }
        if (tx.assetId != 0) {
            val idx = selectableAssets.indexOfFirst { it.id == tx.assetId }
            if (idx >= 0) editorState.selectedAssetIndex = idx
        }
        if (tx.ledgerId > 0L) {
            editorState.selectedLedgerId = tx.ledgerId
            editorState.ledgerInitialized = true
        }
        editorState.baselineFormSignature = formSignature()
    }

    val zoneAnimMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(context, EDITOR_ZONE_ANIM_MS)
    val zoneExitMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(context, EDITOR_ZONE_EXIT_MS)
    val formattedDateTime = remember(editorState.timestampMillis) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(editorState.timestampMillis))
    }

    fun performSave() {
        val (values, error) = validateForm()
        if (values == null) {
            MiuixToastHelper.showShort(context, error ?: "请输入有效金额")
            return
        }
        val amount = values.amount
        val txType = values.txType
        val finalCategory = values.finalCategory

        val assetId = if (isAssetEnabled && editorState.selectedAssetIndex in selectableAssets.indices) {
            selectableAssets[editorState.selectedAssetIndex].id
        } else 0

        // AA 账本快捷入账分流：默认自己买单 + 全员均摊，不写入个人 transactions 与资产余额
        val liveTargetLedger = selectableLedgers.firstOrNull { it.id == editorState.selectedLedgerId }
        if (!isEditMode && isMultiLedgerEnabled && liveTargetLedger != null && liveTargetLedger.isAaMode) {
            val appCtx = context.applicationContext
            val aaLedgerId = liveTargetLedger.id
            val aaSub = editorState.selectedSubCategory
            val aaRemark = editorState.remarkText.trim()
            com.example.budgetapp.util.HapticUtils.confirm(hostView)
            com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute {
                val res = try {
                    com.example.budgetapp.aa.AaQuickRecordHelper.insertQuickAaExpenseSync(
                        appCtx,
                        aaLedgerId,
                        amount,
                        finalCategory,
                        aaSub,
                        aaRemark.ifEmpty { finalCategory },
                        aaRemark,
                        editorState.timestampMillis
                    )
                } catch (e: Throwable) {
                    android.util.Log.e("MiuixRecordEditor", "insertQuickAaExpenseSync failed", e)
                    null
                }
                Handler(Looper.getMainLooper()).post {
                    if (res != null) {
                        val tip = String.format(
                            Locale.CHINA,
                            "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                            res.ledgerName, amount, res.payerName, res.memberCount
                        )
                        MiuixToastHelper.showShort(appCtx, tip)
                    } else {
                        MiuixToastHelper.showShort(appCtx, "记入 AA 账本失败，请稍后重试")
                    }
                    onFinish()
                }
            }
            return
        }

        val noteText = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(editorState.timestampMillis))
        val newTx = buildTransactionForSave(values, assetId, noteText)
        if (existingTx == null && rememberPayerEnabled) {
            com.example.budgetapp.util.PayerLabelMemory.remember(
                context.applicationContext, newTx.ledgerId, newTx.payerLabel
            )
        }

        com.example.budgetapp.util.HapticUtils.tap(hostView)
        if (existingTx != null) {
            viewModel.updateTransactionWithAssetSync(existingTx, newTx) { ok ->
                if (ok == true) {
                    MiuixToastHelper.showShort(context, "已更新账单")
                }
            }
        } else {
            val doInsert: () -> Unit = {
                val optionalBigItem = if (txType == 0 && !isAaLedgerSelected && editorState.syncToBigItem) {
                    val itemName = editorState.bigItemNameText.trim()
                        .ifEmpty { editorState.remarkText.trim() }
                        .ifEmpty { editorState.selectedSubCategory.ifBlank { finalCategory } }
                    com.example.budgetapp.database.BigItem(
                        itemName,
                        finalCategory,
                        amount,
                        editorState.timestampMillis,
                        if (editorState.amortizeEnabled) newTx.amortizeMonths else 0
                    ).apply {
                        this.subCategory = editorState.selectedSubCategory
                        this.note = editorState.remarkText.trim()
                    }
                } else null
                if (optionalBigItem != null) {
                    viewModel.addTransactionWithAssetSyncAndBigItem(newTx, optionalBigItem)
                } else {
                    viewModel.addTransactionWithAssetSync(newTx)
                }
                com.example.budgetapp.util.BookkeepingToastHelper.show(
                    context, "手动记账", newTx.type, newTx.amount, newTx.category, newTx.subCategory, newTx.remark
                )
                onFinish()
            }
            if ((txType == 0 || txType == 1) && amount > 0.004 &&
                com.example.budgetapp.util.TransactionDedupEngine.isDedupEnabled(context)
            ) {
                val windowMs = 2L * 60_000L
                val appCtx = context.applicationContext
                com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute {
                    val dupes = com.example.budgetapp.database.AppDatabase.getDatabase(appCtx)
                        .transactionDao()
                        .findPotentialDuplicatesSync(
                            txType,
                            amount,
                            editorState.timestampMillis - windowMs,
                            editorState.timestampMillis + windowMs
                        )
                        .orEmpty()
                    Handler(Looper.getMainLooper()).post {
                        val activity = context as? android.app.Activity
                        if (dupes.isNotEmpty() && activity != null) {
                            val typeLabel = if (txType == 1) "收入" else "支出"
                            MiuixDialogHelper.showConfirmDialog(
                                activity = activity,
                                title = "检测到疑似重复账单",
                                summary = "交易时间前后两分钟内有同金额流水（$typeLabel ¥%.2f）。如果是另一笔，可以继续保存。".format(amount),
                                confirmText = "仍要保存",
                                cancelText = "取消",
                                isDestructive = false,
                                onConfirm = Runnable { doInsert() }
                            )
                        } else {
                            doInsert()
                        }
                    }
                }
                return
            }
            doInsert()
            return
        }
        onFinish()
    }

    /**
     * 返回统一出口：仅编辑已有账单且表单确实改动过时自动保存；
     * 未改动或新建模式直接关闭；校验不通过时弹窗由用户选择继续编辑或放弃退出。
     * 删除 / 撤回 / 报销等变更路径仍直接调用 onFinish()，不经过这里。
     */
    fun requestExit() {
        if (editorState.autoSaving) return
        if (!isEditMode || !editorState.initializedFromExisting || existingTx == null) {
            onFinish()
            return
        }
        val baseline = editorState.baselineFormSignature
        if (baseline == null || formSignature() == baseline) {
            onFinish()
            return
        }
        val (values, error) = validateForm()
        if (values == null) {
            editorState.unsavedExitError = error ?: "当前修改无法保存"
            return
        }
        val assetId = if (isAssetEnabled && editorState.selectedAssetIndex in selectableAssets.indices) {
            selectableAssets[editorState.selectedAssetIndex].id
        } else 0
        val noteText = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(editorState.timestampMillis))
        val newTx = buildTransactionForSave(values, assetId, noteText)
        editorState.autoSaving = true
        viewModel.updateTransactionWithAssetSync(existingTx, newTx) { ok ->
            editorState.autoSaving = false
            if (ok == true) {
                MiuixToastHelper.showShort(context.applicationContext, "已保存修改")
                onFinish()
            } else {
                editorState.unsavedExitError = "保存失败，修改未生效"
            }
        }
    }

    fun launchPhotoAction(actionType: Int) {
        val intent = Intent(context, PhotoActionActivity::class.java).apply {
            putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, actionType)
            putExtra(
                PhotoActionActivity.EXTRA_RECEIVER,
                object : ResultReceiver(Handler(Looper.getMainLooper())) {
                    override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                        if (resultCode == 1 && resultData != null) {
                            val uri = resultData.getString(PhotoActionActivity.KEY_RESULT_URI) ?: ""
                            if (uri.isNotEmpty()) {
                                editorState.photoPath = uri
                            }
                        }
                    }
                }
            )
        }
        context.startActivity(intent)
    }

    fun launchPhotoPicker() {
        editorState.showPhotoActionDialog = true
    }

    fun removeCurrentPhoto() {
        val path = editorState.photoPath
        if (path.isNotEmpty()) {
            try {
                if (path.startsWith("content://")) {
                    val doc = DocumentFile.fromSingleUri(context, Uri.parse(path))
                    if (doc != null && doc.exists()) doc.delete()
                } else {
                    val f = File(path)
                    if (f.exists()) f.delete()
                }
            } catch (_: Exception) {
            }
        }
        editorState.photoPath = ""
        MiuixToastHelper.showShort(context, "已移除照片备注")
    }

    val photoBitmap by produceState<Bitmap?>(initialValue = null, key1 = editorState.photoPath) {
        value = if (editorState.photoPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                loadBitmapFromPathOrUri(context, editorState.photoPath)
            }
        }
    }

    // 系统返回手势 / 返回键统一走 requestExit（预览大图等内层 BackHandler 优先级更高）
    BackHandler(enabled = true) { requestExit() }

    MiuixAdaptiveScaffold(
        title = if (isEditMode) "编辑账单" else "记一笔",
        onBack = { requestExit() }
    ) { paddingValues, listState ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) Color.Black else MiuixTheme.colorScheme.background)
        ) {
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 6.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Type Segmented Selector
            item {
                MiuixSlidingTabRow(
                    tabs = listOf("支出", "收入", "负债", "借出"),
                    selectedTabIndex = editorState.typeTabIndex,
                    onTabSelected = { newIdx ->
                        editorState.typeTabIndex = newIdx
                        editorState.selectedSubCategory = ""
                        if (newIdx == 0 && !expenseCategories.contains(editorState.selectedCategory)) {
                            editorState.selectedCategory = expenseCategories.firstOrNull() ?: "餐饮"
                        } else if (newIdx == 1 && !incomeCategories.contains(editorState.selectedCategory)) {
                            editorState.selectedCategory = incomeCategories.firstOrNull() ?: "工资"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 2. Hero Card: Amount + Inline Remark
            item {
                RecordEditorHeroCard(
                    context = context,
                    hostView = hostView,
                    isCurrencyEnabled = isCurrencyEnabled,
                    isDark = isDark,
                    editorState = editorState
                )
            }

            // 3. Collapsible Category Picker (Expense / Income) OR Counterparty (Liability / Lend)
            // 支出/收入 ↔ 负债/借出 切换时用带尺寸过渡的 AnimatedContent，让卡片高度与内容平滑衔接。
            item {
                RecordEditorTypeZoneCard(
                    context = context,
                    hostView = hostView,
                    isSubCategoryEnabled = isSubCategoryEnabled,
                    isDark = isDark,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                    editorState = editorState,
                    zoneAnimMs = zoneAnimMs,
                    zoneExitMs = zoneExitMs
                )
            }

            // 4. Unified Options Card: Date/Time, Asset, Photo Remark, Budget Switch
            item {
                RecordEditorOptionsCard(
                    context = context,
                    isEditMode = isEditMode,
                    selectableLedgers = selectableLedgers,
                    isMultiLedgerEnabled = isMultiLedgerEnabled,
                    existingTx = existingTx,
                    isAssetEnabled = isAssetEnabled,
                    isBudgetFeatureEnabled = isBudgetFeatureEnabled,
                    isCurrencyEnabled = isCurrencyEnabled,
                    isPhotoBackupEnabled = isPhotoBackupEnabled,
                    selectableAssets = selectableAssets,
                    editorState = editorState,
                    isAaLedgerSelected = isAaLedgerSelected,
                    zoneAnimMs = zoneAnimMs,
                    zoneExitMs = zoneExitMs,
                    formattedDateTime = formattedDateTime,
                    photoBitmap = photoBitmap,
                    launchPhotoPicker = ::launchPhotoPicker,
                    removeCurrentPhoto = ::removeCurrentPhoto
                )
            }

            // 5. Save / Delete / Revoke Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiuixGlassTextButton(
                        text = if (isEditMode) "保存修改" else "保 存",
                        primary = true,
                        onClick = { performSave() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isEditMode && existingTx != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MiuixGlassTextButton(
                                text = "删除",
                                onClick = { editorState.showDeleteConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                            MiuixGlassTextButton(
                                text = "撤回（还原资产）",
                                onClick = { editorState.showRevokeConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        RecordEditorCoreDialogs(
            context = context,
            hostView = hostView,
            allAssets = allAssets,
            existingTx = existingTx,
            isCurrencyEnabled = isCurrencyEnabled,
            editorState = editorState,
            viewModel = viewModel,
            onFinish = onFinish,
            launchPhotoAction = ::launchPhotoAction
        )
        RecordEditorPayerRoleDialog(
            context = context,
            isDark = isDark,
            editorState = editorState
        )
        RecordEditorPhotoPreviewOverlay(
            editorState = editorState,
            photoBitmap = photoBitmap
        )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordEditorHeroCard(
    context: Context,
    hostView: android.view.View,
    isCurrencyEnabled: Boolean,
    isDark: Boolean,
    editorState: RecordEditorState
) {
    val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
    val typeAccentColor = when (editorState.typeTabIndex) {
        0 -> Color(0xFF4CAF50) // 支出（与全局 expense_green 一致）
        1 -> Color(0xFFFF5252) // 收入（与全局 income_red 一致）
        else -> MiuixTheme.colorScheme.primary // 负债 / 借出
    }
    val displaySymbol = editorState.currencySymbol.ifBlank { "¥" }
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Amount hero input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(typeAccentColor.copy(alpha = if (isDark) 0.16f else 0.10f))
                        .then(
                            if (isCurrencyEnabled) Modifier.clickable { editorState.showCurrencyDialog = true }
                            else Modifier
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = displaySymbol,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = typeAccentColor
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                MiuixInlineTextField(
                    value = editorState.amountText,
                    onValueChange = { editorState.amountText = sanitizeDecimalAmount(it) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TextStyle(
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    ),
                    placeholder = "0.00",
                    placeholderTextStyle = TextStyle(
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
                    ),
                    cursorColor = typeAccentColor,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val discountActive = editorState.discountOriginalAmount > 0.0
                Text(
                    text = if (discountActive) "优惠已设" else "优惠",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (discountActive) typeAccentColor else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (discountActive) typeAccentColor.copy(alpha = 0.14f)
                            else MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
                        )
                        .clickable { editorState.showDiscountDialog = true }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )

            // Inline remark input
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "备注",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.width(42.dp)
                )
                MiuixInlineTextField(
                    value = editorState.remarkText,
                    onValueChange = { editorState.remarkText = it },
                    textStyle = TextStyle(
                        fontSize = 14.5.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    ),
                    placeholder = "添加备注（可选，支持 #标签）",
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val tagBtnActive = editorState.showTagBar || editorState.selectedTags.isNotEmpty()
                Text(
                    text = if (editorState.selectedTags.isEmpty()) "#" else "# ${editorState.selectedTags.size}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (tagBtnActive) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (tagBtnActive) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
                        )
                        .clickable {
                            com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                            editorState.showTagBar = !editorState.showTagBar
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            var isLocating by remember { mutableStateOf(false) }
            val runLocate = {
                isLocating = true
                LocationHelper.fetchCurrentAddress(context) { address, error ->
                    isLocating = false
                    if (!address.isNullOrBlank()) {
                        editorState.locationText = address
                    } else {
                        MiuixToastHelper.showShort(context, error ?: "定位失败")
                    }
                }
            }
            val locationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                if (results.values.any { it }) {
                    runLocate()
                } else {
                    MiuixToastHelper.showShort(context, "未授予定位权限，可手动输入")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "位置",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.width(42.dp)
                )
                MiuixInlineTextField(
                    value = editorState.locationText,
                    onValueChange = { editorState.locationText = it },
                    textStyle = TextStyle(
                        fontSize = 14.5.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    ),
                    placeholder = "地址 / 门店位置（可选）",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (isLocating) "定位中..." else "定位",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !isLocating) {
                            if (LocationHelper.hasLocationPermission(context)) {
                                runLocate()
                            } else {
                                locationPermissionLauncher.launch(LocationHelper.REQUIRED_PERMISSIONS)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "付款人",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.width(42.dp)
                )
                MiuixInlineTextField(
                    value = editorState.payerLabelText,
                    onValueChange = { editorState.payerLabelText = it },
                    textStyle = TextStyle(
                        fontSize = 14.5.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    ),
                    placeholder = "这笔收支归属的角色或实际付款人（可选）",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "管理",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            editorState.payerRoleInput = ""
                            editorState.payerRoleEditingOld = null
                            editorState.showPayerRoleManager = true
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            if (editorState.payerRoles.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    editorState.payerRoles.forEach { role ->
                        val selectedRole = editorState.payerLabelText.trim() == role
                        Text(
                            text = role,
                            fontSize = 12.sp,
                            fontWeight = if (selectedRole) FontWeight.Medium else FontWeight.Normal,
                            color = if (selectedRole) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selectedRole) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
                                )
                                .clickable {
                                    editorState.payerLabelText = if (selectedRole) "" else role
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (editorState.showTagBar || editorState.selectedTags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    editorState.selectedTags.forEach { tag ->
                        Text(
                            text = "#$tag ×",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                                .clickable {
                                    com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                                    editorState.selectedTags = editorState.selectedTags - tag
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (editorState.showTagBar) {
                        editorState.recentTags.filter { !editorState.selectedTags.contains(it) }.take(8).forEach { tag ->
                            Text(
                                text = "#$tag",
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f))
                                    .clickable {
                                        if (editorState.selectedTags.size >= 5) {
                                            MiuixToastHelper.showShort(context, "单笔最多添加 5 个标签")
                                        } else {
                                            com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                                            editorState.selectedTags = editorState.selectedTags + tag
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = "+ 新建标签",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.09f))
                                .clickable {
                                    editorState.newTagInput = ""
                                    editorState.showNewTagDialog = true
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordEditorTypeZoneCard(
    context: Context,
    hostView: android.view.View,
    isSubCategoryEnabled: Boolean,
    isDark: Boolean,
    expenseCategories: List<String>,
    incomeCategories: List<String>,
    editorState: RecordEditorState,
    zoneAnimMs: Int,
    zoneExitMs: Int
) {
    val editorZone = when (editorState.typeTabIndex) {
        0 -> RecordEditorTypeZone.Categories(isIncome = false)
        1 -> RecordEditorTypeZone.Categories(isIncome = true)
        2 -> RecordEditorTypeZone.Target(isDebt = true)
        else -> RecordEditorTypeZone.Target(isDebt = false)
    }
    AnimatedContent(
        targetState = editorZone,
        transitionSpec = {
            val structural = (initialState is RecordEditorTypeZone.Categories) !=
                (targetState is RecordEditorTypeZone.Categories)
            val content = if (structural) {
                val expanding = targetState is RecordEditorTypeZone.Categories
                val rise = if (expanding) 1f else -1f
                (fadeIn(tween(zoneAnimMs, delayMillis = zoneExitMs)) +
                    slideInVertically(tween(zoneAnimMs, easing = EditorZoneEasing)) {
                        (it * 0.05f * rise).toInt()
                    })
                    .togetherWith(
                        fadeOut(tween(zoneExitMs)) +
                            slideOutVertically(tween(zoneExitMs)) {
                                (it * 0.03f * -rise).toInt()
                            }
                    )
            } else {
                fadeIn(tween(zoneExitMs)) togetherWith fadeOut(tween(zoneExitMs))
            }
            content.using(
                SizeTransform(clip = true) { _, _ ->
                    tween(zoneAnimMs, easing = EditorZoneEasing)
                }
            )
        },
        label = "recordEditorTypeZone"
    ) { zoneState ->
        if (zoneState is RecordEditorTypeZone.Categories) {
            val zoneCategories = remember(zoneState.isIncome) {
                if (zoneState.isIncome) incomeCategories else expenseCategories
            }
        val chipUnselectedBg = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
        val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
        var categoryExpanded by remember { mutableStateOf(true) }
        val inlineSubCategories = remember(isSubCategoryEnabled, editorState.selectedCategory) {
            if (isSubCategoryEnabled && editorState.selectedCategory.isNotEmpty() && editorState.selectedCategory != "自定义") {
                CategoryManager.getSubCategoriesForCurrentLedger(context, editorState.selectedCategory)
            } else {
                emptyList()
            }
        }
        val categorySummary = if (editorState.selectedSubCategory.isNotEmpty()) {
            "${editorState.selectedCategory} · ${editorState.selectedSubCategory}"
        } else if (editorState.selectedCategory == "自定义" && editorState.customCategoryText.isNotBlank()) {
            editorState.customCategoryText
        } else {
            editorState.selectedCategory
        }
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            com.example.budgetapp.util.HapticUtils.tap(
                                hostView,
                                com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER
                            )
                            categoryExpanded = !categoryExpanded
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "分类",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        MiuixTagBadge(
                            text = categorySummary,
                            color = MiuixTheme.colorScheme.primary,
                            backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f),
                            cornerRadius = 8.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                    }
                    Text(
                        text = if (categoryExpanded) "收起 ▴" else "更换 ▾",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                AnimatedVisibility(visible = categoryExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        val rows = zoneCategories.chunked(4)
                        rows.forEachIndexed { rowIdx, rowCats ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowCats.forEachIndexed { colIdx, cat ->
                                    val isSelected = editorState.selectedCategory == cat
                                    val visual = com.example.budgetapp.miuix.record.QuickRecordVisuals.visualFor(
                                        cat,
                                        rowIdx * 4 + colIdx
                                    )
                                    val bgColor = if (isSelected) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    } else {
                                        Color.Transparent
                                    }
                                    val fgColor = if (isSelected) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(bgColor)
                                            .clickable {
                                                com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                if (!isSelected) {
                                                    editorState.selectedCategory = cat
                                                    editorState.selectedSubCategory = ""
                                                }
                                            }
                                            .padding(vertical = 8.dp, horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(androidx.compose.foundation.shape.CircleShape)
                                                .background(visual.background),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            com.example.budgetapp.design.Icon(
                                                painter = androidx.compose.ui.res.painterResource(id = visual.iconRes),
                                                contentDescription = cat,
                                                tint = com.example.budgetapp.miuix.record.QuickRecordVisuals.Ink,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Text(
                                            text = cat,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = fgColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                                repeat(4 - rowCats.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        // 内联完整展示当前选中一级分类的全部二级分类（多行自然换行，无需弹窗或横滑）
                        AnimatedVisibility(visible = inlineSubCategories.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(top = 2.dp),
                                    thickness = 0.5.dp,
                                    color = dividerColor
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${editorState.selectedCategory} · 二级分类",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    if (editorState.selectedSubCategory.isNotEmpty()) {
                                        Text(
                                            text = "取消二级",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                    editorState.selectedSubCategory = ""
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    inlineSubCategories.forEach { sub ->
                                        val isSubSelected = sub == editorState.selectedSubCategory
                                        val subShape = RoundedCornerShape(999.dp)
                                        Box(
                                            modifier = Modifier
                                                .clip(subShape)
                                                .background(
                                                    if (isSubSelected) {
                                                        MiuixTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f)
                                                    } else {
                                                        chipUnselectedBg
                                                    }
                                                )
                                                .then(
                                                    if (isSubSelected) {
                                                        Modifier.border(
                                                            width = 1.dp,
                                                            color = MiuixTheme.colorScheme.primary.copy(alpha = 0.72f),
                                                            shape = subShape
                                                        )
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(
                                                        hostView,
                                                        com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER
                                                    )
                                                    editorState.selectedSubCategory = if (isSubSelected) "" else sub
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = sub,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isSubSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isSubSelected) {
                                                    MiuixTheme.colorScheme.primary
                                                } else {
                                                    MiuixTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (editorState.selectedCategory == "自定义") {
                            Spacer(modifier = Modifier.height(2.dp))
                            TextField(
                                value = editorState.customCategoryText,
                                onValueChange = { editorState.customCategoryText = it },
                                label = "输入自定义分类名称",
                                singleLine = true
                            )
                        }
                    }
                }
            }
        }
        } else {
            val targetZone = zoneState as RecordEditorTypeZone.Target
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.padding(14.dp)) {
                TextField(
                    value = editorState.targetObjectText,
                    onValueChange = { editorState.targetObjectText = it },
                    label = if (targetZone.isDebt) "输入负债对象（必填）" else "输入借出对象（必填）",
                    singleLine = true
                )
            }
        }
        }
    }
}

@Composable
private fun RecordEditorOptionsCard(
    context: Context,
    isEditMode: Boolean,
    selectableLedgers: List<com.example.budgetapp.database.LedgerEntity>,
    isMultiLedgerEnabled: Boolean,
    existingTx: Transaction?,
    isAssetEnabled: Boolean,
    isBudgetFeatureEnabled: Boolean,
    isCurrencyEnabled: Boolean,
    isPhotoBackupEnabled: Boolean,
    selectableAssets: List<AssetAccount>,
    editorState: RecordEditorState,
    isAaLedgerSelected: Boolean,
    zoneAnimMs: Int,
    zoneExitMs: Int,
    formattedDateTime: String,
    photoBitmap: Bitmap?,
    launchPhotoPicker: () -> Unit,
    removeCurrentPhoto: () -> Unit
) {
    val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        ArrowPreference(
            title = "日期与时间",
            endActions = {
                Text(
                    text = formattedDateTime,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            },
            onClick = {
                val cal = Calendar.getInstance().apply { timeInMillis = editorState.timestampMillis }
                MiuixDatePickerHelper.showDatePicker(
                    context,
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH)
                ) { y, m, d ->
                    cal.set(Calendar.YEAR, y)
                    cal.set(Calendar.MONTH, m - 1)
                    cal.set(Calendar.DAY_OF_MONTH, d)
                    editorState.timestampMillis = cal.timeInMillis
                    MiuixDatePickerHelper.showTimePicker(
                        context,
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE)
                    ) { h, min ->
                        cal.set(Calendar.HOUR_OF_DAY, h)
                        cal.set(Calendar.MINUTE, min)
                        editorState.timestampMillis = cal.timeInMillis
                    }
                }
            }
        )
        if (isMultiLedgerEnabled && selectableLedgers.isNotEmpty()) {
            val selectedLedgerIdx = selectableLedgers.indexOfFirst { it.id == editorState.selectedLedgerId }.coerceAtLeast(0)
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            GlassDropdownPreference(
                backdrop = LocalMiuixBackdrop.current,
                title = "所属账本",
                items = selectableLedgers.map { ledger ->
                    if (ledger.isAaMode) "${ledger.name} (AA)" else ledger.name
                },
                selectedIndex = selectedLedgerIdx,
                onSelectedIndexChange = { idx ->
                    if (idx in selectableLedgers.indices) {
                        editorState.selectedLedgerId = selectableLedgers[idx].id
                        editorState.ledgerInitialized = true
                    }
                }
            )
            if (isAaLedgerSelected) {
                Text(
                    text = "AA 账本快捷记账：默认自己买单 · 全员均摊，仅记录支出且不直接变动个人资产余额",
                    fontSize = 12.sp,
                    color = FinanceColors.warning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }
        if (!isAaLedgerSelected && isAssetEnabled && selectableAssets.isNotEmpty()) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            GlassDropdownPreference(
                backdrop = LocalMiuixBackdrop.current,
                title = "关联资产账户",
                items = selectableAssets.map { it.name },
                selectedIndex = editorState.selectedAssetIndex.coerceIn(0, selectableAssets.lastIndex),
                onSelectedIndexChange = { editorState.selectedAssetIndex = it }
            )
        }
        if (!isAaLedgerSelected && (isPhotoBackupEnabled || editorState.photoPath.isNotEmpty())) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            if (editorState.photoPath.isEmpty()) {
                ArrowPreference(
                    title = "照片备注",
                    endActions = {
                        Text(
                            text = "添加",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    },
                    onClick = { launchPhotoPicker() }
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "照片备注",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .clickable { editorState.showFullPhotoPreview = true },
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = photoBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "照片备注预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = "查看",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                    Text(
                        text = "更换",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { launchPhotoPicker() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    Text(
                        text = "删除",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { removeCurrentPhoto() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = isBudgetFeatureEnabled && editorState.typeTabIndex == 0,
            enter = editorRowEnter(zoneAnimMs),
            exit = editorRowExit(zoneExitMs)
        ) {
            Column(Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                SwitchPreference(
                    title = "不计入本月预算",
                    checked = editorState.excludeFromBudget,
                    onCheckedChange = { editorState.excludeFromBudget = it }
                )
            }
        }
        AnimatedVisibility(
            visible = editorState.typeTabIndex == 0 || editorState.typeTabIndex == 1,
            enter = editorRowEnter(zoneAnimMs),
            exit = editorRowExit(zoneExitMs)
        ) {
            Column(Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                MiuixSwitchPreference(
                    title = "不计入收支统计",
                    summary = "代收代付、过账资金可开启；不影响资产余额，也与预算标记相互独立",
                    checked = editorState.excludeFromStats,
                    onCheckedChange = { editorState.excludeFromStats = it }
                )
            }
        }
        AnimatedVisibility(
            visible = editorState.typeTabIndex == 0 && !isAaLedgerSelected,
            enter = editorRowEnter(zoneAnimMs),
            exit = editorRowExit(zoneExitMs)
        ) {
            Column(Modifier.fillMaxWidth()) {
            val isFullyReimbursed = existingTx != null && existingTx.hasReimbursement() && existingTx.remainingReimbursableAmount <= 0.004
            if (!isFullyReimbursed) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                MiuixSwitchPreference(
                    title = "标记为待报销",
                    summary = "开启后可在待报销清单中集中跟进与一键核销",
                    checked = editorState.markPendingReimburse,
                    onCheckedChange = { editorState.markPendingReimburse = it }
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            MiuixSwitchPreference(
                title = "按月摊销",
                summary = if (editorState.amortizeEnabled) {
                    val m = (editorState.amortizeMonthsText.trim().toIntOrNull() ?: 12).coerceIn(2, 120)
                    val parsedAmt = editorState.amountText.trim().toDoubleOrNull() ?: 0.0
                    if (parsedAmt > 0.0) {
                        val sym = if (isCurrencyEnabled) editorState.currencySymbol else ""
                        String.format(Locale.CHINA, "连续 %d 个月均摊，每月约 %s%.2f", m, sym, parsedAmt / m)
                    } else {
                        "连续 $m 个月均摊，统计页切换「摊销视角」生效"
                    }
                } else {
                    "大额消费均摊到后续各月，统计页切换「摊销视角」生效"
                },
                checked = editorState.amortizeEnabled,
                onCheckedChange = { editorState.amortizeEnabled = it }
            )
            if (editorState.amortizeEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextField(
                        value = editorState.amortizeMonthsText,
                        onValueChange = { raw -> editorState.amortizeMonthsText = raw.filter { it.isDigit() } },
                        label = "摊销期数（月，2~120）",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("3" to "3个月", "6" to "6个月", "12" to "12个月", "24" to "24个月").forEach { (mVal, mLabel) ->
                            val selected = editorState.amortizeMonthsText == mVal
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        else MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                    )
                                    .clickable { editorState.amortizeMonthsText = mVal }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mLabel,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
            if (!isEditMode) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                MiuixSwitchPreference(
                    title = "同步加入「我的大件」",
                    summary = "自动创建大件卡片，实时追踪日均持有成本",
                    checked = editorState.syncToBigItem,
                    onCheckedChange = { editorState.syncToBigItem = it }
                )
                if (editorState.syncToBigItem) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    ) {
                        TextField(
                            value = editorState.bigItemNameText,
                            onValueChange = { editorState.bigItemNameText = it },
                            label = "大件名称（留空默认取备注或分类）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (isEditMode && existingTx != null && existingTx.type == 0) {
                val sym = if (isCurrencyEnabled) editorState.currencySymbol else ""
                if (existingTx.remainingReimbursableAmount > 0.004) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = dividerColor
                    )
                    MiuixArrowPreference(
                        title = "报销 / 退款抵扣",
                        summary = if (existingTx.hasReimbursement()) {
                            String.format(
                                Locale.CHINA,
                                "已抵扣 %s%.2f · 剩余可抵 %s%.2f",
                                sym, existingTx.reimbursedAmount, sym, existingTx.remainingReimbursableAmount
                            )
                        } else {
                            "发起全额或部分抵扣，并同步入账到资产"
                        },
                        onClick = { editorState.showReimburseDialog = true }
                    )
                }
                if (existingTx.hasReimbursement()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = dividerColor
                    )
                    MiuixArrowPreference(
                        title = "撤销报销 / 退款抵扣",
                        summary = String.format(
                            Locale.CHINA,
                            "清零已抵扣 %s%.2f 并回滚入账资产余额",
                            sym, existingTx.reimbursedAmount
                        ),
                        onClick = { editorState.showRevokeReimburseDialog = true }
                    )
                }
            }
        }
            }
        }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordEditorCoreDialogs(
    context: Context,
    hostView: android.view.View,
    allAssets: List<AssetAccount>,
    existingTx: Transaction?,
    isCurrencyEnabled: Boolean,
    editorState: RecordEditorState,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit,
    launchPhotoAction: (Int) -> Unit
) {
    // 新建场景标签弹窗
    val onConfirmNewTag: (String) -> Unit = { raw ->
        val norm = com.example.budgetapp.util.TagManager.normalizeTag(raw)
        when {
            norm.isEmpty() -> MiuixToastHelper.showShort(context, "请输入标签名称")
            editorState.selectedTags.size >= 5 && !editorState.selectedTags.contains(norm) -> {
                MiuixToastHelper.showShort(context, "单笔最多添加 5 个标签")
            }
            else -> {
                if (!editorState.selectedTags.contains(norm)) {
                    editorState.selectedTags = editorState.selectedTags + norm
                }
                com.example.budgetapp.util.TagManager.recordUsedTags(context, listOf(norm))
                editorState.recentTags = com.example.budgetapp.util.TagManager.getRecentTagsForCurrentLedger(context)
                editorState.showNewTagDialog = false
            }
        }
    }
    if (MiuixTheme.isCoui) {
        val newTagDraft = rememberTextFieldState()
        LaunchedEffect(editorState.showNewTagDialog) {
            if (editorState.showNewTagDialog) {
                newTagDraft.edit {
                    replace(0, length, editorState.newTagInput)
                    selection = TextRange(editorState.newTagInput.length)
                }
            }
        }
        CouiInputDialogHost(
            visible = editorState.showNewTagDialog,
            state = newTagDraft,
            title = "新建场景标签",
            placeholder = "输入标签名称（无需输入 #）",
            confirmText = "添加",
            cancelText = "取消",
            onConfirm = { onConfirmNewTag(newTagDraft.text.toString().replace("\n", "")) },
            onDismissRequest = { editorState.showNewTagDialog = false }
        )
    } else {
        WindowDialog(
            show = editorState.showNewTagDialog,
            title = "新建场景标签",
            onDismissRequest = { editorState.showNewTagDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = editorState.newTagInput,
                    onValueChange = { editorState.newTagInput = it.replace("\n", "") },
                    label = "输入标签名称（无需输入 #）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { editorState.showNewTagDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "添加",
                        onClick = { onConfirmNewTag(editorState.newTagInput) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // 报销 / 退款抵扣弹窗
    MiuixReimburseActionDialog(
        tx = if (editorState.showReimburseDialog) existingTx else null,
        assets = allAssets,
        showCurrency = isCurrencyEnabled,
        defaultSymbol = editorState.currencySymbol,
        onDismiss = { editorState.showReimburseDialog = false },
        onMarkPending = {
            val tx = existingTx
            editorState.showReimburseDialog = false
            if (tx != null) {
                com.example.budgetapp.batch.ReconcileMarkerManager.markPendingReimburse(
                    context, listOf(tx.id)
                ) { result ->
                    MiuixToastHelper.showShort(context, result.message)
                    if (result.success) onFinish()
                }
            }
        },
        onConfirm = { txId, deltaAmount, targetAssetId, reimburseTime ->
            viewModel.applyReimbursement(txId, deltaAmount, targetAssetId, reimburseTime) { ok ->
                if (ok) {
                    MiuixToastHelper.showShort(context, "已抵扣 ${String.format(Locale.CHINA, "%.2f", deltaAmount)}")
                    onFinish()
                } else {
                    MiuixToastHelper.showShort(context, "抵扣失败，请检查金额")
                }
            }
            editorState.showReimburseDialog = false
        }
    )

    // 撤销报销 / 退款抵扣确认弹窗
    MiuixRevokeReimburseDialog(
        tx = if (editorState.showRevokeReimburseDialog) existingTx else null,
        showCurrency = isCurrencyEnabled,
        defaultSymbol = editorState.currencySymbol,
        onDismiss = { editorState.showRevokeReimburseDialog = false },
        onConfirm = { txId, revertToPending ->
            viewModel.revokeReimbursement(txId, revertToPending) { ok ->
                if (ok) {
                    MiuixToastHelper.showShort(context, "已撤销抵扣并回滚资产余额")
                    onFinish()
                }
            }
            editorState.showRevokeReimburseDialog = false
        }
    )

    // Sub-category picker dialog (原生 Miuix WindowDialog + 子项毛玻璃)
    if (editorState.subCatPickerParent != null) editorState.lastParentForSub = editorState.subCatPickerParent
    val displayParentForSub = editorState.subCatPickerParent ?: editorState.lastParentForSub ?: ""
    val subs = remember(displayParentForSub) {
        if (displayParentForSub.isNotEmpty()) CategoryManager.getSubCategoriesForCurrentLedger(context, displayParentForSub)
        else emptyList()
    }
    val subCatPickerBody: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            subs.forEach { sub ->
                val isSelected = sub == editorState.selectedSubCategory
                val pillTextColor = if (isSelected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                Box(
                    modifier = Modifier
                        .miuixDialogItemGlass(
                            cornerRadius = 999.dp,
                            fallbackBg = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                            highlighted = isSelected
                        )
                        .clickable {
                            com.example.budgetapp.util.HapticUtils.tap(
                                hostView,
                                com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER
                            )
                            editorState.selectedSubCategory = sub
                            editorState.subCatPickerParent = null
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sub,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = pillTextColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
    val onClearSubCategory: () -> Unit = {
        editorState.selectedSubCategory = ""
        editorState.subCatPickerParent = null
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = editorState.subCatPickerParent != null,
            title = "$displayParentForSub · 二级分类",
            message = "选择细分分类（可跳过）",
            actionRows = listOf(listOf(CouiDialogAction(text = "不选二级分类", onClick = onClearSubCategory, style = CouiButtonStyle.Secondary))),
            onDismissRequest = { editorState.subCatPickerParent = null },
            content = { subCatPickerBody() }
        )
    } else {
        WindowDialog(
            show = editorState.subCatPickerParent != null,
            title = "$displayParentForSub · 二级分类",
            summary = "选择细分分类（可跳过）",
            onDismissRequest = { editorState.subCatPickerParent = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                subCatPickerBody()
                Spacer(modifier = Modifier.height(2.dp))
                TextButton(text = "不选二级分类", onClick = onClearSubCategory, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    val evaluatedForDiscount = editorState.amountText.trim().toDoubleOrNull() ?: 0.0
    com.example.budgetapp.miuix.record.DiscountThreeFieldDialog(
        show = editorState.showDiscountDialog,
        initialOriginal = if (editorState.discountOriginalAmount > 0.0) editorState.discountOriginalAmount else evaluatedForDiscount,
        initialFinal = evaluatedForDiscount,
        accent = MiuixTheme.colorScheme.primary,
        onDismiss = { editorState.showDiscountDialog = false },
        onConfirm = { originalAmount, finalAmount ->
            editorState.discountOriginalAmount = originalAmount
            editorState.amountText = String.format(Locale.US, "%.2f", finalAmount)
            editorState.showDiscountDialog = false
        }
    )

    // Currency Picker Dialog (原生 Miuix WindowDialog / COUI SingleChoiceDialog)
    val currencySymbols = remember { listOf("¥", "$", "€", "£", "HK$", "NT$", "₩", "₽") }
    if (MiuixTheme.isCoui) {
        CouiSingleChoiceDialogHost(
            visible = editorState.showCurrencyDialog,
            title = "选择货币单位",
            items = currencySymbols.map { CouiSingleChoiceItem(it, it) },
            selectedValue = editorState.currencySymbol,
            onItemSelected = { sym ->
                editorState.currencySymbol = sym
                editorState.showCurrencyDialog = false
            },
            onDismissRequest = { editorState.showCurrencyDialog = false }
        )
    } else {
        WindowDialog(
            show = editorState.showCurrencyDialog,
            title = "选择货币单位",
            onDismissRequest = { editorState.showCurrencyDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                currencySymbols.chunked(4).forEach { rowSyms ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowSyms.forEach { sym ->
                            TextButton(
                                text = sym,
                                colors = if (sym == editorState.currencySymbol) {
                                    ButtonDefaults.textButtonColorsPrimary()
                                } else {
                                    ButtonDefaults.textButtonColors()
                                },
                                onClick = {
                                    editorState.currencySymbol = sym
                                    editorState.showCurrencyDialog = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    // Delete Confirmation Dialog (原生 Miuix WindowDialog / COUI CouiConfirmDialog)
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = editorState.showDeleteConfirm && existingTx != null,
            title = "删除账单",
            message = "确定要删除这条记录吗？删除后将无法恢复。",
            confirmText = "删除",
            cancelText = "取消",
            isDestructive = true,
            onConfirm = {
                val tx = existingTx ?: return@CouiConfirmDialog
                viewModel.deleteTransaction(tx) { ok ->
                    editorState.showDeleteConfirm = false
                    if (ok == true) {
                        MiuixToastHelper.showShort(context, "已删除")
                        onFinish()
                    }
                }
            },
            onDismissRequest = { editorState.showDeleteConfirm = false }
        )
    } else {
        WindowDialog(
            show = editorState.showDeleteConfirm && existingTx != null,
            title = "删除账单",
            summary = "确定要删除这条记录吗？删除后将无法恢复。",
            onDismissRequest = { editorState.showDeleteConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { editorState.showDeleteConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "删除",
                    colors = ButtonDefaults.textButtonColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        textColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    onClick = {
                        val tx = existingTx ?: return@TextButton
                        viewModel.deleteTransaction(tx) { ok ->
                            editorState.showDeleteConfirm = false
                            if (ok == true) {
                                MiuixToastHelper.showShort(context, "已删除")
                                onFinish()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Revoke Confirmation Dialog (原生 Miuix WindowDialog / COUI CouiConfirmDialog)
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = editorState.showRevokeConfirm && existingTx != null,
            title = "撤回账单",
            message = "确定要撤回这条记录并还原关联资产余额吗？",
            confirmText = "撤回",
            cancelText = "取消",
            onConfirm = {
                val tx = existingTx ?: return@CouiConfirmDialog
                viewModel.revokeTransaction(tx, tx.assetId) { ok ->
                    editorState.showRevokeConfirm = false
                    if (ok == true) {
                        MiuixToastHelper.showShort(context, "已撤回并还原资产")
                        onFinish()
                    }
                }
            },
            onDismissRequest = { editorState.showRevokeConfirm = false }
        )
    } else {
        WindowDialog(
            show = editorState.showRevokeConfirm && existingTx != null,
            title = "撤回账单",
            summary = "确定要撤回这条记录并还原关联资产余额吗？",
            onDismissRequest = { editorState.showRevokeConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { editorState.showRevokeConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "撤回",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val tx = existingTx ?: return@TextButton
                        viewModel.revokeTransaction(tx, tx.assetId) { ok ->
                            editorState.showRevokeConfirm = false
                            if (ok == true) {
                                MiuixToastHelper.showShort(context, "已撤回并还原资产")
                                onFinish()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 有改动但校验不通过时的退出确认弹窗
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = editorState.unsavedExitError != null,
            title = "无法保存修改",
            message = "${editorState.unsavedExitError ?: ""}。\n\n是否放弃当前修改并退出？",
            confirmText = "放弃并退出",
            cancelText = "继续编辑",
            isDestructive = true,
            onConfirm = {
                editorState.unsavedExitError = null
                editorState.autoSaving = false
                onFinish()
            },
            onDismissRequest = { editorState.unsavedExitError = null }
        )
    } else {
        WindowDialog(
            show = editorState.unsavedExitError != null,
            title = "无法保存修改",
            summary = "${editorState.unsavedExitError ?: ""}。\n\n是否放弃当前修改并退出？",
            onDismissRequest = { editorState.unsavedExitError = null }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "继续编辑",
                    onClick = { editorState.unsavedExitError = null },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "放弃并退出",
                    colors = ButtonDefaults.textButtonColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        textColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    onClick = {
                        editorState.unsavedExitError = null
                        editorState.autoSaving = false
                        onFinish()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Photo Action Dialog (原生 Miuix WindowDialog / COUI CouiActionDialogHost)
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = editorState.showPhotoActionDialog,
            title = "添加照片备注",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "拍照",
                        onClick = {
                            editorState.showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_CAMERA)
                        },
                        style = CouiButtonStyle.Primary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "从相册选择",
                        onClick = {
                            editorState.showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_GALLERY)
                        },
                        style = CouiButtonStyle.Secondary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { editorState.showPhotoActionDialog = false },
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = { editorState.showPhotoActionDialog = false }
        )
    } else {
        WindowDialog(
            show = editorState.showPhotoActionDialog,
            title = "添加照片备注",
            onDismissRequest = { editorState.showPhotoActionDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = "拍照",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        editorState.showPhotoActionDialog = false
                        launchPhotoAction(PhotoActionActivity.ACTION_CAMERA)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "从相册选择",
                    onClick = {
                        editorState.showPhotoActionDialog = false
                        launchPhotoAction(PhotoActionActivity.ACTION_GALLERY)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "取消",
                    onClick = { editorState.showPhotoActionDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun RecordEditorPayerRoleDialog(
    context: Context,
    isDark: Boolean,
    editorState: RecordEditorState
) {
    // 付款人/角色管理弹窗：排序、改名（同步迁移账单）、删除保护（有账单时禁止删除）
    val payerRoleBody: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (MiuixTheme.isCoui) Modifier else Modifier.heightIn(max = 360.dp).bookaVerticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            if (editorState.payerRoles.isEmpty()) {
                Text(
                    text = "当前账本暂无角色，可在下方新增。",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            editorState.payerRoles.forEachIndexed { index, role ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = role,
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    @Composable
                    fun roleAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            color = if (enabled) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.disabledOnSurface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = enabled, onClick = onClick)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    roleAction("↑", enabled = index > 0) {
                        if (com.example.budgetapp.util.PayerRoleManager.moveRole(context, editorState.selectedLedgerId, role, -1)) {
                            editorState.payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(context, editorState.selectedLedgerId)
                        }
                    }
                    roleAction("↓", enabled = index < editorState.payerRoles.lastIndex) {
                        if (com.example.budgetapp.util.PayerRoleManager.moveRole(context, editorState.selectedLedgerId, role, 1)) {
                            editorState.payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(context, editorState.selectedLedgerId)
                        }
                    }
                    roleAction("改名") {
                        editorState.payerRoleEditingOld = role
                        editorState.payerRoleInput = role
                    }
                    roleAction("删除") {
                        com.example.budgetapp.util.PayerRoleManager.deleteRole(
                            context,
                            editorState.selectedLedgerId,
                            role
                        ) { result ->
                            MiuixToastHelper.showLong(context, result.message)
                            if (result.success) {
                                editorState.payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(
                                    context, editorState.selectedLedgerId
                                )
                                if (editorState.payerLabelText.trim() == role) editorState.payerLabelText = ""
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MiuixInlineTextField(
                value = editorState.payerRoleInput,
                onValueChange = { editorState.payerRoleInput = it },
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface
                ),
                placeholder = if (editorState.payerRoleEditingOld != null) "输入新的角色名称" else "新增角色名称",
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (editorState.payerRoleEditingOld != null) "保存" else "添加",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val input = editorState.payerRoleInput.trim()
                        if (input.isEmpty()) {
                            MiuixToastHelper.showShort(context, "请输入角色名称")
                            return@clickable
                        }
                        val editingOld = editorState.payerRoleEditingOld
                        if (editingOld != null) {
                            com.example.budgetapp.util.PayerRoleManager.renameRoleWithMigration(
                                context,
                                editorState.selectedLedgerId,
                                editingOld,
                                input
                            ) { result ->
                                MiuixToastHelper.showLong(context, result.message)
                                if (result.success) {
                                    if (editorState.payerLabelText.trim() == editingOld) editorState.payerLabelText = input
                                    editorState.payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(
                                        context, editorState.selectedLedgerId
                                    )
                                    editorState.payerRoleEditingOld = null
                                    editorState.payerRoleInput = ""
                                }
                            }
                        } else {
                            if (com.example.budgetapp.util.PayerRoleManager.addRole(
                                    context, editorState.selectedLedgerId, input
                                )
                            ) {
                                editorState.payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(
                                    context, editorState.selectedLedgerId
                                )
                                editorState.payerRoleInput = ""
                            } else {
                                MiuixToastHelper.showShort(context, "角色已存在或数量已达上限")
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            if (editorState.payerRoleEditingOld != null) {
                Text(
                    text = "取消改名",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            editorState.payerRoleEditingOld = null
                            editorState.payerRoleInput = ""
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
    }
    val payerRoleSummary = "角色按账本保存，可调整顺序、改名或删除；改名会同步迁移该账本下的历史账单，仍有账单使用的角色禁止删除。"
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = editorState.showPayerRoleManager,
            title = "付款人角色管理",
            message = payerRoleSummary,
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "关闭",
                        onClick = { editorState.showPayerRoleManager = false },
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { editorState.showPayerRoleManager = false }
        ) {
            payerRoleBody()
        }
    } else {
        WindowDialog(
            show = editorState.showPayerRoleManager,
            title = "付款人角色管理",
            summary = payerRoleSummary,
            onDismissRequest = { editorState.showPayerRoleManager = false }
        ) {
            payerRoleBody()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    text = "关闭",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { editorState.showPayerRoleManager = false }
                )
            }
        }
    }
}

@Composable
private fun RecordEditorPhotoPreviewOverlay(
    editorState: RecordEditorState,
    photoBitmap: Bitmap?
) {
    // Full-screen photo preview overlay
    if (editorState.showFullPhotoPreview && photoBitmap != null) {
        BackHandler { editorState.showFullPhotoPreview = false }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f))
                .clickable { editorState.showFullPhotoPreview = false },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = photoBitmap.asImageBitmap(),
                contentDescription = "照片备注大图",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            )
        }
    }
}

private fun loadBitmapFromPathOrUri(context: Context, pathOrUri: String): Bitmap? {
    return try {
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
            context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        } else {
            BitmapFactory.decodeFile(pathOrUri, opts)
        }
    } catch (_: Exception) {
        null
    }
}
