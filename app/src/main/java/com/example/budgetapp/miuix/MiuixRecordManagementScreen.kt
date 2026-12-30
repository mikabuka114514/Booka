package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Cycle
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import com.example.budgetapp.aa.AaSyncConfig
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.SwitchPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 记账管理：从记账页「更多」菜单或长按底部「记账」进入。
 * 账本、AA、分类、标签、周期记账与自动续费属于记账模块自身的功能管理，
 * 不再占用「设置」根页。
 */
@Composable
internal fun MiuixRecordManagementScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val navigator = LocalMiuixSettingsNavigator.current
    var multiLedgerEnabled by remember { mutableStateOf(LedgerManager.isMultiLedgerEnabled(context)) }
    var showMultiLedgerHintDialog by remember { mutableStateOf(false) }
    var showAaServerDialog by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(title = "记账管理", onBack = onBack) { paddingValues, _ ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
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
                SmallTitle(text = "账本与 AA")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "多账本",
                        summary = "开启后，长按底部「记账」图标可切换或管理账本",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Layers, Color(0xFF5B6DF6)) },
                        checked = multiLedgerEnabled,
                        onCheckedChange = { checked ->
                            multiLedgerEnabled = checked
                            HapticUtils.toggle(hostView, checked)
                            LedgerManager.setMultiLedgerEnabled(context, checked)
                            if (checked && !LedgerManager.hasShownFirstEnableHint(context)) {
                                LedgerManager.markFirstEnableHintShown(context)
                                showMultiLedgerHintDialog = true
                            } else {
                                MiuixToastHelper.showShort(
                                    context,
                                    if (checked) "多账本已开启，长按底部「记账」可管理账本" else "多账本已关闭，已自动汇总显示总账本"
                                )
                            }
                        }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.LedgerManager),
                        title = "账本管理",
                        summary = "切换、新建、归档账本，管理 AA 多人记账",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Book, Color(0xFF2F7BFF)) },
                        onClick = {
                            navigator?.invoke(MiuixSettingsRoute.LedgerManager)
                                ?: MiuixLedgerManagerActivity.start(context)
                        }
                    )
                    ArrowPreference(
                        title = "AA 同步服务器",
                        summary = if (AaSyncConfig.isConfigured(context)) {
                            "已配置 · 点击修改服务器地址与建房口令"
                        } else {
                            "Cloudflare Worker 自建服务（选填）"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.UploadCloud, Color(0xFF14B8A6)) },
                        onClick = { showAaServerDialog = true }
                    )
                }
            }

            item {
                SmallTitle(text = "分类与自动化")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.CategorySettings),
                        title = "分类预设设置",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFFFF8F1F)) },
                        onClick = { navigator?.invoke(MiuixSettingsRoute.CategorySettings) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.TagManager),
                        title = "标签管理",
                        summary = "统一查看、重命名或移除全部 #场景标签",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Tags, Color(0xFF7B61FF)) },
                        onClick = { navigator?.invoke(MiuixSettingsRoute.TagManager) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.LedgerIsolation),
                        title = "账本内容隔离",
                        summary = "在当前账本隐藏或全账本删除分类 / 标签 / 商户规则",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Lock, Color(0xFF6B7280)) },
                        onClick = { navigator?.invoke(MiuixSettingsRoute.LedgerIsolation) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.RecurringTransaction),
                        title = "周期记账设置",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Timer, Color(0xFF14B8A6)) },
                        onClick = { navigator?.invoke(MiuixSettingsRoute.RecurringTransaction) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AutoRenewal),
                        title = "自动续费设置",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Cycle, Color(0xFFEF4444)) },
                        onClick = { navigator?.invoke(MiuixSettingsRoute.AutoRenewal) }
                    )
                    ArrowPreference(
                        modifier = Modifier.navTransitionSource(MiuixSettingsRoute.AssetReminder),
                        title = "资产提醒",
                        summary = "余额不足与定期存款到期通知",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Alarm, Color(0xFFFF8F1F)) },
                        onClick = { navigator?.invoke(MiuixSettingsRoute.AssetReminder) }
                    )
                }
            }
        }

        val onOpenLedgerManager = {
            showMultiLedgerHintDialog = false
            navigator?.invoke(MiuixSettingsRoute.LedgerManager)
                ?: MiuixLedgerManagerActivity.start(context)
        }
        if (MiuixTheme.isCoui) {
            CouiConfirmDialog(
                visible = showMultiLedgerHintDialog,
                title = "已开启多账本",
                message = "长按底部导航栏「记账」图标，即可随时切换或管理账本。现在去管理账本吗？",
                confirmText = "去管理账本",
                cancelText = "知道了",
                onConfirm = onOpenLedgerManager,
                onDismissRequest = { showMultiLedgerHintDialog = false }
            )
        } else {
            WindowDialog(
                show = showMultiLedgerHintDialog,
                title = "已开启多账本",
                summary = "长按底部导航栏「记账」图标，即可随时切换或管理账本。现在去管理账本吗？",
                onDismissRequest = { showMultiLedgerHintDialog = false }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "知道了",
                        onClick = { showMultiLedgerHintDialog = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "去管理账本",
                        onClick = onOpenLedgerManager,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        AaServerConfigDialog(
            show = showAaServerDialog,
            onDismiss = { showAaServerDialog = false }
        )
    }
}