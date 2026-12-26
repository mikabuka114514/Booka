package com.example.budgetapp.miuix.assets

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import android.app.Activity
import com.example.budgetapp.assets.AssetAccountManageRules
import com.example.budgetapp.assets.AssetAccountSortRules
import com.example.budgetapp.assets.CardFaceCodec
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.MiuixDialogHelper
import com.example.budgetapp.miuix.MiuixToastHelper
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixAccountFundLogActivity
import com.example.budgetapp.miuix.MiuixAssetEditorActivity
import com.example.budgetapp.miuix.MiuixAssetTransferActivity
import com.example.budgetapp.miuix.MiuixDebtLentActivity
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.TopBarOverflowItem
import com.example.budgetapp.miuix.TopBarOverflowPopup
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.miuix.rememberSymbolImageVector
import com.example.budgetapp.ui.InstallmentDetailActivity
import com.example.budgetapp.util.AssetCategoryManager
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.ExchangeRateManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.suspendCancellableCoroutine
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.Sort2
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.example.budgetapp.miuix.scrollEdgeHaptic
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TreeMap
import kotlin.coroutines.resume

@Stable
class AssetsTabState {
    var currentType by mutableIntStateOf(0)
    var selectedCategoryFilter by mutableStateOf("全部")
}

private data class AssetsSummaryDisplay(
    val totalAssetsText: String,
    val totalAssetsCompact: Boolean,
    val totalLiabilityText: String,
    val totalLentText: String
)

private val SYMBOL_TO_CURRENCY_CODE = mapOf(
    "¥" to "CNY",
    "$" to "USD",
    "€" to "EUR",
    "£" to "GBP",
    "HK$" to "HKD",
    "NT$" to "TWD",
    "JP¥" to "JPY",
    "₩" to "KRW",
    "C$" to "CAD",
    "A$" to "AUD",
    "S$" to "SGD",
    "NZ$" to "NZD",
    "₹" to "INR",
    "₽" to "RUB",
    "฿" to "THB",
    "₫" to "VND",
    "₱" to "PHP",
    "R$" to "BRL",
    "Rp" to "IDR",
    "RM" to "MYR",
    "CHF" to "CHF",
    "₺" to "TRY",
    "₪" to "ILS",
    "kr" to "SEK",
    "zł" to "PLN",
    "Kč" to "CZK",
    "Ft" to "HUF",
    "lei" to "RON",
    "лв" to "BGN",
    "RSD" to "RSD",
    "BYN" to "BYN",
    "₴" to "UAH",
    "L" to "MDL",
    "Lek" to "ALL",
    "KM" to "BAM",
    "den" to "MKD",
    "₾" to "GEL",
    "֏" to "AMD",
    "₼" to "AZN",
    "KD" to "KWD",
    "SR" to "SAR",
    "DH" to "AED",
    "R" to "ZAR",
    "₦" to "NGN",
    "E£" to "EGP"
)

private fun resolveCurrencyCode(symbol: String?): String {
    if (symbol.isNullOrEmpty()) return "CNY"
    return SYMBOL_TO_CURRENCY_CODE[symbol] ?: "CNY"
}

private fun formatMultiCurrencyMap(map: Map<String, Double>): String {
    if (map.isEmpty()) return "0.00"
    val sb = StringBuilder()
    for ((sym, value) in map) {
        if (sb.isNotEmpty()) sb.append("  ")
        sb.append(sym).append(String.format(Locale.CHINA, "%.2f", value))
    }
    return sb.toString()
}

private suspend fun convertCurrencyMap(
    rateManager: ExchangeRateManager,
    amounts: Map<String, Double>,
    targetCode: String
): Result<Double> = suspendCancellableCoroutine { cont ->
    rateManager.convertAmounts(
        amounts,
        targetCode,
        object : ExchangeRateManager.ConvertCallback {
            override fun onSuccess(convertedAmount: Double) {
                if (cont.isActive) cont.resume(Result.success(convertedAmount))
            }

            override fun onError(error: String) {
                if (cont.isActive) cont.resume(Result.failure(IllegalStateException(error)))
            }
        }
    )
}

@Composable
fun MiuixAssetsPage(
    viewModel: FinanceViewModel,
    state: AssetsTabState,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val assetPrefs = remember(context) { context.getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE) }
    val config = remember(context) { AssistantConfig(context) }

    val allAccounts by viewModel.allAssets.observeAsState(emptyList())
    val safeAccounts = allAccounts.orEmpty()

    var defaultAssetId by remember(refreshTick) { mutableIntStateOf(config.defaultAssetId) }
    val isCurrencyEnabled = remember(refreshTick) { prefs.getBoolean("enable_currency", false) }
    val singleCurrencyMode = remember(refreshTick) { prefs.getBoolean("single_currency_mode", false) }
    val defaultCode = remember(refreshTick) { prefs.getString("default_currency_code", "CNY") ?: "CNY" }
    val defaultSymbol = remember(refreshTick) { prefs.getString("default_currency_symbol", "¥") ?: "¥" }
    val showAllAssets = remember(refreshTick) { assetPrefs.getBoolean("show_all_assets_in_total", false) }
    val isCategoryFilterEnabled = remember(refreshTick) { AssetCategoryManager.isEnabled(context) }
    val assetCategories = remember(refreshTick, isCategoryFilterEnabled) {
        if (isCategoryFilterEnabled) AssetCategoryManager.getCategories(context) else emptyList()
    }

    LaunchedEffect(state.currentType, assetCategories) {
        if (state.currentType != 0) {
            state.selectedCategoryFilter = "全部"
        } else if (state.selectedCategoryFilter != "全部" && !assetCategories.contains(state.selectedCategoryFilter)) {
            state.selectedCategoryFilter = "全部"
        }
    }

    var summaryDisplay by remember {
        mutableStateOf(
            AssetsSummaryDisplay(
                totalAssetsText = "0.00",
                totalAssetsCompact = false,
                totalLiabilityText = "0.00",
                totalLentText = "0.00"
            )
        )
    }

    LaunchedEffect(safeAccounts, isCurrencyEnabled, singleCurrencyMode, defaultCode, defaultSymbol, refreshTick) {
        if (!isCurrencyEnabled) {
            var totalAsset = 0.0
            var totalLiability = 0.0
            var totalLent = 0.0
            for (acc in safeAccounts) {
                if (acc.type == 1 || acc.type == 4) totalLiability += acc.amount
                else if (acc.type == 2) totalLent += acc.amount

                if (acc.isIncludedInTotal) {
                    when (acc.type) {
                        0, 3, 2 -> totalAsset += acc.amount
                        1, 4 -> totalAsset -= acc.amount
                    }
                }
            }
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = String.format(Locale.CHINA, "%.2f", totalAsset),
                totalAssetsCompact = false,
                totalLiabilityText = String.format(Locale.CHINA, "%.2f", totalLiability),
                totalLentText = String.format(Locale.CHINA, "%.2f", totalLent)
            )
        } else if (singleCurrencyMode) {
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = "$defaultSymbol 计算中...",
                totalAssetsCompact = false,
                totalLiabilityText = "$defaultSymbol 计算中...",
                totalLentText = "$defaultSymbol 计算中..."
            )
            val assetAmounts = HashMap<String, Double>()
            val liabilityAmounts = HashMap<String, Double>()
            val lentAmounts = HashMap<String, Double>()
            for (acc in safeAccounts) {
                val code = resolveCurrencyCode(acc.currencySymbol)
                if (acc.type == 1 || acc.type == 4) {
                    liabilityAmounts[code] = (liabilityAmounts[code] ?: 0.0) + acc.amount
                } else if (acc.type == 2) {
                    lentAmounts[code] = (lentAmounts[code] ?: 0.0) + acc.amount
                }
                if (acc.isIncludedInTotal) {
                    val cur = assetAmounts[code] ?: 0.0
                    when (acc.type) {
                        0, 3, 2 -> assetAmounts[code] = cur + acc.amount
                        1, 4 -> assetAmounts[code] = cur - acc.amount
                    }
                }
            }
            val rateManager = ExchangeRateManager(context)
            val assetRes = convertCurrencyMap(rateManager, assetAmounts, defaultCode)
            val liabRes = convertCurrencyMap(rateManager, liabilityAmounts, defaultCode)
            val lentRes = convertCurrencyMap(rateManager, lentAmounts, defaultCode)
            if (assetRes.isFailure) {
                com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "汇率获取失败: ${assetRes.exceptionOrNull()?.message.orEmpty()}")
            }
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = assetRes.fold(
                    onSuccess = { "$defaultSymbol${String.format(Locale.CHINA, "%.2f", it)}" },
                    onFailure = { "$defaultSymbol 网络错误" }
                ),
                totalAssetsCompact = false,
                totalLiabilityText = liabRes.fold(
                    onSuccess = { "$defaultSymbol${String.format(Locale.CHINA, "%.2f", it)}" },
                    onFailure = { "$defaultSymbol -" }
                ),
                totalLentText = lentRes.fold(
                    onSuccess = { "$defaultSymbol${String.format(Locale.CHINA, "%.2f", it)}" },
                    onFailure = { "$defaultSymbol -" }
                )
            )
        } else {
            val assetMap = TreeMap<String, Double>()
            val liabilityMap = TreeMap<String, Double>()
            val lentMap = TreeMap<String, Double>()
            for (acc in safeAccounts) {
                val sym = if (!acc.currencySymbol.isNullOrEmpty()) acc.currencySymbol else "¥"
                if (acc.type == 1 || acc.type == 4) {
                    liabilityMap[sym] = (liabilityMap[sym] ?: 0.0) + acc.amount
                } else if (acc.type == 2) {
                    lentMap[sym] = (lentMap[sym] ?: 0.0) + acc.amount
                }
                if (acc.isIncludedInTotal) {
                    val cur = assetMap[sym] ?: 0.0
                    when (acc.type) {
                        0, 3, 2 -> assetMap[sym] = cur + acc.amount
                        1, 4 -> assetMap[sym] = cur - acc.amount
                    }
                }
            }
            summaryDisplay = AssetsSummaryDisplay(
                totalAssetsText = formatMultiCurrencyMap(assetMap),
                totalAssetsCompact = assetMap.size > 1,
                totalLiabilityText = formatMultiCurrencyMap(liabilityMap),
                totalLentText = formatMultiCurrencyMap(lentMap)
            )
        }
    }

    val filteredAccounts = remember(safeAccounts, state.currentType, state.selectedCategoryFilter, showAllAssets) {
        val list = ArrayList<AssetAccount>()
        if (state.currentType == 0 && showAllAssets) {
            for (acc in safeAccounts) {
                if (state.selectedCategoryFilter == "全部" || state.selectedCategoryFilter == acc.assetCategory) {
                    list.add(acc)
                }
            }
        } else {
            for (acc in safeAccounts) {
                when {
                    state.currentType == 0 && (acc.type == 0 || acc.type == 3) -> {
                        if (state.selectedCategoryFilter == "全部" || state.selectedCategoryFilter == acc.assetCategory) {
                            list.add(acc)
                        }
                    }
                    state.currentType == 1 && (acc.type == 1 || acc.type == 4) -> list.add(acc)
                    acc.type == state.currentType -> list.add(acc)
                }
            }
        }
        list
    }

    fun openManageActions(account: AssetAccount) {
        val act = context.findHostActivity()
        if (act == null) {
            MiuixToastHelper.showShort(context, "当前页面无法弹出管理菜单")
            return
        }
        val labels = AssetAccountManageRules.buildActionLabels(account.type, account.id == defaultAssetId)
        val codes = AssetAccountManageRules.buildActionCodes(account.type)
        MiuixDialogHelper.showActionMenuDialog(
            act,
            account.name,
            labels,
            java.util.function.Consumer { idx ->
                when (AssetAccountManageRules.resolveAction(codes, idx)) {
                    AssetAccountManageRules.ACTION_RENAME -> {
                        MiuixDialogHelper.showTextInputDialog(
                            act,
                            "重命名资产",
                            "新名称（当前：${account.name}）",
                            "保存",
                            "取消",
                            java.util.function.Consumer { raw ->
                                val candidates = ArrayList<AssetAccountManageRules.RenameCandidate>()
                                for (item in safeAccounts) {
                                    candidates.add(AssetAccountManageRules.RenameCandidate(item.id, item.name, item.type))
                                }
                                val error = AssetAccountManageRules.validateRename(
                                    raw, account.name, account.id, account.type, candidates
                                )
                                if (error != null) {
                                    MiuixToastHelper.showShort(context, error)
                                } else {
                                    val newName = raw.trim()
                                    account.name = newName
                                    account.updateTime = System.currentTimeMillis()
                                    viewModel.updateAsset(account)
                                    MiuixToastHelper.showShort(context, "已重命名为「$newName」")
                                }
                            }
                        )
                    }
                    AssetAccountManageRules.ACTION_CARD_FACE -> {
                        MiuixCardFacePickerActivity.start(context, account.id)
                    }
                    AssetAccountManageRules.ACTION_EDIT -> {
                        MiuixAssetEditorActivity.startForEdit(context, account.id)
                    }
                    AssetAccountManageRules.ACTION_TOGGLE_DEFAULT -> {
                        if (AssetAccountManageRules.canSetDefaultPayment(account.type)) {
                            if (config.defaultAssetId == account.id) {
                                config.defaultAssetId = -1
                                defaultAssetId = -1
                                MiuixToastHelper.showShort(context, "已取消默认支付项")
                            } else {
                                config.defaultAssetId = account.id
                                defaultAssetId = account.id
                                MiuixToastHelper.showShort(context, "已设为默认支付项")
                            }
                        }
                    }
                    AssetAccountManageRules.ACTION_DELETE -> {
                        MiuixDialogHelper.showConfirmDialog(
                            activity = act,
                            title = "删除账户",
                            summary = AssetAccountManageRules.buildDeleteSummary(
                                account.name,
                                AssetAccountManageRules.canSetDefaultPayment(account.type) &&
                                    account.id == config.defaultAssetId
                            ),
                            confirmText = "删除",
                            cancelText = "取消",
                            isDestructive = true,
                            onConfirm = Runnable {
                                if (config.defaultAssetId == account.id) {
                                    config.defaultAssetId = -1
                                    defaultAssetId = -1
                                }
                                val deletedName = account.name
                                viewModel.deleteAsset(account)
                                MiuixToastHelper.showShort(context, "已删除账户「$deletedName」")
                            }
                        )
                    }
                    else -> Unit
                }
            }
        )
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)

    val addAnchor = rememberGlassPopupAnchor()
    var showAddMenu by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    val addIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Add)
    val settingsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Settings)
    val sortIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Sort2)
    val depositIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Financial)
    val transferIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Sort1)
    val topBarState = TopBarIconPrefs.rememberState(TopBarIconPage.ASSETS)
    val overflowAnchor = rememberGlassPopupAnchor()
    var showOverflowMenu by remember { mutableStateOf(false) }
    val openAssetSort: () -> Unit = {
        if (filteredAccounts.size < 2) {
            MiuixToastHelper.showShort(context, "当前列表不足两个账户，无需排序")
        } else {
            showSortDialog = true
        }
    }
    val openAssetsSettings: () -> Unit = {
        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
        com.example.budgetapp.miuix.MiuixSettingsEntry.launch(
            context,
            com.example.budgetapp.miuix.MiuixSettingsEntry.ROUTE_AUTO_ASSET
        )
    }
    val openDeposit: (CardSourceBounds?) -> Unit = { bounds ->
        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
        com.example.budgetapp.miuix.MiuixFixedDepositsActivity.startFromBounds(context, bounds)
    }
    val openTransfer: (CardSourceBounds?) -> Unit = { bounds ->
        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
        if (safeAccounts.size < 2) {
            MiuixToastHelper.showShort(context, "至少需要两个资产账户才能进行转移")
        } else {
            MiuixAssetTransferActivity.startFromBounds(context, bounds)
        }
    }
    val assetsOverflowItems = buildList {
        topBarState.hiddenItems.forEach { iconItem ->
            when (iconItem.id) {
                TopBarIconPrefs.ASSETS_SORT -> add(
                    TopBarOverflowItem(label = "账户排序", icon = sortIcon, onClick = openAssetSort)
                )
                TopBarIconPrefs.ASSETS_SETTINGS -> add(
                    TopBarOverflowItem(label = "资产设置", icon = settingsIcon, onClick = openAssetsSettings)
                )
                TopBarIconPrefs.ASSETS_DEPOSIT -> add(
                    TopBarOverflowItem(label = "定期存款", icon = depositIcon) { openDeposit(null) }
                )
                TopBarIconPrefs.ASSETS_TRANSFER -> add(
                    TopBarOverflowItem(label = "资产转移", icon = transferIcon) { openTransfer(null) }
                )
                TopBarIconPrefs.ASSETS_ADD -> add(
                    TopBarOverflowItem(label = "新增资产", icon = addIcon) {
                        MiuixAssetEditorActivity.startForNew(context, state.currentType)
                    }
                )
            }
        }
    }

    CompositionLocalProvider(
        LocalMiuixBackdrop provides tabBackdrop,
        LocalMiuixInRootScaffold provides true
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = bgColor,
            topBar = {
                GlassTopAppBar(
                    title = "资产",
                    backdrop = tabBackdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = true,
                    stroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke()),
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(MiuixTopBarActionSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)
                        ) {
                            topBarState.visibleItems.forEach { iconItem ->
                                key(iconItem.id) {
                                    when (iconItem.id) {
                                        TopBarIconPrefs.ASSETS_SORT -> {
                                            MiuixTopBarCircleButton(
                                                symbol = MiuixIcons.Symbol.Sort2,
                                                contentDescription = "账户排序",
                                                onClick = openAssetSort
                                            )
                                        }
                                        TopBarIconPrefs.ASSETS_SETTINGS -> {
                                            MiuixTopBarCircleButton(
                                                symbol = MiuixIcons.Symbol.Settings,
                                                contentDescription = "资产设置",
                                                onClick = openAssetsSettings
                                            )
                                        }
                                        TopBarIconPrefs.ASSETS_DEPOSIT -> {
                                            var depositBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                            Box(modifier = Modifier.onGloballyPositioned { depositBtnCoords = it }) {
                                                MiuixTopBarCircleButton(
                                                    symbol = MiuixIcons.Symbol.Financial,
                                                    contentDescription = "定期存款",
                                                    onClick = {
                                                        val bounds = CardSourceBounds.fromLayoutCoordinates(depositBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                                        openDeposit(bounds)
                                                    }
                                                )
                                            }
                                        }
                                        TopBarIconPrefs.ASSETS_TRANSFER -> {
                                            var transferBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                            Box(modifier = Modifier.onGloballyPositioned { transferBtnCoords = it }) {
                                                MiuixTopBarCircleButton(
                                                    symbol = MiuixIcons.Symbol.Sort1,
                                                    contentDescription = "资产转移",
                                                    onClick = {
                                                        val bounds = CardSourceBounds.fromLayoutCoordinates(transferBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                                        openTransfer(bounds)
                                                    }
                                                )
                                            }
                                        }
                                        TopBarIconPrefs.ASSETS_ADD -> {
                                            MiuixTopBarCircleButton(
                                                symbol = MiuixIcons.Symbol.Add,
                                                contentDescription = "新增资产",
                                                onClick = {
                                                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                    showAddMenu = true
                                                },
                                                modifier = Modifier.glassPopupAnchor(addAnchor, cornerRadius = 21.dp, floating = true)
                                            )
                                        }
                                    }
                                }
                            }
                            if (assetsOverflowItems.isNotEmpty()) {
                                MiuixTopBarCircleButton(
                                    symbol = MiuixIcons.Symbol.More,
                                    contentDescription = "更多",
                                    onClick = {
                                        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                        showOverflowMenu = true
                                    },
                                    modifier = Modifier.glassPopupAnchor(overflowAnchor, cornerRadius = 21.dp, floating = true)
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            val layerBackdropHostView = LocalView.current
            DisposableEffect(layerBackdropHostView) {
                CardSourceBounds.markBlurHost(layerBackdropHostView)
                onDispose { }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(tabBackdrop)
                    .background(bgColor)
                    .scrollEdgeHaptic()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
            ) {
                CompositionLocalProvider(LocalMiuixBackdrop provides null) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = bottomClearance
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            AssetsSummaryHeroCard(
                                summary = summaryDisplay,
                                onSelectAssets = { state.currentType = 0 },
                                onSelectLiability = { state.currentType = 1 },
                                onOpenLiabilityDetail = { bounds ->
                                    HapticUtils.longPress(hostView)
                                    MiuixDebtLentActivity.startFromBounds(context, MiuixDebtLentActivity.MODE_LIABILITY, bounds)
                                },
                                onSelectLent = { state.currentType = 2 },
                                onOpenLentDetail = { bounds ->
                                    HapticUtils.longPress(hostView)
                                    MiuixDebtLentActivity.startFromBounds(context, MiuixDebtLentActivity.MODE_LENT, bounds)
                                }
                            )
                        }

                        item {
                            MiuixSlidingTabRow(
                                tabs = listOf("我的资产", "我的负债", "我的借出"),
                                selectedTabIndex = state.currentType,
                                onTabSelected = { state.currentType = it }
                            )
                        }

                        if (state.currentType == 0 && isCategoryFilterEnabled) {
                            item {
                                val filterOptions = remember(assetCategories) { listOf("全部") + assetCategories }
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp)
                                ) {
                                    items(filterOptions, key = { it }) { label ->
                                        val selected = label == state.selectedCategoryFilter
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(
                                                    if (selected) MiuixTheme.colorScheme.primary
                                                    else MiuixTheme.colorScheme.surfaceContainerHigh
                                                )
                                                .combinedClickable(
                                                    onClick = {
                                                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                                        state.selectedCategoryFilter = label
                                                    }
                                                )
                                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredAccounts.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "暂无账户，点右上角 + 添加",
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        } else {
                            items(filteredAccounts, key = { it.id }) { account ->
                                AssetAccountCard(
                                    account = account,
                                    isDefault = account.id == defaultAssetId,
                                    isCurrencyEnabled = isCurrencyEnabled,
                                    onClick = {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                        if (account.type == 4) {
                                            val intent = Intent(context, InstallmentDetailActivity::class.java)
                                            intent.putExtra("account_id", account.id)
                                            context.startActivity(intent)
                                        } else {
                                            MiuixAssetEditorActivity.startForEdit(context, account.id)
                                        }
                                    },
                                    onFundLogClick = {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                        MiuixAccountFundLogActivity.start(context, account.id)
                                    },
                                    onManageClick = {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                        openManageActions(account)
                                    },
                                    onLongClick = {
                                        HapticUtils.longPress(hostView)
                                        openManageActions(account)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        GlassTransformPopup(
            show = showAddMenu,
            onDismissRequest = { showAddMenu = false },
            anchor = addAnchor,
            backdrop = null,
            anchorContent = {}
        ) {
            GlassPopupItem(
                text = "新增资产",
                icon = addIcon,
                onClick = {
                    showAddMenu = false
                    MiuixAssetEditorActivity.startForNew(context, state.currentType)
                }
            )
        }
        AssetSortDialog(
            show = showSortDialog,
            accounts = filteredAccounts,
            onDismiss = { showSortDialog = false },
            onConfirm = { ordered ->
                val merged = AssetAccountSortRules.mergeVisibleOrder(safeAccounts, ordered)
                for (index in merged.indices) {
                    merged[index].sortOrder = index
                }
                viewModel.updateAssetSortOrders(merged)
                showSortDialog = false
                MiuixToastHelper.showShort(context, "账户排序已保存")
            }
        )
        TopBarOverflowPopup(
            show = showOverflowMenu,
            onDismissRequest = { showOverflowMenu = false },
            anchor = overflowAnchor,
            items = assetsOverflowItems
        )
        }
    }
}

@Composable
private fun AssetsSummaryHeroCard(
    summary: AssetsSummaryDisplay,
    onSelectAssets: () -> Unit,
    onSelectLiability: () -> Unit,
    onOpenLiabilityDetail: (CardSourceBounds?) -> Unit,
    onSelectLent: () -> Unit,
    onOpenLentDetail: (CardSourceBounds?) -> Unit
) {
    val hostView = LocalView.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        val surfaceContainerArgb = MiuixTheme.colorScheme.surfaceContainer.toArgb()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val assetsInteraction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        interactionSource = assetsInteraction,
                        indication = null,
                        onClick = {
                            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            onSelectAssets()
                        }
                    )
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "总资产",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = summary.totalAssetsText,
                    fontSize = if (summary.totalAssetsCompact) 20.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                var liabilityCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val liabilityInteraction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { liabilityCoords = it }
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            interactionSource = liabilityInteraction,
                            indication = null,
                            onClick = {
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                onSelectLiability()
                            },
                            onLongClick = {
                                onOpenLiabilityDetail(
                                    CardSourceBounds.fromLayoutCoordinates(
                                        liabilityCoords, 12f, hostView,
                                        pinSnapshotInPlace = true,
                                        startSurfaceColorArgb = surfaceContainerArgb
                                    )
                                )
                            }
                        )
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "负债",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = summary.totalLiabilityText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FinanceColors.expenseGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                var lentCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val lentInteraction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { lentCoords = it }
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            interactionSource = lentInteraction,
                            indication = null,
                            onClick = {
                                HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                onSelectLent()
                            },
                            onLongClick = {
                                onOpenLentDetail(
                                    CardSourceBounds.fromLayoutCoordinates(
                                        lentCoords, 12f, hostView,
                                        pinSnapshotInPlace = true,
                                        startSurfaceColorArgb = surfaceContainerArgb
                                    )
                                )
                            }
                        )
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "借出",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = summary.totalLentText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FinanceColors.incomeRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findHostActivity()
    else -> null
}

@Composable
private fun AssetAccountCard(
    account: AssetAccount,
    isDefault: Boolean,
    isCurrencyEnabled: Boolean,
    onClick: () -> Unit,
    onFundLogClick: () -> Unit,
    onManageClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val hasCardFace = !CardFaceCodec.isDefault(account.cardFace)
    val bgBitmap = rememberCardFaceBackground(if (hasCardFace) account.cardFace else null)
    if (hasCardFace) {
        AssetCardWithFaceBackground(
            account = account,
            isDefault = isDefault,
            isCurrencyEnabled = isCurrencyEnabled,
            bgBitmap = bgBitmap,
            onClick = onClick,
            onFundLogClick = onFundLogClick,
            onManageClick = onManageClick,
            onLongClick = onLongClick
        )
        return
    }
    val symbol = if (!account.currencySymbol.isNullOrEmpty()) account.currencySymbol else "¥"
    val customBg: Color? = when (account.colorType) {
        1 -> FinanceColors.incomeRed
        2 -> FinanceColors.expenseGreen
        3 -> runCatching { Color(android.graphics.Color.parseColor(account.customColorHex)) }.getOrNull()
        else -> null
    }

    val containerColor = when {
        isDefault -> MiuixTheme.colorScheme.primary
        customBg != null -> customBg
        else -> MiuixTheme.colorScheme.surfaceContainer
    }
    val hasColoredBg = isDefault || customBg != null
    val contentColor = when {
        isDefault -> MiuixTheme.colorScheme.onPrimary
        customBg != null -> if (ColorUtils.calculateLuminance(customBg.toArgb()) > 0.40) Color(0xFF111111) else Color.White
        else -> MiuixTheme.colorScheme.onSurface
    }
    val subColor = if (hasColoredBg) contentColor.copy(alpha = 0.8f) else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val avatarContainerColor = if (hasColoredBg) {
        contentColor.copy(alpha = 0.16f)
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(containerColor)) {
        if (account.type == 3) {
            val typeStr = if (account.isFixedTerm) "定期" else "活期"
            val interestStr = if (account.isCompoundInterest) "复利" else "单利"
            val displayAmount = if (account.hasInvestmentPosition()) account.investmentMarketValue() else account.amount
            val investmentValue = if (account.hasInvestmentPosition()) {
                val pnl = displayAmount - account.investmentCost()
                String.format(Locale.CHINA, "\n市值: %s%.2f | 盈亏: %s%+.2f", symbol, displayAmount, symbol, pnl)
            } else ""
            val (depositStr, settlementStr) = remember(account.depositDate, account.durationMonths) {
                if (account.depositDate > 0L) {
                    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
                    val dDate = Instant.ofEpochMilli(account.depositDate).atZone(ZoneId.systemDefault()).toLocalDate()
                    val sDate = dDate.plusMonths(account.durationMonths.toLong())
                    dDate.format(fmt) to sDate.format(fmt)
                } else {
                    "--" to "--"
                }
            }
            val info = String.format(
                Locale.CHINA,
                "%s (%s | %s)\n本金/市值: %s%.2f%s\n存入: %s | 结算: %s\n周期: %d个月 | 年化: %.2f%%\n预计结算: %s%.2f",
                account.name,
                typeStr,
                interestStr,
                symbol,
                displayAmount,
                investmentValue,
                depositStr,
                settlementStr,
                account.durationMonths,
                account.interestRate,
                symbol,
                account.expectedReturn
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssetAccountAvatar(account = account, containerColor = avatarContainerColor)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = info,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = contentColor,
                    modifier = Modifier.weight(1f)
                )
            }
            AccountFundLogEntry(
                show = true,
                hasColoredBg = hasColoredBg,
                contentColor = contentColor,
                onManageClick = onManageClick,
                onClick = onFundLogClick
            )
        } else {
            val displaySymbol = if (isCurrencyEnabled) symbol else ""
            val amountStr = if (account.type == 4) {
                displaySymbol + String.format(Locale.CHINA, "%.2f", account.remainingAmount)
            } else {
                displaySymbol + String.format(Locale.CHINA, "%.2f", account.amount)
            }
            val subtitle = when {
                account.type == 4 -> String.format(
                    Locale.CHINA,
                    "还剩 %d/%d 期 | %s%.2f/期",
                    account.remainingInstallments,
                    account.totalInstallments,
                    displaySymbol,
                    account.installmentAmount
                )
                !account.assetCategory.isNullOrEmpty() -> account.assetCategory
                else -> null
            }
            val amountColor = when {
                hasColoredBg -> contentColor
                account.type == 0 -> MiuixTheme.colorScheme.primary
                account.type == 1 || account.type == 4 -> FinanceColors.expenseGreen
                else -> FinanceColors.incomeRed
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssetAccountAvatar(account = account, containerColor = avatarContainerColor)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = account.name,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = contentColor
                        )
                        if (isDefault) {
                            Text(
                                text = "默认",
                                fontSize = 11.sp,
                                color = contentColor.copy(alpha = 0.85f)
                            )
                        }
                    }
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = subColor
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = amountStr,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor
                )
            }
            AccountFundLogEntry(
                show = account.type != 4,
                hasColoredBg = hasColoredBg,
                contentColor = contentColor,
                onManageClick = onManageClick,
                onClick = onFundLogClick
            )
        }
        }
    }
}

@Composable
private fun AssetCardWithFaceBackground(
    account: AssetAccount,
    isDefault: Boolean,
    isCurrencyEnabled: Boolean,
    bgBitmap: android.graphics.Bitmap?,
    onClick: () -> Unit,
    onFundLogClick: () -> Unit,
    onManageClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val symbol = if (!account.currencySymbol.isNullOrEmpty()) account.currencySymbol else "¥"
    val infoText = if (account.type == 3) {
        val typeStr = if (account.isFixedTerm) "定期" else "活期"
        val interestStr = if (account.isCompoundInterest) "复利" else "单利"
        val displayAmount = if (account.hasInvestmentPosition()) account.investmentMarketValue() else account.amount
        val investmentValue = if (account.hasInvestmentPosition()) {
            val pnl = displayAmount - account.investmentCost()
            String.format(Locale.CHINA, "\n市值: %s%.2f | 盈亏: %s%+.2f", symbol, displayAmount, symbol, pnl)
        } else ""
        val (depositStr, settlementStr) = if (account.depositDate > 0L) {
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
            val dDate = Instant.ofEpochMilli(account.depositDate).atZone(ZoneId.systemDefault()).toLocalDate()
            val sDate = dDate.plusMonths(account.durationMonths.toLong())
            dDate.format(fmt) to sDate.format(fmt)
        } else {
            "--" to "--"
        }
        String.format(
            Locale.CHINA,
            "%s (%s | %s)\n本金/市值: %s%.2f%s\n存入: %s | 结算: %s\n周期: %d个月 | 年化: %.2f%%\n预计结算: %s%.2f",
            account.name,
            typeStr,
            interestStr,
            symbol,
            displayAmount,
            investmentValue,
            depositStr,
            settlementStr,
            account.durationMonths,
            account.interestRate,
            symbol,
            account.expectedReturn
        )
    } else ""

    val displaySymbol = if (isCurrencyEnabled) symbol else ""
    val amountStr = if (account.type == 4) {
        displaySymbol + String.format(Locale.CHINA, "%.2f", account.remainingAmount)
    } else {
        displaySymbol + String.format(Locale.CHINA, "%.2f", account.amount)
    }
    val subtitle = when {
        account.type == 4 -> String.format(
            Locale.CHINA,
            "还剩 %d/%d 期 | %s%.2f/期",
            account.remainingInstallments,
            account.totalInstallments,
            displaySymbol,
            account.installmentAmount
        )
        !account.assetCategory.isNullOrEmpty() -> account.assetCategory
        else -> null
    }

    val isAmountAreaLight = remember(bgBitmap) { isCardAmountAreaLight(bgBitmap) }
    val amountTextColor = if (isAmountAreaLight) Color(0xFF121212) else Color.White

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        val cardSizeModifier = if (bgBitmap != null && bgBitmap.height > 0 && bgBitmap.width > 0) {
            val ratio = (bgBitmap.width.toFloat() / bgBitmap.height.toFloat()).coerceIn(0.62f, 2.2f)
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
        } else {
            Modifier
                .fillMaxWidth()
                .heightIn(min = 172.dp)
        }
        Box(
            modifier = cardSizeModifier
                .clip(RoundedCornerShape(18.dp))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            if (bgBitmap != null) {
                Image(
                    bitmap = bgBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.85f))
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        if (isAmountAreaLight) {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.58f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.68f)
                            )
                        } else {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.34f to Color.Black.copy(alpha = 0.22f),
                                1f to Color.Black.copy(alpha = 0.80f)
                            )
                        }
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onManageClick
                    )
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(text = "管理", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (account.type == 3) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssetAccountAvatar(
                            account = account,
                            size = 24.dp,
                            containerColor = Color.White.copy(alpha = 0.94f)
                        )
                        Text(
                            text = account.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = infoText,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = Color.White,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        CardFacePillAction(text = "资金明细 ›", onClick = onFundLogClick)
                    }
                } else {
                    Text(
                        text = amountStr,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = amountTextColor,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = amountTextColor.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssetAccountAvatar(
                                account = account,
                                size = 24.dp,
                                containerColor = Color.White.copy(alpha = 0.94f)
                            )
                            Text(
                                text = account.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.94f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isDefault) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.24f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(text = "默认", fontSize = 10.sp, color = Color.White, maxLines = 1)
                                }
                            }
                        }
                        if (account.type != 4) {
                            CardFacePillAction(text = "资金明细 ›", onClick = onFundLogClick)
                        }
                    }
                }
            }
        }
    }
}

private fun isCardAmountAreaLight(bitmap: android.graphics.Bitmap?): Boolean {
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
    val startX = 0
    val endX = (bitmap.width * 0.55f).toInt().coerceAtLeast(1)
    val startY = (bitmap.height * 0.45f).toInt().coerceIn(0, bitmap.height - 1)
    val endY = (bitmap.height * 0.85f).toInt().coerceIn(startY + 1, bitmap.height)
    val stepX = ((endX - startX) / 8).coerceAtLeast(1)
    val stepY = ((endY - startY) / 6).coerceAtLeast(1)
    var sum = 0.0
    var count = 0
    var y = startY
    while (y < endY) {
        var x = startX
        while (x < endX) {
            val px = bitmap.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            count++
            x += stepX
        }
        y += stepY
    }
    return count > 0 && (sum / count) > 0.52
}

@Composable
private fun CardFacePillAction(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.58f))
            .border(0.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun AccountFundLogEntry(
    show: Boolean,
    hasColoredBg: Boolean,
    contentColor: Color,
    onManageClick: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "管理",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (hasColoredBg) contentColor else MiuixTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .then(
                    if (hasColoredBg) Modifier.background(contentColor.copy(alpha = 0.14f)) else Modifier
                )
                .clickable(onClick = onManageClick)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
        if (show) {
            Text(
                text = "资金明细 ›",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (hasColoredBg) contentColor else MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .then(
                        if (hasColoredBg) Modifier.background(contentColor.copy(alpha = 0.14f)) else Modifier
                    )
                    .clickable(onClick = onClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}
