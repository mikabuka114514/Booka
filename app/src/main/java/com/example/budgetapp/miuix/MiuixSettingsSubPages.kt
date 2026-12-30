package com.example.budgetapp.miuix

import java.util.Locale
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Compass
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Fingerprint
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Privacy
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.icon.symbol.SystemUpdate
import top.yukonga.miuix.kmp.icon.symbol.ToggleControlShortcut
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.UsageHelp
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.icon.symbol.Widget
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.example.budgetapp.MyApplication
import com.example.budgetapp.R
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.ui.AiGuideActivity
import com.example.budgetapp.ui.DefaultPageActivity
import com.example.budgetapp.ui.OpenSourceLicenseActivity
import com.example.budgetapp.ui.PrivacyPolicyActivity
import com.example.budgetapp.ui.UserNoticeActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.MonthlyBudget
import com.example.budgetapp.util.RecordEntryGesturePrefs
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.ReleaseHighlightRules
import com.example.budgetapp.util.ReleaseHighlightsManager
import com.example.budgetapp.design.BookaGroupEdge
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.LinearProgressIndicator as BookaLinearProgressIndicator
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Group as CouiGroup
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.example.budgetapp.util.UpdateChecker
import com.example.budgetapp.util.UpdateDownloader
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Card
import com.example.budgetapp.design.CardDefaults
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.IconButton
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.time.YearMonth
import java.util.Calendar

@Composable
private fun MiuixSubPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues, LazyListState) -> Unit
) {
    MiuixAdaptiveScaffold(
        title = title,
        onBack = onBack,
        content = content
    )
}

// =====================================================================
// 1. DefaultPageActivity
// =====================================================================
object MiuixDefaultPageEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixSeamlessPage(activity = activity) { controller ->
                MiuixDefaultPageScreen(onBack = { controller.dismiss() })
            }
        }
    }
}

@Composable
internal fun MiuixDefaultPageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(DefaultPageActivity.PREF_NAME, Context.MODE_PRIVATE) }
    val pageLabels = remember { listOf("记账", "明细", "预算", "资产", "统计") }

    var selectedPage by remember {
        mutableIntStateOf(prefs.getInt(DefaultPageActivity.KEY_DEFAULT_PAGE, DefaultPageActivity.PAGE_RECORD).coerceIn(0, 4))
    }
    val assistantConfig = remember { com.example.budgetapp.util.AssistantConfig(context) }
    var assetsEnabled by remember { mutableStateOf(assistantConfig.isAssetsEnabled) }
    var detailsEnabled by remember { mutableStateOf(assistantConfig.isDetailsEnabled) }
    var showQuickButton by remember {
        mutableStateOf(prefs.getBoolean(DefaultPageActivity.KEY_DETAILS_QUICK_BUTTON, true))
    }
    var longPressAction by remember { mutableStateOf(RecordEntryGesturePrefs.get(context)) }
    MiuixSubPageScaffold(title = "应用默认页面设置", onBack = onBack) { paddingValues, listState ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "启动默认页面")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "打开应用时进入",
                        summary = pageLabels[selectedPage],
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.HomeScreen, Color(0xFF2F7BFF)) },
                        items = pageLabels,
                        selectedIndex = selectedPage,
                        onSelectedIndexChange = { idx ->
                            selectedPage = idx
                            prefs.edit().putInt(DefaultPageActivity.KEY_DEFAULT_PAGE, idx).apply()
                            MiuixToastHelper.showShort(context, "已设置默认页面为：${pageLabels[idx]}")
                        }
                    )
                }
            }
            item {
                SettingsGroupHeader(
                    title = "底部导航模块",
                    subtitle = "控制底部导航栏展示哪些主页面（从记账助手设置迁入）"
                )
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "显示资产模块",
                        summary = "在底部导航栏显示资产管理页",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFF24B54B)) },
                        checked = assetsEnabled,
                        onCheckedChange = {
                            assetsEnabled = it
                            assistantConfig.isAssetsEnabled = it
                        }
                    )
                    SwitchPreference(
                        title = "显示明细模块",
                        summary = "在底部导航栏显示账单明细页",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ListView, Color(0xFF5B6DF6)) },
                        checked = detailsEnabled,
                        onCheckedChange = {
                            detailsEnabled = it
                            assistantConfig.isDetailsEnabled = it
                        }
                    )
                }
            }
            item {
                SettingsGroupHeader(
                    title = "界面显示开关",
                    subtitle = "快捷入口与页面操作偏好"
                )
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    GlassDropdownPreference(
                        backdrop = LocalMiuixBackdrop.current,
                        title = "长按「记一笔」按钮",
                        summary = RecordEntryGesturePrefs.labelOf(longPressAction),
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ToggleControlShortcut, Color(0xFFFF8F1F)) },
                        items = RecordEntryGesturePrefs.labels,
                        selectedIndex = RecordEntryGesturePrefs.labels.indexOf(
                            RecordEntryGesturePrefs.labelOf(longPressAction)
                        ).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            val action = RecordEntryGesturePrefs.actionAt(idx)
                            longPressAction = action
                            RecordEntryGesturePrefs.set(context, action)
                            MiuixToastHelper.showShort(
                                context,
                                "长按已设为：${RecordEntryGesturePrefs.labelOf(action)}"
                            )
                        }
                    )
                    SwitchPreference(
                        title = "明细模块快捷记账按钮",
                        summary = "在明细页面右下角显示快速记一笔按钮",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Add, Color(0xFF14B8A6)) },
                        checked = showQuickButton,
                        onCheckedChange = { checked ->
                            showQuickButton = checked
                            prefs.edit().putBoolean(DefaultPageActivity.KEY_DETAILS_QUICK_BUTTON, checked).apply()
                        }
                    )
                }
            }
        }
    }
}

// =====================================================================
// 2. AboutScreen
// =====================================================================

@Composable
internal fun MiuixAboutScreen(viewModel: FinanceViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val statsSummary by viewModel.transactionStatsSummaryLive.observeAsState()
    val versionName = remember {
        try {
            "v" + context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            "未知"
        }
    }
    // 关于页的「检查更新」始终由用户主动点击触发；自动检测由设置中的开关控制。
    val updateScope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateChecker.Result?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    val statsInfo = remember(statsSummary) {
        val summary = statsSummary
        if (summary == null || summary.count == 0 || summary.earliestDate == null) {
            "开始记下你的第一笔账单吧"
        } else {
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = Calendar.getInstance().apply {
                timeInMillis = summary.earliestDate
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val days = ((today.timeInMillis - start.timeInMillis) / (1000L * 60 * 60 * 24)) + 1
            "已坚持记账 $days 天，共记账 ${summary.count} 条"
        }
    }

    if (MiuixTheme.isCoui) {
        CouiAboutScreen(
            context = context,
            navigator = navigator,
            versionName = versionName,
            statsInfo = statsInfo,
            checkingUpdate = checkingUpdate,
            onCheckUpdate = {
                if (!checkingUpdate) {
                    checkingUpdate = true
                    updateScope.launch {
                        updateResult = UpdateChecker.check(versionName.trimStart('v', 'V'), force = true)
                        checkingUpdate = false
                        showUpdateDialog = true
                    }
                }
            },
            showUpdateDialog = showUpdateDialog,
            updateResult = updateResult,
            onDismissUpdateDialog = { showUpdateDialog = false },
            onBack = onBack
        )
        return
    }

    val isDark = MiuixTheme.isDark
    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heroHeightDp = 262.dp
    val heroHeightPx = with(density) { heroHeightDp.toPx() }

    // Official Miuix About two-state smooth collapse (0f = expanded colorful hero, 1f = collapsed clean list with "关于" title)
    var isCollapsed by remember { mutableStateOf(false) }
    var dragAccumPx by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val collapseProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isCollapsed) 1f else 0f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = 0.88f,
            stiffness = 240f
        ),
        label = "aboutCollapseProgress"
    )
    val aboutListState = androidx.compose.foundation.lazy.rememberLazyListState()

    // 仅在展开态驱动背景流动动画；收起后停止帧回调，避免整页常驻重绘
    var phase by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(isCollapsed) {
        if (isCollapsed) return@LaunchedEffect
        val startTime = androidx.compose.runtime.withFrameMillis { it }
        while (true) {
            androidx.compose.runtime.withFrameMillis { now ->
                phase = (((now - startTime) / 14000f) % 1f) * (2f * Math.PI.toFloat())
            }
        }
    }

    val aboutNestedScroll = remember(aboutListState) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
            ): Offset {
                val dy = available.y
                if (!isCollapsed && dy < 0f) {
                    dragAccumPx += dy
                    if (dragAccumPx < -24f) {
                        isCollapsed = true
                        dragAccumPx = 0f
                    }
                    return Offset(0f, dy)
                }
                if (isCollapsed && dy > 0f &&
                    aboutListState.firstVisibleItemIndex == 0 &&
                    aboutListState.firstVisibleItemScrollOffset == 0
                ) {
                    dragAccumPx += dy
                    if (dragAccumPx > 28f) {
                        isCollapsed = false
                        dragAccumPx = 0f
                    }
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (!isCollapsed && available.y < -120f) {
                    isCollapsed = true
                    dragAccumPx = 0f
                    return available
                }
                if (isCollapsed && available.y > 120f &&
                    aboutListState.firstVisibleItemIndex == 0 &&
                    aboutListState.firstVisibleItemScrollOffset == 0
                ) {
                    isCollapsed = false
                    dragAccumPx = 0f
                    return available
                }
                dragAccumPx = 0f
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }

    BudgetMiuixTheme {
        val isCouiTheme = MiuixTheme.isCoui
        val scheme = MiuixTheme.colorScheme
        val pageBg = scheme.background
        // COUI 的 card token 本身就是给页面底色叠加的半透明白，不能再 copy(alpha=0.88)：
        // 否则深色下会变成 88% 白卡片 + 白色文字，整页几乎不可读。
        // COUI 模式直接使用标准卡片色并去掉 Miuix 专属的紫色渐变光球 hero。
        val cardBg = when {
            isCouiTheme -> scheme.surfaceContainer
            isDark -> scheme.surfaceContainer.copy(alpha = 0.88f + 0.12f * collapseProgress)
            else -> Color.White.copy(alpha = 0.88f + 0.12f * collapseProgress)
        }
        val titleBrush = when {
            isCouiTheme -> Brush.horizontalGradient(listOf(scheme.onSurface, scheme.onSurface))
            isDark -> Brush.horizontalGradient(
                listOf(Color(0xFFA6B8FF), Color(0xFFD6B2FF), Color(0xFFFFB2CE))
            )
            else -> Brush.horizontalGradient(
                listOf(Color(0xFF4D28A8), Color(0xFF7B3788), Color(0xFF9F4872))
            )
        }
        val versionColor = if (isCouiTheme) scheme.onSurfaceVariantSummary else if (isDark) Color(0xFFB8B3C8) else Color(0xFF5A5468)
        val milestoneColor = if (isCouiTheme) scheme.onSurfaceVariantSummary else if (isDark) Color(0xFF9A94AC) else Color(0xFF716A80)
        val backIconTint = scheme.onSurface
        val aboutCardRadius = if (isCouiTheme) 16.dp else 20.dp
        val gradientAlpha = (1f - collapseProgress).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBg)
                .then(
                    Modifier.pointerInput(Unit) {
                        var totalDrag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = {
                                if (!isCollapsed && totalDrag < -20f) {
                                    isCollapsed = true
                                } else if (isCollapsed && totalDrag > 24f &&
                                    aboutListState.firstVisibleItemIndex == 0 &&
                                    aboutListState.firstVisibleItemScrollOffset == 0
                                ) {
                                    isCollapsed = false
                                }
                                totalDrag = 0f
                            },
                            onVerticalDrag = { _, dragAmount ->
                                totalDrag += dragAmount
                                if (!isCollapsed && totalDrag < -36f) {
                                    isCollapsed = true
                                    totalDrag = 0f
                                } else if (isCollapsed && totalDrag > 36f &&
                                    aboutListState.firstVisibleItemIndex == 0 &&
                                    aboutListState.firstVisibleItemScrollOffset == 0
                                ) {
                                    isCollapsed = false
                                    totalDrag = 0f
                                }
                            }
                        )
                    }
                )
                .drawBehind {
                    if (isCouiTheme || gradientAlpha <= 0.005f) return@drawBehind
                    val w = size.width
                    val h = size.height
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = if (isDark) {
                                listOf(
                                    Color(0xFF21142B).copy(alpha = gradientAlpha),
                                    Color(0xFF151730).copy(alpha = gradientAlpha),
                                    Color(0xFF111322).copy(alpha = gradientAlpha),
                                    Color(0xFF0A0B12).copy(alpha = gradientAlpha)
                                )
                            } else {
                                listOf(
                                    Color(0xFFF6D6EA).copy(alpha = gradientAlpha),
                                    Color(0xFFF8EBF3).copy(alpha = gradientAlpha),
                                    Color(0xFFE0E2FF).copy(alpha = gradientAlpha),
                                    Color(0xFFF3F3FA).copy(alpha = gradientAlpha)
                                )
                            },
                            start = Offset(0f, 0f),
                            end = Offset(w, h)
                        )
                    )
                    val orb1 = Offset(
                        x = w * (0.14f + 0.08f * kotlin.math.cos(phase)),
                        y = h * (0.08f + 0.04f * kotlin.math.sin(phase))
                    )
                    val orb2 = Offset(
                        x = w * (0.12f + 0.10f * kotlin.math.sin(phase * 0.85f)),
                        y = h * (0.44f + 0.06f * kotlin.math.cos(phase * 0.9f))
                    )
                    val orb3 = Offset(
                        x = w * (0.88f + 0.08f * kotlin.math.cos(phase * 0.9f + 1.2f)),
                        y = h * (0.28f + 0.06f * kotlin.math.sin(phase * 1.1f))
                    )
                    val orb4 = Offset(
                        x = w * (0.78f + 0.08f * kotlin.math.sin(phase * 1.1f + 2.0f)),
                        y = h * (0.68f + 0.05f * kotlin.math.cos(phase * 0.8f))
                    )
                    if (isDark) {
                        drawRect(Brush.radialGradient(listOf(Color(0xFF6B2864).copy(alpha = 0.52f * gradientAlpha), Color.Transparent), center = orb1, radius = w * 1.05f))
                        drawRect(Brush.radialGradient(listOf(Color(0xFF2B3FA8).copy(alpha = 0.56f * gradientAlpha), Color.Transparent), center = orb2, radius = w * 1.15f))
                        drawRect(Brush.radialGradient(listOf(Color(0xFF562B7A).copy(alpha = 0.42f * gradientAlpha), Color.Transparent), center = orb3, radius = w * 0.95f))
                        drawRect(Brush.radialGradient(listOf(Color(0xFF1F2D6B).copy(alpha = 0.36f * gradientAlpha), Color.Transparent), center = orb4, radius = w * 0.95f))
                    } else {
                        drawRect(Brush.radialGradient(listOf(Color(0xFFF3C3E1).copy(alpha = 0.88f * gradientAlpha), Color.Transparent), center = orb1, radius = w * 1.05f))
                        drawRect(Brush.radialGradient(listOf(Color(0xFFA1AEFF).copy(alpha = 0.82f * gradientAlpha), Color.Transparent), center = orb2, radius = w * 1.15f))
                        drawRect(Brush.radialGradient(listOf(Color(0xFFFFE9F1).copy(alpha = 0.90f * gradientAlpha), Color.Transparent), center = orb3, radius = w * 0.95f))
                        drawRect(Brush.radialGradient(listOf(Color(0xFFCED4FF).copy(alpha = 0.52f * gradientAlpha), Color.Transparent), center = orb4, radius = w * 0.95f))
                    }
                }
        ) {
            // Hero Layer: 布卡记账 gradient title + Version + Milestone (scales & fades out smoothly on collapse)
            val heroAlpha = (1f - collapseProgress * 1.35f).coerceIn(0f, 1f)
            val heroScale = 1f - 0.16f * collapseProgress
            if (heroAlpha > 0.01f) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = statusTopDp + 54.dp)
                        .graphicsLayer {
                            alpha = heroAlpha
                            scaleX = heroScale
                            scaleY = heroScale
                            translationY = -heroHeightPx * 0.25f * collapseProgress
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AndroidView(
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                setImageResource(R.drawable.ic_app_icon)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                            }
                        },
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    androidx.compose.foundation.text.BasicText(
                        text = "布卡记账",
                        style = TextStyle(
                            brush = titleBrush,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = versionName.trimStart('v', 'V'),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        color = versionColor
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = statsInfo,
                        fontSize = 13.sp,
                        color = milestoneColor
                    )
                }
            }

            // Cards List: glides smoothly upward from below hero to right beneath the top bar
            val cardsTopPadding = statusTopDp + 62.dp + heroHeightDp * (1f - collapseProgress)
            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                state = aboutListState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(aboutNestedScroll),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = cardsTopPadding,
                    bottom = navBottomDp + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    // 开发者卡片：GitHub 头像 + 昵称 + @handle，整行可点跳 GitHub 主页。
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = aboutCardRadius,
                        insideMargin = PaddingValues(0.dp),
                        colors = CardDefaults.defaultColors(color = cardBg)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.DEVELOPER_PROFILE_URL))
                                        )
                                    } catch (_: Exception) {
                                        MiuixToastHelper.showShort(context, "无法打开浏览器")
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(R.drawable.dev_poorka_avatar),
                                contentDescription = "开发者头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 12.dp)
                            ) {
                                Text(
                                    text = UpdateChecker.DEVELOPER_NAME,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "@" + UpdateChecker.DEVELOPER_HANDLE + " · GitHub",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Icon(
                                imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(180f)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/chuncui24"))
                                        )
                                    } catch (_: Exception) {
                                        MiuixToastHelper.showShort(context, "无法打开浏览器")
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(R.drawable.dev_chuncui24_avatar),
                                contentDescription = "开发者头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 12.dp)
                            ) {
                                Text(
                                    text = "chuncui24",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "@chuncui24 · GitHub",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Icon(
                                imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(180f)
                            )
                        }
                    }
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = aboutCardRadius,
                        insideMargin = PaddingValues(0.dp),
                        colors = CardDefaults.defaultColors(color = cardBg)
                    ) {
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.Onboarding),
                            title = "新手引导",
                            summary = "重新查看功能指南与快捷手势提示",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Compass, Color(0xFF2F7BFF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.Onboarding)
                                    ?: MiuixOnboardingActivity.start(context, true)
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.UserNotice),
                            title = "用户须知",
                            summary = "功能说明与默认配置",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Document, Color(0xFFFF8F1F)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.UserNotice)
                                    ?: context.startActivity(Intent(context, UserNoticeActivity::class.java))
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AiGuide),
                            title = "AI 记账使用指南",
                            summary = "API 配置与使用技巧",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.UsageHelp, Color(0xFF7B61FF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AiGuide)
                                    ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                            }
                        )
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = aboutCardRadius,
                        insideMargin = PaddingValues(0.dp),
                        colors = CardDefaults.defaultColors(color = cardBg)
                    ) {
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.PrivacyPolicy),
                            title = "隐私政策",
                            summary = "本地存储与数据安全说明",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.PrivacySecurity, Color(0xFF24B54B)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.PrivacyPolicy)
                                    ?: context.startActivity(Intent(context, PrivacyPolicyActivity::class.java))
                            }
                        )
                        ArrowPreference(
                            title = "GitHub 开源地址",
                            summary = "github.com/mikabuka114514/Booka",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.OpenWithOtherApp, Color(0xFF6B7280)) },
                            onClick = {
                                try {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/mikabuka114514/Booka"))
                                    )
                                } catch (_: Exception) {
                                    MiuixToastHelper.showShort(context, "无法打开浏览器")
                                }
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.OpenSourceLicense),
                            title = "开源许可",
                            summary = "Miuix、Room、MPAndroidChart 等",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Book, Color(0xFF14B8A6)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.OpenSourceLicense)
                                    ?: context.startActivity(Intent(context, OpenSourceLicenseActivity::class.java))
                            }
                        )
                        ArrowPreference(
                            title = "检查更新",
                            summary = if (checkingUpdate) "正在检查更新…" else "当前版本 $versionName",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.SystemUpdate, Color(0xFF2F7BFF)) },
                            onClick = {
                                if (!checkingUpdate) {
                                    checkingUpdate = true
                                    updateScope.launch {
                                        updateResult = UpdateChecker.check(versionName.trimStart('v', 'V'), force = true)
                                        checkingUpdate = false
                                        showUpdateDialog = true
                                    }
                                }
                            }
                        )
                    }
                }
            }

            UpdateResultDialog(
                show = showUpdateDialog,
                result = updateResult,
                onDismiss = { showUpdateDialog = false },
                onOpenRelease = { url ->
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                        MiuixToastHelper.showShort(context, "无法打开浏览器")
                    }
                }
            )

            // Top bar: minimalist back chevron + centered "关于" title fading in smoothly as cards glide up
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(top = statusTopDp + 6.dp, start = 12.dp, end = 12.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(44.dp)
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                        contentDescription = "返回",
                        tint = backIconTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
                val titleAlpha = ((collapseProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                if (titleAlpha > 0.01f) {
                    Text(
                        text = "关于",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = backIconTint.copy(alpha = titleAlpha),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}

// =====================================================================
// 2.1 检查更新结果弹窗
// =====================================================================
@Composable
internal fun UpdateResultDialog(
    show: Boolean,
    result: UpdateChecker.Result?,
    onDismiss: () -> Unit,
    onOpenRelease: (String) -> Unit
) {
    if (!show || result == null) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDownloading by remember(result) { mutableStateOf(false) }
    var progress by remember(result) { mutableStateOf<UpdateDownloader.Progress?>(null) }
    var downloadError by remember(result) { mutableStateOf<String?>(null) }
    var downloadJob by remember(result) { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // 发现新版本时顺手把 Release 说明缓存为版本亮点，安装升级后首次启动可直接自动展示。
    LaunchedEffect(result) {
        val available = result as? UpdateChecker.Result.UpdateAvailable ?: return@LaunchedEffect
        if (available.notes.isBlank()) return@LaunchedEffect
        val highlight = ReleaseHighlightRules.fromReleaseNotes(
            available.latestVersion,
            "$available.latestVersion 版本亮点",
            available.notes
        )
        if (highlight != null) {
            ReleaseHighlightsManager.cacheHighlight(context, highlight)
        }
    }

    val title: String
    val body: String
    val markdownNotes: String?
    val releaseUrl: String?
    val apkUrl: String?
    val latestVersion: String?
    when (result) {
        is UpdateChecker.Result.UpToDate -> {
            title = "已是最新版本"
            body = "当前版本 v${result.currentVersion} 已是最新版本。"
            markdownNotes = null
            releaseUrl = null
            apkUrl = null
            latestVersion = null
        }
        is UpdateChecker.Result.UpdateAvailable -> {
            title = "发现新版本 v${result.latestVersion}"
            body = if (result.notes.isBlank()) {
                "当前版本 v${result.currentVersion}。\n\n本次更新内容请前往 Releases 页面查看。"
            } else {
                "当前版本 v${result.currentVersion}。"
            }
            markdownNotes = result.notes.takeIf { it.isNotBlank() }
            releaseUrl = result.releaseUrl
            apkUrl = result.apkUrl
            latestVersion = result.latestVersion
        }
        is UpdateChecker.Result.Failed -> {
            title = "检查更新失败"
            body = buildString {
                append("所有更新源都没能返回版本信息。")
                if (result.message.isNotBlank()) {
                    append("\n\n")
                    append(result.message)
                }
                append("\n\n请检查网络或稍后再试。")
            }
            markdownNotes = null
            releaseUrl = null
            apkUrl = null
            latestVersion = null
        }
    }
    if (MiuixTheme.isCoui) {
        val startDownload: () -> Unit = {
            if (apkUrl != null && latestVersion != null) {
                downloadError = null
                isDownloading = true
                progress = null
                downloadJob = scope.launch {
                    when (val dl = UpdateDownloader.downloadApk(
                        context = context.applicationContext,
                        apkUrl = apkUrl,
                        version = latestVersion,
                        onProgress = { progress = it }
                    )) {
                        is UpdateDownloader.DownloadResult.Success -> {
                            isDownloading = false
                            progress = null
                            val ok = UpdateDownloader.installApk(context, dl.apkFile)
                            if (ok) {
                                onDismiss()
                            } else {
                                downloadError = "无法调起系统安装器"
                            }
                        }
                        is UpdateDownloader.DownloadResult.Failed -> {
                            isDownloading = false
                            progress = null
                            downloadError = dl.message
                        }
                    }
                }
            }
        }
        val actionRows: List<List<CouiDialogAction>> = when {
            isDownloading -> listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消下载",
                        onClick = {
                            downloadJob?.cancel()
                            downloadJob = null
                            isDownloading = false
                            progress = null
                        },
                        style = CouiButtonStyle.Secondary
                    )
                )
            )
            apkUrl != null && latestVersion != null && releaseUrl != null -> listOf(
                listOf(
                    CouiDialogAction(
                        text = if (downloadError != null) "去 GitHub" else "取消",
                        onClick = {
                            if (downloadError != null) {
                                onDismiss()
                                onOpenRelease(releaseUrl)
                            } else {
                                onDismiss()
                            }
                        },
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = if (downloadError != null) "重试下载" else "立即更新",
                        onClick = startDownload,
                        style = CouiButtonStyle.Primary
                    )
                )
            )
            releaseUrl != null -> listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "前往下载",
                        onClick = {
                            onDismiss()
                            onOpenRelease(releaseUrl)
                        },
                        style = CouiButtonStyle.Primary
                    )
                )
            )
            else -> listOf(
                listOf(
                    CouiDialogAction(
                        text = "知道了",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Primary
                    )
                )
            )
        }
        CouiActionDialogHost(
            visible = show,
            title = title,
            message = if (markdownNotes == null) body else null,
            actionRows = actionRows,
            onDismissRequest = {
                if (!isDownloading) {
                    onDismiss()
                }
            }
        ) {
            if (markdownNotes != null || isDownloading || downloadError != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (markdownNotes != null) {
                        val accent = MiuixTheme.colorScheme.primary
                        val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        val codeBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        val styledNotes = parseMarkdownAnnotatedString(markdownNotes, accent, muted, codeBg)
                        Text(
                            text = body,
                            fontSize = 13.5.sp,
                            color = muted,
                            textAlign = TextAlign.Start
                        )
                        Text(
                            text = styledNotes,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (isDownloading) {
                        val p = progress
                        BookaLinearProgressIndicator(
                            progress = p?.fraction,
                            modifier = Modifier.fillMaxWidth()
                        )
                        val statusText = if (p != null && p.totalBytes > 0L) {
                            val percent = ((p.downloadedBytes * 100L) / p.totalBytes).coerceIn(0L, 100L)
                            "正在下载 $percent% (${UpdateDownloader.formatBytes(p.downloadedBytes)} / ${UpdateDownloader.formatBytes(p.totalBytes)})"
                        } else if (p != null) {
                            "正在下载 ${UpdateDownloader.formatBytes(p.downloadedBytes)}…"
                        } else {
                            "正在连接更新服务器…"
                        }
                        Text(
                            text = statusText,
                            fontSize = 12.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    } else if (downloadError != null) {
                        Text(
                            text = "应用内下载失败：$downloadError\n可重试或前往 GitHub 手动下载。",
                            fontSize = 12.5.sp,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        return
    }
    WindowDialog(
        show = show,
        title = title,
        onDismissRequest = {
            if (!isDownloading) {
                onDismiss()
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (markdownNotes != null) {
                val accent = MiuixTheme.colorScheme.primary
                val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
                val codeBg = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                val styledNotes = parseMarkdownAnnotatedString(markdownNotes, accent, muted, codeBg)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .bookaVerticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = body,
                        fontSize = 13.5.sp,
                        color = muted,
                        textAlign = TextAlign.Start
                    )
                    Text(
                        text = styledNotes,
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Text(
                    text = body,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .bookaVerticalScroll(rememberScrollState())
                )
            }
            if (isDownloading) {
                val p = progress
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val frac = p?.fraction
                    if (frac != null) {
                        top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                            progress = frac,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val statusText = if (p != null && p.totalBytes > 0L) {
                        val percent = ((p.downloadedBytes * 100L) / p.totalBytes).coerceIn(0L, 100L)
                        "正在下载 $percent% (${UpdateDownloader.formatBytes(p.downloadedBytes)} / ${UpdateDownloader.formatBytes(p.totalBytes)})"
                    } else if (p != null) {
                        "正在下载 ${UpdateDownloader.formatBytes(p.downloadedBytes)}…"
                    } else {
                        "正在连接更新服务器…"
                    }
                    Text(
                        text = statusText,
                        fontSize = 12.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            } else if (downloadError != null) {
                Text(
                    text = "应用内下载失败：$downloadError\n可重试或前往 GitHub 手动下载。",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.error
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isDownloading) {
                    TextButton(
                        text = "取消下载",
                        onClick = {
                            downloadJob?.cancel()
                            downloadJob = null
                            isDownloading = false
                            progress = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (apkUrl != null && latestVersion != null && releaseUrl != null) {
                    TextButton(
                        text = if (downloadError != null) "去 GitHub" else "取消",
                        onClick = {
                            if (downloadError != null) {
                                onDismiss()
                                onOpenRelease(releaseUrl)
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (downloadError != null) "重试下载" else "立即更新",
                        onClick = {
                            downloadError = null
                            isDownloading = true
                            progress = null
                            downloadJob = scope.launch {
                                when (val dl = UpdateDownloader.downloadApk(
                                    context = context.applicationContext,
                                    apkUrl = apkUrl,
                                    version = latestVersion,
                                    onProgress = { progress = it }
                                )) {
                                    is UpdateDownloader.DownloadResult.Success -> {
                                        isDownloading = false
                                        progress = null
                                        val ok = UpdateDownloader.installApk(context, dl.apkFile)
                                        if (ok) {
                                            onDismiss()
                                        } else {
                                            downloadError = "无法调起系统安装器"
                                        }
                                    }
                                    is UpdateDownloader.DownloadResult.Failed -> {
                                        isDownloading = false
                                        progress = null
                                        downloadError = dl.message
                                    }
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                } else if (releaseUrl != null) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "前往下载",
                        onClick = {
                            onDismiss()
                            onOpenRelease(releaseUrl)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    TextButton(
                        text = "知道了",
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// =====================================================================
// 3. PhotoBackupSettingsActivity
// =====================================================================
class MiuixPhotoBackupController(
    private val pathState: MutableState<String>
) {
    fun updatePath(path: String) {
        pathState.value = path
    }
}

object MiuixPhotoBackupEntry {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        initialPath: String,
        onPickFolder: Runnable
    ): MiuixPhotoBackupController {
        val pathState = mutableStateOf(initialPath)
        activity.setContent {
            MiuixSeamlessPage(activity = activity) { controller ->
                MiuixPhotoBackupScreen(
                    pathText = pathState.value,
                    onPickFolder = { onPickFolder.run() },
                    onBack = { controller.dismiss() }
                )
            }
        }
        return MiuixPhotoBackupController(pathState)
    }

    @JvmStatic
    fun resolveDisplayPath(context: Context, uriStr: String): String {
        if (uriStr.isEmpty()) return "未设置"
        return try {
            val uri = Uri.parse(uriStr)
            val file = DocumentFile.fromTreeUri(context, uri)
            file?.name ?: uriStr
        } catch (_: Exception) {
            "路径失效"
        }
    }
}

@Composable
internal fun MiuixPhotoBackupScreen(
    pathText: String,
    onPickFolder: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enable_photo_backup", false)) }

    MiuixSubPageScaffold(title = "照片备注设置", onBack = onBack) { paddingValues, listState ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "照片存储配置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "启用照片备注备份",
                        summary = "记账时附带的照片将自动保存到指定目录",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Photos, Color(0xFF24B54B)) },
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            prefs.edit().putBoolean("enable_photo_backup", checked).apply()
                            if (checked && prefs.getString("photo_backup_uri", "").isNullOrEmpty()) {
                                MiuixToastHelper.showLong(context, "请先设置照片存储路径")
                            }
                        }
                    )
                    ArrowPreference(
                        title = "选择存储目录",
                        summary = pathText,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Folder, Color(0xFFFF8F1F)) },
                        onClick = onPickFolder
                    )
                }
            }
        }
    }
}

// =====================================================================
// 4. SecuritySettingsScreen
// =====================================================================

@Composable
internal fun MiuixSecurityScreen(
    biometricState: MutableState<Boolean>,
    onRequestEnableBiometric: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    var hasPassword by remember { mutableStateOf(com.example.budgetapp.util.AppLock.isPasswordSet(context)) }
    var privacyMaskEnabled by remember {
        mutableStateOf(com.example.budgetapp.util.AppLock.isPrivacyMaskEnabled(context))
    }
    val showPwdDialog = remember { mutableStateOf(false) }

    MiuixSubPageScaffold(title = "密码与生物识别", onBack = onBack) { paddingValues, listState ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "应用锁")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = if (hasPassword) "修改应用密码" else "设置应用密码",
                        summary = if (hasPassword) "已设置密码保护" else "未设置密码",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Lock, Color(0xFF7B61FF)) },
                        onClick = { showPwdDialog.value = true }
                    )
                    SwitchPreference(
                        title = "生物识别登录",
                        summary = if (hasPassword) "使用指纹或面容快速解锁" else "请先设置应用密码",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Fingerprint, Color(0xFF24B54B)) },
                        checked = biometricState.value && hasPassword,
                        enabled = hasPassword,
                        onCheckedChange = { checked ->
                            if (checked) {
                                onRequestEnableBiometric()
                            } else {
                                biometricState.value = false
                                prefs.edit().putBoolean("biometric_enabled", false).apply()
                                MiuixToastHelper.showShort(context, "生物识别已关闭")
                            }
                        }
                    )
                    SwitchPreference(
                        title = "后台隐私遮罩",
                        summary = "应用进入后台或息屏时模糊遮挡内容，返回前台后恢复",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Privacy, Color(0xFF5B6DF6)) },
                        checked = privacyMaskEnabled,
                        onCheckedChange = { checked ->
                            privacyMaskEnabled = checked
                            com.example.budgetapp.util.AppLock.setPrivacyMaskEnabled(context, checked)
                            MyApplication.applyRecentsPrivacy(CardSourceBounds.findActivity(context))
                            if (!checked) {
                                com.example.budgetapp.miuix.AppLockPrivacyState.hide()
                            }
                            MiuixToastHelper.showShort(
                                context,
                                if (checked) "后台隐私遮罩已开启" else "后台隐私遮罩已关闭"
                            )
                        }
                    )
                }
            }
        }

        var pwdInput by remember { mutableStateOf("") }
        LaunchedEffect(showPwdDialog.value) {
            if (showPwdDialog.value) pwdInput = ""
        }
        val savePassword: () -> Unit = {
            if (pwdInput.length >= 4) {
                com.example.budgetapp.util.AppLock.setPassword(context, pwdInput)
                MyApplication.isUnlocked = true
                hasPassword = true
                showPwdDialog.value = false
                MiuixToastHelper.showShort(context, "密码设置成功")
            } else {
                MiuixToastHelper.showShort(context, "密码长度不能少于4位")
            }
        }
        val clearPassword: () -> Unit = {
            prefs.edit().putBoolean("biometric_enabled", false).apply()
            com.example.budgetapp.util.AppLock.setPassword(context, "")
            hasPassword = false
            biometricState.value = false
            showPwdDialog.value = false
            MiuixToastHelper.showShort(context, "密码已清除，生物识别已自动关闭")
        }
        if (MiuixTheme.isCoui) {
            CouiActionDialogHost(
                visible = showPwdDialog.value,
                title = if (hasPassword) "修改应用密码" else "设置应用密码",
                actionRows = listOf(
                    listOf(
                        if (hasPassword) {
                            CouiDialogAction(
                                text = "清除密码",
                                onClick = clearPassword,
                                style = CouiButtonStyle.Secondary
                            )
                        } else {
                            CouiDialogAction(
                                text = "取消",
                                onClick = { showPwdDialog.value = false },
                                style = CouiButtonStyle.Secondary
                            )
                        },
                        CouiDialogAction(
                            text = "确定",
                            onClick = savePassword,
                            style = CouiButtonStyle.Primary
                        )
                    )
                ),
                onDismissRequest = { showPwdDialog.value = false }
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                    TextField(
                        value = pwdInput,
                        onValueChange = { pwdInput = it },
                        label = "输入至少 4 位密码",
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            WindowDialog(
                show = showPwdDialog.value,
                title = if (hasPassword) "修改应用密码" else "设置应用密码",
                onDismissRequest = { showPwdDialog.value = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = pwdInput,
                        onValueChange = { pwdInput = it },
                        label = "输入至少 4 位密码",
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (hasPassword) {
                            TextButton(
                                text = "清除密码",
                                onClick = clearPassword,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            TextButton(
                                text = "取消",
                                onClick = { showPwdDialog.value = false },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        TextButton(
                            text = "确定",
                            onClick = savePassword,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }
        }
    }
}

// =====================================================================
// 5. BudgetManagementScreen
// =====================================================================

@Composable
private fun CouiAboutScreen(
    context: Context,
    navigator: ((MiuixSettingsRoute) -> Unit)?,
    versionName: String,
    statsInfo: String,
    checkingUpdate: Boolean,
    onCheckUpdate: () -> Unit,
    showUpdateDialog: Boolean,
    updateResult: UpdateChecker.Result?,
    onDismissUpdateDialog: () -> Unit,
    onBack: () -> Unit
) {
    val cleanVersion = versionName.trimStart('v', 'V')
    val dark = CouiTheme.isDark
    val pageColors = CouiPageDefaults.themeColors()
    val compactStatsInfo = remember(statsInfo) {
        statsInfo
            .replace("已坚持记账 ", "已坚持 ")
            .replace("，共记账 ", " · ")
    }
    MiuixAdaptiveScaffold(
        title = "关于",
        onBack = onBack,
        useLargeTitle = true
    ) { paddingValues, listState ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(CouiPageDefaults.groupSpacing)
        ) {
            item(key = "coui_about_hero") {
                CouiAboutHeroCard(version = cleanVersion)
            }
            item(key = "coui_about_meta") {
                CouiGroup(colors = pageColors) {
                    CouiAboutInfoRow(label = "应用版本", value = versionName, groupEdge = BookaGroupEdge.First)
                    CouiDivider()
                    CouiAboutInfoRow(label = "界面设计系统", value = "COUI-Kit 17.0.3", groupEdge = BookaGroupEdge.Middle)
                    CouiDivider()
                    CouiAboutInfoRow(label = "记账统计", value = compactStatsInfo, groupEdge = BookaGroupEdge.Last)
                }
            }
            item(key = "coui_about_devs") {
                CouiGroup(colors = pageColors) {
                    CouiAboutDeveloperRow(
                        avatarRes = R.drawable.dev_poorka_avatar,
                        name = UpdateChecker.DEVELOPER_NAME,
                        handle = "@" + UpdateChecker.DEVELOPER_HANDLE + " · GitHub",
                        url = UpdateChecker.DEVELOPER_PROFILE_URL,
                        context = context,
                        groupEdge = BookaGroupEdge.First
                    )
                    CouiDivider(startIndent = CouiPageDefaults.contentPadding + 48.dp + 12.dp)
                    CouiAboutDeveloperRow(
                        avatarRes = R.drawable.dev_chuncui24_avatar,
                        name = "chuncui24",
                        handle = "@chuncui24 · GitHub",
                        url = "https://github.com/chuncui24",
                        context = context,
                        groupEdge = BookaGroupEdge.Last
                    )
                }
            }
            item(key = "coui_about_guides") {
                CouiGroup(colors = pageColors) {
                    ArrowPreference(
                        title = "新手引导",
                        summary = "重新查看功能指南与快捷手势提示",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Compass, Color(0xFF2F7BFF)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.First,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.Onboarding)
                                ?: MiuixOnboardingActivity.start(context, true)
                        }
                    )
                    CouiDivider()
                    ArrowPreference(
                        title = "用户须知",
                        summary = "功能说明与默认配置",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Document, Color(0xFFFF8F1F)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.Middle,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.UserNotice)
                                ?: context.startActivity(Intent(context, UserNoticeActivity::class.java))
                        }
                    )
                    CouiDivider()
                    ArrowPreference(
                        title = "AI 记账使用指南",
                        summary = "API 配置与使用技巧",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.UsageHelp, Color(0xFF7B61FF)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.Last,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.AiGuide)
                                ?: context.startActivity(Intent(context, AiGuideActivity::class.java))
                        }
                    )
                }
            }
            item(key = "coui_about_links") {
                CouiGroup(colors = pageColors) {
                    ArrowPreference(
                        title = "隐私政策",
                        summary = "本地存储与数据安全说明",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.PrivacySecurity, Color(0xFF24B54B)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.First,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.PrivacyPolicy)
                                ?: context.startActivity(Intent(context, PrivacyPolicyActivity::class.java))
                        }
                    )
                    CouiDivider()
                    ArrowPreference(
                        title = "GitHub 开源地址",
                        summary = "github.com/mikabuka114514/Booka",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.OpenWithOtherApp, Color(0xFF6B7280)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.Middle,
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/mikabuka114514/Booka"))
                                )
                            } catch (_: Exception) {
                                MiuixToastHelper.showShort(context, "无法打开浏览器")
                            }
                        }
                    )
                    CouiDivider()
                    ArrowPreference(
                        title = "开源许可",
                        summary = "COUI-Kit、Miuix、Room、MPAndroidChart 等",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Book, Color(0xFF14B8A6)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.Middle,
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.OpenSourceLicense)
                                ?: context.startActivity(Intent(context, OpenSourceLicenseActivity::class.java))
                        }
                    )
                    CouiDivider()
                    ArrowPreference(
                        title = "检查更新",
                        summary = if (checkingUpdate) "正在检查更新…" else "当前版本 $versionName",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SystemUpdate, Color(0xFF2F7BFF)) },
                        groupEdge = com.example.budgetapp.design.BookaGroupEdge.Last,
                        onClick = onCheckUpdate
                    )
                }
            }
        }
    }
    UpdateResultDialog(
        show = showUpdateDialog,
        result = updateResult,
        onDismiss = onDismissUpdateDialog,
        onOpenRelease = { url ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Exception) {
                MiuixToastHelper.showShort(context, "无法打开浏览器")
            }
        }
    )
}

@Composable
private fun CouiAboutInfoRow(
    label: String,
    value: String,
    groupEdge: BookaGroupEdge = BookaGroupEdge.Single
) {
    val pageColors = CouiPageDefaults.themeColors()
    val isEdge = groupEdge == BookaGroupEdge.First || groupEdge == BookaGroupEdge.Last
    CouiItem(
        modifier = if (isEdge) Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp) else Modifier,
        contentPadding = PaddingValues(
            start = CouiPageDefaults.contentPadding,
            end = CouiPageDefaults.contentPadding,
            top = if (groupEdge == BookaGroupEdge.First) 14.dp else 12.dp,
            bottom = if (groupEdge == BookaGroupEdge.Last) 14.dp else 12.dp
        ),
        title = {
            CouiText(
                text = label,
                kind = CouiTextKind.ItemTitle,
                color = pageColors.title,
                textAlign = TextAlign.Start
            )
        },
        trailing = {
            CouiText(
                text = value,
                kind = CouiTextKind.ItemValue,
                color = pageColors.summary,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp)
            )
        }
    )
}

@Composable
private fun CouiAboutDeveloperRow(
    avatarRes: Int,
    name: String,
    handle: String,
    url: String,
    context: Context,
    groupEdge: BookaGroupEdge = BookaGroupEdge.Single
) {
    val pageColors = CouiPageDefaults.themeColors()
    val isEdge = groupEdge == BookaGroupEdge.First || groupEdge == BookaGroupEdge.Last
    CouiItem(
        modifier = if (isEdge) Modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight + 2.dp) else Modifier,
        contentPadding = PaddingValues(
            start = CouiPageDefaults.contentPadding,
            end = CouiPageDefaults.contentPadding,
            top = if (groupEdge == BookaGroupEdge.First) 14.dp else 12.dp,
            bottom = if (groupEdge == BookaGroupEdge.Last) 14.dp else 12.dp
        ),
        onClick = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Exception) {
                MiuixToastHelper.showShort(context, "无法打开浏览器")
            }
        },
        icon = {
            Image(
                painter = painterResource(avatarRes),
                contentDescription = "开发者头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(CircleShape)
            )
        },
        title = {
            CouiText(
                text = name,
                kind = CouiTextKind.ItemTitle,
                color = pageColors.title,
                textAlign = TextAlign.Start
            )
        },
        summary = {
            CouiText(
                text = handle,
                kind = CouiTextKind.ItemSummary,
                color = pageColors.summary,
                textAlign = TextAlign.Start
            )
        },
        trailing = {
            Icon(
                imageVector = com.itos.coui.icons.CouiIcons.Outlined.Next,
                contentDescription = null,
                tint = Color(if (CouiTheme.isDark) 0x4DFFFFFF else 0x42000000),
                modifier = Modifier.size(18.dp)
            )
        }
    )
}

/**
 * 静态 COUI-Kit Demo 同款关于页 Hero 卡片（复用 `about_hero_last_frame` 底图，不引入视频体积）。
 * 标题使用 SIL OFL 1.1 几何无衬线 Poppins 字体呈现英文名 `Booka`，复刻 ColorOS 标识字重与紧致锁排。
 */
@Composable
private fun CouiAboutHeroCard(version: String) {
    val heroShape = remember { CouiShape(28.dp, 3f) }
    val heroFontFamily = remember {
        FontFamily(
            Font(R.font.poppins_regular, FontWeight.Normal),
            Font(R.font.poppins_medium, FontWeight.Medium)
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.horizontalMargin)
            .height(328.dp)
            .clip(heroShape),
        contentAlignment = Alignment.TopCenter
    ) {
        Image(
            painter = painterResource(R.drawable.about_hero_last_frame),
            contentDescription = "Booka",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 98.dp)
        ) {
            BasicText(
                text = "Booka",
                style = TextStyle(
                    fontFamily = heroFontFamily,
                    fontSize = 54.sp,
                    lineHeight = 56.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.2.sp,
                    color = Color.White,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                text = version,
                style = TextStyle(
                    fontFamily = heroFontFamily,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    color = Color(0xF0FFFFFF),
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                )
            )
        }
    }
}

@Composable
internal fun MiuixBudgetManagementScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var isBudgetEnabled by remember { mutableStateOf(prefs.getBoolean("is_budget_enabled", false)) }
    var isDetailedEnabled by remember { mutableStateOf(prefs.getBoolean("is_detailed_budget_enabled", false)) }
    var showBudgetDates by remember { mutableStateOf(prefs.getBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, true)) }
    var showBudgetCard by remember { mutableStateOf(prefs.getBoolean(MonthlyBudget.KEY_RECORD_CARD, true)) }

    val initialMonthly = remember { prefs.getFloat("monthly_budget", 0f) }
    var monthlyText by remember {
        mutableStateOf(if (initialMonthly > 0f) initialMonthly.toString() else "")
    }

    val categories = remember {
        CategoryManager.getExpenseCategories(context).filter { it != "自定义" }
    }
    val categoryMap = remember {
        mutableStateMapOf<String, String>().apply {
            categories.forEach { cat ->
                val v = prefs.getFloat("budget_cat_$cat", 0f)
                put(cat, if (v > 0f) v.toString() else "")
            }
        }
    }

    val effectiveMonthly = if (isDetailedEnabled) {
        categories.sumOf { categoryMap[it]?.toDoubleOrNull() ?: 0.0 }
    } else {
        monthlyText.toDoubleOrNull() ?: 0.0
    }
    val dailyAvg = effectiveMonthly / YearMonth.now().lengthOfMonth()

    MiuixSubPageScaffold(title = "预算管理设置", onBack = onBack) { paddingValues, listState ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "预算开关")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "启用预算模块",
                        summary = "在底栏显示预算页并跟踪月度支出",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.DigitalStatistics, Color(0xFF5B6DF6)) },
                        checked = isBudgetEnabled,
                        onCheckedChange = {
                            isBudgetEnabled = it
                            prefs.edit().putBoolean("is_budget_enabled", it).apply()
                        }
                    )
                    SwitchPreference(
                        title = "启用分类详细预算",
                        summary = "按消费分类分别设定月度限额",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFFFF8F1F)) },
                        checked = isDetailedEnabled,
                        onCheckedChange = {
                            isDetailedEnabled = it
                            prefs.edit().putBoolean("is_detailed_budget_enabled", it).apply()
                        }
                    )
                    SwitchPreference(
                        title = "日历预算底色",
                        summary = "未超支绿，超支红；开启日历热力背景时隐藏",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Date, Color(0xFF24B54B)) },
                        checked = showBudgetDates,
                        onCheckedChange = {
                            showBudgetDates = it
                            prefs.edit().putBoolean(MonthlyBudget.KEY_RECORD_DATE_BACKGROUND, it).apply()
                        }
                    )
                    SwitchPreference(
                        title = "记账页显示预算卡片",
                        summary = "在农历下方显示所选日期的预算进度",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Widget, Color(0xFF2F7BFF)) },
                        checked = showBudgetCard,
                        onCheckedChange = {
                            showBudgetCard = it
                            prefs.edit().putBoolean(MonthlyBudget.KEY_RECORD_CARD, it).apply()
                        }
                    )
                }
            }

            if (isBudgetEnabled) {
                item {
                    SmallTitle(
                        text = if (isDetailedEnabled) {
                            "分类月预算 · 合计 ¥${String.format(Locale.US, "%.2f", effectiveMonthly)}"
                        } else {
                            "月度总预算 · 日均 ¥${String.format(Locale.US, "%.2f", dailyAvg)}"
                        }
                    )
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!isDetailedEnabled) {
                                TextField(
                                    value = monthlyText,
                                    onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) monthlyText = it },
                                    label = "每月总预算 (¥)",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                categories.forEach { cat ->
                                    TextField(
                                        value = categoryMap[cat] ?: "",
                                        onValueChange = { input ->
                                            if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                                categoryMap[cat] = input
                                            }
                                        },
                                        label = "$cat 月预算 (¥)",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            TextButton(
                                text = "保存预算设置",
                                onClick = {
                                    if (isDetailedEnabled) {
                                        var sum = 0f
                                        val editor = prefs.edit()
                                        categories.forEach { cat ->
                                            val v = categoryMap[cat]?.toFloatOrNull() ?: 0f
                                            editor.putFloat("budget_cat_$cat", v)
                                            sum += v
                                        }
                                        editor.putFloat("monthly_budget", sum).apply()
                                        MiuixToastHelper.showShort(context, "详细分类预算已保存\n月总额更新为: $sum")
                                        onBack()
                                    } else {
                                        val v = monthlyText.toFloatOrNull()
                                        if (v == null) {
                                            MiuixToastHelper.showShort(context, "请输入有效的金额")
                                        } else {
                                            prefs.edit().putFloat("monthly_budget", v).apply()
                                            MiuixToastHelper.showShort(context, "全局预算设置已保存")
                                            onBack()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// 6. WebdavSettingsActivity
// =====================================================================
object MiuixWebdavEntry {
    @JvmStatic
    fun attach(activity: ComponentActivity) {
        activity.setContent {
            MiuixSeamlessPage(activity = activity) { controller ->
                MiuixWebdavScreen(activity = activity, onBack = { controller.dismiss() })
            }
        }
    }
}

@Composable
internal fun MiuixWebdavScreen(activity: ComponentActivity, onBack: () -> Unit) {
    val prefs = remember { activity.getSharedPreferences("webdav_prefs", Context.MODE_PRIVATE) }
    var url by remember { mutableStateOf(prefs.getString("webdav_url", "") ?: "") }
    var username by remember { mutableStateOf(prefs.getString("webdav_username", "") ?: "") }
    var password by remember { mutableStateOf(com.example.budgetapp.util.SecretStore.getSecret(activity, "webdav_prefs", "webdav_password")) }
    var autoSync by remember { mutableStateOf(prefs.getBoolean("webdav_auto_sync", false)) }
    var lastBackupTime by remember { mutableStateOf(prefs.getLong("webdav_last_backup_time", 0L)) }
    var isUploading by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var showSyncConfirm by remember { mutableStateOf(false) }

    val lastBackupLabel = remember(lastBackupTime) {
        if (lastBackupTime == 0L) "暂无备份记录" else {
            val diffMin = (System.currentTimeMillis() - lastBackupTime) / (1000L * 60)
            when {
                diffMin < 1 -> "上次备份：刚刚"
                diffMin < 60 -> "上次备份：$diffMin 分钟前"
                diffMin < 1440 -> "上次备份：${diffMin / 60} 小时前"
                else -> "上次备份：${diffMin / 1440} 天前"
            }
        }
    }

    MiuixSubPageScaffold(title = "WebDAV 云端备份", onBack = onBack) { paddingValues, listState ->
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "服务器配置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextField(
                            value = url,
                            onValueChange = { url = it },
                            label = "WebDAV 服务器地址",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            text = "一键填入坚果云地址",
                            onClick = {
                                url = "https://dav.jianguoyun.com/dav/"
                                MiuixToastHelper.showShort(activity, "已填入坚果云地址，请填写邮箱和应用密码")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "用户名",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = password,
                            onValueChange = { password = it },
                            label = "应用密码",
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            text = "保存配置",
                            onClick = {
                                if (url.isBlank() || username.isBlank() || password.isBlank()) {
                                    MiuixToastHelper.showShort(activity, "请填写完整配置信息")
                                } else {
                                    val encPwd = com.example.budgetapp.util.SecretStore.encrypt(activity, password.trim())
                                    if (encPwd.isEmpty()) {
                                        MiuixToastHelper.showShort(activity, "密码加密失败，未能保存 WebDAV 配置")
                                    } else {
                                        prefs.edit()
                                            .putString("webdav_url", url.trim())
                                            .putString("webdav_username", username.trim())
                                            .putString("webdav_password", encPwd)
                                            .putBoolean("webdav_auto_sync", autoSync)
                                            .apply()
                                        val tip = if (url.trim().lowercase(java.util.Locale.ROOT).startsWith("http://")) {
                                            "WebDAV 配置已保存（建议改用 https:// 以保护隐私）"
                                        } else {
                                            "WebDAV 配置已保存"
                                        }
                                        MiuixToastHelper.showShort(activity, tip)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "同步选项")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "自动同步",
                        summary = "记账或资产变动后静默上传到 WebDAV",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.UploadCloud, Color(0xFF2F7BFF)) },
                        checked = autoSync,
                        onCheckedChange = {
                            autoSync = it
                            prefs.edit().putBoolean("webdav_auto_sync", it).apply()
                        }
                    )
                    ArrowPreference(
                        title = "备份状态",
                        summary = lastBackupLabel,
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Info, Color(0xFF6B7280)) },
                        onClick = {}
                    )
                }
            }

            item {
                SmallTitle(text = "手动操作")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = if (isUploading) "打包上传中..." else "上传数据到云端",
                            enabled = !isUploading && !isSyncing,
                            onClick = {
                                if (url.isBlank() || username.isBlank() || password.isBlank()) {
                                    MiuixToastHelper.showShort(activity, "请先填写并保存 WebDAV 配置")
                                    return@TextButton
                                }
                                isUploading = true
                                val u = url.trim(); val usr = username.trim(); val pwd = password.trim()
                                Thread {
                                    try {
                                        val db = AppDatabase.getDatabase(activity.applicationContext)
                                        val txs = db.transactionDao().getAllTransactionsSync()
                                        val assets = db.assetAccountDao().getAllAssetsSync()
                                        val goals = db.goalDao().getAllGoalsSync()
                                        com.example.budgetapp.BackupManager.uploadToWebDAV(activity, u, usr, pwd, txs, assets, goals)
                                        activity.runOnUiThread {
                                            val now = System.currentTimeMillis()
                                            prefs.edit().putLong("webdav_last_backup_time", now).apply()
                                            lastBackupTime = now
                                            isUploading = false
                                            MiuixToastHelper.showLong(activity, "✅ 备份数据已成功上传至 WebDAV！")
                                        }
                                    } catch (e: Exception) {
                                        activity.runOnUiThread {
                                            isUploading = false
                                            MiuixToastHelper.showLong(activity, "❌ 上传失败: ${e.message}")
                                        }
                                    }
                                }.start()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        TextButton(
                            text = if (isSyncing) "下载同步中..." else "从云端同步覆盖本地",
                            enabled = !isUploading && !isSyncing,
                            onClick = {
                                if (url.isBlank() || username.isBlank() || password.isBlank()) {
                                    MiuixToastHelper.showShort(activity, "请先填写并保存 WebDAV 配置")
                                } else {
                                    showSyncConfirm = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        val confirmWebDavSync: () -> Unit = {
            showSyncConfirm = false
            isSyncing = true
            val u = url.trim(); val usr = username.trim(); val pwd = password.trim()
            Thread {
                try {
                    val data = com.example.budgetapp.BackupManager.downloadFromWebDAV(activity, u, usr, pwd)
                    com.example.budgetapp.BackupManager.restoreWebDavReplaceSync(activity, data)
                    activity.runOnUiThread {
                        isSyncing = false
                        MiuixToastHelper.showLong(activity, "✅ 数据同步成功！请重新启动应用使设置生效。")
                    }
                } catch (e: Exception) {
                    activity.runOnUiThread {
                        isSyncing = false
                        MiuixToastHelper.showLong(activity, "❌ 同步失败: ${e.message}")
                    }
                }
            }.start()
        }
        if (MiuixTheme.isCoui) {
            CouiConfirmDialog(
                visible = showSyncConfirm,
                title = "同步数据确认",
                message = "将用 WebDAV 数据覆盖本地全部账单、资产和分类设置，继续吗？",
                confirmText = "确认同步",
                cancelText = "取消",
                isDestructive = true,
                onConfirm = confirmWebDavSync,
                onDismissRequest = { showSyncConfirm = false }
            )
        } else {
            WindowDialog(
                show = showSyncConfirm,
                title = "同步数据确认",
                summary = "将用 WebDAV 数据覆盖本地全部账单、资产和分类设置，继续吗？",
                onDismissRequest = { showSyncConfirm = false }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showSyncConfirm = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认同步",
                        onClick = confirmWebDavSync,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
        }
    }
}
