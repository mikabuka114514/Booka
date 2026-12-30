package com.example.budgetapp.miuix

import com.example.budgetapp.design.LocalSettingsFocus
import com.example.budgetapp.design.matchesSettingsFocusTitle
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.AppIconManager
import com.example.budgetapp.util.ThemeConfig
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.theme.CouiPresets
import top.yukonga.miuix.kmp.basic.ColorPalette
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.GlassDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import com.example.budgetapp.design.SwitchPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.BorderlessCanvas
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.EyeProtection
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
import top.yukonga.miuix.kmp.icon.symbol.Star
import top.yukonga.miuix.kmp.icon.symbol.SystemPersonalization
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.ThemeCategories
import com.example.budgetapp.design.BookaTheme as MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MiuixThemeSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val darkModeItems = remember { ThemeConfig.MIUIX_DARK_MODE_LABELS.toList() }
    val colorSourceItems = remember { ThemeConfig.MIUIX_COLOR_SOURCE_LABELS.toList() }
    val paletteStyleItems = remember { ThemeConfig.MIUIX_PALETTE_STYLE_LABELS.toList() }
    val topBarStyleItems = remember { ThemeConfig.MIUIX_TOPBAR_STYLE_LABELS.toList() }
    val presetSeeds = remember { ThemeConfig.MIUIX_PRESET_SEED_COLORS.toList() }

    var selectedDarkMode by remember { mutableIntStateOf(ThemeConfig.getMiuixDarkMode(context)) }
    var selectedColorSource by remember { mutableIntStateOf(ThemeConfig.getMiuixColorSource(context)) }
    var seedColorArgb by remember { mutableIntStateOf(ThemeConfig.getMiuixSeedColor(context)) }
    var paletteStyleIndex by remember { mutableIntStateOf(ThemeConfig.getMiuixPaletteStyleIndex(context)) }
    var topBarStyle by remember { mutableIntStateOf(ThemeConfig.getMiuixTopBarStyle(context)) }
    var monetUsePalette by remember { mutableStateOf(ThemeConfig.isMiuixMonetUsePaletteStyle(context)) }
    var tiltLightEnabled by remember { mutableStateOf(ThemeConfig.isMiuixTiltLightEnabled(context)) }
    var smoothCornersEnabled by remember { mutableStateOf(ThemeConfig.isMiuixSmoothCornersEnabled(context)) }
    var blurEnabled by remember { mutableStateOf(ThemeConfig.isMiuixBlurEnabled(context)) }
    var couiAccentPreset by remember { mutableIntStateOf(ThemeConfig.getCouiAccentPreset(context)) }
    var couiContourGlow by remember { mutableStateOf(ThemeConfig.isCouiContourGlowEnabled(context)) }
    var uiEngine by remember { mutableIntStateOf(ThemeConfig.getUiEngine(context)) }
    val couiSupported = remember { ThemeConfig.isCouiSupported() }
    val runtimeShaderSupported = remember(uiEngine) {
        if (uiEngine == ThemeConfig.UI_ENGINE_COUI) {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        } else {
            isRuntimeShaderSupported()
        }
    }
    var currentAppIcon by remember { mutableStateOf(AppIconManager.getCurrentIcon(context)) }

    val colorMode = remember(selectedDarkMode, selectedColorSource) {
        val base = if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT) {
            ThemeConfig.MIUIX_COLOR_SYSTEM
        } else {
            ThemeConfig.MIUIX_COLOR_MONET_SYSTEM
        }
        base + selectedDarkMode.coerceIn(ThemeConfig.MIUIX_DARK_SYSTEM, ThemeConfig.MIUIX_DARK_DARK)
    }

    val focus = LocalSettingsFocus.current
    val focusedKey = focus?.takeIf { it.active }?.key
    val isCoui = MiuixTheme.isCoui

    MiuixAdaptiveScaffold(
        title = "主题设置",
        onBack = onBack,
        colorMode = colorMode,
        useLargeTitle = true,
        colorSourceOverride = selectedColorSource,
        seedColorOverride = seedColorArgb,
        paletteStyleIndexOverride = paletteStyleIndex,
        monetUsePaletteOverride = monetUsePalette,
        tiltLightEnabledOverride = tiltLightEnabled
    ) { paddingValues, listState ->
        val hasPaletteSection = !isCoui && selectedColorSource != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
        val iconSectionIndex = if (hasPaletteSection) 2 else 1
        // 液态玻璃质感（!isCoui）与 COUI 独立配色与材质（isCoui）互斥占位，因此界面设计系统恒在 iconSectionIndex + 2。
        val designSystemSectionIndex = iconSectionIndex + 2
        val isDesignSystemFocus = focusedKey?.let {
            it.contains("设计系统") ||
                it.contains("COUI", ignoreCase = true) ||
                it.contains("Miuix", ignoreCase = true)
        } == true
        LaunchedEffect(focus?.key) {
            val target = focus?.takeIf { it.active }?.key ?: return@LaunchedEffect
            val sectionIndex = when {
                target.contains("设计系统") ||
                    target.contains("COUI", ignoreCase = true) ||
                    target.contains("Miuix", ignoreCase = true) -> designSystemSectionIndex
                target.contains("应用图标") -> iconSectionIndex
                target.contains("平滑圆角") || target.contains("背景模糊") ||
                    target.contains("边缘高光") || target.contains("TiltLight", ignoreCase = true) ||
                    target.contains("玻璃") -> iconSectionIndex + 1
                target.contains("调色板") || target.contains("种子色") || target.contains("OS4") ->
                    if (hasPaletteSection) 1 else 0
                else -> 0
            }
            kotlinx.coroutines.delay(150)
            listState.animateScrollToItem(sectionIndex)
        }
        val backdrop = LocalMiuixBackdrop.current
        val overscroll = rememberBookaOverscrollEffect()
        LazyColumn(
            overscrollEffect = overscroll,
            flingBehavior = rememberBookaScrollFlingBehavior(overscroll),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 12.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "外观模式")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    GlassDropdownPreference(
                        title = "深浅色",
                        summary = darkModeItems.getOrElse(selectedDarkMode) { "跟随系统" },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.EyeProtection, Color(0xFF5B6DF6)) },
                        items = darkModeItems,
                        selectedIndex = selectedDarkMode,
                        backdrop = backdrop,
                        onSelectedIndexChange = { index ->
                            selectedDarkMode = index
                            ThemeConfig.setMiuixAppearance(
                                context,
                                index,
                                selectedColorSource != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT
                            )
                            ThemeConfig.applyNightMode(context)
                        }
                    )
                    if (!isCoui) {
                        GlassDropdownPreference(
                            title = "配色来源",
                            summary = colorSourceItems.getOrElse(selectedColorSource) { "官方默认" },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.ThemeCategories, Color(0xFF7B61FF)) },
                            items = colorSourceItems,
                            selectedIndex = selectedColorSource,
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                selectedColorSource = index
                                ThemeConfig.setMiuixColorSource(context, index)
                                ThemeConfig.applyNightMode(context)
                            }
                        )
                        GlassDropdownPreference(
                            title = "顶栏样式",
                            summary = topBarStyleItems.getOrElse(topBarStyle) { "渐变模糊" },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Layers, Color(0xFF2F7BFF)) },
                            items = topBarStyleItems,
                            selectedIndex = topBarStyle.coerceIn(0, topBarStyleItems.lastIndex),
                            backdrop = backdrop,
                            onSelectedIndexChange = { index ->
                                topBarStyle = index
                                ThemeConfig.setMiuixTopBarStyle(context, index)
                                MiuixToastHelper.showShort(
                                    context,
                                    "顶栏样式已设置为：${topBarStyleItems.getOrElse(index) { "" }}"
                                )
                            }
                        )
                    }
                }
            }

            if (!isCoui && selectedColorSource != ThemeConfig.MIUIX_COLOR_SOURCE_DEFAULT) {
                item {
                    SmallTitle(text = "OS4 调色板与种子色")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_MONET) {
                            SwitchPreference(
                                title = "应用 OS4 调色板风格",
                                summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    "使用系统强调色驱动 CMF 等 OS4 调色板"
                                } else {
                                    "当前系统版本不支持系统 Monet，已自动回落为默认配色"
                                },
                                startAction = { SettingsIconBadge(MiuixIcons.Symbol.SystemPersonalization, Color(0xFF14B8A6)) },
                                checked = monetUsePalette,
                                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                                onCheckedChange = { checked ->
                                    monetUsePalette = checked
                                    ThemeConfig.setMiuixMonetUsePaletteStyle(context, checked)
                                }
                            )
                        }

                        if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_SEED || monetUsePalette) {
                            GlassDropdownPreference(
                                title = "调色板风格",
                                summary = paletteStyleItems.getOrElse(paletteStyleIndex) { "CMF (OS4)" },
                                startAction = { SettingsIconBadge(MiuixIcons.Symbol.Theme, Color(0xFFFF8F1F)) },
                                items = paletteStyleItems,
                                selectedIndex = paletteStyleIndex,
                                backdrop = backdrop,
                                onSelectedIndexChange = { index ->
                                    paletteStyleIndex = index
                                    ThemeConfig.setMiuixPaletteStyleIndex(context, index)
                                }
                            )
                        }

                        if (selectedColorSource == ThemeConfig.MIUIX_COLOR_SOURCE_SEED) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "主题种子色",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    presetSeeds.forEach { preset ->
                                        val selected = preset == seedColorArgb
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(Color(preset))
                                                .then(
                                                    if (selected) {
                                                        Modifier.border(2.5.dp, MiuixTheme.colorScheme.onSurface, CircleShape)
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .clickable {
                                                    seedColorArgb = preset
                                                    ThemeConfig.setMiuixSeedColor(context, preset)
                                                }
                                        )
                                    }
                                }
                                if (!isCoui) {
                                    ColorPalette(
                                        color = Color(seedColorArgb),
                                        onColorChanged = { color ->
                                            val argb = color.toArgb()
                                            seedColorArgb = argb
                                            ThemeConfig.setMiuixSeedColor(context, argb)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "应用图标")
                MiuixSubPageCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsFocusTarget(focusedKey?.contains("应用图标") == true)
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconManager.AppIcon.entries.forEach { icon ->
                            val isSelected = icon == currentAppIcon
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                2.5.dp,
                                                MiuixTheme.colorScheme.primary,
                                                RoundedCornerShape(14.dp)
                                            )
                                        } else {
                                            Modifier.border(
                                                1.dp,
                                                MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                RoundedCornerShape(14.dp)
                                            )
                                        }
                                    )
                                    .semantics { selected = isSelected }
                                    .clickable {
                                        if (!isSelected && AppIconManager.switchIcon(context, icon)) {
                                            currentAppIcon = icon
                                            com.example.budgetapp.service.KeepAliveService.refreshNotification(context)
                                            MiuixToastHelper.showShort(
                                                context,
                                                "已切换应用图标，部分桌面需返回桌面等待几秒刷新"
                                            )
                                        }
                                    }
                                    .padding(if (isSelected) 2.5.dp else 0.dp)
                            ) {
                                val iconBitmap = remember(icon.previewRes) {
                                    val drawable = ContextCompat.getDrawable(context, icon.previewRes)
                                        ?: return@remember null
                                    val px = (context.resources.displayMetrics.density * 56f)
                                        .toInt()
                                        .coerceAtLeast(112)
                                    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                                    val canvas = Canvas(bmp)
                                    drawable.setBounds(0, 0, px, px)
                                    drawable.draw(canvas)
                                    bmp.asImageBitmap()
                                }
                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap,
                                        contentDescription = icon.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(if (isSelected) 11.5.dp else 14.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!isCoui) {
            item {
                SmallTitle(text = "液态玻璃质感")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "平滑圆角",
                        summary = if (runtimeShaderSupported) {
                            "界面控件采用超椭圆平滑圆角"
                        } else {
                            "当前设备不支持"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BorderlessCanvas, Color(0xFF24B54B)) },
                        checked = smoothCornersEnabled && runtimeShaderSupported,
                        enabled = runtimeShaderSupported,
                        onCheckedChange = { checked ->
                            smoothCornersEnabled = checked
                            ThemeConfig.setMiuixSmoothCornersEnabled(context, checked)
                        }
                    )
                    SwitchPreference(
                        title = "背景模糊",
                        summary = if (runtimeShaderSupported) {
                            "顶栏、底栏与弹层实时模糊背景内容"
                        } else {
                            "当前设备不支持"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.MagicClone, Color(0xFF5B6DF6)) },
                        checked = blurEnabled && runtimeShaderSupported,
                        enabled = runtimeShaderSupported,
                        onCheckedChange = { checked ->
                            blurEnabled = checked
                            ThemeConfig.setMiuixBlurEnabled(context, checked)
                        }
                    )
                    SwitchPreference(
                        title = "动态边缘高光 (TiltLight)",
                        summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            "随设备倾斜动态折射玻璃边缘高光"
                        } else {
                            "需要 Android 13 及以上系统支持"
                        },
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Star, Color(0xFFFF8F1F)) },
                        checked = tiltLightEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        onCheckedChange = { checked ->
                            tiltLightEnabled = checked
                            ThemeConfig.setMiuixTiltLightEnabled(context, checked)
                        }
                    )
                }
            }
            }

            if (isCoui) {
                item {
                    val presetLabels = remember { ThemeConfig.COUI_ACCENT_PRESET_LABELS.toList() }
                    val presetColors = remember { ThemeConfig.COUI_ACCENT_PRESET_COLORS.toList() }
                    val defaultAccent = if (MiuixTheme.isDark) CouiPresets.Dark.accent else CouiPresets.Light.accent
                    SmallTitle(text = "COUI 独立配色与材质")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "COUI 强调色预设（${presetLabels.getOrElse(couiAccentPreset) { "官方默认" }}）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "独立于 Miuix 种子色与 Monet 设置，切换设计系统互不干扰。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                presetColors.forEachIndexed { idx, argb ->
                                    val selected = idx == couiAccentPreset
                                    val swatch = if (argb == 0) defaultAccent else Color(argb)
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                            .then(
                                                if (selected) {
                                                    Modifier.border(2.5.dp, MiuixTheme.colorScheme.onSurface, CircleShape)
                                                } else Modifier
                                            )
                                            .clickable {
                                                couiAccentPreset = idx
                                                ThemeConfig.setCouiAccentPreset(context, idx)
                                            }
                                    )
                                }
                            }
                        }
                        SwitchPreference(
                            title = "轮廓流光效果",
                            summary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                "为 COUI 悬浮栏、按钮与玻璃面板启用轮廓光效"
                            } else {
                                "需要 Android 13 (API 33) 及以上系统支持"
                            },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Star, Color(0xFF7B61FF)) },
                            checked = couiContourGlow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                            onCheckedChange = { checked ->
                                couiContourGlow = checked
                                ThemeConfig.setCouiContourGlowEnabled(context, checked)
                            }
                        )
                    }
                }
            }

            item {
                val engineLabels = remember { listOf("Miuix", "COUI") }
                SmallTitle(text = "界面设计系统")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    if (isCoui) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .settingsFocusTarget(isDesignSystemFocus)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "当前使用 COUI 独立主题：配色、排版、弹窗、菜单与底栏均由 COUI-Kit 独立驱动（API ${Build.VERSION.SDK_INT}，${if (Build.VERSION.SDK_INT >= 34) "已启用完整悬浮材质" else if (Build.VERSION.SDK_INT >= 33) "已启用模糊材质，悬浮控件降级" else "基础填色兼容模式"}）。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            if (couiSupported) {
                                SegmentedControl(
                                    modifier = Modifier.fillMaxWidth(),
                                    labels = engineLabels,
                                    selectedIndex = uiEngine.coerceIn(0, 1),
                                    onSelected = { idx ->
                                        ThemeConfig.setUiEngine(context, idx)
                                        uiEngine = ThemeConfig.getUiEngine(context)
                                    }
                                )
                            }
                        }
                    } else {
                        SwitchPreference(
                            modifier = Modifier.settingsFocusTarget(
                                isDesignSystemFocus && !matchesSettingsFocusTitle("COUI 独立主题", focus)
                            ),
                            title = "COUI 独立主题",
                            summary = if (couiSupported) {
                                "使用 ColorOS / COUI 原生组件与配色；切换不改变亮暗模式，即时生效"
                            } else {
                                "需要 Android 12 (API 31) 及以上系统"
                            },
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Device, Color(0xFF00B86B)) },
                            checked = uiEngine == ThemeConfig.UI_ENGINE_COUI,
                            enabled = couiSupported,
                            onCheckedChange = { checked ->
                                val engine = if (checked) ThemeConfig.UI_ENGINE_COUI else ThemeConfig.UI_ENGINE_MIUIX
                                ThemeConfig.setUiEngine(context, engine)
                                uiEngine = ThemeConfig.getUiEngine(context)
                            }
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

