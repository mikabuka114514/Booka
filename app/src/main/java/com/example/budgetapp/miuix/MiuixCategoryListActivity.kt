package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

/**
 * Full-screen Miuix page opened when tapping a slice on the stats page's expense/income pie chart.
 */
class MiuixCategoryListActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixViewStyler.applySystemBars(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val category = intent.getStringExtra(EXTRA_CATEGORY) ?: ""
        val type = intent.getIntExtra(EXTRA_TYPE, 0)
        val timeMode = intent.getIntExtra(EXTRA_TIME_MODE, 1)
        val epochDay = intent.getLongExtra(EXTRA_EPOCH_DAY, LocalDate.now().toEpochDay())
        val selectedDate = LocalDate.ofEpochDay(epochDay)
        val subCategory = intent.getStringExtra(EXTRA_SUB_CATEGORY) ?: ""
        val filterByPayer = intent.getBooleanExtra(EXTRA_FILTER_BY_PAYER, false)
        val payerFilter = intent.getStringExtra(EXTRA_PAYER_FILTER) ?: ""
        val sourceBounds = CardSourceBounds.readFromIntent(intent)
        CardSourceBounds.disableActivityTransition(this, isOpen = true)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = {
                    finish()
                    CardSourceBounds.disableActivityTransition(this@MiuixCategoryListActivity, isOpen = false)
                }
            ) { controller ->
                MiuixCategoryListScreen(
                    category = category,
                    type = type,
                    timeMode = timeMode,
                    selectedDate = selectedDate,
                    initialSubCategory = subCategory,
                    filterByPayer = filterByPayer,
                    payerFilter = payerFilter,
                    viewModel = viewModel,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_CATEGORY = "extra_category"
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_TIME_MODE = "extra_time_mode"
        const val EXTRA_EPOCH_DAY = "extra_epoch_day"
        const val EXTRA_SUB_CATEGORY = "extra_sub_category"
        const val EXTRA_FILTER_BY_PAYER = "extra_filter_by_payer"
        const val EXTRA_PAYER_FILTER = "extra_payer_filter"

        @JvmStatic
        fun start(
            context: Context,
            category: String,
            type: Int,
            timeMode: Int,
            selectedDate: LocalDate,
            subCategory: String = "",
            payerFilter: String? = null
        ) {
            val intent = Intent(context, MiuixCategoryListActivity::class.java).apply {
                putExtra(EXTRA_CATEGORY, category)
                putExtra(EXTRA_TYPE, type)
                putExtra(EXTRA_TIME_MODE, timeMode)
                putExtra(EXTRA_EPOCH_DAY, selectedDate.toEpochDay())
                if (subCategory.isNotBlank()) putExtra(EXTRA_SUB_CATEGORY, subCategory)
                if (payerFilter != null) {
                    putExtra(EXTRA_FILTER_BY_PAYER, true)
                    putExtra(EXTRA_PAYER_FILTER, payerFilter)
                }
            }
            context.startActivity(intent)
        }
    }
}

@Composable
private fun MiuixCategoryListScreen(
    category: String,
    type: Int,
    timeMode: Int,
    selectedDate: LocalDate,
    initialSubCategory: String,
    filterByPayer: Boolean,
    payerFilter: String,
    viewModel: FinanceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val allAssets by viewModel.allAssets.observeAsState(emptyList())
    val assetMap = remember(allAssets) { allAssets.associateBy { it.id } }

    val (startDate, endDate, dateRangeStr) = remember(timeMode, selectedDate) {
        when (timeMode) {
            0 -> {
                val s = LocalDate.of(selectedDate.year, 1, 1)
                val e = LocalDate.of(selectedDate.year, 12, 31)
                Triple(s, e, selectedDate.format(DateTimeFormatter.ofPattern("yyyy年")))
            }
            1 -> {
                val s = selectedDate.withDayOfMonth(1)
                val e = selectedDate.withDayOfMonth(selectedDate.lengthOfMonth())
                Triple(s, e, selectedDate.format(DateTimeFormatter.ofPattern("yyyy年MM月")))
            }
            else -> {
                val s = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val e = selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                val fmt = DateTimeFormatter.ofPattern("M.d")
                Triple(s, e, "${s.format(fmt)} - ${e.format(fmt)}")
            }
        }
    }

    // 只查询当前选中时间范围（年/月/周）内的账单，其余统计在内存中按分类过滤，避免全量加载整本账本
    val rangeZone = remember { ZoneId.systemDefault() }
    val rangeStartMs = remember(startDate) { startDate.atStartOfDay(rangeZone).toInstant().toEpochMilli() }
    val rangeEndMs = remember(endDate) { endDate.plusDays(1).atStartOfDay(rangeZone).toInstant().toEpochMilli() - 1L }
    val rangeLive = remember(rangeStartMs, rangeEndMs) { viewModel.observeTransactionsInRange(rangeStartMs, rangeEndMs) }
    val allTransactions by rangeLive.observeAsState(emptyList())

    val baseList = remember(allTransactions, category, type, startDate, endDate, filterByPayer, payerFilter) {
        allTransactions.filter { tx ->
            if (tx.excludeFromStats) return@filter false
            if (tx.type != type) return@filter false
            if (category.isNotBlank() && tx.category != category) return@filter false
            if (type == 0 && tx.category == "资产互转") return@filter false
            if (filterByPayer && tx.payerLabel?.trim().orEmpty() != payerFilter) return@filter false
            true
        }.sortedByDescending { it.date }
    }

    val subCategories = remember(baseList) {
        baseList.mapNotNull { it.subCategory?.trim()?.takeIf { s -> s.isNotBlank() } }.distinct()
    }

    // 二级分类汇总（金额/笔数），含未填写二级分类的归集项
    val subSummaries = remember(baseList) {
        baseList.groupBy { subKeyOf(it) }
            .map { (key, list) ->
                SubSummary(
                    key = key,
                    label = key.ifEmpty { "未设二级分类" },
                    amount = list.sumOf { effectiveAmount(it) },
                    count = list.size
                )
            }
            .sortedByDescending { it.amount }
    }

    var selectedSubCat by remember(initialSubCategory, category, filterByPayer, payerFilter) {
        mutableStateOf(initialSubCategory.trim().takeIf { it.isNotEmpty() })
    }
    val filteredList = remember(baseList, selectedSubCat) {
        val sub = selectedSubCat
        if (sub == null) baseList else baseList.filter { subKeyOf(it) == sub }
    }

    val totalAmount = remember(filteredList) { filteredList.sumOf { effectiveAmount(it) } }
    val avgAmount = remember(filteredList, totalAmount) {
        if (filteredList.isEmpty()) 0.0 else totalAmount / filteredList.size
    }

    val scopeTitle = buildList {
        if (category.isNotBlank()) add(category)
        if (filterByPayer) add(payerFilter.ifBlank { "未指定" })
    }.joinToString(" · ").ifBlank { if (type == 1) "全部收入" else "全部支出" }

    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val accentColor = if (type == 1) {
        Color(if (isDark) 0xFFFF6B6B else 0xFFE53935)
    } else {
        Color(if (isDark) 0xFF52D18A else 0xFF2E9E5B)
    }
    val typeLabel = if (type == 1) "收入清单" else "消费清单"
    val amountPrefix = if (type == 1) "+" else "-"

    MiuixAdaptiveScaffold(
        title = "$scopeTitle · $typeLabel",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Summary Card
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$dateRangeStr · $scopeTitle",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Text(
                                text = "共 ${filteredList.size} 笔",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = String.format(Locale.CHINA, "%s¥%.2f", amountPrefix, totalAmount),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = String.format(Locale.CHINA, "笔均 ¥%.2f", avgAmount),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            // 2. Sub-category breakdown (amount + count, clickable to filter)
            if (subSummaries.isNotEmpty()) {
                item {
                    SmallTitle(text = "二级分类")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            subSummaries.forEachIndexed { idx, item ->
                                val active = selectedSubCat == item.key
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            com.example.budgetapp.util.HapticUtils.tap(hostView)
                                            selectedSubCat = if (active) null else item.key
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.label,
                                            fontSize = 14.5.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (active) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${item.count} 笔",
                                            fontSize = 11.5.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = String.format(Locale.CHINA, "%s¥%.2f", amountPrefix, item.amount),
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentColor
                                    )
                                }
                                if (idx < subSummaries.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // 3. Sub-category filter chips (when present)
            if (subCategories.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SubCategoryChip(
                            label = "全部",
                            selected = selectedSubCat == null,
                            onClick = {
                                com.example.budgetapp.util.HapticUtils.tap(hostView)
                                selectedSubCat = null
                            }
                        )
                        subCategories.forEach { sub ->
                            SubCategoryChip(
                                label = sub,
                                selected = selectedSubCat == sub,
                                onClick = {
                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                    selectedSubCat = if (selectedSubCat == sub) null else sub
                                }
                            )
                        }
                    }
                }
            }

            // 4. Transaction list
            item {
                SmallTitle(text = if (type == 1) "收入明细" else "消费明细")
                if (filteredList.isEmpty()) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when {
                                    selectedSubCat != null -> "该二级分类下暂无记录"
                                    filterByPayer -> "该角色下暂无记录"
                                    category.isNotBlank() -> "该分类下暂无记录"
                                    else -> "暂无记录"
                                },
                                fontSize = 15.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                } else {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        filteredList.forEachIndexed { idx, tx ->
                            CategoryBillRow(
                                tx = tx,
                                asset = assetMap[tx.assetId],
                                amountPrefix = amountPrefix,
                                amountColor = accentColor,
                                onClick = {
                                    MiuixRecordEditorActivity.startForEdit(context, tx.id)
                                }
                            )
                            if (idx < filteredList.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class SubSummary(val key: String, val label: String, val amount: Double, val count: Int)

private fun subKeyOf(tx: Transaction): String = tx.subCategory?.trim().orEmpty()

private fun effectiveAmount(tx: Transaction): Double = if (tx.type == 0) tx.getEffectiveAmount() else tx.amount

@Composable
private fun SubCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current

    val chipModifier = Modifier
        .clip(RoundedCornerShape(14.dp))
        .background(
            if (selected) MiuixTheme.colorScheme.primary
            else MiuixTheme.colorScheme.surfaceContainer
        )

    Box(
        modifier = chipModifier
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CategoryBillRow(
    tx: Transaction,
    asset: AssetAccount?,
    amountPrefix: String,
    amountColor: Color,
    onClick: () -> Unit
) {
    val dateTimeText = remember(tx.date) {
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(tx.date))
    }
    val symbol = if (!tx.currencySymbol.isNullOrEmpty()) tx.currencySymbol else "¥"
    val subtitleParts = buildList {
        add(dateTimeText)
        val cleanRemark = com.example.budgetapp.util.RemarkText.stripOrderNo(tx.remark).orEmpty().trim()
        if (cleanRemark.isNotEmpty()) add(cleanRemark)
        else if (!tx.note.isNullOrBlank() && !tx.note.matches(Regex("\\d{2}-\\d{2} \\d{2}:\\d{2}"))) add(tx.note)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tx.category ?: "未分类",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tx.subCategory.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tx.subCategory,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (subtitleParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitleParts.joinToString(" · "),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = String.format(Locale.CHINA, "%s%s%.2f", amountPrefix, symbol, tx.amount),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = amountColor
            )
            if (asset != null) {
                Spacer(modifier = Modifier.height(3.dp))
                val context = LocalContext.current
                val redColor = FinanceColors.incomeRed
                val greenColor = FinanceColors.expenseGreen
                val defaultAssetColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
                val assetColor = remember(asset.colorType, asset.customColorHex, redColor, greenColor, defaultAssetColor) {
                    when (asset.colorType) {
                        1 -> redColor
                        2 -> greenColor
                        3 -> {
                            val raw = asset.customColorHex?.trim().orEmpty()
                            if (raw.isNotEmpty()) {
                                val normalized = if (raw.startsWith("#")) raw else "#$raw"
                                try {
                                    Color(android.graphics.Color.parseColor(normalized))
                                } catch (_: Exception) {
                                    defaultAssetColor
                                }
                            } else {
                                defaultAssetColor
                            }
                        }
                        else -> defaultAssetColor
                    }
                }
                val hasSvg = AssetIconHelper.hasSvgIcon(asset.svgIcon)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasSvg) {
                        AndroidView(
                            modifier = Modifier.size(14.dp).clip(CircleShape),
                            factory = { ctx -> android.widget.ImageView(ctx) },
                            update = { iv -> AssetIconHelper.bindSvgIcon(iv, asset.svgIcon) }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = asset.name,
                        fontSize = 11.sp,
                        fontWeight = if (asset.colorType != 0) FontWeight.Medium else FontWeight.Normal,
                        color = assetColor
                    )
                }
            }
        }
    }
}
