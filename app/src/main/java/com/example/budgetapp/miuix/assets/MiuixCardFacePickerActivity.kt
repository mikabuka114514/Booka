package com.example.budgetapp.miuix.assets

import android.app.Activity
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import com.example.budgetapp.BackupManager
import com.example.budgetapp.assets.CardFaceCodec
import com.example.budgetapp.assets.CardFaceFilter
import com.example.budgetapp.assets.CardFaceItem
import com.example.budgetapp.assets.cardFaceKindLabel
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.miuix.MiuixAdaptiveScaffold
import com.example.budgetapp.miuix.MiuixDialogHelper
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixToastHelper
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.TextField
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.PickerGuard
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 选择卡面页（Miuix OS4）：搜索、卡种与银行筛选、默认纯色、相册自定义、分组网格预览与使用。
 */
class MiuixCardFacePickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        val returnResultOnly = intent.getBooleanExtra(EXTRA_RETURN_RESULT_ONLY, false)
        val accountId = intent.getIntExtra(EXTRA_ACCOUNT_ID, -1)
        if (!returnResultOnly && accountId <= 0) {
            finish()
            return
        }

        setContent {
            MiuixAdaptiveScaffold(
                title = "选择卡面",
                onBack = { finish() }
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
                        finish()
                    },
                    onClose = { finish() }
                )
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
    var selectedCategory by remember { mutableStateOf(CardFaceFilter.CATEGORY_ALL) }
    var selectedBank by remember { mutableStateOf(CardFaceFilter.BANK_ALL) }
    var applying by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<CardFaceItem?>(null) }
    var localCardFace by remember { mutableStateOf(initialCardFace) }

    val currentCardFace = (if (returnResultOnly) localCardFace else account?.cardFace).orEmpty()

    fun applyCardFaceValue(value: String, label: String, closeAfter: Boolean) {
        if (returnResultOnly) {
            localCardFace = value
            if (closeAfter) onPickResult(value)
            return
        }
        if (applying) return
        applying = true
        scope.launch {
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
        CardFaceRepository.prefetchFullImageAsync(appCtx, item)
        applyCardFaceValue(item.cardFaceValue, item.name, closeAfter = true)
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

    val filtered = remember(catalog, query, selectedCategory, selectedBank) {
        CardFaceFilter.filter(catalog, query, selectedCategory, selectedBank)
    }
    val groups = remember(filtered) {
        filtered.groupBy { "${it.bank} · ${cardFaceKindLabel(it.kind)}" }.entries.toList()
    }
    val banks = remember(catalog) {
        listOf(CardFaceFilter.BANK_ALL) + catalog.map { it.bank }.distinct()
    }

    val categories = remember {
        listOf(
            CardFaceFilter.CATEGORY_ALL to "全部",
            CardFaceFilter.CATEGORY_HOT to "精选",
            "debit" to "储蓄卡",
            "credit" to "信用卡",
            "invest" to "理财",
            "wallet" to "钱包支付",
            "loan" to "借贷"
        )
    }
    val isFilterDirty = query.isNotEmpty() ||
        selectedCategory != CardFaceFilter.CATEGORY_ALL ||
        selectedBank != CardFaceFilter.BANK_ALL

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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "共 ${catalog.size} 张精选卡面，当前筛选 ${filtered.size} 张",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜索账户类型、银行或借贷品牌",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories, key = { it.first }) { (catKey, label) ->
                        FilterPill(
                            label = label,
                            selected = selectedCategory == catKey,
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                selectedCategory = catKey
                            }
                        )
                    }
                    if (isFilterDirty) {
                        item(key = "clear_filter") {
                            FilterPill(
                                label = "清除",
                                selected = false,
                                onClick = {
                                    query = ""
                                    selectedCategory = CardFaceFilter.CATEGORY_ALL
                                    selectedBank = CardFaceFilter.BANK_ALL
                                }
                            )
                        }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(banks, key = { it }) { bank ->
                        FilterPill(
                            label = bank,
                            selected = selectedBank == bank,
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                selectedBank = bank
                            }
                        )
                    }
                }
            }
        }

        item(span = { GridItemSpan(2) }, key = "custom_header") {
            Column {
                SmallTitle(text = "默认与自定义卡面（长按自定义卡面可删除）", insideMargin = PaddingValues(vertical = 2.dp))
            }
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

        if (filtered.isEmpty()) {
            item(span = { GridItemSpan(2) }, key = "empty_catalog") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "没有找到匹配的卡面，换个关键词或点「清除」试试",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            groups.forEach { (groupTitle, groupItems) ->
                item(span = { GridItemSpan(2) }, key = "hdr_$groupTitle") {
                    SmallTitle(text = "$groupTitle（${groupItems.size}）", insideMargin = PaddingValues(vertical = 2.dp))
                }
                items(groupItems, key = { it.key }) { item ->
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
    }

    val preview = previewItem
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

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceContainerHigh
            )
            .clickable(onClick = onClick)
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

@Composable
private fun SelectedCheckBadge() {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color(0xFFFF3B30)),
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
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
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
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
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
                Text(
                    text = "默认纯色",
                    fontSize = 13.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                )
                if (selected) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        SelectedCheckBadge()
                    }
                }
            }
            Text(
                text = "默认纯色卡面（按原主题色显示）",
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
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .border(
                        width = 1.dp,
                        color = MiuixTheme.colorScheme.primary.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiuixSymbolIcon(
                        symbol = MiuixIcons.Symbol.Add,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MiuixTheme.colorScheme.primary
                    )
                    Text(
                        text = "从相册上传",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Image,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "自定义卡面（图片）",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
        }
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
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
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
