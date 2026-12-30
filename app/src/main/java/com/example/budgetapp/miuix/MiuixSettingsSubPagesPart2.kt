package com.example.budgetapp.miuix

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.AccountsSync
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.BankCard
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Currency
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Log1
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.ThirdPartyAppsData
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.miuix.record.isQuickAssetMemoryEnabled
import com.example.budgetapp.miuix.record.listQuickAssetMemoryEntries
import com.example.budgetapp.miuix.record.removeQuickAssetMemoryEntry
import com.example.budgetapp.miuix.record.setQuickAssetMemoryEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.budgetapp.ui.AssetCategorySettingsActivity
import com.example.budgetapp.util.AutoAssetManager
import com.example.budgetapp.util.AutoTrackLogManager
import com.example.budgetapp.util.CategoryDeleteManager
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.ExchangeRateManager
import com.example.budgetapp.util.KeywordManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiInputDialogHost
import com.example.budgetapp.design.HorizontalDivider
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.IconButton
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme

// =====================================================================
// 1. AutoAssetScreen (资产设置)
// =====================================================================

@Composable
internal fun MiuixAutoAssetScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val displayPrefs = remember { context.getSharedPreferences("asset_display_prefs", Context.MODE_PRIVATE) }
    val quickRecordPrefs = remember { context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE) }

    var autoEnabled by remember { mutableStateOf(AutoAssetManager.isEnabled(context)) }
    var showAllAssets by remember { mutableStateOf(displayPrefs.getBoolean("show_all_assets_in_total", false)) }
    var rules by remember { mutableStateOf(AutoAssetManager.getRules(context)) }
    var assets by remember { mutableStateOf<List<AssetAccount>>(emptyList()) }
    var allAssets by remember { mutableStateOf<List<AssetAccount>>(emptyList()) }
    var defaultAssetId by remember { mutableIntStateOf(com.example.budgetapp.util.AssistantConfig(context).getDefaultAssetId()) }
    var assetMemoryEnabled by remember { mutableStateOf(isQuickAssetMemoryEnabled(quickRecordPrefs)) }
    var showDefaultAssetDialog by remember { mutableStateOf(false) }
    var dailyInterestEnabled by remember { mutableStateOf(com.example.budgetapp.service.DailyInterestService.isEnabled(context)) }

    val supportedApps = remember { KeywordManager.getSupportedApps().entries.toList() }
    val appNameMap = remember { KeywordManager.getSupportedApps() }
    val assetNameMap = remember(assets) { assets.associate { it.id to it.name } }

    var showDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AutoAssetManager.AssetRule?>(null) }

    LaunchedEffect(Unit) {
        AppDatabase.databaseWriteExecutor.execute {
            val db = AppDatabase.getDatabase(context)
            val merged = buildList {
                db.assetAccountDao().getAssetsByTypeSync(0)?.let { addAll(it) }
                db.assetAccountDao().getAssetsByTypeSync(1)?.let { addAll(it) }
            }
            assets = merged
            allAssets = db.assetAccountDao().getAllAssetsSync() ?: emptyList()
        }
    }

    MiuixAdaptiveScaffold(
        title = "资产设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = "新增规则",
                onClick = {
                    if (assets.isEmpty()) {
                        MiuixToastHelper.showShort(context, "暂无可用资产账户")
                    } else {
                        editingRule = null
                        showDialog = true
                    }
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "常规设置")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = "自动资产关联",
                            summary = "无障碍自动记账时根据关键字匹配对应账户",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Link, Color(0xFF2F7BFF)) },
                            checked = autoEnabled,
                            onCheckedChange = {
                                autoEnabled = it
                                AutoAssetManager.setEnabled(context, it)
                            }
                        )
                        SwitchPreference(
                            title = "总资产显示所有类型",
                            summary = "统计总资产时包含理财与其他类型账户",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.DigitalStatistics, Color(0xFF5B6DF6)) },
                            checked = showAllAssets,
                            onCheckedChange = {
                                showAllAssets = it
                                displayPrefs.edit().putBoolean("show_all_assets_in_total", it).apply()
                            }
                        )
                        val defaultAsset = allAssets.firstOrNull { it.id == defaultAssetId }
                        ArrowPreference(
                            title = "默认资产账户",
                            summary = defaultAsset?.let { "${it.name} · 点击更换" }
                                ?: "未设置（自动记账与 AI 导入时不关联支付账户）",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.BankCard, Color(0xFF24B54B)) },
                            onClick = { showDefaultAssetDialog = true }
                        )
                        SwitchPreference(
                            title = "按分类记忆关联资产",
                            summary = "记一笔时自动带出该分类上次使用的账户",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.MemoryFunction, Color(0xFF7B61FF)) },
                            checked = assetMemoryEnabled,
                            onCheckedChange = {
                                assetMemoryEnabled = it
                                setQuickAssetMemoryEnabled(quickRecordPrefs, it)
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.QuickAssetMemory),
                            title = "关联资产记忆",
                            summary = "查看并删除各分类记住的上次账户",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Notes, Color(0xFF14B8A6)) },
                            onClick = { navigator?.invoke(MiuixSettingsRoute.QuickAssetMemory) }
                        )
                        SwitchPreference(
                            title = "每日活期计息",
                            summary = "每日凌晨按活期利率计息并生成收益记录",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Financial, Color(0xFFFF8F1F)) },
                            checked = dailyInterestEnabled,
                            onCheckedChange = { checked ->
                                dailyInterestEnabled = checked
                                com.example.budgetapp.service.DailyInterestService.setEnabled(context, checked)
                                MiuixToastHelper.showShort(context, if (checked) "已开启每日活期计息" else "已关闭每日活期计息")
                            }
                        )
                        ArrowPreference(
                            modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AssetCategorySettings),
                            title = "资产分类设置",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFF2F7BFF)) },
                            onClick = {
                                navigator?.invoke(MiuixSettingsRoute.AssetCategorySettings)
                                    ?: context.startActivity(Intent(context, AssetCategorySettingsActivity::class.java))
                            }
                        )
                    }
                }

                item {
                    SmallTitle(text = "自动关联规则 (${rules.size})")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (rules.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "暂无关联规则，点 + 添加",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                rules.forEachIndexed { idx, rule ->
                                    val appLabel = appNameMap[rule.packageName] ?: rule.packageName
                                    val assetLabel = assetNameMap[rule.assetId] ?: "账户#${rule.assetId}"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                editingRule = rule
                                                showDialog = true
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "$appLabel · ${rule.keyword}",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "关联账户：$assetLabel",
                                                fontSize = 13.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        IconButton(onClick = {
                                            AutoAssetManager.removeRule(context, rule)
                                            rules = AutoAssetManager.getRules(context)
                                        }) {
                                            Icon(
                                                MiuixIcons.Symbol.Delete.toImageVector(),
                                                contentDescription = "删除",
                                                tint = MiuixTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (idx < rules.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val old = editingRule
            var selectedAppIdx by remember { mutableIntStateOf(0) }
            var selectedAssetIdx by remember { mutableIntStateOf(0) }
            var keyword by remember { mutableStateOf("") }
            LaunchedEffect(showDialog, old) {
                if (showDialog) {
                    selectedAppIdx = supportedApps.indexOfFirst { it.key == old?.packageName }.coerceAtLeast(0)
                    selectedAssetIdx = assets.indexOfFirst { it.id == old?.assetId }.coerceAtLeast(0)
                    keyword = old?.keyword ?: ""
                }
            }

            val ruleFormBody: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "来源应用",
                            items = supportedApps.map { it.value },
                            selectedIndex = selectedAppIdx.coerceIn(0, supportedApps.lastIndex),
                            onSelectedIndexChange = { selectedAppIdx = it }
                        )
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "目标账户",
                            items = assets.map { it.name },
                            selectedIndex = selectedAssetIdx.coerceIn(0, assets.lastIndex),
                            onSelectedIndexChange = { selectedAssetIdx = it }
                        )
                    }
                    TextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = "匹配关键字（如：招商银行、零钱通）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            val onSaveRule: () -> Unit = {
                if (assets.isNotEmpty() && supportedApps.isNotEmpty()) {
                    if (keyword.isBlank()) {
                        MiuixToastHelper.showShort(context, "请输入关键字")
                    } else {
                        if (old != null) AutoAssetManager.removeRule(context, old)
                        val newRule = AutoAssetManager.AssetRule(
                            supportedApps[selectedAppIdx.coerceIn(0, supportedApps.lastIndex)].key,
                            keyword.trim(),
                            assets[selectedAssetIdx.coerceIn(0, assets.lastIndex)].id
                        )
                        AutoAssetManager.addRule(context, newRule)
                        rules = AutoAssetManager.getRules(context)
                        showDialog = false
                    }
                }
            }
            val ruleDialogTitle = if (old == null) "新增关联规则" else "编辑关联规则"
            if (MiuixTheme.isCoui) {
                CouiActionDialogHost(
                    visible = showDialog && assets.isNotEmpty() && supportedApps.isNotEmpty(),
                    title = ruleDialogTitle,
                    actionRows = listOf(
                        listOf(
                            CouiDialogAction(text = "取消", onClick = { showDialog = false }, style = CouiButtonStyle.Secondary),
                            CouiDialogAction(text = "保存", onClick = onSaveRule, style = CouiButtonStyle.Primary)
                        )
                    ),
                    onDismissRequest = { showDialog = false },
                    content = { if (assets.isNotEmpty() && supportedApps.isNotEmpty()) ruleFormBody() }
                )
            } else {
                WindowDialog(
                    show = showDialog && assets.isNotEmpty() && supportedApps.isNotEmpty(),
                    title = ruleDialogTitle,
                    onDismissRequest = { showDialog = false }
                ) {
                    if (assets.isNotEmpty() && supportedApps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ruleFormBody()
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TextButton(text = "取消", onClick = { showDialog = false }, modifier = Modifier.weight(1f))
                                TextButton(text = "保存", onClick = onSaveRule, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                            }
                        }
                    }
                }
            }

            val defaultAssetBody: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (MiuixTheme.isCoui) Modifier else Modifier.heightIn(max = 360.dp).bookaVerticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val noneSelected = defaultAssetId <= 0 || allAssets.none { it.id == defaultAssetId }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (noneSelected) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            )
                            .clickable {
                                defaultAssetId = -1
                                com.example.budgetapp.util.AssistantConfig(context).setDefaultAssetId(-1)
                                showDefaultAssetDialog = false
                                MiuixToastHelper.showShort(context, "已取消默认资产设置")
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "不设置默认资产", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                            Text(text = "记账时不自动关联任何支付账户", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        if (noneSelected) {
                            Text(text = "已选", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary)
                        }
                    }
                    if (allAssets.isEmpty()) {
                        Text(
                            text = "暂无资产账户，先在资产页添加",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    allAssets.forEach { account ->
                        val selected = account.id == defaultAssetId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                )
                                .clickable {
                                    defaultAssetId = account.id
                                    com.example.budgetapp.util.AssistantConfig(context).setDefaultAssetId(account.id)
                                    showDefaultAssetDialog = false
                                    MiuixToastHelper.showShort(context, "默认资产已设为：${account.name}")
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = account.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                                Text(
                                    text = "余额 ${String.format(java.util.Locale.CHINA, "%.2f", account.amount)}",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            if (selected) {
                                Text(text = "已选", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            if (MiuixTheme.isCoui) {
                CouiActionDialogHost(
                    visible = showDefaultAssetDialog,
                    title = "默认资产账户",
                    message = "自动记账、磁贴与 AI 导入默认账户，也可长按资产卡片设置",
                    actionRows = listOf(listOf(CouiDialogAction(text = "取消", onClick = { showDefaultAssetDialog = false }, style = CouiButtonStyle.Secondary))),
                    onDismissRequest = { showDefaultAssetDialog = false },
                    content = { defaultAssetBody() }
                )
            } else {
                WindowDialog(
                    show = showDefaultAssetDialog,
                    title = "默认资产账户",
                    summary = "自动记账、磁贴与 AI 导入默认账户，也可长按资产卡片设置",
                    onDismissRequest = { showDefaultAssetDialog = false }
                ) {
                    defaultAssetBody()
                }
            }
        }
}

// =====================================================================
// 1.1 QuickAssetMemoryScreen (按分类记忆的关联资产)
// =====================================================================

@Composable
internal fun MiuixQuickAssetMemoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE) }
    var entries by remember { mutableStateOf(listQuickAssetMemoryEntries(prefs)) }
    var payEntries by remember {
        mutableStateOf(com.example.budgetapp.util.autotrack.PayMethodAccountMemory.getAll(context))
    }
    var assetNames by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }

    LaunchedEffect(Unit) {
        assetNames = withContext(Dispatchers.IO) {
            try {
                AppDatabase.getDatabase(context).assetAccountDao().getAllAssetsSync()
                    ?.associate { it.id to it.name }
                    .orEmpty()
            } catch (_: Throwable) {
                emptyMap()
            }
        }
    }

    MiuixAdaptiveScaffold(
        title = "关联资产记忆",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "记一笔时会按分类记住上次使用的账户；自动记账会记住你在确认窗改选过的支付方式对应账户，点右侧删除图标可单独移除某项记忆",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            item {
                SmallTitle(text = "已记忆分类 (${entries.size})")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无记忆，记账时会自动记录",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            entries.forEachIndexed { idx, entry ->
                                val typeLabel = if (entry.type == 1) "收入" else "支出"
                                val assetLabel = when {
                                    entry.assetId == 0 -> "不关联资产"
                                    else -> assetNames[entry.assetId] ?: "账户#${entry.assetId}（已删除）"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "$typeLabel · ${entry.category}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "自动关联：$assetLabel",
                                            fontSize = 13.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    IconButton(onClick = {
                                        removeQuickAssetMemoryEntry(prefs, entry)
                                        entries = listQuickAssetMemoryEntries(prefs)
                                    }) {
                                        Icon(
                                            MiuixIcons.Symbol.Delete.toImageVector(),
                                            contentDescription = "删除该分类记忆",
                                            tint = MiuixTheme.colorScheme.error
                                        )
                                    }
                                }
                                if (idx < entries.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
            item {
                SmallTitle(text = "自动记账支付方式记忆 (${payEntries.size})")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (payEntries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无记忆，自动记账确认窗里改选账户后会自动记录",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            payEntries.forEachIndexed { idx, entry ->
                                val assetLabel = assetNames[entry.assetId]
                                    ?: "账户#${entry.assetId}（已删除）"
                                val titleText = entry.payText.ifBlank { entry.key }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = titleText,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "自动关联：$assetLabel",
                                            fontSize = 13.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    IconButton(onClick = {
                                        com.example.budgetapp.util.autotrack.PayMethodAccountMemory
                                            .removeByKey(context, entry.key)
                                        payEntries = com.example.budgetapp.util.autotrack
                                            .PayMethodAccountMemory.getAll(context)
                                    }) {
                                        Icon(
                                            MiuixIcons.Symbol.Delete.toImageVector(),
                                            contentDescription = "删除该支付方式记忆",
                                            tint = MiuixTheme.colorScheme.error
                                        )
                                    }
                                }
                                if (idx < payEntries.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// 2. CurrencySettingsScreen (货币单位设置)
// =====================================================================

private data class CurrencyDef(val code: String, val symbol: String, val name: String)

private val AllCurrencies = listOf(
    CurrencyDef("CNY", "¥", "人民币"), CurrencyDef("USD", "$", "美元"),
    CurrencyDef("EUR", "€", "欧元"), CurrencyDef("GBP", "£", "英镑"),
    CurrencyDef("HKD", "HK$", "港币"), CurrencyDef("TWD", "NT$", "新台币"),
    CurrencyDef("JPY", "JP¥", "日元"), CurrencyDef("KRW", "₩", "韩元"),
    CurrencyDef("CAD", "C$", "加元"), CurrencyDef("AUD", "A$", "澳元"),
    CurrencyDef("SGD", "S$", "新加坡元"), CurrencyDef("NZD", "NZ$", "新西兰元"),
    CurrencyDef("INR", "₹", "印度卢比"), CurrencyDef("RUB", "₽", "卢布"),
    CurrencyDef("THB", "฿", "泰铢"), CurrencyDef("VND", "₫", "越南盾"),
    CurrencyDef("PHP", "₱", "比索"), CurrencyDef("BRL", "R$", "雷亚尔"),
    CurrencyDef("IDR", "Rp", "印尼盾"), CurrencyDef("MYR", "RM", "林吉特"),
    CurrencyDef("CHF", "CHF", "瑞郎"), CurrencyDef("TRY", "₺", "土耳其里拉"),
    CurrencyDef("ILS", "₪", "谢克尔"), CurrencyDef("SEK", "kr", "瑞典克朗"),
    CurrencyDef("NOK", "kr", "挪威克朗"), CurrencyDef("DKK", "kr", "丹麦克朗"),
    CurrencyDef("PLN", "zł", "波兰兹罗提"), CurrencyDef("CZK", "Kč", "捷克克朗"),
    CurrencyDef("HUF", "Ft", "匈牙利福林"), CurrencyDef("AED", "DH", "阿联酋迪拉姆"),
    CurrencyDef("SAR", "SR", "沙特里亚尔"), CurrencyDef("ZAR", "R", "南非兰特")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MiuixCurrencySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }

    var enableCurrency by remember { mutableStateOf(prefs.getBoolean("enable_currency", false)) }
    var singleCurrency by remember { mutableStateOf(prefs.getBoolean("single_currency_mode", false)) }
    var defaultCode by remember { mutableStateOf(prefs.getString("default_currency_code", "CNY") ?: "CNY") }
    var defaultSymbol by remember { mutableStateOf(prefs.getString("default_currency_symbol", "¥") ?: "¥") }
    var showPicker by remember { mutableStateOf(false) }
    val ratePrefs = remember { context.getSharedPreferences("exchange_rate_prefs", Context.MODE_PRIVATE) }
    var rateLastUpdate by remember { mutableStateOf(ratePrefs.getLong("last_update_time", 0L)) }
    var rateRefreshing by remember { mutableStateOf(false) }
    var rateStatus by remember { mutableStateOf<String?>(null) }

    MiuixAdaptiveScaffold(
        title = "货币单位设置",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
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
                    SmallTitle(text = "多币种开关")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = "启用多币种支持",
                            summary = "记账和资产账户可自由选择不同货币单位",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Currency, Color(0xFF24B54B)) },
                            checked = enableCurrency,
                            onCheckedChange = {
                                enableCurrency = it
                                prefs.edit().putBoolean("enable_currency", it).apply()
                            }
                        )
                        SwitchPreference(
                            title = "统一货币汇总模式",
                            summary = "总资产与跨币种转账将按汇率自动换算",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccountsSync, Color(0xFF2F7BFF)) },
                            checked = singleCurrency,
                            onCheckedChange = {
                                singleCurrency = it
                                prefs.edit().putBoolean("single_currency_mode", it).apply()
                                if (it) {
                                    MiuixToastHelper.showShort(context, "已开启统一货币模式，总资产将按汇率转换")
                                }
                            }
                        )
                    }
                }

                if (enableCurrency) {
                    item {
                        SmallTitle(text = "默认货币")
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            ArrowPreference(
                                title = "当前默认货币",
                                summary = "$defaultCode ($defaultSymbol)",
                                startAction = { SettingsIconBadge(MiuixIcons.Symbol.Currency, Color(0xFFFF8F1F)) },
                                onClick = { showPicker = true }
                            )
                        }
                    }
                    item {
                        SmallTitle(text = "汇率管理")
                        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "汇率来自免费接口 exchangerate-api.com，用于统一货币汇总与跨币种换算，缓存 24 小时自动失效。",
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    text = if (rateLastUpdate > 0) {
                                        "上次更新：${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(rateLastUpdate))}" +
                                            "（基准 ${ratePrefs.getString("base_currency", defaultCode) ?: defaultCode}）"
                                    } else {
                                        "尚未获取过汇率"
                                    },
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                rateStatus?.let { status ->
                                    Text(
                                        text = status,
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                TextButton(
                                    text = if (rateRefreshing) "正在刷新…" else "立即刷新汇率",
                                    onClick = {
                                        if (rateRefreshing) return@TextButton
                                        rateRefreshing = true
                                        rateStatus = null
                                        val manager = ExchangeRateManager(context)
                                        val target = if (defaultCode == "USD") "CNY" else "USD"
                                        manager.clearCache()
                                        manager.getExchangeRate(
                                            defaultCode,
                                            target,
                                            object : ExchangeRateManager.ExchangeRateCallback {
                                                override fun onSuccess(rate: Double) {
                                                    Handler(Looper.getMainLooper()).post {
                                                        rateRefreshing = false
                                                        rateLastUpdate = ratePrefs.getLong("last_update_time", 0L)
                                                        rateStatus = "汇率已更新"
                                                        MiuixToastHelper.showShort(context, "汇率已刷新")
                                                    }
                                                }

                                                override fun onError(error: String) {
                                                    Handler(Looper.getMainLooper()).post {
                                                        rateRefreshing = false
                                                        rateStatus = "刷新失败：$error"
                                                        MiuixToastHelper.showShort(context, "汇率刷新失败：$error")
                                                    }
                                                }
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            var query by remember { mutableStateOf("") }
            LaunchedEffect(showPicker) {
                if (showPicker) query = ""
            }
            val filtered = remember(query) {
                val q = query.trim().lowercase()
                if (q.isEmpty()) AllCurrencies else AllCurrencies.filter {
                    it.code.lowercase().contains(q) || it.name.lowercase().contains(q) || it.symbol.lowercase().contains(q)
                }
            }
            val currencyPickerBody: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        label = "搜索币种名称或代码",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .bookaVerticalScroll(rememberScrollState())
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filtered.forEach { item ->
                                val selected = item.code == defaultCode
                                MiuixSelectableChip(
                                    text = "${item.symbol} ${item.name}",
                                    selected = selected,
                                    onClick = {
                                        defaultCode = item.code
                                        defaultSymbol = item.symbol
                                        prefs.edit()
                                            .putString("default_currency_code", item.code)
                                            .putString("default_currency_symbol", item.symbol)
                                            .apply()
                                        MiuixToastHelper.showShort(context, "默认货币已设置为: ${item.name}")
                                        showPicker = false
                                    },
                                    selectedContainerColor = MiuixTheme.colorScheme.primary,
                                    unselectedContainerColor = MiuixTheme.colorScheme.secondaryContainer,
                                    selectedContentColor = MiuixTheme.colorScheme.onPrimary,
                                    unselectedContentColor = MiuixTheme.colorScheme.onSecondaryContainer,
                                    selectedFontWeight = FontWeight.Medium,
                                    unselectedFontWeight = FontWeight.Normal,
                                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                                    cornerRadius = 10.dp,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (MiuixTheme.isCoui) {
                CouiActionDialogHost(
                    visible = showPicker,
                    title = "选择默认货币",
                    actionRows = listOf(
                        listOf(
                            CouiDialogAction(
                                text = "关闭",
                                onClick = { showPicker = false },
                                style = CouiButtonStyle.Secondary
                            )
                        )
                    ),
                    onDismissRequest = { showPicker = false }
                ) {
                    currencyPickerBody()
                }
            } else if (showPicker) {
                WindowDialog(
                    show = showPicker,
                    title = "选择默认货币",
                    onDismissRequest = { showPicker = false }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        currencyPickerBody()
                        TextButton(text = "关闭", onClick = { showPicker = false }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
}

// =====================================================================
// 3. CategorySettingsScreen (分类预设设置)
// =====================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MiuixCategorySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var subCatEnabled by remember { mutableStateOf(CategoryManager.isSubCategoryEnabled(context)) }
    var detailedEnabled by remember { mutableStateOf(CategoryManager.isDetailedCategoryEnabled(context)) }
    var hideCustomCat by remember { mutableStateOf(CategoryManager.isCustomCategoryHidden(context)) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=支出, 1=收入
    var expenseCats by remember { mutableStateOf(CategoryManager.getExpenseCategories(context)) }
    var incomeCats by remember { mutableStateOf(CategoryManager.getIncomeCategories(context)) }
    val presetController = rememberMiuixPresetCategoryController(context) {
        expenseCats = CategoryManager.getExpenseCategories(context)
        incomeCats = CategoryManager.getIncomeCategories(context)
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<String?>(null) }
    var migrateSource by remember { mutableStateOf<String?>(null) }
    var migrateType by remember { mutableIntStateOf(0) }
    var migrateUsage by remember { mutableIntStateOf(0) }
    var migrateTarget by remember { mutableStateOf("") }
    var migrationBusy by remember { mutableStateOf(false) }

    val currentList = if (selectedTab == 0) expenseCats else incomeCats

    MiuixAdaptiveScaffold(
        title = "分类预设设置",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = "添加分类",
                onClick = { showAddDialog = true },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
                item {
                    SmallTitle(text = "分类选项")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = "预设分类",
                            summary = if (presetController.presetEnabled) {
                                "已启用标准预设分类，关闭可还原原有分类与账单"
                            } else {
                                "开启后使用全领域标准分类体系（共 30 类），便于统计与 AI 记账"
                            },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFFFF8F1F)) },
                            checked = presetController.presetEnabled,
                            onCheckedChange = { presetController.onToggleRequested(it) }
                        )
                        SwitchPreference(
                            title = "启用二级分类",
                            summary = "点击一级分类后可继续细分二级分类",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Layers, Color(0xFF2F7BFF)) },
                            checked = subCatEnabled,
                            onCheckedChange = {
                                subCatEnabled = it
                                CategoryManager.setSubCategoryEnabled(context, it)
                            }
                        )
                        SwitchPreference(
                            title = "启用详细分类展示",
                            summary = "在统计与明细中展示更细粒度的分类信息",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.ListView, Color(0xFF5B6DF6)) },
                            checked = detailedEnabled,
                            onCheckedChange = {
                                detailedEnabled = it
                                CategoryManager.setDetailedCategoryEnabled(context, it)
                            }
                        )
                        MiuixSwitchPreference(
                            title = "关闭「自定义」分类",
                            summary = "隐藏「自定义」入口，仅保留预设与自建分类",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Hide, Color(0xFF6B7280)) },
                            checked = hideCustomCat,
                            onCheckedChange = {
                                hideCustomCat = it
                                CategoryManager.setCustomCategoryHidden(context, it)
                                expenseCats = CategoryManager.getExpenseCategories(context)
                                incomeCats = CategoryManager.getIncomeCategories(context)
                            }
                        )
                    }
                }

                item {
                    MiuixSlidingTabRow(
                        tabs = listOf("支出分类 (${expenseCats.size})", "收入分类 (${incomeCats.size})"),
                        selectedTabIndex = selectedTab,
                        onTabSelected = { selectedTab = it }
                    )
                }

                item {
                    SmallTitle(text = "点击分类可编辑、删除或管理二级分类")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            currentList.forEach { cat ->
                                val isFixed = cat == "自定义"
                                val chipBgMod = Modifier.background(
                                    MiuixTheme.colorScheme.secondaryContainer.copy(
                                        alpha = if (isFixed) 0.5f else 1f
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(chipBgMod)
                                        .clickable(enabled = !isFixed) { editingCategory = cat }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.onSecondaryContainer.copy(
                                            alpha = if (isFixed) 0.6f else 1f
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val onAddCategory: (String) -> Unit = { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed in currentList) {
                    MiuixToastHelper.showShort(context, "名称为空或已存在")
                } else {
                    val updated = currentList.toMutableList()
                    val customIdx = updated.indexOf("自定义")
                    if (customIdx >= 0) updated.add(customIdx, trimmed) else updated.add(trimmed)
                    if (selectedTab == 0) {
                        CategoryManager.saveExpenseCategories(context, updated)
                        expenseCats = CategoryManager.getExpenseCategories(context)
                    } else {
                        CategoryManager.saveIncomeCategories(context, updated)
                        incomeCats = CategoryManager.getIncomeCategories(context)
                    }
                    showAddDialog = false
                }
            }
            if (MiuixTheme.isCoui) {
                val addCatDraft = rememberTextFieldState()
                LaunchedEffect(showAddDialog) {
                    if (showAddDialog) addCatDraft.edit { replace(0, length, "") }
                }
                CouiInputDialogHost(
                    visible = showAddDialog,
                    state = addCatDraft,
                    title = if (selectedTab == 0) "新增支出分类" else "新增收入分类",
                    placeholder = "分类名称",
                    confirmText = "添加",
                    cancelText = "取消",
                    onConfirm = { onAddCategory(addCatDraft.text.toString()) },
                    onDismissRequest = { showAddDialog = false }
                )
            } else {
                var newName by remember { mutableStateOf("") }
                LaunchedEffect(showAddDialog) {
                    if (showAddDialog) newName = ""
                }
                WindowDialog(
                    show = showAddDialog,
                    title = if (selectedTab == 0) "新增支出分类" else "新增收入分类",
                    onDismissRequest = { showAddDialog = false }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextField(
                            value = newName,
                            onValueChange = { newName = it },
                            label = "分类名称",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(text = "取消", onClick = { showAddDialog = false }, modifier = Modifier.weight(1f))
                            TextButton(
                                text = "添加",
                                onClick = { onAddCategory(newName) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            }

            var lastEditingCat by remember { mutableStateOf<String?>(null) }
            if (editingCategory != null) lastEditingCat = editingCategory
            val targetCat = editingCategory ?: lastEditingCat ?: ""
            var renameText by remember { mutableStateOf("") }
            var subList by remember { mutableStateOf<List<String>>(emptyList()) }
            var newSubText by remember { mutableStateOf("") }
            LaunchedEffect(editingCategory) {
                val c = editingCategory
                if (c != null) {
                    renameText = c
                    subList = CategoryManager.getSubCategories(context, c)
                    newSubText = ""
                }
            }

            val manageCatBody: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (MiuixTheme.isCoui) Modifier else Modifier.bookaVerticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = "分类名称",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (subCatEnabled) {
                        Text(
                            text = "二级分类 (${subList.size})",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (subList.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                subList.forEach { sub ->
                                    val subChipMod = Modifier.background(MiuixTheme.colorScheme.secondaryContainer)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .then(subChipMod)
                                            .clickable {
                                                val next = subList.filter { it != sub }
                                                CategoryManager.saveSubCategories(context, targetCat, next)
                                                subList = next
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(text = "$sub ×", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSecondaryContainer)
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = newSubText,
                                onValueChange = { newSubText = it },
                                label = "新增二级分类",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "添加",
                                onClick = {
                                    val s = newSubText.trim()
                                    if (s.isNotEmpty() && s !in subList) {
                                        val next = subList + s
                                        CategoryManager.saveSubCategories(context, targetCat, next)
                                        subList = next
                                        newSubText = ""
                                    }
                                }
                            )
                        }
                    }
                }
            }
            val onDeleteCatClick: () -> Unit = {
                val deletingCat = targetCat
                val tab = selectedTab
                val type = if (tab == 0) 0 else 1
                CategoryDeleteManager.queryUsage(context, type, deletingCat) { count ->
                    if (count <= 0) {
                        CategoryDeleteManager.deleteEmptyCategory(context, type, deletingCat)
                        if (tab == 0) {
                            expenseCats = CategoryManager.getExpenseCategories(context)
                        } else {
                            incomeCats = CategoryManager.getIncomeCategories(context)
                        }
                        editingCategory = null
                        MiuixToastHelper.showShort(context, "已删除分类 $deletingCat")
                    } else {
                        migrateSource = deletingCat
                        migrateType = type
                        migrateUsage = count
                        val candidates = (if (tab == 0) expenseCats else incomeCats).filter { it != deletingCat }
                        migrateTarget = candidates.firstOrNull { it != "自定义" } ?: candidates.firstOrNull().orEmpty()
                        editingCategory = null
                    }
                }
            }
            val onSaveCatClick: () -> Unit = {
                val trimmed = renameText.trim()
                if (trimmed.isNotEmpty() && trimmed != targetCat) {
                    val next = currentList.map { if (it == targetCat) trimmed else it }
                    if (selectedTab == 0) {
                        CategoryManager.saveExpenseCategories(context, next)
                        expenseCats = CategoryManager.getExpenseCategories(context)
                    } else {
                        CategoryManager.saveIncomeCategories(context, next)
                        incomeCats = CategoryManager.getIncomeCategories(context)
                    }
                }
                editingCategory = null
            }
            if (MiuixTheme.isCoui) {
                val destructiveColors = CouiButtonDefaults.secondaryColors().copy(
                    content = MiuixTheme.colorScheme.error,
                    disabledContent = MiuixTheme.colorScheme.error.copy(alpha = 0.38f)
                )
                CouiActionDialogHost(
                    visible = editingCategory != null,
                    title = "管理分类 · $targetCat",
                    actionRows = listOf(
                        listOf(CouiDialogAction(text = "删除分类", onClick = onDeleteCatClick, style = CouiButtonStyle.Secondary, colors = destructiveColors)),
                        listOf(
                            CouiDialogAction(text = "取消", onClick = { editingCategory = null }, style = CouiButtonStyle.Secondary),
                            CouiDialogAction(text = "保存", onClick = onSaveCatClick, style = CouiButtonStyle.Primary)
                        )
                    ),
                    onDismissRequest = { editingCategory = null },
                    content = { manageCatBody() }
                )
            } else {
                WindowDialog(
                    show = editingCategory != null,
                    title = "管理分类 · $targetCat",
                    onDismissRequest = { editingCategory = null }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        manageCatBody()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconButton(onClick = onDeleteCatClick) {
                                Icon(MiuixIcons.Symbol.Delete.toImageVector(), contentDescription = "删除", tint = MiuixTheme.colorScheme.error)
                            }
                            TextButton(text = "取消", onClick = { editingCategory = null }, modifier = Modifier.weight(1f))
                            TextButton(text = "保存", onClick = onSaveCatClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.textButtonColorsPrimary())
                        }
                    }
                }
            }

            val migrateSourceName = migrateSource
            val migrateCandidates = remember(migrateSourceName, migrateType, expenseCats, incomeCats) {
                val src = migrateSourceName ?: ""
                (if (migrateType == 0) expenseCats else incomeCats).filter { it != src }
            }
            val migrateBody: @Composable () -> Unit = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (MiuixTheme.isCoui) Modifier else Modifier.bookaVerticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(text = "目标分类", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                    if (migrateCandidates.isEmpty()) {
                        Text(
                            text = "当前没有其它分类可作为迁移目标，请先新建一个分类后再删除。",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.error
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            migrateCandidates.forEach { candidate ->
                                val selected = candidate == migrateTarget
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.secondaryContainer)
                                        .clickable(enabled = !migrationBusy) { migrateTarget = candidate }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = candidate,
                                        fontSize = 13.5.sp,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "迁移后原分类的二级分类会合并到目标分类（同名去重）；若目标分类已有同名二级分类则直接合并。",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            val onConfirmMigrate: () -> Unit = {
                val src = migrateSourceName
                val dst = migrateTarget
                if (src != null && dst.isNotBlank()) {
                    migrationBusy = true
                    CategoryDeleteManager.deleteCategoryWithMigration(context, migrateType, src, dst) { result ->
                        migrationBusy = false
                        if (result.success) {
                            expenseCats = CategoryManager.getExpenseCategories(context)
                            incomeCats = CategoryManager.getIncomeCategories(context)
                            migrateSource = null
                            MiuixToastHelper.showLong(context, result.message)
                        } else {
                            MiuixToastHelper.showLong(context, result.message)
                        }
                    }
                }
            }
            val migrateEnabled = !migrationBusy && migrateCandidates.isNotEmpty() && migrateTarget.isNotBlank()
            val migrateTitle = "删除分类「${migrateSourceName ?: ""}」"
            val migrateSummary = "该分类下还有 $migrateUsage 笔历史账单，禁止直接删除。请选择要迁移到的目标分类，账单将全部迁移，不会删除任何账单。"
            if (MiuixTheme.isCoui) {
                CouiActionDialogHost(
                    visible = migrateSourceName != null,
                    title = migrateTitle,
                    message = migrateSummary,
                    actionRows = listOf(
                        listOf(
                            CouiDialogAction(text = "取消", onClick = { if (!migrationBusy) migrateSource = null }, enabled = !migrationBusy, style = CouiButtonStyle.Secondary),
                            CouiDialogAction(text = "迁移并删除", onClick = onConfirmMigrate, enabled = migrateEnabled, style = CouiButtonStyle.Primary)
                        )
                    ),
                    onDismissRequest = { if (!migrationBusy) migrateSource = null },
                    content = { migrateBody() }
                )
            } else {
                WindowDialog(
                    show = migrateSourceName != null,
                    title = migrateTitle,
                    summary = migrateSummary,
                    onDismissRequest = { if (!migrationBusy) migrateSource = null }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        migrateBody()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(text = "取消", onClick = { if (!migrationBusy) migrateSource = null }, modifier = Modifier.weight(1f), enabled = !migrationBusy)
                            TextButton(
                                text = "迁移并删除",
                                onClick = onConfirmMigrate,
                                modifier = Modifier.weight(1f),
                                enabled = migrateEnabled,
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            }

            MiuixPresetCategoryDialogs(
                context = context,
                controller = presetController
            )
        }
}

// =====================================================================
// 4. AutoTrackLogScreen (日志)
// =====================================================================

@Composable
internal fun MiuixAutoTrackLogScreen(activity: ComponentActivity, onBack: () -> Unit) {
    val hostView = androidx.compose.ui.platform.LocalView.current
    var appLogEnabled by remember { mutableStateOf(AutoTrackLogManager.isAppLogEnabled(activity)) }
    var a11yCaptureEnabled by remember { mutableStateOf(AutoTrackLogManager.isLogEnabled(activity)) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val levelLabels = remember { listOf("全部", "报错", "警告", "信息", "调试") }
    val levelValues = remember {
        listOf(
            AutoTrackLogManager.LEVEL_ALL,
            AutoTrackLogManager.LEVEL_ERROR,
            AutoTrackLogManager.LEVEL_WARN_PLUS,
            AutoTrackLogManager.LEVEL_INFO,
            AutoTrackLogManager.LEVEL_DEBUG
        )
    }
    var selectedLevelIndex by remember { mutableIntStateOf(0) }

    val modules = remember { AutoTrackLogManager.ALL_MODULES }
    var selectedModuleIndex by remember { mutableIntStateOf(0) }
    var selectedPkgIndex by remember { mutableIntStateOf(0) }
    var searchKeyword by remember { mutableStateOf("") }
    var expandedKeys by remember { mutableStateOf(setOf<String>()) }

    DisposableEffect(Unit) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var pending = false
        val refreshRunnable = Runnable {
            pending = false
            refreshTick++
        }
        AutoTrackLogManager.setObserver {
            if (!pending) {
                pending = true
                handler.postDelayed(refreshRunnable, 200L)
            }
        }
        onDispose {
            handler.removeCallbacks(refreshRunnable)
            AutoTrackLogManager.setObserver(null)
        }
    }

    val activeLevel = levelValues.getOrElse(selectedLevelIndex) { AutoTrackLogManager.LEVEL_ALL }
    val activeModule = modules.getOrElse(selectedModuleIndex) { AutoTrackLogManager.MODULE_ALL }

    val packages = remember(refreshTick) { AutoTrackLogManager.getPackages(activity) }
    val safePkgIndex = selectedPkgIndex.coerceIn(0, (packages.size - 1).coerceAtLeast(0))
    val showPkgFilter = (activeModule == AutoTrackLogManager.MODULE_A11Y || activeModule == AutoTrackLogManager.MODULE_ALL) && packages.size > 1
    val activePkgFilter = if (showPkgFilter) packages.getOrElse(safePkgIndex) { "全部" } else "全部"
    val appLabels = remember(packages) {
        packages.map { pkg ->
            if (pkg == "全部") "全部应用" else {
                try {
                    val pm = activity.packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
            }
        }
    }

    val logs = remember(refreshTick, activeLevel, activeModule, activePkgFilter, searchKeyword) {
        AutoTrackLogManager.getFilteredLogs(
            activity,
            activeLevel,
            activeModule,
            activePkgFilter,
            searchKeyword
        ).reversed()
    }
    val errorCount = remember(logs) { AutoTrackLogManager.countErrors(logs) }
    val errorRed = FinanceColors.incomeRed
    val warnAmber = FinanceColors.warning

    MiuixAdaptiveScaffold(
        title = "日志",
        onBack = onBack,
        actions = {
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Copy.toImageVector(),
                contentDescription = "复制日志",
                onClick = {
                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                    if (logs.isEmpty()) {
                        MiuixToastHelper.showShort(activity, "当前没有可复制的日志")
                    } else {
                        val summary = "级别=${levelLabels[selectedLevelIndex]}, 模块=$activeModule" +
                            (if (searchKeyword.isNotBlank()) ", 关键词=$searchKeyword" else "")
                        val text = AutoTrackLogManager.formatClipboardText(logs.reversed(), summary)
                        val truncated = text.contains("剪贴板仅保留最近")
                        try {
                            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("布卡记账_Log", text))
                            MiuixToastHelper.showShort(
                                activity,
                                if (truncated) "日志过大，已复制最近的部分日志，完整日志请用分享导出" else "已复制 ${logs.size} 条日志"
                            )
                        } catch (t: Throwable) {
                            MiuixToastHelper.showShort(activity, "复制失败，请用分享导出日志文件")
                        }
                    }
                },
                modifier = Modifier.padding(end = 6.dp)
            )
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Share.toImageVector(),
                contentDescription = "分享日志",
                onClick = {
                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                    if (logs.isEmpty()) {
                        MiuixToastHelper.showShort(activity, "当前没有可分享的日志")
                    } else {
                        val summary = "级别=${levelLabels[selectedLevelIndex]}, 模块=$activeModule" +
                            (if (searchKeyword.isNotBlank()) ", 关键词=$searchKeyword" else "")
                        val text = AutoTrackLogManager.formatExportText(logs.reversed(), summary)
                        try {
                            val logFile = java.io.File(activity.cacheDir, "buka_autotrack_log.txt")
                            logFile.writeText(text, Charsets.UTF_8)
                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                activity,
                                "${activity.packageName}.fileprovider",
                                logFile
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "布卡记账 运行日志")
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            activity.startActivity(Intent.createChooser(shareIntent, "分享日志"))
                        } catch (e: Throwable) {
                            MiuixToastHelper.showShort(activity, "分享日志失败: ${e.message}")
                        }
                    }
                },
                modifier = Modifier.padding(end = 6.dp)
            )
            MiuixTopBarCircleButton(
                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                contentDescription = "清空日志",
                onClick = {
                    com.example.budgetapp.util.HapticUtils.confirm(hostView)
                    AutoTrackLogManager.clearLogs(activity)
                    selectedPkgIndex = 0
                    expandedKeys = emptySet()
                    refreshTick++
                    MiuixToastHelper.showShort(activity, "日志已清空")
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "应用运行日志",
                        summary = "开启后记录项目自身运行日志与崩溃堆栈",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Log1, Color(0xFF6B7280)) },
                        checked = appLogEnabled,
                        onCheckedChange = {
                            com.example.budgetapp.util.HapticUtils.toggle(hostView, it)
                            appLogEnabled = it
                            AutoTrackLogManager.setAppLogEnabled(activity, it)
                        }
                    )
                    SwitchPreference(
                        title = "无障碍文本抓取",
                        summary = "记录无障碍服务捕获的外部界面文本以便排查规则",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Scan, Color(0xFF2F7BFF)) },
                        checked = a11yCaptureEnabled,
                        onCheckedChange = {
                            com.example.budgetapp.util.HapticUtils.toggle(hostView, it)
                            a11yCaptureEnabled = it
                            AutoTrackLogManager.setLogEnabled(activity, it)
                        }
                    )
                    GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "按模块筛选",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Filter, Color(0xFFFF8F1F)) },
                        items = modules,
                        selectedIndex = selectedModuleIndex,
                        onSelectedIndexChange = {
                            com.example.budgetapp.util.HapticUtils.tick(hostView)
                            selectedModuleIndex = it
                            selectedPkgIndex = 0
                        }
                    )
                    if (showPkgFilter) {
                        GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "按应用筛选",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.ThirdPartyAppsData, Color(0xFF5B6DF6)) },
                            items = appLabels,
                            selectedIndex = safePkgIndex,
                            onSelectedIndexChange = {
                                com.example.budgetapp.util.HapticUtils.tick(hostView)
                                selectedPkgIndex = it
                            }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        TextField(
                            value = searchKeyword,
                            onValueChange = { searchKeyword = it },
                            label = "搜索关键词（Tag / 日志内容）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                MiuixSlidingTabRow(
                    tabs = levelLabels,
                    selectedTabIndex = selectedLevelIndex,
                    onTabSelected = { idx ->
                        com.example.budgetapp.util.HapticUtils.tick(hostView)
                        selectedLevelIndex = idx
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SmallTitle(text = "日志记录 (${logs.size})")
                    if (errorCount > 0) {
                        MiuixTagBadge(
                            text = "报错 $errorCount 条",
                            color = errorRed,
                            backgroundColor = errorRed.copy(alpha = 0.14f),
                            cornerRadius = 10.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if (logs.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无符合条件的日志记录",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = logs,
                    key = { idx, e -> "${e.time}_${e.tag}_${e.message.hashCode()}_$idx" }
                ) { _, entry ->
                    val itemKey = "${entry.tag}_${entry.message.hashCode()}_${entry.module}"
                    val isExpanded = expandedKeys.contains(itemKey)
                    val isErr = entry.isError()
                    val isWarn = !isErr && entry.isWarn()
                    val accentColor = when {
                        isErr -> errorRed
                        isWarn -> warnAmber
                        entry.level == AutoTrackLogManager.LEVEL_DEBUG -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        else -> MiuixTheme.colorScheme.primary
                    }
                    val displaySource = if (entry.tag.isNotEmpty()) entry.tag else entry.packageName
                    val isDark = MiuixTheme.isDark

                    MiuixSubPageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedKeys = if (isExpanded) expandedKeys - itemKey else expandedKeys + itemKey
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .then(
                                    if (isErr) Modifier.background(errorRed.copy(alpha = if (isDark) 0.10f else 0.06f))
                                    else Modifier
                                )
                        ) {
                            if (isErr || isWarn) {
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .fillMaxHeight()
                                        .background(accentColor)
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MiuixTagBadge(
                                        text = entry.level,
                                        color = accentColor,
                                        backgroundColor = accentColor.copy(alpha = 0.16f),
                                        cornerRadius = 4.dp,
                                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    )
                                    MiuixTagBadge(
                                        text = entry.module,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        backgroundColor = MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                        cornerRadius = 4.dp,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 1.dp),
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = entry.time,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    if (entry.repeatCount > 1) {
                                        MiuixTagBadge(
                                            text = "×${entry.repeatCount}",
                                            color = accentColor,
                                            backgroundColor = accentColor.copy(alpha = 0.14f),
                                            cornerRadius = 4.dp,
                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp
                                        )
                                    }
                                }

                                if (displaySource.isNotEmpty()) {
                                    Text(
                                        text = displaySource,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = FontFamily.Monospace,
                                        color = accentColor
                                    )
                                }

                                Text(
                                    text = entry.message ?: "",
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isErr) errorRed else MiuixTheme.colorScheme.onSurface,
                                    maxLines = if (isExpanded) Int.MAX_VALUE else 4
                                )

                                if (isExpanded) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                                .clickable {
                                                    com.example.budgetapp.util.HapticUtils.tap(hostView)
                                                    val repeatSuffix = if (entry.repeatCount > 1) " (×${entry.repeatCount})" else ""
                                                    val single = "[${entry.time}] [${entry.level}] [${entry.module}] $displaySource$repeatSuffix: ${entry.message}"
                                                    try {
                                                        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                        cm?.setPrimaryClip(ClipData.newPlainText("布卡记账_Log_Item", single))
                                                        MiuixToastHelper.showShort(activity, "已复制该条日志")
                                                    } catch (t: Throwable) {
                                                        MiuixToastHelper.showShort(activity, "该条日志过长，复制失败")
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "复制此条",
                                                fontSize = 11.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun requestAddQuickSettingsTile(
    context: android.content.Context,
    serviceClass: Class<*>,
    label: String,
    iconRes: Int
) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        val statusBarManager = context.getSystemService(android.app.StatusBarManager::class.java)
        if (statusBarManager != null) {
            statusBarManager.requestAddTileService(
                android.content.ComponentName(context, serviceClass),
                label,
                android.graphics.drawable.Icon.createWithResource(context, iconRes),
                context.mainExecutor
            ) { result ->
                when (result) {
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        MiuixToastHelper.showShort(context, "已添加「$label」磁贴到控制中心")
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        MiuixToastHelper.showShort(context, "「$label」磁贴已在控制中心")
                    else -> Unit
                }
            }
            return
        }
    }
    MiuixToastHelper.showLong(context, "请在系统下拉控制中心 → 编辑中手动添加「$label」磁贴")
}
