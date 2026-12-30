package com.example.budgetapp.coui

import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.chip.Chip
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.slider.RangeSlider
import com.itos.coui.slider.Slider
import kotlin.math.roundToInt
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton

/**
 * 独立 COUI-Kit 主题预览页。
 *
 * 直接继承 [ComponentActivity] 并以 [CouiTheme] 作为根主题，不嵌套任何 Miuix 主题/Scaffold，
 * 也不会调用 `Coui.initialize(...)` 修改全局默认样式，与现有 Miuix UI 双向完全隔离。
 */
class CouiThemePreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Toast.makeText(this, "COUI 主题需要 Android 12 (API 31) 及以上系统", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            CouiThemePreviewRoot(onBack = { finish() })
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CouiThemePreviewRoot(onBack: () -> Unit) {
    // 0 = 跟随系统，1 = 浅色，2 = 深色（仅作用于本独立页面，不影响 Miuix 设置）
    var appearanceMode by remember { mutableIntStateOf(0) }
    val darkTheme = when (appearanceMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    CompositionLocalProvider(LocalCouiDarkTheme provides darkTheme) {
        CouiTheme(darkTheme = darkTheme) {
            ProvideCouiMenuBackdrop { windowSource ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(windowSource)
                ) {
                    CouiThemePreviewContent(
                        appearanceMode = appearanceMode,
                        onAppearanceModeChange = { appearanceMode = it },
                        onBack = onBack
                    )
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CouiThemePreviewContent(
    appearanceMode: Int,
    onAppearanceModeChange: (Int) -> Unit,
    onBack: () -> Unit
) {
    val pageColors = CouiPageDefaults.themeColors()
    val view = LocalView.current
    var demoSwitch by remember { mutableStateOf(true) }
    var sliderValue by remember { mutableFloatStateOf(2f) }
    var rangeValue by remember { mutableStateOf(20f..80f) }
    var steppedRangeValue by remember { mutableStateOf(1f..3f) }
    val apiLevel = Build.VERSION.SDK_INT

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "COUI 独立主题", kind = CouiTextKind.TopBar) },
                navigationIcon = {
                    if (apiLevel >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        TopAppBarButton(onClick = onBack) {
                            Icon(
                                imageVector = CouiIcons.Outlined.Back,
                                contentDescription = "返回"
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onBack),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = CouiIcons.Outlined.Back,
                                contentDescription = "返回"
                            )
                        }
                    }
                }
            )
        },
        containerColor = pageColors.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(padding),
            contentPadding = padding,
            overscrollEffect = rememberCouiOverscrollEffect()
        ) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Group(
                    title = "外观模式",
                    footer = "仅影响当前独立 COUI 预览页，与 Miuix 主题设置完全隔离（当前系统 API $apiLevel）。",
                    colors = pageColors
                ) {
                    SegmentedControl(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        labels = listOf("跟随系统", "浅色", "深色"),
                        selectedIndex = appearanceMode,
                        onSelected = onAppearanceModeChange
                    )
                }
            }

            item {
                val switchSource = remember { MutableInteractionSource() }
                Group(title = "基础控件", colors = pageColors) {
                    Item(
                        modifier = Modifier
                            .couiButtonFeedback(CouiTheme.isDark, switchSource, true, list = true)
                            .toggleable(
                                value = demoSwitch,
                                interactionSource = switchSource,
                                indication = null,
                                role = Role.Switch,
                                onValueChange = { target ->
                                    view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                                    demoSwitch = target
                                }
                            ),
                        title = {
                            Text(text = "独立开关示例", kind = CouiTextKind.ItemTitle, color = pageColors.title)
                        },
                        summary = {
                            Text(
                                text = if (demoSwitch) "已开启" else "已关闭",
                                kind = CouiTextKind.ItemSummary,
                                color = pageColors.summary
                            )
                        },
                        trailing = {
                            Switch(
                                checked = demoSwitch,
                                onCheckedChange = null,
                                onDragCheckedChange = { demoSwitch = it },
                                interactionSource = switchSource
                            )
                        }
                    )
                    Divider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "分段滑条", kind = CouiTextKind.ItemTitle, color = pageColors.title)
                            Text(
                                text = "${sliderValue.toInt()} / 4",
                                kind = CouiTextKind.ItemSummary,
                                color = pageColors.summary
                            )
                        }
                        Slider(
                            modifier = Modifier.semantics { contentDescription = "分段滑条" },
                            value = sliderValue,
                            onValueChange = { sliderValue = it },
                            valueRange = 0f..4f,
                            steps = 3,
                            showTickMarks = true
                        )
                    }
                    Divider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "双端滑条（最小间距 10）", kind = CouiTextKind.ItemTitle, color = pageColors.title)
                            Text(
                                text = "${rangeValue.start.roundToInt()} – ${rangeValue.endInclusive.roundToInt()}",
                                kind = CouiTextKind.ItemSummary,
                                color = pageColors.summary
                            )
                        }
                        RangeSlider(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "双端滑条" },
                            value = rangeValue,
                            onValueChange = { rangeValue = it },
                            valueRange = 0f..100f,
                            minSeparation = 10f
                        )
                    }
                    Divider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "分段双端滑条", kind = CouiTextKind.ItemTitle, color = pageColors.title)
                            Text(
                                text = "${steppedRangeValue.start.roundToInt()} – ${steppedRangeValue.endInclusive.roundToInt()} / 4",
                                kind = CouiTextKind.ItemSummary,
                                color = pageColors.summary
                            )
                        }
                        RangeSlider(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "分段双端滑条" },
                            value = steppedRangeValue,
                            onValueChange = { steppedRangeValue = it },
                            valueRange = 0f..4f,
                            minSeparation = 1f,
                            steps = 3,
                            showTickMarks = true
                        )
                    }
                    Divider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { onAppearanceModeChange((appearanceMode + 1) % 3) },
                            style = CouiButtonStyle.Primary
                        ) {
                            Text(
                                text = "切换深浅",
                                kind = CouiTextKind.Button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { demoSwitch = !demoSwitch },
                            style = CouiButtonStyle.Secondary
                        ) {
                            Text(
                                text = "次按钮",
                                kind = CouiTextKind.Button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = onBack,
                            style = CouiButtonStyle.Transparent
                        ) {
                            Text(
                                text = "关闭",
                                kind = CouiTextKind.Button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item {
                Group(
                    title = "COUI 图标与标签",
                    footer = "来自 io.github.itoseo:coui-icons:17.0.3；Release 包启用 R8 资源裁剪，仅保留实际引用图标。",
                    colors = pageColors
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Chip(onClick = {}) {
                            Icon(
                                modifier = Modifier.size(16.dp),
                                imageVector = CouiIcons.Outlined.Search,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "搜索", kind = CouiTextKind.Chip)
                        }
                        Chip(onClick = {}) {
                            Icon(
                                modifier = Modifier.size(16.dp),
                                imageVector = CouiIcons.Outlined.Add,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "记账", kind = CouiTextKind.Chip)
                        }
                        Chip(onClick = {}) {
                            Icon(
                                modifier = Modifier.size(16.dp),
                                imageVector = CouiIcons.Outlined.DarkLight,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "外观", kind = CouiTextKind.Chip)
                        }
                        Chip(onClick = {}) {
                            Icon(
                                modifier = Modifier.size(16.dp),
                                imageVector = CouiIcons.Outlined.Setting,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "设置", kind = CouiTextKind.Chip)
                        }
                        Chip(onClick = {}) {
                            Icon(
                                modifier = Modifier.size(16.dp),
                                imageVector = CouiIcons.Outlined.Info,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "关于", kind = CouiTextKind.Chip)
                        }
                    }
                }
            }

            item {
                Group(title = "环境信息", colors = pageColors) {
                    Item(
                        title = { Text(text = "COUI-Kit 版本", kind = CouiTextKind.ItemTitle, color = pageColors.title) },
                        trailing = { Text(text = "17.0.3", kind = CouiTextKind.ItemSummary, color = pageColors.summary) }
                    )
                    Divider()
                    Item(
                        title = { Text(text = "Miuix 隔离状态", kind = CouiTextKind.ItemTitle, color = pageColors.title) },
                        trailing = { Text(text = "独立 Activity", kind = CouiTextKind.ItemSummary, color = pageColors.summary) }
                    )
                    Divider()
                    Item(
                        title = { Text(text = "顶栏玻璃按钮", kind = CouiTextKind.ItemTitle, color = pageColors.title) },
                        trailing = {
                            Text(
                                text = if (apiLevel >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) "API 34+ 原生" else "API 31–33 降级",
                                kind = CouiTextKind.ItemSummary,
                                color = pageColors.summary
                            )
                        }
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
