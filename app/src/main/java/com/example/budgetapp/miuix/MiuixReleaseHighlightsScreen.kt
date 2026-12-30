package com.example.budgetapp.miuix

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.SystemUpdate
import top.yukonga.miuix.kmp.icon.symbol.Update
import com.example.budgetapp.util.ReleaseHighlight
import com.example.budgetapp.util.ReleaseHighlightsManager
import com.example.budgetapp.util.UpdateAutoCheck
import com.example.budgetapp.util.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction

/**
 * 版本亮点与自动检测更新设置页：
 * - 展示当前版本及本地 release_highlights.json 中对应版本的更新日志；
 * - 「自动检测更新」默认关闭，开启后每次打开应用或回到前台都会在后台检查；
 * - 保留手动「检查更新」，复用关于页的结果弹窗，发现新版本可一键应用内下载安装。
 */
@Composable
internal fun MiuixReleaseHighlightsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val versionName = remember { UpdateChecker.localVersionName(context) }
    val localHighlight = remember(versionName) {
        if (versionName.isBlank()) null else ReleaseHighlightsManager.loadLocalOrCached(context, versionName)
    }
    val historyHighlights = remember(versionName) {
        val current = versionName.trim().removePrefix("v").removePrefix("V").substringBefore('-').trim()
        ReleaseHighlightsManager.loadAll(context).filter { it.version != current }
    }
    var highlight by remember(versionName) { mutableStateOf(localHighlight) }
    var loadingHighlights by remember(versionName) { mutableStateOf(false) }
    var autoCheckEnabled by remember { mutableStateOf(UpdateAutoCheck.isEnabled(context)) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateChecker.Result?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var historyExpanded by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    // 内置日志没有当前版本时，自动从 GitHub Releases 拉取对应版本的说明并缓存。
    LaunchedEffect(versionName) {
        if (localHighlight == null && versionName.isNotBlank()) {
            loadingHighlights = true
            val details = try {
                UpdateChecker.fetchReleaseDetails(versionName)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            if (details != null) {
                highlight = ReleaseHighlightsManager.cacheFromReleaseDetails(context, details)
            }
            loadingHighlights = false
        }
    }

    MiuixAdaptiveScaffold(title = "版本更新", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "当前版本")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (versionName.isBlank()) "布卡记账 · 未知版本" else "布卡记账 v$versionName",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        val currentHighlight = highlight
                        Text(
                            text = when {
                                loadingHighlights -> "正在从 GitHub 获取更新日志…"
                                currentHighlight?.title?.isNotBlank() == true -> currentHighlight.title
                                else -> "暂无更新日志"
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "本次更新")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    val currentHighlight = highlight
                    if (loadingHighlights) {
                        Text(
                            text = "正在从 GitHub 获取更新日志…",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    } else if (currentHighlight == null || (currentHighlight.summary.isBlank() && currentHighlight.items.isEmpty())) {
                        Text(
                            text = "暂无更新日志",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (currentHighlight.summary.isNotBlank()) {
                                Text(
                                    text = currentHighlight.summary,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                            currentHighlight.resolvedSections().forEach { section ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = section.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${section.items.size} 条",
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                                section.items.forEach { item ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "•",
                                            fontSize = 14.sp,
                                            lineHeight = 21.sp,
                                            color = MiuixTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = item,
                                            fontSize = 13.5.sp,
                                            lineHeight = 21.sp,
                                            color = MiuixTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (historyHighlights.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmallTitle(
                            text = "历史版本",
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = if (historyExpanded) "收起" else "展开",
                            onClick = { historyExpanded = !historyExpanded },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
                if (historyExpanded) {
                    historyHighlights.forEach { historyItem ->
                        item(key = "history_${historyItem.version}") {
                            MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = historyItem.title.ifBlank { "${historyItem.version} 版本亮点" },
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface
                                    )
                                    if (historyItem.summary.isNotBlank()) {
                                        Text(
                                            text = historyItem.summary,
                                            fontSize = 13.5.sp,
                                            lineHeight = 20.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        )
                                    }
                                    historyItem.resolvedSections().forEach { section ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = section.title,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiuixTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "${section.items.size} 条",
                                                fontSize = 10.5.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                        }
                                        section.items.forEach { line ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "•",
                                                    fontSize = 13.5.sp,
                                                    lineHeight = 20.sp,
                                                    color = MiuixTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = line,
                                                    fontSize = 13.5.sp,
                                                    lineHeight = 20.sp,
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

            item {
                SmallTitle(text = "更新检测")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "自动检测更新",
                        summary = "每次打开应用时在后台检查新版本；发现新版本时弹窗提示，不会自动下载或安装",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Update, Color(0xFF24B54B)) },
                        checked = autoCheckEnabled,
                        onCheckedChange = { checked ->
                            autoCheckEnabled = checked
                            UpdateAutoCheck.setEnabled(context, checked)
                            MiuixToastHelper.showShort(
                                context,
                                if (checked) "已开启自动检测更新" else "已关闭自动检测更新"
                            )
                        }
                    )
                    ArrowPreference(
                        title = "检查更新",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SystemUpdate, Color(0xFF2F7BFF)) },
                        summary = if (checkingUpdate) {
                            "正在检查更新…"
                        } else if (versionName.isBlank()) {
                            "当前版本 未知"
                        } else {
                            "当前版本 v$versionName"
                        },
                        onClick = {
                            if (checkingUpdate) return@ArrowPreference
                            checkingUpdate = true
                            scope.launch {
                                updateResult = UpdateChecker.check(versionName.trimStart('v', 'V'), force = true)
                                checkingUpdate = false
                                showUpdateDialog = true
                            }
                        }
                    )
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "自动检测仅在开启后联网访问 GitHub Releases，每次打开应用或回到前台都会检查；关闭后只会在你手动点击「检查更新」时联网。版本亮点优先读取应用内置文件，缺失时会自动从 GitHub Releases 获取并缓存；离线时仍可查看已缓存内容。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }

        // 弹窗必须放在 Scaffold 的内容 lambda 内：Miuix 的 OverlayDialog 依赖 Scaffold
        // 提供的 LocalRootDialogStates / LocalDialogStates 与 MiuixPopupHost 才能渲染。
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
    }
}

/** 升级后首次启动显示的本地版本亮点弹窗；也由「版本更新」页手动查看。 */
@Composable
internal fun ReleaseHighlightsDialog(
    show: Boolean,
    highlight: ReleaseHighlight?,
    onDismiss: () -> Unit
) {
    var lastHighlight by remember { mutableStateOf(highlight) }
    LaunchedEffect(highlight) {
        if (highlight != null) lastHighlight = highlight
    }
    val displayHighlight = highlight ?: lastHighlight
    val dialogTitle = displayHighlight?.title?.ifBlank { "版本亮点" } ?: "版本亮点"
    if (MiuixTheme.isCoui) {
        val highlightItems = displayHighlight?.items.orEmpty()
        CouiActionDialogHost(
            visible = show && highlight != null,
            title = dialogTitle,
            message = when {
                displayHighlight != null && displayHighlight.summary.isNotBlank() -> displayHighlight.summary
                highlightItems.isEmpty() -> "暂无更新日志"
                else -> null
            },
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "知道了",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = onDismiss,
            content = if (highlightItems.isNotEmpty()) {
                {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        highlightItems.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "•",
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                Text(
                                    text = item,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            } else null
        )
    } else {
        WindowDialog(
            show = show && highlight != null,
            title = dialogTitle,
            onDismissRequest = onDismiss
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (displayHighlight != null && displayHighlight.summary.isNotBlank()) {
                    Text(
                        text = displayHighlight.summary,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                val highlightItems = displayHighlight?.items.orEmpty()
                if (highlightItems.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .bookaVerticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        highlightItems.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "•",
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    color = MiuixTheme.colorScheme.primary
                                )
                                Text(
                                    text = item,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                } else if (displayHighlight?.summary.isNullOrBlank()) {
                    Text(
                        text = "暂无更新日志",
                        fontSize = 13.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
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