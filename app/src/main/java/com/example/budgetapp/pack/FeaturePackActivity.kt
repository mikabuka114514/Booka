package com.example.budgetapp.pack

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.miuix.MiuixAdaptiveScaffold
import com.example.budgetapp.miuix.MiuixSubPageCard
import com.example.budgetapp.miuix.MiuixToastHelper
import com.example.budgetapp.miuix.SmallTitle
import com.example.budgetapp.miuix.TextButton
import kotlinx.coroutines.delay
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.LinearProgressIndicator
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 离线识别组件的下载/导入页面：展示每个组件的未下载、下载中、校验中、已就绪、离线或失败状态。
 */
class FeaturePackActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PACK = "extra_pack"
        const val EXTRA_AUTO_START = "extra_auto_start"

        @JvmStatic
        fun start(context: Context, pack: FeaturePackManager.Pack, autoStart: Boolean) {
            val intent = Intent(context, FeaturePackActivity::class.java)
                .putExtra(EXTRA_PACK, pack.id)
                .putExtra(EXTRA_AUTO_START, autoStart)
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialPackId = intent.getStringExtra(EXTRA_PACK)
        val autoStart = intent.getBooleanExtra(EXTRA_AUTO_START, false)
        setContent {
            com.example.budgetapp.miuix.MiuixSeamlessPage(activity = this) { controller ->
                FeaturePackScreen(
                    initialPackId = initialPackId,
                    autoStart = autoStart,
                    onBack = { controller.dismiss() }
                )
            }
        }
    }
}

@Composable
internal fun FeaturePackScreen(
    initialPackId: String?,
    autoStart: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var importTarget by remember { mutableStateOf<FeaturePackManager.Pack?>(null) }
    var autoStarted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val anyDownloading = FeaturePackManager.Pack.values().any {
                FeaturePackManager.getStatus(context, it).isBusy()
            }
            delay(if (anyDownloading) 500 else 2000)
            tick++
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = importTarget
        if (uri != null && target != null) {
            FeaturePackManager.importFromUri(context, target, uri, null)
        }
    }

    LaunchedEffect(initialPackId) {
        if (autoStart && !autoStarted) {
            autoStarted = true
            val target = FeaturePackManager.Pack.values().firstOrNull { it.id == initialPackId }
            // 仅首次安装可自动开始；已有旧版时只提示更新可用，绝不自动下载覆盖。
            if (target != null
                && !FeaturePackManager.isInstalled(context, target)
                && !FeaturePackManager.isUpdateAvailable(context, target)
            ) {
                val current = FeaturePackManager.getStatus(context, target)
                if (!current.isBusy) {
                    FeaturePackManager.startDownload(context, target, null)
                }
            }
        }
    }

    val packs = FeaturePackManager.Pack.values()
    val statuses = remember(tick) {
        packs.associateWith { FeaturePackManager.getStatus(context, it) }
    }
    val installedVersions = remember(tick) {
        packs.associateWith { FeaturePackManager.getInstalledVersion(context, it) }
    }

    MiuixAdaptiveScaffold(
        title = "离线识别组件",
        onBack = onBack,
        actions = {
            TextButton(
                text = "检查更新",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    tick++
                    val updates = packs.filter {
                        FeaturePackManager.isUpdateAvailable(context, it)
                    }
                    val missing = packs.filter {
                        FeaturePackManager.getInstalledVersion(context, it) == 0
                    }
                    val installedCount = packs.size - missing.size
                    val message = when {
                        updates.isNotEmpty() -> "发现更新：" + updates.joinToString("、") {
                            "${it.displayName} v${it.version}（已安装 v${FeaturePackManager.getInstalledVersion(context, it)}）"
                        } + "，点击下方按钮更新"
                        installedCount == 0 -> "检查完成：尚未安装离线识别组件"
                        missing.isNotEmpty() -> "已安装的组件均为最新；未安装：" +
                            missing.joinToString("、") { it.displayName }
                        else -> "检查完成：所有组件均为最新版本"
                    }
                    MiuixToastHelper.showShort(context, message)
                },
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    ) { paddingValues, listState ->
        LazyColumn(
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
                Text(
                    text = "向量模型与 OCR 引擎组件按需下载到应用私有目录，下载后校验 SHA-256；已就绪的组件不会重复下载。组件不会自动更新，发现新版本时只会在设置页提示，由你点击「更新」后才下载替换。无网络或无法使用在线下载时，可先把对应的离线 zip 传到手机，再点「导入离线包」。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            items(packs, key = { it.id }) { pack ->
                val status = statuses[pack] ?: FeaturePackManager.getStatus(context, pack)
                PackCard(
                    pack = pack,
                    status = status,
                    installedVersion = installedVersions[pack] ?: 0,
                    onDownload = {
                        tick++
                        FeaturePackManager.startDownload(context, pack, null)
                    },
                    onImport = {
                        importTarget = pack
                        com.example.budgetapp.util.PickerGuard.begin()
                        importLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
        }
    }
}

@Composable
private fun PackCard(
    pack: FeaturePackManager.Pack,
    status: FeaturePackManager.PackStatus,
    installedVersion: Int,
    onDownload: () -> Unit,
    onImport: () -> Unit
) {
    val updateAvailable = installedVersion > 0 && installedVersion < pack.version
    val statusColor = when (status.state) {
        FeaturePackManager.PackStatus.State.READY,
        FeaturePackManager.PackStatus.State.UPDATE_AVAILABLE -> MiuixTheme.colorScheme.primary
        FeaturePackManager.PackStatus.State.OFFLINE,
        FeaturePackManager.PackStatus.State.ERROR -> MiuixTheme.colorScheme.error
        else -> MiuixTheme.colorScheme.onSurface
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallTitle(text = pack.displayName)
        MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = pack.description,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "状态：${status.message}",
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor
                )
                if (status.isBusy) {
                    if (status.state == FeaturePackManager.PackStatus.State.DOWNLOADING) {
                        LinearProgressIndicator(
                            progress = (status.progress / 100f).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Text(
                    text = when {
                        status.isReady() -> "版本：v${pack.version}（已是最新）"
                        updateAvailable -> "版本：已安装 v$installedVersion · 发现新版本 v${pack.version}"
                        else -> "版本：未安装 · 最新 v${pack.version}"
                    },
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "离线包：${pack.fileName} · 约 ${pack.approximateSize()}\nSHA-256：${pack.zipSha256.take(24)}…",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                if (status.isReady()) {
                    Text(
                        text = "已保存到应用私有目录并通过完整性校验，后续使用不会重复下载。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                } else if (updateAvailable) {
                    Text(
                        text = "不会自动更新，旧版仍可继续使用；点击「更新到 v${pack.version}」后才会下载并校验替换。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = when {
                            status.isReady() -> "已下载"
                            updateAvailable -> "更新到 v${pack.version}"
                            else -> "在线下载"
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = !status.isBusy && !status.isReady(),
                        onClick = onDownload,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "导入离线包",
                        enabled = !status.isBusy,
                        onClick = onImport,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
