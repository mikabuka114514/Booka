package com.example.budgetapp.miuix

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.example.budgetapp.R
import com.example.budgetapp.aa.AaQuickRecordHelper
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.assets.AssetAccountSortRules
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Goal
import com.example.budgetapp.database.LedgerEntity
import com.example.budgetapp.miuix.assets.AssetSortDialog
import com.example.budgetapp.miuix.assets.AssetsTabState
import com.example.budgetapp.miuix.details.DetailsFilterState
import com.example.budgetapp.miuix.details.DetailsTabState
import com.example.budgetapp.miuix.record.CalendarDateSelection
import com.example.budgetapp.miuix.record.CalendarMode
import com.example.budgetapp.miuix.record.MiuixRecordTabState
import com.example.budgetapp.miuix.record.YearStage
import com.example.budgetapp.ui.AiChatDialogActivity
import com.example.budgetapp.ui.BudgetHistoryActivity
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.QuickAddButtonPlacement
import com.example.budgetapp.util.RecordEntryGesturePrefs
import com.example.budgetapp.util.TopBarIconItem
import com.example.budgetapp.util.TopBarIconPage
import com.example.budgetapp.util.TopBarIconPrefs
import com.example.budgetapp.util.TopBarPageState
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.Sort2
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import java.time.ZoneId

/** 主壳持有的各 Tab 状态，供被拖到其他板块的顶栏按钮在原页面之外也能正常触发对应动作。 */
class MiuixTopBarPeerStates(
    val recordState: MiuixRecordTabState,
    val assetsState: AssetsTabState,
    val detailsState: DetailsTabState,
    val openRecordTab: () -> Unit = {}
)

val LocalMiuixTopBarPeerStates = compositionLocalOf<MiuixTopBarPeerStates?> { null }

/**
 * 顶栏按钮动作宿主：统一处理所有可自定义顶栏按钮的点击与弹窗/弹窗锚点，
 * 这样按钮被拖到其他板块页面后，仍然执行原本的动作。
 */
class MiuixTopBarActionHost internal constructor(
    internal val filterAnchor: GlassPopupAnchor,
    internal val budgetAddAnchor: GlassPopupAnchor,
    internal val assetsAddAnchor: GlassPopupAnchor
) {
    internal lateinit var context: Context
    internal lateinit var hostView: View
    internal lateinit var viewModel: FinanceViewModel
    internal lateinit var recordState: MiuixRecordTabState
    internal lateinit var assetsState: AssetsTabState
    internal lateinit var detailsState: DetailsTabState
    internal lateinit var fallbackOverflowAnchor: GlassPopupAnchor
    internal lateinit var page: TopBarIconPage
    internal var openRecordTab: () -> Unit = {}
    internal var backdrop: LayerBackdrop? = null
    internal var ledgers: List<LedgerEntity> = emptyList()
    internal var accounts: List<AssetAccount> = emptyList()
    internal var budgetAddGoalVisible: Boolean = true
    private var appPrefs: android.content.SharedPreferences? = null
    private var assetPrefs: android.content.SharedPreferences? = null
    internal var state: TopBarPageState = TopBarPageState(emptyList(), emptySet())

    var showFilterMenu by mutableStateOf(false)
        internal set
    var filterMenuFromOverflow by mutableStateOf(false)
        internal set
    var showBudgetAddMenu by mutableStateOf(false)
        internal set
    var budgetAddMenuFromOverflow by mutableStateOf(false)
        internal set
    var showAssetsAddMenu by mutableStateOf(false)
        internal set
    var assetsAddMenuFromOverflow by mutableStateOf(false)
        internal set
    var showAssetSortDialog by mutableStateOf(false)
        internal set

    internal fun bind(
        context: Context,
        hostView: View,
        viewModel: FinanceViewModel,
        recordState: MiuixRecordTabState,
        assetsState: AssetsTabState,
        detailsState: DetailsTabState,
        fallbackOverflowAnchor: GlassPopupAnchor,
        backdrop: LayerBackdrop?,
        ledgers: List<LedgerEntity>,
        accounts: List<AssetAccount>,
        budgetAddGoalVisible: Boolean,
        page: TopBarIconPage,
        openRecordTab: () -> Unit
    ) {
        this.context = context
        this.hostView = hostView
        this.viewModel = viewModel
        this.recordState = recordState
        this.assetsState = assetsState
        this.detailsState = detailsState
        this.fallbackOverflowAnchor = fallbackOverflowAnchor
        this.page = page
        this.openRecordTab = openRecordTab
        this.backdrop = backdrop
        this.ledgers = ledgers
        this.accounts = accounts
        this.budgetAddGoalVisible = budgetAddGoalVisible
        this.appPrefs = context.applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        this.assetPrefs = context.applicationContext.getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE)
    }

    private fun activeAaLedger(): LedgerEntity? {
        val id = recordState.aaTakeoverLedgerId
        if (id <= 0L) return null
        return ledgers.firstOrNull { it.id == id && it.isAaMode && !it.isArchived }
    }

    internal fun labelFor(item: TopBarIconItem): String {
        if (item.id == TopBarIconPrefs.RECORD_AA_LEDGER) {
            val ledger = activeAaLedger()
            if (ledger != null) return "AA 账本「${ledger.name}」"
        }
        return item.title
    }

    internal fun isEligible(item: TopBarIconItem): Boolean = when (item.id) {
        TopBarIconPrefs.RECORD_AA_LEDGER -> activeAaLedger() != null
        TopBarIconPrefs.RECORD_QUICK_ADD -> QuickAddButtonPlacement.get(context) == QuickAddButtonPlacement.TOP_BAR
        TopBarIconPrefs.BUDGET_ADD_GOAL -> budgetAddGoalVisible
        TopBarIconPrefs.DETAILS_QUICK_RECORD ->
            appPrefs?.getBoolean("details_quick_button", true) ?: true
        else -> true
    }

    internal fun filteredAccountsForSort(): List<AssetAccount> {
        val showAllAssets = assetPrefs?.getBoolean("show_all_assets_in_total", false) ?: false
        val currentType = assetsState.currentType
        val categoryFilter = assetsState.selectedCategoryFilter
        val list = ArrayList<AssetAccount>()
        if (currentType == 0 && showAllAssets) {
            accounts.forEach { acc ->
                if (categoryFilter == "全部" || categoryFilter == acc.assetCategory) {
                    list.add(acc)
                }
            }
        } else {
            accounts.forEach { acc ->
                when {
                    currentType == 0 && (acc.type == 0 || acc.type == 3) -> {
                        if (categoryFilter == "全部" || categoryFilter == acc.assetCategory) {
                            list.add(acc)
                        }
                    }
                    currentType == 1 && (acc.type == 1 || acc.type == 4) -> list.add(acc)
                    acc.type == currentType -> list.add(acc)
                }
            }
        }
        return list
    }

    internal fun invoke(itemId: String, bounds: CardSourceBounds?, fromOverflow: Boolean) {
        when (itemId) {
            TopBarIconPrefs.RECORD_DATE_JUMP -> openRecordDateJump()
            TopBarIconPrefs.RECORD_AA_LEDGER -> {
                val ledger = activeAaLedger() ?: return
                MiuixAaLedgerActivity.startFromBounds(context, ledger.id, bounds)
            }
            TopBarIconPrefs.RECORD_QUICK_ADD -> openQuickRecordFromRecordPage()
            TopBarIconPrefs.RECORD_SETTINGS -> context.startActivity(Intent(context, SettingsActivity::class.java))

            TopBarIconPrefs.BUDGET_SETTINGS ->
                MiuixSettingsEntry.launch(context, MiuixSettingsEntry.ROUTE_BUDGET_MANAGEMENT)
            TopBarIconPrefs.BUDGET_HISTORY ->
                CardSourceBounds.startActivity(context, Intent(context, BudgetHistoryActivity::class.java), bounds)
            TopBarIconPrefs.BUDGET_ADD_GOAL -> {
                if (fromOverflow) {
                    openAddGoal()
                } else {
                    showBudgetAddMenu = true
                    budgetAddMenuFromOverflow = false
                }
            }

            TopBarIconPrefs.ASSETS_SORT -> openAssetSort()
            TopBarIconPrefs.ASSETS_SETTINGS ->
                MiuixSettingsEntry.launch(context, MiuixSettingsEntry.ROUTE_AUTO_ASSET)
            TopBarIconPrefs.ASSETS_DEPOSIT ->
                MiuixFixedDepositsActivity.startFromBounds(context, bounds)
            TopBarIconPrefs.ASSETS_TRANSFER -> {
                if (accounts.size < 2) {
                    MiuixToastHelper.showShort(context, "至少需要两个资产账户才能进行转移")
                } else {
                    MiuixAssetTransferActivity.startFromBounds(context, bounds)
                }
            }
            TopBarIconPrefs.ASSETS_ADD -> {
                if (fromOverflow) {
                    MiuixAssetEditorActivity.startForNew(context, assetsState.currentType)
                } else {
                    showAssetsAddMenu = true
                    assetsAddMenuFromOverflow = false
                }
            }

            TopBarIconPrefs.DETAILS_FILTER -> {
                showFilterMenu = true
                filterMenuFromOverflow = fromOverflow
            }
            TopBarIconPrefs.DETAILS_QUICK_RECORD -> openDetailsQuickRecord(bounds)
        }
    }

    private fun openRecordDateJump() {
        val record = recordState
        val stage = record.yearTransition.stage
        if (stage == YearStage.ENTERING || stage == YearStage.LEAVING) return
        val selected = record.dateSelection.date
        val activity = context as? Activity
        MiuixDatePickerHelper.showDatePicker(
            activity ?: context,
            selected.year,
            selected.monthValue,
            selected.dayOfMonth
        ) { y, m, d ->
            record.dateSelection = CalendarDateSelection(LocalDate.of(y, m, d))
            if (record.yearTransition.stage == YearStage.YEAR) {
                record.yearTransition.anchorMonth = record.dateSelection.date.monthValue
                record.mode = CalendarMode.MONTH
                record.yearTransition.stage = YearStage.LEAVING
            }
            if (page != TopBarIconPage.RECORD) {
                openRecordTab()
            }
        }
    }

    private fun openQuickRecordFromRecordPage() {
        recordState.openQuickRecord(recordState.dateSelection.date)
    }

    internal fun openRecordEntryLongPressAction() {
        when (RecordEntryGesturePrefs.get(context)) {
            RecordEntryGesturePrefs.ACTION_AI_CHAT -> openRecordQuickAi()
            RecordEntryGesturePrefs.ACTION_TEMPLATE -> MiuixEntryTemplateManagerActivity.start(context)
            else -> MiuixVoiceBookkeepingActivity.start(context)
        }
    }

    private fun openRecordQuickAi() {
        if (AiConfig.load(context).isEnabledAndReady) {
            HapticUtils.longPress(hostView)
            AiChatDialogActivity.launch(context)
        } else {
            MiuixToastHelper.showShort(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
        }
    }

    internal fun openDetailsQuickAi() {
        val aiCfg = AiConfig.load(context)
        if (aiCfg.isEnabledAndReady) {
            AiChatDialogActivity.launch(context)
        } else {
            MiuixToastHelper.showLong(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
        }
    }

    private fun openDetailsQuickRecord(bounds: CardSourceBounds?) {
        val quickMode = appPrefs?.getInt("quick_record_mode", 0) ?: 0
        when (quickMode) {
            1 -> MiuixRecordEditorActivity.startForNewFromBounds(context, LocalDate.now(), bounds)
            2 -> {
                val aiCfg = AiConfig.load(context)
                if (aiCfg.isEnabledAndReady) {
                    AiChatDialogActivity.launch(context)
                } else {
                    MiuixToastHelper.showLong(context, "请先在设置中启用 AI 记账，并至少填写 Base URL、API Key、文本模型。")
                }
            }
            else -> MiuixDateDetailActivity.startFromBounds(context, LocalDate.now(), bounds)
        }
    }

    internal fun openAddGoal() {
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

    private fun openAssetSort() {
        if (filteredAccountsForSort().size < 2) {
            MiuixToastHelper.showShort(context, "当前列表不足两个账户，无需排序")
        } else {
            showAssetSortDialog = true
        }
    }

    internal fun applyDetailsType(type: Int?) {
        detailsState.filter = detailsState.filter.copy(type = type)
        detailsState.pagerGeneration++
    }

    internal fun resetDetailsFilter() {
        detailsState.filter = DetailsFilterState()
        detailsState.pagerGeneration++
    }

    internal fun openAdvancedDetailsFilter() {
        val f = detailsState.filter
        MiuixModuleDialogsHelper.showDetailsFilterSheet(
            context,
            f.type,
            f.minAmount,
            f.maxAmount,
            f.category,
            f.assetName,
            f.startTime,
            f.endTime,
            f.reimburseFilter,
            f.tagFilter,
            object : MiuixModuleDialogsHelper.DetailsFilterCallback {
                override fun onApply(
                    type: Int?,
                    minAmount: Float?,
                    maxAmount: Float?,
                    category: String,
                    assetName: String,
                    startTime: Long?,
                    endTime: Long?,
                    reimburseFilter: Int?,
                    tagFilter: String?
                ) {
                    detailsState.filter = DetailsFilterState(
                        type = type,
                        minAmount = minAmount,
                        maxAmount = maxAmount,
                        category = category.trim().ifEmpty { null },
                        assetName = assetName.trim().ifEmpty { null },
                        startTime = startTime,
                        endTime = endTime,
                        reimburseFilter = reimburseFilter,
                        tagFilter = tagFilter
                    )
                    detailsState.pagerGeneration++
                }

                override fun onReset() {
                    detailsState.filter = DetailsFilterState()
                    detailsState.pagerGeneration++
                }
            }
        )
    }
}

@Composable
fun rememberMiuixTopBarActionHost(
    page: TopBarIconPage,
    viewModel: FinanceViewModel,
    fallbackOverflowAnchor: GlassPopupAnchor,
    backdrop: LayerBackdrop? = null,
    budgetAddGoalVisible: Boolean = true
): MiuixTopBarActionHost {
    val context = LocalContext.current
    val hostView = LocalView.current
    val peers = LocalMiuixTopBarPeerStates.current
    val recordState = peers?.recordState ?: remember { MiuixRecordTabState(context) }
    val assetsState = peers?.assetsState ?: remember { AssetsTabState() }
    val detailsState = peers?.detailsState ?: remember { DetailsTabState() }
    val allLedgers by viewModel.allLedgers.observeAsState(emptyList())
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val filterAnchor = rememberGlassPopupAnchor()
    val budgetAddAnchor = rememberGlassPopupAnchor()
    val assetsAddAnchor = rememberGlassPopupAnchor()
    val host = remember { MiuixTopBarActionHost(filterAnchor, budgetAddAnchor, assetsAddAnchor) }
    host.bind(
        context = context,
        hostView = hostView,
        viewModel = viewModel,
        recordState = recordState,
        assetsState = assetsState,
        detailsState = detailsState,
        fallbackOverflowAnchor = fallbackOverflowAnchor,
        backdrop = backdrop,
        ledgers = allLedgers.orEmpty(),
        accounts = allAssets.orEmpty(),
        budgetAddGoalVisible = budgetAddGoalVisible,
        page = page,
        openRecordTab = peers?.openRecordTab ?: {}
    )
    host.state = TopBarIconPrefs.rememberState(page)
    return host
}

@Composable
fun rememberTopBarItemIcon(itemId: String): ImageVector {
    return when (itemId) {
        TopBarIconPrefs.RECORD_DATE_JUMP -> ImageVector.vectorResource(R.drawable.ic_miuix_jump_previous)
        TopBarIconPrefs.RECORD_AA_LEDGER -> rememberSymbolImageVector(MiuixIcons.Symbol.Community)
        TopBarIconPrefs.RECORD_QUICK_ADD -> rememberSymbolImageVector(MiuixIcons.Symbol.Add)
        TopBarIconPrefs.RECORD_SETTINGS -> rememberSymbolImageVector(MiuixIcons.Symbol.Settings)
        TopBarIconPrefs.BUDGET_SETTINGS -> rememberSymbolImageVector(MiuixIcons.Symbol.Settings)
        TopBarIconPrefs.BUDGET_HISTORY -> rememberSymbolImageVector(MiuixIcons.Symbol.Timer)
        TopBarIconPrefs.BUDGET_ADD_GOAL -> rememberSymbolImageVector(MiuixIcons.Symbol.Add)
        TopBarIconPrefs.ASSETS_SORT -> rememberSymbolImageVector(MiuixIcons.Symbol.Sort2)
        TopBarIconPrefs.ASSETS_SETTINGS -> rememberSymbolImageVector(MiuixIcons.Symbol.Settings)
        TopBarIconPrefs.ASSETS_DEPOSIT -> rememberSymbolImageVector(MiuixIcons.Symbol.Financial)
        TopBarIconPrefs.ASSETS_TRANSFER -> rememberSymbolImageVector(MiuixIcons.Symbol.Sort1)
        TopBarIconPrefs.ASSETS_ADD -> rememberSymbolImageVector(MiuixIcons.Symbol.Add)
        TopBarIconPrefs.DETAILS_FILTER -> rememberSymbolImageVector(MiuixIcons.Symbol.Filter)
        TopBarIconPrefs.DETAILS_QUICK_RECORD -> rememberSymbolImageVector(MiuixIcons.Symbol.Add)
        else -> rememberSymbolImageVector(MiuixIcons.Symbol.Add)
    }
}

/** 在顶栏 Row 内按当前页的显示顺序渲染可见按钮（自动过滤当前条件下不可用的按钮）。 */
@Composable
fun MiuixTopBarActionItems(
    host: MiuixTopBarActionHost,
    items: List<TopBarIconItem> = host.state.visibleItems
) {
    items.forEach { item ->
        key(item.id) {
            if (host.isEligible(item)) {
                MiuixTopBarActionButton(host, item)
            }
        }
    }
}

@Composable
private fun MiuixTopBarActionButton(host: MiuixTopBarActionHost, item: TopBarIconItem) {
    val hostView = LocalView.current
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val icon = rememberTopBarItemIcon(item.id)
    val description = host.labelFor(item)
    val dispatch: () -> Unit = {
        val bounds = coords?.let {
            CardSourceBounds.fromLayoutCoordinates(it, 21f, hostView, pinSnapshotInPlace = true)
        }
        host.invoke(item.id, bounds, fromOverflow = false)
    }
    val anchorModifier: Modifier = when (item.id) {
        TopBarIconPrefs.DETAILS_FILTER -> Modifier.glassPopupAnchor(host.filterAnchor, cornerRadius = 21.dp)
        TopBarIconPrefs.BUDGET_ADD_GOAL -> Modifier.glassPopupAnchor(host.budgetAddAnchor, cornerRadius = 21.dp, floating = true)
        TopBarIconPrefs.ASSETS_ADD -> Modifier.glassPopupAnchor(host.assetsAddAnchor, cornerRadius = 21.dp, floating = true)
        else -> Modifier
    }
    val iconModifier: Modifier = if (item.id == TopBarIconPrefs.DETAILS_FILTER) {
        Modifier.glassPopupAnchorContent(host.filterAnchor)
    } else {
        Modifier
    }
    val longClickLabel: String? = when (item.id) {
        TopBarIconPrefs.RECORD_QUICK_ADD, TopBarIconPrefs.DETAILS_QUICK_RECORD -> "AI 记账"
        else -> null
    }
    val longClick: (() -> Unit)? = when (item.id) {
        TopBarIconPrefs.RECORD_QUICK_ADD -> ({ host.openRecordEntryLongPressAction() })
        TopBarIconPrefs.DETAILS_QUICK_RECORD -> ({ host.openDetailsQuickAi() })
        else -> null
    }
    Box(modifier = Modifier.onGloballyPositioned { coords = it }) {
        MiuixTopBarCircleButton(
            imageVector = icon,
            contentDescription = description,
            onClick = dispatch,
            modifier = anchorModifier,
            onLongClickLabel = longClickLabel,
            onLongClick = longClick,
            iconModifier = iconModifier
        )
    }
}

/** 将被收进「更多」菜单的隐藏按钮按当前页顺序转换为菜单项。 */
@Composable
fun rememberTopBarOverflowItems(
    host: MiuixTopBarActionHost,
    items: List<TopBarIconItem> = host.state.hiddenItems
): List<TopBarOverflowItem> {
    val result = ArrayList<TopBarOverflowItem>()
    items.forEach { item ->
        if (host.isEligible(item)) {
            key(item.id) {
                val icon = rememberTopBarItemIcon(item.id)
                result.add(
                    TopBarOverflowItem(
                        label = host.labelFor(item),
                        icon = icon,
                        onClick = { host.invoke(item.id, null, fromOverflow = true) }
                    )
                )
            }
        }
    }
    return result
}

/** 统一承载跨页面按钮所需的弹窗（筛选菜单、预算加号菜单、资产新增菜单、账户排序弹窗）。 */
@Composable
fun MiuixTopBarActionOverlay(host: MiuixTopBarActionHost) {
    val filterIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Filter)
    val addIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Add)
    val timerIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Timer)
    val settingsIcon = rememberSymbolImageVector(MiuixIcons.Symbol.Settings)

    val useFallbackForFilter = host.filterMenuFromOverflow
    Box(modifier = Modifier.fillMaxSize()) {
    GlassTransformPopup(
        show = host.showFilterMenu,
        onDismissRequest = { host.showFilterMenu = false },
        anchor = if (useFallbackForFilter) host.fallbackOverflowAnchor else host.filterAnchor,
        backdrop = host.backdrop,
        anchorContent = if (useFallbackForFilter) {
            {}
        } else {
            {
                MiuixSymbolIcon(
                    symbol = MiuixIcons.Symbol.Filter,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MiuixTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        GlassPopupItem(
            text = "全部",
            selected = host.detailsState.filter.type == null,
            onClick = {
                host.applyDetailsType(null)
                host.showFilterMenu = false
            }
        )
        GlassPopupItem(
            text = "仅支出",
            selected = host.detailsState.filter.type == 0,
            onClick = {
                host.applyDetailsType(0)
                host.showFilterMenu = false
            }
        )
        GlassPopupItem(
            text = "仅收入",
            selected = host.detailsState.filter.type == 1,
            onClick = {
                host.applyDetailsType(1)
                host.showFilterMenu = false
            }
        )
        GlassPopupItem(
            text = "高级筛选…",
            icon = filterIcon,
            onClick = {
                host.showFilterMenu = false
                host.openAdvancedDetailsFilter()
            }
        )
        GlassPopupItem(
            text = "重置筛选",
            onClick = {
                host.resetDetailsFilter()
                host.showFilterMenu = false
            }
        )
        GlassPopupItem(
            text = "效率工具箱",
            onClick = {
                host.showFilterMenu = false
                MiuixFeatureCenterActivity.start(host.context)
            }
        )
        GlassPopupItem(
            text = "设置",
            onClick = {
                host.showFilterMenu = false
                host.context.startActivity(Intent(host.context, SettingsActivity::class.java))
            }
        )
    }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    GlassTransformPopup(
        show = host.showBudgetAddMenu,
        onDismissRequest = { host.showBudgetAddMenu = false },
        anchor = if (host.budgetAddMenuFromOverflow) host.fallbackOverflowAnchor else host.budgetAddAnchor,
        backdrop = null,
        anchorContent = {}
    ) {
        GlassPopupItem(
            text = "添加目标",
            icon = addIcon,
            onClick = {
                host.showBudgetAddMenu = false
                host.openAddGoal()
            }
        )
        GlassPopupItem(
            text = "预算历史",
            icon = timerIcon,
            onClick = {
                host.showBudgetAddMenu = false
                host.context.startActivity(Intent(host.context, BudgetHistoryActivity::class.java))
            }
        )
        GlassPopupItem(
            text = "预算管理设置",
            icon = settingsIcon,
            onClick = {
                host.showBudgetAddMenu = false
                MiuixSettingsEntry.launch(host.context, MiuixSettingsEntry.ROUTE_BUDGET_MANAGEMENT)
            }
        )
    }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    GlassTransformPopup(
        show = host.showAssetsAddMenu,
        onDismissRequest = { host.showAssetsAddMenu = false },
        anchor = if (host.assetsAddMenuFromOverflow) host.fallbackOverflowAnchor else host.assetsAddAnchor,
        backdrop = null,
        anchorContent = {}
    ) {
        GlassPopupItem(
            text = "新增资产",
            icon = addIcon,
            onClick = {
                host.showAssetsAddMenu = false
                MiuixAssetEditorActivity.startForNew(host.context, host.assetsState.currentType)
            }
        )
    }
    }

    AssetSortDialog(
        show = host.showAssetSortDialog,
        accounts = host.filteredAccountsForSort(),
        onDismiss = { host.showAssetSortDialog = false },
        onConfirm = { ordered ->
            val merged = AssetAccountSortRules.mergeVisibleOrder(host.accounts, ordered)
            for (index in merged.indices) {
                merged[index].sortOrder = index
            }
            host.viewModel.updateAssetSortOrders(merged)
            host.showAssetSortDialog = false
            MiuixToastHelper.showShort(host.context, "账户排序已保存")
        }
    )
}