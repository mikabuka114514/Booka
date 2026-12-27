package com.example.budgetapp.miuix

import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.example.budgetapp.R
import com.example.budgetapp.util.HapticUtils
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class MiuixNavTab(
    val destinationId: Int,
    val label: String,
    val icon: ImageVector
)

private val OutlinedNavStroke = SolidColor(Color.Black)

private val NavHomeOutlined: ImageVector by lazy {
    ImageVector.Builder("NavHomeOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = OutlinedNavStroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3.5f, 10.5f)
            lineTo(12f, 3.5f)
            lineTo(20.5f, 10.5f)
            moveTo(5.5f, 9.2f)
            lineTo(5.5f, 19.5f)
            curveTo(5.5f, 20.05f, 5.95f, 20.5f, 6.5f, 20.5f)
            lineTo(17.5f, 20.5f)
            curveTo(18.05f, 20.5f, 18.5f, 20.05f, 18.5f, 19.5f)
            lineTo(18.5f, 9.2f)
            moveTo(9.5f, 20.5f)
            lineTo(9.5f, 14.5f)
            lineTo(14.5f, 14.5f)
            lineTo(14.5f, 20.5f)
        }
    }.build()
}

private val NavWalletOutlined: ImageVector by lazy {
    ImageVector.Builder("NavWalletOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = OutlinedNavStroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(4f, 7f)
            curveTo(4f, 5.9f, 4.9f, 5f, 6f, 5f)
            lineTo(18f, 5f)
            curveTo(19.1f, 5f, 20f, 5.9f, 20f, 7f)
            lineTo(20f, 17f)
            curveTo(20f, 18.1f, 19.1f, 19f, 18f, 19f)
            lineTo(6f, 19f)
            curveTo(4.9f, 19f, 4f, 18.1f, 4f, 17f)
            close()
            moveTo(15f, 12f)
            lineTo(20f, 12f)
            moveTo(15.5f, 12f)
            curveTo(15.5f, 12.28f, 15.28f, 12.5f, 15f, 12.5f)
        }
    }.build()
}

private val NavCardOutlined: ImageVector by lazy {
    ImageVector.Builder("NavCardOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = OutlinedNavStroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3.5f, 7f)
            curveTo(3.5f, 5.9f, 4.4f, 5f, 5.5f, 5f)
            lineTo(18.5f, 5f)
            curveTo(19.6f, 5f, 20.5f, 5.9f, 20.5f, 7f)
            lineTo(20.5f, 17f)
            curveTo(20.5f, 18.1f, 19.6f, 19f, 18.5f, 19f)
            lineTo(5.5f, 19f)
            curveTo(4.4f, 19f, 3.5f, 18.1f, 3.5f, 17f)
            close()
            moveTo(3.5f, 9.5f)
            lineTo(20.5f, 9.5f)
            moveTo(7f, 14.5f)
            lineTo(11f, 14.5f)
        }
    }.build()
}

private val NavNotesOutlined: ImageVector by lazy {
    ImageVector.Builder("NavNotesOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = OutlinedNavStroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(6f, 3.5f)
            lineTo(18f, 3.5f)
            curveTo(18.83f, 3.5f, 19.5f, 4.17f, 19.5f, 5f)
            lineTo(19.5f, 19f)
            curveTo(19.5f, 19.83f, 18.83f, 20.5f, 18f, 20.5f)
            lineTo(6f, 20.5f)
            curveTo(5.17f, 20.5f, 4.5f, 19.83f, 4.5f, 19f)
            lineTo(4.5f, 5f)
            curveTo(4.5f, 4.17f, 5.17f, 3.5f, 6f, 3.5f)
            close()
            moveTo(8f, 8.5f)
            lineTo(16f, 8.5f)
            moveTo(8f, 12.5f)
            lineTo(16f, 12.5f)
            moveTo(8f, 16.5f)
            lineTo(13f, 16.5f)
        }
    }.build()
}

private val NavStatsOutlined: ImageVector by lazy {
    ImageVector.Builder("NavStatsOutlined", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = OutlinedNavStroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(4f, 19.5f)
            lineTo(20f, 19.5f)
            moveTo(7f, 16.5f)
            lineTo(7f, 11.5f)
            moveTo(12f, 16.5f)
            lineTo(12f, 6f)
            moveTo(17f, 16.5f)
            lineTo(17f, 9f)
        }
    }.build()
}

class MiuixFloatingNavController(
    private val composeView: ComposeView,
    @Suppress("UNUSED_PARAMETER") blurSourceView: View?,
    initialDestinationId: Int,
    initialColorMode: Int,
    showBudget: Boolean,
    showAssets: Boolean,
    showDetails: Boolean,
    private val onSelectDestination: (Int) -> Unit
) {
    private val selectedIdState: MutableIntState = mutableIntStateOf(initialDestinationId)
    private val colorModeState: MutableIntState = mutableIntStateOf(initialColorMode)
    private var showBudgetState: Boolean = showBudget
    private var showAssetsState: Boolean = showAssets
    private var showDetailsState: Boolean = showDetails
    private var recordLabelState: String = "首页"
    private val visibleTabsState: MutableState<List<MiuixNavTab>> = mutableStateOf(
        buildTabs(showBudget, showAssets, showDetails, recordLabelState)
    )

    init {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            BudgetMiuixTheme(miuixColorMode = colorModeState.intValue) {
                val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.background)
                MiuixOs4FloatingNavBar(
                    tabs = visibleTabsState.value,
                    selectedDestinationId = selectedIdState.intValue,
                    backdrop = backdrop,
                    onSelect = { destId ->
                        selectedIdState.intValue = destId
                        onSelectDestination(destId)
                    }
                )
            }
        }
    }

    fun setSelectedDestination(destinationId: Int) {
        selectedIdState.intValue = destinationId
    }

    fun updateState(
        colorMode: Int,
        showBudget: Boolean,
        showAssets: Boolean,
        showDetails: Boolean
    ) {
        colorModeState.intValue = colorMode
        showBudgetState = showBudget
        showAssetsState = showAssets
        showDetailsState = showDetails
        visibleTabsState.value = buildTabs(showBudget, showAssets, showDetails, recordLabelState)
    }

    fun setRecordTabLabel(label: String) {
        val clean = label.ifBlank { "首页" }
        if (recordLabelState != clean) {
            recordLabelState = clean
            visibleTabsState.value = buildTabs(showBudgetState, showAssetsState, showDetailsState, recordLabelState)
        }
    }

    companion object {
        @JvmStatic
        fun attach(
            composeView: ComposeView,
            blurSourceView: View?,
            initialDestinationId: Int,
            initialColorMode: Int,
            showBudget: Boolean,
            showAssets: Boolean,
            showDetails: Boolean,
            onSelectDestination: java.util.function.IntConsumer
        ): MiuixFloatingNavController {
            return MiuixFloatingNavController(
                composeView = composeView,
                blurSourceView = blurSourceView,
                initialDestinationId = initialDestinationId,
                initialColorMode = initialColorMode,
                showBudget = showBudget,
                showAssets = showAssets,
                showDetails = showDetails,
                onSelectDestination = { destId -> onSelectDestination.accept(destId) }
            )
        }

        fun buildTabs(
            showBudget: Boolean,
            showAssets: Boolean,
            showDetails: Boolean,
            recordLabel: String = "首页"
        ): List<MiuixNavTab> = buildList {
            add(MiuixNavTab(R.id.nav_record, recordLabel.ifBlank { "首页" }, NavHomeOutlined))
            if (showBudget) {
                add(MiuixNavTab(R.id.nav_budget, "预算", NavWalletOutlined))
            }
            if (showAssets) {
                add(MiuixNavTab(R.id.nav_assets, "资产", NavCardOutlined))
            }
            if (showDetails) {
                add(MiuixNavTab(R.id.nav_details, "明细", NavNotesOutlined))
            }
            add(MiuixNavTab(R.id.nav_stats, "统计", NavStatsOutlined))
        }
    }
}

@Composable
fun MiuixOs4FloatingNavBar(
    tabs: List<MiuixNavTab>,
    selectedDestinationId: Int,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    onRecordLongPress: (() -> Unit)? = null,
    onSelect: (Int) -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val hostView = LocalView.current
    val selectedIndex = tabs.indexOfFirst { it.destinationId == selectedDestinationId }
        .coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val items = tabs.map { tab ->
        GlassNavigationItem(
            icon = tab.icon,
            label = tab.label
        )
    }
    val density = LocalDensity.current
    val trailingActionWidthPx = with(density) {
        if (trailingAction != null) {
            (GlassNavigationBarDefaults.Height + GlassNavigationBarDefaults.ActionSpacing).toPx()
        } else {
            0f
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp)
            .pointerInput(tabs, trailingAction != null) {
                val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val tabCount = tabs.size.coerceAtLeast(1)
                        // 底栏尾部可能有独立操作按钮（记一笔），长按命中区只覆盖玻璃胶囊本身
                        val tabsWidth = (size.width.toFloat() - trailingActionWidthPx).coerceAtLeast(1f)
                        val idx = ((down.position.x / tabsWidth) * tabCount)
                            .toInt()
                            .coerceIn(0, tabCount - 1)
                        val tab = tabs[idx]
                        var triggered = false
                        val job = launch {
                            delay(longPressTimeoutMs)
                            triggered = true
                            handleNavTabLongPress(hostView, tab.destinationId, onRecordLongPress)
                        }
                        val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                        job.cancel()
                        if (triggered) {
                            // 长按已触发：吞掉抬手事件，避免松手后 GlassNavigationBar 又把这次手势当成一次选中
                            up?.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        GlassNavigationBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = { idx ->
                val target = tabs.getOrNull(idx) ?: return@GlassNavigationBar
                HapticUtils.tap(hostView, HapticUtils.Scope.NAV_BAR)
                onSelect(target.destinationId)
            },
            backdrop = backdrop,
            defaultWindowInsetsPadding = false,
            stroke = rememberOs4EdgeStroke(GlassNavigationBarDefaults.stroke()),
            trailingAction = trailingAction
        )
    }
}

private fun handleNavTabLongPress(
    hostView: View,
    destinationId: Int,
    onRecordLongPress: (() -> Unit)?
) {
    if (destinationId == R.id.nav_record && onRecordLongPress != null) {
        HapticUtils.longPress(hostView)
        onRecordLongPress()
    }
}
