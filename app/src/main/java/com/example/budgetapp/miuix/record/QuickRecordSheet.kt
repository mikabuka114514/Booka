package com.example.budgetapp.miuix.record

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.example.budgetapp.miuix.MiuixSelectableChip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.documentfile.provider.DocumentFile
import com.example.budgetapp.aa.AaQuickRecordHelper
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.BigItem
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixBlurActive
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixReimburseActionDialog
import com.example.budgetapp.miuix.MiuixRevokeReimburseDialog
import com.example.budgetapp.miuix.MiuixSymbolIcon
import com.example.budgetapp.miuix.MiuixToastHelper
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.TextField
import com.example.budgetapp.miuix.WindowBottomSheet
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.sheet.CouiSheetButton
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.miuix.bookaVerticalScroll
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.CouiInputDialogHost
import com.example.budgetapp.design.CouiSingleChoiceDialogHost
import com.example.budgetapp.validation.OpenItemValidationPolicy
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.example.budgetapp.miuix.miuixLayerBackdrop
import com.example.budgetapp.miuix.rememberMiuixBackdrop
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.ui.PhotoActionActivity
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.BookkeepingToastHelper
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.LocationHelper
import com.example.budgetapp.util.MotionPolicy
import com.example.budgetapp.util.PayerLabelMemory
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.Scaffold
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.GlassIconButton
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.example.budgetapp.design.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 「记一笔」类型切换时中部区域形态：支出/收入为分类网格，负债/借出为对象输入行。 */
private sealed interface QuickTypeZone {
    data class Categories(val isIncome: Boolean) : QuickTypeZone
    data class Target(val isDebt: Boolean) : QuickTypeZone
}

private val QuickZoneEasing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
private const val QUICK_ZONE_ANIM_MS = 280
private const val QUICK_ZONE_EXIT_MS = 130

private fun quickChipEnter(animMs: Int): EnterTransition =
    fadeIn(tween(animMs, easing = QuickZoneEasing)) +
        scaleIn(tween(animMs, easing = QuickZoneEasing), initialScale = 0.92f)

private fun quickChipExit(exitMs: Int): ExitTransition =
    fadeOut(tween(exitMs)) + scaleOut(tween(exitMs), targetScale = 0.92f)

/**
 * 「记一笔」页内全屏面板（Like 记账风格的 Miuix 实现）：
 * 顶部分段类型（居中胶囊）→ 粉彩圆底线性图标分类网格 / 二级分类 → 备注 + 金额卡片 →
 * 图标化快捷属性胶囊 → 带 + − × ÷ 的计算器键盘（再记/删除 / 保存）。
 * 支持新建账单与编辑已有账单（editTxId > 0）。
 */
@Composable
internal fun QuickRecordSheet(
    show: Boolean,
    viewModel: FinanceViewModel,
    sessionKey: Int,
    initialDate: LocalDate = LocalDate.now(),
    editTxId: Int = -1,
    onDismiss: () -> Unit,
    fullscreen: Boolean = false,
    anchorBounds: Rect? = null
) {
    val isEditMode = editTxId > 0
    val sheetTitle = if (isEditMode) "编辑账单" else "记一笔"
    val hostView = LocalView.current
    val context = LocalContext.current
    val isDark = MiuixTheme.isDark
    val colors = MiuixTheme.colorScheme
    var searchActive by remember(sessionKey) { mutableStateOf(false) }
    var searchQuery by remember(sessionKey) { mutableStateOf("") }

    if (fullscreen) {
        val reduceMotion = remember(context) { MotionPolicy.isReducedMotion(context) }
        val transition = updateTransition(targetState = show, label = "quickRecordFullscreen")
        val progressState = transition.animateFloat(
            transitionSpec = {
                if (reduceMotion) snap() else tween(durationMillis = 280, easing = QuickZoneEasing)
            },
            label = "quickRecordFullscreenProgress"
        ) { if (it) 1f else 0f }
        // 退场动画完整播完后再卸载，避免关闭时闪切；动画过程只驱动绘制层，不触发整页重组
        var renderFullscreen by remember { mutableStateOf(show) }
        LaunchedEffect(show) { if (show) renderFullscreen = true }
        LaunchedEffect(Unit) {
            snapshotFlow { transition.currentState to transition.isRunning }.collect { (state, running) ->
                if (!state && !running) renderFullscreen = false
            }
        }
        if (!show && !renderFullscreen) return
        BackHandler(enabled = show) { onDismiss() }
        var panelOrigin by remember { mutableStateOf(Offset.Zero) }
        val bounds = anchorBounds
        val background = if (isDark) Color.Black else colors.background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2f)
                .onGloballyPositioned { panelOrigin = it.positionInWindow() }
                // 全屏面板本身不响应空白处点击，但要拦住穿透到下层底栏/悬浮按钮的触摸
                .pointerInput(Unit) { detectTapGestures { } }
                .graphicsLayer {
                    val p = progressState.value.coerceIn(0f, 1f)
                    val b = bounds
                    if (b != null && b.width > 0f && b.height > 0f) {
                        // 收起末段让面板随透明度淡出：缓动尾声 p 接近 0 时会停在 + 按钮大小的白色圆片，
                        // 这里保证形状缩回按钮时已经淡掉，不遮挡下方真正的玻璃 + 按钮
                        alpha = (p / 0.08f).coerceIn(0f, 1f)
                        if (p < 0.999f) {
                            // 从 + 按钮的位置和圆角顺势展开成整屏，背景铺到状态栏与手势条后面
                            val localLeft = b.left - panelOrigin.x
                            val localTop = b.top - panelOrigin.y
                            val left = localLeft * (1f - p)
                            val top = localTop * (1f - p)
                            val right = (localLeft + b.width) + (size.width - (localLeft + b.width)) * p
                            val bottom = (localTop + b.height) + (size.height - (localTop + b.height)) * p
                            val radius = 28.dp.toPx() * (1f - p)
                            clip = true
                            shape = QuickRecordRevealShape(Rect(left, top, right, bottom), radius)
                        } else {
                            clip = false
                        }
                    } else {
                        clip = false
                        alpha = p
                    }
                }
                .background(background)
        ) {
            val blurActive = LocalMiuixBlurActive.current
            val quickBackdrop = rememberMiuixBackdrop(backgroundColor = background)
            val topBarStroke = rememberOs4EdgeStroke(GlassTopAppBarDefaults.buttonStroke())
            CompositionLocalProvider(
                LocalMiuixBackdrop provides quickBackdrop,
                LocalMiuixInRootScaffold provides true
            ) {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = progressState.value
                            alpha = ((p - 0.05f) / 0.55f).coerceIn(0f, 1f)
                        },
                    containerColor = background,
                    topBar = {
                        GlassTopAppBar(
                            title = sheetTitle,
                            backdrop = quickBackdrop,
                            progressiveBlur = blurActive && quickBackdrop != null,
                            stroke = topBarStroke,
                            navigationIcon = {
                                MiuixTopBarCircleButton(
                                    symbol = MiuixIcons.Symbol.Close1,
                                    contentDescription = "关闭",
                                    onClick = {
                                        HapticUtils.tap(hostView)
                                        onDismiss()
                                    },
                                    modifier = Modifier.padding(start = MiuixTopBarActionEdgePadding)
                                )
                            },
                            actions = {
                                Box(modifier = Modifier.padding(end = MiuixTopBarActionEdgePadding)) {
                                    QuickSheetHeaderButton(
                                        symbol = MiuixIcons.Symbol.Search,
                                        label = if (searchActive) "关闭分类搜索" else "搜索分类",
                                        tint = if (searchActive) colors.primary else colors.onSurface
                                    ) {
                                        HapticUtils.tap(hostView)
                                        if (searchActive) {
                                            searchActive = false
                                            searchQuery = ""
                                        } else {
                                            searchActive = true
                                        }
                                    }
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    CompositionLocalProvider(LocalMiuixBackdrop provides null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .miuixLayerBackdrop(quickBackdrop)
                                .padding(
                                    top = innerPadding.calculateTopPadding(),
                                    bottom = innerPadding.calculateBottomPadding(),
                                    start = 12.dp,
                                    end = 12.dp
                                )
                        ) {
                            key(sessionKey) {
                                QuickRecordSheetBody(
                                    viewModel = viewModel,
                                    initialDate = initialDate,
                                    editTxId = editTxId,
                                    searchActive = searchActive,
                                    searchQuery = searchQuery,
                                    onSearchQueryChange = { searchQuery = it },
                                    onDismiss = onDismiss,
                                    applyNavigationBarsPadding = false,
                                    expandVertically = true
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    WindowBottomSheet(
        show = show,
        title = sheetTitle,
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
            enabled = show
        ),
        trailingButton = CouiSheetButton(
            onClick = {
                HapticUtils.tap(hostView)
                if (searchActive) {
                    searchActive = false
                    searchQuery = ""
                } else {
                    searchActive = true
                }
            },
            icon = {
                CouiIcon(
                    imageVector = if (searchActive) CouiIcons.Outlined.Close else CouiIcons.Outlined.Search,
                    contentDescription = if (searchActive) "关闭分类搜索" else "搜索分类"
                )
            },
            enabled = show
        ),
        startAction = {
            QuickSheetHeaderButton(
                symbol = MiuixIcons.Symbol.Close1,
                label = "关闭",
                tint = colors.onSurface
            ) {
                HapticUtils.tap(hostView)
                onDismiss()
            }
        },
        endAction = {
            QuickSheetHeaderButton(
                symbol = MiuixIcons.Symbol.Search,
                label = if (searchActive) "关闭分类搜索" else "搜索分类",
                tint = if (searchActive) colors.primary else colors.onSurface
            ) {
                HapticUtils.tap(hostView)
                if (searchActive) {
                    searchActive = false
                    searchQuery = ""
                } else {
                    searchActive = true
                }
            }
        },
        onDismissRequest = onDismiss
    ) {
        key(sessionKey) {
            QuickRecordSheetBody(
                viewModel = viewModel,
                initialDate = initialDate,
                editTxId = editTxId,
                searchActive = searchActive,
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                onDismiss = onDismiss
            )
        }
    }
}

/** 全屏展开动画的裁切轮廓：从 + 按钮的圆角矩形平滑放大到整个屏幕。 */
private data class QuickRecordRevealShape(
    private val rect: Rect,
    private val radiusPx: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline = Outline.Rounded(
        RoundRect(rect.left, rect.top, rect.right, rect.bottom, radiusPx, radiusPx)
    )
}

@Composable
private fun QuickSheetHeaderButton(
    symbol: VariableSymbol,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    // 使用官方 GlassIconButton：在 GlassBottomSheet 标题栏内自动继承抽屉玻璃材质与 44dp 尺寸，
    // 在页内全屏面板里回退为实色玻璃药丸；按压高亮/描边/阴影均由 Miuix 组件负责。
    GlassIconButton(onClick = onClick) {
        MiuixSymbolIcon(
            symbol = symbol,
            contentDescription = label,
            modifier = Modifier.size(24.dp),
            tint = tint
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickRecordSheetBody(
    viewModel: FinanceViewModel,
    initialDate: LocalDate,
    editTxId: Int = -1,
    searchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    applyNavigationBarsPadding: Boolean = true,
    expandVertically: Boolean = false
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val uiPrefs = remember { context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE) }
    val assistantConfig = remember { AssistantConfig(context) }

    val isEditMode = editTxId > 0
    val existingTx = if (isEditMode) {
        val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
        remember(editTxId, allTransactions) { allTransactions.firstOrNull { it.id == editTxId } }
    } else null
    val allAssetsOrNull by viewModel.allAssets.observeAsState()
    val allAssets = allAssetsOrNull.orEmpty()
    val allLedgersOrNull by viewModel.allLedgers.observeAsState()
    val allLedgers = allLedgersOrNull.orEmpty()

    val isAssetEnabled = remember { assistantConfig.isAssetsEnabled }
    val isBudgetFeatureEnabled = remember { prefs.getBoolean("is_budget_enabled", false) }
    val isCurrencyEnabled = remember { prefs.getBoolean("enable_currency", false) }
    val isPhotoBackupEnabled = remember { prefs.getBoolean("enable_photo_backup", false) }
    val isSubCategoryEnabled = remember { CategoryManager.isSubCategoryEnabled(context) }
    val isMultiLedgerEnabled = remember { LedgerManager.isMultiLedgerEnabled(context) }
    val rememberPayerEnabled = remember { PayerLabelMemory.isEnabled(context) }
    val isDark = MiuixTheme.isDark
    val colors = MiuixTheme.colorScheme
    val reduceMotion = remember(context) { MotionPolicy.isReducedMotion(context) }
    val zoneAnimMs = if (reduceMotion) 0 else QUICK_ZONE_ANIM_MS
    val zoneExitMs = if (reduceMotion) 0 else QUICK_ZONE_EXIT_MS

    val selectableLedgers = remember(allLedgers, isEditMode) {
        if (isEditMode) allLedgers.filter { it.isNormalMode } else allLedgers.filter { !it.isArchived }
    }
    val selectableAssets = remember(allAssets) {
        buildList {
            add(AssetAccount("不关联资产", 0.0, 0).apply { id = 0 })
            allAssets.filter { it.type == 0 || it.type == 1 || it.type == 2 }.forEach { add(it) }
        }
    }
    val expenseCategories = remember { CategoryManager.getExpenseCategoriesForCurrentLedger(context) }
    val incomeCategories = remember { CategoryManager.getIncomeCategoriesForCurrentLedger(context) }

    // Form states（会话内保持；sessionKey 变化时整体重置）
    var typeTabIndex by remember { mutableIntStateOf(0) } // 0=支出, 1=收入, 2=负债, 3=借出
    var amountText by remember { mutableStateOf("") }
    var discountOriginalAmount by remember { mutableStateOf(0.0) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    // 支出/收入各自记住自己的主分类与二级分类：切换类型时两套状态互不干扰，
    // 退场动画中的旧面板也继续读自己那一套，不会再出现「收入图标 + 支出子分类」的错位闪烁
    var expenseCategory by remember { mutableStateOf(expenseCategories.firstOrNull() ?: "餐饮") }
    var incomeCategory by remember { mutableStateOf(incomeCategories.firstOrNull() ?: "工资") }
    var expenseSubCategory by remember { mutableStateOf("") }
    var incomeSubCategory by remember { mutableStateOf("") }
    val selectedCategory = if (typeTabIndex == 1) incomeCategory else expenseCategory
    val selectedSubCategory = if (typeTabIndex == 1) incomeSubCategory else expenseSubCategory
    var customCategoryText by remember { mutableStateOf("") }
    var targetObjectText by remember { mutableStateOf("") }
    var remarkText by remember { mutableStateOf("") }
    var locationText by remember { mutableStateOf("") }
    var payerLabelText by remember { mutableStateOf("") }
    var photoPath by remember { mutableStateOf("") }
    var excludeFromBudget by remember { mutableStateOf(false) }
    var excludeFromStats by remember { mutableStateOf(false) }
    var markPendingReimburse by remember { mutableStateOf(false) }
    var amortizeEnabled by remember { mutableStateOf(false) }
    var amortizeMonthsText by remember { mutableStateOf("12") }
    var syncToBigItem by remember { mutableStateOf(false) }
    var selectedTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var recentTags by remember { mutableStateOf(TagManager.getRecentTagsForCurrentLedger(context)) }
    var currencySymbol by remember {
        mutableStateOf(prefs.getString("default_currency_symbol", "¥") ?: "¥")
    }
    var selectedAssetIndex by remember { mutableIntStateOf(0) }
    var assetMemoryInitialized by remember { mutableStateOf(false) }
    var selectedLedgerId by remember { mutableLongStateOf(LedgerManager.DEFAULT_LEDGER_ID) }
    var ledgerInitialized by remember { mutableStateOf(false) }
    var timestampMillis by remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, initialDate.year)
            set(Calendar.MONTH, initialDate.monthValue - 1)
            set(Calendar.DAY_OF_MONTH, initialDate.dayOfMonth)
        }
        mutableLongStateOf(cal.timeInMillis)
    }

    // Dialog states
    var showRemarkDialog by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showPayerDialog by remember { mutableStateOf(false) }
    var showReimburseDialog by remember { mutableStateOf(false) }
    var showRevokeReimburseDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }
    var showCustomCategoryDialog by remember { mutableStateOf(false) }
    var showAssetDialog by remember { mutableStateOf(false) }
    var showLedgerDialog by remember { mutableStateOf(false) }
    var showAmortizeDialog by remember { mutableStateOf(false) }
    var showPhotoActionDialog by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showAddSubCategoryDialog by remember { mutableStateOf(false) }
    var newSubCategoryText by remember { mutableStateOf("") }
    var subCategoryRevision by remember { mutableIntStateOf(0) }
    var initializedFromExisting by remember { mutableStateOf(false) }
    var assetSyncedFromExisting by remember { mutableStateOf(false) }
    var payerPrefilled by remember { mutableStateOf(false) }

    val selectedLedgerEntity = remember(selectableLedgers, selectedLedgerId) {
        selectableLedgers.firstOrNull { it.id == selectedLedgerId }
    }
    val isAaLedgerSelected = !isEditMode && isMultiLedgerEnabled && (selectedLedgerEntity?.isAaMode == true)

    // 每个支出/收入分类各自记住上次使用的账户，下次选中该分类时自动带出
    fun resolveAssetIndex(type: Int, category: String): Int {
        if (!isAssetEnabled || selectableAssets.size <= 1) return 0
        if (isQuickAssetMemoryEnabled(uiPrefs)) {
            val rememberedId = readRememberedAssetId(uiPrefs, type, category)
            if (rememberedId >= 0) {
                // 0 表示用户上次明确选了「不关联资产」，应原样恢复
                if (rememberedId == 0) return 0
                val rememberedIndex = selectableAssets.indexOfFirst { it.id == rememberedId }
                if (rememberedIndex > 0) return rememberedIndex
            }
        }
        val defaultIndex = selectableAssets.indexOfFirst { it.id == assistantConfig.defaultAssetId }
        return if (defaultIndex > 0) defaultIndex else 0
    }

    fun applyAssetForCategory(type: Int, category: String) {
        if (!isAssetEnabled || isAaLedgerSelected || type > 1) return
        // 关闭记忆后不跟随分类切换重置账户，保留用户当前手动选择的账户
        if (!isQuickAssetMemoryEnabled(uiPrefs)) return
        selectedAssetIndex = resolveAssetIndex(type, category)
    }

    fun selectCategory(category: String) {
        if (selectedCategory == category) return
        if (typeTabIndex == 1) {
            incomeCategory = category
            incomeSubCategory = ""
        } else {
            expenseCategory = category
            expenseSubCategory = ""
        }
        applyAssetForCategory(typeTabIndex, category)
    }

    fun updateSubCategory(isIncome: Boolean, value: String) {
        if (isIncome) incomeSubCategory = value else expenseSubCategory = value
    }

    LaunchedEffect(isAaLedgerSelected) {
        if (isAaLedgerSelected && typeTabIndex != 0) {
            typeTabIndex = 0
            if (!expenseCategories.contains(expenseCategory)) {
                expenseCategory = expenseCategories.firstOrNull() ?: "餐饮"
                expenseSubCategory = ""
            }
        }
    }

    // 默认账本
    LaunchedEffect(allLedgers, isEditMode) {
        if (!isEditMode && !ledgerInitialized && allLedgers.isNotEmpty()) {
            selectedLedgerId = LedgerManager.resolveInAppDefaultTargetLedgerId(context, allLedgers)
            ledgerInitialized = true
        }
    }
    // 新建账单时按所选账本预填上次付款人/角色
    LaunchedEffect(allLedgers, isEditMode, selectedLedgerId, ledgerInitialized) {
        if (isEditMode || !rememberPayerEnabled || payerPrefilled || !ledgerInitialized) return@LaunchedEffect
        payerPrefilled = true
        val saved = PayerLabelMemory.getLastPayer(context, selectedLedgerId)
        if (saved.isNotEmpty() && payerLabelText.isBlank()) {
            payerLabelText = saved
        }
    }
    // 首次资产列表就绪时，按当前分类带出上次使用的账户（无记忆时回退到默认资产）
    LaunchedEffect(selectableAssets, isEditMode) {
        if (isEditMode || assetMemoryInitialized || selectableAssets.size <= 1) return@LaunchedEffect
        selectedAssetIndex = resolveAssetIndex(typeTabIndex, selectedCategory)
        assetMemoryInitialized = true
    }
    // 编辑模式：等交易与资产/账本首次快照都就绪后一次性回填，避免首帧先画默认「支出/餐饮」再跳变到真实分类与芯片。
    LaunchedEffect(existingTx, selectableAssets, allAssetsOrNull, allLedgersOrNull) {
        val tx = existingTx ?: return@LaunchedEffect
        if (!assetSyncedFromExisting && selectableAssets.size > 1) {
            if (tx.assetId != 0) {
                val idx = selectableAssets.indexOfFirst { it.id == tx.assetId }
                if (idx >= 0) selectedAssetIndex = idx
            }
            assetSyncedFromExisting = true
        }
        if (initializedFromExisting) return@LaunchedEffect
        if (allAssetsOrNull == null || allLedgersOrNull == null) return@LaunchedEffect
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
        selectedTags = TagManager.parseTags(tx.tags)
        if (!tx.currencySymbol.isNullOrEmpty()) {
            currencySymbol = tx.currencySymbol
        }
        val listForType = if (typeTabIndex == 1) incomeCategories else expenseCategories
        val txCat = tx.category ?: ""
        if (typeTabIndex == 0 || typeTabIndex == 1) {
            val resolvedCat = when {
                listForType.contains(txCat) -> txCat
                txCat.isNotEmpty() -> {
                    customCategoryText = txCat
                    "自定义"
                }
                else -> listForType.firstOrNull() ?: if (typeTabIndex == 1) "工资" else "餐饮"
            }
            if (typeTabIndex == 1) {
                incomeCategory = resolvedCat
                incomeSubCategory = tx.subCategory ?: ""
            } else {
                expenseCategory = resolvedCat
                expenseSubCategory = tx.subCategory ?: ""
            }
        }
        if (tx.ledgerId > 0L) {
            selectedLedgerId = tx.ledgerId
            ledgerInitialized = true
        }
    }

    fun subCategoriesFor(category: String): List<String> =
        if (isSubCategoryEnabled && category.isNotEmpty() && category != "自定义") {
            CategoryManager.getSubCategoriesForCurrentLedger(context, category)
        } else {
            emptyList()
        }

    val inlineSubCategories = remember(isSubCategoryEnabled, selectedCategory, subCategoryRevision) {
        subCategoriesFor(selectedCategory)
    }
    val density = LocalDensity.current

    val dividerColor = if (MiuixTheme.isCoui) {
        colors.dividerLine.copy(alpha = 0.28f)
    } else {
        colors.dividerLine.copy(alpha = 0.55f)
    }
    val chipBg = colors.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f)
    val amountColor by animateColorAsState(
        targetValue = when (typeTabIndex) {
            0 -> FinanceColors.expenseGreen
            1 -> FinanceColors.incomeRed
            else -> colors.onSurface
        },
        animationSpec = tween(zoneAnimMs, easing = QuickZoneEasing),
        label = "quickRecordAmountColor"
    )

    fun appendDigit(digit: String) {
        amountText = QuickAmountExpression.appendDigit(amountText, digit)
    }

    fun appendDot() {
        amountText = QuickAmountExpression.appendDot(amountText)
    }

    fun appendOperator(op: Char) {
        amountText = QuickAmountExpression.appendOperator(amountText, op)
    }

    fun resetForNext() {
        amountText = ""
        discountOriginalAmount = 0.0
        remarkText = ""
        locationText = ""
        selectedTags = emptyList()
        photoPath = ""
        excludeFromBudget = false
        excludeFromStats = false
        markPendingReimburse = false
        amortizeEnabled = false
        amortizeMonthsText = "12"
        syncToBigItem = false
    }

    fun performSave(keepOpen: Boolean) {
        OpenItemValidationPolicy.validateConvertibleFromTransaction(existingTx, -1)?.let { message ->
            MiuixToastHelper.showShort(context, message)
            HapticUtils.reject(hostView)
            return
        }
        val evaluatedAmount = QuickAmountExpression.evaluate(amountText)
        val amount = evaluatedAmount ?: 0.0
        val txType = when (typeTabIndex) {
            1 -> 1
            2 -> 3
            3 -> 4
            else -> 0
        }
        val liveTargetLedger = selectableLedgers.firstOrNull { it.id == selectedLedgerId }
        val isAaTargetLedger = !isEditMode && isMultiLedgerEnabled && liveTargetLedger?.isAaMode == true
        val draftError = OpenItemValidationPolicy.validateDraftForSave(
            txType,
            evaluatedAmount,
            selectedCategory,
            customCategoryText.trim(),
            targetObjectText.trim(),
            isAaTargetLedger
        )
        if (draftError != null) {
            MiuixToastHelper.showShort(context, draftError)
            HapticUtils.reject(hostView)
            return
        }
        val finalCategory = when (txType) {
            3 -> "借入"
            4 -> "借出"
            else -> if (selectedCategory == "自定义") customCategoryText.trim() else selectedCategory
        }
        val finalTarget = if (txType == 3 || txType == 4) targetObjectText.trim() else ""

        val assetId = if (isAssetEnabled && selectedAssetIndex in selectableAssets.indices) {
            selectableAssets[selectedAssetIndex].id
        } else 0
        // 新建时记住「该分类 + 该账户」的组合，下次选中同一分类时自动带出（0 = 明确不关联）
        if (!isEditMode && isQuickAssetMemoryEnabled(uiPrefs) && isAssetEnabled &&
            (txType == 0 || txType == 1) && !isAaLedgerSelected
        ) {
            writeRememberedAssetId(uiPrefs, txType, finalCategory, assetId)
        }

        // AA 账本快捷入账分流：默认自己买单 + 全员均摊，不写入个人 transactions 与资产余额
        if (isAaTargetLedger && liveTargetLedger != null) {
            val appCtx = context.applicationContext
            val aaLedgerId = liveTargetLedger.id
            val aaSub = selectedSubCategory
            val aaRemark = remarkText.trim()
            HapticUtils.confirm(hostView)
            AppDatabase.databaseWriteExecutor.execute {
                val res = try {
                    AaQuickRecordHelper.insertQuickAaExpenseSync(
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
                    null
                }
                Handler(Looper.getMainLooper()).post {
                    if (res != null) {
                        val tip = String.format(
                            Locale.CHINA,
                            "[AA·%s] 已记入 %.2f（%s买单·%d人均摊）",
                            res.ledgerName, amount, res.payerName, res.memberCount
                        )
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(appCtx, tip)
                        if (keepOpen) resetForNext() else onDismiss()
                    } else {
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(appCtx, "记入 AA 账本失败，请稍后重试")
                    }
                }
            }
            return
        }

        val noteText = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(timestampMillis))
        val newTx = Transaction(
            timestampMillis,
            txType,
            finalCategory,
            amount,
            noteText,
            remarkText.trim()
        ).apply {
            this.assetId = assetId
            this.currencySymbol = currencySymbol
            this.subCategory = if (txType == 0 || txType == 1) selectedSubCategory else ""
            this.targetObject = finalTarget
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
            val mergedTags = TagManager.mergeTagsWithRemark(selectedTags, remarkText)
            this.tags = TagManager.encodeTags(mergedTags)
            TagManager.recordUsedTags(context, mergedTags)
            this.location = locationText.trim()
            this.payerLabel = payerLabelText.trim()
            this.photoPath = photoPath
            this.ledgerId = if (isMultiLedgerEnabled && selectedLedgerId > 0L) {
                selectedLedgerId
            } else if (existingTx != null && existingTx.ledgerId > 0L) {
                existingTx.ledgerId
            } else {
                LedgerManager.resolveInAppDefaultTargetLedgerId(context, allLedgers)
            }
            if (existingTx != null) {
                this.id = existingTx.id
                this.isSettled = existingTx.isSettled
                this.recurringRuleId = existingTx.recurringRuleId
                this.scheduledExecuteTime = existingTx.scheduledExecuteTime
            }
        }

        HapticUtils.confirm(hostView)
        if (existingTx != null) {
            viewModel.updateTransactionWithAssetSync(existingTx, newTx) { ok ->
                if (ok == true) {
                    MiuixToastHelper.showShort(context, "已更新账单")
                }
                onDismiss()
            }
            return
        }
        if (rememberPayerEnabled) {
            PayerLabelMemory.remember(context.applicationContext, newTx.ledgerId, newTx.payerLabel)
        }
        val optionalBigItem = if (txType == 0 && !isAaLedgerSelected && syncToBigItem) {
            val itemName = remarkText.trim()
                .ifEmpty { selectedSubCategory.ifBlank { finalCategory } }
            BigItem(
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
        BookkeepingToastHelper.show(
            context, "手动记账", newTx.type, newTx.amount, newTx.category, newTx.subCategory, newTx.remark
        )
        if (keepOpen) resetForNext() else onDismiss()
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
                            if (uri.isNotEmpty()) photoPath = uri
                        }
                    }
                }
            )
        }
        context.startActivity(intent)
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
        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "已移除照片备注")
    }

// 计算器实时结果：表达式里出现运算符且能算出结果时，在金额上方显示 "= 结果"
    val hasOperator = amountText.any { QuickAmountExpression.isOperator(it) }
    val resultPreview = if (hasOperator) {
        QuickAmountExpression.evaluate(amountText)?.let { QuickAmountExpression.formatPreview(it) }
    } else null

    // 编辑模式首帧等待真实账单与资产/账本回填完成再挂载内容，避免切换动画与 FlowRow/居中容器跳动。
    if (isEditMode && !initializedFromExisting) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expandVertically) Modifier.fillMaxHeight() else Modifier.height(360.dp))
        )
        return
    }

    // 底部加系统导航栏（小白条）避让，避免键盘被手势条挡住；页内玻璃弹窗本身已避让安全区，无需重复叠加
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (expandVertically) Modifier.fillMaxHeight() else Modifier)
            .then(if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
    ) {
        // 1) 居中分段类型切换
        QuickTypeTabs(
            selectedIndex = typeTabIndex,
            onSelected = { idx ->
                if (idx != typeTabIndex) {
                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                    typeTabIndex = idx
                    // 支出/收入各有自己的选中分类：切走不丢，也不去改另一套状态，退场中的旧面板不会错位
                    if (idx <= 1) {
                        applyAssetForCategory(idx, if (idx == 1) incomeCategory else expenseCategory)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
        )
        if (isAaLedgerSelected) {
            Text(
                "AA 账本快捷记账：默认自己买单 · 全员均摊，仅记录支出且不直接变动个人资产余额",
                color = FinanceColors.warning,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (searchActive) {
            TextField(
                value = searchQuery,
                onValueChange = { onSearchQueryChange(it.replace("\n", "")) },
                label = "搜索分类",
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(4.dp))

        // 2) 分类区域（粉彩圆底 + 线性图标；支持网格 / 两行横滑 / 一行横滑切换）
        var categoryLayoutMode by remember {
            mutableStateOf(uiPrefs.getInt("quick_record_category_layout", 0).coerceIn(0, 2))
        }
        val categoryScroll = rememberScrollState()
        // 切换标签页后分类列表回到顶部，避免沿用上一个类型滚动到一半的位置（底部弹窗模式共用该滚动状态）
        LaunchedEffect(typeTabIndex) {
            if (!expandVertically && categoryScroll.value != 0) categoryScroll.scrollTo(0)
        }
        // 底部弹窗模式保持原策略：仅网格布局纵向滚动，两行/一行横滑不叠纵向滚动（issue #13）。
        // 全屏模式改为「固定视口 AnimatedContent」：分类网格在视口内自建滚动并垂直居中，
        // 负债/借出对象行贴近视口底部（紧挨备注卡片），不再把空白切成上下两块。
        val categoryVerticalScrollable = expandVertically || categoryLayoutMode == 0
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = expandVertically)
                .then(
                    if (expandVertically) {
                        Modifier
                    } else {
                        Modifier
                            .animateContentSize(
                                animationSpec = tween(zoneAnimMs, easing = QuickZoneEasing)
                            )
                            .then(
                                if (categoryVerticalScrollable) {
                                    Modifier.heightIn(max = 290.dp).bookaVerticalScroll(categoryScroll)
                                } else {
                                    Modifier.clipToBounds()
                                }
                            )
                    }
                )
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Top
        ) {
            val zone = when (typeTabIndex) {
                0 -> QuickTypeZone.Categories(isIncome = false)
                1 -> QuickTypeZone.Categories(isIncome = true)
                2 -> QuickTypeZone.Target(isDebt = true)
                else -> QuickTypeZone.Target(isDebt = false)
            }
            // 类型切换统一走「先淡出、再淡入」的 fade through：两层面板不再同时半透明叠在一起，
            // 消掉图标重影与「对象条压在残影分类上」；同形区域切换（支出↔收入、负债↔借出）
            // 再加一点与底部分段方向一致的横向轻扫。
            val zoneTransitionSpec: AnimatedContentTransitionScope<QuickTypeZone>.() -> ContentTransform = {
                val initial = initialState
                val target = targetState
                val sameShape = (initial is QuickTypeZone.Categories) ==
                    (target is QuickTypeZone.Categories)
                val dir = when {
                    !sameShape -> 0f
                    target is QuickTypeZone.Categories -> if (target.isIncome) 1f else -1f
                    target is QuickTypeZone.Target -> if (target.isDebt) -1f else 1f
                    else -> 0f
                }
                val fadeOutMs = if (zoneAnimMs > 0) minOf(90, zoneAnimMs / 2) else 0
                val fadeInMs = (zoneAnimMs - fadeOutMs).coerceAtLeast(0)
                val exit = fadeOut(tween(fadeOutMs, easing = QuickZoneEasing)) +
                    scaleOut(tween(fadeOutMs, easing = QuickZoneEasing), targetScale = 0.97f) +
                    slideOutHorizontally(tween(fadeOutMs, easing = QuickZoneEasing)) {
                        -(it * 0.05f * dir).toInt()
                    }
                val enter = fadeIn(
                    tween(fadeInMs, delayMillis = fadeOutMs, easing = QuickZoneEasing)
                ) + scaleIn(
                    tween(fadeInMs, delayMillis = fadeOutMs, easing = QuickZoneEasing),
                    initialScale = 0.97f
                ) + slideInHorizontally(
                    tween(fadeInMs, delayMillis = fadeOutMs, easing = QuickZoneEasing)
                ) {
                    (it * 0.05f * dir).toInt()
                }
                (enter togetherWith exit).using(SizeTransform(clip = false) { _, _ -> snap() })
            }
            AnimatedContent(
                targetState = zone,
                modifier = if (expandVertically) Modifier.fillMaxSize() else Modifier,
                contentAlignment = Alignment.Center,
                transitionSpec = zoneTransitionSpec,
                label = "quickRecordTypeZone"
            ) { zoneState ->
                if (zoneState is QuickTypeZone.Categories) {
                    val isIncomePane = zoneState.isIncome
                    val paneCategory = if (isIncomePane) incomeCategory else expenseCategory
                    val paneSubCategory = if (isIncomePane) incomeSubCategory else expenseSubCategory
                    val currentCategories = if (isIncomePane) incomeCategories else expenseCategories
                    val displayCategories = remember(currentCategories, searchActive, searchQuery) {
                        val q = searchQuery.trim()
                        if (searchActive && q.isNotEmpty()) {
                            currentCategories.filter { it.contains(q, ignoreCase = true) }
                        } else {
                            currentCategories
                        }
                    }
                    val paneSubCategories = remember(isSubCategoryEnabled, paneCategory, subCategoryRevision) {
                        subCategoriesFor(paneCategory)
                    }
                    val paneModifier = if (expandVertically) {
                        Modifier.fillMaxSize().bookaVerticalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxWidth()
                    }
                    Column(
                        modifier = paneModifier,
                        verticalArrangement = if (expandVertically) Arrangement.Center else Arrangement.Top
                    ) {
                    Column(Modifier.fillMaxWidth()) {
                if (!searchActive && displayCategories.isNotEmpty()) {
                    val modeLabel = when (categoryLayoutMode) {
                        1 -> "两行横滑"
                        2 -> "一行横滑"
                        else -> "网格"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val layoutChipShape = RoundedCornerShape(999.dp)
                        Text(
                            text = "布局：$modeLabel",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(layoutChipShape)
                                .background(colors.primary.copy(alpha = 0.14f))
                                .border(
                                    width = 0.75.dp,
                                    color = colors.primary.copy(alpha = 0.40f),
                                    shape = layoutChipShape
                                )
                                .clickable {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                    val next = (categoryLayoutMode + 1) % 3
                                    categoryLayoutMode = next
                                    uiPrefs.edit().putInt("quick_record_category_layout", next).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
                if (displayCategories.isEmpty()) {
                    Text(
                        text = "没有找到与「${searchQuery.trim()}」相关的分类",
                        color = colors.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)
                    )
                } else AnimatedContent(
                    targetState = categoryLayoutMode,
                    transitionSpec = {
                        fadeIn(tween(160)) togetherWith fadeOut(tween(110))
                    },
                    label = "categoryLayoutTransition"
                ) { mode ->
                    when (mode) {
                        1 -> {
                            val columns = remember(displayCategories) { displayCategories.chunked(2) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                columns.forEach { colCats ->
                                    Column(
                                        modifier = Modifier.width(76.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        colCats.forEach { cat ->
                                            val catIndex = currentCategories.indexOf(cat).coerceAtLeast(0)
                                            QuickCategoryCell(
                                                name = cat,
                                                index = catIndex,
                                                selected = paneCategory == cat,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                HapticUtils.tap(hostView)
                                                selectCategory(cat)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        2 -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                displayCategories.forEach { cat ->
                                    val catIndex = currentCategories.indexOf(cat).coerceAtLeast(0)
                                    QuickCategoryCell(
                                        name = cat,
                                        index = catIndex,
                                        selected = paneCategory == cat,
                                        modifier = Modifier.width(74.dp)
                                    ) {
                                        HapticUtils.tap(hostView)
                                        selectCategory(cat)
                                    }
                                }
                            }
                        }
                        else -> {
                            val rows = remember(displayCategories) { displayCategories.chunked(4) }
                            // 网格模式与外层的竖向滚动共用同一个滚动容器：
                            // 内层再套 LazyColumn 会和外层 verticalScroll 争抢同一手势，
                            // 上下拖拽时分类列表会来回跳动。
                            Column(modifier = Modifier.fillMaxWidth()) {
                                rows.forEach { rowCats ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        rowCats.forEach { cat ->
                                            val catIndex = currentCategories.indexOf(cat).coerceAtLeast(0)
                                            QuickCategoryCell(
                                                name = cat,
                                                index = catIndex,
                                                selected = paneCategory == cat,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                HapticUtils.tap(hostView)
                                                selectCategory(cat)
                                            }
                                        }
                                        repeat(4 - rowCats.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (paneCategory == "自定义" && !searchActive) {
                    QuickValueRow(
                        label = "自定义分类",
                        value = customCategoryText,
                        placeholder = "点击输入自定义分类名称",
                        onClick = { showCustomCategoryDialog = true },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                val showInlineSubCategories = isSubCategoryEnabled &&
                    paneCategory.isNotEmpty() && paneCategory != "自定义"
                if (showInlineSubCategories) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        thickness = 0.5.dp,
                        color = dividerColor
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        paneSubCategories.forEach { sub ->
                            val isSelected = sub == paneSubCategory
                            MiuixSelectableChip(
                                text = sub,
                                selected = isSelected,
                                onClick = {
                                    HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                    updateSubCategory(isIncomePane, if (isSelected) "" else sub)
                                },
                                selectedContainerColor = colors.primary.copy(alpha = 0.14f),
                                unselectedContainerColor = colors.surfaceContainer,
                                selectedContentColor = colors.primary,
                                unselectedContentColor = colors.onSurface,
                                selectedFontWeight = FontWeight.SemiBold,
                                unselectedFontWeight = FontWeight.Normal,
                                textStyle = TextStyle(fontSize = 12.sp),
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        // 自定义新增二级分类：写入当前分类并直接选中
                        MiuixSelectableChip(
                            text = "自定义",
                            selected = false,
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                newSubCategoryText = ""
                                showAddSubCategoryDialog = true
                            },
                            unselectedContainerColor = colors.surfaceContainer,
                            unselectedContentColor = colors.primary,
                            unselectedFontWeight = FontWeight.Medium,
                            textStyle = TextStyle(fontSize = 12.sp),
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            borderColor = colors.primary.copy(alpha = 0.45f),
                            borderWidth = 0.75.dp,
                            leadingIcon = {
                                MiuixSymbolIcon(
                                    symbol = MiuixIcons.Symbol.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = colors.primary
                                )
                            }
                        )
                    }
                }
                    }
                    }
                } else {
                    val targetZone = zoneState as QuickTypeZone.Target
                    // 全屏模式：对象行贴在分类区视口底部（紧挨备注卡片），剩余空白集中到上方，
                    // 不再让一行输入浮在页面正中把空白切成上下两块
                    Column(
                        modifier = if (expandVertically) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                        verticalArrangement = if (expandVertically) Arrangement.Bottom else Arrangement.Top
                    ) {
                        QuickValueRow(
                            label = if (targetZone.isDebt) "负债对象" else "借出对象",
                            value = targetObjectText,
                            placeholder = if (targetZone.isDebt) "点击输入负债对象（必填）" else "点击输入借出对象（必填）",
                            onClick = { showTargetDialog = true },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // 3) 备注 + 金额卡片（表达式有运算符时金额上方实时显示计算结果）
        QuickRemarkAmountCard(
            remark = remarkText,
            amountDisplay = (if (isCurrencyEnabled) currencySymbol else "") + amountText.ifEmpty { "0.00" },
            amountResultPreview = resultPreview,
            amountColor = if (amountText.isNotEmpty()) amountColor else colors.onSurfaceVariantSummary.copy(alpha = 0.45f),
            onRemarkClick = {
                HapticUtils.tap(hostView)
                showRemarkDialog = true
            },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )

        // 4) 快捷属性胶囊（图标 + 文字，自动换行）
        val dateLabel = remember(timestampMillis) {
            val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
            val now = Calendar.getInstance()
            if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) && cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) "今天"
            else SimpleDateFormat("M月d日", Locale.CHINA).format(Date(timestampMillis))
        }
        // 全屏模式下底部属性胶囊保持历史最大高度：支出（两行）↔ 负债/借出（一行）切换时
        // 备注卡片与键盘不再跟着上下窜动，切换动画只剩分类区原地淡入淡出
        var chipsReservedHeight by remember { mutableStateOf(0.dp) }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .clipToBounds()
                .then(
                    if (expandVertically) {
                        Modifier
                            .heightIn(min = chipsReservedHeight)
                            .onSizeChanged { size ->
                                val h = with(density) { size.height.toDp() }
                                if (h > chipsReservedHeight) chipsReservedHeight = h
                            }
                    } else {
                        Modifier
                    }
                )
                .animateContentSize(
                    animationSpec = tween(zoneAnimMs, easing = QuickZoneEasing)
                ),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            QuickChip(text = dateLabel, iconRes = QuickRecordVisuals.CalendarDays, active = false) {
                HapticUtils.tap(hostView, HapticUtils.Scope.CALENDAR)
                val act = findActivityContext(context)
                val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
                MiuixDatePickerHelperProxy.showDatePicker(
                    act, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)
                ) { y, m, d ->
                    val c2 = Calendar.getInstance().apply { timeInMillis = timestampMillis }
                    c2.set(Calendar.YEAR, y); c2.set(Calendar.MONTH, m - 1); c2.set(Calendar.DAY_OF_MONTH, d)
                    timestampMillis = c2.timeInMillis
                    MiuixDatePickerHelperProxy.showTimePicker(
                        act, c2.get(Calendar.HOUR_OF_DAY), c2.get(Calendar.MINUTE)
                    ) { hh, mm ->
                        val c3 = Calendar.getInstance().apply { timeInMillis = timestampMillis }
                        c3.set(Calendar.HOUR_OF_DAY, hh); c3.set(Calendar.MINUTE, mm); c3.set(Calendar.SECOND, 0)
                        timestampMillis = c3.timeInMillis
                    }
                }
            }
            QuickChip(
                text = if (selectedTags.isEmpty()) "标签" else "标签 ${selectedTags.size}",
                iconRes = QuickRecordVisuals.Tags,
                active = selectedTags.isNotEmpty()
            ) {
                HapticUtils.tap(hostView)
                recentTags = TagManager.getRecentTagsForCurrentLedger(context)
                showTagDialog = true
            }
            if (isMultiLedgerEnabled && selectableLedgers.isNotEmpty()) {
                QuickChip(
                    text = selectedLedgerEntity?.name?.let { "账本·$it" } ?: "账本",
                    iconRes = QuickRecordVisuals.BookOpen,
                    active = false
                ) {
                    HapticUtils.tap(hostView)
                    showLedgerDialog = true
                }
            }
            if (isAssetEnabled && !isAaLedgerSelected && selectableAssets.size > 1) {
                QuickChip(
                    text = if (selectedAssetIndex in selectableAssets.indices) selectableAssets[selectedAssetIndex].name else "无账户",
                    iconRes = QuickRecordVisuals.Wallet,
                    active = selectedAssetIndex > 0
                ) {
                    HapticUtils.tap(hostView)
                    showAssetDialog = true
                }
            }
            QuickChip(
                text = if (locationText.isBlank()) "位置" else locationText.trim().take(4),
                iconRes = QuickRecordVisuals.MapPin,
                active = locationText.isNotBlank()
            ) {
                HapticUtils.tap(hostView)
                showLocationDialog = true
            }
            QuickChip(
                text = if (payerLabelText.isBlank()) "付款人" else payerLabelText.trim().take(4),
                iconRes = QuickRecordVisuals.Tags,
                active = payerLabelText.isNotBlank()
            ) {
                HapticUtils.tap(hostView)
                showPayerDialog = true
            }
            AnimatedVisibility(
                visible = (typeTabIndex == 0 || typeTabIndex == 1) && !isAaLedgerSelected,
                enter = quickChipEnter(zoneAnimMs),
                exit = quickChipExit(zoneExitMs)
            ) {
                val discountActive = discountOriginalAmount > 0.0
                QuickChip(
                    text = if (discountActive) "优惠·已设" else "优惠",
                    iconRes = QuickRecordVisuals.Coins,
                    active = discountActive
                ) {
                    HapticUtils.tap(hostView)
                    showDiscountDialog = true
                }
            }
            AnimatedVisibility(
                visible = typeTabIndex == 0 && !isAaLedgerSelected,
                enter = quickChipEnter(zoneAnimMs),
                exit = quickChipExit(zoneExitMs)
            ) {
                QuickChip(text = "待报销", iconRes = QuickRecordVisuals.Receipt, active = markPendingReimburse) {
                    HapticUtils.toggle(hostView, !markPendingReimburse)
                    markPendingReimburse = !markPendingReimburse
                }
            }
            AnimatedVisibility(
                visible = typeTabIndex == 0 && !isAaLedgerSelected,
                enter = quickChipEnter(zoneAnimMs),
                exit = quickChipExit(zoneExitMs)
            ) {
                QuickChip(
                    text = if (amortizeEnabled) "摊销·${amortizeMonthsText.trim().ifEmpty { "12" }}月" else "摊销",
                    iconRes = QuickRecordVisuals.Hourglass,
                    active = amortizeEnabled
                ) {
                    HapticUtils.tap(hostView)
                    showAmortizeDialog = true
                }
            }
            AnimatedVisibility(
                visible = typeTabIndex == 0 && isBudgetFeatureEnabled,
                enter = quickChipEnter(zoneAnimMs),
                exit = quickChipExit(zoneExitMs)
            ) {
                QuickChip(text = "不计预算", iconRes = QuickRecordVisuals.EyeOff, active = excludeFromBudget) {
                    HapticUtils.toggle(hostView, !excludeFromBudget)
                    excludeFromBudget = !excludeFromBudget
                }
            }
            AnimatedVisibility(
                visible = typeTabIndex == 0 || typeTabIndex == 1,
                enter = quickChipEnter(zoneAnimMs),
                exit = quickChipExit(zoneExitMs)
            ) {
                QuickChip(text = "不计统计", iconRes = QuickRecordVisuals.EyeOff, active = excludeFromStats) {
                    HapticUtils.toggle(hostView, !excludeFromStats)
                    excludeFromStats = !excludeFromStats
                }
            }
            if (isPhotoBackupEnabled && !isAaLedgerSelected) {
                QuickChip(
                    text = if (photoPath.isEmpty()) "照片" else "已加照片",
                    iconRes = QuickRecordVisuals.Image,
                    active = photoPath.isNotEmpty()
                ) {
                    HapticUtils.tap(hostView)
                    showPhotoActionDialog = true
                }
            }
            AnimatedVisibility(
                visible = !isEditMode && typeTabIndex == 0 && !isAaLedgerSelected,
                enter = quickChipEnter(zoneAnimMs),
                exit = quickChipExit(zoneExitMs)
            ) {
                QuickChip(text = "大件", iconRes = QuickRecordVisuals.PackageBox, active = syncToBigItem) {
                    HapticUtils.toggle(hostView, !syncToBigItem)
                    syncToBigItem = !syncToBigItem
                }
            }
            if (isEditMode && existingTx != null && existingTx.type == 0) {
                if (existingTx.remainingReimbursableAmount > 0.004) {
                    QuickChip(
                        text = "报销抵扣",
                        iconRes = QuickRecordVisuals.Receipt,
                        active = existingTx.hasReimbursement()
                    ) {
                        HapticUtils.tap(hostView)
                        showReimburseDialog = true
                    }
                }
                if (existingTx.hasReimbursement()) {
                    QuickChip(
                        text = "撤销抵扣",
                        iconRes = QuickRecordVisuals.Receipt,
                        active = false
                    ) {
                        HapticUtils.tap(hostView)
                        showRevokeReimburseDialog = true
                    }
                }
            }
            if (isCurrencyEnabled) {
                QuickChip(
                    text = currencySymbol,
                    iconRes = QuickRecordVisuals.Coins,
                    active = false
                ) {
                    HapticUtils.tap(hostView)
                    showCurrencyDialog = true
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 5) 计算器键盘（1 2 3 ⌫ / 4 5 6 +− / 7 8 9 ×÷ / . 0 再记 保存）
        QuickNumberPad(
            onDigit = { d ->
                HapticUtils.tick(hostView, HapticUtils.Scope.KEYBOARD)
                appendDigit(d)
            },
            onDot = {
                HapticUtils.tick(hostView, HapticUtils.Scope.KEYBOARD)
                appendDot()
            },
            onOperator = { op ->
                HapticUtils.tick(hostView, HapticUtils.Scope.KEYBOARD)
                appendOperator(op)
            },
            onBackspace = {
                HapticUtils.tap(hostView, HapticUtils.Scope.KEYBOARD)
                amountText = QuickAmountExpression.backspace(amountText)
            },
            onClear = {
                HapticUtils.tap(hostView, HapticUtils.Scope.KEYBOARD)
                amountText = ""
            },
            onAgain = {
                if (isEditMode) {
                    HapticUtils.tap(hostView)
                    showDeleteConfirm = true
                } else {
                    performSave(keepOpen = true)
                }
            },
            onDone = { performSave(keepOpen = false) },
            secondaryLabel = if (isEditMode) "删除" else "再记",
            secondaryTextColor = if (isEditMode) colors.error else colors.onSurface
        )
        Spacer(Modifier.height(8.dp))
    }

    // ===== 弹窗们（常驻挂载以保留 COUI 退场动画） =====
    if (MiuixTheme.isCoui) {
        val remarkDraft = rememberTextFieldState()
        LaunchedEffect(showRemarkDialog) {
            if (showRemarkDialog) {
                remarkDraft.edit {
                    replace(0, length, remarkText)
                    selection = TextRange(remarkText.length)
                }
            }
        }
        CouiInputDialogHost(
            visible = showRemarkDialog,
            state = remarkDraft,
            title = "备注",
            placeholder = "添加备注（可选，支持 #标签）",
            confirmText = "确定",
            cancelText = "取消",
            onConfirm = {
                remarkText = remarkDraft.text.toString().replace("\n", "")
                showRemarkDialog = false
            },
            onDismissRequest = { showRemarkDialog = false }
        )
    } else {
        WindowDialog(
            show = showRemarkDialog,
            title = "备注",
            onDismissRequest = { showRemarkDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = remarkText,
                    onValueChange = { remarkText = it.replace("\n", "") },
                    label = "添加备注（可选，支持 #标签）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(text = "取消", onClick = { showRemarkDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { showRemarkDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    var draftLocation by remember { mutableStateOf(locationText) }
    var isLocating by remember { mutableStateOf(false) }
    var locationError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(showLocationDialog) {
        if (showLocationDialog) {
            draftLocation = locationText
            isLocating = false
            locationError = null
        }
    }
    val runLocate = {
        isLocating = true
        locationError = null
        LocationHelper.fetchCurrentAddress(context) { address, error ->
            isLocating = false
            if (!address.isNullOrBlank()) {
                draftLocation = address
            } else {
                locationError = error ?: "定位失败"
            }
        }
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            runLocate()
        } else {
            locationError = "未授予定位权限，可手动输入"
        }
    }
    val locationBodyContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = draftLocation,
                onValueChange = {
                    draftLocation = it
                    locationError = null
                },
                label = "地址 / 门店位置",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = if (isLocating) "定位中..." else "自动定位当前地址",
                enabled = !isLocating,
                onClick = {
                    if (LocationHelper.hasLocationPermission(context)) {
                        runLocate()
                    } else {
                        locationPermissionLauncher.launch(LocationHelper.REQUIRED_PERMISSIONS)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (!locationError.isNullOrBlank()) {
                Text(
                    text = locationError.orEmpty(),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.error
                )
            }
        }
    }
    val onClearOrCancelLocation = {
        if (locationText.isNotBlank()) locationText = ""
        showLocationDialog = false
    }
    val onConfirmLocation = {
        locationText = draftLocation.trim()
        showLocationDialog = false
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showLocationDialog,
            title = "位置",
            message = "可自动定位当前地址，也可手动修改（可选）",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = if (locationText.isNotBlank()) "清除" else "取消",
                        onClick = onClearOrCancelLocation,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "确定",
                        onClick = onConfirmLocation,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { showLocationDialog = false }
        ) {
            locationBodyContent()
        }
    } else {
        WindowDialog(
            show = showLocationDialog,
            title = "位置",
            summary = "可自动定位当前地址，也可手动修改（可选）",
            onDismissRequest = { showLocationDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                locationBodyContent()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = if (locationText.isNotBlank()) "清除" else "取消",
                        onClick = onClearOrCancelLocation,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onConfirmLocation,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    var newTagInput by remember { mutableStateOf("") }
    LaunchedEffect(showTagDialog) {
        if (showTagDialog) newTagInput = ""
    }
    val tagBodyContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (recentTags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recentTags.forEach { tag ->
                        val selected = selectedTags.contains(tag)
                        MiuixSelectableChip(
                            text = "#$tag",
                            selected = selected,
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                                if (selected) {
                                    selectedTags = selectedTags - tag
                                } else if (selectedTags.size >= 5) {
                                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "单笔最多添加 5 个标签")
                                } else {
                                    selectedTags = selectedTags + tag
                                }
                            },
                            selectedContainerColor = colors.primary,
                            unselectedContainerColor = chipBg,
                            selectedContentColor = colors.onPrimary,
                            unselectedContentColor = colors.onSurface,
                            selectedFontWeight = FontWeight.SemiBold,
                            unselectedFontWeight = FontWeight.Normal,
                            textStyle = TextStyle(fontSize = 13.sp),
                            cornerRadius = 999.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            } else {
                Text("暂无历史标签，可在下方新建", color = colors.onSurfaceVariantSummary, fontSize = 13.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextField(
                    value = newTagInput,
                    onValueChange = { newTagInput = it.replace("\n", "") },
                    label = "新建标签（无需输入 #）",
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "添加",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val norm = TagManager.normalizeTag(newTagInput)
                        if (norm.isEmpty()) {
                            com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "请输入标签名称")
                            return@TextButton
                        }
                        if (selectedTags.size >= 5 && !selectedTags.contains(norm)) {
                            com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "单笔最多添加 5 个标签")
                            return@TextButton
                        }
                        if (!selectedTags.contains(norm)) selectedTags = selectedTags + norm
                        TagManager.recordUsedTags(context, listOf(norm))
                        recentTags = TagManager.getRecentTagsForCurrentLedger(context)
                        newTagInput = ""
                    }
                )
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showTagDialog,
            title = "标签",
            message = "选择或新建标签（单笔最多 5 个）",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "完成",
                        onClick = { showTagDialog = false },
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { showTagDialog = false }
        ) {
            tagBodyContent()
        }
    } else {
        WindowDialog(
            show = showTagDialog,
            title = "标签",
            summary = "选择或新建标签（单笔最多 5 个）",
            onDismissRequest = { showTagDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tagBodyContent()
                TextButton(
                    text = "完成",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { showTagDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (MiuixTheme.isCoui) {
        val targetDraft = rememberTextFieldState()
        LaunchedEffect(showTargetDialog) {
            if (showTargetDialog) {
                val init = targetObjectText
                targetDraft.edit {
                    replace(0, length, init)
                    selection = TextRange(init.length)
                }
            }
        }
        CouiInputDialogHost(
            visible = showTargetDialog,
            state = targetDraft,
            title = if (typeTabIndex == 2) "负债对象" else "借出对象",
            placeholder = "对象名称（必填）",
            confirmText = "确定",
            cancelText = "取消",
            onConfirm = {
                targetObjectText = targetDraft.text.toString().replace("\n", "")
                showTargetDialog = false
            },
            onDismissRequest = { showTargetDialog = false }
        )

        val customCatDraft = rememberTextFieldState()
        LaunchedEffect(showCustomCategoryDialog) {
            if (showCustomCategoryDialog) {
                val init = customCategoryText
                customCatDraft.edit {
                    replace(0, length, init)
                    selection = TextRange(init.length)
                }
            }
        }
        CouiInputDialogHost(
            visible = showCustomCategoryDialog,
            state = customCatDraft,
            title = "自定义分类",
            placeholder = "分类名称",
            confirmText = "确定",
            cancelText = "取消",
            onConfirm = {
                customCategoryText = customCatDraft.text.toString().replace("\n", "")
                showCustomCategoryDialog = false
            },
            onDismissRequest = { showCustomCategoryDialog = false }
        )

        val parentCategoryForSub = selectedCategory
        val subCatDraft = rememberTextFieldState()
        LaunchedEffect(showAddSubCategoryDialog) {
            if (showAddSubCategoryDialog) {
                val init = newSubCategoryText
                subCatDraft.edit {
                    replace(0, length, init)
                    selection = TextRange(init.length)
                }
            }
        }
        CouiInputDialogHost(
            visible = showAddSubCategoryDialog,
            state = subCatDraft,
            title = if (parentCategoryForSub.isNotEmpty()) "新增二级分类（$parentCategoryForSub）" else "新增二级分类",
            placeholder = "二级分类名称",
            confirmText = "确定",
            cancelText = "取消",
            onConfirm = {
                val name = subCatDraft.text.toString().replace("\n", "").trim()
                when {
                    name.isEmpty() -> {
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "请输入二级分类名称")
                        return@CouiInputDialogHost
                    }
                    name.length > 16 -> {
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "二级分类名称最多 16 个字")
                        return@CouiInputDialogHost
                    }
                    name.contains(',') || name.contains('，') -> {
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "名称不能包含逗号")
                        return@CouiInputDialogHost
                    }
                    inlineSubCategories.contains(name) -> {
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "已存在同名二级分类")
                        return@CouiInputDialogHost
                    }
                }
                CategoryManager.saveSubCategories(context, parentCategoryForSub, inlineSubCategories + name)
                subCategoryRevision++
                updateSubCategory(typeTabIndex == 1, name)
                newSubCategoryText = ""
                subCatDraft.edit { replace(0, length, "") }
                showAddSubCategoryDialog = false
                HapticUtils.confirm(hostView)
                com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "已添加二级分类「$name」")
            },
            onDismissRequest = { showAddSubCategoryDialog = false }
        )

        CouiSingleChoiceDialogHost(
            visible = showAssetDialog,
            title = "关联资产账户",
            items = selectableAssets.mapIndexed { idx, acc -> CouiSingleChoiceItem(idx, acc.name) },
            selectedValue = selectedAssetIndex,
            onItemSelected = { idx ->
                selectedAssetIndex = idx
                showAssetDialog = false
            },
            onDismissRequest = { showAssetDialog = false }
        )

        CouiSingleChoiceDialogHost(
            visible = showLedgerDialog,
            title = "所属账本",
            items = selectableLedgers.map { CouiSingleChoiceItem(it.id, it.name) },
            selectedValue = selectedLedgerId,
            onItemSelected = { id ->
                selectedLedgerId = id
                showLedgerDialog = false
            },
            onDismissRequest = { showLedgerDialog = false }
        )
    } else {
        WindowDialog(
            show = showTargetDialog,
            title = if (typeTabIndex == 2) "负债对象" else "借出对象",
            onDismissRequest = { showTargetDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = targetObjectText,
                    onValueChange = { targetObjectText = it.replace("\n", "") },
                    label = "对象名称（必填）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(text = "取消", onClick = { showTargetDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { showTargetDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        WindowDialog(
            show = showCustomCategoryDialog,
            title = "自定义分类",
            onDismissRequest = { showCustomCategoryDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = customCategoryText,
                    onValueChange = { customCategoryText = it.replace("\n", "") },
                    label = "分类名称",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(text = "取消", onClick = { showCustomCategoryDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { showCustomCategoryDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val parentCategoryForSub = selectedCategory
        WindowDialog(
            show = showAddSubCategoryDialog,
            title = "新增二级分类",
            summary = if (parentCategoryForSub.isNotEmpty()) "添加到「$parentCategoryForSub」分类下" else null,
            onDismissRequest = { showAddSubCategoryDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = newSubCategoryText,
                    onValueChange = { newSubCategoryText = it.replace("\n", "") },
                    label = "二级分类名称",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(text = "取消", onClick = { showAddSubCategoryDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val name = newSubCategoryText.trim()
                            when {
                                name.isEmpty() -> {
                                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "请输入二级分类名称")
                                    return@TextButton
                                }
                                name.length > 16 -> {
                                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "二级分类名称最多 16 个字")
                                    return@TextButton
                                }
                                name.contains(',') || name.contains('，') -> {
                                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "名称不能包含逗号")
                                    return@TextButton
                                }
                                inlineSubCategories.contains(name) -> {
                                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "已存在同名二级分类")
                                    return@TextButton
                                }
                            }
                            CategoryManager.saveSubCategories(context, parentCategoryForSub, inlineSubCategories + name)
                            subCategoryRevision++
                            updateSubCategory(typeTabIndex == 1, name)
                            newSubCategoryText = ""
                            showAddSubCategoryDialog = false
                            HapticUtils.confirm(hostView)
                            com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "已添加二级分类「$name」")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        WindowDialog(
            show = showAssetDialog,
            title = "关联资产账户",
            onDismissRequest = { showAssetDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).bookaVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectableAssets.forEachIndexed { idx, acc ->
                    TextButton(
                        text = acc.name,
                        colors = if (idx == selectedAssetIndex) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                        onClick = {
                            selectedAssetIndex = idx
                            showAssetDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        WindowDialog(
            show = showLedgerDialog,
            title = "所属账本",
            onDismissRequest = { showLedgerDialog = false }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).bookaVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectableLedgers.forEach { ledger ->
                    TextButton(
                        text = ledger.name,
                        colors = if (ledger.id == selectedLedgerId) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                        onClick = {
                            selectedLedgerId = ledger.id
                            showLedgerDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    val evaluatedForDiscount = QuickAmountExpression.evaluate(amountText) ?: 0.0
    DiscountThreeFieldDialog(
        show = showDiscountDialog,
        initialOriginal = if (discountOriginalAmount > 0.0) discountOriginalAmount else evaluatedForDiscount,
        initialFinal = evaluatedForDiscount,
        accent = amountColor,
        onDismiss = { showDiscountDialog = false },
        onConfirm = { originalAmount, finalAmount ->
            discountOriginalAmount = originalAmount
            amountText = String.format(Locale.US, "%.2f", finalAmount)
            showDiscountDialog = false
        }
    )

    val amortizeBodyContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("3", "6", "12", "24").forEach { mVal ->
                    val selected = amortizeMonthsText.trim() == mVal
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) colors.primary.copy(alpha = 0.16f) else chipBg)
                            .clickable { amortizeMonthsText = mVal }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mVal}个月",
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) colors.primary else colors.onSurface
                        )
                    }
                }
            }
            TextField(
                value = amortizeMonthsText,
                onValueChange = { raw -> amortizeMonthsText = raw.filter { it.isDigit() }.take(3) },
                label = "摊销期数（月，2~120）",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    val onCancelAmortize = {
        amortizeEnabled = false
        showAmortizeDialog = false
    }
    val onConfirmAmortize = {
        val m = amortizeMonthsText.trim().toIntOrNull()
        if (m == null || m < 2 || m > 120) {
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "请输入 2~120 的摊销期数")
        } else {
            amortizeMonthsText = m.toString()
            amortizeEnabled = true
            showAmortizeDialog = false
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showAmortizeDialog,
            title = "按月摊销",
            message = "大额消费均摊到后续各月，统计页切换「摊销视角」生效",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = if (amortizeEnabled) "关闭摊销" else "取消",
                        onClick = onCancelAmortize,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "确定",
                        onClick = onConfirmAmortize,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { showAmortizeDialog = false }
        ) {
            amortizeBodyContent()
        }
    } else {
        WindowDialog(
            show = showAmortizeDialog,
            title = "按月摊销",
            summary = "大额消费均摊到后续各月，统计页切换「摊销视角」生效",
            onDismissRequest = { showAmortizeDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                amortizeBodyContent()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = if (amortizeEnabled) "关闭摊销" else "取消",
                        onClick = onCancelAmortize,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onConfirmAmortize,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (MiuixTheme.isCoui) {
        val errorColor = MiuixTheme.colorScheme.error
        val photoRows = buildList {
            add(
                listOf(
                    CouiDialogAction(
                        text = "拍照",
                        onClick = {
                            showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_CAMERA)
                        },
                        style = CouiButtonStyle.Primary
                    )
                )
            )
            add(
                listOf(
                    CouiDialogAction(
                        text = "从相册选择",
                        onClick = {
                            showPhotoActionDialog = false
                            launchPhotoAction(PhotoActionActivity.ACTION_GALLERY)
                        },
                        style = CouiButtonStyle.Secondary
                    )
                )
            )
            if (photoPath.isNotEmpty()) {
                add(
                    listOf(
                        CouiDialogAction(
                            text = "移除照片",
                            onClick = {
                                showPhotoActionDialog = false
                                removeCurrentPhoto()
                            },
                            style = CouiButtonStyle.Secondary,
                            colors = CouiButtonDefaults.secondaryColors().copy(
                                content = errorColor,
                                disabledContent = errorColor.copy(alpha = 0.38f)
                            )
                        )
                    )
                )
            }
            add(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { showPhotoActionDialog = false },
                        style = CouiButtonStyle.Secondary
                    )
                )
            )
        }
        CouiActionDialogHost(
            visible = showPhotoActionDialog,
            title = "添加照片备注",
            actionRows = photoRows,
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
                if (photoPath.isNotEmpty()) {
                    TextButton(
                        text = "移除照片",
                        colors = ButtonDefaults.textButtonColors(
                            color = colors.errorContainer,
                            textColor = colors.onErrorContainer
                        ),
                        onClick = {
                            showPhotoActionDialog = false
                            removeCurrentPhoto()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                TextButton(
                    text = "取消",
                    onClick = { showPhotoActionDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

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
                                colors = if (sym == currencySymbol) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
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

    var payerDraft by remember { mutableStateOf(payerLabelText) }
    LaunchedEffect(showPayerDialog) {
        if (showPayerDialog) payerDraft = payerLabelText
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showPayerDialog,
            title = "付款人 / 角色",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "清空",
                        onClick = {
                            payerLabelText = ""
                            showPayerDialog = false
                        },
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "确定",
                        onClick = {
                            payerLabelText = payerDraft.trim()
                            showPayerDialog = false
                        },
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { showPayerDialog = false }
        ) {
            TextField(
                value = payerDraft,
                onValueChange = { payerDraft = it },
                label = "例如：我 / 家人 / 公司",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        WindowDialog(
            show = showPayerDialog,
            title = "付款人 / 角色",
            onDismissRequest = { showPayerDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = payerDraft,
                    onValueChange = { payerDraft = it },
                    label = "例如：我 / 家人 / 公司",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "清空",
                        onClick = {
                            payerLabelText = ""
                            showPayerDialog = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            payerLabelText = payerDraft.trim()
                            showPayerDialog = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (isEditMode) {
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
                        if (result.success) onDismiss()
                    }
                }
            },
            onConfirm = { txId, deltaAmount, targetAssetId, reimburseTime ->
                viewModel.applyReimbursement(txId, deltaAmount, targetAssetId, reimburseTime) { ok ->
                    if (ok) {
                        MiuixToastHelper.showShort(context, "已抵扣 ${String.format(Locale.CHINA, "%.2f", deltaAmount)}")
                        onDismiss()
                    } else {
                        MiuixToastHelper.showShort(context, "抵扣失败，请检查金额")
                    }
                }
                showReimburseDialog = false
            }
        )

        MiuixRevokeReimburseDialog(
            tx = if (showRevokeReimburseDialog) existingTx else null,
            showCurrency = isCurrencyEnabled,
            defaultSymbol = currencySymbol,
            onDismiss = { showRevokeReimburseDialog = false },
            onConfirm = { txId, revertToPending ->
                viewModel.revokeReimbursement(txId, revertToPending) { ok ->
                    if (ok) {
                        MiuixToastHelper.showShort(context, "已撤销抵扣并回滚资产余额")
                        onDismiss()
                    }
                }
                showRevokeReimburseDialog = false
            }
        )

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
                            onDismiss()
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
                            color = colors.errorContainer,
                            textColor = colors.onErrorContainer
                        ),
                        onClick = {
                            val tx = existingTx ?: return@TextButton
                            viewModel.deleteTransaction(tx) { ok ->
                                showDeleteConfirm = false
                                if (ok == true) {
                                    MiuixToastHelper.showShort(context, "已删除")
                                    onDismiss()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTypeTabs(
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember { listOf("支出", "收入", "负债", "借出") }
    // 弹窗本体已经是玻璃容器：这里再采样宿主 backdrop 会形成嵌套离屏录制，
    // 分类列表上滑后再切标签页会让顶栏玻璃残留异常模糊且无法恢复（issue #13）。
    CompositionLocalProvider(LocalMiuixBackdrop provides null) {
        com.example.budgetapp.miuix.MiuixSlidingTabRow(
            tabs = tabs,
            selectedTabIndex = selectedIndex,
            onTabSelected = onSelected,
            modifier = modifier
        )
    }
}

@Composable
private fun QuickCategoryCell(
    name: String,
    index: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    val isDark = MiuixTheme.isDark
    val visual = remember(name, index) { QuickRecordVisuals.visualFor(name, index) }
    val couiPress = if (isCoui) rememberCouiPressMotion() else null
    val source = if (isCoui) remember { androidx.compose.foundation.interaction.MutableInteractionSource() } else null
    Column(
        modifier = modifier
            .then(
                if (couiPress != null && source != null) {
                    Modifier
                        .graphicsLayer {
                            val s = couiPress.scale.value
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .couiButtonFeedback(isDark, source, true, list = false)
                        .couiPressMotion(couiPress, enabled = true, cancelOnConsumedMove = true)
                        .clickable(interactionSource = source, indication = null) { onClick() }
                } else {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onClick() }
                }
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier
                            .background(colors.primary, CircleShape)
                            .padding(2.dp)
                    } else Modifier
                )
                .background(visual.background, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(visual.iconRes),
                contentDescription = null,
                tint = QuickRecordVisuals.Ink,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = name,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun QuickRemarkAmountCard(
    remark: String,
    amountDisplay: String,
    amountResultPreview: String?,
    amountColor: Color,
    onRemarkClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MiuixTheme.colorScheme
    val amountFontSize = when {
        amountDisplay.length <= 8 -> 28.sp
        amountDisplay.length <= 11 -> 23.sp
        amountDisplay.length <= 15 -> 19.sp
        else -> 16.sp
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onRemarkClick() }
            ) {
                Text(text = "备注", fontSize = 11.5.sp, color = colors.onSurfaceVariantSummary)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = remark.ifEmpty { "添加备注" },
                    fontSize = 14.5.sp,
                    fontWeight = if (remark.isEmpty()) FontWeight.Normal else FontWeight.Medium,
                    color = if (remark.isEmpty()) colors.onSurfaceVariantSummary.copy(alpha = 0.55f) else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .width(1.dp)
                    .height(36.dp)
                    .background(colors.dividerLine.copy(alpha = 0.55f))
            )
            Column(
                modifier = Modifier.weight(1.25f),
                horizontalAlignment = Alignment.End
            ) {
                // 实时计算结果（类似 Like 记账：金额上方一行小字 "= 结果"）
                if (amountResultPreview != null) {
                    Text(
                        text = "= $amountResultPreview",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(1.dp))
                }
                Text(
                    text = amountDisplay,
                    fontSize = amountFontSize,
                    fontWeight = FontWeight.Bold,
                    color = amountColor,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun QuickChip(
    text: String,
    @DrawableRes iconRes: Int,
    active: Boolean,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    val isDark = MiuixTheme.isDark
    MiuixSelectableChip(
        text = text,
        selected = active,
        onClick = onClick,
        selectedContainerColor = colors.primary.copy(alpha = if (isCoui) 0.14f else 0.18f),
        unselectedContainerColor = if (isCoui) {
            colors.onSurface.copy(alpha = if (isDark) 0.10f else 0.055f)
        } else colors.surfaceContainer,
        selectedContentColor = colors.primary,
        unselectedContentColor = colors.onSurface,
        selectedFontWeight = FontWeight.SemiBold,
        unselectedFontWeight = FontWeight.Medium,
        textStyle = TextStyle(fontSize = 12.sp),
        cornerRadius = 999.dp,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.5.dp),
        borderColor = when {
            isCoui && active -> colors.primary.copy(alpha = 0.28f)
            isCoui -> null
            active -> colors.primary.copy(alpha = 0.60f)
            else -> colors.outline.copy(alpha = 0.65f)
        },
        borderWidth = when {
            isCoui && active -> 0.5.dp
            isCoui -> 0.dp
            else -> 0.85.dp
        },
        leadingIcon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (active) colors.primary else colors.onSurfaceVariantSummary,
                modifier = Modifier.size(14.dp)
            )
        }
    )
}

@Composable
private fun QuickValueRow(
    label: String,
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.onSurface.copy(alpha = 0.05f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(label, color = colors.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = value.ifEmpty { placeholder },
            color = if (value.isNotEmpty()) colors.onSurface else colors.onSurfaceVariantSummary.copy(alpha = 0.55f),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickNumberPad(
    onDigit: (String) -> Unit,
    onDot: () -> Unit,
    onOperator: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onAgain: () -> Unit,
    onDone: () -> Unit,
    secondaryLabel: String = "再记",
    secondaryTextColor: Color? = null
) {
    val colors = MiuixTheme.colorScheme
    val keyBg = colors.surface
    val keyBorder = if (MiuixTheme.isCoui) Color.Transparent else colors.outline.copy(alpha = 0.32f)
    val gap = 8.dp
    val rowHeight = 54.dp
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(rowHeight),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            QuickPadKey("1", Modifier.weight(1f), keyBg, keyBorder) { onDigit("1") }
            QuickPadKey("2", Modifier.weight(1f), keyBg, keyBorder) { onDigit("2") }
            QuickPadKey("3", Modifier.weight(1f), keyBg, keyBorder) { onDigit("3") }
            QuickPadBackspaceKey(Modifier.weight(1f), keyBg, keyBorder, onBackspace, onClear)
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(rowHeight),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            QuickPadKey("4", Modifier.weight(1f), keyBg, keyBorder) { onDigit("4") }
            QuickPadKey("5", Modifier.weight(1f), keyBg, keyBorder) { onDigit("5") }
            QuickPadKey("6", Modifier.weight(1f), keyBg, keyBorder) { onDigit("6") }
            QuickPadOperatorKey(
                topLeft = QuickAmountExpression.PLUS,
                bottomRight = QuickAmountExpression.MINUS,
                modifier = Modifier.weight(1f),
                keyBg = keyBg,
                keyBorder = keyBorder,
                description = "加号、减号",
                onOperator = onOperator
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(rowHeight),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            QuickPadKey("7", Modifier.weight(1f), keyBg, keyBorder) { onDigit("7") }
            QuickPadKey("8", Modifier.weight(1f), keyBg, keyBorder) { onDigit("8") }
            QuickPadKey("9", Modifier.weight(1f), keyBg, keyBorder) { onDigit("9") }
            QuickPadOperatorKey(
                topLeft = QuickAmountExpression.TIMES,
                bottomRight = QuickAmountExpression.DIVIDE,
                modifier = Modifier.weight(1f),
                keyBg = keyBg,
                keyBorder = keyBorder,
                description = "乘号、除号",
                onOperator = onOperator
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(rowHeight),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            // 「再记」（编辑模式下为「删除」）使用频率低于小数点，放到最左的次要位置
            QuickPadKey(
                text = secondaryLabel,
                modifier = Modifier.weight(0.95f),
                keyBg = keyBg,
                keyBorder = keyBorder,
                small = true,
                textColor = secondaryTextColor
            ) { onAgain() }
            QuickPadKey("0", Modifier.weight(1f), keyBg, keyBorder) { onDigit("0") }
            QuickPadKey(".", Modifier.weight(1f), keyBg, keyBorder) { onDot() }
            QuickPadSaveKey("保存", Modifier.weight(1.55f), colors.primary) { onDone() }
        }
    }
}

@Composable
private fun QuickPadKey(
    text: String,
    modifier: Modifier = Modifier,
    keyBg: Color,
    keyBorder: Color,
    small: Boolean = false,
    textColor: Color? = null,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    val isDark = MiuixTheme.isDark
    val shape = if (isCoui) com.itos.coui.shape.CouiCapsuleShape else RoundedCornerShape(16.dp)
    val couiPress = if (isCoui) com.itos.coui.motion.rememberCouiPressMotion() else null
    val source = if (isCoui) remember { androidx.compose.foundation.interaction.MutableInteractionSource() } else null
    Box(
        modifier = modifier
            .fillMaxHeight()
            .then(
                if (couiPress != null) {
                    Modifier.graphicsLayer {
                        val s = couiPress.scale.value
                        scaleX = s
                        scaleY = s
                    }
                } else Modifier
            )
            .clip(shape)
            .background(keyBg)
            .then(if (keyBorder != Color.Transparent) Modifier.border(0.5.dp, keyBorder, shape) else Modifier)
            .then(
                if (couiPress != null && source != null) {
                    Modifier
                        .couiButtonFeedback(isDark, source, true, list = false)
                        .couiPressMotion(couiPress, enabled = true)
                        .clickable(interactionSource = source, indication = null) { onClick() }
                } else {
                    Modifier.clickable { onClick() }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor ?: colors.onSurface,
            fontSize = if (small) 16.sp else 23.sp,
            fontWeight = if (small) FontWeight.Medium else FontWeight.SemiBold
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QuickPadBackspaceKey(
    modifier: Modifier = Modifier,
    keyBg: Color,
    keyBorder: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    val isDark = MiuixTheme.isDark
    val shape = if (isCoui) com.itos.coui.shape.CouiCapsuleShape else RoundedCornerShape(16.dp)
    val couiPress = if (isCoui) com.itos.coui.motion.rememberCouiPressMotion() else null
    val source = if (isCoui) remember { androidx.compose.foundation.interaction.MutableInteractionSource() } else null
    Box(
        modifier = modifier
            .fillMaxHeight()
            .then(
                if (couiPress != null) {
                    Modifier.graphicsLayer {
                        val s = couiPress.scale.value
                        scaleX = s
                        scaleY = s
                    }
                } else Modifier
            )
            .clip(shape)
            .background(keyBg)
            .then(if (keyBorder != Color.Transparent) Modifier.border(0.5.dp, keyBorder, shape) else Modifier)
            .then(
                if (couiPress != null && source != null) {
                    Modifier
                        .couiButtonFeedback(isDark, source, true, list = false)
                        .couiPressMotion(couiPress, enabled = true)
                        .combinedClickable(
                            interactionSource = source,
                            indication = null,
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                } else {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                }
            )
            .semantics { contentDescription = "退格，长按清空" },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(QuickRecordVisuals.Backspace),
            contentDescription = null,
            tint = colors.onSurface,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun QuickPadOperatorKey(
    topLeft: Char,
    bottomRight: Char,
    modifier: Modifier = Modifier,
    keyBg: Color,
    keyBorder: Color,
    description: String,
    onOperator: (Char) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    val slashColor = colors.dividerLine
    val shape = if (isCoui) com.itos.coui.shape.CouiCapsuleShape else RoundedCornerShape(16.dp)
    val couiPress = if (isCoui) com.itos.coui.motion.rememberCouiPressMotion() else null
    Box(
        modifier = modifier
            .fillMaxHeight()
            .then(
                if (couiPress != null) {
                    Modifier.graphicsLayer {
                        val s = couiPress.scale.value
                        scaleX = s
                        scaleY = s
                    }
                } else Modifier
            )
            .clip(shape)
            .background(keyBg)
            .then(if (keyBorder != Color.Transparent) Modifier.border(0.5.dp, keyBorder, shape) else Modifier)
            .then(if (couiPress != null) Modifier.couiPressMotion(couiPress, enabled = true) else Modifier)
            .drawBehind {
                drawLine(
                    color = slashColor,
                    start = Offset(size.width * 0.30f, size.height * 0.78f),
                    end = Offset(size.width * 0.70f, size.height * 0.22f),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            .pointerInput(topLeft, bottomRight) {
                detectTapGestures { offset ->
                    val hitTopLeft = size.width > 0 && size.height > 0 &&
                        (offset.x / size.width + offset.y / size.height) < 1f
                    onOperator(if (hitTopLeft) topLeft else bottomRight)
                }
            }
            .semantics { contentDescription = description }
    ) {
        Text(
            text = topLeft.toString(),
            color = colors.onSurfaceVariantSummary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 11.dp, top = 5.dp)
        )
        Text(
            text = bottomRight.toString(),
            color = colors.onSurfaceVariantSummary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 11.dp, bottom = 5.dp)
        )
    }
}

@Composable
private fun QuickPadSaveKey(
    text: String,
    modifier: Modifier = Modifier,
    background: Color,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val isCoui = MiuixTheme.isCoui
    val isDark = MiuixTheme.isDark
    val shape = if (isCoui) com.itos.coui.shape.CouiCapsuleShape else RoundedCornerShape(16.dp)
    val couiPress = if (isCoui) com.itos.coui.motion.rememberCouiPressMotion() else null
    val source = if (isCoui) remember { androidx.compose.foundation.interaction.MutableInteractionSource() } else null
    Box(
        modifier = modifier
            .fillMaxHeight()
            .then(
                if (couiPress != null) {
                    Modifier.graphicsLayer {
                        val s = couiPress.scale.value
                        scaleX = s
                        scaleY = s
                    }
                } else Modifier
            )
            .clip(shape)
            .background(background)
            .then(
                if (couiPress != null && source != null) {
                    Modifier
                        .couiButtonFeedback(isDark, source, true, list = false)
                        .couiPressMotion(couiPress, enabled = true)
                        .clickable(interactionSource = source, indication = null) { onClick() }
                } else {
                    Modifier.clickable { onClick() }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = colors.onPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun findActivityContext(context: Context): Context {
    var ctx: Context = context
    while (ctx is ContextWrapper && ctx !is Activity) {
        ctx = ctx.baseContext
    }
    return ctx
}

/** 避免与本文件同名的 MiuixDatePickerHelper 导入歧义 */
private object MiuixDatePickerHelperProxy {
    fun showDatePicker(
        context: Context,
        year: Int,
        month: Int,
        day: Int,
        onPicked: (Int, Int, Int) -> Unit
    ) {
        com.example.budgetapp.miuix.MiuixDatePickerHelper.showDatePicker(
            context, year, month, day
        ) { y, m, d -> onPicked(y, m, d) }
    }

    fun showTimePicker(
        context: Context,
        hour: Int,
        minute: Int,
        onPicked: (Int, Int) -> Unit
    ) {
        com.example.budgetapp.miuix.MiuixDatePickerHelper.showTimePicker(
            context, hour, minute
        ) { h, m -> onPicked(h, m) }
    }
}

/** 「分类 → 上次使用的资产账户」记忆键：按收支类型隔离，避免支出/收入同名分类互相串账户。 */
private const val QUICK_ASSET_MEMORY_PREFIX = "quick_record_asset_"
private const val QUICK_ASSET_MEMORY_ENABLED_KEY = "quick_record_category_asset_memory_enabled"

private fun quickAssetMemoryKey(type: Int, category: String): String =
    "$QUICK_ASSET_MEMORY_PREFIX${type}_${category.trim()}"

/** 「按分类记忆关联资产」总开关（设置页可切换，默认开启）。 */
internal fun isQuickAssetMemoryEnabled(prefs: android.content.SharedPreferences): Boolean =
    prefs.getBoolean(QUICK_ASSET_MEMORY_ENABLED_KEY, true)

internal fun setQuickAssetMemoryEnabled(prefs: android.content.SharedPreferences, enabled: Boolean) {
    prefs.edit().putBoolean(QUICK_ASSET_MEMORY_ENABLED_KEY, enabled).apply()
}

/** 一条「分类 → 上次使用账户」记忆，供设置页逐项管理。 */
internal data class QuickAssetMemoryEntry(
    val key: String,
    val type: Int,
    val category: String,
    val assetId: Int
)

/** 列出全部已记住的分类账户记忆，按收支类型与分类名排序。 */
internal fun listQuickAssetMemoryEntries(
    prefs: android.content.SharedPreferences
): List<QuickAssetMemoryEntry> {
    val snapshot = prefs.all
    if (snapshot.isEmpty()) return emptyList()
    val entries = ArrayList<QuickAssetMemoryEntry>()
    for ((key, value) in snapshot) {
        if (key == QUICK_ASSET_MEMORY_ENABLED_KEY) continue
        if (!key.startsWith(QUICK_ASSET_MEMORY_PREFIX)) continue
        val rest = key.removePrefix(QUICK_ASSET_MEMORY_PREFIX)
        val sep = rest.indexOf('_')
        if (sep <= 0) continue
        val type = rest.substring(0, sep).toIntOrNull() ?: continue
        val category = rest.substring(sep + 1)
        val assetId = value as? Int ?: continue
        if (category.isBlank()) continue
        entries.add(QuickAssetMemoryEntry(key, type, category, assetId))
    }
    entries.sortWith(compareBy<QuickAssetMemoryEntry> { it.type }.thenBy { it.category })
    return entries
}

internal fun removeQuickAssetMemoryEntry(prefs: android.content.SharedPreferences, entry: QuickAssetMemoryEntry) {
    prefs.edit().remove(entry.key).apply()
}

private fun readRememberedAssetId(
    prefs: android.content.SharedPreferences,
    type: Int,
    category: String
): Int {
    if (category.isBlank() || category == "自定义") return -1
    val key = quickAssetMemoryKey(type, category)
    return if (prefs.contains(key)) prefs.getInt(key, 0) else -1
}

private fun writeRememberedAssetId(
    prefs: android.content.SharedPreferences,
    type: Int,
    category: String,
    assetId: Int
) {
    if (category.isBlank() || assetId < 0) return
    prefs.edit().putInt(quickAssetMemoryKey(type, category), assetId).apply()
}
