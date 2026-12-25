package com.example.budgetapp.miuix

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.pack.FeaturePackActivity
import com.example.budgetapp.pack.FeaturePackManager
import com.example.budgetapp.util.PromptManager
import com.example.budgetapp.vector.SampleFilter
import com.example.budgetapp.vector.VectorLearningPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 设置页内嵌的「本地智能分类学习」宿主：
 * 复用现有 [MiuixVectorLearningScreen] 与 [MiuixVectorLearningBridge]，
 * 在设置页 NavStack 内提供与独立 Activity 相同的 CSV 选择、学习管线与状态刷新能力。
 */
@Composable
internal fun MiuixVectorLearningHost(onBack: () -> Unit) {
    val context = LocalContext.current
    val navigator = LocalMiuixSettingsNavigator.current
    val bridge = remember { MiuixVectorLearningBridge() }
    var pendingCsvUri by remember { mutableStateOf<Uri?>(null) }

    val csvPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingCsvUri = uri
            bridge.csvPicked.value = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                bridge.storeRefreshTick.intValue += 1
                bridge.isRunning.value = VectorLearningPipeline.isRunning()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val listener = remember {
        object : VectorLearningPipeline.Listener {
            override fun onStage(stage: Int, label: String) {
                bridge.stageLabel.value = label
            }

            override fun onProgress(done: Int, total: Int) {
                val pct = if (total <= 0) 0 else (done * 100L / total).toInt()
                bridge.progressPercent.intValue = pct
                bridge.progressDetail.value = "$done / $total"
            }

            override fun onFinished(r: VectorLearningPipeline.LearnResult) {
                val sb = StringBuilder()
                sb.append("解析 ").append(r.parsed).append(" 条 → 可学习 ")
                    .append(r.kept + r.deduped).append(" 条\n")
                for ((reason, count) in r.skipped) {
                    sb.append("· 跳过（").append(SampleFilter.describe(reason)).append("）：")
                        .append(count).append(" 条\n")
                }
                if (r.kept == 0 && r.deduped == 0) {
                    sb.append("\n没有可学习的数据。若账单备注多为「日期 + auto/manual」这类占位内容，属于正常现象。")
                }
                bridge.isRunning.value = false
                bridge.resultTitle.value = "学习完成"
                bridge.resultSummary.value = r.summary()
                bridge.resultDetail.value = sb.toString().trim()
                bridge.storeRefreshTick.intValue += 1
            }

            override fun onError(msg: String?) {
                bridge.isRunning.value = false
                bridge.resultTitle.value = "学习失败"
                bridge.resultSummary.value = msg ?: "未知错误"
                bridge.resultDetail.value = ""
            }
        }
    }

    val callbacks = object : MiuixVectorLearningCallbacks {
        override fun onStartLearning(useCsv: Boolean) {
            if (!FeaturePackManager.isInstalled(context, FeaturePackManager.Pack.VECTOR)) {
                MiuixToastHelper.showShort(context, "向量模型组件未下载，正在打开下载页面…")
                val route = MiuixSettingsRoute.FeaturePack(FeaturePackManager.Pack.VECTOR.id, true)
                navigator?.invoke(route)
                    ?: FeaturePackActivity.start(context, FeaturePackManager.Pack.VECTOR, true)
                return
            }
            if (VectorLearningPipeline.isRunning()) {
                MiuixToastHelper.showShort(context, "已有学习任务在进行中")
                return
            }
            if (useCsv && pendingCsvUri == null) {
                csvPicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "*/*"))
                return
            }
            bridge.resultTitle.value = null
            bridge.isRunning.value = true
            bridge.progressPercent.intValue = 0
            bridge.stageLabel.value = "准备中"
            bridge.progressDetail.value = ""
            val uri = pendingCsvUri
            if (useCsv && uri != null) {
                VectorLearningPipeline.startCsv(context, uri, listener)
            } else {
                VectorLearningPipeline.startLocal(context, listener)
            }
        }

        override fun onCancelLearning() {
            VectorLearningPipeline.cancel()
            MiuixToastHelper.showShort(context, "已取消，已学部分保留")
        }
    }

    MiuixVectorLearningScreen(
        bridge = bridge,
        callbacks = callbacks,
        onBack = onBack
    )
}

/**
 * 设置页内嵌的「AI 提示词编辑器」宿主：
 * 复用 [MiuixAiPromptEditorScreen]，在设置页 NavStack 内完成导入/导出文件选择。
 */
@Composable
internal fun MiuixAiPromptEditorHost(
    activity: ComponentActivity,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val bridge = remember { MiuixPromptEditorBridge() }
    var pendingExportPrompt by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val imported = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.bufferedReader(Charsets.UTF_8).readText().trim()
                        } ?: ""
                    }
                    if (imported.isEmpty()) {
                        MiuixToastHelper.showShort(context, "无法读取文件")
                        return@launch
                    }
                    val result = PromptManager.validatePrompt(imported)
                    if (!result.isValid) {
                        MiuixDialogHelper.showViewDialog(
                            activity,
                            "导入失败",
                            "导入的提示词不符合要求：\n\n" + result.errorMessage,
                            null,
                            "确定",
                            null,
                            null
                        )
                        return@launch
                    }
                    if (result.warningMessage != null) {
                        MiuixToastHelper.showLong(context, result.warningMessage)
                    }
                    bridge.promptState.value = imported
                    MiuixToastHelper.showLong(context, "导入成功，请点击保存按钮使提示词生效")
                } catch (e: Exception) {
                    MiuixToastHelper.showLong(context, "导入失败：${e.message}")
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            val prompt = pendingExportPrompt ?: bridge.promptState.value
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            output.write(prompt.toByteArray(Charsets.UTF_8))
                            output.flush()
                        }
                    }
                    MiuixToastHelper.showShort(context, "导出成功")
                } catch (e: Exception) {
                    MiuixToastHelper.showLong(context, "导出失败：${e.message}")
                }
            }
        }
    }

    val callbacks = object : MiuixPromptEditorCallbacks {
        override fun onImportRequest() {
            importLauncher.launch(arrayOf("text/plain"))
        }

        override fun onExportRequest(currentPrompt: String) {
            pendingExportPrompt = currentPrompt
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            exportLauncher.launch("ai_prompt_${timestamp}.txt")
        }
    }

    MiuixAiPromptEditorScreen(
        bridge = bridge,
        callbacks = callbacks,
        onBack = onBack
    )
}