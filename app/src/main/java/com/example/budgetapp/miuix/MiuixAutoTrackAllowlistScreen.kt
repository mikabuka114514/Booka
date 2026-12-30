package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ThirdPartyAppsData
import com.example.budgetapp.a11y.A11yRuleRepository
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.util.autotrack.AutoTrackPackagePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction

private data class AllowlistAppItem(
    val label: String,
    val packageName: String,
    val autoReason: String,
    val installed: Boolean
)

/**
 * 无障碍自动记账「监听范围 / 智能白名单」编辑页。
 */
@Composable
internal fun MiuixAutoTrackAllowlistScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val config = remember { AssistantConfig(context) }

    var allowlistMode by remember { mutableStateOf(config.isAllowlistModeEnabled()) }
    var userPackages by remember { mutableStateOf(config.allowlistPackages.toSet()) }
    var installedApps by remember { mutableStateOf<List<AllowlistAppItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    // 0 = 全部, 1 = 已自选, 2 = 自动放行
    var filterTab by remember { mutableIntStateOf(0) }
    var showManualAddDialog by remember { mutableStateOf(false) }
    var manualPackageInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val ownPkg = context.packageName
            val list = ArrayList<AllowlistAppItem>()
            try {
                val apps = pm.getInstalledApplications(0)
                for (info in apps) {
                    val pkg = info.packageName ?: continue
                    if (pkg == ownPkg) continue
                    if (pm.getLaunchIntentForPackage(pkg) == null) continue
                    val label = try {
                        pm.getApplicationLabel(info)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
                    } catch (_: Throwable) {
                        pkg
                    }
                    val hasRule = try {
                        A11yRuleRepository.hasEnabledRuleForPackage(context, pkg)
                    } catch (_: Throwable) {
                        false
                    }
                    val autoReason = AutoTrackPackagePolicy.allowlistReason(pkg, emptySet(), hasRule)
                    list.add(AllowlistAppItem(label = label, packageName = pkg, autoReason = autoReason, installed = true))
                }
            } catch (_: Throwable) {
                // 忽略异常，保留空列表与手动添加兜底
            }
            list
        }
        installedApps = loaded
        loading = false
    }

    val mergedApps = remember(installedApps, userPackages) {
        val known = installedApps.map { it.packageName }.toHashSet()
        val extras = userPackages
            .filter { it !in known }
            .map { pkg ->
                val hasRule = try {
                    A11yRuleRepository.hasEnabledRuleForPackage(context, pkg)
                } catch (_: Throwable) {
                    false
                }
                AllowlistAppItem(
                    label = pkg,
                    packageName = pkg,
                    autoReason = AutoTrackPackagePolicy.allowlistReason(pkg, emptySet(), hasRule),
                    installed = false
                )
            }
        (extras + installedApps).sortedWith(
            compareBy<AllowlistAppItem>(
                {
                    when {
                        it.packageName in userPackages -> 0
                        it.autoReason.isNotEmpty() -> 1
                        else -> 2
                    }
                },
                { it.label.lowercase() },
                { it.packageName }
            )
        )
    }

    val displayedApps = remember(mergedApps, userPackages, searchQuery, filterTab) {
        val kw = searchQuery.trim()
        mergedApps.filter { item ->
            val tabMatch = when (filterTab) {
                1 -> item.packageName in userPackages
                2 -> item.autoReason.isNotEmpty()
                else -> true
            }
            if (!tabMatch) return@filter false
            if (kw.isEmpty()) true
            else item.label.contains(kw, ignoreCase = true) || item.packageName.contains(kw, ignoreCase = true)
        }
    }

    val autoCount = remember(mergedApps) { mergedApps.count { it.autoReason.isNotEmpty() } }

    fun toggleUserPackage(pkg: String, checked: Boolean) {
        if (checked) {
            config.addAllowlistPackage(pkg)
            userPackages = userPackages + pkg
        } else {
            config.removeAllowlistPackage(pkg)
            userPackages = userPackages - pkg
        }
    }

    MiuixAdaptiveScaffold(title = "监听范围", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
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
            item {
                SmallTitle(text = "范围模式")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "智能白名单（省电）",
                        summary = if (allowlistMode) {
                            "自动放行内置渠道、银行/支付特征应用、常见消费出行应用及已启用规则绑定的包，跳过无关应用"
                        } else {
                            "已切回全部第三方应用（除系统界面与桌面外均会扫描），耗电可能略高"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ThirdPartyAppsData, Color(0xFF5B6DF6)) },
                        checked = allowlistMode,
                        onCheckedChange = { checked ->
                            allowlistMode = checked
                            config.setAllowlistModeEnabled(checked)
                        }
                    )
                    ArrowPreference(
                        title = "手动添加包名",
                        summary = "适合无桌面图标或尚未安装的应用",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Add, Color(0xFF24B54B)) },
                        onClick = {
                            manualPackageInput = ""
                            showManualAddDialog = true
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "应用列表（自选 ${userPackages.size} · 自动放行 $autoCount）")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "搜索应用名或包名",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val tabs = listOf("全部", "已自选 (${userPackages.size})", "自动放行 ($autoCount)")
                        tabs.forEachIndexed { index, title ->
                            val selected = filterTab == index
                            MiuixSelectableChip(
                                text = title,
                                selected = selected,
                                onClick = { filterTab = index },
                                selectedContainerColor = MiuixTheme.colorScheme.primary,
                                unselectedContainerColor = MiuixTheme.colorScheme.surfaceVariant,
                                selectedContentColor = MiuixTheme.colorScheme.onPrimary,
                                unselectedContentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                selectedFontWeight = FontWeight.SemiBold,
                                unselectedFontWeight = FontWeight.Normal,
                                textStyle = TextStyle(fontSize = 12.sp),
                                cornerRadius = 999.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (loading) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "正在读取已安装应用…",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else if (displayedApps.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "没有匹配的应用",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                items(displayedApps, key = { it.packageName }) { item ->
                    val isUserSelected = item.packageName in userPackages
                    val isAuto = item.autoReason.isNotEmpty()
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (isAuto && !isUserSelected) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.label,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    MiuixTagBadge(
                                        text = item.autoReason,
                                        color = MiuixTheme.colorScheme.onPrimaryContainer,
                                        backgroundColor = MiuixTheme.colorScheme.primaryContainer,
                                        cornerRadius = 6.dp,
                                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = "${item.packageName} · 自动放行，无需手动勾选",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            MiuixSwitchPreference(
                                title = if (!item.installed) "${item.label}（未安装/无图标）" else item.label,
                                summary = if (isAuto) {
                                    "${item.packageName} · 同时命中「${item.autoReason}」"
                                } else {
                                    item.packageName
                                },
                                checked = isUserSelected,
                                onCheckedChange = { checked ->
                                    toggleUserPackage(item.packageName, checked)
                                }
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "说明：系统界面、选择器与各厂商桌面始终跳过，防止无意义扫描。开关与勾选实时生效，无需重启无障碍服务。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    val submitManualPackage: () -> Unit = {
        val pkg = manualPackageInput.trim()
        when {
            pkg.isEmpty() || !pkg.contains('.') -> {
                MiuixToastHelper.showShort(context, "请输入有效的包名")
            }
            pkg == context.packageName -> {
                MiuixToastHelper.showShort(context, "不能添加本应用自身")
            }
            else -> {
                toggleUserPackage(pkg, true)
                showManualAddDialog = false
                MiuixToastHelper.showShort(context, "已加入白名单：$pkg")
            }
        }
    }

    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showManualAddDialog,
            title = "手动添加包名",
            message = "输入要纳入白名单的应用包名（如 com.example.bank）",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { showManualAddDialog = false },
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "添加",
                        onClick = submitManualPackage,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = { showManualAddDialog = false }
        ) {
            TextField(
                value = manualPackageInput,
                onValueChange = { manualPackageInput = it },
                label = "应用包名",
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
            )
        }
    } else {
        WindowDialog(
            show = showManualAddDialog,
            title = "手动添加包名",
            summary = "输入要纳入白名单的应用包名（如 com.example.bank）",
            onDismissRequest = { showManualAddDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = manualPackageInput,
                    onValueChange = { manualPackageInput = it },
                    label = "应用包名",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showManualAddDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "添加",
                        onClick = submitManualPackage,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
