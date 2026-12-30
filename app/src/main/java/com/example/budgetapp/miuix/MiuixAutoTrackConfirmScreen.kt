package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ai.AutoTrackAiRefiner
import com.example.budgetapp.ai.SemanticDuplicateMatcher
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.ui.AutoTrackConfirmState
import com.example.budgetapp.ui.MinimizedAutoTrackHandle
import com.example.budgetapp.ui.PhotoActionActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CurrencyUtils
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LocationHelper
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.vector.SampleFilter
import com.google.android.accessibility.selecttospeak.SelectToSpeakService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.COUI_DIALOG_CENTER_EXIT_MS
import com.example.budgetapp.design.COUI_DIALOG_ENTER_EASING
import com.example.budgetapp.design.COUI_DIALOG_ENTER_MS
import com.example.budgetapp.design.COUI_DIALOG_EXIT_EASING
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.InfiniteProgressIndicator
import com.example.budgetapp.design.Text
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.BankCard
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Car
import top.yukonga.miuix.kmp.icon.symbol.Child
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Cycle
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.Discount
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.ExpressDeliveryTakeout
import top.yukonga.miuix.kmp.icon.symbol.Face
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.GameConsole
import top.yukonga.miuix.kmp.icon.symbol.Gift
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HealthyPhoneUsage
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.IndoorSports
import top.yukonga.miuix.kmp.icon.symbol.InsuranceFinance
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.MoreCircle
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Pet
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Schedule
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Starred
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.segmentbutton.SegmentedControl as CouiSegmentedControl
import com.itos.coui.theme.CouiTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 确认窗类型切换时中部区域形态：支出/收入为分类卡片，转账为账户卡片，负债/借出为对象输入。 */
private sealed interface ConfirmTypeZone {
    data class Categories(val isIncome: Boolean) : ConfirmTypeZone
    object Transfer : ConfirmTypeZone
    data class Target(val isDebt: Boolean) : ConfirmTypeZone
}

private const val CONFIRM_ZONE_ANIM_MS = 280
private const val CONFIRM_ZONE_EXIT_MS = 130

private val HyperOsEase = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

private fun sanitizeAmountInput(input: String): String {
    val filtered = input.filter { it.isDigit() || it == '.' }
    val dotIdx = filtered.indexOf('.')
    if (dotIdx < 0) return filtered
    val before = filtered.substring(0, dotIdx + 1)
    val after = filtered.substring(dotIdx + 1).replace(".", "").take(2)
    return before + after
}

@Stable
class MiuixAutoTrackController {
    var currentPage by mutableIntStateOf(0)
    var isCatSearchOpen by mutableStateOf(false)
    var isAssetSearchOpen by mutableStateOf(false)
    var onMinimizeRequest: (() -> Unit)? = null

    fun handleBack(): Boolean {
        if (currentPage == 1 && isCatSearchOpen) {
            isCatSearchOpen = false
            return true
        }
        if (currentPage == 2 && isAssetSearchOpen) {
            isAssetSearchOpen = false
            return true
        }
        if (currentPage != 0) {
            currentPage = 0
            return true
        }
        onMinimizeRequest?.invoke()
        return true
    }
}

object MiuixAutoTrackConfirmEntry {
    @JvmStatic
    fun attach(
        activity: AppCompatActivity,
        fromPeek: Boolean,
        controller: MiuixAutoTrackController,
        onMinimized: Runnable,
        onDismissed: Runnable
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixAutoTrackConfirmScreen(
                        activity = activity,
                        fromPeek = fromPeek,
                        controller = controller,
                        onMinimized = { onMinimized.run() },
                        onDismissed = { onDismissed.run() }
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MiuixAutoTrackConfirmScreen(
    activity: AppCompatActivity,
    fromPeek: Boolean,
    controller: MiuixAutoTrackController,
    onMinimized: () -> Unit,
    onDismissed: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hostView = LocalView.current
    val scope = rememberCoroutineScope()
    val state = remember { AutoTrackConfirmState.getInstance() }
    val config = remember { AssistantConfig(context) }

    var currentType by remember { mutableIntStateOf(state.type) }
    var amountText by remember { mutableStateOf(state.amountText.orEmpty()) }
    var selectedCategory by remember { mutableStateOf(state.category.orEmpty()) }
    var selectedSubCategory by remember { mutableStateOf(state.subCategory) }
    var customCategory by remember { mutableStateOf(state.customCategory.orEmpty()) }
    var targetObject by remember { mutableStateOf(state.targetObject.orEmpty()) }
    var noteText by remember { mutableStateOf(ThemeConfig.stripLeadingNoteTime(state.note)) }
    var remarkText by remember {
        mutableStateOf(
            run {
                var base = if (config.isAutoStripOrderNoEnabled) {
                    com.example.budgetapp.util.RemarkText.stripOrderNo(state.remark.orEmpty())
                } else {
                    state.remark.orEmpty()
                }
                if (config.isAutoMealTimeEnabled && (selectedCategory.contains("餐") || selectedCategory.contains("饮食"))) {
                    val hasMeal = listOf("早餐", "午餐", "晚餐", "夜宵").any { base.contains(it) }
                    if (!hasMeal) {
                        val cal = java.util.Calendar.getInstance()
                        cal.timeInMillis = if (state.transactionTime > 0L) state.transactionTime else System.currentTimeMillis()
                        val mins = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
                        val meal = when {
                            mins in 300..629 -> "早餐"
                            mins in 630..870 -> "午餐"
                            mins in 990..1260 -> "晚餐"
                            mins >= 1261 || mins < 300 -> "夜宵"
                            else -> ""
                        }
                        if (meal.isNotEmpty()) {
                            base = if (base.isBlank()) meal else "$base · $meal"
                        }
                    }
                }
                base
            }
        )
    }
    var locationText by remember { mutableStateOf(state.location.orEmpty()) }
    var selectedAssetId by remember {
        mutableIntStateOf(
            if (state.selectedAssetId >= 0) state.selectedAssetId
            else if (config.isAutoLinkAccountEnabled && state.matchedAssetId > 0) state.matchedAssetId
            else config.defaultAssetId
        )
    }
    var transferToAssetId by remember {
        mutableIntStateOf(if (state.transferToAssetId >= 0) state.transferToAssetId else -1)
    }
    /** 0 = 普通/转出账户，1 = 转入账户（复用同一个账户选择页）。 */
    var assetPickerTarget by remember { mutableIntStateOf(0) }
    var currencySymbol by remember { mutableStateOf(state.currencySymbol.ifBlank { "¥" }) }
    var photoPath by remember { mutableStateOf(state.photoPath) }
    var transactionTime by remember { mutableLongStateOf(state.transactionTime) }
    var excludeFromBudget by remember { mutableStateOf(state.excludeFromBudget) }
    var excludeFromStats by remember { mutableStateOf(state.excludeFromStats) }
    var isReimbursable by remember { mutableStateOf(state.isReimbursable) }
    var tagList by remember { mutableStateOf(TagManager.parseTags(state.tags)) }
    var similarMatch by remember { mutableStateOf<SemanticDuplicateMatcher.SimilarMatch?>(null) }
    var dismissedSimilarKey by remember { mutableStateOf<String?>(null) }
    var saveInProgress by remember { mutableStateOf(false) }
    LaunchedEffect(config.isAutoLocationEnabled) {
        if (!config.isAutoLocationEnabled) return@LaunchedEffect
        if (!LocationHelper.hasLocationPermission(context)) return@LaunchedEffect
        // 自动定位反地理编码为具体地点（不再显示经纬度坐标），只写入独立「位置」栏（保存到 Transaction.location）。
        LocationHelper.fetchCurrentAddress(context) { address, _ ->
            if (!address.isNullOrBlank() && locationText.isBlank()) {
                locationText = address
            }
        }
    }
    LaunchedEffect(currentType, amountText, noteText, remarkText, transactionTime) {
        val parsedAmount = amountText.trim().toDoubleOrNull() ?: 0.0
        if (!config.isAutoDuplicateHintEnabled || parsedAmount <= 0.0) {
            similarMatch = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(180L)
        val ts = if (transactionTime > 0L) transactionTime else System.currentTimeMillis()
        val window = SemanticDuplicateMatcher.CONFIRM_TIME_WINDOW_MS
        val found = withContext(Dispatchers.IO) {
            runCatching {
                val dao = AppDatabase.getDatabase(context.applicationContext).transactionDao()
                val nearby = dao.getTransactionsByRange(ts - window, ts + window).orEmpty()
                SemanticDuplicateMatcher.findBestSimilarForConfirm(
                    type = currentType,
                    amount = parsedAmount,
                    dateMs = ts,
                    note = noteText,
                    remark = remarkText,
                    existing = nearby
                )
            }.getOrNull()
        }
        similarMatch = found
    }
    val visibleSimilarMatch = similarMatch?.takeIf { m ->
        val key = "${m.existing.id}_${currentType}_${amountText.trim()}"
        key != dismissedSimilarKey
    }
    // 【退款关联】自动识别出的退款 / 押金退回：保存前先提示疑似原单，保存后可在账单详情一键抵扣
    var refundHintText by remember { mutableStateOf("") }
    LaunchedEffect(state.refundInflow, currentType, amountText, noteText, remarkText, transactionTime) {
        refundHintText = ""
        if (!state.refundInflow) return@LaunchedEffect
        if (!com.example.budgetapp.util.AssistantConfig(context).isRefundMatchHintEnabled()) return@LaunchedEffect
        val parsedAmount = amountText.trim().toDoubleOrNull() ?: 0.0
        if (parsedAmount <= 0.0) return@LaunchedEffect
        kotlinx.coroutines.delay(180L)
        val ts = if (transactionTime > 0L) transactionTime else System.currentTimeMillis()
        val hint = withContext(Dispatchers.IO) {
            runCatching {
                val dao = AppDatabase.getDatabase(context.applicationContext).transactionDao()
                val candidates = com.example.budgetapp.refund.RefundMatchEngine.findCandidates(
                    parsedAmount,
                    noteText,
                    remarkText,
                    ts,
                    dao.getRefundCandidateExpensesSync(
                        ts - com.example.budgetapp.refund.RefundMatchEngine.WINDOW_MS,
                        ts + com.example.budgetapp.refund.RefundMatchEngine.FORWARD_TOLERANCE_MS
                    ).orEmpty()
                )
                candidates.firstOrNull()?.let { c ->
                    val day = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(c.expense.date))
                    val name = c.expense.note?.takeIf { it.isNotBlank() } ?: "原单"
                    "疑似原单：$name ${c.expense.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"}" +
                        String.format(Locale.CHINA, "%.2f", c.expense.amount) +
                        "（$day）· 记账后可在账单详情一键抵扣"
                }
            }.getOrNull()
        }
        refundHintText = hint.orEmpty()
    }
    var aiRefining by remember { mutableStateOf(false) }
    var hasAiRefined by remember { mutableStateOf(false) }
    var showSuggestedCategoryDialog by remember { mutableStateOf(false) }
    var pendingSuggestedCategory by remember { mutableStateOf("") }
    var pendingSuggestedSubCategory by remember { mutableStateOf("") }
    var pendingSuggestedReason by remember { mutableStateOf("") }

    MiuixSuggestedCategoryDialog(
        show = showSuggestedCategoryDialog,
        type = currentType,
        suggestedCategory = pendingSuggestedCategory,
        suggestedSubCategory = pendingSuggestedSubCategory,
        reason = pendingSuggestedReason,
        onDismiss = { showSuggestedCategoryDialog = false },
        onCreated = { cat, sub ->
            showSuggestedCategoryDialog = false
            selectedCategory = cat
            selectedSubCategory = sub.ifBlank { null }
            MiuixToastHelper.showShort(context, "已创建并使用分类：$cat" + if (sub.isNotBlank()) " / $sub" else "")
        }
    )
    var aiRecognizing by remember { mutableStateOf(state.aiRecognizing) }
    val sessionVersion = remember { state.sessionVersion }
    DisposableEffect(sessionVersion) {
        val listener = AutoTrackConfirmState.OnAiResultListener { updatedVersion ->
            if (updatedVersion == sessionVersion) {
                Handler(Looper.getMainLooper()).post {
                    if (!state.active || state.sessionVersion != sessionVersion) return@post
                    aiRecognizing = state.aiRecognizing
                    if (!state.aiRecognizing) {
                        if (state.type in 0..4) {
                            currentType = state.type
                        }
                        if (state.amountText.isNotBlank() && (state.amountText.toDoubleOrNull() ?: 0.0) > 0.0) {
                            amountText = state.amountText
                        }
                        if (state.category.isNotBlank()) {
                            selectedCategory = state.category
                            selectedSubCategory = state.subCategory
                        }
                        if (state.note.isNotBlank()) {
                            noteText = state.note
                        }
                    }
                }
            }
        }
        AutoTrackConfirmState.aiResultListener = listener
        aiRecognizing = state.aiRecognizing
        onDispose {
            if (AutoTrackConfirmState.aiResultListener === listener) {
                AutoTrackConfirmState.aiResultListener = null
            }
        }
    }
    // ===== 三选一增量学习（手动修正分类后保存时弹窗）=====
    var learnChoicePending by remember { mutableStateOf(false) }
    var learnChoiceBrand by remember { mutableStateOf("") }
    var learnChoiceTarget by remember { mutableStateOf("") }
    var learnChoiceFinalCat by remember { mutableStateOf("") }
    var learnChoiceFinalSub by remember { mutableStateOf("") }
    var learnChoiceSave by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    val isCurrencyEnabled = remember {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("enable_currency", false)
    }

    val loadedAssets = remember { mutableStateListOf<AssetAccount>() }
    LaunchedEffect(Unit) {
        if (config.isAssetsEnabled) {
            val list = withContext(Dispatchers.IO) {
                val db = AppDatabase.getDatabase(context.applicationContext)
                val assets = db.assetAccountDao().getAssetsByTypeSync(0).orEmpty()
                val liabilities = db.assetAccountDao().getAssetsByTypeSync(1).orEmpty()
                buildList {
                    add(AssetAccount("不关联资产", 0.0, 0).apply { id = 0 })
                    addAll(assets)
                    addAll(liabilities)
                }.distinctBy { it.id }
            }
            loadedAssets.clear()
            loadedAssets.addAll(list)
        }
    }

    // 规则层已预填转入账户时视为已完成自动匹配，避免被按文本猜测的通用匹配覆盖。
    var transferAccountsAutoMatched by remember { mutableStateOf(state.transferToAssetId >= 0) }
    fun autoMatchTransferAccounts() {
        if (transferAccountsAutoMatched || loadedAssets.isEmpty()) return
        transferAccountsAutoMatched = true
        val matchText = noteText + " " + state.sourceText.orEmpty()
        val realAssets = loadedAssets.filter { it.id > 0 && !it.name.isNullOrBlank() }
        // 1) 优先从页面文本里找转出账户名，如“中国建设银行”
        val matchedFrom = realAssets.firstOrNull { acc ->
            val n = acc.name.orEmpty().trim()
            n.length >= 2 && matchText.contains(n, ignoreCase = true)
        }
        if (matchedFrom != null) {
            selectedAssetId = matchedFrom.id
        } else if (selectedAssetId <= 0 || loadedAssets.none { it.id == selectedAssetId }) {
            realAssets.firstOrNull()?.let { selectedAssetId = it.id }
        }
        // 2) 再从文本中找另一个账户作为转入账户
        val matchedTo = realAssets.firstOrNull { acc ->
            acc.id != selectedAssetId && acc.name.orEmpty().trim().let { n ->
                n.length >= 2 && matchText.contains(n, ignoreCase = true)
            }
        }
        if (matchedTo != null) transferToAssetId = matchedTo.id
    }
    LaunchedEffect(loadedAssets.size, currentType) {
        if (currentType == 2) autoMatchTransferAccounts()
    }

    /** 按 AI 返回的资产名称匹配资产 ID（用于 isTransfer 的 fromAsset / toAsset）。 */
    fun matchAssetIdByName(name: String): Int {
        val n = name.trim()
        if (n.length < 2) return -1
        val realAssets = loadedAssets.filter { it.id > 0 && !it.name.isNullOrBlank() }
        return realAssets.firstOrNull { it.name.orEmpty().trim().equals(n, ignoreCase = true) }?.id
            ?: realAssets.firstOrNull { acc ->
                val an = acc.name.orEmpty().trim()
                an.length >= 2 && (n.contains(an, ignoreCase = true) || an.contains(n, ignoreCase = true))
            }?.id
            ?: -1
    }

    /** 在页面文本 / 摘要里按资产名查找账户 ID，可排除某个已占用的账户。 */
    fun matchAssetIdInText(text: String, excludeId: Int = -1): Int {
        if (text.isBlank()) return -1
        return loadedAssets.firstOrNull { acc ->
            acc.id > 0 && acc.id != excludeId && !acc.name.isNullOrBlank() &&
                acc.name.orEmpty().trim().let { n -> n.length >= 2 && text.contains(n, ignoreCase = true) }
        }?.id ?: -1
    }

    var expenseCategories by remember { mutableStateOf(loadFilteredCategories(context, 0)) }
    var incomeCategories by remember { mutableStateOf(loadFilteredCategories(context, 1)) }
    val activeParents = if (currentType == 1) incomeCategories else expenseCategories
    LaunchedEffect(currentType, activeParents) {
        if (selectedCategory.isEmpty() || (!activeParents.contains(selectedCategory) && selectedCategory != "自定义")) {
            // 严禁回退到分类列表第一项（通常是「餐饮」）；优先「其他 / 其他收入」，否则取列表最后一项。
            val fallback = activeParents.firstOrNull { it == "其他" || it == "其他收入" }
                ?: activeParents.lastOrNull() ?: "其他"
            selectedCategory = fallback
            selectedSubCategory = null
        }
    }

    fun saveDraftToState() {
        state.amountText = amountText
        state.type = currentType
        state.category = selectedCategory
        state.subCategory = selectedSubCategory
        state.customCategory = customCategory
        state.note = noteText
        state.remark = remarkText
        state.location = locationText
        state.targetObject = targetObject
        state.selectedAssetId = selectedAssetId
        state.transferToAssetId = transferToAssetId
        state.currencySymbol = currencySymbol
        state.photoPath = photoPath
        state.transactionTime = transactionTime
        state.excludeFromBudget = excludeFromBudget
        state.excludeFromStats = excludeFromStats
        state.isReimbursable = isReimbursable
        state.tags = TagManager.encodeTags(tagList)
    }

    // Save the latest Compose editor values before Android backgrounds or recreates the Activity.
    // The recovery store encrypts this snapshot with an Android Keystore AES-GCM key.
    DisposableEffect(activity) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE && state.active) {
                saveDraftToState()
                SelectToSpeakService.persistActiveConfirmationRecovery()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
        }
    }

    fun runAiRefine(userHint: String = "") {
        if (aiRefining) return
        val cfg = AiConfig.load(context)
        if (!cfg.enabled) {
            MiuixToastHelper.showShort(context, "请先在「设置 → AI 记账配置」中启用 AI 记账")
            return
        }
        if (!cfg.isTextReady()) {
            MiuixToastHelper.showShort(context, "请先在「设置 → AI 记账配置」中填写 Base URL、API Key 与文本模型")
            return
        }
        val sourceText = state.sourceText.orEmpty()
        if (sourceText.trim().isEmpty()) {
            MiuixToastHelper.showShort(context, "未捕获到当前页面文本，无法使用 AI 精确识别")
            return
        }
        // A-12：发起云端 AI 前先在 UI 侧硬拦截敏感页面文本（防跨页污染把密码/验证码文本外发）。
        if (com.example.budgetapp.util.autotrack.SensitivePageGuard
                .detectSensitiveText(sourceText.split("\n")) != null) {
            MiuixToastHelper.showShort(context, "页面含密码/验证码等敏感信息，已中止云端 AI 识别")
            return
        }
        val curAmount = amountText.trim().toDoubleOrNull() ?: 0.0
        val curType = currentType
        val curCategory = selectedCategory
        val curSubCategory = selectedSubCategory.orEmpty()
        val curNote = noteText
        val curSourceApp = state.sourceApp.orEmpty()
        HapticUtils.tap(hostView)
        aiRefining = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    AutoTrackAiRefiner.refine(
                        context.applicationContext,
                        sourceText,
                        curSourceApp,
                        curAmount,
                        curType,
                        curCategory,
                        curSubCategory,
                        curNote,
                        userHint
                    )
                }
                if (result.amount > 0.0 && result.amountText.isNotBlank()) {
                    amountText = result.amountText
                }
                var transferNotice = false
                if (result.type == 0 || result.type == 1) {
                    currentType = result.type
                    val validParents = if (result.type == 1) incomeCategories else expenseCategories
                    val aiCategory = result.category.orEmpty().trim()
                    val nextCategory = if (validParents.contains(aiCategory)) {
                        aiCategory
                    } else {
                        validParents.firstOrNull { it == "其他" || it == "其他收入" }
                            ?: validParents.lastOrNull() ?: selectedCategory
                    }
                    selectedCategory = nextCategory
                    val aiSub = result.subCategory.orEmpty().trim()
                    val validSubs = CategoryManager.getSubCategories(context, nextCategory).orEmpty()
                    selectedSubCategory = if (aiSub.isNotEmpty() && validSubs.contains(aiSub)) aiSub else null
                } else if (result.isTransfer) {
                    // AI 识别为账户互转：直接切到「转账」页，并按 AI 的 fromAsset / toAsset 填好转出、转入账户。
                    currentType = 2
                    transferAccountsAutoMatched = true
                    val aiFromId = matchAssetIdByName(result.fromAsset.orEmpty())
                    val aiToId = matchAssetIdByName(result.toAsset.orEmpty())
                    if (aiFromId > 0 && aiFromId != aiToId) selectedAssetId = aiFromId
                    if (aiToId > 0 && aiToId != aiFromId) transferToAssetId = aiToId
                    val matchText = (if (result.note.isNotBlank()) result.note else noteText) + " " + state.sourceText.orEmpty()
                    if (aiFromId <= 0) {
                        val byText = matchAssetIdInText(matchText, if (aiToId > 0) aiToId else transferToAssetId)
                        if (byText > 0) selectedAssetId = byText
                    }
                    if (aiToId <= 0) {
                        val byText = matchAssetIdInText(matchText, selectedAssetId)
                        if (byText > 0) transferToAssetId = byText
                    }
                    if (transferToAssetId == selectedAssetId) {
                        val other = matchAssetIdInText(matchText, selectedAssetId)
                        transferToAssetId = if (other > 0) other else -1
                    }
                    // 资产列表还没加载完时放开标记，等 loadedAssets 到位后由 LaunchedEffect 补一次自动匹配。
                    if (loadedAssets.none { it.id > 0 && !it.name.isNullOrBlank() }) {
                        transferAccountsAutoMatched = false
                    }
                    transferNotice = true
                }
                if (result.note.isNotBlank()) {
                    noteText = ThemeConfig.stripLeadingNoteTime(result.note)
                }
                if (result.assetId > 0 && loadedAssets.any { it.id == result.assetId }) {
                    selectedAssetId = result.assetId
                }
                // AI 未识别到页面时间时会回落到当前时间，此时保留原交易时间，避免覆盖用户已选的时间。
                if (result.time > 0L && Math.abs(result.time - System.currentTimeMillis()) > 60_000L) {
                    transactionTime = result.time
                }
                hasAiRefined = true
                if (!result.isTransfer && result.suggestedCategory.isNotBlank()) {
                    pendingSuggestedCategory = result.suggestedCategory
                    pendingSuggestedSubCategory = result.suggestedSubCategory
                    pendingSuggestedReason = result.suggestedCategoryReason
                    showSuggestedCategoryDialog = true
                }
                MiuixToastHelper.showShort(context, if (transferNotice) "AI 识别为转账，已切换到转账，请核对转出/转入账户" else "AI 已重新识别，请核对后保存")
            } catch (e: Exception) {
                MiuixToastHelper.showLong(context, "AI 精确识别失败：${e.message ?: "未知错误"}")
            } finally {
                aiRefining = false
            }
        }
    }

    data class AiRefinePreviewPayload(
        val userHint: String?,
        val sourceApp: String,
        val amountLabel: String,
        val typeLabel: String,
        val categoryLabel: String,
        val noteText: String,
        val sanitizedText: String,
        val truncated: Boolean
    )

    var showAiCorrectionSheet by remember { mutableStateOf(false) }
    var aiCorrectionHint by remember { mutableStateOf("") }
    var aiPreviewPayload by remember { mutableStateOf<AiRefinePreviewPayload?>(null) }

    fun requestAiRefine(userHint: String = "") {
        if (aiRefining) return
        val cfg = AiConfig.load(context)
        if (!cfg.enabled) {
            MiuixToastHelper.showShort(context, "请先在「设置 → AI 记账配置」中启用 AI 记账")
            return
        }
        if (!cfg.isTextReady()) {
            MiuixToastHelper.showShort(context, "请先在「设置 → AI 记账配置」中填写 Base URL、API Key 与文本模型")
            return
        }
        val sourceText = state.sourceText.orEmpty()
        if (sourceText.trim().isEmpty()) {
            MiuixToastHelper.showShort(context, "未捕获到当前页面文本，无法使用 AI 精确识别")
            return
        }
        val sourceTextSafe = state.sourceText.orEmpty()
        if (com.example.budgetapp.util.autotrack.SensitivePageGuard
                .detectSensitiveText(sourceTextSafe.split("\n")) != null) {
            MiuixToastHelper.showShort(context, "页面含密码/验证码等敏感信息，已中止云端 AI 识别")
            return
        }
        val curAmount = amountText.trim().toDoubleOrNull() ?: 0.0
        val previewFull = AutoTrackAiRefiner.buildPreviewContent(
            context.applicationContext,
            sourceTextSafe,
            state.sourceApp.orEmpty(),
            curAmount,
            currentType,
            selectedCategory,
            selectedSubCategory.orEmpty(),
            noteText,
            userHint
        )
        val extractedText = run {
            val start = previewFull.indexOf("<<<\n")
            val end = previewFull.indexOf("\n>>>")
            if (start >= 0 && end > start + 4) {
                previewFull.substring(start + 4, end).trim()
            } else {
                previewFull.trim()
            }
        }
        val cleanedLines = extractedText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        val truncated = cleanedLines.length > 600
        val displayBody = if (truncated) cleanedLines.take(600) else cleanedLines
        val typeLabel = when (currentType) {
            1 -> "收入"
            2 -> "转账"
            3 -> "负债"
            4 -> "借出"
            else -> "支出"
        }
        val categoryLabel = listOf(selectedCategory, selectedSubCategory.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        aiPreviewPayload = AiRefinePreviewPayload(
            userHint = userHint?.trim()?.takeIf { it.isNotEmpty() },
            sourceApp = state.sourceApp.orEmpty().ifBlank { "未知来源" },
            amountLabel = String.format(Locale.CHINA, "¥%.2f", curAmount),
            typeLabel = typeLabel,
            categoryLabel = categoryLabel.ifBlank { "未分类" },
            noteText = noteText.trim(),
            sanitizedText = displayBody,
            truncated = truncated
        )
    }

    fun showAiCorrectionDialog() {
        aiCorrectionHint = ""
        showAiCorrectionSheet = true
    }

    val configuration = LocalConfiguration.current
    val screenHeight = configuration.screenHeightDp.dp
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val maxBodyHeight = if (imeVisible) 200.dp else (screenHeight * 0.50f).coerceIn(300.dp, 440.dp)
    val pickerMaxHeight = if (imeVisible) 280.dp else (screenHeight * 0.68f).coerceIn(380.dp, 560.dp)

    val sheetBg = MiuixTheme.colorScheme.background
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val backdrop = rememberMiuixBackdrop(backgroundColor = sheetBg)

    var cardHeightPx by remember { mutableFloatStateOf(with(density) { 560.dp.toPx() }) }
    var headerHeightPx by remember { mutableFloatStateOf(with(density) { 62.dp.toPx() }) }
    val peekPx = remember { MinimizedAutoTrackHandle.getPeekContentHeightPx(context).toFloat() }
    val cardOffsetY = remember { Animatable(if (fromPeek) (cardHeightPx - peekPx).coerceAtLeast(0f) else cardHeightPx) }
    val dragOffsetPx = remember { mutableFloatStateOf(0f) }
    val scrimAlpha = remember { Animatable(0f) }
    var isMinimizing by remember { mutableStateOf(false) }

    val isCouiMotion = MiuixTheme.isCoui
    val sheetEnterEase = if (isCouiMotion) COUI_DIALOG_ENTER_EASING else HyperOsEase
    val sheetExitEase = if (isCouiMotion) COUI_DIALOG_EXIT_EASING else HyperOsEase
    val targetScrim = if (isCouiMotion) CouiDialogDefaults.themeColors(MiuixTheme.isDark).dimAmount else 0.45f
    val enterBaseMs = if (isCouiMotion) COUI_DIALOG_ENTER_MS else com.example.budgetapp.util.MotionPolicy.SHEET_ENTER_MS
    val exitBaseMs = if (isCouiMotion) COUI_DIALOG_ENTER_MS else com.example.budgetapp.util.MotionPolicy.SHEET_EXIT_MS

    LaunchedEffect(Unit) {
        val enterMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(context, enterBaseMs)
        launch {
            cardOffsetY.animateTo(
                0f,
                animationSpec = tween(enterMs, easing = sheetEnterEase)
            )
            // 从 Peek 条展开时，旧悬浮条之前只靠视觉叠层过渡、从未关闭，
            // 会一直悬浮在确认窗底部挡住「取消/保存」按钮；展开动画结束后关闭它。
            if (fromPeek) {
                MinimizedAutoTrackHandle.dismiss()
            }
        }
        launch {
            scrimAlpha.animateTo(
                targetScrim,
                animationSpec = tween(enterMs, easing = sheetEnterEase)
            )
        }
    }

    fun triggerMinimize() {
        if (isMinimizing || saveInProgress) return
        isMinimizing = true
        saveDraftToState()
        val startDrag = dragOffsetPx.floatValue
        val startY = (cardOffsetY.value + startDrag).coerceAtLeast(0f)
        val maxSpan = (cardHeightPx - peekPx).coerceAtLeast(1f)
        val startScrim = if (startDrag > 0f) {
            targetScrim * (1f - (startY / maxSpan).coerceIn(0f, 1f))
        } else {
            scrimAlpha.value.coerceIn(0f, targetScrim)
        }
        scope.launch {
            cardOffsetY.snapTo(startY)
            scrimAlpha.snapTo(startScrim)
            dragOffsetPx.floatValue = 0f
            val exitMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(context, exitBaseMs)
            val targetY = (cardHeightPx - peekPx).coerceAtLeast(0f)
            launch { cardOffsetY.animateTo(targetY, tween(exitMs, easing = sheetExitEase)) }
            launch { scrimAlpha.animateTo(0f, tween(exitMs, easing = sheetExitEase)) }
        }.invokeOnCompletion {
            onMinimized()
        }
    }

    controller.onMinimizeRequest = { triggerMinimize() }

    val dismissSession: () -> Unit = dismiss@{
        if (saveInProgress) {
            MiuixToastHelper.showShort(context, "账单正在保存，请稍候")
            return@dismiss
        }
        HapticUtils.tap(hostView)
        // 关闭确认窗后保留页面内容指纹（5 分钟内同页不再重复弹窗），
        // 否则同一页面在关闭后会立刻被无障碍事件再次识别、反复骚扰。
        SelectToSpeakService.dismissAutoTrackSession()
        onDismissed()
    }

    val dragThresholdPx = with(density) { 64.dp.toPx() }
    val minorDragPx = with(density) { 16.dp.toPx() }
    val sheetBodyScrollState = rememberScrollState()

    val finishSheetDrag: (Float) -> Unit = { velocity ->
        if (!isMinimizing && !saveInProgress) {
            val currentDrag = dragOffsetPx.floatValue
            if (currentDrag > dragThresholdPx || (velocity > 900f && currentDrag > minorDragPx)) {
                triggerMinimize()
            } else if (currentDrag > 0f) {
                val startY = (cardOffsetY.value + currentDrag).coerceAtLeast(0f)
                val maxSpan = (cardHeightPx - peekPx).coerceAtLeast(1f)
                val startScrim = targetScrim * (1f - (startY / maxSpan).coerceIn(0f, 1f))
                val settleMs = if (isCouiMotion) COUI_DIALOG_ENTER_MS else 260
                scope.launch {
                    cardOffsetY.snapTo(startY)
                    scrimAlpha.snapTo(startScrim)
                    dragOffsetPx.floatValue = 0f
                    launch { cardOffsetY.animateTo(0f, tween(settleMs, easing = sheetEnterEase)) }
                    launch { scrimAlpha.animateTo(targetScrim, tween(settleMs, easing = sheetEnterEase)) }
                }
            }
        }
    }

    val effectiveSheetOffsetY = (cardOffsetY.value + dragOffsetPx.floatValue).coerceAtLeast(0f)
    val latestFinishSheetDrag by rememberUpdatedState(finishSheetDrag)
    val effectiveScrimAlpha = if (dragOffsetPx.floatValue > 0f) {
        val maxSpan = (cardHeightPx - peekPx).coerceAtLeast(1f)
        targetScrim * (1f - (effectiveSheetOffsetY / maxSpan).coerceIn(0f, 1f))
    } else {
        scrimAlpha.value.coerceIn(0f, targetScrim)
    }

    CompositionLocalProvider(LocalMiuixBackdrop provides backdrop) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Scrim: strict sibling of Card; drag/collapse/expand ONLY adjusts scrimAlpha
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = effectiveScrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { triggerMinimize() }
            )

            // OS4 style BottomSheet surface: strict sibling of Scrim; alpha NEVER fades during drag
            val layerBackdropHostView = LocalView.current
            DisposableEffect(layerBackdropHostView) {
                CardSourceBounds.markBlurHost(layerBackdropHostView)
                onDispose { }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .bookaImePadding()
                    .onSizeChanged { cardHeightPx = it.height.toFloat() }
                    // 放在 graphicsLayer 之前以获取不受平移影响的稳定父级坐标，并在 Initial 通道拦截下拉手势，
                    // 避免被 CouiOverscrollEffect / 子控件 clickable 吞掉，同时零协程延迟跟手驱动 translationY。
                    .pointerInput(sheetBodyScrollState) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            if (isMinimizing || saveInProgress) return@awaitEachGesture
                            val pointerId = down.id
                            val localDownY = down.position.y - cardOffsetY.value - dragOffsetPx.floatValue
                            val startedInHeader = localDownY <= headerHeightPx
                            val canDragBody = controller.currentPage == 0 && sheetBodyScrollState.value == 0
                            if (!startedInHeader && !canDragBody) return@awaitEachGesture

                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            val startY = down.position.y
                            val startX = down.position.x
                            val baseDrag = dragOffsetPx.floatValue
                            var draggingSheet = false

                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    if (draggingSheet) {
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        latestFinishSheetDrag(velocityTracker.calculateVelocity().y)
                                    }
                                    break
                                }
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val totalDx = change.position.x - startX
                                val totalDy = change.position.y - startY

                                if (!draggingSheet) {
                                    val absX = kotlin.math.abs(totalDx)
                                    val absY = kotlin.math.abs(totalDy)
                                    // 横向滑动（如 LazyRow 分类栏）或上滑（正文滚动）立即放行给子控件。
                                    if (absX > touchSlop && absX >= absY) {
                                        break
                                    }
                                    if (totalDy < -touchSlop) {
                                        break
                                    }
                                    if (totalDy > touchSlop && totalDy > absX * 1.15f) {
                                        val bodyStillAtTop = controller.currentPage == 0 && sheetBodyScrollState.value == 0
                                        if (!startedInHeader && !bodyStillAtTop) {
                                            break
                                        }
                                        draggingSheet = true
                                        dragOffsetPx.floatValue = (baseDrag + totalDy).coerceAtLeast(0f)
                                        change.consume()
                                    }
                                } else {
                                    dragOffsetPx.floatValue = (baseDrag + totalDy).coerceAtLeast(0f)
                                    change.consume()
                                }
                            }
                        }
                    }
                    .graphicsLayer { translationY = (cardOffsetY.value + dragOffsetPx.floatValue).coerceAtLeast(0f) }
                    .clip(sheetShape)
                    .miuixLayerBackdrop(backdrop)
                    .background(sheetBg)
                    .border(
                        width = 0.5.dp,
                        color = if (MiuixTheme.isCoui) {
                            CouiTheme.colorScheme.onSurface.copy(alpha = if (MiuixTheme.isDark) 0.12f else 0.06f)
                        } else {
                            MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.4f)
                        },
                        shape = sheetShape
                    )
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val page = controller.currentPage
                    val title = when (page) {
                        1 -> "选择分类"
                        2 -> if (assetPickerTarget == 1) "选择转入账户"
                             else if (currentType == 2) "选择转出账户" else "选择账户"
                        else -> "确认记账"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { headerHeightPx = it.height.toFloat() }
                    ) {
                        // Drag Handle
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 38.dp, height = 4.5.dp)
                                    .clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.24f))
                            )
                        }

                        // Fixed sheet header: back (sub pages) + centered title + search (sub pages)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .then(
                                    if (page != 0) {
                                        Modifier.clickable {
                                            HapticUtils.tap(hostView)
                                            controller.currentPage = 0
                                        }
                                    } else {
                                        Modifier.clickable { dismissSession() }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (page != 0) {
                                MiuixSymbolIcon(
                                    symbol = MiuixIcons.Symbol.Back,
                                    contentDescription = "返回",
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                MiuixSymbolIcon(
                                    symbol = MiuixIcons.Symbol.Close1,
                                    contentDescription = "关闭",
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Text(
                            text = title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .then(
                                    if (page != 0) {
                                        Modifier.clickable {
                                            HapticUtils.tap(hostView)
                                            if (page == 1) {
                                                controller.isCatSearchOpen = !controller.isCatSearchOpen
                                            } else {
                                                controller.isAssetSearchOpen = !controller.isAssetSearchOpen
                                            }
                                        }
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (page != 0) {
                                MiuixSymbolIcon(
                                    symbol = MiuixIcons.Symbol.Search,
                                    contentDescription = "搜索",
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                    }

                    AnimatedContent(
                        targetState = controller.currentPage,
                        transitionSpec = {
                            val forward = targetState > initialState
                            val slideMs = if (isCouiMotion) COUI_DIALOG_ENTER_MS else 260
                            slideInHorizontally(
                                animationSpec = tween(slideMs, easing = sheetEnterEase),
                                initialOffsetX = { w -> if (forward) w else -w }
                            ) togetherWith slideOutHorizontally(
                                animationSpec = tween(slideMs, easing = sheetExitEase),
                                targetOffsetX = { w -> if (forward) -w else w }
                            )
                        },
                        label = "autotrack_inner_pages"
                    ) { pageIndex ->
                        when (pageIndex) {
                            1 -> AutoTrackCategoryPickerPage(
                                currentType = currentType,
                                parents = activeParents,
                                selectedCategory = selectedCategory,
                                selectedSubCategory = selectedSubCategory,
                                isSearchOpen = controller.isCatSearchOpen,
                                onSelect = { parent, sub ->
                                    selectedCategory = parent
                                    selectedSubCategory = sub
                                    controller.currentPage = 0
                                },
                                onCategoriesChanged = {
                                    expenseCategories = loadFilteredCategories(context, 0)
                                    incomeCategories = loadFilteredCategories(context, 1)
                                },
                                maxPanelHeight = pickerMaxHeight
                            )
                            2 -> AutoTrackAssetPickerPage(
                                assets = loadedAssets,
                                selectedAssetId = if (assetPickerTarget == 1) transferToAssetId else selectedAssetId,
                                isSearchOpen = controller.isAssetSearchOpen,
                                allowUnlinked = assetPickerTarget != 1 && currentType != 2,
                                onSelect = { id ->
                                    if (assetPickerTarget == 1) transferToAssetId = id
                                    else selectedAssetId = id
                                    controller.currentPage = 0
                                },
                                maxPanelHeight = pickerMaxHeight
                            )
                            else -> AutoTrackMainPage(
                                currentType = currentType,
                                onTypeChange = { t ->
                                    currentType = t
                                    selectedSubCategory = null
                                    if (t == 2) autoMatchTransferAccounts()
                                },
                                showAiRefine = true,
                                aiRefining = aiRefining,
                                aiRecognizing = aiRecognizing,
                                onAiRefine = { requestAiRefine() },
                                showAiCorrection = hasAiRefined,
                                onAiCorrection = { showAiCorrectionDialog() },
                                similarMatch = visibleSimilarMatch,
                                refundHint = refundHintText,
                                reviewWarning = state.confirmationReviewWarning,
                                onDismissSimilar = {
                                    visibleSimilarMatch?.let { m ->
                                        dismissedSimilarKey = "${m.existing.id}_${currentType}_${amountText.trim()}"
                                    }
                                },
                                isCurrencyEnabled = isCurrencyEnabled,
                                currencySymbol = currencySymbol,
                                onCurrencyClick = {
                                    val next = CurrencyUtils.getNextCurrency(currencySymbol)
                                    currencySymbol = next
                                },
                                amountText = amountText,
                                bodyScrollState = sheetBodyScrollState,
                                onAmountChange = { amountText = sanitizeAmountInput(it) },
                                activeParents = activeParents,
                                selectedCategory = selectedCategory,
                                selectedSubCategory = selectedSubCategory,
                                onSelectCategory = { cat ->
                                    selectedCategory = cat
                                    selectedSubCategory = null
                                },
                                onSelectSubCategory = { sub -> selectedSubCategory = sub },
                                onOpenCategoryPicker = { controller.currentPage = 1 },
                                customCategory = customCategory,
                                onCustomCategoryChange = { customCategory = it },
                                targetObject = targetObject,
                                onTargetObjectChange = { targetObject = it },
                                showAssetRow = config.isAssetsEnabled,
                                assetName = loadedAssets.firstOrNull { it.id == selectedAssetId }?.name ?: "不关联资产",
                                onOpenAssetPicker = {
                                    assetPickerTarget = 0
                                    controller.currentPage = 2
                                },
                                transferFromName = loadedAssets.firstOrNull { it.id == selectedAssetId }?.name ?: "",
                                transferToName = loadedAssets.firstOrNull { it.id == transferToAssetId }?.name ?: "",
                                onOpenTransferFromPicker = {
                                    assetPickerTarget = 0
                                    controller.currentPage = 2
                                },
                                onOpenTransferToPicker = {
                                    assetPickerTarget = 1
                                    controller.currentPage = 2
                                },
                                noteText = noteText,
                                onNoteChange = { noteText = it },
                                remarkText = remarkText,
                                onRemarkChange = { remarkText = it },
                                locationText = locationText,
                                onLocationChange = { locationText = it },
                                transactionTime = transactionTime,
                                onPickTime = {
                                    val cal = Calendar.getInstance().apply {
                                        if (transactionTime > 0L) timeInMillis = transactionTime
                                    }
                                    MiuixDatePickerHelper.showDatePicker(
                                        activity,
                                        cal.get(Calendar.YEAR),
                                        cal.get(Calendar.MONTH) + 1,
                                        cal.get(Calendar.DAY_OF_MONTH)
                                    ) { y, m, d ->
                                        MiuixDatePickerHelper.showTimePicker(
                                            activity,
                                            cal.get(Calendar.HOUR_OF_DAY),
                                            cal.get(Calendar.MINUTE)
                                        ) { h, min ->
                                            val picked = Calendar.getInstance().apply {
                                                set(y, m - 1, d, h, min, 0)
                                            }
                                            transactionTime = picked.timeInMillis
                                        }
                                    }
                                },
                                excludeFromBudget = excludeFromBudget,
                                onToggleExcludeBudget = { excludeFromBudget = !excludeFromBudget },
                                excludeFromStats = excludeFromStats,
                                onToggleExcludeStats = { excludeFromStats = !excludeFromStats },
                                isReimbursable = isReimbursable,
                                onToggleReimburse = { isReimbursable = !isReimbursable },
                                tags = tagList,
                                onTagsChange = { tagList = it },
                                photoPath = photoPath,
                                onPickPhoto = {
                                    val intent = Intent(activity, PhotoActionActivity::class.java).apply {
                                        putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, PhotoActionActivity.ACTION_SELECT)
                                        putExtra(PhotoActionActivity.EXTRA_RECEIVER, object : ResultReceiver(Handler(Looper.getMainLooper())) {
                                            override fun onReceiveResult(resultCode: Int, resultData: android.os.Bundle?) {
                                                if (resultCode == 1 && resultData != null) {
                                                    photoPath = resultData.getString(PhotoActionActivity.KEY_RESULT_URI)
                                                }
                                            }
                                        })
                                    }
                                    activity.startActivity(intent)
                                },
                                onViewPhoto = {
                                    val p = photoPath ?: return@AutoTrackMainPage
                                    val intent = Intent(activity, PhotoActionActivity::class.java).apply {
                                        putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, PhotoActionActivity.ACTION_VIEW)
                                        putExtra(PhotoActionActivity.EXTRA_IMAGE_URI, p)
                                    }
                                    activity.startActivity(intent)
                                },
                                maxBodyHeight = maxBodyHeight,
                                onCancel = dismissSession,
                                onSave = {
                                    if (saveInProgress) return@AutoTrackMainPage
                                    val finalAmount = amountText.trim().toDoubleOrNull()
                                    if (finalAmount == null || !finalAmount.isFinite() || finalAmount <= 0.0) {
                                        HapticUtils.reject(hostView)
                                        MiuixToastHelper.showShort(context, "金额错误")
                                        return@AutoTrackMainPage
                                    }
                                    if (currentType == 2) {
                                        if (!config.isAssetsEnabled) {
                                            HapticUtils.reject(hostView)
                                            MiuixToastHelper.showShort(context, "请先在设置中开启资产管理")
                                            return@AutoTrackMainPage
                                        }
                                        val fromName = loadedAssets.firstOrNull { it.id == selectedAssetId }?.name
                                        val toName = loadedAssets.firstOrNull { it.id == transferToAssetId }?.name
                                        if (selectedAssetId <= 0 || fromName.isNullOrBlank()) {
                                            HapticUtils.reject(hostView)
                                            MiuixToastHelper.showShort(context, "请选择转出账户")
                                            return@AutoTrackMainPage
                                        }
                                        if (transferToAssetId <= 0 || toName.isNullOrBlank()) {
                                            HapticUtils.reject(hostView)
                                            MiuixToastHelper.showShort(context, "请选择转入账户")
                                            return@AutoTrackMainPage
                                        }
                                        if (selectedAssetId == transferToAssetId) {
                                            HapticUtils.reject(hostView)
                                            MiuixToastHelper.showShort(context, "转出和转入账户不能相同")
                                            return@AutoTrackMainPage
                                        }
                                        val finalRemark = remarkText.trim().ifBlank { noteText.trim() }
                                        val finalTags = TagManager.encodeTags(
                                            TagManager.mergeTagsWithRemark(tagList, finalRemark)
                                        )
                                        val finalSymbol = if (isCurrencyEnabled) currencySymbol else state.currencySymbol.ifBlank { "¥" }
                                        saveInProgress = true
                                        saveDraftToState()
                                        SelectToSpeakService.persistActiveConfirmationRecovery()
                                        HapticUtils.confirm(hostView)
                                        val transferFingerprint =
                                            if (state.disableFingerprint) {
                                                com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                                                    "", "", "", ""
                                                )
                                            } else {
                                                val identified =
                                                    com.example.budgetapp.util.autotrack.TransactionFingerprintStore.buildWithIdentifiers(
                                                        finalAmount,
                                                        2,
                                                        "$fromName -> $toName",
                                                        finalRemark,
                                                        "",
                                                        selectedAssetId,
                                                        transactionTime,
                                                        state.fingerprintTimePrecision,
                                                        state.fingerprintOrderId,
                                                        state.fingerprintTransactionId,
                                                        finalSymbol,
                                                        state.sourcePackage.orEmpty()
                                                    )
                                                if (state.batchIndex >= 0) {
                                                    com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                                                        identified.exactKeySpec(), "",
                                                        identified.orderId, identified.counterparty
                                                    )
                                                } else identified
                                            }
                                        try {
                                            if (com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                                                    .isDuplicateExcludingReservation(
                                                        context.applicationContext,
                                                        transferFingerprint,
                                                        state.fingerprintReservedAt,
                                                        System.currentTimeMillis()
                                                    )
                                            ) {
                                                SelectToSpeakService.dismissAutoTrackSession()
                                                MiuixToastHelper.showShort(context, "该笔转账已由其他通道保存，已跳过重复入账")
                                                onDismissed()
                                                return@AutoTrackMainPage
                                            }
                                        } catch (_: Throwable) {
                                        }
                                        val onTransferCommitted: () -> Unit = {
                                            com.example.budgetapp.util.autotrack.TransactionFingerprintStore.record(
                                                context.applicationContext,
                                                transferFingerprint,
                                                System.currentTimeMillis()
                                            )
                                        }
                                        val onTransferSaved: () -> Unit = {
                                            SelectToSpeakService.dismissAutoTrackSession()
                                            MiuixToastHelper.showShort(context, "转账已记录")
                                            onDismissed()
                                        }
                                        val onTransferFailed: () -> Unit = {
                                            saveInProgress = false
                                            saveDraftToState()
                                            SelectToSpeakService.persistActiveConfirmationRecovery()
                                            MiuixToastHelper.showShort(context, "转账保存失败，账单已保留，请重试")
                                        }
                                        val onTransferDuplicate: () -> Unit = {
                                            SelectToSpeakService.dismissAutoTrackSession()
                                            MiuixToastHelper.showShort(context, "该笔转账已由其他通道保存，已跳过重复入账")
                                            onDismissed()
                                        }
                                        SelectToSpeakService.saveTransferToDatabase(
                                            context.applicationContext,
                                            finalAmount,
                                            selectedAssetId,
                                            transferToAssetId,
                                            finalRemark,
                                            transactionTime,
                                            finalSymbol,
                                            excludeFromBudget,
                                            excludeFromStats,
                                            finalTags,
                                            state.ledgerId,
                                            onTransferSaved,
                                            onTransferFailed,
                                            onTransferDuplicate,
                                            onTransferCommitted,
                                            transferFingerprint
                                        )
                                        return@AutoTrackMainPage
                                    }
                                    var finalCat = selectedCategory
                                    var targetObj: String? = null
                                    var liabilityLoanType = -1
                                    if (currentType == 3) {
                                        targetObj = targetObject.trim()
                                        if (targetObj.isEmpty()) {
                                            MiuixToastHelper.showShort(context, "请输入负债对象")
                                            return@AutoTrackMainPage
                                        }
                                        liabilityLoanType = 1
                                    } else if (currentType == 4) {
                                        targetObj = targetObject.trim()
                                        if (targetObj.isEmpty()) {
                                            MiuixToastHelper.showShort(context, "请输入借出对象")
                                            return@AutoTrackMainPage
                                        }
                                        liabilityLoanType = 2
                                    } else if (finalCat == "自定义") {
                                        val c = customCategory.trim()
                                        finalCat = if (c.isNotEmpty()) c else if (currentType == 1) "退款" else "其他"
                                    }
                                    val finalRemark = remarkText.trim()
                                    val finalTags = TagManager.encodeTags(
                                        TagManager.mergeTagsWithRemark(tagList, finalRemark)
                                    )
                                    val pendingReimburse = currentType == 0 && isReimbursable
                                    val assetIdInt = if (config.isAssetsEnabled) selectedAssetId else 0
                                    val finalSymbol = if (isCurrencyEnabled) currencySymbol else state.currencySymbol.ifBlank { "¥" }

                                    val commitSave: (Int) -> Unit = commitSave@{ learnSource ->
                                        if (saveInProgress) return@commitSave
                                        saveInProgress = true
                                        // 支付方式原文 → 账户强记忆：仅当用户改选了账户且确实识别到支付方式原文时学习。
                                        try {
                                            val payRaw = state.payMethodRaw.orEmpty().trim()
                                            if (payRaw.isNotEmpty() && assetIdInt > 0
                                                && assetIdInt != state.matchedAssetId
                                            ) {
                                                com.example.budgetapp.util.autotrack.PayMethodAccountMemory.remember(
                                                    context.applicationContext,
                                                    payRaw,
                                                    state.sourcePackage.orEmpty(),
                                                    assetIdInt
                                                )
                                            }
                                        } catch (_: Throwable) {
                                        }
                                        saveDraftToState()
                                        SelectToSpeakService.persistActiveConfirmationRecovery()
                                        HapticUtils.confirm(hostView)
                                        val finalFingerprint =
                                            if (state.disableFingerprint) {
                                                com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                                                    "", "", "", ""
                                                )
                                            } else {
                                                val identified =
                                                    com.example.budgetapp.util.autotrack.TransactionFingerprintStore.buildWithIdentifiers(
                                                        finalAmount,
                                                        currentType,
                                                        state.note.ifBlank { noteText },
                                                        state.remark.ifBlank { finalRemark },
                                                        state.payMethodRaw.orEmpty(),
                                                        assetIdInt,
                                                        transactionTime,
                                                        state.fingerprintTimePrecision,
                                                        state.fingerprintOrderId,
                                                        state.fingerprintTransactionId,
                                                        finalSymbol,
                                                        state.sourcePackage.orEmpty()
                                                    )
                                                if (state.batchIndex >= 0) {
                                                    com.example.budgetapp.util.autotrack.TransactionFingerprintStore.Fingerprint(
                                                        identified.exactKeySpec(), "",
                                                        identified.orderId, identified.counterparty
                                                    )
                                                } else identified
                                            }
                                        try {
                                            if (com.example.budgetapp.util.autotrack.TransactionFingerprintStore
                                                    .isDuplicateExcludingReservation(
                                                        context.applicationContext,
                                                        finalFingerprint,
                                                        state.fingerprintReservedAt,
                                                        System.currentTimeMillis()
                                                    )
                                            ) {
                                                SelectToSpeakService.dismissAutoTrackSession()
                                                MiuixToastHelper.showShort(context, "该笔账单已由其他通道保存，已跳过重复入账")
                                                onDismissed()
                                                return@commitSave
                                            }
                                        } catch (_: Throwable) {
                                        }
                                        val onSaveCommitted: () -> Unit = {
                                            com.example.budgetapp.util.autotrack.TransactionFingerprintStore.record(
                                                context.applicationContext,
                                                finalFingerprint,
                                                System.currentTimeMillis()
                                            )
                                        }
                                        val onSaved: () -> Unit = {
                                            // 【准确率度量】对比“初始建议快照”与用户最终提交，记录一次采纳事件。
                                            try {
                                                if (!state.suggestedCategory.isNullOrEmpty()) {
                                                    com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.record(
                                                        context.applicationContext,
                                                        com.example.budgetapp.metrics.AccuracyEvent.builder()
                                                            .source(state.accuracySource)
                                                            .suggestedCategory(state.suggestedCategory)
                                                            .suggestedSubCategory(state.suggestedSubCategory)
                                                            .finalCategory(finalCat)
                                                            .finalSubCategory(selectedSubCategory)
                                                            .modelAssisted(state.suggestedModelAssisted)
                                                            .build()
                                                    )
                                                }
                                            } catch (_: Throwable) {
                                            }
                                            SelectToSpeakService.dismissAutoTrackSession()
                                            MiuixToastHelper.showShort(context, "已记账")
                                            onDismissed()
                                        }
                                        val onSaveFailed: () -> Unit = {
                                            saveInProgress = false
                                            saveDraftToState()
                                            SelectToSpeakService.persistActiveConfirmationRecovery()
                                            MiuixToastHelper.showShort(context, "保存失败，账单已保留，请重试")
                                        }
                                        val onSaveDuplicate: () -> Unit = {
                                            SelectToSpeakService.dismissAutoTrackSession()
                                            MiuixToastHelper.showShort(context, "该笔账单已由其他通道保存，已跳过重复入账")
                                            onDismissed()
                                        }
                                        SelectToSpeakService.saveTransactionToDatabase(
                                            context.applicationContext,
                                            finalAmount,
                                            currentType,
                                            finalCat,
                                            selectedSubCategory,
                                            noteText,
                                            finalRemark,
                                            assetIdInt,
                                            finalSymbol,
                                            photoPath,
                                            transactionTime,
                                            targetObj,
                                            liabilityLoanType,
                                            excludeFromBudget,
                                            state.ledgerId,
                                            learnSource,
                                            state.suggestedCategory,
                                            state.suggestedSubCategory,
                                            excludeFromStats,
                                            finalTags,
                                            pendingReimburse,
                                            state.refundInflow && currentType == 0,
                                            onSaved,
                                            onSaveFailed,
                                            onSaveDuplicate,
                                            onSaveCommitted,
                                            finalFingerprint,
                                            locationText.trim()
                                        )
                                    }

                                    // ===== 三选一增量学习：仅当用户手动改了分类建议时才询问 =====
                                    val suggestedCat = state.suggestedCategory.orEmpty()
                                    val suggestedSub = state.suggestedSubCategory.orEmpty()
                                    val finalSubText = selectedSubCategory.orEmpty()
                                    val corrected = suggestedCat.isNotEmpty()
                                        && (finalCat != suggestedCat || finalSubText != suggestedSub)
                                        && (currentType == 0 || currentType == 1)
                                        && finalCat != "自定义"
                                    val learnKey = if (corrected) {
                                        com.example.budgetapp.util.autotrack.MerchantCategoryMemory
                                            .memoryKey(currentType, noteText)
                                    } else ""
                                    if (learnKey.isNotEmpty()) {
                                        learnChoiceBrand = com.example.budgetapp.util.autotrack.MerchantCategoryMemory
                                            .brandOf(noteText)
                                        learnChoiceTarget = finalCat + if (finalSubText.isNotEmpty()) "/$finalSubText" else ""
                                        learnChoiceFinalCat = finalCat
                                        learnChoiceFinalSub = finalSubText
                                        learnChoiceSave = commitSave
                                        learnChoicePending = true
                                    } else {
                                        // 未修改分类建议或无需弹窗询问：按弱确认样本入队，不冒充强纠正
                                        commitSave(if (corrected) -1 else com.example.budgetapp.database.CategoryVector.SOURCE_A11Y_WEAK)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // ===== 修正提示词底部弹窗（COUI 走原生 BottomSheet，MIUIX 保留原底部叠层） =====
        val aiCorrectionBody: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (MiuixTheme.isCoui) Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp)
                        else Modifier
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "补充用途或商户信息，AI 将结合页面内容重新识别",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                TextField(
                    value = aiCorrectionHint,
                    onValueChange = { aiCorrectionHint = it },
                    label = "例如：这是办公用品，不是餐饮",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MiuixGlassTextButton(
                        text = "取消",
                        onClick = { showAiCorrectionSheet = false },
                        modifier = Modifier.weight(1f)
                    )
                    MiuixGlassTextButton(
                        text = "重新识别",
                        primary = true,
                        onClick = {
                            val trimmed = aiCorrectionHint.trim()
                            if (trimmed.isNotEmpty()) {
                                showAiCorrectionSheet = false
                                requestAiRefine(trimmed)
                            } else {
                                MiuixToastHelper.showShort(context, "请输入修正提示词")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (MiuixTheme.isCoui) {
            WindowBottomSheet(
                show = showAiCorrectionSheet,
                title = "分类不对？输入修正提示词",
                onDismissRequest = { showAiCorrectionSheet = false }
            ) {
                aiCorrectionBody()
            }
        } else {
            AnimatedVisibility(
                visible = showAiCorrectionSheet,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .imePadding()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showAiCorrectionSheet = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val sheetRadius = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(sheetRadius)
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.3f))
                        )
                        Text(
                            text = "分类不对？输入修正提示词",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        aiCorrectionBody()
                    }
                }
            }
        }

        // ===== 即将发送给 AI 的内容（COUI 走原生 BottomSheet，保留退出动画快照） =====
        val previewData = aiPreviewPayload
        var lastPreviewData by remember { mutableStateOf<AiRefinePreviewPayload?>(null) }
        if (previewData != null) lastPreviewData = previewData
        val renderedPreview = previewData ?: lastPreviewData
        val aiPreviewBody: @Composable (AiRefinePreviewPayload) -> Unit = { data ->
            val cardBg = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.055f)
            val accentGreen = Color(0xFF22A06B)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (MiuixTheme.isCoui) Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp)
                        else Modifier
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (MiuixTheme.isCoui) "发送前确认脱敏信息" else "即将发送给 AI 的内容",
                        fontSize = if (MiuixTheme.isCoui) 13.sp else 17.sp,
                        fontWeight = if (MiuixTheme.isCoui) FontWeight.Normal else FontWeight.SemiBold,
                        color = if (MiuixTheme.isCoui) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface
                    )
                    MiuixTagBadge(
                        text = "已隐私脱敏",
                        color = accentGreen,
                        backgroundColor = accentGreen.copy(alpha = 0.14f),
                        cornerRadius = 999.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp
                    )
                }
                Text(
                    text = "确认后将发送以下信息至 AI 模型重新识别，敏感字段（手机号/卡号/身份证等）已自动脱敏。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    @Composable
                    fun PreviewFieldRow(label: String, value: String) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.width(68.dp)
                            )
                            Text(
                                text = value,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    PreviewFieldRow("来源应用", data.sourceApp)
                    PreviewFieldRow("当前金额", "${data.amountLabel}（${data.typeLabel}）")
                    PreviewFieldRow("当前分类", data.categoryLabel)
                    if (data.noteText.isNotEmpty()) {
                        PreviewFieldRow("商户/备注", data.noteText)
                    }
                    val hintText = data.userHint
                    if (!hintText.isNullOrEmpty()) {
                        PreviewFieldRow("修正提示", hintText)
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "页面文本预览",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .bookaVerticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = data.sanitizedText.ifBlank { "（无可用页面文本）" } +
                                if (data.truncated) "\n…（已截断，完整内容将脱敏后发送）" else "",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MiuixGlassTextButton(
                        text = "取消",
                        onClick = { aiPreviewPayload = null },
                        modifier = Modifier.weight(1f)
                    )
                    MiuixGlassTextButton(
                        text = "发送",
                        primary = true,
                        onClick = {
                            val hint = data.userHint.orEmpty()
                            aiPreviewPayload = null
                            runAiRefine(hint)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (MiuixTheme.isCoui) {
            WindowBottomSheet(
                show = previewData != null,
                title = "即将发送给 AI 的内容",
                onDismissRequest = { aiPreviewPayload = null }
            ) {
                if (renderedPreview != null) {
                    aiPreviewBody(renderedPreview)
                }
            }
        } else {
            AnimatedVisibility(
                visible = previewData != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150))
            ) {
                if (previewData != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { aiPreviewPayload = null },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val sheetRadius = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(sheetRadius)
                                .background(MiuixTheme.colorScheme.surfaceContainer)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .size(width = 36.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.3f))
                            )
                            aiPreviewBody(previewData)
                        }
                    }
                }
            }
        }

        // ===== 三选一增量学习弹窗：常驻挂载以保留 COUI 退场动画 =====
        val onLearnMerchant: () -> Unit = {
            try {
                com.example.budgetapp.util.autotrack.MerchantCategoryMemory.remember(
                    context.applicationContext, currentType, noteText,
                    learnChoiceFinalCat, learnChoiceFinalSub
                )
                com.example.budgetapp.util.autotrack.CorrectionStatsStore.recordCorrection(
                    context.applicationContext, "category", noteText
                )
                com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.recordLearningChoice(
                    context.applicationContext,
                    com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.LearningChoice.MERCHANT
                )
            } catch (_: Throwable) {
            }
            learnChoicePending = false
            val run = learnChoiceSave
            learnChoiceSave = null
            run?.invoke(com.example.budgetapp.database.CategoryVector.SOURCE_A11Y_STRONG)
        }
        val onLearnBrand: () -> Unit = {
            try {
                com.example.budgetapp.util.AiCategoryRuleManager.upsertRule(
                    context.applicationContext, learnChoiceBrand,
                    learnChoiceFinalCat, learnChoiceFinalSub, currentType
                )
                com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.recordLearningChoice(
                    context.applicationContext,
                    com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.LearningChoice.BRAND
                )
            } catch (_: Throwable) {
            }
            learnChoicePending = false
            val run = learnChoiceSave
            learnChoiceSave = null
            run?.invoke(com.example.budgetapp.database.CategoryVector.SOURCE_A11Y_STRONG)
        }
        val onLearnNone: () -> Unit = {
            com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.recordLearningChoice(
                context.applicationContext,
                com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.LearningChoice.NONE
            )
            learnChoicePending = false
            val run = learnChoiceSave
            learnChoiceSave = null
            run?.invoke(-1)
        }
        val dismissLearnChoice: () -> Unit = {
            learnChoicePending = false
            learnChoiceSave = null
        }
        if (MiuixTheme.isCoui) {
            val actionRows = buildList {
                add(
                    listOf(
                        CouiDialogAction(
                            text = "仅当前商户：${noteText.take(14)}",
                            onClick = onLearnMerchant,
                            style = CouiButtonStyle.Primary
                        )
                    )
                )
                if (learnChoiceBrand.isNotBlank()) {
                    add(
                        listOf(
                            CouiDialogAction(
                                text = "该品牌所有商户：${learnChoiceBrand}",
                                onClick = onLearnBrand,
                                style = CouiButtonStyle.Secondary
                            )
                        )
                    )
                }
                add(
                    listOf(
                        CouiDialogAction(
                            text = "不记住，仅本次修改",
                            onClick = onLearnNone,
                            style = CouiButtonStyle.Secondary
                        )
                    )
                )
            }
            CouiActionDialogHost(
                visible = learnChoicePending,
                title = "记住这次分类修改？",
                message = "已改为「$learnChoiceTarget」。下次自动记账时，按什么范围应用？",
                actionRows = actionRows,
                onDismissRequest = dismissLearnChoice
            )
        } else {
            WindowDialog(
                show = learnChoicePending,
                title = "记住这次分类修改？",
                summary = "已改为「$learnChoiceTarget」。下次自动记账时，按什么范围应用？",
                onDismissRequest = dismissLearnChoice
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiuixGlassTextButton(
                        text = "仅当前商户：${noteText.take(14)}",
                        primary = true,
                        onClick = onLearnMerchant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (learnChoiceBrand.isNotBlank()) {
                        MiuixGlassTextButton(
                            text = "该品牌所有商户：${learnChoiceBrand}",
                            onClick = onLearnBrand,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    MiuixGlassTextButton(
                        text = "不记住，仅本次修改",
                        onClick = onLearnNone,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    symbol: VariableSymbol,
    selected: Boolean,
    isDark: Boolean,
    small: Boolean = false,
    onClick: () -> Unit
) {
    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val contentColor = if (selected) MiuixTheme.colorScheme.onPrimary else onSurface.copy(alpha = 0.86f)
    MiuixSelectableChip(
        text = label,
        selected = selected,
        onClick = onClick,
        selectedContainerColor = primary,
        unselectedContainerColor = onSurface.copy(alpha = if (isDark) 0.08f else 0.05f),
        selectedContentColor = MiuixTheme.colorScheme.onPrimary,
        unselectedContentColor = onSurface.copy(alpha = 0.86f),
        selectedFontWeight = FontWeight.SemiBold,
        unselectedFontWeight = FontWeight.Medium,
        textStyle = TextStyle(fontSize = if (small) 11.5.sp else 12.5.sp),
        cornerRadius = if (MiuixTheme.isCoui) 999.dp else if (small) 8.dp else 10.dp,
        contentPadding = PaddingValues(
            horizontal = if (small) 7.dp else 9.dp,
            vertical = if (small) 4.dp else 6.dp
        ),
        leadingIcon = {
            MiuixSymbolIcon(
                symbol = symbol,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(if (small) 13.dp else 15.dp)
            )
        },
        iconSpacing = 4.dp
    )
}

@Composable
private fun TransferAccountButton(
    label: String,
    name: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val hasName = name.isNotBlank()
    val bg = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    MiuixTonalContainer(
        modifier = modifier,
        color = bg,
        cornerRadius = 13.dp,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 7.dp),
        onClick = { onClick() }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.BankCard,
                    contentDescription = null,
                    tint = if (hasName) primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (hasName) name else "选择账户",
                    fontSize = 13.sp,
                    fontWeight = if (hasName) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (hasName) onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SparkleAiIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        fun drawSparkle(cx: Float, cy: Float, radius: Float) {
            val inner = radius * 0.20f
            val path = Path().apply {
                moveTo(cx, cy - radius)
                quadraticBezierTo(cx + inner, cy - inner, cx + radius, cy)
                quadraticBezierTo(cx + inner, cy + inner, cx, cy + radius)
                quadraticBezierTo(cx - inner, cy + inner, cx - radius, cy)
                quadraticBezierTo(cx - inner, cy - inner, cx, cy - radius)
                close()
            }
            drawPath(path = path, color = tint)
        }
        drawSparkle(cx = w * 0.40f, cy = h * 0.40f, radius = h * 0.39f)
        drawSparkle(cx = w * 0.80f, cy = h * 0.78f, radius = h * 0.19f)
    }
}

@Composable
private fun QuickActionItem(
    symbol: VariableSymbol,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MiuixTheme.colorScheme.primary
    val contentColor = if (active) primary else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    MiuixSelectableChip(
        text = label,
        selected = active,
        onClick = onClick,
        modifier = modifier,
        selectedContainerColor = Color.Transparent,
        unselectedContainerColor = Color.Transparent,
        selectedContentColor = primary,
        unselectedContentColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.78f),
        selectedFontWeight = FontWeight.Medium,
        unselectedFontWeight = FontWeight.Normal,
        textStyle = TextStyle(fontSize = 12.5.sp),
        cornerRadius = if (MiuixTheme.isCoui) 999.dp else 10.dp,
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
        leadingIcon = {
            MiuixSymbolIcon(
                symbol = symbol,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
        },
        iconSpacing = 4.dp,
        contentAlignment = Alignment.CenterHorizontally
    )
}

@Composable
private fun TagChip(
    text: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    MiuixSelectableChip(
        text = text,
        selected = active,
        onClick = onClick,
        selectedContainerColor = accent.copy(alpha = 0.20f),
        unselectedContainerColor = accent.copy(alpha = 0.10f),
        selectedContentColor = accent,
        unselectedContentColor = accent,
        selectedFontWeight = FontWeight.SemiBold,
        unselectedFontWeight = FontWeight.Medium,
        textStyle = TextStyle(fontSize = 12.sp),
        cornerRadius = if (MiuixTheme.isCoui) 999.dp else 10.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        borderColor = if (active) accent.copy(alpha = 0.55f) else null,
        borderWidth = if (active) 1.dp else 0.dp
    )
}

private fun categorySymbolFor(name: String, isIncome: Boolean = false): VariableSymbol {
    val n = name.trim()
    fun has(vararg keys: String) = keys.any { n.contains(it, ignoreCase = true) }
    return when {
        has("食", "餐", "饭", "早餐", "午餐", "晚餐", "夜宵", "吃", "菜", "水果", "零食", "饮料", "咖啡", "奶茶", "外卖", "烘焙", "酒") ->
            MiuixIcons.Symbol.ExpressDeliveryTakeout
        has("娱乐", "休闲", "游戏", "电影", "音乐", "会员", "订阅", "ktv") -> MiuixIcons.Symbol.GameConsole
        has("运动", "健身", "体育") -> MiuixIcons.Symbol.IndoorSports
        has("旅行", "旅游", "酒店", "景点", "度假") -> MiuixIcons.Symbol.Location
        has("居家", "家居", "房租", "物业", "水电", "燃气", "住宿", "生活用品", "日用", "维修", "家装", "住房") ->
            MiuixIcons.Symbol.HomeScreen
        has("保险") -> MiuixIcons.Symbol.InsuranceFinance
        has("金融", "理财", "投资", "基金", "股票", "利息", "分红", "收益", "贷款", "还贷", "房贷", "车贷", "手续费") ->
            MiuixIcons.Symbol.Financial
        has("物流", "快递", "运输", "邮寄") -> MiuixIcons.Symbol.Car
        has("交通", "出行", "公交", "地铁", "打车", "出租", "加油", "停车", "过路", "高铁", "火车", "机票", "航班", "车") ->
            MiuixIcons.Symbol.Car
        has("数码", "电子", "电脑", "平板", "相机", "耳机") -> MiuixIcons.Symbol.Device
        has("通讯", "话费", "流量", "宽带", "网络", "手机") -> MiuixIcons.Symbol.Phone
        has("育儿", "母婴", "宝宝", "儿童", "孩子", "奶粉", "尿布", "玩具") -> MiuixIcons.Symbol.Child
        has("丽人", "美容", "美发", "美甲", "化妆", "护肤", "医美", "理发") -> MiuixIcons.Symbol.Face
        has("办公", "工作", "文具", "打印", "耗材") -> MiuixIcons.Symbol.Computer
        has("公益", "捐赠", "慈善", "捐款") -> MiuixIcons.Symbol.Community
        has("购物", "超市", "商场", "淘宝", "网购", "衣", "服饰", "鞋", "包", "饰品", "穿搭") ->
            MiuixIcons.Symbol.Store
        has("教育", "文化", "学习", "书", "课程", "培训", "考试", "学费") -> MiuixIcons.Symbol.Book
        has("送礼", "人情", "礼物", "红包", "请客", "份子") -> MiuixIcons.Symbol.Gift
        has("健康", "医疗", "药", "医院", "体检", "看病", "门诊", "保健") -> MiuixIcons.Symbol.HealthyPhoneUsage
        has("宠物") -> MiuixIcons.Symbol.Pet
        has("工资", "薪水", "薪资") -> MiuixIcons.Symbol.BankCard
        has("奖金", "年终奖", "绩效") -> MiuixIcons.Symbol.Starred
        has("兼职", "副业", "外快") -> MiuixIcons.Symbol.Schedule
        has("礼金") -> MiuixIcons.Symbol.Gift
        has("报销") -> MiuixIcons.Symbol.Document
        has("退款", "退回", "返现") -> MiuixIcons.Symbol.Refresh
        has("闲置出租", "出租", "租赁") -> MiuixIcons.Symbol.Key
        has("二手", "转卖", "出售") -> MiuixIcons.Symbol.Store
        has("回收", "循环") -> MiuixIcons.Symbol.Cycle
        has("闲置") -> MiuixIcons.Symbol.Item
        has("经营", "生意", "营业") -> MiuixIcons.Symbol.Store
        has("补贴", "补助", "津贴") -> MiuixIcons.Symbol.Discount
        has("其他收入", "其它收入") -> MiuixIcons.Symbol.MoreCircle
        has("收入") -> MiuixIcons.Symbol.Wallet
        has("烂账", "欠款") -> MiuixIcons.Symbol.Notes
        has("罚款", "赔偿", "罚金") -> MiuixIcons.Symbol.Document
        has("其他", "其它") -> MiuixIcons.Symbol.GridView
        has("杂项") -> MiuixIcons.Symbol.Folder
        isIncome -> MiuixIcons.Symbol.Wallet
        else -> MiuixIcons.Symbol.Folder
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoTrackMainPage(
    currentType: Int,
    onTypeChange: (Int) -> Unit,
    showAiRefine: Boolean,
    aiRefining: Boolean,
    aiRecognizing: Boolean,
    onAiRefine: () -> Unit,
    showAiCorrection: Boolean = false,
    onAiCorrection: () -> Unit = {},
    similarMatch: SemanticDuplicateMatcher.SimilarMatch? = null,
    refundHint: String = "",
    onDismissSimilar: () -> Unit = {},
    reviewWarning: String = "",
    isCurrencyEnabled: Boolean,
    currencySymbol: String,
    onCurrencyClick: () -> Unit,
    amountText: String,
    onAmountChange: (String) -> Unit,
    activeParents: List<String>,
    selectedCategory: String,
    selectedSubCategory: String?,
    onSelectCategory: (String) -> Unit,
    onSelectSubCategory: (String?) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    customCategory: String,
    onCustomCategoryChange: (String) -> Unit,
    targetObject: String,
    onTargetObjectChange: (String) -> Unit,
    showAssetRow: Boolean,
    assetName: String,
    onOpenAssetPicker: () -> Unit,
    transferFromName: String,
    transferToName: String,
    onOpenTransferFromPicker: () -> Unit,
    onOpenTransferToPicker: () -> Unit,
    noteText: String,
    onNoteChange: (String) -> Unit,
    remarkText: String,
    onRemarkChange: (String) -> Unit,
    locationText: String = "",
    onLocationChange: (String) -> Unit = {},
    transactionTime: Long,
    onPickTime: () -> Unit,
    excludeFromBudget: Boolean,
    onToggleExcludeBudget: () -> Unit,
    excludeFromStats: Boolean,
    onToggleExcludeStats: () -> Unit,
    isReimbursable: Boolean,
    onToggleReimburse: () -> Unit,
    tags: List<String>,
    onTagsChange: (List<String>) -> Unit,
    photoPath: String?,
    onPickPhoto: () -> Unit,
    onViewPhoto: () -> Unit,
    maxBodyHeight: Dp,
    bodyScrollState: ScrollState = rememberScrollState(),
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isDark = MiuixTheme.isDark
    val couiMotion = MiuixTheme.isCoui
    val zoneEnterEase = if (couiMotion) COUI_DIALOG_ENTER_EASING else HyperOsEase
    val zoneExitEase = if (couiMotion) COUI_DIALOG_EXIT_EASING else HyperOsEase
    val zoneAnimMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(
        context,
        if (couiMotion) COUI_DIALOG_ENTER_MS else CONFIRM_ZONE_ANIM_MS
    )
    val zoneExitMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(
        context,
        if (couiMotion) COUI_DIALOG_CENTER_EXIT_MS else CONFIRM_ZONE_EXIT_MS
    )
    val isIncomeType = currentType == 1
    val isTransferType = currentType == 2
    val amountColor = when (currentType) {
        1 -> FinanceColors.incomeRed
        2 -> MiuixTheme.colorScheme.primary
        else -> FinanceColors.expenseGreen
    }
    val subs = remember(selectedCategory) {
        if (selectedCategory == "自定义") emptyList()
        else CategoryManager.getSubCategories(context, selectedCategory).orEmpty()
    }
    val timeLabel = remember(transactionTime) {
        val ts = if (transactionTime > 0L) transactionTime else System.currentTimeMillis()
        SimpleDateFormat("M月d日，EEE", Locale.CHINA).format(Date(ts))
    }
    val amountDisplay = remember(amountText, currentType) {
        val v = amountText.trim().ifEmpty { "0.00" }
        when (currentType) {
            1 -> "+$v"
            2 -> v
            else -> "-$v"
        }
    }
    val categories = remember(activeParents) {
        if (activeParents.contains("自定义")) activeParents else activeParents + "自定义"
    }
    val typeValues = remember { listOf(0, 1, 2, 3, 4) }
    val typeLabels = remember { listOf("支出", "收入", "转账", "负债", "借出") }

    var showTagDialog by remember { mutableStateOf(false) }
    var showPhotoActions by remember { mutableStateOf(false) }
    var tagInput by remember { mutableStateOf("") }

    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val dividerColor = if (MiuixTheme.isCoui) {
        MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.28f)
    } else {
        MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f)
    }
    val tagAccent = FinanceColors.expenseGreen
    val budgetAccent = FinanceColors.incomeRed
    val hasAsset = assetName.isNotBlank() && assetName != "不关联资产" && assetName != "无账户"
    val assetLabel = if (hasAsset) assetName else "无账户"
    val headerSymbol = when {
        currentType == 2 -> MiuixIcons.Symbol.Cycle
        currentType == 3 || currentType == 4 -> MiuixIcons.Symbol.Wallet
        else -> categorySymbolFor(if (selectedCategory.isBlank()) "其他" else selectedCategory, isIncomeType)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxBodyHeight)
                .bookaVerticalScroll(bodyScrollState)
                .padding(horizontal = 12.dp)
                .padding(top = 2.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (reviewWarning.isNotBlank()) {
                val reviewBg = if (isDark) Color(0xFF42270E).copy(alpha = 0.90f) else Color(0xFFFFF3E0)
                val reviewBorder = if (isDark) Color(0xFFFFB74D).copy(alpha = 0.65f) else Color(0xFFFF9800).copy(alpha = 0.72f)
                val reviewAccent = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                val reviewText = if (isDark) Color(0xFFFFE0B2) else Color(0xFFBF360C)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(reviewBg)
                        .border(1.dp, reviewBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(reviewAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "!",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFF2B1605) else Color.White
                        )
                    }
                    Text(
                        text = reviewWarning,
                        modifier = Modifier.weight(1f),
                        color = reviewText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            // ===== 相似账单强提示横幅 =====
            AnimatedVisibility(
                visible = similarMatch != null,
                enter = fadeIn(tween(180, easing = zoneEnterEase)) + expandVertically(tween(if (couiMotion) COUI_DIALOG_ENTER_MS else 220, easing = zoneEnterEase)),
                exit = fadeOut(tween(150, easing = zoneExitEase)) + shrinkVertically(tween(if (couiMotion) COUI_DIALOG_CENTER_EXIT_MS else 180, easing = zoneExitEase))
            ) {
                val match = similarMatch
                if (match != null) {
                    val ex = match.existing
                    val warnBg = if (isDark) Color(0xFF42270E).copy(alpha = 0.90f) else Color(0xFFFFF3E0)
                    val warnBorder = if (isDark) Color(0xFFFFB74D).copy(alpha = 0.65f) else Color(0xFFFF9800).copy(alpha = 0.72f)
                    val warnAccent = if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                    val warnText = if (isDark) Color(0xFFFFE0B2) else Color(0xFFBF360C)
                    val existingTime = remember(ex.date) {
                        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ex.date))
                    }
                    val existingSymbol = ex.currencySymbol?.takeIf { it.isNotBlank() } ?: "¥"
                    val existingAmount = String.format(Locale.CHINA, "%.2f", ex.amount)
                    val existingCat = ex.category?.takeIf { it.isNotBlank() } ?: "未分类"
                    val existingNote = ex.note?.takeIf { it.isNotBlank() }
                        ?: ex.remark?.takeIf { it.isNotBlank() }
                        ?: ""
                    val existingDetail = buildString {
                        append("已有：")
                        append(existingSymbol)
                        append(existingAmount)
                        append(" · ")
                        append(existingCat)
                        if (existingNote.isNotEmpty()) {
                            append(" · ")
                            append(existingNote)
                        }
                        append("（")
                        append(existingTime)
                        append("）")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(warnBg)
                            .border(1.dp, warnBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(warnAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "!",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF2B1605) else Color.White
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "疑似重复账单",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = warnAccent
                                )
                                MiuixTagBadge(
                                    text = match.reason,
                                    color = warnAccent,
                                    backgroundColor = warnAccent.copy(alpha = if (isDark) 0.22f else 0.14f),
                                    cornerRadius = 6.dp,
                                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 10.sp
                                )
                            }
                            Text(
                                text = existingDetail,
                                fontSize = 11.5.sp,
                                color = warnText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "忽略",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = warnAccent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    HapticUtils.tap(hostView)
                                    onDismissSimilar()
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // ===== 退款疑似原单提示（仅自动识别到退款 / 押金退回时出现，只提示不自动抵扣） =====
            AnimatedVisibility(
                visible = refundHint.isNotBlank(),
                enter = fadeIn(tween(180, easing = zoneEnterEase)) + expandVertically(tween(if (couiMotion) COUI_DIALOG_ENTER_MS else 220, easing = zoneEnterEase)),
                exit = fadeOut(tween(150, easing = zoneExitEase)) + shrinkVertically(tween(if (couiMotion) COUI_DIALOG_CENTER_EXIT_MS else 180, easing = zoneExitEase))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(primary.copy(alpha = if (isDark) 0.20f else 0.10f))
                        .border(1.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    MiuixSymbolIcon(
                        symbol = headerSymbol,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "这笔可能是退款",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primary
                        )
                        Text(
                            text = refundHint,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            // ===== 头部：左对齐头像 + 摘要（商户）+ 金额 + AI 胶囊 =====
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(primary.copy(alpha = if (isDark) 0.22f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    MiuixSymbolIcon(
                        symbol = headerSymbol,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    MiuixInlineTextField(
                        value = noteText,
                        onValueChange = onNoteChange,
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = onSurface,
                            textAlign = TextAlign.Start
                        ),
                        placeholder = "添加商户 / 摘要",
                        placeholderTextStyle = TextStyle(
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                        ),
                        cursorColor = primary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiuixInlineTextField(
                            value = amountDisplay,
                            onValueChange = { onAmountChange(sanitizeAmountInput(it)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = TextStyle(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = amountColor,
                                textAlign = TextAlign.Start,
                                fontFeatureSettings = "tnum"
                            ),
                            cursorColor = amountColor,
                            modifier = Modifier.weight(1f)
                        )
                        if (!aiRecognizing && !aiRefining && !showAiRefine && isCurrencyEnabled) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(primary.copy(alpha = if (isDark) 0.18f else 0.10f))
                                    .clickable {
                                        HapticUtils.tap(hostView)
                                        onCurrencyClick()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = currencySymbol,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = primary
                                )
                            }
                        }
                    }
                    if (aiRecognizing || aiRefining) {
                        Row(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(primary.copy(alpha = if (isDark) 0.18f else 0.10f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            InfiniteProgressIndicator(
                                size = 12.dp,
                                color = primary
                            )
                            Text(
                                text = "AI 识别中…",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = primary
                            )
                        }
                    } else if (showAiRefine) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (showAiCorrection) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(primary.copy(alpha = if (isDark) 0.14f else 0.08f))
                                        .clickable {
                                            HapticUtils.tap(hostView)
                                            onAiCorrection()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "修正",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = primary
                                    )
                                }
                            }
                            AiThinkingProcessButton()
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(if (MiuixTheme.isCoui) 999.dp else 10.dp))
                                    .background(primary.copy(alpha = if (isDark) 0.18f else 0.10f))
                                    .clickable {
                                        HapticUtils.tap(hostView)
                                        onAiRefine()
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MiuixSymbolIcon(
                                    symbol = MiuixIcons.Symbol.Search,
                                    contentDescription = "AI 精确识别",
                                    tint = primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "AI 精确识别",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // ===== 类型 Tab（COUI 走原生 SegmentedControl，MIUIX 保留卡片页签） =====
            if (MiuixTheme.isCoui) {
                CouiSegmentedControl(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    labels = typeLabels,
                    selectedIndex = typeValues.indexOf(currentType).coerceAtLeast(0),
                    onSelected = { idx ->
                        val t = typeValues.getOrElse(idx) { 0 }
                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                        if (t != currentType) onTypeChange(t)
                    }
                )
            } else {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        typeValues.forEachIndexed { idx, t ->
                            val selected = t == currentType
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) primary else Color.Transparent)
                                    .clickable {
                                        HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                        if (t != currentType) onTypeChange(t)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = typeLabels[idx],
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MiuixTheme.colorScheme.onPrimary
                                    else onSurface.copy(alpha = 0.72f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // ===== 分类卡片（单行横向胶囊 + 固定管理按钮，二级分类单行横向） / 转账账户卡片 / 负债借出对象输入 =====
            val confirmZone = when (currentType) {
                0 -> ConfirmTypeZone.Categories(isIncome = false)
                1 -> ConfirmTypeZone.Categories(isIncome = true)
                2 -> ConfirmTypeZone.Transfer
                3 -> ConfirmTypeZone.Target(isDebt = true)
                else -> ConfirmTypeZone.Target(isDebt = false)
            }
            AnimatedContent(
                targetState = confirmZone,
                transitionSpec = {
                    val structural = (initialState is ConfirmTypeZone.Categories) !=
                        (targetState is ConfirmTypeZone.Categories)
                    val content = if (structural) {
                        val expanding = targetState is ConfirmTypeZone.Categories
                        val rise = if (expanding) 1f else -1f
                        (fadeIn(tween(zoneAnimMs, delayMillis = zoneExitMs, easing = zoneEnterEase)) +
                            slideInVertically(tween(zoneAnimMs, easing = zoneEnterEase)) {
                                (it * 0.06f * rise).toInt()
                            })
                            .togetherWith(
                                fadeOut(tween(zoneExitMs, easing = zoneExitEase)) +
                                    slideOutVertically(tween(zoneExitMs, easing = zoneExitEase)) {
                                        (it * 0.04f * -rise).toInt()
                                    }
                            )
                    } else {
                        fadeIn(tween(zoneExitMs, easing = zoneEnterEase)) togetherWith fadeOut(tween(zoneExitMs, easing = zoneExitEase))
                    }
                    content.using(
                        SizeTransform(clip = true) { _, _ ->
                            tween(zoneAnimMs, easing = zoneEnterEase)
                        }
                    )
                },
                label = "confirmTypeZone"
            ) { zoneState ->
                when (zoneState) {
                    is ConfirmTypeZone.Categories -> {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val catListState = rememberLazyListState()
                            LaunchedEffect(selectedCategory, categories) {
                                val idx = categories.indexOf(selectedCategory)
                                if (idx >= 0) catListState.animateScrollToItem(idx)
                            }
                            LazyRow(
                                state = catListState,
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(categories, key = { it }) { cat ->
                                    val isCustom = cat == "自定义"
                                    CategoryChip(
                                        label = cat,
                                        symbol = if (isCustom) MiuixIcons.Symbol.Edit else categorySymbolFor(cat, isIncomeType),
                                        selected = selectedCategory == cat,
                                        isDark = isDark,
                                        onClick = {
                                            HapticUtils.tap(hostView)
                                            if (!isCustom && selectedCategory == cat) onSelectSubCategory(null)
                                            onSelectCategory(cat)
                                        }
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .width(if (MiuixTheme.isCoui) 0.5.dp else 1.dp)
                                    .height(20.dp)
                                    .background(dividerColor)
                            )
                            CategoryChip(
                                label = "管理",
                                symbol = MiuixIcons.Symbol.Add,
                                selected = false,
                                isDark = isDark,
                                onClick = {
                                    HapticUtils.tap(hostView)
                                    onOpenCategoryPicker()
                                }
                            )
                        }

                        AnimatedVisibility(
                            visible = selectedCategory != "自定义" && subs.isNotEmpty(),
                            enter = expandVertically(
                                animationSpec = tween(if (couiMotion) COUI_DIALOG_ENTER_MS else 230, easing = zoneEnterEase),
                                expandFrom = Alignment.Top
                            ) + fadeIn(animationSpec = tween(170, delayMillis = 40, easing = zoneEnterEase)),
                            exit = shrinkVertically(
                                animationSpec = tween(if (couiMotion) COUI_DIALOG_CENTER_EXIT_MS else 170, easing = zoneExitEase),
                                shrinkTowards = Alignment.Top
                            ) + fadeOut(animationSpec = tween(110, easing = zoneExitEase))
                        ) {
                            AnimatedContent(
                                targetState = selectedCategory,
                                transitionSpec = {
                                    (slideInHorizontally(
                                        animationSpec = tween(if (couiMotion) COUI_DIALOG_ENTER_MS else 230, easing = zoneEnterEase),
                                        initialOffsetX = { it / 4 }
                                    ) + fadeIn(animationSpec = tween(180, easing = zoneEnterEase))) togetherWith
                                        (slideOutHorizontally(
                                            animationSpec = tween(if (couiMotion) COUI_DIALOG_CENTER_EXIT_MS else 140, easing = zoneExitEase),
                                            targetOffsetX = { -it / 5 }
                                        ) + fadeOut(animationSpec = tween(100, easing = zoneExitEase)))
                                },
                                label = "autotrack_subcategory_expand"
                            ) { cat ->
                                val catSubs = remember(cat) {
                                    if (cat == "自定义") emptyList()
                                    else CategoryManager.getSubCategories(context, cat).orEmpty()
                                }
                                if (catSubs.isNotEmpty()) {
                                    val subListState = rememberLazyListState()
                                    LaunchedEffect(selectedSubCategory, catSubs) {
                                        val idx = if (selectedSubCategory == null) 0
                                        else catSubs.indexOf(selectedSubCategory) + 1
                                        if (idx >= 0) subListState.animateScrollToItem(idx)
                                    }
                                    LazyRow(
                                        state = subListState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MiuixTheme.colorScheme.surfaceContainer),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        item(key = "__all__") {
                                            CategoryChip(
                                                label = "全部",
                                                symbol = MiuixIcons.Symbol.GridView,
                                                selected = selectedSubCategory == null,
                                                isDark = isDark,
                                                small = true,
                                                onClick = {
                                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                    onSelectSubCategory(null)
                                                }
                                            )
                                        }
                                        items(catSubs, key = { it }) { sub ->
                                            val isSubSelected = sub == selectedSubCategory
                                            CategoryChip(
                                                label = sub,
                                                symbol = categorySymbolFor(sub, isIncomeType),
                                                selected = isSubSelected,
                                                isDark = isDark,
                                                small = true,
                                                onClick = {
                                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                                    onSelectSubCategory(if (isSubSelected) null else sub)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedCategory == "自定义") {
                            TextField(
                                value = customCategory,
                                onValueChange = onCustomCategoryChange,
                                label = "输入自定义分类名称",
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp)
                            )
                        }
                    }
                }
                    }
                    ConfirmTypeZone.Transfer -> {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        TransferAccountButton(
                            label = "转出账户",
                            name = transferFromName,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticUtils.tap(hostView)
                                onOpenTransferFromPicker()
                            }
                        )
                        Text(
                            text = "→",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = primary
                        )
                        TransferAccountButton(
                            label = "转入账户",
                            name = transferToName,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticUtils.tap(hostView)
                                onOpenTransferToPicker()
                            }
                        )
                    }
                }
                    }
                    is ConfirmTypeZone.Target -> {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Box(modifier = Modifier.padding(12.dp)) {
                        TextField(
                            value = targetObject,
                            onValueChange = onTargetObjectChange,
                            label = if (currentType == 3) "输入负债对象（必填）" else "输入借出对象（必填）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                    }
                }
            }

            // ===== 金额 / 日期 / 快捷操作 / 备注 卡片 =====
            MiuixSubPageCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticUtils.tap(hostView)
                                onPickTime()
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiuixSymbolIcon(
                            symbol = MiuixIcons.Symbol.Date,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = timeLabel,
                            fontSize = 13.sp,
                            color = onSurface.copy(alpha = 0.82f)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "修改",
                            fontSize = 12.sp,
                            color = primary
                        )
                    }

                    if (currentType != 2 && (showAssetRow || currentType == 0)) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = dividerColor
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showAssetRow) {
                                QuickActionItem(
                                    symbol = MiuixIcons.Symbol.BankCard,
                                    label = assetLabel,
                                    active = hasAsset,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        onOpenAssetPicker()
                                    }
                                )
                            }
                            if (currentType == 0) {
                                QuickActionItem(
                                    symbol = MiuixIcons.Symbol.Discount,
                                    label = if (isReimbursable) "可报销" else "不报销",
                                    active = isReimbursable,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        HapticUtils.toggle(hostView, !isReimbursable)
                                        onToggleReimburse()
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        thickness = 0.5.dp,
                        color = dividerColor
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "位置：",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        MiuixInlineTextField(
                            value = locationText,
                            onValueChange = onLocationChange,
                            textStyle = TextStyle(
                                fontSize = 14.sp,
                                color = onSurface
                            ),
                            placeholder = "无",
                            placeholderTextStyle = TextStyle(
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                            ),
                            cursorColor = primary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        thickness = 0.5.dp,
                        color = dividerColor
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "备注：",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        MiuixInlineTextField(
                            value = remarkText,
                            onValueChange = onRemarkChange,
                            textStyle = TextStyle(
                                fontSize = 14.sp,
                                color = onSurface
                            ),
                            placeholder = "添加备注（可选）",
                            placeholderTextStyle = TextStyle(
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
                            ),
                            cursorColor = primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // ===== 底部标签胶囊：不计收支 / 不计预算 / 已选标签 / + 标签 =====
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
                    .clipToBounds()
                    .animateContentSize(animationSpec = tween(zoneAnimMs, easing = zoneEnterEase)),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(
                    visible = currentType == 0 || currentType == 1,
                    enter = fadeIn(tween(zoneAnimMs, easing = zoneEnterEase)),
                    exit = fadeOut(tween(zoneExitMs, easing = zoneExitEase))
                ) {
                    TagChip(
                        text = "不计收支",
                        active = excludeFromStats,
                        accent = primary,
                        onClick = {
                            HapticUtils.toggle(hostView, !excludeFromStats)
                            onToggleExcludeStats()
                        }
                    )
                }
                AnimatedVisibility(
                    visible = currentType == 0,
                    enter = fadeIn(tween(zoneAnimMs, easing = zoneEnterEase)),
                    exit = fadeOut(tween(zoneExitMs, easing = zoneExitEase))
                ) {
                    TagChip(
                        text = "不计预算",
                        active = excludeFromBudget,
                        accent = budgetAccent,
                        onClick = {
                            HapticUtils.toggle(hostView, !excludeFromBudget)
                            onToggleExcludeBudget()
                        }
                    )
                }
                tags.forEach { tag ->
                    TagChip(
                        text = "#$tag ×",
                        active = true,
                        accent = tagAccent,
                        onClick = { onTagsChange(tags.filterNot { it == tag }) }
                    )
                }
                TagChip(
                    text = "+ 标签",
                    active = false,
                    accent = tagAccent,
                    onClick = { showTagDialog = true }
                )
            }
        }

        // ===== 固定底部按钮：取消 / 保存（COUI 走原生胶囊 Button） =====
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (MiuixTheme.isCoui) {
                CouiButton(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    onClick = { onCancel() },
                    style = CouiButtonStyle.Secondary
                ) {
                    Text(
                        text = "取消",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                CouiButton(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    onClick = { onSave() },
                    style = CouiButtonStyle.Primary
                ) {
                    Text(
                        text = "保存",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            } else {
                val cancelBg = onSurface.copy(alpha = if (isDark) 0.14f else 0.10f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cancelBg)
                        .clickable { onCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "取消",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface.copy(alpha = 0.85f)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(primary)
                        .clickable { onSave() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "保存",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }

    // ===== 标签选择弹窗：常驻挂载以保留 COUI 退场动画 =====
    val recentTags = remember(showTagDialog) {
        if (showTagDialog) TagManager.getRecentTags(context) else emptyList()
    }
    val dismissTagDialog: () -> Unit = {
        showTagDialog = false
        tagInput = ""
    }
    val tagDialogBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (MiuixTheme.isCoui) 0.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = tagInput,
                    onValueChange = { if (it.length <= 16) tagInput = it },
                    label = "输入标签名称",
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                val normalizedInput = TagManager.normalizeTag(tagInput)
                TextButton(
                    text = "添加",
                    enabled = normalizedInput.isNotEmpty() && tags.size < 5 && !tags.contains(normalizedInput),
                    onClick = {
                        val norm = TagManager.normalizeTag(tagInput)
                        if (norm.isNotEmpty() && !tags.contains(norm) && tags.size < 5) {
                            onTagsChange(tags + norm)
                        }
                        tagInput = ""
                    }
                )
            }
            val candidates = (tags + recentTags).distinct().filter { it.isNotBlank() }
            if (candidates.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    candidates.forEach { tag ->
                        val checked = tags.contains(tag)
                        TagChip(
                            text = if (checked) "#$tag ✓" else "#$tag",
                            active = checked,
                            accent = tagAccent,
                            onClick = {
                                if (checked) {
                                    onTagsChange(tags.filterNot { it == tag })
                                } else if (tags.size < 5) {
                                    onTagsChange(tags + tag)
                                } else {
                                    MiuixToastHelper.showShort(context, "最多添加 5 个标签")
                                }
                            }
                        )
                    }
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showTagDialog,
            title = "场景标签",
            message = "选择或添加标签，最多 5 个",
            actionRows = listOf(listOf(CouiDialogAction(text = "完成", onClick = dismissTagDialog, style = CouiButtonStyle.Primary))),
            onDismissRequest = dismissTagDialog,
            content = { tagDialogBody() }
        )
    } else {
        WindowDialog(
            show = showTagDialog,
            title = "场景标签",
            summary = "选择或添加标签，最多 5 个",
            onDismissRequest = dismissTagDialog
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tagDialogBody()
                MiuixGlassTextButton(text = "完成", primary = true, onClick = dismissTagDialog, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // ===== 已添加附件操作弹窗：常驻挂载以保留 COUI 退场动画 =====
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showPhotoActions,
            title = "照片附件",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "查看附件",
                        onClick = {
                            showPhotoActions = false
                            onViewPhoto()
                        },
                        style = CouiButtonStyle.Secondary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "更换附件",
                        onClick = {
                            showPhotoActions = false
                            onPickPhoto()
                        },
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = { showPhotoActions = false }
        )
    } else {
        WindowDialog(
            show = showPhotoActions,
            title = "照片附件",
            onDismissRequest = { showPhotoActions = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiuixGlassTextButton(
                    text = "查看附件",
                    onClick = {
                        showPhotoActions = false
                        onViewPhoto()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                MiuixGlassTextButton(
                    text = "更换附件",
                    onClick = {
                        showPhotoActions = false
                        onPickPhoto()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    }

@Composable
private fun AutoTrackCategoryPickerPage(
    currentType: Int,
    parents: List<String>,
    selectedCategory: String,
    selectedSubCategory: String?,
    isSearchOpen: Boolean,
    onSelect: (String, String?) -> Unit,
    onCategoriesChanged: () -> Unit,
    maxPanelHeight: Dp
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    var focusedParent by remember(parents, selectedCategory) {
        mutableStateOf(if (parents.contains(selectedCategory)) selectedCategory else parents.firstOrNull().orEmpty())
    }
    var searchQuery by remember { mutableStateOf("") }
    val filteredParents = remember(parents, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) parents else parents.filter { it.contains(q, ignoreCase = true) }
    }
    val subs = remember(focusedParent, searchQuery) {
        val raw = CategoryManager.getSubCategories(context, focusedParent).orEmpty()
        val q = searchQuery.trim()
        if (q.isEmpty()) raw else raw.filter { it.contains(q, ignoreCase = true) }
    }
    val listShape = if (MiuixTheme.isCoui) com.itos.coui.layout.CouiPageDefaults.shape else RoundedCornerShape(16.dp)
    val rowShape = RoundedCornerShape(10.dp)
    val selectedTint = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minOf(340.dp, maxPanelHeight), max = maxPanelHeight)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isSearchOpen) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "搜索分类",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
                    .clip(listShape)
                    .background(MiuixTheme.colorScheme.surfaceContainer),
                contentPadding = PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filteredParents) { p ->
                    val focused = p == focusedParent
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(if (focused) selectedTint else Color.Transparent)
                            .clickable {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                focusedParent = p
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = p,
                            fontSize = 13.5.sp,
                            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (focused) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable {
                                HapticUtils.tap(hostView)
                                val act = context as? android.app.Activity ?: return@clickable
                                MiuixDialogHelper.showTextInputDialog(act, "添加分类", "输入分类名称", "确定", "取消") { name ->
                                    val trimmed = name.trim()
                                    if (trimmed.isEmpty() || trimmed == "自定义" || SampleFilter.isExcludedChannelCategory(trimmed)) {
                                        MiuixToastHelper.showShort(context, "不支持该分类名称")
                                    } else {
                                        val list = (if (currentType == 1) CategoryManager.getIncomeCategories(context) else CategoryManager.getExpenseCategories(context)).orEmpty().toMutableList()
                                        if (!list.contains(trimmed)) list.add(trimmed)
                                        if (currentType == 1) CategoryManager.saveIncomeCategories(context, list) else CategoryManager.saveExpenseCategories(context, list)
                                        onCategoriesChanged()
                                        focusedParent = trimmed
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text("+ 添加分类", fontSize = 13.sp, color = MiuixTheme.colorScheme.primary)
                    }
                }
            }

            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .clip(listShape)
                    .background(MiuixTheme.colorScheme.surfaceContainer),
                contentPadding = PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable {
                                HapticUtils.tap(hostView)
                                onSelect(focusedParent, null)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "${focusedParent}其它",
                            fontSize = 13.5.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
                items(subs) { sub ->
                    val selected = focusedParent == selectedCategory && sub == selectedSubCategory
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(
                                if (selected) MiuixTheme.colorScheme.primary
                                else Color.Transparent
                            )
                            .clickable {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                onSelect(focusedParent, sub)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = sub,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            color = if (selected) MiuixTheme.colorScheme.onPrimary
                            else MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable {
                                HapticUtils.tap(hostView)
                                val act = context as? android.app.Activity ?: return@clickable
                                MiuixDialogHelper.showTextInputDialog(act, "添加二级分类", "输入子分类名称", "确定", "取消") { name ->
                                    val trimmed = name.trim()
                                    if (trimmed.isEmpty() || trimmed == "自定义" || SampleFilter.isExcludedChannelCategory(trimmed)) {
                                        MiuixToastHelper.showShort(context, "不支持该分类名称")
                                    } else {
                                        val list = CategoryManager.getSubCategories(context, focusedParent).orEmpty().toMutableList()
                                        if (!list.contains(trimmed)) list.add(trimmed)
                                        CategoryManager.saveSubCategories(context, focusedParent, list)
                                        onSelect(focusedParent, trimmed)
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text("+ 添加子类", fontSize = 13.sp, color = MiuixTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoTrackAssetPickerPage(
    assets: List<AssetAccount>,
    selectedAssetId: Int,
    isSearchOpen: Boolean,
    allowUnlinked: Boolean = true,
    onSelect: (Int) -> Unit,
    maxPanelHeight: Dp
) {
    val hostView = LocalView.current
    var searchQuery by remember { mutableStateOf("") }
    val visibleAssets = remember(assets, allowUnlinked) {
        if (allowUnlinked) assets else assets.filter { it.id != 0 }
    }
    val filtered = remember(visibleAssets, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) visibleAssets else visibleAssets.filter { it.name.orEmpty().contains(q, ignoreCase = true) }
    }
    val listShape = if (MiuixTheme.isCoui) com.itos.coui.layout.CouiPageDefaults.shape else RoundedCornerShape(16.dp)
    val rowShape = RoundedCornerShape(12.dp)
    val selectedTint = MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minOf(320.dp, maxPanelHeight), max = maxPanelHeight)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isSearchOpen) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "搜索账户",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(listShape)
                .background(MiuixTheme.colorScheme.surfaceContainer),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(filtered, key = { it.id }) { acc ->
                val selected = acc.id == selectedAssetId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(if (selected) selectedTint else Color.Transparent)
                        .clickable {
                            HapticUtils.tap(hostView)
                            onSelect(acc.id)
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = acc.name.orEmpty(),
                        fontSize = 14.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (acc.id != 0) {
                        Text(
                            text = String.format(Locale.CHINA, "¥%.2f", acc.amount),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }
    }
}

private fun loadFilteredCategories(context: Context, type: Int): List<String> {
    val raw = if (type == 1) CategoryManager.getIncomeCategories(context) else CategoryManager.getExpenseCategories(context)
    return raw.orEmpty()
        .mapNotNull { it?.trim() }
        .filter { it.isNotEmpty() && it != "自定义" && !SampleFilter.isExcludedChannelCategory(it) }
        .distinct()
        .ifEmpty { listOf("其他") }
}
