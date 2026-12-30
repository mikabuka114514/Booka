package com.example.budgetapp.miuix

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.miuix.assets.AssetPresetIcon
import com.example.budgetapp.util.AssetIconCatalog
import com.example.budgetapp.util.AssetIconHelper
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction

private val IconPickerTabEasing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

/**
 * 资产账户图标选择弹窗（Miuix 玻璃风格）。
 *
 * 交互与一木记账的资产图标面板一致：
 * - 「分类图标」页签按 资金账户 / 信贷账户 / 充值账户 / 投资理财 / 二手货物 / 债务 分组展示，
 *   5 列网格、图标在上名称在下，最后一列的「自定义」沿用通用星标图标；
 * - 「银行图标」页签以「图标 + 银行名称」列表展示 144 家银行（含一木与 iCost 补充的境内外银行），支持按名称搜索，末尾保留「其他」；
 * - 底部保留「自定义 SVG…」入口，可继续使用原有的 SVG 代码编辑器；已有图标时可一键清除。
 *
 * 选中结果由调用方写入 AssetAccount.svgIcon（预设值形如 preset:ic_asset_xianjin），
 * 不新增数据库字段，旧数据与自定义 SVG 均保持兼容。
 */
@Composable
fun AssetIconPickerDialog(
    show: Boolean,
    currentIcon: String,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit,
    onCustomSvg: () -> Unit
) {
    val hostView = LocalView.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var bankQuery by remember { mutableStateOf("") }

    // 每次打开都回到「分类图标」并清空上次的银行搜索词
    LaunchedEffect(show) {
        if (show) {
            selectedTab = 0
            bankQuery = ""
        }
    }

    val currentKey = remember(currentIcon) { AssetIconHelper.presetKeyOf(currentIcon) }
    val hasAnyIcon = remember(currentIcon) { AssetIconHelper.hasSvgIcon(currentIcon) }
    val tabAnimMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(hostView.context, 260)
    val tabExitMs = com.example.budgetapp.util.MotionPolicy.durationOrZero(hostView.context, 120)

    val pickerBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MiuixSlidingTabRow(
                tabs = listOf("分类图标", "银行图标"),
                selectedTabIndex = selectedTab,
                onTabSelected = {
                    HapticUtils.tick(hostView)
                    selectedTab = it
                },
                modifier = Modifier.fillMaxWidth()
            )
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    (fadeIn(tween(tabAnimMs, delayMillis = tabExitMs)) togetherWith fadeOut(tween(tabExitMs)))
                        .using(
                            SizeTransform(clip = true) { _, _ ->
                                tween(tabAnimMs, easing = IconPickerTabEasing)
                            }
                        )
                },
                label = "assetIconPickerTab"
            ) { tab ->
                if (tab == 0) {
                    CategoryIconGrid(
                        currentKey = currentKey,
                        onPick = { option ->
                            HapticUtils.confirm(hostView)
                            onSelected(AssetIconHelper.encodePresetIcon(option.key))
                        }
                    )
                } else {
                    BankIconPicker(
                        currentKey = currentKey,
                        query = bankQuery,
                        onQueryChange = { bankQuery = it },
                        onPick = { option ->
                            HapticUtils.confirm(hostView)
                            onSelected(AssetIconHelper.encodePresetIcon(option.key))
                        }
                    )
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = show,
            title = "选择账户图标",
            message = "可直接挑选分类图标与银行图标，也可自定义 SVG",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "自定义 SVG…",
                        onClick = {
                            HapticUtils.tap(hostView)
                            onCustomSvg()
                        },
                        style = CouiButtonStyle.Secondary
                    ),
                    if (hasAnyIcon) {
                        CouiDialogAction(
                            text = "清除图标",
                            onClick = {
                                HapticUtils.tap(hostView)
                                onSelected("")
                            },
                            style = CouiButtonStyle.Secondary
                        )
                    } else {
                        CouiDialogAction(
                            text = "取消",
                            onClick = onDismiss,
                            style = CouiButtonStyle.Secondary
                        )
                    }
                )
            ),
            onDismissRequest = onDismiss
        ) {
            pickerBody()
        }
    } else {
        WindowDialog(
            show = show,
            title = "选择账户图标",
            summary = "可直接挑选分类图标与银行图标，也可自定义 SVG",
            onDismissRequest = onDismiss
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pickerBody()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "自定义 SVG…",
                        onClick = {
                            HapticUtils.tap(hostView)
                            onCustomSvg()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (hasAnyIcon) {
                        TextButton(
                            text = "清除图标",
                            onClick = {
                                HapticUtils.tap(hostView)
                                onSelected("")
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        TextButton(
                            text = "取消",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryIconGrid(
    currentKey: String?,
    onPick: (AssetIconCatalog.IconOption) -> Unit
) {
    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    LazyVerticalGrid(
        columns = GridCells.Fixed(5),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 370.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 2.dp)
    ) {
        AssetIconCatalog.GROUPS.forEachIndexed { groupIndex, group ->
            item(
                key = "header_${groupIndex}_${group.title}",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Text(
                    text = group.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = onSurface,
                    modifier = Modifier.padding(top = if (groupIndex == 0) 0.dp else 8.dp, bottom = 2.dp)
                )
            }
            gridItems(
                items = group.icons,
                key = { option -> "${groupIndex}_${group.title}_${option.label}_${option.key}" }
            ) { option ->
                CategoryIconCell(
                    option = option,
                    selected = currentKey != null && currentKey == option.key,
                    primary = primary,
                    onSurface = onSurface,
                    onClick = { onPick(option) }
                )
            }
        }
    }
}

@Composable
private fun CategoryIconCell(
    option: AssetIconCatalog.IconOption,
    selected: Boolean,
    primary: Color,
    onSurface: Color,
    onClick: () -> Unit
) {
    val circleBg = MiuixTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (selected) primary.copy(alpha = 0.16f) else circleBg)
                .then(if (selected) Modifier.border(1.5.dp, primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            AssetPresetIcon(
                iconRes = option.iconRes,
                contentDescription = option.label,
                modifier = Modifier.size(36.dp)
            )
        }
        Text(
            text = option.label,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) primary else onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp)
        )
    }
}

@Composable
private fun BankIconPicker(
    currentKey: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    onPick: (AssetIconCatalog.IconOption) -> Unit
) {
    val trimmed = query.trim()
    val filteredBanks = remember(trimmed) {
        if (trimmed.isEmpty()) {
            AssetIconCatalog.BANKS
        } else {
            AssetIconCatalog.BANKS.filter { it.label.contains(trimmed, ignoreCase = true) }
        }
    }
    val showOther = trimmed.isEmpty() ||
            AssetIconCatalog.BANK_OTHER.label.contains(trimmed, ignoreCase = true) ||
            "银行卡".contains(trimmed) ||
            "通用银行卡".contains(trimmed)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            label = "搜索银行名称（共 ${AssetIconCatalog.BANKS.size} 家）",
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (filteredBanks.isEmpty() && !showOther) {
            Text(
                text = "没有找到匹配的银行，可换个关键词，或使用「自定义 SVG…」。",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
        } else {
            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listItems(filteredBanks, key = { it.key }) { option ->
                    BankIconRow(
                        option = option,
                        selected = currentKey != null && currentKey == option.key,
                        onClick = { onPick(option) }
                    )
                }
                if (showOther) {
                    item(key = "bank_other") {
                        BankIconRow(
                            option = AssetIconCatalog.BANK_OTHER,
                            selected = currentKey != null && currentKey == AssetIconCatalog.BANK_OTHER.key,
                            onClick = { onPick(AssetIconCatalog.BANK_OTHER) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BankIconRow(
    option: AssetIconCatalog.IconOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val primary = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            AssetPresetIcon(
                iconRes = option.iconRes,
                contentDescription = null,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = option.label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) primary else onSurface,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Text(text = "已选", fontSize = 12.sp, color = primary)
        }
    }
}
