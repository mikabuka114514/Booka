package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.BackupManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.metrics.AutoTrackAccuracyMetrics
import com.example.budgetapp.keepalive.AccessibilityExitTracker
import com.example.budgetapp.keepalive.AccessibilityStatusHelper
import com.example.budgetapp.metrics.AutoTrackDiagnostics
import com.example.budgetapp.util.LedgerItemScope
import com.example.budgetapp.util.TagManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Icon
import com.example.budgetapp.design.IconButton
import com.example.budgetapp.design.Text
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AccessControl
import top.yukonga.miuix.kmp.icon.symbol.BatteryPowerSavingMode
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.RepairFill
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.util.Locale

// =====================================================================
// 统计模块显示（原统计页右上角底部抽屉的常驻设置页版本）
// =====================================================================

private data class StatsSectionOption(
    val key: String,
    val title: String,
    val subtitle: String
)

private val statsSectionOptions = listOf(
    StatsSectionOption("show_overview", "周期环比概览", "总收支、结余、日均与上周期环比涨跌"),
    StatsSectionOption("show_trend", "收支趋势", "收入、支出与净收支趋势图（支持折线 / 柱状切换）"),
    StatsSectionOption("show_expense_pie", "支出构成", "各消费分类占比环形图"),
    StatsSectionOption("show_income_pie", "收入构成", "各收入来源占比环形图"),
    StatsSectionOption("show_roles", "按角色统计", "按付款人/角色汇总支出金额与占比"),
    StatsSectionOption("show_top_expenses", "单笔大额 Top 5", "本周期金额最高的 5 笔支出"),
    StatsSectionOption("show_frequent_places", "高频去处 Top 5", "按备注商户聚合最常光顾的 5 个地方"),
    StatsSectionOption("show_tags", "场景标签专题", "按 #场景标签 跨分类汇总专题支出"),
    StatsSectionOption("show_habits", "消费习惯", "年视图 365 天热力图 / 月周时段分布"),
    StatsSectionOption("show_summary", "周期总结", "文字版收支、结余与加班汇总")
)

@Composable
internal fun MiuixStatsSectionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("stats_section_prefs", Context.MODE_PRIVATE) }
    val states = remember {
        mutableStateMapOf<String, Boolean>().apply {
            statsSectionOptions.forEach { put(it.key, prefs.getBoolean(it.key, true)) }
        }
    }
    val hideOvertime = remember { ThemeConfig.isHideOvertimeEnabled(context) }

    MiuixAdaptiveScaffold(title = "统计模块显示", onBack = onBack) { paddingValues, listState ->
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "统计页板块")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    statsSectionOptions.forEach { item ->
                        MiuixSwitchPreference(
                            title = item.title,
                            summary = if (item.key == "show_summary" && hideOvertime) {
                                "文字版收支与结余汇总"
                            } else {
                                item.subtitle
                            },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.GridView, Color(0xFF5B6DF6)) },
                            checked = states[item.key] ?: true,
                            onCheckedChange = { checked ->
                                states[item.key] = checked
                                prefs.edit().putBoolean(item.key, checked).apply()
                            }
                        )
                    }
                }
            }
            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = "恢复默认（全部显示）",
                        onClick = {
                            val editor = prefs.edit()
                            statsSectionOptions.forEach {
                                states[it.key] = true
                                editor.putBoolean(it.key, true)
                            }
                            editor.apply()
                            MiuixToastHelper.showShort(context, "已恢复全部统计板块")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// =====================================================================
// 自动记账准确率（AutoTrackAccuracyMetrics 的展示与清理入口）
// =====================================================================

private fun formatPercent(rate: Double): String =
    String.format(Locale.CHINA, "%.1f%%", rate * 100)

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurface
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun MiuixAccuracyMetricsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AutoTrackAccuracyMetrics.isEnabled(context)) }
    var refresh by remember { mutableIntStateOf(0) }
    val stats = remember(refresh) { AutoTrackAccuracyMetrics.snapshot(context) }
    val storedCount = remember(refresh) { AutoTrackAccuracyMetrics.storedEventCount(context) }
    val unreviewedAutoPosts = remember(refresh) { AutoTrackAccuracyMetrics.unreviewedAutoPostCount(context) }
    val learningChoices = remember(refresh) { AutoTrackAccuracyMetrics.learningChoiceCounts(context) }
    val report = remember(refresh) { AutoTrackAccuracyMetrics.buildAuditReport(context) }
    var showClearConfirm by remember { mutableStateOf(false) }

    MiuixAdaptiveScaffold(title = "AI 记账质量", onBack = onBack) { paddingValues, listState ->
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "本地度量")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "记录 AI 记账质量指标",
                        summary = "仅本机保留最近 500 条分类采纳样本与汇总计数，不记录金额/商户，不上传",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.DigitalStatistics, Color(0xFFEF4444)) },
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            AutoTrackAccuracyMetrics.setEnabled(context, checked)
                            refresh++
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "统计结果")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricRow("本地样本", "${stats.totalEvents} 条（已存 $storedCount 条）")
                        MetricRow("有分类建议样本", "${stats.withSuggestion} 条")
                        HorizontalDivider()
                        MetricRow("端到端采纳率（目标 ≥90%）", formatPercent(stats.endToEndRate()))
                        MetricRow("一级分类采纳率（目标 ≥95%）", formatPercent(stats.parentRate()))
                        MetricRow("二级分类采纳率（目标 ≥85%）", formatPercent(stats.subRate()))
                        MetricRow(
                            "纠错率（目标 <10%）",
                            if (stats.withSuggestion == 0L) "暂无样本" else formatPercent(stats.correctionRate())
                        )
                        HorizontalDivider()
                        MetricRow("模型辅助子集", "${stats.modelWithSuggestion} 条")
                        MetricRow(
                            "模型一级 / 二级采纳率",
                            "${formatPercent(stats.modelParentRate())} / ${formatPercent(stats.modelSubRate())}"
                        )
                        MetricRow("历史记忆建议样本", "${stats.historyMemoryWithSuggestion} 条")
                        MetricRow(
                            "历史记忆纠错率",
                            if (stats.historyMemoryWithSuggestion == 0L) "暂无确认样本"
                            else formatPercent(stats.historyMemoryCorrectionRate())
                        )
                        HorizontalDivider()
                        MetricRow("未核验自动入账", "$unreviewedAutoPosts 条")
                        MetricRow(
                            "学习范围（商户 / 品牌 / 仅本次）",
                            "${learningChoices.merchant} / ${learningChoices.brand} / ${learningChoices.none}"
                        )
                        Text(
                            text = "采纳率和历史记忆纠错率仅根据用户确认后提交的分类建议计算；未确认自动入账只统计笔数，不视为正确样本。样本不足时百分比不具统计意义。关闭上方开关后不再记录新数据，已有数据仍会保留。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                TextButton(
                    text = "复制审计报告",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("AI 记账质量审计报告", report))
                        MiuixToastHelper.showShort(context, "已复制审计报告")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                TextButton(
                    text = "清空本地度量",
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    val onConfirmClearMetrics = {
        AutoTrackAccuracyMetrics.clear(context)
        refresh++
        showClearConfirm = false
        MiuixToastHelper.showShort(context, "已清空本地度量")
    }
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = showClearConfirm,
            title = "清空本地度量",
            message = "删除本机 $storedCount 条采纳样本与汇总计数，不影响账单。",
            confirmText = "清空",
            cancelText = "取消",
            isDestructive = true,
            onConfirm = onConfirmClearMetrics,
            onDismissRequest = { showClearConfirm = false }
        )
    } else {
        WindowDialog(
            show = showClearConfirm,
            title = "清空本地度量",
            summary = "删除本机 $storedCount 条采纳样本与汇总计数，不影响账单。",
            onDismissRequest = { showClearConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "清空",
                    onClick = onConfirmClearMetrics,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// =====================================================================
// 无障碍诊断（AutoTrackDiagnostics 的只读展示与脱敏摘要导出）
// =====================================================================

@Composable
internal fun MiuixAutoTrackDiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    var refresh by remember { mutableIntStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(AutoTrackDiagnostics.isEnabled(context)) }
    val snapshot = remember(refresh) { AutoTrackDiagnostics.snapshot(context) }
    val serviceRunning = remember(refresh) {
        com.google.android.accessibility.selecttospeak.SelectToSpeakService.isRunning()
    }
    val systemEnabled = remember(refresh) { AutoTrackDiagnostics.isAutoTrackServiceEnabled(context) }
    val a11yStatus = remember(refresh) { AccessibilityStatusHelper.getStatus(context) }
    val lastExitSummary = remember(refresh) { AccessibilityExitTracker.latestSummary(context) }
    val isColorOs = remember { AccessibilityStatusHelper.isColorOs() }
    val appVersion = remember {
        try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode
            else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
            "${pi.versionName ?: "-"}($code)"
        } catch (_: Throwable) {
            ""
        }
    }
    val sdkInt = android.os.Build.VERSION.SDK_INT
    val summary = remember(refresh, serviceRunning, systemEnabled, appVersion) {
        AutoTrackDiagnostics.formatSummary(
            serviceRunning, systemEnabled, snapshot, System.currentTimeMillis(), appVersion, sdkInt
        )
    }
    val last = snapshot.lastScan
    fun pct(num: Int, den: Int): String =
        if (den <= 0) "--" else "${Math.round(num * 100.0 / den)}%"
    fun appLabel(pkg: String): String {
        if (pkg.isNullOrEmpty() || pkg == "unknown") return pkg
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Throwable) {
            pkg
        }
    }

    MiuixAdaptiveScaffold(title = "无障碍诊断", onBack = onBack) { paddingValues, listState ->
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "服务状态")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricRow("无障碍服务进程", if (serviceRunning) "运行中" else "未运行")
                        MetricRow("系统无障碍开关", if (systemEnabled) "已启用" else "未启用")
                        MetricRow(
                            "综合状态",
                            when {
                                systemEnabled && !serviceRunning -> "已启用但未绑定（可能被系统回收）"
                                a11yStatus == AccessibilityStatusHelper.Status.ENABLED_BUT_UNBOUND -> "已启用但未绑定（可能被系统回收）"
                                a11yStatus == AccessibilityStatusHelper.Status.SWITCH_OFF -> "开关已关闭"
                                else -> "运行正常"
                            }
                        )
                        if (!lastExitSummary.isNullOrBlank()) {
                            MetricRow("最近断线/自愈", lastExitSummary)
                        }
                        if (!serviceRunning || a11yStatus != AccessibilityStatusHelper.Status.RUNNING) {
                            MiuixArrowPreference(
                                title = if (systemEnabled) "前往重新开启无障碍" else "前往开启无障碍",
                                summary = if (systemEnabled) {
                                    "系统开关已开启但进程未运行，重新开关一次或排查后台限制"
                                } else {
                                    "打开系统无障碍设置以启用自动记账"
                                },
                                startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccessControl, Color(0xFF2F7BFF)) },
                                onClick = { AccessibilityStatusHelper.openAccessibilitySettings(context) }
                            )
                        }
                        MiuixArrowPreference(
                            title = if (isColorOs) "ColorOS 权限与后台限制排查" else "权限与后台限制排查",
                            summary = "检查受限设置、电池优化、自启动与自动撤回权限",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.BatteryPowerSavingMode, Color(0xFF24B54B)) },
                            onClick = { navigator?.invoke(MiuixSettingsRoute.KeepAliveSettings) }
                        )
                        MiuixSwitchPreference(
                            title = "记录诊断统计",
                            summary = "仅本机按应用包名计数，不记录金额/商户/页面原文；关闭后不再记录新数据",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.RepairFill, Color(0xFF6B7280)) },
                            checked = enabled,
                            onCheckedChange = { checked ->
                                enabled = checked
                                AutoTrackDiagnostics.setEnabled(context, checked)
                                refresh++
                            }
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "最近一次扫描")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricRow("时间", if (last.timeMs > 0L) AutoTrackDiagnostics.formatTime(last.timeMs) else "暂无记录")
                        MetricRow(
                            "应用",
                            if (last.pkg.isNullOrEmpty()) "-" else {
                                val label = appLabel(last.pkg)
                                if (label == last.pkg) last.pkg else "$label（${last.pkg}）"
                            }
                        )
                        MetricRow("root 文本", "${last.rootChars} 字符 / ${last.lineCount} 行")
                        MetricRow(
                            "解析结果",
                            when (last.parseOk) {
                                1 -> "成功"
                                0 -> "失败"
                                else -> "未解析"
                            }
                        )
                        MetricRow(
                            "valueLines 回退",
                            if (!last.fallbackTriggered) "未触发" else if (last.fallbackSuccess) "触发且成功" else "触发但失败"
                        )
                        MetricRow("OCR 兜底", if (last.ocrTriggered) "已触发" else "未触发")
                        MetricRow(
                            "遮挡过滤",
                            if (last.overlayApplied) "生效（剔除 ${last.overlayFilteredLines} 行）" else "未生效"
                        )
                        MetricRow(
                            "最近拒绝原因",
                            if (last.rejectReason.isNullOrEmpty()) "无" else last.rejectReason
                        )
                        HorizontalDivider()
                        MetricRow(
                            "统计起始",
                            if (snapshot.firstRecordMs > 0L) AutoTrackDiagnostics.formatTime(snapshot.firstRecordMs) else "暂无"
                        )
                        MetricRow(
                            "最近一分钟（事件 / 扫描）",
                            if (snapshot.rate.windowEndMs > 0L)
                                "${snapshot.rate.eventsPerMinute} / ${snapshot.rate.scansPerMinute}"
                            else "暂无数据"
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "按渠道统计")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (snapshot.channels.isEmpty()) {
                            Text(
                                text = "暂无统计数据，触发一次自动记账扫描后再查看。",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        } else {
                            snapshot.channels.forEachIndexed { index, c ->
                                if (index > 0) HorizontalDivider()
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val label = appLabel(c.pkg)
                                    Text(
                                        text = if (label == c.pkg) c.pkg else "$label（${c.pkg}）",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "扫描 ${c.scans} · 解析成功 ${c.parseSuccess} / 失败 ${c.parseFail}（成功率 ${pct(c.parseSuccess, c.parseSuccess + c.parseFail)}）",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Text(
                                        text = "valueLines 回退 ${c.fallbackTriggered}（成功 ${c.fallbackSuccess}，触发率 ${pct(c.fallbackTriggered, c.scans)}）· OCR 触发 ${c.ocrTriggered}（成功 ${c.ocrSuccess} / 失败 ${c.ocrFail}）",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    Text(
                                        text = "遮挡过滤 ${c.overlayApplied} 次（剔除 ${c.overlayFilteredLines} 行）· 弹窗 ${c.confirmPopup} · 自动入账 ${c.autoPosted} · 拒绝 ${c.rejectCount}",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                    if (c.overlayDiffMore > 0 || c.overlayDiffLess > 0) {
                                        Text(
                                            text = "中心点/重叠法差异：多剔 ${c.overlayDiffMore} 行 / 少剔 ${c.overlayDiffLess} 行",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    if (c.rejectReasons.isNotEmpty()) {
                                        val reasons = c.rejectReasons.entries.joinToString("；") {
                                            "${it.key}×${it.value}"
                                        }
                                        Text(
                                            text = "拒绝原因：$reasons",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                TextButton(
                    text = "刷新",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { refresh++ },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                TextButton(
                    text = "查看运行日志",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { navigator?.invoke(MiuixSettingsRoute.AutoTrackLog) },
                    modifier = Modifier.fillMaxWidth().navTransitionSource(MiuixSettingsRoute.AutoTrackLog)
                )
            }

            item {
                TextButton(
                    text = "复制脱敏摘要",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("自动记账诊断摘要", summary))
                        MiuixToastHelper.showShort(context, "已复制脱敏摘要")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                TextButton(
                    text = "清空统计",
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    val onConfirmClearDiagnostics = {
        AutoTrackDiagnostics.clear(context)
        refresh++
        showClearConfirm = false
        MiuixToastHelper.showShort(context, "已清空诊断统计")
    }
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = showClearConfirm,
            title = "清空诊断统计",
            message = "删除本机全部按渠道诊断计数与最近扫描快照，不影响账单与日志。",
            confirmText = "清空",
            cancelText = "取消",
            isDestructive = true,
            onConfirm = onConfirmClearDiagnostics,
            onDismissRequest = { showClearConfirm = false }
        )
    } else {
        WindowDialog(
            show = showClearConfirm,
            title = "清空诊断统计",
            summary = "删除本机全部按渠道诊断计数与最近扫描快照，不影响账单与日志。",
            onDismissRequest = { showClearConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "清空",
                    onClick = onConfirmClearDiagnostics,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// =====================================================================
// 标签管理（全部 #场景标签 的集中入口，支持查看详情与移除）
// =====================================================================

@Composable
internal fun MiuixTagManagerScreen(viewModel: FinanceViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val allTransactions by viewModel.allTransactions.observeAsState(emptyList())
    var recentVersion by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    val tagItems = remember(allTransactions, recentVersion) {
        val counts = LinkedHashMap<String, Int>()
        for (tx in allTransactions) {
            if (!tx.isSettled) continue
            for (tag in TagManager.parseTags(tx.tags)) {
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        for (tag in TagManager.getRecentTags(context)) {
            if (!counts.containsKey(tag)) counts[tag] = 0
        }
        counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key.lowercase(Locale.ROOT) }
            )
            .map { it.key to it.value }
    }

    val scopeLedgerIdForList = LedgerItemScope.activeScopeLedgerId(context)
    MiuixAdaptiveScaffold(title = "标签管理", onBack = onBack) { paddingValues, listState ->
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (tagItems.isEmpty()) {
                item {
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "暂无场景标签",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "在记账备注中输入 #标签（如 #旅行 #报销）即可自动创建，添加后会出现在这里统一管理。",
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            } else {
                item {
                    SmallTitle(text = "全部场景标签（${tagItems.size}）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            tagItems.forEachIndexed { index, (tag, count) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navTransitionSource(MiuixSettingsRoute.TagDetail(tag))
                                        .clickable {
                                            navigator?.invoke(MiuixSettingsRoute.TagDetail(tag))
                                                ?: MiuixTagDetailActivity.start(context, tag)
                                        }
                                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "#$tag",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                        val scopeSuffix = if (scopeLedgerIdForList > 0L) {
                                            when {
                                                LedgerItemScope.isHiddenInLedger(
                                                    context, LedgerItemScope.KIND_TAG, tag, scopeLedgerIdForList
                                                ) -> " · 当前账本已隐藏"
                                                LedgerItemScope.getOriginLedgerId(
                                                    context, LedgerItemScope.KIND_TAG, tag
                                                ).let { it > 0L && it != scopeLedgerIdForList } -> " · 仅其他账本可用"
                                                LedgerItemScope.getOriginLedgerId(
                                                    context, LedgerItemScope.KIND_TAG, tag
                                                ) == scopeLedgerIdForList -> " · 本账本专属"
                                                else -> ""
                                            }
                                        } else ""
                                        Text(
                                            text = (if (count > 0) {
                                                "$count 笔账单 · 点击查看详情、重命名"
                                            } else {
                                                "暂无账单关联 · 仅存在于常用标签"
                                            }) + scopeSuffix,
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    IconButton(onClick = { pendingDelete = tag }) {
                                        Icon(
                                            imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                                            contentDescription = "移除标签",
                                            tint = MiuixTheme.colorScheme.error
                                        )
                                    }
                                }
                                if (index < tagItems.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = "移除标签只会清掉账单上的标签，不会删除账单本身；点击某个标签可进入详情页重命名。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }

    val deleteTarget = pendingDelete
    val scopeLedgerId = LedgerItemScope.activeScopeLedgerId(context)
    val hiddenInScope = deleteTarget != null && scopeLedgerId > 0L &&
            LedgerItemScope.isHiddenInLedger(
                context, LedgerItemScope.KIND_TAG, deleteTarget.orEmpty(), scopeLedgerId
            )
    val tagDialogTitle = if (scopeLedgerId > 0L && hiddenInScope) {
        "标签 #${deleteTarget.orEmpty()}"
    } else {
        "移除标签 #${deleteTarget.orEmpty()}"
    }
    val tagDialogSummary = if (scopeLedgerId > 0L) {
        "可仅从当前账本隐藏（不影响其他账本的账单与选择），或彻底从全账本移除。"
    } else {
        "从所有关联账单移除该标签，不删除账单。"
    }
    val onToggleLedgerHide = {
        val target = deleteTarget
        if (target != null) {
            pendingDelete = null
            if (hiddenInScope) {
                LedgerItemScope.unhideInLedger(
                    context, LedgerItemScope.KIND_TAG, target, scopeLedgerId
                )
                MiuixToastHelper.showShort(context, "已恢复 #$target 在当前账本可选")
            } else {
                LedgerItemScope.hideInLedger(
                    context, LedgerItemScope.KIND_TAG, target, scopeLedgerId
                )
                MiuixToastHelper.showShort(context, "已仅在当前账本隐藏 #$target")
            }
            recentVersion++
        }
    }
    val onRemoveTagAllLedgers = {
        val target = deleteTarget
        if (target != null) {
            pendingDelete = null
            val snapshot = allTransactions.filter { TagManager.hasTag(it, target) }
            AppDatabase.databaseWriteExecutor.execute {
                val dao = AppDatabase.getDatabase(context).transactionDao()
                for (tx in snapshot) {
                    val remaining = TagManager.parseTags(tx.tags)
                        .filterNot { it.equals(target, ignoreCase = true) }
                    tx.tags = TagManager.encodeTags(remaining)
                    dao.update(tx)
                }
                TagManager.removeRecentTag(context, target)
                LedgerItemScope.removeFromScope(context, LedgerItemScope.KIND_TAG, target)
                BackupManager.triggerAutoUploadIfEnabled(context)
            }
            recentVersion++
            MiuixToastHelper.showShort(context, "已从全账本移除标签 #$target")
        }
    }
    if (MiuixTheme.isCoui) {
        val destructiveColors = CouiButtonDefaults.secondaryColors().copy(
            content = MiuixTheme.colorScheme.error,
            disabledContent = MiuixTheme.colorScheme.error.copy(alpha = 0.38f)
        )
        val rows = buildList {
            if (scopeLedgerId > 0L) {
                add(
                    listOf(
                        CouiDialogAction(
                            text = if (hiddenInScope) "取消隐藏（恢复当前账本可选）" else "仅从当前账本隐藏",
                            onClick = onToggleLedgerHide,
                            style = CouiButtonStyle.Secondary
                        )
                    )
                )
            }
            add(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { pendingDelete = null },
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "全账本移除",
                        onClick = onRemoveTagAllLedgers,
                        style = CouiButtonStyle.Secondary,
                        colors = destructiveColors
                    )
                )
            )
        }
        CouiActionDialogHost(
            visible = deleteTarget != null,
            title = tagDialogTitle,
            message = tagDialogSummary,
            actionRows = rows,
            onDismissRequest = { pendingDelete = null }
        )
    } else {
        WindowDialog(
            show = deleteTarget != null,
            title = tagDialogTitle,
            summary = tagDialogSummary,
            onDismissRequest = { pendingDelete = null }
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (scopeLedgerId > 0L) {
                    TextButton(
                        text = if (hiddenInScope) "取消隐藏（恢复当前账本可选）" else "仅从当前账本隐藏",
                        onClick = onToggleLedgerHide,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { pendingDelete = null },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "全账本移除",
                        onClick = onRemoveTagAllLedgers,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
