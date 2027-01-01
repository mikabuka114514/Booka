package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.assets.AccountMergeManager
import com.example.budgetapp.assets.CardFaceCodec
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.assets.CardFaceRepository
import com.example.budgetapp.miuix.assets.MiuixCardFacePickerActivity
import com.example.budgetapp.service.DailyInterestService
import com.example.budgetapp.util.AssetCategoryManager
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.CreditCardBillingHelper
import com.example.budgetapp.util.CurrencyUtils
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PickerGuard
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.pow

/**
 * Full-screen Miuix page for creating or editing an asset account ("添加资产" / "修改资产").
 */
class MiuixAssetEditorActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val editAssetId = intent.getIntExtra(EXTRA_ASSET_ID, -1)
        val initType = intent.getIntExtra(EXTRA_INIT_TYPE, 0)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                MiuixAssetEditorScreen(
                    editAssetId = editAssetId,
                    initType = initType,
                    viewModel = viewModel,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_ASSET_ID = "extra_asset_id"
        const val EXTRA_INIT_TYPE = "extra_init_type"

        @JvmStatic
        fun startForNew(context: Context, initType: Int) {
            startForNewFromBounds(context, initType, null)
        }

        @JvmStatic
        fun startForNewFromBounds(context: Context, initType: Int, bounds: CardSourceBounds?) {
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, -1)
                putExtra(EXTRA_INIT_TYPE, initType)
            }
            CardSourceBounds.startActivity(context, intent, bounds)
        }

        @JvmStatic
        fun startForEdit(context: Context, assetId: Int) {
            val intent = Intent(context, MiuixAssetEditorActivity::class.java).apply {
                putExtra(EXTRA_ASSET_ID, assetId)
            }
            context.startActivity(intent)
        }
    }
}

private fun assetTypeToTabIndex(type: Int): Int = when (type) {
    0 -> 0 // 资产
    3 -> 1 // 理财
    1 -> 2 // 负债
    2 -> 3 // 借出
    4 -> 4 // 分期
    else -> 0
}

private fun tabIndexToAssetType(index: Int): Int = when (index) {
    0 -> 0 // 资产
    1 -> 3 // 理财
    2 -> 1 // 负债
    3 -> 2 // 借出
    4 -> 4 // 分期
    else -> 0
}

private fun sanitizeAssetDecimal(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for (ch in input) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            if (sb.isEmpty()) sb.append('0')
            sb.append(ch)
        }
    }
    return sb.toString()
}

private fun sanitizeSignedDecimal(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for ((i, ch) in input.withIndex()) {
        if (ch == '-' && i == 0) {
            sb.append(ch)
        } else if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            if (sb.isEmpty() || sb.toString() == "-") sb.append('0')
            sb.append(ch)
        }
    }
    return sb.toString()
}

@Composable
private fun MiuixAssetEditorScreen(
    editAssetId: Int,
    initType: Int,
    viewModel: FinanceViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isEdit = editAssetId > 0

    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val existing = remember(allAssets, editAssetId) {
        if (isEdit) allAssets.firstOrNull { it.id == editAssetId } else null
    }
    var showMergeDialog by remember { mutableStateOf(false) }
    var mergeTargetId by remember { mutableIntStateOf(0) }
    var mergeBusy by remember { mutableStateOf(false) }
    var mergeSuccessMessage by remember { mutableStateOf<String?>(null) }
    val mergeCandidates = remember(allAssets, existing) {
        val src = existing
        if (src == null || src.type !in 0..2) {
            emptyList<AssetAccount>()
        } else {
            val srcCurrency = (src.currencySymbol.ifBlank { "¥" }).trim().lowercase(Locale.ROOT)
            allAssets.filter { candidate ->
                candidate.id != src.id && candidate.type == src.type &&
                    (candidate.currencySymbol.ifBlank { "¥" }).trim().lowercase(Locale.ROOT) == srcCurrency
            }
        }
    }

    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val isCurrencyEnabled = remember { prefs.getBoolean("enable_currency", false) }
    val isAssetCategoryEnabled = remember { AssetCategoryManager.isEnabled(context) }
    val assetCategories = remember {
        buildList {
            add("未分类")
            addAll(AssetCategoryManager.getCategories(context))
        }
    }
    val typeTabs = remember { listOf("资产", "理财", "负债", "借出", "分期") }
    val depositTypeOptions = remember { listOf("定期", "活期") }
    val interestTypeOptions = remember { listOf("单利", "复利") }
    val currencyDisplays = remember { CurrencyUtils.CURRENCY_DISPLAY.toList() }
    val currencySymbols = remember { CurrencyUtils.CURRENCY_SYMBOLS.toList() }

    var loadedExisting by remember { mutableStateOf(false) }
    var selectedTabIndex by remember { mutableIntStateOf(assetTypeToTabIndex(initType)) }
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var currencyIndex by remember { mutableIntStateOf(0) }
    var isIncludedInTotal by remember { mutableStateOf(initType == 0) }
    var categoryIndex by remember { mutableIntStateOf(0) }
    var cardFace by remember { mutableStateOf("") }
    var cardFaceNames by remember { mutableStateOf(emptyMap<String, String>()) }
    var svgIcon by remember { mutableStateOf("") }
    var showIconPicker by remember { mutableStateOf(false) }
    var showSvgEditor by remember { mutableStateOf(false) }

    // 理财字段
    var depositTypeIndex by remember { mutableIntStateOf(0) } // 0: 定期, 1: 活期
    var interestTypeIndex by remember { mutableIntStateOf(0) } // 0: 单利, 1: 复利
    var durationText by remember { mutableStateOf("") }
    var rateText by remember { mutableStateOf("") }
    var depositDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // 理财持仓（type == 3 可选）
    var investmentSymbol by remember { mutableStateOf("") }
    var investmentQuantityText by remember { mutableStateOf("") }
    var investmentUnitCostText by remember { mutableStateOf("") }
    var investmentPnlOffsetText by remember { mutableStateOf("") }
    var investmentLatestPriceText by remember { mutableStateOf("") }
    var investmentIncludePnl by remember { mutableStateOf(true) }

    // 分期字段
    var totalInstallmentsText by remember { mutableStateOf("") }
    var installmentAmountText by remember { mutableStateOf("") }

    // 负债 / 借出 / 分期 可选文字描述与多张图片备注
    var noteText by remember { mutableStateOf("") }
    var photoPaths by remember { mutableStateOf<List<String>>(emptyList()) }

    // 负债（type == 1）可选信用账单与还款日设置
    var creditBillingEnabled by remember { mutableStateOf(false) }
    var creditLimitText by remember { mutableStateOf("") }
    val dayOfMonthOptions = remember { (1..31).map { if (it >= 29) "每月 ${it} 日（小月取月末）" else "每月 ${it} 日" } }
    var billingDayIndex by remember { mutableIntStateOf(0) }
    var repaymentDayType by remember { mutableIntStateOf(CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY) }
    var fixedRepayDayIndex by remember { mutableIntStateOf(9) }
    var offsetRepayDaysText by remember { mutableStateOf("20") }
    var repayHighlightHex by remember { mutableStateOf(CreditCardBillingHelper.DEFAULT_HIGHLIGHT_HEX) }
    var billHighlightHex by remember { mutableStateOf(CreditCardBillingHelper.DEFAULT_BILLING_HIGHLIGHT_HEX) }
    val photoImportScope = rememberCoroutineScope()

    val multiPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        // 多图读取 + 解码 + 缩放 + JPEG 压缩落盘，统一在后台 IO 线程执行，避免主线程 ANR
        val appContext = context.applicationContext
        photoImportScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val photoDir = File(appContext.filesDir, "asset_photos").apply { mkdirs() }
                val result = mutableListOf<String>()
                for ((idx, uri) in uris.withIndex()) {
                    if (!isActive) {
                        result.forEach { runCatching { File(it).delete() } }
                        return@withContext emptyList()
                    }
                    copyUriToAssetPhoto(appContext, uri, photoDir, idx)?.let { result.add(it) }
                }
                if (!isActive) {
                    result.forEach { runCatching { File(it).delete() } }
                    return@withContext emptyList()
                }
                result
            }
            if (saved.isNotEmpty()) {
                photoPaths = photoPaths + saved
                HapticUtils.confirm(hostView)
            } else {
                MiuixToastHelper.showShort(context, "图片读取失败，请重试")
            }
        }
    }

    val showDeleteDialog = remember { mutableStateOf(false) }

    val cardFaceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        PickerGuard.end()
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val picked = result.data?.getStringExtra(MiuixCardFacePickerActivity.EXTRA_SELECTED_CARD_FACE)
            if (picked != null) {
                cardFace = picked
            }
        }
    }

    LaunchedEffect(Unit) {
        cardFaceNames = withContext(Dispatchers.IO) {
            CardFaceRepository.loadCatalog(context.applicationContext).associate { it.key to it.name }
        }
    }

    LaunchedEffect(existing) {
        if (existing != null && !loadedExisting) {
            loadedExisting = true
            selectedTabIndex = assetTypeToTabIndex(existing.type)
            name = existing.name ?: ""
            amountText = String.format(Locale.US, "%.2f", existing.amount)
            val sym = if (!existing.currencySymbol.isNullOrEmpty()) existing.currencySymbol else "¥"
            currencyIndex = currencySymbols.indexOf(sym).coerceAtLeast(0)
            isIncludedInTotal = existing.isIncludedInTotal
            if (isAssetCategoryEnabled && !existing.assetCategory.isNullOrEmpty()) {
                val idx = assetCategories.indexOf(existing.assetCategory)
                if (idx >= 0) categoryIndex = idx
            }
            cardFace = existing.cardFace.orEmpty()
            svgIcon = AssetIconHelper.normalizeSvg(existing.svgIcon)
            if (existing.type == 1 && existing.hasCreditBillingConfig()) {
                creditBillingEnabled = true
                creditLimitText = if (existing.creditLimit > 0.0) String.format(Locale.US, "%.2f", existing.creditLimit) else ""
                billingDayIndex = (existing.billingDay - 1).coerceIn(0, 30)
                repaymentDayType = if (existing.repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL) {
                    CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL
                } else {
                    CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY
                }
                if (repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL) {
                    offsetRepayDaysText = existing.repaymentDayValue.coerceIn(1, 60).toString()
                } else {
                    fixedRepayDayIndex = (existing.repaymentDayValue - 1).coerceIn(0, 30)
                }
                repayHighlightHex = CreditCardBillingHelper.resolveRepaymentHighlightHex(existing)
                billHighlightHex = CreditCardBillingHelper.resolveBillingHighlightHex(existing)
            }
            if (existing.type == 3) {
                depositTypeIndex = if (existing.isFixedTerm) 0 else 1
                interestTypeIndex = if (existing.isCompoundInterest) 1 else 0
                durationText = if (existing.durationMonths > 0) existing.durationMonths.toString() else ""
                rateText = if (existing.interestRate > 0.0) existing.interestRate.toString() else ""
                if (existing.depositDate > 0L) depositDateMillis = existing.depositDate
                if (!existing.investmentHoldingJson.isNullOrBlank()) {
                    try {
                        val holding = org.json.JSONObject(existing.investmentHoldingJson)
                        investmentSymbol = holding.optString("symbol", "")
                        investmentQuantityText = holding.optDouble("quantity", 0.0)
                            .takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.4f", it).trimEnd('0').trimEnd('.') } ?: ""
                        investmentUnitCostText = holding.optDouble("unitCost", 0.0)
                            .takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.4f", it).trimEnd('0').trimEnd('.') } ?: ""
                        investmentPnlOffsetText = holding.optDouble("pnlOffset", 0.0)
                            .takeIf { it != 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: ""
                        investmentLatestPriceText = holding.optDouble("latestPrice", 0.0)
                            .takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.4f", it).trimEnd('0').trimEnd('.') } ?: ""
                        investmentIncludePnl = holding.optBoolean("includePnlInTotal", true)
                    } catch (_: Exception) {
                    }
                }
            }
            if (existing.type == 4) {
                totalInstallmentsText = if (existing.totalInstallments > 0) existing.totalInstallments.toString() else ""
                installmentAmountText = if (existing.installmentAmount > 0.0) {
                    String.format(Locale.US, "%.2f", existing.installmentAmount)
                } else ""
            }
            noteText = existing.noteText ?: ""
            photoPaths = existing.photoPathsList.filter { File(it).exists() }
        }
    }

    val currentType = tabIndexToAssetType(selectedTabIndex)
    val typeLabel = typeTabs[selectedTabIndex]
    val pageTitle = (if (isEdit) "修改" else "添加") + typeLabel
    val selectedCurrencySymbol = if (isCurrencyEnabled) currencySymbols.getOrElse(currencyIndex) { "¥" } else "¥"

    val cardFaceSummary = when {
        CardFaceCodec.isDefault(cardFace) -> "默认纯色"
        CardFaceCodec.isCustom(cardFace) -> "自定义卡面"
        else -> {
            val key = CardFaceCodec.catalogKeyOf(cardFace)
            if (key != null) cardFaceNames[key] ?: "已选卡面" else "已选卡面"
        }
    }

    val nameLabel = when (currentType) {
        0 -> "资产名称"
        3 -> "理财产品或银行名称"
        1 -> "负债对象"
        2 -> "借款对象"
        4 -> "分期对象"
        else -> "账户名称"
    }
    val amountLabel = when (currentType) {
        0 -> "资产金额"
        3 -> "理财本金"
        1 -> "负债金额"
        2 -> "借出金额"
        else -> "金额"
    }

    val expectedReturn = remember(amountText, durationText, rateText, interestTypeIndex) {
        val principal = amountText.toDoubleOrNull()
        val months = durationText.toIntOrNull()
        val annualRate = rateText.toDoubleOrNull()?.div(100.0)
        if (principal != null && months != null && annualRate != null) {
            if (interestTypeIndex == 1) {
                principal * (1.0 + annualRate / 12.0).pow(months.toDouble())
            } else {
                principal + principal * annualRate * (months / 12.0)
            }
        } else {
            0.0
        }
    }

    val installmentTotal = remember(totalInstallmentsText, installmentAmountText) {
        val periods = totalInstallmentsText.toIntOrNull() ?: 0
        val perAmount = installmentAmountText.toDoubleOrNull() ?: 0.0
        periods * perAmount
    }

    val sdfDate = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    MiuixAdaptiveScaffold(
        title = pageTitle,
        onBack = onFinish
    ) { innerPadding, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 资产类型切换
            item {
                MiuixSlidingTabRow(
                    tabs = typeTabs,
                    selectedTabIndex = selectedTabIndex,
                    onTabSelected = { idx ->
                        HapticUtils.tick(hostView)
                        selectedTabIndex = idx
                        if (!isEdit) {
                            isIncludedInTotal = (idx == 0)
                        }
                    }
                )
            }

            // 2. 基本信息
            item {
                SmallTitle(text = "基本信息")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextField(
                            value = name,
                            onValueChange = { name = it },
                            label = nameLabel,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (currentType != 4) {
                            TextField(
                                value = amountText,
                                onValueChange = { amountText = sanitizeSignedDecimal(it) },
                                label = "$amountLabel ($selectedCurrencySymbol)",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            TextField(
                                value = totalInstallmentsText,
                                onValueChange = { s -> totalInstallmentsText = s.filter { it.isDigit() } },
                                label = "总期数（月）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = installmentAmountText,
                                onValueChange = { installmentAmountText = sanitizeAssetDecimal(it) },
                                label = "每期还款金额 ($selectedCurrencySymbol)",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "分期总金额",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "$selectedCurrencySymbol${String.format(Locale.US, "%.2f", installmentTotal)}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (isCurrencyEnabled) {
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "货币单位",
                            items = currencyDisplays,
                            selectedIndex = currencyIndex,
                            onSelectedIndexChange = { currencyIndex = it }
                        )
                    }
                }
            }

            // 3. 理财详情
            if (currentType == 3) {
                item {
                    SmallTitle(text = "理财详情")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "存款类型",
                            items = depositTypeOptions,
                            selectedIndex = depositTypeIndex,
                            onSelectedIndexChange = { depositTypeIndex = it }
                        )
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "计息方式",
                            items = interestTypeOptions,
                            selectedIndex = interestTypeIndex,
                            onSelectedIndexChange = { interestTypeIndex = it }
                        )
                        ArrowPreference(
                            title = "存入时间",
                            summary = sdfDate.format(Date(depositDateMillis)),
                            onClick = {
                                val ld = Instant.ofEpochMilli(depositDateMillis)
                                    .atZone(ZoneId.systemDefault())
                                    .toLocalDate()
                                MiuixDatePickerHelper.showDatePicker(
                                    context,
                                    ld.year,
                                    ld.monthValue,
                                    ld.dayOfMonth
                                ) { y, m, d ->
                                    depositDateMillis = LocalDate.of(y, m, d)
                                        .atStartOfDay(ZoneId.systemDefault())
                                        .toInstant()
                                        .toEpochMilli()
                                }
                            }
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = durationText,
                                onValueChange = { s -> durationText = s.filter { it.isDigit() } },
                                label = "存储时长（月）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = rateText,
                                onValueChange = { rateText = sanitizeAssetDecimal(it) },
                                label = "年利率（%）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "预计结算资产",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "$selectedCurrencySymbol${String.format(Locale.US, "%.2f", expectedReturn)}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                item {
                    SmallTitle(text = "投资持仓（选填）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = investmentSymbol,
                                onValueChange = { investmentSymbol = it },
                                label = "标的代码 / 名称（基金、股票、贵金属等）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextField(
                                    value = investmentQuantityText,
                                    onValueChange = { investmentQuantityText = sanitizeAssetDecimal(it) },
                                    label = "持仓数量",
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                TextField(
                                    value = investmentUnitCostText,
                                    onValueChange = { investmentUnitCostText = sanitizeAssetDecimal(it) },
                                    label = "单位成本",
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextField(
                                    value = investmentLatestPriceText,
                                    onValueChange = { investmentLatestPriceText = sanitizeAssetDecimal(it) },
                                    label = "最新价（手动）",
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                TextField(
                                    value = investmentPnlOffsetText,
                                    onValueChange = { investmentPnlOffsetText = sanitizeAssetDecimal(it) },
                                    label = "盈亏偏差",
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            MiuixSwitchPreference(
                                title = "盈亏计入总资产",
                                summary = "关闭后总资产仅按持仓成本计算，不计入浮动盈亏",
                                checked = investmentIncludePnl,
                                onCheckedChange = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                                    investmentIncludePnl = it
                                }
                            )
                        }
                    }
                }
            }

            // 3.4 负债专属：信用卡 / 花呗 / 白条 账单日与还款日设置
            if (currentType == 1) {
                item {
                    SmallTitle(text = "信用账单与还款日（选填）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MiuixSwitchPreference(
                                title = "启用账单日 / 还款日提醒",
                                summary = "信用卡、花呗、白条等，在日历高亮还款日",
                                checked = creditBillingEnabled,
                                onCheckedChange = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                                    creditBillingEnabled = it
                                }
                            )
                            if (creditBillingEnabled) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TextField(
                                        value = creditLimitText,
                                        onValueChange = { creditLimitText = sanitizeAssetDecimal(it) },
                                        label = "信用额度（选填，用于展示可用额度与使用率）",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    MiuixDropdownPreference(
                                        title = "每月账单日",
                                        items = dayOfMonthOptions,
                                        selectedIndex = billingDayIndex.coerceIn(0, 30),
                                        onSelectedIndexChange = { billingDayIndex = it }
                                    )
                                    MiuixSlidingTabRow(
                                        tabs = listOf("每月固定还款日", "账单日后 N 天"),
                                        selectedTabIndex = repaymentDayType,
                                        onTabSelected = {
                                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                            repaymentDayType = it
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_FIXED_DAY) {
                                        MiuixDropdownPreference(
                                            title = "每月还款日",
                                            items = dayOfMonthOptions,
                                            selectedIndex = fixedRepayDayIndex.coerceIn(0, 30),
                                            onSelectedIndexChange = { fixedRepayDayIndex = it }
                                        )
                                    } else {
                                        TextField(
                                            value = offsetRepayDaysText,
                                            onValueChange = { input ->
                                                offsetRepayDaysText = input.filter { it.isDigit() }.take(2)
                                            },
                                            label = "账单日后顺延天数 (1~60)",
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Text(
                                        text = "日历还款日高亮颜色",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CreditCardBillingHelper.PRESET_HIGHLIGHT_COLORS.forEach { (hex, _) ->
                                            val isPicked = repayHighlightHex.equals(hex, ignoreCase = true)
                                            val parsed = try {
                                                Color(AndroidColor.parseColor(hex))
                                            } catch (_: Exception) {
                                                Color(0xFFFF9500)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(parsed)
                                                    .then(
                                                        if (isPicked) {
                                                            Modifier.border(
                                                                2.5.dp,
                                                                MiuixTheme.colorScheme.onSurface,
                                                                CircleShape
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .clickable {
                                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                        repayHighlightHex = hex
                                                    }
                                            )
                                        }
                                    }
                                    TextField(
                                        value = repayHighlightHex,
                                        onValueChange = { repayHighlightHex = it.trim().take(9) },
                                        label = "还款日色值 (HEX)",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Text(
                                        text = "日历账单日高亮颜色",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CreditCardBillingHelper.PRESET_HIGHLIGHT_COLORS.forEach { (hex, _) ->
                                            val isPicked = billHighlightHex.equals(hex, ignoreCase = true)
                                            val parsed = try {
                                                Color(AndroidColor.parseColor(hex))
                                            } catch (_: Exception) {
                                                Color(0xFF3478F6)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(parsed)
                                                    .then(
                                                        if (isPicked) {
                                                            Modifier.border(
                                                                2.5.dp,
                                                                MiuixTheme.colorScheme.onSurface,
                                                                CircleShape
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .clickable {
                                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                        billHighlightHex = hex
                                                    }
                                            )
                                        }
                                    }
                                    TextField(
                                        value = billHighlightHex,
                                        onValueChange = { billHighlightHex = it.trim().take(9) },
                                        label = "账单日色值 (HEX)",
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3.5 负债 / 借出 / 分期：可选文字描述与多张图片备注
            if (currentType == 1 || currentType == 2 || currentType == 4) {
                item {
                    SmallTitle(text = "备注与凭证（选填）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextField(
                                value = noteText,
                                onValueChange = { noteText = it },
                                label = "文字描述（选填）",
                                singleLine = false,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "图片备注 (${photoPaths.size} 张)",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = "+ 添加图片",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            com.example.budgetapp.util.PickerGuard.begin()
                                            multiPhotoLauncher.launch("image/*")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            if (photoPaths.isNotEmpty()) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    itemsIndexed(photoPaths) { idx, path ->
                                        val thumb = remember(path) { loadThumbnailBitmap(path, 240) }
                                        Box(
                                            modifier = Modifier
                                                .size(78.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                        ) {
                                            if (thumb != null) {
                                                Image(
                                                    bitmap = thumb.asImageBitmap(),
                                                    contentDescription = "凭证图片 ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.62f))
                                                    .clickable {
                                                        HapticUtils.tick(hostView)
                                                        photoPaths = photoPaths.toMutableList().apply { removeAt(idx) }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "×",
                                                    fontSize = 13.sp,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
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

            // 4. 外观与分类
            item {
                SmallTitle(text = "外观与统计")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "计入总资产",
                        summary = "开启后将纳入顶部资产汇总统计",
                        checked = isIncludedInTotal,
                        onCheckedChange = {
                            HapticUtils.toggle(hostView, it)
                            isIncludedInTotal = it
                        }
                    )
                    if (isAssetCategoryEnabled) {
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "资产分类",
                            items = assetCategories,
                            selectedIndex = categoryIndex.coerceIn(0, assetCategories.lastIndex),
                            onSelectedIndexChange = { categoryIndex = it }
                        )
                    }
                    ArrowPreference(
                        title = "换卡面",
                        summary = cardFaceSummary,
                        onClick = {
                            HapticUtils.tap(hostView)
                            val amountVal = amountText.trim().toDoubleOrNull() ?: 0.0
                            val previewAmt = selectedCurrencySymbol +
                                String.format(Locale.US, "%.2f", amountVal)
                            val intent = MiuixCardFacePickerActivity.createEditorIntent(
                                context = context,
                                initialCardFace = cardFace,
                                previewName = name.trim().ifEmpty { "账户名称" },
                                previewAmount = previewAmt
                            )
                            PickerGuard.begin()
                            cardFaceLauncher.launch(intent)
                        }
                    )
                    ArrowPreference(
                        title = "账户图标",
                        summary = run {
                            val explicit = AssetIconHelper.describeIcon(svgIcon)
                            if (explicit != "未设置") {
                                explicit
                            } else {
                                val suggested = AssetIconHelper.findPreset(AssetIconHelper.suggestIcon(name, currentType))
                                if (suggested != null) "自动匹配：${suggested.label}" else "未设置"
                            }
                        },
                        onClick = {
                            HapticUtils.tap(hostView)
                            showIconPicker = true
                        }
                    )
                }
            }

            // 5. 操作按钮
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = if (isEdit) "保存修改" else "保存账户",
                        onClick = {
                            val trimmedName = name.trim()
                            if (trimmedName.isEmpty()) {
                                HapticUtils.reject(hostView)
                                MiuixToastHelper.showShort(context, "请输入名称")
                                return@TextButton
                            }

                            var amount = 0.0
                            if (currentType != 4) {
                                val parsed = amountText.trim().toDoubleOrNull()
                                if (parsed == null) {
                                    HapticUtils.reject(hostView)
                                    MiuixToastHelper.showShort(context, "请输入有效的金额")
                                    return@TextButton
                                }
                                amount = parsed
                            }

                            val accountToSave = existing ?: AssetAccount(trimmedName, amount, currentType)
                            accountToSave.name = trimmedName
                            accountToSave.amount = amount
                            accountToSave.type = currentType
                            accountToSave.currencySymbol = selectedCurrencySymbol
                            accountToSave.updateTime = System.currentTimeMillis()
                            accountToSave.isIncludedInTotal = isIncludedInTotal
                            accountToSave.svgIcon = svgIcon
                            accountToSave.assetCategory = if (isAssetCategoryEnabled && categoryIndex > 0) {
                                assetCategories.getOrElse(categoryIndex) { "" }
                            } else {
                                ""
                            }
                            accountToSave.cardFace = cardFace
                            if (currentType == 1 || currentType == 2 || currentType == 4) {
                                accountToSave.noteText = noteText.trim()
                                accountToSave.setPhotoPathsList(photoPaths)
                            } else {
                                accountToSave.noteText = ""
                                accountToSave.setPhotoPathsList(emptyList())
                            }

                            if (currentType == 1 && creditBillingEnabled) {
                                val parsedLimit = creditLimitText.trim().toDoubleOrNull() ?: 0.0
                                val repayVal = if (repaymentDayType == CreditCardBillingHelper.REPAY_TYPE_DAYS_AFTER_BILL) {
                                    offsetRepayDaysText.trim().toIntOrNull()?.coerceIn(1, 60) ?: 20
                                } else {
                                    fixedRepayDayIndex + 1
                                }
                                val rawHex = repayHighlightHex.trim()
                                val normalizedHex = if (rawHex.isEmpty()) {
                                    CreditCardBillingHelper.DEFAULT_HIGHLIGHT_HEX
                                } else if (rawHex.startsWith("#")) rawHex else "#$rawHex"
                                val rawBillHex = billHighlightHex.trim()
                                val normalizedBillHex = if (rawBillHex.isEmpty()) {
                                    CreditCardBillingHelper.DEFAULT_BILLING_HIGHLIGHT_HEX
                                } else if (rawBillHex.startsWith("#")) rawBillHex else "#$rawBillHex"
                                try {
                                    AndroidColor.parseColor(normalizedHex)
                                    AndroidColor.parseColor(normalizedBillHex)
                                } catch (_: Exception) {
                                    HapticUtils.reject(hostView)
                                    MiuixToastHelper.showShort(context, "高亮色值格式不正确（示例：#FF9500）")
                                    return@TextButton
                                }
                                accountToSave.creditLimit = parsedLimit.coerceAtLeast(0.0)
                                accountToSave.billingDay = billingDayIndex + 1
                                accountToSave.repaymentDayType = repaymentDayType
                                accountToSave.repaymentDayValue = repayVal
                                accountToSave.repaymentHighlightColor = CreditCardBillingHelper.encodeHighlightColors(
                                    normalizedHex,
                                    normalizedBillHex
                                )
                            } else {
                                accountToSave.creditLimit = 0.0
                                accountToSave.billingDay = 0
                                accountToSave.repaymentDayType = 0
                                accountToSave.repaymentDayValue = 0
                                accountToSave.repaymentHighlightColor = ""
                            }

                            if (currentType == 3) {
                                accountToSave.isFixedTerm = (depositTypeIndex == 0)
                                accountToSave.isCompoundInterest = (interestTypeIndex == 1)
                                accountToSave.depositDate = depositDateMillis
                                val months = durationText.trim().toIntOrNull() ?: 0
                                val annualRate = rateText.trim().toDoubleOrNull() ?: 0.0
                                accountToSave.durationMonths = months
                                accountToSave.interestRate = annualRate
                                accountToSave.expectedReturn = if (months > 0 && annualRate > 0.0) {
                                    if (accountToSave.isCompoundInterest) {
                                        amount * (1.0 + (annualRate / 100.0) / 12.0).pow(months.toDouble())
                                    } else {
                                        amount + amount * (annualRate / 100.0) * (months / 12.0)
                                    }
                                } else {
                                    amount
                                }
                                val quantity = investmentQuantityText.trim().toDoubleOrNull() ?: 0.0
                                val unitCost = investmentUnitCostText.trim().toDoubleOrNull() ?: 0.0
                                val latestPrice = investmentLatestPriceText.trim().toDoubleOrNull() ?: 0.0
                                val pnlOffset = investmentPnlOffsetText.trim().toDoubleOrNull() ?: 0.0
                                accountToSave.investmentHoldingJson = if (quantity > 0.0) {
                                    org.json.JSONObject().apply {
                                        put("symbol", investmentSymbol.trim())
                                        put("quantity", quantity)
                                        put("unitCost", unitCost)
                                        put("pnlOffset", pnlOffset)
                                        put("includePnlInTotal", investmentIncludePnl)
                                        put("latestPrice", latestPrice)
                                        put("latestQuoteDate", LocalDate.now().toString())
                                    }.toString()
                                } else ""
                            }

                            if (currentType == 4) {
                                val periods = totalInstallmentsText.trim().toIntOrNull()
                                val perAmount = installmentAmountText.trim().toDoubleOrNull()
                                if (periods == null || periods <= 0 || perAmount == null || perAmount <= 0.0) {
                                    HapticUtils.reject(hostView)
                                    MiuixToastHelper.showShort(context, "请输入有效的分期信息")
                                    return@TextButton
                                }
                                accountToSave.totalInstallments = periods
                                accountToSave.installmentAmount = perAmount
                                accountToSave.amount = accountToSave.totalAmount
                                if (existing == null || existing.paidInstallments.isNullOrEmpty()) {
                                    accountToSave.paidInstallments = "[]"
                                }
                            }

                            if (existing == null) {
                                viewModel.addAsset(accountToSave)
                            } else {
                                viewModel.updateAsset(accountToSave)
                            }

                            if (currentType == 3 && !accountToSave.isFixedTerm && accountToSave.interestRate > 0) {
                                DailyInterestService.scheduleAlarm(context)
                            }

                            HapticUtils.confirm(hostView)
                            onFinish()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isEdit && existing != null) {
                        TextButton(
                            text = "合并到其他账户",
                            onClick = {
                                HapticUtils.tap(hostView)
                                mergeTargetId = mergeCandidates.firstOrNull()?.id ?: 0
                                showMergeDialog = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !mergeBusy && existing.type in 0..2
                        )
                    }

                    if (isEdit && existing != null) {
                        TextButton(
                            text = "删除账户",
                            onClick = {
                                HapticUtils.tap(hostView)
                                showDeleteDialog.value = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 合并重复账户弹窗：同类型同币种目标选择 + 二次确认
        val mergeSource = existing
        var lastMergeSource by remember { mutableStateOf(mergeSource) }
        if (mergeSource != null) lastMergeSource = mergeSource
        val activeMergeSource = mergeSource ?: lastMergeSource
        val mergeSummary = activeMergeSource?.let { src ->
            "将把「${src.name}」合并到所选目标账户：余额相加，账单/转账/报销到账账户与周期规则迁移到目标，" +
                "每日资产快照同一天合并；目标账户原有名称与设置保留，来源账户将被删除。合并成功后可 5 分钟内撤销。" +
                "理财、分期、被存钱计划引用或两账户之间有互转账单时会被拒绝。"
        } ?: ""
        val onConfirmMergeAsset: () -> Unit = {
            val src = activeMergeSource
            if (src != null && !mergeBusy) {
                val targetId = mergeTargetId
                if (targetId <= 0) {
                    MiuixToastHelper.showShort(context, "请选择目标账户")
                } else {
                    mergeBusy = true
                    AccountMergeManager.merge(context, src.id, targetId) { result ->
                        mergeBusy = false
                        if (result.success) {
                            HapticUtils.confirm(hostView)
                            showMergeDialog = false
                            mergeSuccessMessage = result.message
                        } else {
                            HapticUtils.reject(hostView)
                            MiuixToastHelper.showLong(context, result.message)
                        }
                    }
                }
            }
        }
        val mergeBodyContent: @Composable (com.example.budgetapp.database.AssetAccount) -> Unit = { src ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (MiuixTheme.isCoui) Modifier else Modifier.heightIn(max = 320.dp).bookaVerticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (mergeCandidates.isEmpty()) {
                    Text(
                        text = "没有同类型、同币种的可合并账户，请先创建目标账户。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.error
                    )
                } else {
                    Text(
                        text = "选择目标账户（当前来源余额 ${src.currencySymbol.ifBlank { "¥" }}${String.format(Locale.CHINA, "%.2f", src.amount)}）",
                        fontSize = 12.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    mergeCandidates.forEach { candidate ->
                        val selected = candidate.id == mergeTargetId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else MiuixTheme.colorScheme.secondaryContainer
                                )
                                .clickable(enabled = !mergeBusy) { mergeTargetId = candidate.id }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.name.ifBlank { "未命名账户" },
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "余额 ${candidate.currencySymbol.ifBlank { "¥" }}${String.format(Locale.CHINA, "%.2f", candidate.amount)}",
                                    fontSize = 11.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Text(
                                text = if (selected) "已选择" else "选择",
                                fontSize = 12.5.sp,
                                color = if (selected) MiuixTheme.colorScheme.primary
                                else MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = showMergeDialog && mergeSource != null,
                title = "合并到其他账户",
                message = mergeSummary,
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "取消",
                            onClick = { if (!mergeBusy) showMergeDialog = false },
                            enabled = !mergeBusy,
                            style = CouiButtonStyle.Secondary
                        ),
                        CouiDialogAction(
                            text = if (mergeBusy) "合并中…" else "确认合并",
                            onClick = onConfirmMergeAsset,
                            enabled = !mergeBusy && mergeCandidates.isNotEmpty() && mergeTargetId > 0,
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { if (!mergeBusy) showMergeDialog = false },
                content = activeMergeSource?.let { src -> { mergeBodyContent(src) } }
            )
        } else {
            WindowDialog(
                show = showMergeDialog && mergeSource != null,
                title = "合并到其他账户",
                summary = mergeSummary,
                onDismissRequest = { if (!mergeBusy) showMergeDialog = false }
            ) {
                if (mergeSource != null) {
                    mergeBodyContent(mergeSource)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { if (!mergeBusy) showMergeDialog = false },
                            modifier = Modifier.weight(1f),
                            enabled = !mergeBusy
                        )
                        TextButton(
                            text = if (mergeBusy) "合并中…" else "确认合并",
                            onClick = onConfirmMergeAsset,
                            modifier = Modifier.weight(1f),
                            enabled = !mergeBusy && mergeCandidates.isNotEmpty() && mergeTargetId > 0,
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }
        }

        // 合并成功：提供 5 分钟内撤销入口
        var lastMergeSuccessMessage by remember { mutableStateOf<String?>(null) }
        if (mergeSuccessMessage != null) lastMergeSuccessMessage = mergeSuccessMessage
        val onUndoMerge = {
            if (!mergeBusy) {
                mergeBusy = true
                AccountMergeManager.undoLastMerge(context) { result ->
                    mergeBusy = false
                    MiuixToastHelper.showLong(context, result.message)
                    if (result.success) {
                        HapticUtils.confirm(hostView)
                        mergeSuccessMessage = null
                    } else {
                        HapticUtils.reject(hostView)
                    }
                }
            }
        }
        val onDismissMergeSuccess: () -> Unit = {
            mergeSuccessMessage = null
            hostView.post { onFinish() }
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = mergeSuccessMessage != null,
                title = "合并成功",
                message = mergeSuccessMessage ?: lastMergeSuccessMessage ?: "",
                actionRows = listOf(
                    listOf(
                        CouiDialogAction(
                            text = "撤销合并",
                            onClick = onUndoMerge,
                            enabled = !mergeBusy,
                            style = CouiButtonStyle.Secondary
                        ),
                        CouiDialogAction(
                            text = "完成",
                            onClick = onDismissMergeSuccess,
                            enabled = !mergeBusy,
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = onDismissMergeSuccess
            )
        } else {
            WindowDialog(
                show = mergeSuccessMessage != null,
                title = "合并成功",
                summary = mergeSuccessMessage ?: "",
                onDismissRequest = onDismissMergeSuccess
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "撤销合并",
                        onClick = onUndoMerge,
                        modifier = Modifier.weight(1f),
                        enabled = !mergeBusy
                    )
                    TextButton(
                        text = "完成",
                        onClick = onDismissMergeSuccess,
                        modifier = Modifier.weight(1f),
                        enabled = !mergeBusy,
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }

        val onConfirmDeleteAsset: () -> Unit = {
            val target = existing
            if (target != null) {
                HapticUtils.confirm(hostView)
                viewModel.deleteAsset(target)
                showDeleteDialog.value = false
                hostView.post { onFinish() }
            }
        }
        if (MiuixTheme.isCoui) {
            CouiConfirmDialog(
                visible = showDeleteDialog.value && existing != null,
                title = "删除账户",
                message = "删除「${existing?.name.orEmpty()}」？相关账单可能无法正确显示。",
                confirmText = "删除",
                cancelText = "取消",
                isDestructive = true,
                onConfirm = onConfirmDeleteAsset,
                onDismissRequest = { showDeleteDialog.value = false }
            )
        } else {
            WindowDialog(
                show = showDeleteDialog.value && existing != null,
                title = "删除账户",
                summary = "删除「${existing?.name.orEmpty()}」？相关账单可能无法正确显示。",
                onDismissRequest = { showDeleteDialog.value = false }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showDeleteDialog.value = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "删除",
                        onClick = onConfirmDeleteAsset,
                        colors = ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.errorContainer,
                            textColor = MiuixTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 预设图标选择弹窗：分类图标（资金/信贷/充值/投资理财/二手货物/债务）+ 银行图标 + 自定义 SVG 入口
        AssetIconPickerDialog(
            show = showIconPicker,
            currentIcon = svgIcon,
            onDismiss = { showIconPicker = false },
            onSelected = { newIcon ->
                svgIcon = AssetIconHelper.normalizeSvg(newIcon)
                showIconPicker = false
            },
            onCustomSvg = {
                showIconPicker = false
                // 等图标选择弹窗收起后再打开自定义 SVG 编辑器，避免两层玻璃弹窗叠加闪烁
                hostView.postDelayed({
                    if (hostView.isAttachedToWindow) {
                        showSvgEditor = true
                    }
                }, 260L)
            }
        )

        // 自定义 SVG 图标编辑弹窗：Miuix 原生 WindowDialog + TextField，实时预览
        AssetSvgEditorDialog(
            show = showSvgEditor,
            assetName = name.trim(),
            currentSvg = if (AssetIconHelper.isPresetIcon(svgIcon)) "" else svgIcon,
            onDismiss = { showSvgEditor = false },
            onSaved = { newSvg ->
                svgIcon = AssetIconHelper.normalizeSvg(newSvg)
            }
        )
    }
}


private fun copyUriToAssetPhoto(context: Context, uri: Uri, dir: File, index: Int): String? {
    return try {
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: return null
        val maxSide = 1600
        val scaled = if (raw.width > maxSide || raw.height > maxSide) {
            val ratio = minOf(maxSide.toFloat() / raw.width, maxSide.toFloat() / raw.height)
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * ratio).toInt().coerceAtLeast(1),
                (raw.height * ratio).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== raw) raw.recycle() }
        } else {
            raw
        }
        val outFile = File(dir, "asset_${System.currentTimeMillis()}_$index.jpg")
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
        }
        scaled.recycle()
        outFile.absolutePath
    } catch (_: Throwable) {
        null
    }
}

internal fun loadThumbnailBitmap(path: String, reqSize: Int): Bitmap? {
    return try {
        val file = File(path)
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > reqSize * 2 || opts.outHeight / sample > reqSize * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, decodeOpts)
    } catch (_: Throwable) {
        null
    }
}
