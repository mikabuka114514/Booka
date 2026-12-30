package com.example.budgetapp.miuix.assets

import android.app.Activity
import com.example.budgetapp.miuix.MiuixOs4SystemBars
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyColumnItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import com.example.budgetapp.BackupManager
import com.example.budgetapp.R
import com.example.budgetapp.assets.CardFaceCodec
import com.example.budgetapp.assets.CardFaceFilter
import com.example.budgetapp.assets.CardFaceItem
import com.example.budgetapp.assets.cardFaceKindLabel
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.miuix.MiuixAdaptiveScaffold
import com.example.budgetapp.miuix.MiuixDialogHelper
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixToastHelper
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.TextField
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.util.AssetIconCatalog
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PickerGuard
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Ok
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.design.Button as MiuixButton

/**
 * 选择卡面页（Miuix OS4）：搜索、银行/卡种下拉筛选、默认纯色、相册自定义与平铺网格预览。
 */
class MiuixCardFacePickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)

        val returnResultOnly = intent.getBooleanExtra(EXTRA_RETURN_RESULT_ONLY, false)
        val accountId = intent.getIntExtra(EXTRA_ACCOUNT_ID, -1)
        if (!returnResultOnly && accountId <= 0) {
            finish()
            return
        }

        setContent {
            com.example.budgetapp.miuix.MiuixSeamlessPage(activity = this@MiuixCardFacePickerActivity) { controller ->
                MiuixAdaptiveScaffold(
                    title = "选择卡面",
                    onBack = { controller.dismiss() }
                ) { paddingValues, _ ->
                    CardFacePickerScreen(
                        accountId = accountId,
                        returnResultOnly = returnResultOnly,
                        initialCardFace = intent.getStringExtra(EXTRA_INITIAL_CARD_FACE).orEmpty(),
                        previewNameOverride = intent.getStringExtra(EXTRA_PREVIEW_NAME).orEmpty(),
                        previewAmountOverride = intent.getStringExtra(EXTRA_PREVIEW_AMOUNT).orEmpty(),
                        topPadding = paddingValues.calculateTopPadding(),
                        onPickResult = { value ->
                            setResult(
                                Activity.RESULT_OK,
                                Intent().putExtra(EXTRA_SELECTED_CARD_FACE, value)
                            )
                            PickerGuard.end()
                            controller.dismiss()
                        },
                        onClose = { controller.dismiss() }
                    )
                }
            }
        }
    }

    override fun startActivityForResult(intent: Intent, requestCode: Int) {
        PickerGuard.begin()
        super.startActivityForResult(intent, requestCode)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        PickerGuard.end()
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onDestroy() {
        PickerGuard.end()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ACCOUNT_ID = "extra_account_id"
        private const val EXTRA_RETURN_RESULT_ONLY = "extra_return_result_only"
        private const val EXTRA_INITIAL_CARD_FACE = "extra_initial_card_face"
        private const val EXTRA_PREVIEW_NAME = "extra_preview_name"
        private const val EXTRA_PREVIEW_AMOUNT = "extra_preview_amount"

        /** 编辑器/外部通过 ActivityResult 接收选中的 cardFace 值（键名）。 */
        const val EXTRA_SELECTED_CARD_FACE = "extra_selected_card_face"

        @JvmStatic
        fun start(context: Context, accountId: Int) {
            val intent = Intent(context, MiuixCardFacePickerActivity::class.java)
                .putExtra(EXTRA_ACCOUNT_ID, accountId)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }

        /**
         * 供资产编辑器使用：不在本页直接写库，而是把选中的 cardFace 值通过 ActivityResult 返回，
         * 由编辑器在「保存账户 / 保存修改」时统一写入。新建账户（尚未入库）同样可用。
         */
        @JvmStatic
        fun createEditorIntent(
            context: Context,
            initialCardFace: String,
            previewName: String,
            previewAmount: String
        ): Intent {
            return Intent(context, MiuixCardFacePickerActivity::class.java)
                .putExtra(EXTRA_RETURN_RESULT_ONLY, true)
                .putExtra(EXTRA_INITIAL_CARD_FACE, initialCardFace)
                .putExtra(EXTRA_PREVIEW_NAME, previewName)
                .putExtra(EXTRA_PREVIEW_AMOUNT, previewAmount)
        }
    }
}

private tailrec fun Context.unwrapActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.unwrapActivity()
    else -> null
}

@Composable
private fun CardFacePickerScreen(
    accountId: Int,
    returnResultOnly: Boolean,
    initialCardFace: String,
    previewNameOverride: String,
    previewAmountOverride: String,
    topPadding: Dp,
    onPickResult: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val appCtx = remember(context) { context.applicationContext }
    val db = remember(appCtx) { AppDatabase.getDatabase(appCtx) }
    val scope = rememberCoroutineScope()

    val accounts by db.assetAccountDao().getAllAssets().observeAsState(emptyList())
    val account = remember(accounts, accountId) { accounts.firstOrNull { it.id == accountId } }

    val catalog by produceState(initialValue = emptyList<CardFaceItem>()) {
        value = withContext(Dispatchers.IO) { CardFaceRepository.loadCatalog(appCtx) }
    }
    var customTick by remember { mutableIntStateOf(0) }
    val customFaces by produceState(initialValue = emptyList<CardFaceItem>(), customTick) {
        value = withContext(Dispatchers.IO) { CardFaceRepository.listCustomCardFaces(appCtx) }
    }

    var query by remember { mutableStateOf("") }
    var selectedBank by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf(CardFaceFilter.CATEGORY_ALL) }
    var showBankDialog by remember { mutableStateOf(false) }
    var showKindDialog by remember { mutableStateOf(false) }
    var bankDialogQuery by remember { mutableStateOf("") }
    var applying by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<CardFaceItem?>(null) }
    var localCardFace by remember { mutableStateOf(initialCardFace) }

    val currentCardFace = (if (returnResultOnly) localCardFace else account?.cardFace).orEmpty()

    fun applyCardFaceValue(value: String, label: String, closeAfter: Boolean, preloadItem: CardFaceItem? = null) {
        if (applying) return
        applying = true
        scope.launch {
            if (preloadItem != null) {
                // 先拉取高清全图落盘再回资产页，无需等待加载
                withContext(Dispatchers.IO) {
                    CardFaceRepository.prefetchFullImageBlocking(appCtx, preloadItem)
                }
            }
            if (returnResultOnly) {
                applying = false
                localCardFace = value
                if (closeAfter) onPickResult(value)
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                val fresh = db.assetAccountDao().getAssetByIdSync(accountId) ?: return@withContext false
                fresh.cardFace = value
                db.assetAccountDao().update(fresh)
                BackupManager.triggerAutoUploadIfEnabled(appCtx)
                true
            }
            applying = false
            if (ok) {
                MiuixToastHelper.showShort(context, "已应用：$label")
                if (closeAfter) onClose()
            } else {
                MiuixToastHelper.showShort(context, "应用失败，账户可能已被删除")
            }
        }
    }

    fun applyCatalogItem(item: CardFaceItem) {
        applyCardFaceValue(item.cardFaceValue, item.name, closeAfter = true, preloadItem = item)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val savedName = withContext(Dispatchers.IO) {
                    CardFaceRepository.saveCustomCardFace(appCtx, uri)
                }
                if (savedName != null) {
                    customTick++
                    applyCardFaceValue(
                        CardFaceCodec.customValue(savedName),
                        "自定义卡面",
                        closeAfter = returnResultOnly
                    )
                    if (!returnResultOnly) {
                        MiuixToastHelper.showShort(context, "已导入并应用自定义卡面，可继续浏览其它卡面")
                    }
                } else {
                    MiuixToastHelper.showShort(context, "导入图片失败，请换一张图片试试")
                }
            }
        }
    }

    val kindOptions = remember {
        listOf(
            CardFaceFilter.CATEGORY_ALL to "全部卡种",
            CardFaceFilter.CATEGORY_DEBIT to "储蓄卡",
            CardFaceFilter.CATEGORY_CREDIT to "信用卡",
            CardFaceFilter.CATEGORY_WALLET to "钱包品牌"
        )
    }
    val bankOptions = remember(catalog) {
        val preferred = listOf(
            "招商银行", "中国银行", "工商银行", "建设银行", "农业银行", "交通银行", "邮储银行",
            "中信银行", "浦发银行", "平安银行", "民生银行", "光大银行", "兴业银行", "广发银行", "华夏银行"
        )
        val counts = catalog
            .filter { it.kind == "debit" || it.kind == "credit" }
            .groupingBy { it.bank }
            .eachCount()
        counts.entries.sortedWith(
            compareBy<Map.Entry<String, Int>> { e ->
                val idx = preferred.indexOf(e.key)
                if (idx < 0) 100 else idx
            }.thenByDescending { it.value }.thenBy { it.key }
        ).map { it.key to it.value }
    }
    val filtered = remember(catalog, query, selectedBank, selectedCategory) {
        CardFaceFilter.filter(catalog, query, selectedCategory, selectedBank)
    }
    val hasActiveFilter = selectedBank != null ||
        selectedCategory != CardFaceFilter.CATEGORY_ALL ||
        query.isNotBlank()
    val showCustomSection = selectedBank == null &&
        selectedCategory == CardFaceFilter.CATEGORY_ALL &&
        query.isBlank()
    val selectedKindLabel = when (selectedCategory) {
        CardFaceFilter.CATEGORY_DEBIT -> "储蓄卡"
        CardFaceFilter.CATEGORY_CREDIT -> "信用卡"
        CardFaceFilter.CATEGORY_WALLET -> "钱包品牌"
        else -> "卡种"
    }

    val gridState = rememberLazyGridState()

    if (account == null && !returnResultOnly) {
        Box(
            modifier = Modifier.fillMaxSize().padding(top = topPadding).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "账户加载中或已被删除…",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        return
    }

    val previewAccountName = if (returnResultOnly) {
        previewNameOverride.ifBlank { "账户名称" }
    } else {
        account?.name.orEmpty()
    }
    val previewAmount = if (returnResultOnly) {
        previewAmountOverride.ifBlank { "¥0.00" }
    } else {
        val currentAccount = account
        if (currentAccount == null) {
            "¥0.00"
        } else {
            val amountSymbol = currentAccount.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
            val amountVal = if (currentAccount.type == 4) currentAccount.remainingAmount else currentAccount.amount
            "$amountSymbol${String.format(java.util.Locale.CHINA, "%.2f", amountVal)}"
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = topPadding + 6.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(2) }, key = "top_search") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (applying) {
                        "正在下载卡面原图并应用…"
                    } else if (hasActiveFilter) {
                        "筛选出 ${filtered.size} 张 · 共 ${catalog.size} 张卡面"
                    } else {
                        "${catalog.size} 张卡面"
                    },
                    fontSize = 13.sp,
                    color = if (applying) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索卡名、银行或联名 IP（如 bilibili）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val allSelected = selectedBank == null && selectedCategory == CardFaceFilter.CATEGORY_ALL
                    FilterBarButton(
                        text = "全部",
                        active = allSelected,
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            selectedBank = null
                            selectedCategory = CardFaceFilter.CATEGORY_ALL
                            query = ""
                        }
                    )
                    FilterBarButton(
                        text = selectedBank ?: "银行",
                        active = selectedBank != null,
                        showArrow = true,
                        modifier = Modifier.weight(1.15f),
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            bankDialogQuery = ""
                            showBankDialog = true
                        }
                    )
                    FilterBarButton(
                        text = selectedKindLabel,
                        active = selectedCategory != CardFaceFilter.CATEGORY_ALL,
                        showArrow = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            showKindDialog = true
                        }
                    )
                    FilterBarButton(
                        text = "清除",
                        active = false,
                        enabled = hasActiveFilter,
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            query = ""
                            selectedBank = null
                            selectedCategory = CardFaceFilter.CATEGORY_ALL
                        }
                    )
                }
            }
        }

        if (showCustomSection) {
            item(span = { GridItemSpan(2) }, key = "custom_header") {
                SmallTitle(
                    text = "自定义卡面（${customFaces.size}）",
                    insideMargin = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            item(key = "upload_custom_tile") {
                UploadCustomTile(
                    onClick = {
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        PickerGuard.begin()
                        galleryLauncher.launch("image/*")
                    }
                )
            }
            items(customFaces, key = { it.key }) { item ->
                CustomFaceGridTile(
                    item = item,
                    selected = currentCardFace == item.cardFaceValue,
                    onClick = {
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        applyCardFaceValue(item.cardFaceValue, item.name, closeAfter = true)
                    },
                    onLongClick = {
                        HapticUtils.longPress(hostView)
                        val fn = CardFaceCodec.customFileNameOf(item.cardFaceValue) ?: return@CustomFaceGridTile
                        val act = context.unwrapActivity() ?: return@CustomFaceGridTile
                        if (item.cardFaceValue == localCardFace) {
                            MiuixToastHelper.showShort(context, "当前已选中该卡面，请先换用其它卡面")
                            return@CustomFaceGridTile
                        }
                        scope.launch {
                            val usedBy = withContext(Dispatchers.IO) {
                                db.assetAccountDao().getAllAssetsSync().firstOrNull { acc ->
                                    acc.cardFace == item.cardFaceValue
                                }?.name
                            }
                            if (usedBy != null) {
                                MiuixToastHelper.showShort(context, "该卡面正被「$usedBy」使用，不能删除")
                                return@launch
                            }
                            MiuixDialogHelper.showConfirmDialog(
                                activity = act,
                                title = "删除自定义卡面",
                                summary = "确定删除「${item.name}」？删除后将从自定义卡面库移除。",
                                confirmText = "删除",
                                cancelText = "取消",
                                isDestructive = true,
                                onConfirm = Runnable {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            CardFaceRepository.deleteCustomCardFaceFile(appCtx, fn)
                                        }
                                        customTick++
                                    }
                                }
                            )
                        }
                    }
                )
            }
            item(key = "default_face_tile") {
                DefaultFaceTile(
                    selected = currentCardFace.isEmpty(),
                    onClick = {
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        applyCardFaceValue(CardFaceCodec.DEFAULT, "默认纯色卡面", closeAfter = true)
                    }
                )
            }
        }

        item(span = { GridItemSpan(2) }, key = "catalog_header") {
            SmallTitle(
                text = if (hasActiveFilter) "筛选卡面（${filtered.size}）" else "全部卡面（${filtered.size}）",
                insideMargin = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        if (filtered.isEmpty()) {
            item(span = { GridItemSpan(2) }, key = "empty_catalog") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "没有找到匹配的卡面，换个关键词或点「清除」重置筛选",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(filtered, key = { it.key }) { item ->
                CatalogFaceGridTile(
                    item = item,
                    selected = currentCardFace == item.cardFaceValue,
                    onClick = {
                        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                        previewItem = item
                    },
                    onLongClick = {
                        HapticUtils.longPress(hostView)
                        previewItem = item
                    }
                )
            }
        }
    }

    val shownBanks = remember(bankOptions, bankDialogQuery) {
        bankOptions.filter { (name, _) -> matchesBankQuery(name, bankDialogQuery) }
    }
    val bankPickerContent: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = bankDialogQuery,
                onValueChange = { bankDialogQuery = it },
                label = "搜索银行名称",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                insideMargin = PaddingValues(vertical = 4.dp)
            ) {
                LazyColumn(
                    overscrollEffect = com.example.budgetapp.miuix.rememberBookaOverscrollEffect(),
                    modifier = Modifier.fillMaxWidth().heightIn(max = if (MiuixTheme.isCoui) 280.dp else 340.dp)
                ) {
                    item(key = "bank_all") {
                        FilterOptionRow(
                            title = "全部银行",
                            summary = "不限银行，显示全部卡面",
                            selected = selectedBank == null,
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                selectedBank = null
                                showBankDialog = false
                            }
                        )
                    }
                    lazyColumnItems(shownBanks, key = { it.first }) { (bankName, count) ->
                        FilterOptionRow(
                            title = bankName,
                            summary = "${count} 款卡面",
                            selected = selectedBank == bankName,
                            iconRes = resolveBankIconRes(bankName),
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                selectedBank = bankName
                                showBankDialog = false
                            }
                        )
                    }
                    if (shownBanks.isEmpty()) {
                        item(key = "bank_empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "没有找到该名称的银行",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showBankDialog,
            title = "选择银行",
            message = "共 ${bankOptions.size} 家银行，输入简称也可快速定位",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { showBankDialog = false },
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = { showBankDialog = false },
            content = { bankPickerContent() }
        )
    } else {
        WindowDialog(
            show = showBankDialog,
            title = "选择银行",
            summary = "共 ${bankOptions.size} 家银行，输入简称也可快速定位",
            onDismissRequest = { showBankDialog = false }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                bankPickerContent()
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(
                    text = "取消",
                    onClick = { showBankDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    val kindPickerContent: @Composable () -> Unit = {
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 14.dp,
            insideMargin = PaddingValues(vertical = 4.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                kindOptions.forEach { (cat, label) ->
                    val count = remember(catalog, cat) {
                        CardFaceFilter.filter(catalog, "", cat).size
                    }
                    FilterOptionRow(
                        title = label,
                        summary = if (cat == CardFaceFilter.CATEGORY_ALL) {
                            "${count} 款全部线上卡面"
                        } else {
                            "${count} 款卡面"
                        },
                        selected = selectedCategory == cat,
                        onClick = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            selectedCategory = cat
                            showKindDialog = false
                        }
                    )
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showKindDialog,
            title = "选择卡种",
            message = "按卡片类型筛选，无需左右滑动切换",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { showKindDialog = false },
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = { showKindDialog = false },
            content = { kindPickerContent() }
        )
    } else {
        WindowDialog(
            show = showKindDialog,
            title = "选择卡种",
            summary = "按卡片类型筛选，无需左右滑动切换",
            onDismissRequest = { showKindDialog = false }
        ) {
            kindPickerContent()
            Spacer(modifier = Modifier.height(10.dp))
            TextButton(
                text = "取消",
                onClick = { showKindDialog = false },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    val preview = previewItem
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = preview != null,
            title = preview?.name ?: "",
            message = preview?.let { "${it.bank} · ${cardFaceKindLabel(it.kind)}" },
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { previewItem = null },
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "使用",
                        onClick = {
                            val item = preview ?: return@CouiDialogAction
                            previewItem = null
                            applyCatalogItem(item)
                        },
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { previewItem = null },
            content = {
                val item = preview
                if (item != null) {
                    PreviewArtworkWithOverlay(
                        item = item,
                        accountName = previewAccountName,
                        amountText = previewAmount
                    )
                }
            }
        )
    } else {
        WindowDialog(
            show = preview != null,
            title = preview?.name ?: "",
            summary = preview?.let { "${it.bank} · ${cardFaceKindLabel(it.kind)}" },
            onDismissRequest = { previewItem = null }
        ) {
            val item = preview
            if (item != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PreviewArtworkWithOverlay(
                        item = item,
                        accountName = previewAccountName,
                        amountText = previewAmount
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { previewItem = null },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "使用",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = {
                                previewItem = null
                                applyCatalogItem(item)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterBarButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showArrow: Boolean = false
) {
    val btnColors = if (active) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors()
    val contentColor = if (enabled) btnColors.contentColor else btnColors.disabledContentColor
    MiuixButton(
        onClick,
        modifier.heightIn(min = 38.dp),
        enabled,
        19.dp,
        0.dp,
        38.dp,
        btnColors,
        PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = text,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                textAlign = TextAlign.Center,
                modifier = if (showArrow) Modifier.weight(1f, fill = false) else Modifier
            )
            if (showArrow) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.ArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = contentColor
                )
            }
        }
    }
}

@Composable
private fun FilterOptionRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
    iconRes: Int? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = summary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            MiuixSymbolIcon(
                symbol = MiuixIcons.Symbol.Ok,
                contentDescription = "已选择",
                modifier = Modifier.size(18.dp),
                tint = MiuixTheme.colorScheme.primary
            )
        }
    }
}

private fun matchesBankQuery(bankName: String, rawQuery: String): Boolean {
    val q = rawQuery.trim()
    if (q.isEmpty()) return true
    if (bankName.contains(q, ignoreCase = true)) return true
    val aliasMap = mapOf(
        "招行" to "招商银行", "中行" to "中国银行", "工行" to "工商银行", "建行" to "建设银行",
        "农行" to "农业银行", "交行" to "交通银行", "邮储" to "邮储银行", "浦发" to "浦发银行",
        "中信" to "中信银行", "平安" to "平安银行", "民生" to "民生银行", "光大" to "光大银行",
        "兴业" to "兴业银行", "广发" to "广发银行", "华夏" to "华夏银行"
    )
    val full = aliasMap[q]
    return full != null && bankName == full
}

private fun resolveBankIconRes(bankName: String): Int {
    val short = bankName.removeSuffix("银行")
    val target = AssetIconCatalog.BANKS.firstOrNull { it.label == bankName }
        ?: AssetIconCatalog.BANKS.firstOrNull {
            val bShort = it.label.removeSuffix("银行")
            bShort == short || (bankName == "邮储银行" && it.label.startsWith("邮政储蓄"))
        }
    return target?.iconRes ?: R.drawable.ic_asset_yinhangka
}

@Composable
private fun SelectedCheckBadge() {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.primary),
        contentAlignment = Alignment.Center
    ) {
        MiuixSymbolIcon(
            symbol = MiuixIcons.Symbol.Ok,
            contentDescription = "已选择",
            modifier = Modifier.size(14.dp),
            tint = Color.White
        )
    }
}

@Composable
private fun CatalogFaceGridTile(
    item: CardFaceItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val thumb = rememberCardFaceThumbnail(item)
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.586f)
                    .background(if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.18f) else Color(0xFF1C1C1E))
            ) {
                if (thumb != null) {
                    val bmp = thumb.asImageBitmap()
                    val isPortrait = thumb.height > thumb.width
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alpha = 0.40f
                    )
                    if (isPortrait) {
                        val ratio = (thumb.width.toFloat() / thumb.height.toFloat()).coerceAtLeast(0.1f)
                        Image(
                            bitmap = bmp,
                            contentDescription = item.name,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxHeight()
                                .padding(vertical = 4.dp)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(6.dp)),
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center
                        )
                    } else {
                        Image(
                            bitmap = bmp,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center
                        )
                    }
                } else {
                    Text(
                        text = item.bank,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.align(Alignment.Center).padding(8.dp)
                    )
                }
                if (selected) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        SelectedCheckBadge()
                    }
                }
            }
            Text(
                text = item.name,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun CustomFaceGridTile(
    item: CardFaceItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val thumb = rememberCardFaceThumbnail(item)
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.586f)
                    .background(Color(0xFF1C1C1E))
            ) {
                if (thumb != null) {
                    val bmp = thumb.asImageBitmap()
                    val isPortrait = thumb.height > thumb.width
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alpha = 0.40f
                    )
                    if (isPortrait) {
                        val ratio = (thumb.width.toFloat() / thumb.height.toFloat()).coerceAtLeast(0.1f)
                        Image(
                            bitmap = bmp,
                            contentDescription = item.name,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxHeight()
                                .padding(vertical = 4.dp)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(6.dp)),
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center
                        )
                    } else {
                        Image(
                            bitmap = bmp,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center
                        )
                    }
                }
                if (selected) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        SelectedCheckBadge()
                    }
                }
            }
            Text(
                text = item.name,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun DefaultFaceTile(selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .clickable(onClick = onClick)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.586f)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MiuixTheme.colorScheme.primary.copy(alpha = 0.85f),
                                MiuixTheme.colorScheme.surfaceContainerHigh
                            )
                        )
                    )
            ) {
                if (selected) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        SelectedCheckBadge()
                    }
                }
            }
            Text(
                text = "默认纯色",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun UploadCustomTile(onClick: () -> Unit) {
    val dashColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
    val iconTint = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .padding(4.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .drawBehind {
                val strokePx = 2.dp.toPx()
                val dashEffect = PathEffect.dashPathEffect(
                    floatArrayOf(14.dp.toPx(), 10.dp.toPx()),
                    0f
                )
                drawRoundRect(
                    color = dashColor,
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = strokePx, pathEffect = dashEffect)
                )
            },
        contentAlignment = Alignment.Center
    ) {
        MiuixSymbolIcon(
            symbol = MiuixIcons.Symbol.Add,
            contentDescription = "上传自定义卡面",
            modifier = Modifier.size(38.dp),
            tint = iconTint
        )
    }
}

@Composable
private fun rememberPreviewBitmap(item: CardFaceItem): Bitmap? {
    val context = LocalContext.current
    val appCtx = remember(context) { context.applicationContext }
    val version by CardFaceRepository.cacheVersion.collectAsState()
    var bmp by remember(item.key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.key, version) {
        bmp = withContext(Dispatchers.IO) {
            CardFaceRepository.loadFullBitmapBlocking(appCtx, item.cardFaceValue)
                ?: CardFaceRepository.loadThumbBitmapBlocking(appCtx, item)
        }
    }
    LaunchedEffect(item.key) {
        withContext(Dispatchers.IO) {
            CardFaceRepository.loadCatalog(appCtx)
            CardFaceRepository.prefetchFullImageAsync(appCtx, item)
        }
    }
    return bmp
}

@Composable
private fun PreviewArtworkWithOverlay(
    item: CardFaceItem,
    accountName: String,
    amountText: String
) {
    val bmp = rememberPreviewBitmap(item)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .clip(RoundedCornerShape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
    ) {
        if (bmp != null) {
            val img = bmp.asImageBitmap()
            val isPortrait = bmp.height > bmp.width
            Image(
                bitmap = img,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alpha = 0.40f
            )
            if (isPortrait) {
                val ratio = (bmp.width.toFloat() / bmp.height.toFloat()).coerceAtLeast(0.1f)
                Image(
                    bitmap = img,
                    contentDescription = item.name,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight()
                        .padding(vertical = 8.dp)
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center
                )
            } else {
                Image(
                    bitmap = img,
                    contentDescription = item.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.40f to Color.Black.copy(alpha = 0.16f),
                        1f to Color.Black.copy(alpha = 0.76f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = accountName,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                text = amountText,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}
