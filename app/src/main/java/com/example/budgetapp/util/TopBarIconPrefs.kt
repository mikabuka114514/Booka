package com.example.budgetapp.util

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 主页面（底栏大板块）顶栏图标偏好。
 *
 * 每个图标默认属于它的原页面（[TopBarIconItem.homePage]），但用户可以在设置中把它拖到其他板块，
 * 也可以在同一板块内调整顺序。顺序是一份全量全局顺序，各页按自己的分配关系筛选后渲染。
 * 关闭某项后，该图标会收进当前所属页面右上角的「更多」菜单中。
 */
enum class TopBarIconPage(val key: String, val title: String) {
    RECORD("record", "记账"),
    BUDGET("budget", "预算"),
    ASSETS("assets", "资产"),
    DETAILS("details", "明细"),
    STATS("stats", "统计")
}

data class TopBarIconItem(
    val id: String,
    val homePage: TopBarIconPage,
    val title: String,
    val summary: String
)

data class TopBarPageState(
    val orderedItems: List<TopBarIconItem>,
    val hiddenIds: Set<String>
) {
    fun isShown(id: String): Boolean = id !in hiddenIds
    val visibleItems: List<TopBarIconItem> get() = orderedItems.filter { it.id !in hiddenIds }
    val hiddenItems: List<TopBarIconItem> get() = orderedItems.filter { it.id in hiddenIds }
}

data class TopBarAllState(
    val orderedItems: List<TopBarIconItem>,
    val pageById: Map<String, TopBarIconPage>,
    val hiddenIds: Set<String>
) {
    fun assignedPage(item: TopBarIconItem): TopBarIconPage = pageById[item.id] ?: item.homePage
    fun itemsForPage(page: TopBarIconPage): List<TopBarIconItem> =
        orderedItems.filter { assignedPage(it) == page }
    fun isShown(id: String): Boolean = id !in hiddenIds
}

object TopBarIconPrefs {
    private const val PREFS_NAME = "top_bar_icon_prefs"
    private const val ORDER_KEY = "all_order"

    // 记账（首页）
    const val RECORD_DATE_JUMP = "record_date_jump"
    const val RECORD_AA_LEDGER = "record_aa_ledger"
    const val RECORD_QUICK_ADD = "record_quick_add"
    const val RECORD_SETTINGS = "record_settings"

    // 资产
    const val ASSETS_SORT = "assets_sort"
    const val ASSETS_SETTINGS = "assets_settings"
    const val ASSETS_DEPOSIT = "assets_deposit"
    const val ASSETS_TRANSFER = "assets_transfer"
    const val ASSETS_ADD = "assets_add"

    // 明细
    const val DETAILS_FILTER = "details_filter"
    const val DETAILS_QUICK_RECORD = "details_quick_record"

    // 预算
    const val BUDGET_SETTINGS = "budget_settings"
    const val BUDGET_HISTORY = "budget_history"
    const val BUDGET_ADD_GOAL = "budget_add_goal"

    // 统计
    const val STATS_SECTIONS = "stats_sections"
    const val STATS_TOOLS = "stats_tools"

    val pageItems: Map<TopBarIconPage, List<TopBarIconItem>> = linkedMapOf(
        TopBarIconPage.RECORD to listOf(
            TopBarIconItem(RECORD_DATE_JUMP, TopBarIconPage.RECORD, "跳转到日期", "快速跳转到指定日期"),
            TopBarIconItem(RECORD_AA_LEDGER, TopBarIconPage.RECORD, "AA 账本入口", "仅在当前为 AA 账本时显示"),
            TopBarIconItem(RECORD_QUICK_ADD, TopBarIconPage.RECORD, "记一笔", "仅在「记账加号按钮位置」设为顶栏右上角时显示"),
            TopBarIconItem(RECORD_SETTINGS, TopBarIconPage.RECORD, "设置", "收起后仍可通过「更多 → 更多设置」进入")
        ),
        TopBarIconPage.BUDGET to listOf(
            TopBarIconItem(BUDGET_SETTINGS, TopBarIconPage.BUDGET, "预算管理设置", "设置月度预算与分类预算金额"),
            TopBarIconItem(BUDGET_HISTORY, TopBarIconPage.BUDGET, "预算历史", "查看过往月份的预算记录"),
            TopBarIconItem(BUDGET_ADD_GOAL, TopBarIconPage.BUDGET, "添加目标", "添加预算入口（含添加目标、预算历史与预算管理设置）")
        ),
        TopBarIconPage.ASSETS to listOf(
            TopBarIconItem(ASSETS_SORT, TopBarIconPage.ASSETS, "账户排序", "调整账户在列表中的显示顺序"),
            TopBarIconItem(ASSETS_SETTINGS, TopBarIconPage.ASSETS, "资产设置", "自动资产与快捷记账记忆设置"),
            TopBarIconItem(ASSETS_DEPOSIT, TopBarIconPage.ASSETS, "定期存款", "查看与管理定期存款"),
            TopBarIconItem(ASSETS_TRANSFER, TopBarIconPage.ASSETS, "资产转移", "在资产账户之间转移余额"),
            TopBarIconItem(ASSETS_ADD, TopBarIconPage.ASSETS, "新增资产", "新建资产或负债账户")
        ),
        TopBarIconPage.DETAILS to listOf(
            TopBarIconItem(DETAILS_FILTER, TopBarIconPage.DETAILS, "筛选", "筛选明细的类型、分类、金额与时间范围"),
            TopBarIconItem(DETAILS_QUICK_RECORD, TopBarIconPage.DETAILS, "快捷记账", "仅在开启「明细模块快捷记账按钮」时显示")
        ),
        TopBarIconPage.STATS to listOf(
            TopBarIconItem(STATS_SECTIONS, TopBarIconPage.STATS, "管理统计板块", "自定义统计页展示的模块与顺序"),
            TopBarIconItem(STATS_TOOLS, TopBarIconPage.STATS, "效率工具箱", "记账模板、批量编辑、报销单、财务体检报告等实用工具")
        )
    )

    val allItems: List<TopBarIconItem> = buildList {
        TopBarIconPage.values().forEach { page -> pageItems[page].orEmpty().forEach { add(it) } }
    }

    private val itemById: Map<String, TopBarIconItem> = allItems.associateBy { it.id }
    private val pageByKey: Map<String, TopBarIconPage> = TopBarIconPage.values().associateBy { it.key }

    private fun sharedPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun shownKey(itemId: String): String = "shown_$itemId"

    private fun pageKey(itemId: String): String = "page_$itemId"

    fun isShown(context: Context, itemId: String): Boolean =
        sharedPrefs(context).getBoolean(shownKey(itemId), true)

    fun setShown(context: Context, itemId: String, shown: Boolean) {
        sharedPrefs(context).edit().putBoolean(shownKey(itemId), shown).apply()
    }

    fun assignedPage(context: Context, item: TopBarIconItem): TopBarIconPage {
        val stored = sharedPrefs(context).getString(pageKey(item.id), null)
        return pageByKey[stored] ?: item.homePage
    }

    /** 全局顺序（所有板块的按钮统一排序，未保存过顺序时按默认板块顺序展开）。 */
    fun allOrderedItems(context: Context): List<TopBarIconItem> {
        val stored = sharedPrefs(context).getString(ORDER_KEY, null)
        if (stored.isNullOrBlank()) return allItems
        val result = ArrayList<TopBarIconItem>(allItems.size)
        stored.split(',').forEach { id ->
            val item = itemById[id] ?: return@forEach
            if (result.none { it.id == id }) result.add(item)
        }
        allItems.forEach { item ->
            if (result.none { it.id == item.id }) result.add(item)
        }
        return result
    }

    /** 某一板块当前分配到的按钮（按全局顺序过滤）。 */
    fun itemsForPage(context: Context, page: TopBarIconPage): List<TopBarIconItem> =
        allOrderedItems(context).filter { assignedPage(context, it) == page }

    fun hiddenIds(context: Context, page: TopBarIconPage): Set<String> =
        itemsForPage(context, page)
            .map { it.id }
            .filterNot { isShown(context, it) }
            .toSet()

    fun hiddenCount(context: Context): Int =
        allItems.count { !isShown(context, it.id) }

    /**
     * 保存拖拽后的完整布局：[orderedIds] 是全局按钮顺序，[pageById] 是每个按钮当前所属板块。
     */
    fun setLayout(
        context: Context,
        orderedIds: List<String>,
        pageById: Map<String, TopBarIconPage>
    ) {
        val editor = sharedPrefs(context).edit()
        val validOrder = orderedIds.filter { it in itemById }
        editor.putString(ORDER_KEY, validOrder.joinToString(","))
        allItems.forEach { item ->
            val target = pageById[item.id] ?: item.homePage
            if (target == item.homePage) {
                editor.remove(pageKey(item.id))
            } else {
                editor.putString(pageKey(item.id), target.key)
            }
        }
        editor.apply()
    }

    fun resetAll(context: Context) {
        sharedPrefs(context).edit().clear().apply()
    }

    /** 组合内订阅偏好变化（开关、全局顺序与所属板块），返回该页面的顶栏图标状态。 */
    @Composable
    fun rememberState(page: TopBarIconPage): TopBarPageState {
        val context = LocalContext.current
        val prefs = remember(context) { sharedPrefs(context) }
        var version by remember { mutableIntStateOf(0) }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return remember(version, page) {
            val items = itemsForPage(context, page)
            TopBarPageState(
                orderedItems = items,
                hiddenIds = items.filterNot { isShown(context, it.id) }.map { it.id }.toSet()
            )
        }
    }

    /** 设置页使用：全局订阅所有按钮的顺序、所属板块与开关状态。 */
    @Composable
    fun rememberAllState(): TopBarAllState {
        val context = LocalContext.current
        val prefs = remember(context) { sharedPrefs(context) }
        var version by remember { mutableIntStateOf(0) }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return remember(version) {
            val ordered = allOrderedItems(context)
            TopBarAllState(
                orderedItems = ordered,
                pageById = ordered.associate { it.id to assignedPage(context, it) },
                hiddenIds = ordered.filterNot { isShown(context, it.id) }.map { it.id }.toSet()
            )
        }
    }
}