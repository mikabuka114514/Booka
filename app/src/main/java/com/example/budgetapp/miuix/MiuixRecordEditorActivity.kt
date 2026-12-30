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

    // Form states
    var initializedFromExisting by remember { mutableStateOf(false) }
    var typeTabIndex by remember { mutableIntStateOf(0) } // 0=支出, 1=收入, 2=负债, 3=借出
    var amountText by remember { mutableStateOf("") }
    var discountOriginalAmount by remember { mutableStateOf(0.0) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(expenseCategories.firstOrNull() ?: "餐饮") }
    var selectedSubCategory by remember { mutableStateOf("") }
    var customCategoryText by remember { mutableStateOf("") }
    var targetObjectText by remember { mutableStateOf("") }
    var locationText by remember { mutableStateOf("") }
    var payerLabelText by remember { mutableStateOf("") }
    var payerRoles by remember { mutableStateOf<List<String>>(emptyList()) }
    var showPayerRoleManager by remember { mutableStateOf(false) }
    var payerRoleInput by remember { mutableStateOf("") }
    var payerRoleEditingOld by remember { mutableStateOf<String?>(null) }
    var remarkText by remember { mutableStateOf("") }
    var photoPath by remember { mutableStateOf("") }
    var excludeFromBudget by remember { mutableStateOf(false) }
    var excludeFromStats by remember { mutableStateOf(false) }
    var markPendingReimburse by remember { mutableStateOf(false) }
    var amortizeEnabled by remember { mutableStateOf(false) }
    var amortizeMonthsText by remember { mutableStateOf("12") }
    var syncToBigItem by remember { mutableStateOf(false) }
    var bigItemNameText by remember { mutableStateOf("") }
    var selectedTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var showTagBar by remember { mutableStateOf(false) }
    var showNewTagDialog by remember { mutableStateOf(false) }
    var newTagInput by remember { mutableStateOf("") }
    var recentTags by remember { mutableStateOf(com.example.budgetapp.util.TagManager.getRecentTagsForCurrentLedger(context)) }
    var currencySymbol by remember {
        mutableStateOf(prefs.getString("default_currency_symbol", "¥") ?: "¥")
    }
    var selectedAssetIndex by remember { mutableIntStateOf(0) }
    var selectedLedgerId by remember { mutableLongStateOf(com.example.budgetapp.util.LedgerManager.DEFAULT_LEDGER_ID) }
    var ledgerInitialized by remember { mutableStateOf(false) }
    val selectedLedgerEntity = remember(selectableLedgers, selectedLedgerId) {
        selectableLedgers.firstOrNull { it.id == selectedLedgerId }
    }
    LaunchedEffect(selectedLedgerId) {
        payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(context, selectedLedgerId)
    }
    val isAaLedgerSelected = !isEditMode && isMultiLedgerEnabled && (selectedLedgerEntity?.isAaMode == true)
    LaunchedEffect(isAaLedgerSelected) {
        if (isAaLedgerSelected && typeTabIndex != 0) {
            typeTabIndex = 0
            if (!expenseCategories.contains(selectedCategory)) {
                selectedCategory = expenseCategories.firstOrNull() ?: "餐饮"
                selectedSubCategory = ""
            }
        }
    }
    var timestampMillis by remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, initialDate.year)
            set(Calendar.MONTH, initialDate.monthValue - 1)
            set(Calendar.DAY_OF_MONTH, initialDate.dayOfMonth)
        }
        mutableLongStateOf(cal.timeInMillis)
    }

    // Sub-category picker & dialog states
    var subCatPickerParent by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showRevokeConfirm by remember { mutableStateOf(false) }
    var showReimburseDialog by remember { mutableStateOf(false) }
    var showRevokeReimburseDialog by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showPhotoActionDialog by remember { mutableStateOf(false) }
    var showFullPhotoPreview by remember { mutableStateOf(false) }

    // 退出自动保存状态：预填完成时的表单快照、保存中标记、校验失败退出确认文案
    var baselineFormSignature by remember { mutableStateOf<String?>(null) }
    var autoSaving by remember { mutableStateOf(false) }
    var unsavedExitError by remember { mutableStateOf<String?>(null) }

    fun formSignature(): String = listOf(
        typeTabIndex.toString(),
        amountText,
        discountOriginalAmount.toString(),
        selectedCategory,
        selectedSubCategory,
        customCategoryText,
        targetObjectText,
        locationText,
        payerLabelText,
        remarkText,
        photoPath,
        excludeFromBudget.toString(),
        excludeFromStats.toString(),
        markPendingReimburse.toString(),
        amortizeEnabled.toString(),
        amortizeMonthsText,
        selectedTags.joinToString("\u0002"),
        currencySymbol,
        selectedAssetIndex.toString(),
        selectedLedgerId.toString(),
        timestampMillis.toString()
    ).joinToString("\u0001")

    fun validateForm(): Pair<RecordEditorFormValues?, String?> {
        val amount = amountText.toDoubleOrNull()
        val txType = when (typeTabIndex) {
            1 -> 1
            2 -> 3
            3 -> 4
            else -> 0
        }
        val error = OpenItemValidationPolicy.validateConvertibleFromTransaction(existingTx, txType)
            ?: OpenItemValidationPolicy.validateDraftForSave(
                txType,
                amount,
                selectedCategory,
                customCategoryText.trim(),
                targetObjectText.trim(),
                isAaLedgerSelected
            )
        if (error != null) {
            return null to error
        }
        val finalCategory = when (txType) {
            3 -> "借入"
            4 -> "借出"
            else -> if (selectedCategory == "自定义") customCategoryText.trim() else selectedCategory
        }
        val finalTarget = if (txType == 3 || txType == 4) targetObjectText.trim() else ""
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
            timestampMillis,
            txType,
            values.finalCategory,
            amount,
            noteText,
            remarkText.trim()
        ).apply {
            this.assetId = assetId
            this.currencySymbol = currencySymbol
            this.subCategory = if (txType == 0 || txType == 1) selectedSubCategory else ""
            this.targetObject = values.finalTarget
            this.excludeFromBudget = if (txType == 0) excludeFromBudget else false
            this.excludeFromStats = if (txType == 0 || txType == 1) excludeFromStats else false
            this.originalAmount = if (txType == 0 || txType == 1) {
                com.example.budgetapp.util.DiscountCalculator.normalizeOriginal(amount, discountOriginalAmount)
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
                    markPendingReimburse -> Transaction.REIMBURSE_PENDING
                    clampedReimbursed > 0.004 -> Transaction.REIMBURSE_DONE
                    else -> Transaction.REIMBURSE_NONE
                }
            } else {
                this.reimburseStatus = Transaction.REIMBURSE_NONE
                this.reimbursedAmount = 0.0
                this.reimburseTime = 0L
                this.reimburseAssetId = 0
            }
            this.amortizeMonths = if (txType == 0 && amortizeEnabled) {
                (amortizeMonthsText.trim().toIntOrNull() ?: 12).coerceIn(2, 120)
            } else {
                0
            }
            val mergedTags = com.example.budgetapp.util.TagManager.mergeTagsWithRemark(selectedTags, remarkText)
            this.tags = com.example.budgetapp.util.TagManager.encodeTags(mergedTags)
            com.example.budgetapp.util.TagManager.recordUsedTags(context, mergedTags)
            this.photoPath = photoPath
            this.location = locationText.trim()
            this.payerLabel = payerLabelText.trim()
            this.ledgerId = if (isMultiLedgerEnabled && selectedLedgerId > 0L) {
                selectedLedgerId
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
        if (!isEditMode && !ledgerInitialized && allLedgers.isNotEmpty()) {
            selectedLedgerId = com.example.budgetapp.util.LedgerManager.resolveInAppDefaultTargetLedgerId(
                context, allLedgers
            )
            ledgerInitialized = true
        }
    }

    // Pre-fill default asset for new transaction
    LaunchedEffect(selectableAssets, isEditMode) {
        if (!isEditMode && selectedAssetIndex == 0 && selectableAssets.size > 1) {
            val defaultId = assistantConfig.defaultAssetId
            val idx = selectableAssets.indexOfFirst { it.id == defaultId }
            if (idx > 0) selectedAssetIndex = idx
        }
    }

    // Pre-fill last payer/role for new transaction from the selected ledger
    var payerPrefilled by remember { mutableStateOf(false) }
    LaunchedEffect(allLedgers, isEditMode, selectedLedgerId, ledgerInitialized) {
        if (isEditMode || !rememberPayerEnabled || payerPrefilled) return@LaunchedEffect
        if (!ledgerInitialized) return@LaunchedEffect
        payerPrefilled = true
        val saved = com.example.budgetapp.util.PayerLabelMemory.getLastPayer(
            context, selectedLedgerId
        )
        if (saved.isNotEmpty() && payerLabelText.isBlank()) {
            payerLabelText = saved
        }
    }

    // Pre-fill existing transaction once loaded
    LaunchedEffect(existingTx, selectableAssets) {
        val tx = existingTx ?: return@LaunchedEffect
        if (initializedFromExisting) return@LaunchedEffect
        initializedFromExisting = true

        typeTabIndex = when (tx.type) {
            1 -> 1
            3 -> 2
            4 -> 3
            else -> 0
        }
        amountText = String.format(Locale.US, "%.2f", tx.amount)
        discountOriginalAmount = tx.originalAmount
        timestampMillis = tx.date
        remarkText = ThemeConfig.extractEditableRemark(tx.note, tx.remark)
        photoPath = tx.photoPath ?: ""
            targetObjectText = tx.targetObject ?: ""
            locationText = tx.location ?: ""
            payerLabelText = tx.payerLabel ?: ""
        excludeFromBudget = tx.excludeFromBudget
        excludeFromStats = tx.excludeFromStats
        markPendingReimburse = tx.type == 0 && tx.reimburseStatus == Transaction.REIMBURSE_PENDING
        amortizeEnabled = tx.type == 0 && tx.amortizeMonths >= 2
        if (tx.amortizeMonths >= 2) {
            amortizeMonthsText = tx.amortizeMonths.toString()
        }
        selectedTags = com.example.budgetapp.util.TagManager.parseTags(tx.tags)
        if (!tx.currencySymbol.isNullOrEmpty()) {
            currencySymbol = tx.currencySymbol
        }
        selectedSubCategory = tx.subCategory ?: ""

        val listForType = if (typeTabIndex == 1) incomeCategories else expenseCategories
        val txCat = tx.category ?: ""
        if (typeTabIndex == 0 || typeTabIndex == 1) {
            if (listForType.contains(txCat)) {
                selectedCategory = txCat
            } else if (txCat.isNotEmpty()) {
                selectedCategory = "自定义"
                customCategoryText = txCat
            }
        }
        if (tx.assetId != 0) {
            val idx = selectableAssets.indexOfFirst { it.id == tx.assetId }
            if (idx >= 0) selectedAssetIndex = idx
        }
        if (tx.ledgerId > 0L) {
            selectedLedgerId = tx.ledgerId
            ledgerInitialized = true
        }
        baselineFormSignature = formSignature()
    }

    val zoneAnimMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(context, EDITOR_ZONE_ANIM_MS)
    val zoneExitMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(context, EDITOR_ZONE_EXIT_MS)
    val formattedDateTime = remember(timestampMillis) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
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

        val assetId = if (isAssetEnabled && selectedAssetIndex in selectableAssets.indices) {
            selectableAssets[selectedAssetIndex].id
        } else 0

        // AA 账本快捷入账分流：默认自己买单 + 全员均摊，不写入个人 transactions 与资产余额
        val liveTargetLedger = selectableLedgers.firstOrNull { it.id == selectedLedgerId }
        if (!isEditMode && isMultiLedgerEnabled && liveTargetLedger != null && liveTargetLedger.isAaMode) {
            val appCtx = context.applicationContext
            val aaLedgerId = liveTargetLedger.id
            val aaSub = selectedSubCategory
            val aaRemark = remarkText.trim()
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
                        timestampMillis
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

        val noteText = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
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
                val optionalBigItem = if (txType == 0 && !isAaLedgerSelected && syncToBigItem) {
                    val itemName = bigItemNameText.trim()
                        .ifEmpty { remarkText.trim() }
                        .ifEmpty { selectedSubCategory.ifBlank { finalCategory } }
                    com.example.budgetapp.database.BigItem(
                        itemName,
                        finalCategory,
                        amount,
                        timestampMillis,
                        if (amortizeEnabled) newTx.amortizeMonths else 0
                    ).apply {
                        this.subCategory = selectedSubCategory
                        this.note = remarkText.trim()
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
                            timestampMillis - windowMs,
                            timestampMillis + windowMs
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
        if (autoSaving) return
        if (!isEditMode || !initializedFromExisting || existingTx == null) {
            onFinish()
            return
        }
        val baseline = baselineFormSignature
        if (baseline == null || formSignature() == baseline) {
            onFinish()
            return
        }
        val (values, error) = validateForm()
        if (values == null) {
            unsavedExitError = error ?: "当前修改无法保存"
            return
        }
        val assetId = if (isAssetEnabled && selectedAssetIndex in selectableAssets.indices) {
            selectableAssets[selectedAssetIndex].id
        } else 0
        val noteText = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
        val newTx = buildTransactionForSave(values, assetId, noteText)
        autoSaving = true
        viewModel.updateTransactionWithAssetSync(existingTx, newTx) { ok ->
            autoSaving = false
            if (ok == true) {
                MiuixToastHelper.showShort(context.applicationContext, "已保存修改")
                onFinish()
            } else {
                unsavedExitError = "保存失败，修改未生效"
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
                                photoPath = uri
                            }
                        }
                    }
                }
            )
        }
        context.startActivity(intent)
    }

    fun launchPhotoPicker() {
        showPhotoActionDialog = true
    }

    fun removeCurrentPhoto() {
        val path = photoPath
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
        photoPath = ""
        MiuixToastHelper.showShort(context, "已移除照片备注")
    }

    val photoBitmap by produceState<Bitmap?>(initialValue = null, key1 = photoPath) {
        value = if (photoPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                loadBitmapFromPathOrUri(context, photoPath)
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
                    selectedTabIndex = typeTabIndex,
                    onTabSelected = { newIdx ->
                        typeTabIndex = newIdx
                        selectedSubCategory = ""
                        if (newIdx == 0 && !expenseCategories.contains(selectedCategory)) {
                            selectedCategory = expenseCategories.firstOrNull() ?: "餐饮"
                        } else if (newIdx == 1 && !incomeCategories.contains(selectedCategory)) {
                            selectedCategory = incomeCategories.firstOrNull() ?: "工资"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 2. Hero Card: Amount + Inline Remark
            item {
                val dividerColor = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
                val typeAccentColor = when (typeTabIndex) {
                    0 -> Color(0xFF4CAF50) // 支出（与全局 expense_green 一致）
                    1 -> Color(0xFFFF5252) // 收入（与全局 income_red 一致）
                    else -> MiuixTheme.colorScheme.primary // 负债 / 借出
                }
                val displaySymbol = currencySymbol.ifBlank { "¥" }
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
                                        if (isCurrencyEnabled) Modifier.clickable { showCurrencyDialog = true }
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
                                value = amountText,
                                onValueChange = { amountText = sanitizeDecimalAmount(it) },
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
                            val discountActive = discountOriginalAmount > 0.0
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
                                    .clickable { showDiscountDialog = true }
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
                                value = remarkText,
                                onValueChange = { remarkText = it },
                                textStyle = TextStyle(
                                    fontSize = 14.5.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                placeholder = "添加备注（可选，支持 #标签）",
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val tagBtnActive = showTagBar || selectedTags.isNotEmpty()
                            Text(
                                text = if (selectedTags.isEmpty()) "#" else "# ${selectedTags.size}",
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
                                        showTagBar = !showTagBar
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
                                    locationText = address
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
                                value = locationText,
                                onValueChange = { locationText = it },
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
                                value = payerLabelText,
                                onValueChange = { payerLabelText = it },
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
                                        payerRoleInput = ""
                                        payerRoleEditingOld = null
                                        showPayerRoleManager = true
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (payerRoles.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                payerRoles.forEach { role ->
                                    val selectedRole = payerLabelText.trim() == role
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
                                                payerLabelText = if (selectedRole) "" else role
                                            }
                                            .padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        if (showTagBar || selectedTags.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                selectedTags.forEach { tag ->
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
                                                selectedTags = selectedTags - tag
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                if (showTagBar) {
                                    recentTags.filter { !selectedTags.contains(it) }.take(8).forEach { tag ->
                                        Text(
                                            text = "#$tag",
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f))
                                                .clickable {
                                                    if (selectedTags.size >= 5) {
                                                        MiuixToastHelper.showShort(context, "单笔最多添加 5 个标签")
                                                    } else {
                                                        com.example.budgetapp.util.HapticUtils.tap(hostView, com.example.budgetapp.util.HapticUtils.Scope.TAB_FILTER)
                                                        selectedTags = selectedTags + tag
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
                                                newTagInput = ""
                                                showNewTagDialog = true
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Collapsible Category Picker (Expense / Income) OR Counterparty (Liability / Lend)
            // 支出/收入 ↔ 负债/借出 切换时用带尺寸过渡的 AnimatedContent，让卡片高度与内容平滑衔接。
            item {
                val editorZone = when (typeTabIndex) {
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
                    val inlineSubCategories = remember(isSubCategoryEnabled, selectedCategory) {
                        if (isSubCategoryEnabled && selectedCategory.isNotEmpty() && selectedCategory != "自定义") {
                            CategoryManager.getSubCategoriesForCurrentLedger(context, selectedCategory)
                        } else {
                            emptyList()
                        }
                    }
                    val categorySummary = if (selectedSubCategory.isNotEmpty()) {
                        "$selectedCategory · $selectedSubCategory"
                    } else if (selectedCategory == "自定义" && customCategoryText.isNotBlank()) {
                        customCategoryText
                    } else {
                        selectedCategory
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
                                                val isSelected = selectedCategory == cat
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
                                                                selectedCategory = cat
                                                                selectedSubCategory = ""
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
                                                    text = "$selectedCategory · 二级分类",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                                )
                                                if (selectedSubCategory.isNotEmpty()) {
                                                    Text(
                                                        text = "取消二级",
                                                        fontSize = 12.sp,
                                                        color = MiuixTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .clickable {
                                                                com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                                selectedSubCategory = ""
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
                                                    val isSubSelected = sub == selectedSubCategory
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
                                                                selectedSubCategory = if (isSubSelected) "" else sub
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

                                    if (selectedCategory == "自定义") {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        TextField(
                                            value = customCategoryText,
                                            onValueChange = { customCategoryText = it },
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
                                value = targetObjectText,
                                onValueChange = { targetObjectText = it },
                                label = if (targetZone.isDebt) "输入负债对象（必填）" else "输入借出对象（必填）",
                                singleLine = true
                            )
                        }
                    }
                    }
                }
            }

            // 4. Unified Options Card: Date/Time, Asset, Photo Remark, Budget Switch
            item {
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
                            val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
                            MiuixDatePickerHelper.showDatePicker(
                                context,
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH) + 1,
                                cal.get(Calendar.DAY_OF_MONTH)
                            ) { y, m, d ->
                                cal.set(Calendar.YEAR, y)
                                cal.set(Calendar.MONTH, m - 1)
                                cal.set(Calendar.DAY_OF_MONTH, d)
                                timestampMillis = cal.timeInMillis
                                MiuixDatePickerHelper.showTimePicker(
                                    context,
                                    cal.get(Calendar.HOUR_OF_DAY),
                                    cal.get(Calendar.MINUTE)
                                ) { h, min ->
                                    cal.set(Calendar.HOUR_OF_DAY, h)
                                    cal.set(Calendar.MINUTE, min)
                                    timestampMillis = cal.timeInMillis
                                }
                            }
                        }
                    )
                    if (isMultiLedgerEnabled && selectableLedgers.isNotEmpty()) {
                        val selectedLedgerIdx = selectableLedgers.indexOfFirst { it.id == selectedLedgerId }.coerceAtLeast(0)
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
                                    selectedLedgerId = selectableLedgers[idx].id
                                    ledgerInitialized = true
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
                            selectedIndex = selectedAssetIndex.coerceIn(0, selectableAssets.lastIndex),
                            onSelectedIndexChange = { selectedAssetIndex = it }
                        )
                    }
                    if (!isAaLedgerSelected && (isPhotoBackupEnabled || photoPath.isNotEmpty())) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        if (photoPath.isEmpty()) {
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
                                        .clickable { showFullPhotoPreview = true },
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
                        visible = isBudgetFeatureEnabled && typeTabIndex == 0,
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
                                checked = excludeFromBudget,
                                onCheckedChange = { excludeFromBudget = it }
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = typeTabIndex == 0 || typeTabIndex == 1,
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
                                checked = excludeFromStats,
                                onCheckedChange = { excludeFromStats = it }
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = typeTabIndex == 0 && !isAaLedgerSelected,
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
                                checked = markPendingReimburse,
                                onCheckedChange = { markPendingReimburse = it }
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )
                        MiuixSwitchPreference(
                            title = "按月摊销",
                            summary = if (amortizeEnabled) {
                                val m = (amortizeMonthsText.trim().toIntOrNull() ?: 12).coerceIn(2, 120)
                                val parsedAmt = amountText.trim().toDoubleOrNull() ?: 0.0
                                if (parsedAmt > 0.0) {
                                    val sym = if (isCurrencyEnabled) currencySymbol else ""
                                    String.format(Locale.CHINA, "连续 %d 个月均摊，每月约 %s%.2f", m, sym, parsedAmt / m)
                                } else {
                                    "连续 $m 个月均摊，统计页切换「摊销视角」生效"
                                }
                            } else {
                                "大额消费均摊到后续各月，统计页切换「摊销视角」生效"
                            },
                            checked = amortizeEnabled,
                            onCheckedChange = { amortizeEnabled = it }
                        )
                        if (amortizeEnabled) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextField(
                                    value = amortizeMonthsText,
                                    onValueChange = { raw -> amortizeMonthsText = raw.filter { it.isDigit() } },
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
                                        val selected = amortizeMonthsText == mVal
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    else MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                                )
                                                .clickable { amortizeMonthsText = mVal }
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
                                checked = syncToBigItem,
                                onCheckedChange = { syncToBigItem = it }
                            )
                            if (syncToBigItem) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                                ) {
                                    TextField(
                                        value = bigItemNameText,
                                        onValueChange = { bigItemNameText = it },
                                        label = "大件名称（留空默认取备注或分类）",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        if (isEditMode && existingTx != null && existingTx.type == 0) {
                            val sym = if (isCurrencyEnabled) currencySymbol else ""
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
                                    onClick = { showReimburseDialog = true }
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
                                    onClick = { showRevokeReimburseDialog = true }
                                )
                            }
                        }
                    }
                        }
                    }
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
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                            MiuixGlassTextButton(
                                text = "撤回（还原资产）",
                                onClick = { showRevokeConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 新建场景标签弹窗
        val onConfirmNewTag: (String) -> Unit = { raw ->
            val norm = com.example.budgetapp.util.TagManager.normalizeTag(raw)
            when {
                norm.isEmpty() -> MiuixToastHelper.showShort(context, "请输入标签名称")
                selectedTags.size >= 5 && !selectedTags.contains(norm) -> {
                    MiuixToastHelper.showShort(context, "单笔最多添加 5 个标签")
                }
                else -> {
                    if (!selectedTags.contains(norm)) {
                        selectedTags = selectedTags + norm
                    }
                    com.example.budgetapp.util.TagManager.recordUsedTags(context, listOf(norm))
                    recentTags = com.example.budgetapp.util.TagManager.getRecentTagsForCurrentLedger(context)
                    showNewTagDialog = false
                }
            }
        }
        if (MiuixTheme.isCoui) {
            val newTagDraft = rememberTextFieldState()
            LaunchedEffect(showNewTagDialog) {
                if (showNewTagDialog) {
                    newTagDraft.edit {
                        replace(0, length, newTagInput)
                        selection = TextRange(newTagInput.length)
                    }
                }
            }
            CouiInputDialogHost(
                visible = showNewTagDialog,
                state = newTagDraft,
                title = "新建场景标签",
                placeholder = "输入标签名称（无需输入 #）",
                confirmText = "添加",
                cancelText = "取消",
                onConfirm = { onConfirmNewTag(newTagDraft.text.toString().replace("\n", "")) },
                onDismissRequest = { showNewTagDialog = false }
            )
        } else {
            WindowDialog(
                show = showNewTagDialog,
                title = "新建场景标签",
                onDismissRequest = { showNewTagDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = newTagInput,
                        onValueChange = { newTagInput = it.replace("\n", "") },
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
                            onClick = { showNewTagDialog = false },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "添加",
                            onClick = { onConfirmNewTag(newTagInput) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 报销 / 退款抵扣弹窗
        MiuixReimburseActionDialog(
            tx = if (showReimburseDialog) existingTx else null,
            assets = allAssets,
            showCurrency = isCurrencyEnabled,
            defaultSymbol = currencySymbol,
            onDismiss = { showReimburseDialog = false },
            onMarkPending = {
                val tx = existingTx
                showReimburseDialog = false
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
                showReimburseDialog = false
            }
        )

        // 撤销报销 / 退款抵扣确认弹窗
        MiuixRevokeReimburseDialog(
            tx = if (showRevokeReimburseDialog) existingTx else null,
            showCurrency = isCurrencyEnabled,
            defaultSymbol = currencySymbol,
            onDismiss = { showRevokeReimburseDialog = false },
            onConfirm = { txId, revertToPending ->
                viewModel.revokeReimbursement(txId, revertToPending) { ok ->
                    if (ok) {
                        MiuixToastHelper.showShort(context, "已撤销抵扣并回滚资产余额")
                        onFinish()
                    }
                }
                showRevokeReimburseDialog = false
            }
        )

        // Sub-category picker dialog (原生 Miuix WindowDialog + 子项毛玻璃)
        var lastParentForSub by remember { mutableStateOf<String?>(null) }
        if (subCatPickerParent != null) lastParentForSub = subCatPickerParent
        val displayParentForSub = subCatPickerParent ?: lastParentForSub ?: ""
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
                    val isSelected = sub == selectedSubCategory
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
                                selectedSubCategory = sub
                                subCatPickerParent = null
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
            selectedSubCategory = ""
            subCatPickerParent = null
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = subCatPickerParent != null,
                title = "$displayParentForSub · 二级分类",
                message = "选择细分分类（可跳过）",
                actionRows = listOf(listOf(CouiDialogAction(text = "不选二级分类", onClick = onClearSubCategory, style = CouiButtonStyle.Secondary))),
                onDismissRequest = { subCatPickerParent = null },
                content = { subCatPickerBody() }
            )
        } else {
            WindowDialog(
                show = subCatPickerParent != null,
                title = "$displayParentForSub · 二级分类",
                summary = "选择细分分类（可跳过）",
                onDismissRequest = { subCatPickerParent = null }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    subCatPickerBody()
                    Spacer(modifier = Modifier.height(2.dp))
                    TextButton(text = "不选二级分类", onClick = onClearSubCategory, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        val evaluatedForDiscount = amountText.trim().toDoubleOrNull() ?: 0.0
        com.example.budgetapp.miuix.record.DiscountThreeFieldDialog(
            show = showDiscountDialog,
            initialOriginal = if (discountOriginalAmount > 0.0) discountOriginalAmount else evaluatedForDiscount,
            initialFinal = evaluatedForDiscount,
            accent = MiuixTheme.colorScheme.primary,
            onDismiss = { showDiscountDialog = false },
            onConfirm = { originalAmount, finalAmount ->
                discountOriginalAmount = originalAmount
                amountText = String.format(Locale.US, "%.2f", finalAmount)
                showDiscountDialog = false
            }
        )

        // Currency Picker Dialog (原生 Miuix WindowDialog / COUI SingleChoiceDialog)
        val currencySymbols = remember { listOf("¥", "$", "€", "£", "HK$", "NT$", "₩", "₽") }
        if (MiuixTheme.isCoui) {
            CouiSingleChoiceDialogHost(
                visible = showCurrencyDialog,
                title = "选择货币单位",
                items = currencySymbols.map { CouiSingleChoiceItem(it, it) },
                selectedValue = currencySymbol,
                onItemSelected = { sym ->
                    currencySymbol = sym
                    showCurrencyDialog = false
                },
                onDismissRequest = { showCurrencyDialog = false }
            )
        } else {
            WindowDialog(
                show = showCurrencyDialog,
                title = "选择货币单位",
                onDismissRequest = { showCurrencyDialog = false }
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
                                    colors = if (sym == currencySymbol) {
                                        ButtonDefaults.textButtonColorsPrimary()
                                    } else {
                                        ButtonDefaults.textButtonColors()
                                    },
                                    onClick = {
                                        currencySymbol = sym
                                        showCurrencyDialog = false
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
                visible = showDeleteConfirm && existingTx != null,
                title = "删除账单",
                message = "确定要删除这条记录吗？删除后将无法恢复。",
                confirmText = "删除",
                cancelText = "取消",
                isDestructive = true,
                onConfirm = {
                    val tx = existingTx ?: return@CouiConfirmDialog
                    viewModel.deleteTransaction(tx) { ok ->
                        showDeleteConfirm = false
                        if (ok == true) {
                            MiuixToastHelper.showShort(context, "已删除")
                            onFinish()
                        }
                    }
                },
                onDismissRequest = { showDeleteConfirm = false }
            )
        } else {
            WindowDialog(
                show = showDeleteConfirm && existingTx != null,
                title = "删除账单",
                summary = "确定要删除这条记录吗？删除后将无法恢复。",
                onDismissRequest = { showDeleteConfirm = false }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showDeleteConfirm = false },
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
                                showDeleteConfirm = false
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
                visible = showRevokeConfirm && existingTx != null,
                title = "撤回账单",
                message = "确定要撤回这条记录并还原关联资产余额吗？",
                confirmText = "撤回",
                cancelText = "取消",
                onConfirm = {
                    val tx = existingTx ?: return@CouiConfirmDialog
                    viewModel.revokeTransaction(tx, tx.assetId) { ok ->
                        showRevokeConfirm = false
                        if (ok == true) {
                            MiuixToastHelper.showShort(context, "已撤回并还原资产")
                            onFinish()
                        }
                    }
                },
                onDismissRequest = { showRevokeConfirm = false }
            )
        } else {
            WindowDialog(
                show = showRevokeConfirm && existingTx != null,
                title = "撤回账单",
                summary = "确定要撤回这条记录并还原关联资产余额吗？",
                onDismissRequest = { showRevokeConfirm = false }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showRevokeConfirm = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "撤回",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val tx = existingTx ?: return@TextButton
                            viewModel.revokeTransaction(tx, tx.assetId) { ok ->
                                showRevokeConfirm = false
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
                visible = unsavedExitError != null,
                title = "无法保存修改",
                message = "${unsavedExitError ?: ""}。\n\n是否放弃当前修改并退出？",
                confirmText = "放弃并退出",
                cancelText = "继续编辑",
                isDestructive = true,
                onConfirm = {
                    unsavedExitError = null
                    autoSaving = false
                    onFinish()
                },
                onDismissRequest = { unsavedExitError = null }
            )
        } else {
            WindowDialog(
                show = unsavedExitError != null,
                title = "无法保存修改",
                summary = "${unsavedExitError ?: ""}。\n\n是否放弃当前修改并退出？",
                onDismissRequest = { unsavedExitError = null }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "继续编辑",
                        onClick = { unsavedExitError = null },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "放弃并退出",
                        colors = ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.errorContainer,
                            textColor = MiuixTheme.colorScheme.onErrorContainer
                        ),
                        onClick = {
                            unsavedExitError = null
                            autoSaving = false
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
                visible = showPhotoActionDialog,
                title = "添加照片备注",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "拍照",
                            onClick = {
                                showPhotoActionDialog = false
                                launchPhotoAction(PhotoActionActivity.ACTION_CAMERA)
                            },
                            style = CouiButtonStyle.Primary
                        )
                    ),
                    listOf(
                        CouiDialogAction(
                            text = "从相册选择",
                            onClick = {
                                showPhotoActionDialog = false
                                launchPhotoAction(PhotoActionActivity.ACTION_GALLERY)
                            },
                            style = CouiButtonStyle.Secondary
                        )
                    ),
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { showPhotoActionDialog = false },
                            style = CouiButtonStyle.Secondary
                        )
                    )
                ),
                onDismissRequest = { showPhotoActionDialog = false }
            )
        } else {
            WindowDialog(
                show = showPhotoActionDialog,
                title = "添加照片备注",
                onDismissRequest = { showPhotoActionDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = "拍照",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_CAMERA)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        text = "从相册选择",
                        onClick = {
                            showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_GALLERY)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        text = "取消",
                        onClick = { showPhotoActionDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 付款人/角色管理弹窗：排序、改名（同步迁移账单）、删除保护（有账单时禁止删除）
        val payerRoleBody: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (MiuixTheme.isCoui) Modifier else Modifier.heightIn(max = 360.dp).bookaVerticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                if (payerRoles.isEmpty()) {
                    Text(
                        text = "当前账本暂无角色，可在下方新增。",
                        fontSize = 12.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                payerRoles.forEachIndexed { index, role ->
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
                            if (com.example.budgetapp.util.PayerRoleManager.moveRole(context, selectedLedgerId, role, -1)) {
                                payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(context, selectedLedgerId)
                            }
                        }
                        roleAction("↓", enabled = index < payerRoles.lastIndex) {
                            if (com.example.budgetapp.util.PayerRoleManager.moveRole(context, selectedLedgerId, role, 1)) {
                                payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(context, selectedLedgerId)
                            }
                        }
                        roleAction("改名") {
                            payerRoleEditingOld = role
                            payerRoleInput = role
                        }
                        roleAction("删除") {
                            com.example.budgetapp.util.PayerRoleManager.deleteRole(
                                context,
                                selectedLedgerId,
                                role
                            ) { result ->
                                MiuixToastHelper.showLong(context, result.message)
                                if (result.success) {
                                    payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(
                                        context, selectedLedgerId
                                    )
                                    if (payerLabelText.trim() == role) payerLabelText = ""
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
                    value = payerRoleInput,
                    onValueChange = { payerRoleInput = it },
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    ),
                    placeholder = if (payerRoleEditingOld != null) "输入新的角色名称" else "新增角色名称",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (payerRoleEditingOld != null) "保存" else "添加",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val input = payerRoleInput.trim()
                            if (input.isEmpty()) {
                                MiuixToastHelper.showShort(context, "请输入角色名称")
                                return@clickable
                            }
                            val editingOld = payerRoleEditingOld
                            if (editingOld != null) {
                                com.example.budgetapp.util.PayerRoleManager.renameRoleWithMigration(
                                    context,
                                    selectedLedgerId,
                                    editingOld,
                                    input
                                ) { result ->
                                    MiuixToastHelper.showLong(context, result.message)
                                    if (result.success) {
                                        if (payerLabelText.trim() == editingOld) payerLabelText = input
                                        payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(
                                            context, selectedLedgerId
                                        )
                                        payerRoleEditingOld = null
                                        payerRoleInput = ""
                                    }
                                }
                            } else {
                                if (com.example.budgetapp.util.PayerRoleManager.addRole(
                                        context, selectedLedgerId, input
                                    )
                                ) {
                                    payerRoles = com.example.budgetapp.util.PayerRoleManager.getRoles(
                                        context, selectedLedgerId
                                    )
                                    payerRoleInput = ""
                                } else {
                                    MiuixToastHelper.showShort(context, "角色已存在或数量已达上限")
                                }
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
                if (payerRoleEditingOld != null) {
                    Text(
                        text = "取消改名",
                        fontSize = 12.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                payerRoleEditingOld = null
                                payerRoleInput = ""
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
                visible = showPayerRoleManager,
                title = "付款人角色管理",
                message = payerRoleSummary,
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "关闭",
                            onClick = { showPayerRoleManager = false },
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { showPayerRoleManager = false }
            ) {
                payerRoleBody()
            }
        } else {
            WindowDialog(
                show = showPayerRoleManager,
                title = "付款人角色管理",
                summary = payerRoleSummary,
                onDismissRequest = { showPayerRoleManager = false }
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
                        onClick = { showPayerRoleManager = false }
                    )
                }
            }
        }

        // Full-screen photo preview overlay
        if (showFullPhotoPreview && photoBitmap != null) {
            BackHandler { showFullPhotoPreview = false }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f))
                    .clickable { showFullPhotoPreview = false },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = photoBitmap!!.asImageBitmap(),
                    contentDescription = "照片备注大图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                )
            }
        }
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
