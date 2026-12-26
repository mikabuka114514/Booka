package com.example.budgetapp.miuix

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.MotionPolicy
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.UpdateChecker
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.SimilarFilter
import top.yukonga.miuix.kmp.icon.symbol.SuperXiaoai
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import kotlin.math.cos
import kotlin.math.sin

/** 设置页顶部「新版本新功能」卡片里的一条可直达设置页的新功能。 */
internal data class SettingsWhatsNewFeature(
    val title: String,
    val summary: String,
    val route: MiuixSettingsRoute,
    val symbol: VariableSymbol,
    val accent: Color
)

/** 一期「新版本新功能」公告；[id] 变化即视为有新一期的功能上线。 */
internal data class SettingsWhatsNewAnnouncement(
    val id: String,
    val title: String,
    val subtitle: String,
    val features: List<SettingsWhatsNewFeature>
)

/**
 * 设置页顶部新功能卡片的公告与关闭状态。
 *
 * 以后有新版本新功能时，在 [announcements] 最前面加一条新的 [SettingsWhatsNewAnnouncement]（id 换新），
 * 用户即使已经关闭过旧公告，也会重新看到新一期的卡片；同一期公告关闭后不再出现。
 */
internal object SettingsWhatsNewStore {

    private const val PREFS_NAME = "settings_whats_new_prefs"
    private const val KEY_DISMISSED_ID = "dismissed_announcement_id"

    private val announcements: List<SettingsWhatsNewAnnouncement> = listOf(
        SettingsWhatsNewAnnouncement(
            id = "2026-12-settings-shortcuts",
            title = "新版本新功能",
            subtitle = "这些新功能已就位，点一下直达对应设置页",
            features = listOf(
                SettingsWhatsNewFeature(
                    title = "疑似重复账单处理",
                    summary = "区分完全相同业务内容与普通疑似重复组，一键扫描清理",
                    route = MiuixSettingsRoute.DuplicateCleanup,
                    symbol = MiuixIcons.Symbol.SimilarFilter,
                    accent = Color(0xFFEF4444)
                ),
                SettingsWhatsNewFeature(
                    title = "顶栏图标",
                    summary = "自定义各页面顶栏图标与排序，收起的图标进更多菜单",
                    route = MiuixSettingsRoute.TopBarIcons,
                    symbol = MiuixIcons.Symbol.Tune,
                    accent = Color(0xFF5B6DF6)
                ),
                SettingsWhatsNewFeature(
                    title = "主题设置",
                    summary = "新增应用图标 4 与 5，图标列表自动换行",
                    route = MiuixSettingsRoute.ThemeSettings,
                    symbol = MiuixIcons.Symbol.Theme,
                    accent = Color(0xFF7B61FF)
                ),
                SettingsWhatsNewFeature(
                    title = "记账助手设置",
                    summary = "短信记账新增弹出式与实况通知核对方式",
                    route = MiuixSettingsRoute.AssistantManager,
                    symbol = MiuixIcons.Symbol.SuperXiaoai,
                    accent = Color(0xFF2F7BFF)
                ),
                SettingsWhatsNewFeature(
                    title = "AI 记账配置",
                    summary = "新增「允许模型思考」开关，细化 HTTP 错误提示",
                    route = MiuixSettingsRoute.AiSetting,
                    symbol = MiuixIcons.Symbol.Ai,
                    accent = Color(0xFF14B8A6)
                ),
                SettingsWhatsNewFeature(
                    title = "资产设置",
                    summary = "按分类记忆关联资产总开关与逐项管理页",
                    route = MiuixSettingsRoute.AutoAsset,
                    symbol = MiuixIcons.Symbol.Wallet,
                    accent = Color(0xFF24B54B)
                )
            )
        )
    )

    fun latest(): SettingsWhatsNewAnnouncement? = announcements.firstOrNull()

    fun isDismissed(context: Context, announcementId: String): Boolean =
        prefs(context).getString(KEY_DISMISSED_ID, null) == announcementId

    fun dismiss(context: Context, announcementId: String) {
        prefs(context).edit().putString(KEY_DISMISSED_ID, announcementId).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/**
 * 设置页顶部的新版本新功能卡片：
 * - MIUIX OS4 风格的流动渐变光斑背景（系统开启「移除动画」时保持静止）；
 * - 每条新功能都能直接展开跳转到对应设置子页，沿用设置树的页内展开 NavTransitions 动画；
 * - 右上角 ❌ 关闭后按公告 id 记住，直到下一期新功能公告再出现。
 */
@Composable
internal fun SettingsWhatsNewCard(
    announcement: SettingsWhatsNewAnnouncement,
    onOpenRoute: (MiuixSettingsRoute) -> Unit,
    onOpenAllHighlights: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val isDark = ThemeConfig.isMiuixEffectiveDark(context)
    val reducedMotion = MotionPolicy.isReducedMotion(context)
    val versionName = remember { UpdateChecker.localVersionName(context) }

    // 仅在卡片显示期间驱动背景光斑缓慢流动；系统移除动画时保持静止。
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            phase = 0f
            return@LaunchedEffect
        }
        val startTime = withFrameMillis { it }
        while (true) {
            withFrameMillis { now ->
                phase = (((now - startTime) / 16000f) % 1f) * (2f * Math.PI.toFloat())
            }
        }
    }

    val shape = RoundedCornerShape(24.dp)
    val baseColors = if (isDark) {
        listOf(Color(0xFF3A1F68), Color(0xFF1E2560), Color(0xFF15112D))
    } else {
        listOf(Color(0xFFDCC7FF), Color(0xFFFBD3EC), Color(0xFFC9DEFF))
    }
    val titleColor = if (isDark) Color(0xFFF7F3FF) else Color(0xFF23193B)
    val subtitleColor = if (isDark) Color(0xFFC5BCE2) else Color(0xFF564A73)
    val rowBg = if (isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.62f)
    val rowBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.85f)
    val rowTitleColor = if (isDark) Color(0xFFF4F0FF) else Color(0xFF2B2142)
    val rowSummaryColor = if (isDark) Color(0xFFBDB5DA) else Color(0xFF5E5378)
    val chevronTint = if (isDark) Color(0xFFCFC6EA) else Color(0xFF7A6C99)
    val closeBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.66f)
    val closeTint = if (isDark) Color(0xFFEDE8FB) else Color(0xFF483D62)
    val pillBg = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.72f)
    val pillTint = if (isDark) Color(0xFFD9CCFF) else Color(0xFF5B3FD6)
    val transitionContainerColor = if (isDark) Color(0xFF1E1936) else Color(0xFFF4E8FD)
    val rowCorners = remember {
        NavTransitionCorners(topLeft = 16.dp, topRight = 16.dp, bottomRight = 16.dp, bottomLeft = 16.dp)
    }
    val footerCorners = remember {
        NavTransitionCorners(topLeft = 12.dp, topRight = 12.dp, bottomRight = 12.dp, bottomLeft = 12.dp)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.linearGradient(
                        colors = baseColors,
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                )
                // 四个径向渐变光球随 phase 缓慢漂移，形成 MIUIX OS4 流动背景
                val orb1 = Offset(
                    x = w * (0.16f + 0.10f * cos(phase)),
                    y = h * (0.10f + 0.14f * sin(phase))
                )
                val orb2 = Offset(
                    x = w * (0.86f + 0.10f * sin(phase * 0.9f + 1.1f)),
                    y = h * (0.20f + 0.16f * cos(phase * 0.85f))
                )
                val orb3 = Offset(
                    x = w * (0.62f + 0.16f * cos(phase * 0.75f + 2.2f)),
                    y = h * (0.96f + 0.08f * sin(phase * 1.05f))
                )
                val orb4 = Offset(
                    x = w * (0.08f + 0.12f * sin(phase * 0.8f + 0.6f)),
                    y = h * (0.78f + 0.10f * cos(phase * 1.1f))
                )
                if (isDark) {
                    drawRect(Brush.radialGradient(listOf(Color(0xCC6C3BE0), Color.Transparent), center = orb1, radius = w * 0.72f))
                    drawRect(Brush.radialGradient(listOf(Color(0xB3C43B8E), Color.Transparent), center = orb2, radius = w * 0.78f))
                    drawRect(Brush.radialGradient(listOf(Color(0xB3355BE0), Color.Transparent), center = orb3, radius = w * 0.80f))
                    drawRect(Brush.radialGradient(listOf(Color(0x803E8BE0), Color.Transparent), center = orb4, radius = w * 0.72f))
                } else {
                    drawRect(Brush.radialGradient(listOf(Color(0xB3A56BFF), Color.Transparent), center = orb1, radius = w * 0.72f))
                    drawRect(Brush.radialGradient(listOf(Color(0xB3FF8FC7), Color.Transparent), center = orb2, radius = w * 0.78f))
                    drawRect(Brush.radialGradient(listOf(Color(0xB369ADFF), Color.Transparent), center = orb3, radius = w * 0.80f))
                    drawRect(Brush.radialGradient(listOf(Color(0x80FFD166), Color.Transparent), center = orb4, radius = w * 0.72f))
                }
                // 斜向流动高光带
                val progress = (phase / (2f * Math.PI.toFloat())) % 1f
                val sweepCenter = (progress * 2.2f - 0.6f) * w
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (isDark) 0.10f else 0.30f),
                            Color.Transparent
                        ),
                        start = Offset(sweepCenter - w * 0.32f, 0f),
                        end = Offset(sweepCenter + w * 0.32f, h)
                    )
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.32f else 0.90f),
                        Color.White.copy(alpha = if (isDark) 0.06f else 0.25f)
                    )
                ),
                shape = shape
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            // 标题行：火箭徽章 + 标题 + 版本胶囊 + 关闭按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(pillBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Rocket),
                                contentDescription = null,
                                tint = pillTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = announcement.title,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = titleColor
                        )
                        if (versionName.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(pillBg)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "v$versionName",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = pillTint
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = announcement.subtitle,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = subtitleColor
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(closeBg)
                        .clickable(role = Role.Button, onClickLabel = "关闭新功能提示") {
                            HapticUtils.tick(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                        contentDescription = "关闭新功能提示",
                        tint = closeTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // 可直达设置页的新功能列表
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                announcement.features.forEach { feature ->
                    val rowShape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(rowBg)
                            .border(1.dp, rowBorder, rowShape)
                            .navTransitionSource(
                                feature.route,
                                corners = rowCorners,
                                containerColor = transitionContainerColor
                            )
                            .clickable(role = Role.Button) {
                                HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
                                onOpenRoute(feature.route)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(feature.symbol, feature.accent)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = feature.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = rowTitleColor
                            )
                            Text(
                                text = feature.summary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = rowSummaryColor
                            )
                        }
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                            contentDescription = null,
                            tint = chevronTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // 查看全部更新日志
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(pillBg)
                        .navTransitionSource(
                            MiuixSettingsRoute.ReleaseHighlights,
                            corners = footerCorners,
                            containerColor = transitionContainerColor
                        )
                        .clickable(role = Role.Button) {
                            HapticUtils.tick(hostView, HapticUtils.Scope.LIST_ITEM)
                            onOpenAllHighlights()
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "查看全部更新日志",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = pillTint
                    )
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                        contentDescription = null,
                        tint = pillTint,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}