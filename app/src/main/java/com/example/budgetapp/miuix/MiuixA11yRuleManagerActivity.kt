package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.budgetapp.a11y.A11yNodeSnapshot
import com.example.budgetapp.a11y.A11yRule
import com.example.budgetapp.a11y.A11yRuleEngine
import top.yukonga.miuix.kmp.icon.symbol.AccessControl
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.icon.symbol.SecurityStatus
import top.yukonga.miuix.kmp.icon.symbol.SystemUpdate
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import com.example.budgetapp.a11y.A11yRuleRepository
import com.example.budgetapp.a11y.A11ySnapshotStore
import com.example.budgetapp.a11y.CapturedNode
import com.example.budgetapp.a11y.FieldSelector
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.CouiConfirmDialog
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.SwitchPreference
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 无障碍规则管理、规则集导入/导出、编辑器与沙盒试跑页（Miuix 风格）。
 */
class MiuixA11yRuleManagerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)

        val initialSnapshotId = intent.getStringExtra(EXTRA_SNAPSHOT_ID)
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                MiuixA11yRuleManagerRoot(
                    initialSnapshotId = initialSnapshotId,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_SNAPSHOT_ID = "extra_a11y_snapshot_id"

        @JvmStatic
        fun start(context: Context) {
            context.startActivity(Intent(context, MiuixA11yRuleManagerActivity::class.java))
        }

        @JvmStatic
        fun startFromSnapshot(context: Context, snapshotId: String) {
            val intent = Intent(context, MiuixA11yRuleManagerActivity::class.java).apply {
                putExtra(EXTRA_SNAPSHOT_ID, snapshotId)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
internal fun MiuixA11yRuleManagerRoot(
    initialSnapshotId: String?,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    var rules by remember { mutableStateOf(A11yRuleRepository.loadRules(context)) }
    var engineEnabled by remember { mutableStateOf(A11yRuleRepository.isRuleEngineEnabled(context)) }
    var legacyFallbackEnabled by remember { mutableStateOf(A11yRuleRepository.isLegacyFallbackEnabled(context)) }

    // 若从日志节点快照一键跳转进来，直接打开新建规则编辑器并预填包名/页面
    var editingRule by remember {
        val snap = A11ySnapshotStore.getById(context, initialSnapshotId)
        val initial = if (snap != null) {
            A11yRule(
                id = UUID.randomUUID().toString(),
                name = "${snap.appName.ifBlank { snap.packageName }} · 自定义规则",
                enabled = true,
                priority = 95,
                isBuiltIn = false,
                packageName = snap.packageName,
                activityContains = snap.activityName.substringAfterLast('.').let { shortCls ->
                    if (shortCls.equals("FrameLayout", true) ||
                        shortCls.equals("LinearLayout", true) ||
                        shortCls.equals("RelativeLayout", true) ||
                        shortCls.equals("ViewGroup", true) ||
                        shortCls.equals("Dialog", true)
                    ) "" else shortCls
                },
                mustContainTexts = emptyList(),
                amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "[¥￥]?\\s*([0-9]+\\.[0-9]{2})")
            )
        } else null
        mutableStateOf(initial)
    }
    var editorSnapshotId by remember { mutableStateOf(initialSnapshotId) }

    if (editingRule != null) {
        BackHandler {
            editingRule = null
            editorSnapshotId = null
        }
        MiuixA11yRuleEditorScreen(
            initialRule = editingRule!!,
            preferredSnapshotId = editorSnapshotId,
            onBack = {
                editingRule = null
                editorSnapshotId = null
            },
            onSave = { saved ->
                rules = A11yRuleRepository.upsertRule(context, saved)
                MiuixToastHelper.showShort(context, "已保存规则「${saved.name}」")
                editingRule = null
                editorSnapshotId = null
            },
            onDelete = { ruleId ->
                rules = A11yRuleRepository.deleteRule(context, ruleId)
                MiuixToastHelper.showShort(context, "已删除规则")
                editingRule = null
                editorSnapshotId = null
            }
        )
        return
    }

    // 导入/导出弹窗与 SAF 启动器
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showPasteImportDialog by remember { mutableStateOf(false) }
    var showHotUpdateDialog by remember { mutableStateOf(false) }
    val defaultRulePackUrl = "https://github.com/mikabuka114514/Booka/releases/download/packs-v1/recognition_rules.json"
    var hotUpdateUrl by remember { mutableStateOf(defaultRulePackUrl) }
    var hasRulePackOverride by remember {
        mutableStateOf(com.example.budgetapp.recognition.RecognitionRulePackUpdater.hasOverride(context))
    }
    var pasteJsonText by remember { mutableStateOf("") }
    var importMergeMode by remember { mutableStateOf(true) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = A11yRuleRepository.exportRuleSetJson(context)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                MiuixToastHelper.showShort(context, "规则集已导出为 JSON 文件")
            } catch (e: Throwable) {
                MiuixToastHelper.showShort(context, "导出失败：${e.message}")
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val res = A11yRuleRepository.importRuleSetJson(context, raw, merge = importMergeMode)
                if (res.success) {
                    rules = A11yRuleRepository.loadRules(context)
                }
                MiuixToastHelper.showShort(context, res.message)
            } catch (e: Throwable) {
                MiuixToastHelper.showShort(context, "读取文件失败：${e.message}")
            }
        }
    }

    val isDark = MiuixTheme.isDark
    val builtInBadgeBg = if (isDark) Color(0x2E4B91FF) else Color(0x1E3482FF)
    val customBadgeBg = if (isDark) Color(0x2E34D399) else Color(0x1E1EB57A)
    val customBadgeFg = if (isDark) Color(0xFF34D399) else Color(0xFF1EB57A)

    MiuixAdaptiveScaffold(
        title = "无障碍规则管理",
        onBack = onFinish,
        actions = {
            MiuixTopBarCircleButton(
                symbol = MiuixIcons.Symbol.Add,
                contentDescription = "新建规则",
                onClick = {
                    editorSnapshotId = null
                    editingRule = A11yRule(
                        id = UUID.randomUUID().toString(),
                        name = "",
                        enabled = true,
                        priority = 95,
                        isBuiltIn = false
                    )
                },
                modifier = Modifier.padding(end = 14.dp)
            )
        }
    ) { contentPadding, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SmallTitle(text = "引擎配置")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "启用无障碍规则引擎",
                        summary = "按优先级匹配下方已启用的规则集，命中后自动提取金额/备注/资产/时间",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.AccessControl, Color(0xFF2F7BFF)) },
                        checked = engineEnabled,
                        onCheckedChange = {
                            engineEnabled = it
                            A11yRuleRepository.setRuleEngineEnabled(context, it)
                        }
                    )
                    SwitchPreference(
                        title = "保留内置兜底引擎",
                        summary = "当规则集未命中时，自动回退至原有的微信/支付宝内置解析逻辑",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SecurityStatus, Color(0xFF24B54B)) },
                        checked = legacyFallbackEnabled,
                        onCheckedChange = {
                            legacyFallbackEnabled = it
                            A11yRuleRepository.setLegacyFallbackEnabled(context, it)
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "规则集导入与导出")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "导出规则集",
                        summary = "支持导出 JSON 文件或复制到剪贴板分享",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.UploadCloud, Color(0xFF2F7BFF)) },
                        onClick = { showExportDialog = true }
                    )
                    ArrowPreference(
                        title = "导入规则集",
                        summary = "从 JSON 文件或剪贴板导入（支持合并或覆盖）",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Download, Color(0xFF24B54B)) },
                        onClick = { showImportDialog = true }
                    )
                    ArrowPreference(
                        title = "恢复默认规则集",
                        summary = "重置为应用内置的微信、支付宝、云闪付、美团默认规则",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Reset, Color(0xFFFF8F1F)) },
                        onClick = { showResetConfirm = true }
                    )
                    ArrowPreference(
                        title = "热更新内置识别规则包",
                        summary = if (hasRulePackOverride) {
                            "已启用远端覆盖包（点击更新或恢复纯内置）"
                        } else {
                            "从 JSON URL 拉取兜底规则，不影响自定义规则"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.SystemUpdate, Color(0xFF7B61FF)) },
                        onClick = {
                            hasRulePackOverride = com.example.budgetapp.recognition.RecognitionRulePackUpdater.hasOverride(context)
                            showHotUpdateDialog = true
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "规则列表（${rules.count { it.enabled }}/${rules.size} 已启用）")
            }

            items(rules, key = { it.id }) { rule ->
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editorSnapshotId = null
                                editingRule = rule
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = rule.name.ifBlank { "未命名规则" },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                MiuixTagBadge(
                                    text = if (rule.isBuiltIn) "默认" else "自定义",
                                    color = if (rule.isBuiltIn) MiuixTheme.colorScheme.primary else customBadgeFg,
                                    backgroundColor = if (rule.isBuiltIn) builtInBadgeBg else customBadgeBg,
                                    cornerRadius = 6.dp,
                                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                    fontSize = 10.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${rule.packageName.ifBlank { "未设包名" }} · 优先级 ${rule.priority}",
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val mustStr = if (rule.mustContainTexts.isNotEmpty()) {
                                "必含：${rule.mustContainTexts.joinToString("、")}"
                            } else {
                                "页面：${rule.activityContains.ifBlank { "任意页面" }}"
                            }
                            Text(
                                text = mustStr,
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        com.example.budgetapp.design.Switch(
                            checked = rule.enabled,
                            onCheckedChange = { checked ->
                                rules = A11yRuleRepository.upsertRule(context, rule.copy(enabled = checked))
                            }
                        )
                    }
                }
            }
        }
    }

    // 导出方式弹窗
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showExportDialog,
            title = "导出规则集",
            message = "共 ${rules.size} 条规则，选择导出方式：",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "复制到剪贴板（JSON 文本）",
                        onClick = {
                            showExportDialog = false
                            val json = A11yRuleRepository.exportRuleSetJson(context)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("布卡记账_无障碍规则集", json))
                            MiuixToastHelper.showShort(context, "已复制 ${rules.size} 条规则到剪贴板")
                        },
                        style = CouiButtonStyle.Primary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "导出为本地 .json 文件",
                        onClick = {
                            showExportDialog = false
                            val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date())
                            com.example.budgetapp.util.PickerGuard.begin()
                            exportFileLauncher.launch("布卡记账_无障碍规则集_$ts.json")
                        },
                        style = CouiButtonStyle.Secondary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { showExportDialog = false },
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = { showExportDialog = false }
        )
    } else {
        WindowDialog(
            show = showExportDialog,
            title = "导出规则集",
            summary = "共 ${rules.size} 条规则，选择导出方式：",
            onDismissRequest = { showExportDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = "复制到剪贴板（JSON 文本）",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        showExportDialog = false
                        val json = A11yRuleRepository.exportRuleSetJson(context)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("布卡记账_无障碍规则集", json))
                        MiuixToastHelper.showShort(context, "已复制 ${rules.size} 条规则到剪贴板")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "导出为本地 .json 文件",
                    onClick = {
                        showExportDialog = false
                        val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date())
                        com.example.budgetapp.util.PickerGuard.begin()
                        exportFileLauncher.launch("布卡记账_无障碍规则集_$ts.json")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "取消",
                    onClick = { showExportDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // 导入方式弹窗
    val onImportFromClipboard = {
        showImportDialog = false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        pasteJsonText = clip
        showPasteImportDialog = true
    }
    val onImportFromFile = {
        showImportDialog = false
        com.example.budgetapp.util.PickerGuard.begin()
        importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showImportDialog,
            title = "导入规则集",
            message = "可选择合并到现有规则或完全覆盖：",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "从剪贴板粘贴 JSON",
                        onClick = onImportFromClipboard,
                        style = CouiButtonStyle.Primary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "选择本地 .json 文件",
                        onClick = onImportFromFile,
                        style = CouiButtonStyle.Secondary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = { showImportDialog = false },
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = { showImportDialog = false }
        ) {
            MiuixSlidingTabRow(
                tabs = listOf("合并导入", "覆盖导入"),
                selectedTabIndex = if (importMergeMode) 0 else 1,
                onTabSelected = { importMergeMode = (it == 0) }
            )
        }
    } else {
        WindowDialog(
            show = showImportDialog,
            title = "导入规则集",
            summary = "可选择合并到现有规则或完全覆盖：",
            onDismissRequest = { showImportDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MiuixSlidingTabRow(
                    tabs = listOf("合并导入", "覆盖导入"),
                    selectedTabIndex = if (importMergeMode) 0 else 1,
                    onTabSelected = { importMergeMode = (it == 0) }
                )
                TextButton(
                    text = "从剪贴板粘贴 JSON",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = onImportFromClipboard,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "选择本地 .json 文件",
                    onClick = onImportFromFile,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    text = "取消",
                    onClick = { showImportDialog = false },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // 热更新内置识别规则包弹窗
    val hotUpdateBody: @Composable () -> Unit = {
        TextField(
            value = hotUpdateUrl,
            onValueChange = { hotUpdateUrl = it },
            label = "规则包 JSON URL",
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
    val onRestoreBuiltIn: () -> Unit = {
        com.example.budgetapp.recognition.RecognitionRulePackUpdater.clearOverride(context)
        rules = A11yRuleRepository.loadRules(context)
        hasRulePackOverride = false
        showHotUpdateDialog = false
        MiuixToastHelper.showShort(context, "已清除远端规则覆盖包")
    }
    val onHotUpdateConfirm: () -> Unit = {
        val url = hotUpdateUrl.trim()
        if (url.isEmpty()) {
            MiuixToastHelper.showShort(context, "请输入规则包 URL")
        } else {
            showHotUpdateDialog = false
            com.example.budgetapp.recognition.RecognitionRulePackUpdater.fetchAndSaveAsync(
                context,
                url,
                object : com.example.budgetapp.recognition.RecognitionRulePackUpdater.Callback {
                    override fun onSuccess(version: Int, file: java.io.File) {
                        hasRulePackOverride = true
                        rules = A11yRuleRepository.loadRules(context)
                        MiuixToastHelper.showShort(context, "规则包已更新（v$version）")
                    }
                    override fun onError(message: String) {
                        MiuixToastHelper.showShort(context, "更新失败：$message")
                    }
                }
            )
        }
    }
    if (MiuixTheme.isCoui) {
        val hotRows = buildList {
            if (hasRulePackOverride) {
                add(listOf(CouiDialogAction(text = "恢复纯内置", onClick = onRestoreBuiltIn, style = CouiButtonStyle.Secondary)))
            }
            add(
                listOf(
                    CouiDialogAction(text = "取消", onClick = { showHotUpdateDialog = false }, style = CouiButtonStyle.Secondary),
                    CouiDialogAction(text = "拉取更新", onClick = onHotUpdateConfirm, style = CouiButtonStyle.Primary)
                )
            )
        }
        CouiActionDialogHost(
            visible = showHotUpdateDialog,
            title = "热更新内置识别规则包",
            message = "输入规则包 JSON URL（支持词表与内置规则热更新，不覆盖自定义规则与开关）",
            actionRows = hotRows,
            onDismissRequest = { showHotUpdateDialog = false },
            content = { hotUpdateBody() }
        )
    } else {
        WindowDialog(
            show = showHotUpdateDialog,
            title = "热更新内置识别规则包",
            summary = "输入规则包 JSON URL（支持词表与内置规则热更新，不覆盖自定义规则与开关）",
            onDismissRequest = { showHotUpdateDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                hotUpdateBody()
                if (hasRulePackOverride) {
                    TextButton(text = "恢复纯内置", onClick = onRestoreBuiltIn, modifier = Modifier.fillMaxWidth())
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(text = "取消", onClick = { showHotUpdateDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "拉取更新",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onHotUpdateConfirm,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // 剪贴板粘贴导入弹窗
    val pasteImportBody: @Composable () -> Unit = {
        TextField(
            value = pasteJsonText,
            onValueChange = { pasteJsonText = it },
            label = "粘贴规则集 JSON",
            maxLines = 6,
            modifier = Modifier.fillMaxWidth()
        )
    }
    val onPasteImportConfirm: () -> Unit = {
        val res = A11yRuleRepository.importRuleSetJson(context, pasteJsonText, merge = importMergeMode)
        if (res.success) {
            rules = A11yRuleRepository.loadRules(context)
            showPasteImportDialog = false
        }
        MiuixToastHelper.showShort(context, res.message)
    }
    val pasteTitle = if (importMergeMode) "合并导入规则集" else "覆盖导入规则集"
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showPasteImportDialog,
            title = pasteTitle,
            actionRows = listOf(
                listOf(
                    CouiDialogAction(text = "取消", onClick = { showPasteImportDialog = false }, style = CouiButtonStyle.Secondary),
                    CouiDialogAction(text = "确认导入", onClick = onPasteImportConfirm, style = CouiButtonStyle.Primary)
                )
            ),
            onDismissRequest = { showPasteImportDialog = false },
            content = { pasteImportBody() }
        )
    } else {
        WindowDialog(
            show = showPasteImportDialog,
            title = pasteTitle,
            onDismissRequest = { showPasteImportDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pasteImportBody()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(text = "取消", onClick = { showPasteImportDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "确认导入",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onPasteImportConfirm,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // 恢复默认确认弹窗
    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = showResetConfirm,
            title = "恢复默认规则集",
            message = "将重置为内置默认规则集，当前自定义规则会被替换（建议先导出备份）。",
            confirmText = "确认恢复",
            cancelText = "取消",
            onConfirm = {
                showResetConfirm = false
                rules = A11yRuleRepository.resetToDefaults(context)
                MiuixToastHelper.showShort(context, "已恢复默认规则集")
            },
            onDismissRequest = { showResetConfirm = false }
        )
    } else {
        WindowDialog(
            show = showResetConfirm,
            title = "恢复默认规则集",
            summary = "将重置为内置默认规则集，当前自定义规则会被替换（建议先导出备份）。",
            onDismissRequest = { showResetConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showResetConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认恢复",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        showResetConfirm = false
                        rules = A11yRuleRepository.resetToDefaults(context)
                        MiuixToastHelper.showShort(context, "已恢复默认规则集")
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MiuixA11yRuleEditorScreen(
    initialRule: A11yRule,
    preferredSnapshotId: String?,
    onBack: () -> Unit,
    onSave: (A11yRule) -> Unit,
    onDelete: (String) -> Unit
) {
    val context = LocalContext.current
    val isDark = MiuixTheme.isDark
    val snapshots = remember { A11ySnapshotStore.loadSnapshots(context) }

    var name by remember { mutableStateOf(initialRule.name) }
    var packageName by remember { mutableStateOf(initialRule.packageName) }
    var activityContains by remember { mutableStateOf(initialRule.activityContains) }
    var mustContainText by remember { mutableStateOf(initialRule.mustContainTexts.joinToString(", ")) }
    var mustNotContainText by remember { mutableStateOf(initialRule.mustNotContainTexts.joinToString(", ")) }
    var txTypeMode by remember { mutableIntStateOf(initialRule.txTypeMode) }
    var triggerMode by remember {
        mutableIntStateOf(A11yRule.normalizeRealtimeTriggerMode(initialRule.triggerMode))
    }
    var fixedCategory by remember { mutableStateOf(initialRule.fixedCategory) }
    var priorityText by remember { mutableStateOf(initialRule.priority.toString()) }
    var cooldownText by remember { mutableStateOf(initialRule.cooldownSeconds.toString()) }

    var amountSel by remember { mutableStateOf(initialRule.amountSelector) }
    var remarkSel by remember { mutableStateOf(initialRule.remarkSelector) }
    var assetSel by remember { mutableStateOf(initialRule.assetSelector) }
    var timeSel by remember { mutableStateOf(initialRule.timeSelector) }

    // 沙盒试跑选中的快照
    var selectedSnapIdx by remember {
        val idx = snapshots.indexOfFirst { it.id == preferredSnapshotId }
            .takeIf { it >= 0 }
            ?: snapshots.indexOfFirst { it.packageName == initialRule.packageName }.takeIf { it >= 0 }
            ?: 0
        mutableIntStateOf(idx)
    }
    var sandboxResult by remember { mutableStateOf<A11yRuleEngine.TestResult?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    var nodePickerTarget by remember { mutableStateOf<String?>(null) } // "amount" / "remark" / "asset" / "time"
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun buildCurrentRule(): A11yRule {
        val mustList = mustContainText.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        val notList = mustNotContainText.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        return initialRule.copy(
            name = name.trim().ifBlank { "${packageName.trim()} 规则" },
            isBuiltIn = false,
            packageName = packageName.trim(),
            activityContains = activityContains.trim(),
            mustContainTexts = mustList,
            mustNotContainTexts = notList,
            txTypeMode = txTypeMode,
            amountSelector = amountSel,
            remarkSelector = remarkSel,
            assetSelector = assetSel,
            timeSelector = timeSel,
            fixedCategory = fixedCategory.trim(),
            triggerMode = triggerMode,
            priority = priorityText.toIntOrNull()?.coerceIn(1, 999) ?: 50,
            cooldownSeconds = cooldownText.toIntOrNull()?.coerceIn(1, 60) ?: 5
        )
    }

    val activeSnapshot: A11yNodeSnapshot? = snapshots.getOrNull(selectedSnapIdx)
    val okGreen = if (isDark) Color(0xFF34D399) else Color(0xFF1EB57A)
    val errRed = if (isDark) Color(0xFFF87171) else Color(0xFFE95353)

    MiuixAdaptiveScaffold(
        title = if (initialRule.name.isBlank()) "新建无障碍规则" else "编辑规则",
        onBack = onBack
    ) { contentPadding, listState ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 92.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    SmallTitle(text = "应用与触发页面")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextField(
                                value = name,
                                onValueChange = { name = it },
                                label = "规则名称",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextField(
                                    value = packageName,
                                    onValueChange = { packageName = it },
                                    label = "应用包名（必填）",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    text = "选应用",
                                    onClick = { showAppPicker = true }
                                )
                            }
                            TextField(
                                value = activityContains,
                                onValueChange = { activityContains = it },
                                label = "页面类名包含（可选）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = mustContainText,
                                onValueChange = { mustContainText = it },
                                label = "必含文本（逗号分隔）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = mustNotContainText,
                                onValueChange = { mustNotContainText = it },
                                label = "排除文本（可选）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = "记账行为")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        val pageBackdrop = LocalMiuixBackdrop.current
                        GlassDropdownPreference(
                            title = "交易类型",
                            items = listOf("支出", "收入", "自动判断"),
                            selectedIndex = txTypeMode.coerceIn(0, 2),
                            backdrop = pageBackdrop,
                            onSelectedIndexChange = { txTypeMode = it }
                        )
                        GlassDropdownPreference(
                            title = "触发方式",
                            items = listOf("跟随全局", "强制弹窗确认"),
                            selectedIndex = triggerMode.coerceIn(0, 1),
                            backdrop = pageBackdrop,
                            onSelectedIndexChange = { triggerMode = it }
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextField(
                                value = fixedCategory,
                                onValueChange = { fixedCategory = it },
                                label = "固定一级分类（可选）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextField(
                                    value = priorityText,
                                    onValueChange = { priorityText = it.filter { c -> c.isDigit() } },
                                    label = "优先级",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextField(
                                    value = cooldownText,
                                    onValueChange = { cooldownText = it.filter { c -> c.isDigit() } },
                                    label = "冷却(秒)",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                item {
                    SmallTitle(text = "节点提取配置（除金额外均可选）")
                    FieldSelectorEditorCard(
                        fieldLabel = "金额（必填）",
                        selector = amountSel,
                        onChange = { amountSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "amount" }
                    )
                }

                item {
                    FieldSelectorEditorCard(
                        fieldLabel = "备注 / 商户（可选）",
                        selector = remarkSel,
                        onChange = { remarkSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "remark" }
                    )
                }

                item {
                    FieldSelectorEditorCard(
                        fieldLabel = "资产 / 支付方式（可选）",
                        selector = assetSel,
                        onChange = { assetSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "asset" }
                    )
                }

                item {
                    FieldSelectorEditorCard(
                        fieldLabel = "交易时间（可选）",
                        selector = timeSel,
                        onChange = { timeSel = it },
                        canPickFromSnapshot = activeSnapshot != null,
                        onPickNode = { nodePickerTarget = "time" }
                    )
                }

                // 沙盒试跑区
                item {
                    SmallTitle(text = "沙盒试跑（使用日志中的节点快照）")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (snapshots.isEmpty()) {
                                Text(
                                    text = "暂无节点快照：请先到「设置 → 日志」开启「无障碍文本抓取」，切到目标 App 页面后再回来试跑。",
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            } else {
                                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.CHINA) }
                                val snapLabels = remember(snapshots) {
                                    snapshots.map { s ->
                                        "${s.appName.ifBlank { s.packageName }} (${fmt.format(Date(s.timestamp))}) · ${s.nodes.size}节点"
                                    }
                                }
                                GlassDropdownPreference(
                                    title = "测试快照",
                                    items = snapLabels,
                                    selectedIndex = selectedSnapIdx.coerceIn(0, snapshots.lastIndex),
                                    backdrop = LocalMiuixBackdrop.current,
                                    onSelectedIndexChange = {
                                        selectedSnapIdx = it
                                        sandboxResult = null
                                    }
                                )
                                TextButton(
                                    text = "立即试跑当前规则",
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    onClick = {
                                        val snap = snapshots.getOrNull(selectedSnapIdx)
                                        if (snap != null) {
                                            sandboxResult = A11yRuleEngine.testSingleRule(snap, buildCurrentRule())
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                val testRes = sandboxResult
                                if (testRes != null) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (testRes.matched) okGreen.copy(alpha = 0.14f)
                                                else errRed.copy(alpha = 0.14f)
                                            )
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (testRes.matched) "✓ 命中成功" else "✗ 未命中：${testRes.reason}",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (testRes.matched) okGreen else errRed
                                        )
                                        val r = testRes.result
                                        if (r != null) {
                                            Text(
                                                text = "类型：${if (r.txType == 1) "收入" else "支出"}   金额：${String.format(Locale.CHINA, "%.2f", r.amount)}",
                                                fontSize = 12.5.sp,
                                                color = MiuixTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "备注：${r.remark.ifBlank { "（未提取）" }}",
                                                fontSize = 12.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            )
                                            Text(
                                                text = "资产：${r.assetText.ifBlank { "（未提取）" }}   时间：${r.timeRaw.ifBlank { "当前时间" }}",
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

                if (initialRule.name.isNotBlank()) {
                    item {
                        TextButton(
                            text = "删除此规则",
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 底部保存按钮
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                TextButton(
                    text = "保存规则",
                    onClick = {
                        val built = buildCurrentRule()
                        if (built.packageName.isBlank()) {
                            MiuixToastHelper.showShort(context, "请填写应用包名")
                        } else if (!built.amountSelector.isConfigured()) {
                            MiuixToastHelper.showShort(context, "请配置金额节点的定位方式")
                        } else {
                            onSave(built)
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // 从已安装应用选择包名弹窗（常驻挂载以保留 COUI 退场动画，仅在打开时读取应用列表）
    val installedApps = remember(showAppPicker) {
        if (!showAppPicker) emptyList() else try {
            val pm = context.packageManager
            pm.getInstalledApplications(0)
                .filter { it.packageName != context.packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { pm.getApplicationLabel(it).toString() to it.packageName }
                .sortedBy { it.first }
        } catch (_: Throwable) {
            emptyList()
        }
    }
    var appSearch by remember { mutableStateOf("") }
    LaunchedEffect(showAppPicker) {
        if (showAppPicker) appSearch = ""
    }
    val filtered = remember(installedApps, appSearch) {
        val kw = appSearch.trim()
        if (kw.isEmpty()) installedApps else installedApps.filter {
            it.first.contains(kw, ignoreCase = true) || it.second.contains(kw, ignoreCase = true)
        }
    }
    val appPickerBody: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                value = appSearch,
                onValueChange = { appSearch = it },
                label = "搜索应用名或包名",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                overscrollEffect = rememberBookaOverscrollEffect(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filtered, key = { it.second }) { (label, pkg) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                packageName = pkg
                                if (name.isBlank()) name = "$label · 自动记账"
                                showAppPicker = false
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = pkg, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = showAppPicker,
            title = "选择目标应用",
            actionRows = listOf(listOf(CouiDialogAction(text = "取消", onClick = { showAppPicker = false }, style = CouiButtonStyle.Secondary))),
            onDismissRequest = { showAppPicker = false },
            content = { appPickerBody() }
        )
    } else {
        WindowDialog(
            show = showAppPicker,
            title = "选择目标应用",
            onDismissRequest = { showAppPicker = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                appPickerBody()
                TextButton(text = "取消", onClick = { showAppPicker = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // 从快照点选节点弹窗
    var lastNodePickerTarget by remember { mutableStateOf(nodePickerTarget) }
    LaunchedEffect(nodePickerTarget) {
        if (nodePickerTarget != null) lastNodePickerTarget = nodePickerTarget
    }
    val targetField = nodePickerTarget ?: lastNodePickerTarget
    val nodePickerBody: @Composable () -> Unit = {
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(activeSnapshot?.nodes.orEmpty(), key = { it.index }) { node ->
                NodePickItem(node = node) {
                    val field = targetField ?: return@NodePickItem
                    val currentSel = when (field) {
                        "amount" -> amountSel
                        "remark" -> remarkSel
                        "asset" -> assetSel
                        "time" -> timeSel
                        else -> FieldSelector()
                    }
                    val picked = when (currentSel.mode) {
                        FieldSelector.MODE_ANCHOR_NEXT -> currentSel.copy(value = node.displayText.trim())
                        FieldSelector.MODE_INDEX -> currentSel.copy(value = node.index.toString())
                        FieldSelector.MODE_REGEX -> currentSel.copy(value = node.displayText.trim())
                        FieldSelector.MODE_VIEW_ID -> {
                            if (node.viewId.isNotBlank()) {
                                currentSel.copy(value = node.viewId)
                            } else {
                                MiuixToastHelper.showShort(context, "该节点无 ViewId，请换节点或改用其他方式")
                                null
                            }
                        }
                        else -> {
                            if (node.viewId.isNotBlank()) {
                                FieldSelector(FieldSelector.MODE_VIEW_ID, node.viewId)
                            } else {
                                FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, node.displayText.trim(), 1)
                            }
                        }
                    }
                    if (picked != null) {
                        when (field) {
                            "amount" -> amountSel = picked
                            "remark" -> remarkSel = picked
                            "asset" -> assetSel = picked
                            "time" -> timeSel = picked
                        }
                    }
                    nodePickerTarget = null
                }
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = nodePickerTarget != null && activeSnapshot != null,
            title = "从快照点选节点",
            message = "点击节点自动填入当前定位方式",
            actionRows = listOf(listOf(CouiDialogAction(text = "取消", onClick = { nodePickerTarget = null }, style = CouiButtonStyle.Secondary))),
            onDismissRequest = { nodePickerTarget = null },
            content = { nodePickerBody() }
        )
    } else {
        WindowDialog(
            show = nodePickerTarget != null && activeSnapshot != null,
            title = "从快照点选节点",
            summary = "点击节点自动填入当前定位方式",
            onDismissRequest = { nodePickerTarget = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                nodePickerBody()
                TextButton(text = "取消", onClick = { nodePickerTarget = null }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (MiuixTheme.isCoui) {
        CouiConfirmDialog(
            visible = showDeleteConfirm,
            title = "删除规则",
            message = "确认删除规则「${name.ifBlank { initialRule.name }}」？",
            confirmText = "确认删除",
            cancelText = "取消",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDelete(initialRule.id)
            },
            onDismissRequest = { showDeleteConfirm = false }
        )
    } else {
        WindowDialog(
            show = showDeleteConfirm,
            title = "删除规则",
            summary = "确认删除规则「${name.ifBlank { initialRule.name }}」？",
            onDismissRequest = { showDeleteConfirm = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(text = "取消", onClick = { showDeleteConfirm = false }, modifier = Modifier.weight(1f))
                TextButton(
                    text = "确认删除",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(initialRule.id)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FieldSelectorEditorCard(
    fieldLabel: String,
    selector: FieldSelector,
    onChange: (FieldSelector) -> Unit,
    canPickFromSnapshot: Boolean,
    onPickNode: () -> Unit
) {
    val modeIdx = FieldSelector.ALL_MODES.indexOf(selector.mode).coerceAtLeast(0)
    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            GlassDropdownPreference(
                title = fieldLabel,
                items = FieldSelector.ALL_MODE_LABELS,
                selectedIndex = modeIdx,
                backdrop = LocalMiuixBackdrop.current,
                onSelectedIndexChange = { idx ->
                    onChange(selector.copy(mode = FieldSelector.ALL_MODES[idx]))
                }
            )
            if (selector.mode == FieldSelector.MODE_SMART_AMOUNT || selector.mode == FieldSelector.MODE_SMART_TIME) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp)
                Text(
                    text = if (selector.mode == FieldSelector.MODE_SMART_AMOUNT) {
                        "自动按字号大小、货币符号与语义提取主金额，自动排除满减/年份/订单号，无需手填节点。"
                    } else {
                        "自动扫描页面标准日期时间格式（如 2026-12-18 10:05），无需手填节点。"
                    },
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            } else if (selector.mode != FieldSelector.MODE_NONE) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp), thickness = 0.5.dp)
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val valueHint = when (selector.mode) {
                        FieldSelector.MODE_VIEW_ID -> "节点 ID（如 id/xxx）"
                        FieldSelector.MODE_ANCHOR_NEXT -> "锚点文本（| 分隔别名）"
                        FieldSelector.MODE_REGEX -> "正则（第1组为结果）"
                        FieldSelector.MODE_INDEX -> "节点序号（如 4）"
                        else -> ""
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = selector.value,
                            onValueChange = { onChange(selector.copy(value = it)) },
                            label = valueHint,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (canPickFromSnapshot) {
                            TextButton(text = "点选", onClick = onPickNode)
                        }
                    }
                    if (selector.mode == FieldSelector.MODE_ANCHOR_NEXT) {
                        var offsetText by remember(selector.mode, selector.value) {
                            mutableStateOf(selector.offset.toString())
                        }
                        TextField(
                            value = offsetText,
                            onValueChange = { txt ->
                                val filtered = txt.filterIndexed { idx, c ->
                                    c.isDigit() || (idx == 0 && c == '-')
                                }
                                offsetText = filtered
                                val parsed = filtered.toIntOrNull()
                                if (parsed != null && parsed != 0) {
                                    onChange(selector.copy(offset = parsed.coerceIn(-5, 15)))
                                }
                            },
                            label = "偏移量（1后 / -1前，-5~15）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TextField(
                        value = selector.extractRegex,
                        onValueChange = { onChange(selector.copy(extractRegex = it)) },
                        label = "清洗正则（可选）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun NodePickItem(node: CapturedNode, onClick: () -> Unit) {
    val shortId = node.viewId.substringAfter(":id/", node.viewId)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = "#${node.index}  ${node.displayText.ifBlank { "(无文本)" }}",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (shortId.isNotBlank() || node.className.isNotBlank()) {
            Text(
                text = listOfNotNull(
                    shortId.takeIf { it.isNotBlank() }?.let { "id: $it" },
                    node.className.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                fontSize = 10.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
