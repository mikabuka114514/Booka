package com.example.budgetapp.miuix.budget

import androidx.compose.runtime.DisposableEffect
import com.example.budgetapp.ai.AiBudgetAdvisor
import com.example.budgetapp.ai.AiConfig
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.Goal
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.budgetapp.miuix.CardSourceBounds
import com.example.budgetapp.miuix.FinanceColors
import com.example.budgetapp.miuix.LocalMiuixBackdrop
import com.example.budgetapp.miuix.LocalMiuixInRootScaffold
import com.example.budgetapp.miuix.MiuixDialogHelper
import com.example.budgetapp.miuix.MiuixModuleDialogsHelper
import com.example.budgetapp.miuix.MiuixSlidingTabRow
import com.example.budgetapp.miuix.MiuixTopBarActionEdgePadding
import com.example.budgetapp.miuix.MiuixTopBarActionSpacing
import com.example.budgetapp.miuix.MiuixTopBarCircleButton
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TopBarOverflowItem
import com.example.budgetapp.miuix.TopBarOverflowPopup
import com.example.budgetapp.miuix.rememberOs4EdgeStroke
import com.example.budgetapp.miuix.rememberSymbolImageVector
import com.example.budgetapp.ui.BudgetHistoryActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.viewmodel.FinanceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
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
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.example.budgetapp.miuix.scrollEdgeHaptic
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@Composable
fun MiuixBudgetPage(
    viewModel: FinanceViewModel,
    bottomClearance: Dp,
    refreshTick: Int
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember(context) { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    var prefsRevision by remember { mutableIntStateOf(0) }

    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    val allGoals by viewModel.allGoals.observeAsState(emptyList())
    val today = remember(refreshTick) { LocalDate.now() }

    val isDetailedEnabled = remember(refreshTick, prefsRevision) {
        prefs.getBoolean("is_detailed_budget_enabled", false)
    }
    val expenseCategories = remember(refreshTick, prefsRevision, isDetailedEnabled) {
        if (isDetailedEnabled) CategoryManager.getExpenseCategories(context) else emptyList()
    }
    val monthlyBudget = remember(refreshTick, prefsRevision, isDetailedEnabled, expenseCategories, today) {
        if (isDetailedEnabled) {
            expenseCategories.sumOf { prefs.getFloat("budget_cat_$it", 0f).toDouble() }
        } else {
            val defaultBudget = prefs.getFloat("monthly_budget", 0f)
            val monthKey = "budget_${today.year}_${today.monthValue}"
            prefs.getFloat(monthKey, defaultBudget).toDouble()
        }
    }

    LaunchedEffect(monthlyBudget) {
        if (monthlyBudget > 0.0 && prefs.getLong("budget_start_time", 0L) == 0L) {
            prefs.edit().putLong("budget_start_time", System.currentTimeMillis()).apply()
        }
    }

    // 预算汇总/分类预算/结余分配都是对整本账单的 O(n) 计算：放到后台线程（produceState + Dispatchers.Default）
    // 执行，避免主线程在大账本上每次记账后重复计算造成掉帧；输入不变时不会重复计算。
    val headerSummary by produceState(
        initialValue = BudgetCalculator.calculateMonthHeader(emptyList(), monthlyBudget, today),
        allTransactions, monthlyBudget, today
    ) {
        value = withContext(Dispatchers.Default) {
            BudgetCalculator.calculateMonthHeader(allTransactions.orEmpty(), monthlyBudget, today)
        }
    }
    val categoryBudgets by produceState(
        initialValue = emptyList<CategoryBudgetItem>(),
        allTransactions, expenseCategories, isDetailedEnabled, prefsRevision, today
    ) {
        value = if (!isDetailedEnabled) emptyList() else withContext(Dispatchers.Default) {
            BudgetCalculator.calculateCategoryBudgets(
                transactions = allTransactions.orEmpty(),
                expenseCategories = expenseCategories,
                limitProvider = { cat -> prefs.getFloat("budget_cat_$cat", 0f) },
                today = today
            )
        }
    }
    val activeGoals = remember(allGoals) {
        allGoals.orEmpty().filter { !it.isFinished }
    }
    val surplusAllocations by produceState(
        initialValue = emptyMap<Int, Double>(),
        activeGoals, allTransactions, prefsRevision, today
    ) {
        value = withContext(Dispatchers.Default) {
            val defaultBudget = prefs.getFloat("monthly_budget", 0f)
            val startTs = prefs.getLong("budget_start_time", 0L).takeIf { it > 0L }
            BudgetCalculator.allocateSurplusToGoals(
                activeGoals = activeGoals,
                allTransactions = allTransactions.orEmpty(),
                defaultMonthlyBudget = defaultBudget,
                monthBudgetProvider = { y, m -> prefs.getFloat("budget_${y}_$m", defaultBudget) },
                budgetStartTimeMillis = startTs,
                today = today
            )
        }
    }

    val initialTab = remember(isDetailedEnabled) {
        if (isDetailedEnabled) prefs.getInt("last_budget_tab", 0).coerceIn(0, 1) else 0
    }
    val pagerState = rememberPagerState(initialPage = initialTab, pageCount = { if (isDetailedEnabled) 2 else 1 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage, isDetailedEnabled) {
        if (isDetailedEnabled) {
            prefs.edit().putInt("last_budget_tab", pagerState.currentPage).apply()
        }
    }

    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val bgColor = MiuixTheme.colorScheme.background
    val tabBackdrop = rememberLayerBackdrop(backgroundColor = bgColor)

    val openSetMonthBudget = {
        if (isDetailedEnabled) {
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "开启详细预算时，请在右上角「预算管理设置」中修改分类金额")
        } else {
            val defaultBudget = prefs.getFloat("monthly_budget", 0f)
            val monthKey = "budget_${today.year}_${today.monthValue}"
            val currentMonthBudget = prefs.getFloat(monthKey, defaultBudget)
            MiuixModuleDialogsHelper.showBudgetAmountDialog(
                context,
                "设置 ${today.year}年${today.monthValue}月 预算",
                currentMonthBudget,
                false,
                object : MiuixModuleDialogsHelper.BudgetAmountCallback {
                    override fun onSave(newBudget: Float) {
                        prefs.edit().putFloat(monthKey, newBudget).apply()
                        if (prefs.getLong("budget_start_time", 0L) == 0L) {
                            prefs.edit().putLong("budget_start_time", System.currentTimeMillis()).apply()
                        }
                        prefsRevision++
                    }
                }
            )
        }
    }

    val openAddGoal = {
        MiuixModuleDialogsHelper.showAddGoalDialog(
            context,
            object : MiuixModuleDialogsHelper.AddGoalCallback {
                override fun onSave(name: String, targetAmount: Double) {
                    val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    viewModel.insertGoal(Goal(name, targetAmount, 0.0, false, startOfDay))
                }
            }
        )
    }

    val openEditGoal: (Goal) -> Unit = { goal ->
        MiuixModuleDialogsHelper.showEditGoalDialog(
            context,
            goal.name,
            goal.targetAmount,
            goal.savedAmount,
            goal.isPriority,
            object : MiuixModuleDialogsHelper.EditGoalCallback {
                override fun onUpdate(name: String, targetAmount: Double, savedAmount: Double, isPriority: Boolean) {
                    goal.name = name
                    goal.targetAmount = targetAmount
                    goal.savedAmount = savedAmount
                    if (isPriority) {
                        viewModel.setPriorityGoal(goal)
                    } else {
                        goal.isPriority = false
                        viewModel.updateGoal(goal)
                    }
                }

                override fun onFinishGoal() {
                    goal.isFinished = true
                    goal.finishedDate = System.currentTimeMillis()
                    goal.isPriority = false
                    viewModel.updateGoal(goal)
                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "🎉 目标已完成！已归档至历史记录")
                }

                override fun onDeleteGoal() {
                    val act = context as? Activity ?: return
                    MiuixDialogHelper.showConfirmDialog(
                        act,
                        "删除目标",
                        "确定要删除“${goal.name}”这个目标吗？\n删除后进度数据将无法找回。",
                        "删除",
                        "取消",
                        true
                    ) {
                        viewModel.deleteGoal(goal)
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "已删除目标")
                    }
                }
            }
        )
    }

    val addAnchor = rememberGlassPopupAnchor()
    var showAddMenu by remember { mutableStateOf(false) }
    val addIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Add)
    val timerIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Timer)
    val settingsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Settings)
    val topBarState = TopBarIconPrefs.rememberState(TopBarIconPage.BUDGET)
    val overflowAnchor = rememberGlassPopupAnchor()
    var showOverflowMenu by remember { mutableStateOf(false) }
    val openBudgetManagement: () -> Unit = {
        HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
        com.example.budgetapp.miuix.MiuixSettingsEntry.launch(
            context,
            com.example.budgetapp.miuix.MiuixSettingsEntry.ROUTE_BUDGET_MANAGEMENT
        )
    }
    val openBudgetHistory: (CardSourceBounds?) -> Unit = { bounds ->
        HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
        CardSourceBounds.startActivity(context, Intent(context, BudgetHistoryActivity::class.java), bounds)
    }
    val addGoalIconVisible = !isDetailedEnabled || pagerState.currentPage == 1
    val budgetOverflowItems = buildList {
        topBarState.hiddenItems.forEach { iconItem ->
            when (iconItem.id) {
                TopBarIconPrefs.BUDGET_SETTINGS -> add(
                    TopBarOverflowItem(label = "预算管理设置", icon = settingsIcon, onClick = openBudgetManagement)
                )
                TopBarIconPrefs.BUDGET_HISTORY -> add(
                    TopBarOverflowItem(label = "预算历史", icon = timerIcon) { openBudgetHistory(null) }
                )
                TopBarIconPrefs.BUDGET_ADD_GOAL -> {
                    if (addGoalIconVisible) {
                        add(TopBarOverflowItem(label = "添加目标", icon = addIcon, onClick = openAddGoal))
                    }
                }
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
                    title = "预算",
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
                                        TopBarIconPrefs.BUDGET_SETTINGS -> {
                                            MiuixTopBarCircleButton(
                                                symbol = MiuixIcons.Symbol.Settings,
                                                contentDescription = "预算管理设置",
                                                onClick = openBudgetManagement
                                            )
                                        }
                                        TopBarIconPrefs.BUDGET_HISTORY -> {
                                            var historyBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                            Box(modifier = Modifier.onGloballyPositioned { historyBtnCoords = it }) {
                                                MiuixTopBarCircleButton(
                                                    symbol = MiuixIcons.Symbol.Timer,
                                                    contentDescription = "预算历史",
                                                    onClick = {
                                                        val bounds = CardSourceBounds.fromLayoutCoordinates(historyBtnCoords, 21f, hostView, pinSnapshotInPlace = true)
                                                        openBudgetHistory(bounds)
                                                    }
                                                )
                                            }
                                        }
                                        TopBarIconPrefs.BUDGET_ADD_GOAL -> {
                                            if (addGoalIconVisible) {
                                                MiuixTopBarCircleButton(
                                                    symbol = MiuixIcons.Symbol.Add,
                                                    contentDescription = "添加目标",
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
                            }
                            if (budgetOverflowItems.isNotEmpty()) {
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
                    if (isDetailedEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding())
                        ) {
                            BudgetHeroCard(
                                summary = headerSummary,
                                onClick = openSetMonthBudget,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            MiuixSlidingTabRow(
                                tabs = listOf("详细预算", "存储目标"),
                                selectedTabIndex = pagerState.currentPage,
                                onTabSelected = { idx ->
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.weight(1f)
                            ) { page ->
                                if (page == 0) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 6.dp,
                                            bottom = bottomClearance
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (AiConfig.load(context).isEnabledAndReady &&
                                            com.example.budgetapp.ai.AiFeatureFlags.isEnabled(
                                                context,
                                                com.example.budgetapp.ai.AiFeatureFlags.Feature.BUDGET_ADVISOR
                                            ) &&
                                            (headerSummary.hasBudget || headerSummary.actualExpense > 0.001)
                                        ) {
                                            item(key = "sec_ai_budget_advisor") {
                                                BudgetAiAdvisorCard(
                                                    summary = headerSummary,
                                                    categoryItems = categoryBudgets
                                                )
                                            }
                                        }
                                        if (categoryBudgets.isEmpty()) {
                                            item {
                                                BudgetEmptyHint("暂无分类预算，在右上角「预算管理设置」中配置")
                                            }
                                        } else {
                                            items(categoryBudgets, key = { it.name }) { item ->
                                                CategoryBudgetCard(
                                                    item = item,
                                                    onClick = {
                                                        MiuixModuleDialogsHelper.showBudgetAmountDialog(
                                                            context,
                                                            "修改 ${item.name} 预算",
                                                            item.limit,
                                                            true,
                                                            object : MiuixModuleDialogsHelper.BudgetAmountCallback {
                                                                override fun onSave(newLimit: Float) {
                                                                    prefs.edit().putFloat("budget_cat_${item.name}", newLimit).apply()
                                                                    prefsRevision++
                                                                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(context, "预算已更新")
                                                                }
                                                            }
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 6.dp,
                                            bottom = bottomClearance
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (activeGoals.isEmpty()) {
                                            item {
                                                BudgetEmptyHint("暂无存储目标，点右上角 + 添加")
                                            }
                                        } else {
                                            items(activeGoals, key = { it.id }) { goal ->
                                                GoalCard(
                                                    goal = goal,
                                                    allocatedSurplus = surplusAllocations[goal.id] ?: 0.0,
                                                    onClick = { openEditGoal(goal) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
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
                                BudgetHeroCard(
                                    summary = headerSummary,
                                    onClick = openSetMonthBudget
                                )
                            }
                            item {
                                SmallTitle(
                                    text = "存储目标",
                                    insideMargin = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                )
                            }
                            if (activeGoals.isEmpty()) {
                                item {
                                    BudgetEmptyHint("暂无存储目标，点右上角 + 添加")
                                }
                            } else {
                                items(activeGoals, key = { it.id }) { goal ->
                                    GoalCard(
                                        goal = goal,
                                        allocatedSurplus = surplusAllocations[goal.id] ?: 0.0,
                                        onClick = { openEditGoal(goal) }
                                    )
                                }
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
                text = "添加目标",
                icon = addIcon,
                onClick = {
                    showAddMenu = false
                    openAddGoal()
                }
            )
            GlassPopupItem(
                text = "预算历史",
                icon = timerIcon,
                onClick = {
                    showAddMenu = false
                    context.startActivity(Intent(context, BudgetHistoryActivity::class.java))
                }
            )
            GlassPopupItem(
                text = "预算管理设置",
                icon = settingsIcon,
                onClick = {
                    showAddMenu = false
                    com.example.budgetapp.miuix.MiuixSettingsEntry.launch(
                        context,
                        com.example.budgetapp.miuix.MiuixSettingsEntry.ROUTE_BUDGET_MANAGEMENT
                    )
                }
            )
        }
        TopBarOverflowPopup(
            show = showOverflowMenu,
            onDismissRequest = { showOverflowMenu = false },
            anchor = overflowAnchor,
            items = budgetOverflowItems
        )
        }
    }
}

@Composable
private fun BudgetHeroCard(
    summary: BudgetHeaderSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hostView = LocalView.current
    val surplusText = if (!summary.hasBudget) {
        "未设置预算"
    } else {
        val sign = if (summary.monthRemaining >= 0) "+" else ""
        String.format(Locale.CHINA, "%s%.2f", sign, summary.monthRemaining)
    }
    val surplusColor = when {
        !summary.hasBudget -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        summary.monthRemaining >= 0 -> MiuixTheme.colorScheme.primary
        else -> FinanceColors.destructive
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                    onClick()
                }
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "本月结余",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Text(
                text = surplusText,
                fontSize = if (summary.hasBudget) 30.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                color = surplusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "本月预算",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", summary.monthlyBudget),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "今日可用",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = String.format(Locale.CHINA, "%.2f", summary.dailyAvailable),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryBudgetCard(
    item: CategoryBudgetItem,
    onClick: () -> Unit
) {
    val hostView = LocalView.current
    val exceeded = item.spent > item.limit
    val progress = if (item.limit > 0f) (item.spent / item.limit).toFloat().coerceIn(0f, 1f) else 0f
    val statusColor = if (exceeded) FinanceColors.destructive else FinanceColors.expenseGreen

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = String.format(Locale.CHINA, "已用 %.2f / %.2f", item.spent, item.limit),
                    fontSize = 12.5.sp,
                    color = if (exceeded) FinanceColors.destructive else MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                progress = progress,
                height = 6.dp,
                colors = ProgressIndicatorDefaults.progressIndicatorColors(foregroundColor = statusColor)
            )
        }
    }
}

@Composable
private fun GoalCard(
    goal: Goal,
    allocatedSurplus: Double,
    onClick: () -> Unit
) {
    val hostView = LocalView.current
    val finalSaved = goal.savedAmount + allocatedSurplus
    val percent = if (goal.targetAmount > 0.0) ((finalSaved / goal.targetAmount) * 100.0).toInt().coerceAtLeast(0) else 0
    val progress = if (goal.targetAmount > 0.0) (finalSaved / goal.targetAmount).toFloat().coerceIn(0f, 1f) else 0f

    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (goal.isPriority) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = goal.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$percent%",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary
                )
            }
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                progress = progress,
                height = 6.dp,
                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                    foregroundColor = MiuixTheme.colorScheme.primary
                )
            )
            Text(
                text = String.format(Locale.CHINA, "已实现 %.2f / %.2f", finalSaved, goal.targetAmount),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}

@Composable
private fun BudgetEmptyHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
private fun BudgetAiAdvisorCard(
    summary: BudgetHeaderSummary,
    categoryItems: List<CategoryBudgetItem>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val periodKey = remember {
        val now = java.time.LocalDate.now()
        String.format(java.util.Locale.US, "%04d-%02d", now.year, now.monthValue)
    }
    var adviceText by remember(periodKey) {
        mutableStateOf(AiBudgetAdvisor.getCachedAdvice(context, periodKey)?.text)
    }
    var isFresh by remember(periodKey, summary.monthlyBudget, summary.actualExpense, categoryItems.size) {
        val cached = AiBudgetAdvisor.getCachedAdvice(context, periodKey)
        mutableStateOf(AiBudgetAdvisor.isCacheFresh(cached, periodKey, summary, categoryItems))
    }
    var loading by remember(periodKey) { mutableStateOf(false) }
    var errorMsg by remember(periodKey) { mutableStateOf<String?>(null) }

    fun triggerGenerate(force: Boolean) {
        if (loading) return
        loading = true
        errorMsg = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AiBudgetAdvisor.generateAdvice(
                        context = context,
                        periodKey = periodKey,
                        summary = summary,
                        categoryItems = categoryItems,
                        forceRefresh = force
                    )
                }
            }
            loading = false
            result.onSuccess { text ->
                adviceText = text
                isFresh = true
            }.onFailure { err ->
                errorMsg = err.message?.takeIf { it.isNotBlank() } ?: "生成失败，请稍后重试"
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "AI 预算建议",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            val actionLabel = when {
                loading -> "生成中…"
                adviceText == null -> "获取建议"
                !isFresh -> "更新建议"
                else -> "重新生成"
            }
            Text(
                text = actionLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (loading) MiuixTheme.colorScheme.onSurfaceVariantSummary
                else MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !loading) {
                        triggerGenerate(force = adviceText != null)
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        when {
            !errorMsg.isNullOrBlank() -> {
                Text(
                    text = errorMsg!!,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error
                )
            }
            !adviceText.isNullOrBlank() -> {
                Text(
                    text = adviceText!!,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
            loading -> {
                Text(
                    text = "正在分析本月预算执行与分类占比…",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            else -> {
                Text(
                    text = "仅上传本月预算总额、已支出与分类汇总（不含单笔明细），点击右上角获取调整建议。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}
